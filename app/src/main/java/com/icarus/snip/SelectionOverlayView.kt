package com.icarus.snip

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min
import androidx.core.graphics.toColorInt

class SelectionOverlayView(
    context: Context,
    private val onSelectionComplete: (Rect) -> Unit
) : View(context) {

    companion object {
        fun createLayoutParams(): WindowManager.LayoutParams {
            return WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
        }
    }

    // Paints
    // Only the stroke rectangle — no dim, no cutout
    private val strokePaint = Paint().apply {
        color = "#55000000".toColorInt() // Neon cyan
        style = Paint.Style.STROKE
        strokeWidth = 4f
        isAntiAlias = true
    }

    // Touch state
    private var startX = 0f
    private var startY = 0f
    private var endX = 0f
    private var endY = 0f
    private var isDrawing = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                endX = startX
                endY = startY
                isDrawing = true
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                endX = event.x
                endY = event.y
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                isDrawing = false

                val left = min(startX, endX).toInt()
                val top = min(startY, endY).toInt()
                val right = max(startX, endX).toInt()
                val bottom = max(startY, endY).toInt()

                // Only trigger if the selection has meaningful size
                if (right - left > 10 && bottom - top > 10) {
                    onSelectionComplete(Rect(left, top, right, bottom))
                } else {
                    // Too small — dismiss without capturing
                    onSelectionComplete(Rect(0, 0, 0, 0)) // Signal no-op handled by service
                }
                return true
            }
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!isDrawing && startX == 0f && startY == 0f) return

        // Compute the selection rectangle
        val selRect = RectF(
            min(startX, endX),
            min(startY, endY),
            max(startX, endX),
            max(startY, endY)
        )

        // Draw only the neon stroke border
        canvas.drawRect(selRect, strokePaint)
    }
}
