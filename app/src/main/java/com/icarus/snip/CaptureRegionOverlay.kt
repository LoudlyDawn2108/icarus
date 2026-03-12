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
) : VisibilityControllable {

    private val overlayView: RegionView
    private val layoutParams: WindowManager.LayoutParams
    private var isAttached = false
    private var hasValidRect = false

    private val strokePaint = Paint().apply {
        color = "#50AAAAAA".toColorInt()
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

        overlayView.visibility = View.INVISIBLE
        windowManager.addView(overlayView, layoutParams)
        isAttached = true
    }

    override fun showOverlay() {
        if (hasValidRect) overlayView.visibility = View.VISIBLE
    }

    override fun hideOverlay() {
        overlayView.visibility = View.INVISIBLE
    }

    fun updateRect(rect: Rect?) {
        hasValidRect = rect != null && !rect.isEmpty
        overlayView.rect = rect
        if (!hasValidRect) overlayView.visibility = View.INVISIBLE
        overlayView.invalidate()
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
