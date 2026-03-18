package com.icarus.snip

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

class ToggleButtonsOverlay(
    context: Context,
    private val windowManager: WindowManager,
    private val onJoystickToggle: () -> Unit,
    private val onCaptureRegionToggle: () -> Unit
) {

    private val joystickButton: View
    private val captureRegionButton: View
    private val joystickButtonParams: WindowManager.LayoutParams
    private val captureRegionButtonParams: WindowManager.LayoutParams

    init {
        val density = context.resources.displayMetrics.density
        val screenHeight = context.resources.displayMetrics.heightPixels
        val sizePx = (32 * density).toInt()
        val gapPx = (24 * density).toInt()
        val marginLeftPx = (12 * density).toInt()
        val bottomOffsetPx = 400

        val buttonDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.argb(20, 255, 255, 255))
        }

        captureRegionButton = View(context).apply {
            background = buttonDrawable
        }
        val captureRegionButtonY = screenHeight - bottomOffsetPx - sizePx

        captureRegionButtonParams = createLayoutParams(sizePx).apply {
            x = marginLeftPx
            y = captureRegionButtonY
        }

        joystickButton = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.argb(20, 255, 255, 255))
            }
        }
        val joystickButtonY = captureRegionButtonY - gapPx - sizePx

        joystickButtonParams = createLayoutParams(sizePx).apply {
            x = marginLeftPx
            y = joystickButtonY
        }

        setupTouchListener(joystickButton, sizePx, onJoystickToggle)
        setupTouchListener(captureRegionButton, sizePx, onCaptureRegionToggle)

        windowManager.addView(captureRegionButton, captureRegionButtonParams)
        windowManager.addView(joystickButton, joystickButtonParams)
    }

    private fun createLayoutParams(sizePx: Int): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
    }

    @Suppress("ClickableViewAccessibility")
    private fun setupTouchListener(view: View, sizePx: Int, action: () -> Unit) {
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP &&
                event.x >= 0 && event.x <= sizePx &&
                event.y >= 0 && event.y <= sizePx
            ) {
                action()
            }
            true
        }
    }

    fun destroy() {
        try { windowManager.removeView(joystickButton) } catch (_: IllegalArgumentException) {}
        try { windowManager.removeView(captureRegionButton) } catch (_: IllegalArgumentException) {}
    }
}
