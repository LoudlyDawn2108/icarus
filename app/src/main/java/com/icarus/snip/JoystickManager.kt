package com.icarus.snip

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
    private val callback: Callback,
    private val visibilityManager: OverlayVisibilityManager
) : VisibilityControllable {

    interface Callback {
        fun onPullUp()
        fun onPullDown()
        fun onPullLeft()
        fun onPullRight()
        fun onTap()
        fun onFlickUp()
    }

    companion object {
        private const val TAP_THRESHOLD = 15f
        private const val FLICK_MIN_THRESHOLD = 30f
        private const val TRIGGER_THRESHOLD = 150f
        private const val MAX_TAP_DURATION = 200L
        private const val DIRECTION_RATIO = 1.5f
        private const val JOYSTICK_SIZE_DP = 48
    }

    private val joystickView: View
    private val guideView: GuideCirclesView
    private val layoutParams: WindowManager.LayoutParams
    private val guideLayoutParams: WindowManager.LayoutParams
    private val density: Float
    private val defaultDrawable: GradientDrawable
    private val activeDrawable: GradientDrawable
    private val requestingDrawable: GradientDrawable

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

        // Active drawable: to indicate selection mode
        activeDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((2 * density).toInt(), "#20AAAAAA".toColorInt())
        }

        // Requesting drawable: blue to indicate API request in progress
        requestingDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((2 * density).toInt(), "#2040A0FF".toColorInt())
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

        // Guide circle view — outer ring sized to match TRIGGER_THRESHOLD
        val outerRadiusPx = TRIGGER_THRESHOLD.toInt()
        val guideSizePx = outerRadiusPx * 2

        guideView = GuideCirclesView(context, outerRadiusPx.toFloat(), density)
        guideView.visibility = View.GONE

        guideLayoutParams = WindowManager.LayoutParams(
            guideSizePx,
            guideSizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = anchorX + sizePx / 2 - outerRadiusPx
            y = anchorY + sizePx / 2 - outerRadiusPx
        }

        windowManager.addView(guideView, guideLayoutParams)
        joystickView.setOnTouchListener(::onTouch)
        windowManager.addView(joystickView, layoutParams)
        hideOverlay()
    }

    override fun showOverlay() {
        joystickView.visibility = View.VISIBLE
    }

    override fun hideOverlay() {
        joystickView.visibility = View.INVISIBLE
    }

    @Suppress("ClickableViewAccessibility")
    private fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                visibilityManager.forceShow()
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                touchStartTime = SystemClock.elapsedRealtime()
                guideView.visibility = View.VISIBLE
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
                guideView.visibility = View.GONE

                val deltaX = event.rawX - downRawX
                val deltaY = event.rawY - downRawY
                val totalDistance = hypot(deltaX, deltaY)
                val timeElapsed = SystemClock.elapsedRealtime() - touchStartTime

                when {
                    // Branch A: Tap
                    totalDistance < TAP_THRESHOLD && timeElapsed < MAX_TAP_DURATION -> {
                        callback.onTap()
                    }
                    // Branch B: Directional pull (full swipe)
                    totalDistance > TRIGGER_THRESHOLD -> {
                        when {
                            abs(deltaY) > DIRECTION_RATIO * abs(deltaX) && deltaY < 0 -> callback.onPullUp()
                            abs(deltaY) > DIRECTION_RATIO * abs(deltaX) && deltaY > 0 -> callback.onPullDown()
                            abs(deltaX) > DIRECTION_RATIO * abs(deltaY) && deltaX < 0 -> callback.onPullLeft()
                            abs(deltaX) > DIRECTION_RATIO * abs(deltaY) && deltaX > 0 -> callback.onPullRight()
                            // Ambiguous diagonal — do nothing
                        }
                    }
                    // Branch C: Short flick (between thresholds)
                    totalDistance > FLICK_MIN_THRESHOLD -> {
                        // Only detect upward flick for region change
                        if (abs(deltaY) > DIRECTION_RATIO * abs(deltaX) && deltaY < 0) {
                            callback.onFlickUp()
                        }
                    }
                }

                // Always snap back to anchor
                layoutParams.x = anchorX
                layoutParams.y = anchorY
                windowManager.updateViewLayout(joystickView, layoutParams)
                visibilityManager.forceHide()
                return true
            }
        }
        return false
    }

    fun setSelectionMode(active: Boolean) {
        joystickView.background = if (active) activeDrawable else defaultDrawable
    }

    fun setRequestingMode(active: Boolean) {
        joystickView.background = if (active) requestingDrawable else defaultDrawable
    }

    fun destroy() {
        try { windowManager.removeView(guideView) } catch (_: IllegalArgumentException) {}
        try { windowManager.removeView(joystickView) } catch (_: IllegalArgumentException) {}
    }

    /**
     * A view that draws two concentric circle outlines centered on itself,
     * indicating the tap zone (inner) and pull zone (outer) boundaries.
     */
    private class GuideCirclesView(
        context: Context,
        private val outerRadius: Float,
        density: Float
    ) : View(context) {

        private val outerPaint = Paint().apply {
            color = "#15FFFFFF".toColorInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
            isAntiAlias = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawCircle(width / 2f, height / 2f, outerRadius, outerPaint)
        }
    }
}
