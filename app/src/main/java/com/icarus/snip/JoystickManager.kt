package com.icarus.snip

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot
import androidx.core.graphics.toColorInt

class JoystickManager(
    private val context: Context,
    private val windowManager: WindowManager,
    private val callback: Callback
) {

    interface Callback {
        fun onPullUp()
        fun onPullDown()
        fun onPullLeft()
        fun onPullRight()
        fun onTap()
    }

    companion object {
        private const val TAP_THRESHOLD = 15f
        private const val TRIGGER_THRESHOLD = 150f
        private const val MAX_TAP_DURATION = 200L
        private const val DIRECTION_RATIO = 1.5f
        private const val JOYSTICK_SIZE_DP = 48
    }

    private val joystickView: View
    private val layoutParams: WindowManager.LayoutParams
    private val density: Float
    private val defaultDrawable: GradientDrawable
    private val activeDrawable: GradientDrawable

    // Resting position
    private var anchorX: Int
    private var anchorY: Int

    // Touch tracking (never mutate downRawX/Y after ACTION_DOWN)
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var touchStartTime = 0L

    init {
        density = context.resources.displayMetrics.density
        val sizePx = (JOYSTICK_SIZE_DP * density).toInt()
        val screenWidth = context.resources.displayMetrics.widthPixels
        val screenHeight = context.resources.displayMetrics.heightPixels

        // Resting position: left side, vertically centered
        anchorX = (60 * density).toInt()
        anchorY = screenHeight / 2 - sizePx / 2

        // Default drawable: transparent circle with subtle grey border
        defaultDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((2 * density).toInt(), "#30000000".toColorInt())
        }

        // Active drawable: black filled circle to indicate selection mode
        activeDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((2 * density).toInt(), "#20AAAAAA".toColorInt())
        }

        joystickView = View(context).apply {
            background = defaultDrawable
        }

        layoutParams = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = anchorX
            y = anchorY
        }

        joystickView.setOnTouchListener(::onTouch)
        windowManager.addView(joystickView, layoutParams)
    }

    @Suppress("ClickableViewAccessibility")
    private fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                touchStartTime = SystemClock.elapsedRealtime()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastRawX
                val dy = event.rawY - lastRawY
                layoutParams.x += dx.toInt()
                layoutParams.y += dy.toInt()
                windowManager.updateViewLayout(joystickView, layoutParams)
                lastRawX = event.rawX
                lastRawY = event.rawY
                return true
            }

            MotionEvent.ACTION_UP -> {
                val deltaX = event.rawX - downRawX
                val deltaY = event.rawY - downRawY
                val totalDistance = hypot(deltaX, deltaY)
                val timeElapsed = SystemClock.elapsedRealtime() - touchStartTime

                when {
                    // Branch A: Tap
                    totalDistance < TAP_THRESHOLD && timeElapsed < MAX_TAP_DURATION -> {
                        callback.onTap()
                    }
                    // Branch B: Directional pull
                    totalDistance > TRIGGER_THRESHOLD -> {
                        when {
                            abs(deltaY) > DIRECTION_RATIO * abs(deltaX) && deltaY < 0 -> callback.onPullUp()
                            abs(deltaY) > DIRECTION_RATIO * abs(deltaX) && deltaY > 0 -> callback.onPullDown()
                            abs(deltaX) > DIRECTION_RATIO * abs(deltaY) && deltaX < 0 -> callback.onPullLeft()
                            abs(deltaX) > DIRECTION_RATIO * abs(deltaY) && deltaX > 0 -> callback.onPullRight()
                            // Ambiguous diagonal — do nothing
                        }
                    }
                    // Branch C: Between thresholds — cancel
                }

                // Always snap back to anchor
                layoutParams.x = anchorX
                layoutParams.y = anchorY
                windowManager.updateViewLayout(joystickView, layoutParams)
                return true
            }
        }
        return false
    }

    fun setSelectionMode(active: Boolean) {
        joystickView.background = if (active) activeDrawable else defaultDrawable
    }

    fun destroy() {
        try {
            windowManager.removeView(joystickView)
        } catch (_: IllegalArgumentException) { /* already removed */ }
    }
}
