package com.icarus.snip

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.toColorInt

/**
 * A fullscreen, non-touchable overlay that draws a thin neon rectangle
 * to indicate the current OCR capture region.
 */
class CaptureRegionOverlay(
    context: Context,
    private val windowManager: WindowManager
) {

    private val overlayView: RegionView
    private val layoutParams: WindowManager.LayoutParams
    private var isAttached = false
    var isUserHidden: Boolean = false
        private set

    private val strokePaint = Paint().apply {
        color = "#50000000".toColorInt()
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 2f
        isAntiAlias = true
    }

    init {
        overlayView = RegionView(context)

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        overlayView.visibility = View.GONE
        windowManager.addView(overlayView, layoutParams)
        isAttached = true
    }

    fun updateRect(rect: Rect?) {
        overlayView.rect = rect
        overlayView.visibility = if (!isUserHidden && rect != null && !rect.isEmpty) View.VISIBLE else View.GONE
        overlayView.invalidate()
    }

    fun setUserHidden(hidden: Boolean) {
        isUserHidden = hidden
        val rect = overlayView.rect
        overlayView.visibility = if (!hidden && rect != null && !rect.isEmpty) View.VISIBLE else View.GONE
    }

    fun destroy() {
        if (isAttached) {
            try {
                windowManager.removeView(overlayView)
            } catch (_: IllegalArgumentException) { /* already removed */ }
            isAttached = false
        }
    }

    private inner class RegionView(context: Context) : View(context) {
        var rect: Rect? = null

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val r = rect ?: return
            canvas.drawRect(RectF(r), strokePaint)
        }
    }
}
