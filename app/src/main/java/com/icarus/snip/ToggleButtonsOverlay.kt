package com.icarus.snip

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.toColorInt

class ToggleButtonsOverlay(
    context: Context,
    private val windowManager: WindowManager,
    private val onToggleAll: () -> Unit
) {

    private val toggleButton: View
    private val toggleButtonParams: WindowManager.LayoutParams

    init {
        val density = context.resources.displayMetrics.density
        val screenHeight = context.resources.displayMetrics.heightPixels
        val sizePx = (32 * density).toInt()
        val marginLeftPx = (12 * density).toInt()
        val bottomOffsetPx = 400

        toggleButton = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor("#20000000".toColorInt())
            }
        }

        toggleButtonParams = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = marginLeftPx
            y = screenHeight - bottomOffsetPx - sizePx
        }

        toggleButton.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP &&
                event.x >= 0 && event.x <= sizePx &&
                event.y >= 0 && event.y <= sizePx
            ) {
                onToggleAll()
            }
            true
        }

        windowManager.addView(toggleButton, toggleButtonParams)
    }

    fun destroy() {
        try { windowManager.removeView(toggleButton) } catch (_: IllegalArgumentException) {}
    }
}
