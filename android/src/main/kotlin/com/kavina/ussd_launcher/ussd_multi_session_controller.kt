package com.kavina.ussd_launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import io.flutter.plugin.common.MethodChannel.Result
import java.util.Locale

class UssdMultiSession(private val context: Context) {
    
    private var ussdOptionsQueue: ArrayDeque<String> = ArrayDeque()
    private var isRunning = false
    private var callbackInvoke: CallbackInvoke? = null
    private var map: HashMap<String, HashSet<String>>? = null
    
    // Configurable delays (in milliseconds) - optimized for speed with robust detection
    var initialDelayMs: Long = 3000  // Wait 3s for first dialog to appear
    var optionDelayMs: Long = 2500   // Wait 2.5s between options for dialog transition
    var replyDelayMs: Long = 3000    // Wait 3s for dialog to render
    
    // Custom overlay message
    var overlayMessage: String = "Opération USSD en cours..."
    
    // Track session state
    private var totalOptionsToSend = 0
    private var responsesBeforeLastSend = 0
    private var sessionId = 0
    private val handler = Handler(Looper.getMainLooper())

    companion object {
        private const val REPLY_TIMEOUT_MS = 20_000L
        private const val FINAL_CAPTURE_DELAY_MS = 2_000L
        private const val FINAL_RESPONSE_TIMEOUT_MS = 15_000L
        private const val POLL_INTERVAL_MS = 500L
        private const val KEY_ERROR = "KEY_ERROR"
        private const val KEY_LOGIN = "KEY_LOGIN"
        
        fun createDefaultHashMap(): HashMap<String, HashSet<String>> {
            return hashMapOf(
                KEY_ERROR to hashSetOf("error", "failed", "invalid", "échec", "erreur"),
                KEY_LOGIN to hashSetOf("login", "password", "pin", "code")
            )
        }
    }

    fun callUSSDInvoke(
        str: String, 
        simSlot: Int, 
        hashMap: HashMap<String, HashSet<String>>, 
        callbackInvoke: CallbackInvoke
    ) {
        this.callbackInvoke = callbackInvoke
        this.map = hashMap
        if (verifyAccessibilityAccess()) {
            dialUp(str, simSlot)
        } else {
            this.callbackInvoke?.fail("ACCESSIBILITY_NOT_ENABLED")
        }
    }

    fun callUSSDWithMenu(
        str: String, 
        simSlot: Int, 
        options: List<String>, 
        hashMap: HashMap<String, HashSet<String>>, 
        callbackInvoke: CallbackInvoke
    ) {
        if (isRunning) {
            callbackInvoke.fail("A USSD session is already running")
            return
        }
        this.callbackInvoke = callbackInvoke
        this.map = hashMap
        this.ussdOptionsQueue.clear()
        this.ussdOptionsQueue.addAll(options)
        this.totalOptionsToSend = options.size
        
        println("UssdMultiSession: ══════════════════════════════════════════════")
        println("UssdMultiSession: Starting multi-session USSD")
        println("UssdMultiSession: Code: $str")
        println("UssdMultiSession: SIM Slot: $simSlot")
        println("UssdMultiSession: Options to send: $options")
        println("UssdMultiSession: Initial delay: ${initialDelayMs}ms")
        println("UssdMultiSession: Option delay: ${optionDelayMs}ms")
        println("UssdMultiSession: ══════════════════════════════════════════════")
        
        // Reset accessibility service state
        UssdAccessibilityService.resetLastMessage()
        
        if (verifyAccessibilityAccess()) {
            dialUp(str, simSlot)
        } else {
            this.callbackInvoke?.fail("ACCESSIBILITY_NOT_ENABLED")
        }
    }

    fun callUSSDOverlayInvoke(
        str: String, 
        simSlot: Int, 
        hashMap: HashMap<String, HashSet<String>>, 
        callbackInvoke: CallbackInvoke
    ) {
        this.callbackInvoke = callbackInvoke
        this.map = hashMap
        
        if (verifyAccessibilityAccess() && verifyOverlay()) {
            dialUp(str, simSlot)
        } else {
            this.callbackInvoke?.fail("ACCESSIBILITY_OR_OVERLAY_NOT_ENABLED")
        }
    }

    private fun dialUp(str: String, simSlot: Int) {
        val hashMap = this.map
        if (hashMap == null || !hashMap.containsKey(KEY_ERROR) || !hashMap.containsKey(KEY_LOGIN)) {
            this.callbackInvoke?.fail("BAD_MAPPING_STRUCTURE")
            return
        }
        
        if (str.isEmpty()) {
            this.callbackInvoke?.fail("EMPTY_USSD_CODE")
            return
        }
        
        try {
            val encodedHash = Uri.encode("#")
            val ussdCode = str.replace("#", encodedHash)
            val uri = Uri.parse("tel:$ussdCode")
            
            this.isRunning = true
            responsesBeforeLastSend = UssdAccessibilityService.responseCount
            
            context.startActivity(getActionCallIntent(uri, simSlot))
            startOverlay(overlayMessage)

            handler.postDelayed({
                sendNextUssdOption()
            }, initialDelayMs)
        } catch (e: Exception) {
            fail("DIAL_ERROR: ${e.message}")
        }
    }

