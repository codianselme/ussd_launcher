package com.kavina.ussd_launcher

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Loading screen that hides the USSD dialogs. It is an accessibility overlay: it
 * is drawn above system windows and needs no "draw over other apps" permission.
 */
internal class UssdOverlay(private val service: AccessibilityService) {

    private var view: View? = null

    fun show(message: String) {
        // TYPE_ACCESSIBILITY_OVERLAY requires Android 5.1
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) return
        hide()

        val layout = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            background = GradientDrawable().apply { setColor(Color.parseColor("#F5F5F5")) }
        }
        layout.addView(ProgressBar(service).apply { isIndeterminate = true }, wrap(bottom = 32))
        layout.addView(text("USSD en cours", 20f, "#1976D2"), wrap(bottom = 16))
        layout.addView(text(message, 16f, "#424242"), wrap())
        layout.addView(text("Veuillez patienter...", 14f, "#757575"), wrap(top = 24))

        // Not focusable, so the USSD dialog underneath stays the active window
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        try {
            windowManager().addView(layout, params)
            view = layout
            println("UssdOverlay: displayed")
        } catch (e: Exception) {
            println("UssdOverlay: Error displaying overlay: ${e.message}")
        }
    }

    fun hide() {
        val current = view ?: return
        view = null
        try {
            windowManager().removeView(current)
            println("UssdOverlay: removed")
        } catch (e: Exception) {
            println("UssdOverlay: Error removing overlay: ${e.message}")
        }
    }

    private fun windowManager() =
        service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager

    private fun text(value: String, size: Float, color: String) = TextView(service).apply {
        text = value
        textSize = size
        setTextColor(Color.parseColor(color))
        gravity = Gravity.CENTER
    }

    private fun wrap(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = top
        bottomMargin = bottom
    }
}
