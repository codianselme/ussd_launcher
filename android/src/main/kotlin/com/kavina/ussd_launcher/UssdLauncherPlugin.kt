package com.kavina.ussd_launcher

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.MethodChannel.MethodCallHandler
import io.flutter.plugin.common.MethodChannel.Result
import android.os.Handler
import android.os.Looper

class UssdLauncherPlugin : FlutterPlugin, MethodCallHandler {
    private lateinit var channel: MethodChannel
    private lateinit var context: Context
    private lateinit var ussdSessionUnique: UssdSessionUnique
    private lateinit var ussdMultiSession: UssdMultiSession

    companion object {
        private var methodChannel: MethodChannel? = null
        private val handler = Handler(Looper.getMainLooper())
    
        fun onUssdResult(result: String) {
            handler.post {
                println("UssdLauncherPlugin: Sending USSD result to Flutter: $result")
                methodChannel?.invokeMethod("onUssdMessageReceived", result)
            }
        }
    
        private fun setMethodChannel(channel: MethodChannel) {
            methodChannel = channel
        }
    }

    override fun onAttachedToEngine(flutterPluginBinding: FlutterPlugin.FlutterPluginBinding) {
        channel = MethodChannel(flutterPluginBinding.binaryMessenger, "ussd_launcher")
        channel.setMethodCallHandler(this)
        setMethodChannel(channel)
        context = flutterPluginBinding.applicationContext
        ussdSessionUnique = UssdSessionUnique(context)
        ussdMultiSession = UssdMultiSession(context)
    }

    override fun onMethodCall(call: MethodCall, result: Result) {
        when (call.method) {
            "sendUssdRequest" -> handleSendUssdRequest(call, result)
            "multisessionUssd" -> handleMultisessionUssd(call, result)
            "getSimCards" -> ussdSessionUnique.getSimCards(result)
            "isAccessibilityEnabled" -> result.success(isAccessibilityServiceEnabled())
            "openAccessibilitySettings" -> {
                openAccessibilitySettings()
                result.success(null)
            }
            "sendMessage" -> handleSendMessage(call, result)
            "cancelSession" -> ussdMultiSession.cancelSession(result)
            // Kept for compatibility: the overlay no longer needs any permission
            "isOverlayPermissionGranted" -> result.success(true)
            "openOverlaySettings" -> result.success(null)
            else -> result.notImplemented()
        }
    }

    private fun handleSendUssdRequest(call: MethodCall, result: Result) {
        // Android 8+ gets the response from TelephonyManager, without accessibility
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && !isAccessibilityServiceEnabled()) {
            openAccessibilitySettings()
            result.error(
                "ACCESSIBILITY_NOT_ENABLED", 
                "Please enable accessibility service for USSD Launcher", 
                null
            )
            return
        }
        
        val ussdCode = call.argument<String>("ussdCode")
        val subscriptionId = call.argument<Int>("subscriptionId") ?: -1
        
        if (ussdCode.isNullOrEmpty()) {
            result.error("INVALID_ARGUMENT", "USSD code is required", null)
            return
        }
        
        ussdSessionUnique.sendUssdRequest(ussdCode, subscriptionId, result)
    }

    private fun handleMultisessionUssd(call: MethodCall, result: Result) {
        if (!isAccessibilityServiceEnabled()) {
            openAccessibilitySettings()
            result.error(
                "ACCESSIBILITY_NOT_ENABLED", 
                "Please enable accessibility service for USSD Launcher", 
                null
            )
            return
        }

        val ussdCode = call.argument<String>("ussdCode")
        if (ussdCode.isNullOrEmpty()) {
            result.error("INVALID_ARGUMENT", "USSD code is required", null)
            return
        }

        val showOverlay = call.argument<Boolean>("showOverlay") ?: true
        val request = UssdMultiSession.Request(
            code = ussdCode,
            simSlot = call.argument<Int>("slotIndex") ?: 0,
            options = call.argument<List<String>>("options") ?: emptyList(),
            interactive = call.argument<Boolean>("interactive") ?: false,
            overlayMessage = if (showOverlay) call.argument<String>("overlayMessage") ?: "" else null,
            initialDelayMs = call.argument<Int>("initialDelayMs")?.toLong()
                ?: UssdMultiSession.DEFAULT_INITIAL_DELAY_MS,
            optionDelayMs = call.argument<Int>("optionDelayMs")?.toLong()
                ?: UssdMultiSession.DEFAULT_OPTION_DELAY_MS
        )

        ussdMultiSession.start(request, object : UssdMultiSession.Listener {
            override fun onDialog(message: String, expectsInput: Boolean) {
                handler.post {
                    methodChannel?.invokeMethod(
                        "onUssdDialog",
                        mapOf("message" to message, "expectsInput" to expectsInput)
                    )
                }
            }

            override fun onCompleted() {
                onUssdResult("SESSION_COMPLETED")
                // Posted so that the future completes after the messages are delivered
                handler.post { result.success(null) }
            }

            override fun onFailed(message: String) {
                handler.post { result.error("USSD_FAILED", message, null) }
            }
        })
    }

    private fun handleSendMessage(call: MethodCall, result: Result) {
        val message = call.argument<String>("message")
        if (message.isNullOrEmpty()) {
            result.error("INVALID_ARGUMENT", "Message is required", null)
            return
        }
        ussdMultiSession.sendMessage(message, result)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return try {
            val accessibilityEnabled = Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED, 
                0
            )
            
            if (accessibilityEnabled == 1) {
                val service = "${context.packageName}/${UssdAccessibilityService::class.java.canonicalName}"
                val settingValue = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
                settingValue?.contains(service) == true
            } else {
                false
            }
        } catch (e: Exception) {
            println("UssdLauncherPlugin: Error checking accessibility: ${e.message}")
            false
        }
    }

    private fun openAccessibilitySettings() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(intent)
        } catch (e: Exception) {
            println("UssdLauncherPlugin: Error opening accessibility settings: ${e.message}")
        }
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        // Never leave the overlay on screen without an application behind it
        ussdMultiSession.cancelSession()
        channel.setMethodCallHandler(null)
        methodChannel = null
        ussdSessionUnique.dispose()
    }
}