    private fun sendNextUssdOption() {
        val option = ussdOptionsQueue.removeFirstOrNull()
        if (option == null) {
            println("UssdMultiSession: All $totalOptionsToSend options sent, waiting for final response...")
            handler.postDelayed({
                awaitFinalResponse(FINAL_RESPONSE_TIMEOUT_MS)
            }, optionDelayMs + FINAL_CAPTURE_DELAY_MS)
            return
        }

        val step = totalOptionsToSend - ussdOptionsQueue.size
        println("UssdMultiSession: Sending option $step/$totalOptionsToSend: '$option'")

        val timeout = Runnable { fail("Timed out while sending option $step/$totalOptionsToSend") }
        handler.postDelayed(timeout, REPLY_TIMEOUT_MS)

        val session = sessionId
        UssdAccessibilityService.sendReply(listOf(option)) { sent ->
            // Ignore late answers from a session that already ended
            if (session != sessionId || !isRunning) return@sendReply
            handler.removeCallbacks(timeout)
            if (sent) {
                responsesBeforeLastSend = UssdAccessibilityService.responseCount
                handler.postDelayed({ sendNextUssdOption() }, optionDelayMs)
            } else {
                fail("Could not send option $step/$totalOptionsToSend: no USSD input dialog")
            }
        }
    }

    /** Succeed only if a message was captured after the last thing we sent. */
    private fun awaitFinalResponse(remainingMs: Long) {
        when {
            UssdAccessibilityService.responseCount > responsesBeforeLastSend -> {
                endSession()
                takeCallback()?.over("SESSION_COMPLETED")
            }
            remainingMs <= 0 -> fail("No USSD response received")
            else -> handler.postDelayed({
                awaitFinalResponse(remainingMs - POLL_INTERVAL_MS)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun fail(message: String) {
        println("UssdMultiSession: Session failed: $message")
        endSession()
        takeCallback()?.fail(message)
    }

    private fun takeCallback(): CallbackInvoke? {
        val callback = callbackInvoke
        callbackInvoke = null
        return callback
    }

    private fun endSession() {
        if (!isRunning) return
        isRunning = false
        sessionId++
        handler.removeCallbacksAndMessages(null)
        stopOverlay()
        UssdAccessibilityService.cancelSession()
    }

    private fun getActionCallIntent(uri: Uri, simSlot: Int): Intent {
        // Common slot keys used by different manufacturers
        val slotKeys = arrayOf(
            "extra_asus_dial_use_dualsim",
            "com.android.phone.extra.slot",
            "slot", "simslot", "sim_slot",
            "Subscription", "phone",
            "com.android.phone.DialingMode",
            "simSlot", "slot_id", "simId",
            "simnum", "phone_type", "slotId", "slotIdx"
        )
        
        val intent = Intent(Intent.ACTION_CALL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra("com.android.phone.force.slot", true)
            putExtra("Cdma_Supp", true)
        }
        
        // Add slot info with all possible keys for maximum compatibility
        for (key in slotKeys) {
            intent.putExtra(key, simSlot)
        }
        
        // Use TelecomManager for proper SIM selection on modern devices
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager?
                telecomManager?.let {
                    val phoneAccounts = it.callCapablePhoneAccounts
                    if (phoneAccounts.size > simSlot && simSlot >= 0) {
                        intent.putExtra("android.telecom.extra.PHONE_ACCOUNT_HANDLE", phoneAccounts[simSlot])
                    }
                }
            } catch (e: SecurityException) {
                println("UssdMultiSession: Cannot access phone accounts: ${e.message}")
            }
        }
        
        return intent
    }

    private fun verifyAccessibilityAccess(): Boolean {
        return try {
            val accessibilityEnabled = Settings.Secure.getInt(
                context.contentResolver, 
                Settings.Secure.ACCESSIBILITY_ENABLED, 
                0
            )
            
            if (accessibilityEnabled == 1) {
                val services = Settings.Secure.getString(
                    context.contentResolver, 
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
                services?.lowercase(Locale.ROOT)?.contains(context.packageName.lowercase(Locale.ROOT)) == true
            } else {
                false
            }
        } catch (e: Exception) {
            println("UssdMultiSession: Error checking accessibility: ${e.message}")
            false
        }
    }

    private fun verifyOverlay(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    fun sendMessage(message: String, result: Result) {
        if (isRunning) {
            UssdAccessibilityService.sendReply(listOf(message))
            result.success("Message sent: $message")
        } else {
            result.error("NO_ACTIVE_SESSION", "No USSD session is currently active", null)
        }
    }

    fun cancelSession(result: Result) {
        if (!isRunning) {
            result.error("NO_ACTIVE_SESSION", "No USSD session is currently active", null)
            return
        }
        fail("USSD session cancelled")
        result.success(null)
    }

    private fun startOverlay(message: String) {
        if (verifyOverlay()) {
            try {
                val intent = Intent(context, UssdOverlayService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                UssdOverlayService.updateMessage(message)
            } catch (e: Exception) {
                println("UssdMultiSession: Error starting overlay: ${e.message}")
            }
        }
    }
    
    private fun updateOverlay(message: String) {
        if (UssdOverlayService.isRunning()) {
            UssdOverlayService.updateMessage(message)
        }
    }
    
    private fun stopOverlay() {
        try {
            val intent = Intent(context, UssdOverlayService::class.java)
            context.stopService(intent)
        } catch (e: Exception) {
            println("UssdMultiSession: Error stopping overlay: ${e.message}")
        }
    }
    
    fun isSessionRunning(): Boolean = isRunning

    interface CallbackInvoke {
        fun responseInvoke(message: String)
        fun over(message: String)
        fun fail(message: String)
    }
}
