package com.kavina.ussd_launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import io.flutter.plugin.common.MethodChannel.Result

/**
 * Drives one multi-step USSD session at a time.
 *
 * Scripted mode: the options are sent automatically, then the session ends once
 * the final response has been captured.
 *
 * Interactive mode: any initial options are sent automatically, then the session
 * stays open and the application answers with [sendMessage]. It ends on a dialog
 * without input field, on [cancelSession], or on timeout.
 *
 * Everything here runs on the main thread.
 */
class UssdMultiSession(private val context: Context) {

    class Request(
        val code: String,
        val simSlot: Int,
        val options: List<String>,
        val interactive: Boolean,
        val overlayMessage: String?,
        val initialDelayMs: Long,
        val optionDelayMs: Long
    )

    interface Listener {
        /** A dialog the application should know about. */
        fun onDialog(message: String, expectsInput: Boolean)
        fun onCompleted()
        fun onFailed(message: String)
    }

    companion object {
        const val DEFAULT_INITIAL_DELAY_MS = 3_000L
        const val DEFAULT_OPTION_DELAY_MS = 2_500L
        private const val DEFAULT_OVERLAY_MESSAGE = "Opération USSD en cours..."

        private const val REPLY_TIMEOUT_MS = 20_000L
        private const val FINAL_CAPTURE_DELAY_MS = 2_000L
        private const val FINAL_RESPONSE_TIMEOUT_MS = 15_000L
        private const val POLL_INTERVAL_MS = 500L
        /** Interactive mode: maximum wait for the network to answer. */
        private const val DIALOG_TIMEOUT_MS = 45_000L
        /** Interactive mode: maximum wait for the application to reply. */
        private const val APP_REPLY_TIMEOUT_MS = 180_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private val optionsQueue = ArrayDeque<String>()
    private var listener: Listener? = null
    private var request: Request? = null
    private var sessionId = 0
    private var responsesBeforeLastSend = 0
    private var replyInFlight = false
    private var appReplyResult: Result? = null
    private var idleTimeout: Runnable? = null

    fun isSessionRunning(): Boolean = request != null

    fun start(newRequest: Request, newListener: Listener) {
        if (isSessionRunning()) {
            newListener.onFailed("A USSD session is already running")
            return
        }
        request = newRequest
        listener = newListener
        optionsQueue.clear()
        optionsQueue.addAll(newRequest.options)
        replyInFlight = false

        println("UssdMultiSession: Starting ${if (newRequest.interactive) "interactive" else "scripted"} session: " +
            "${newRequest.code}, SIM slot ${newRequest.simSlot}, ${newRequest.options.size} option(s)")

        UssdAccessibilityService.startSession { message, expectsInput -> onDialog(message, expectsInput) }
        responsesBeforeLastSend = UssdAccessibilityService.responseCount

        try {
            val uri = Uri.parse("tel:" + newRequest.code.replace("#", Uri.encode("#")))
            context.startActivity(getActionCallIntent(uri, newRequest.simSlot))
        } catch (e: Exception) {
            fail("DIAL_ERROR: ${e.message}")
            return
        }

        newRequest.overlayMessage?.let { UssdAccessibilityService.showOverlay(it.ifEmpty { DEFAULT_OVERLAY_MESSAGE }) }

        if (newRequest.interactive && optionsQueue.isEmpty()) {
            armIdleTimeout(DIALOG_TIMEOUT_MS, "No USSD response received")
        } else {
            handler.postDelayed({ sendNextOption() }, newRequest.initialDelayMs)
        }
    }

    /** Answer the dialog currently displayed (interactive mode only). */
    fun sendMessage(message: String, result: Result) {
        val current = request
        when {
            current == null || !current.interactive ->
                result.error("NO_ACTIVE_SESSION", "No interactive USSD session is currently active", null)
            replyInFlight || optionsQueue.isNotEmpty() ->
                result.error("SESSION_BUSY", "A reply is already being sent", null)
            else -> {
                appReplyResult = result
                clearIdleTimeout()
                reply(message) { sent ->
                    appReplyResult = null
                    // The session stays open on failure so the application can retry or cancel
                    armIdleTimeout(
                        if (sent) DIALOG_TIMEOUT_MS else APP_REPLY_TIMEOUT_MS,
                        if (sent) "No USSD response received" else "No reply could be sent"
                    )
                    if (sent) result.success(null)
                    else result.error("USSD_FAILED", "Could not send the reply: no USSD input dialog", null)
                }
            }
        }
    }

    fun cancelSession(result: Result? = null) {
        val current = request
        if (current == null) {
            result?.error("NO_ACTIVE_SESSION", "No USSD session is currently active", null)
            return
        }
        // Cancelling is the normal way to leave an interactive session
        if (current.interactive) complete() else fail("USSD session cancelled")
        result?.success(null)
    }

    private fun onDialog(message: String, expectsInput: Boolean) {
        val current = request ?: return
        // Dialogs that the script is about to answer are not the application's business
        val answeredByScript = expectsInput && (replyInFlight || optionsQueue.isNotEmpty())
        if (!answeredByScript) listener?.onDialog(message, expectsInput)

        if (!current.interactive) return
        if (!expectsInput) {
            complete()
        } else if (!answeredByScript) {
            armIdleTimeout(APP_REPLY_TIMEOUT_MS, "The application did not reply in time")
        }
    }

    private fun reply(message: String, onResult: (Boolean) -> Unit) {
        replyInFlight = true
        val session = sessionId
        var done = false
        val finish = { sent: Boolean ->
            // Ignore late answers, including those from a session that already ended
            if (!done && session == sessionId) {
                done = true
                replyInFlight = false
                onResult(sent)
            }
        }
        val timeout = Runnable { finish(false) }
        handler.postDelayed(timeout, REPLY_TIMEOUT_MS)
        UssdAccessibilityService.sendReply(message) { sent ->
            handler.removeCallbacks(timeout)
            finish(sent)
        }
    }

    private fun sendNextOption() {
        val current = request ?: return
        val option = optionsQueue.removeFirstOrNull()
        if (option == null) {
            handler.postDelayed({
                awaitFinalResponse(FINAL_RESPONSE_TIMEOUT_MS)
            }, current.optionDelayMs + FINAL_CAPTURE_DELAY_MS)
            return
        }

        val step = current.options.size - optionsQueue.size
        println("UssdMultiSession: Sending option $step/${current.options.size}")
        reply(option) { sent ->
            if (!sent) {
                fail("Could not send option $step/${current.options.size}: no USSD input dialog")
                return@reply
            }
            responsesBeforeLastSend = UssdAccessibilityService.responseCount
            if (current.interactive && optionsQueue.isEmpty()) {
                armIdleTimeout(DIALOG_TIMEOUT_MS, "No USSD response received")
            } else {
                handler.postDelayed({ sendNextOption() }, current.optionDelayMs)
            }
        }
    }

    /** Scripted mode: succeed only if a message was captured after the last option. */
    private fun awaitFinalResponse(remainingMs: Long) {
        when {
            UssdAccessibilityService.responseCount > responsesBeforeLastSend -> complete()
            remainingMs <= 0 -> fail("No USSD response received")
            else -> handler.postDelayed({
                awaitFinalResponse(remainingMs - POLL_INTERVAL_MS)
            }, POLL_INTERVAL_MS)
        }
    }

    private fun armIdleTimeout(delayMs: Long, message: String) {
        clearIdleTimeout()
        idleTimeout = Runnable { fail(message) }.also { handler.postDelayed(it, delayMs) }
    }

    private fun clearIdleTimeout() {
        idleTimeout?.let { handler.removeCallbacks(it) }
        idleTimeout = null
    }

    private fun complete() {
        endSession()?.onCompleted()
    }

    private fun fail(message: String) {
        println("UssdMultiSession: Session failed: $message")
        endSession()?.onFailed(message)
    }

    /** Releases everything and returns the listener that still has to be answered. */
    private fun endSession(): Listener? {
        if (!isSessionRunning()) return null
        val current = listener
        request = null
        listener = null
        sessionId++
        handler.removeCallbacksAndMessages(null)
        idleTimeout = null
        appReplyResult?.error("NO_ACTIVE_SESSION", "The USSD session ended", null)
        appReplyResult = null
        UssdAccessibilityService.endSession()
        return current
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
}
