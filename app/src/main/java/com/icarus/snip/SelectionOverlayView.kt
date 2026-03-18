package com.icarus.snip

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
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

        private const val TAP_SLOP = 20f
    }

    private enum class State { WAITING_FIRST_TAP, WAITING_SECOND_TAP }

    // Paints
    private val strokePaint = Paint().apply {
        color = "#55000000".toColorInt()
        style = Paint.Style.STROKE
        strokeWidth = 4f
        isAntiAlias = true
    }

    private val markerPaint = Paint().apply {
        color = "#55000000".toColorInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
    }

    private var state = State.WAITING_FIRST_TAP

    private var firstTapX = 0f
    private var firstTapY = 0f

    // Track touch-down position to distinguish tap from drag
    private var downX = 0f
    private var downY = 0f

    private var currentX = 0f
    private var currentY = 0f
    private var isSecondTouchActive = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (state) {
            State.WAITING_FIRST_TAP -> handleFirstTap(event)
            State.WAITING_SECOND_TAP -> handleSecondTap(event)
        }
        return true
    }

    private fun handleFirstTap(event: MotionEvent) {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_UP -> {
                val dx = abs(event.x - downX)
                val dy = abs(event.y - downY)
                if (dx < TAP_SLOP && dy < TAP_SLOP) {
                    firstTapX = event.x
                    firstTapY = event.y
                    state = State.WAITING_SECOND_TAP
                    invalidate()
                }
            }
        }
    }

    private fun handleSecondTap(event: MotionEvent) {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                currentX = event.x
                currentY = event.y
                isSecondTouchActive = true
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                currentX = event.x
                currentY = event.y
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                isSecondTouchActive = false

                val left = min(firstTapX, event.x).toInt()
                val top = min(firstTapY, event.y).toInt()
                val right = max(firstTapX, event.x).toInt()
                val bottom = max(firstTapY, event.y).toInt()

                if (right - left > 10 && bottom - top > 10) {
                    onSelectionComplete(Rect(left, top, right, bottom))
                } else {
                    // Too small — dismiss without capturing
                    onSelectionComplete(Rect(0, 0, 0, 0))
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        when (state) {
            State.WAITING_FIRST_TAP -> { }
            State.WAITING_SECOND_TAP -> {
                drawCrosshair(canvas, firstTapX, firstTapY)

                if (isSecondTouchActive) {
                    val selRect = RectF(
                        min(firstTapX, currentX),
                        min(firstTapY, currentY),
                        max(firstTapX, currentX),
                        max(firstTapY, currentY)
                    )
                    canvas.drawRect(selRect, strokePaint)
                }
            }
        }
    }

    private fun drawCrosshair(canvas: Canvas, x: Float, y: Float) {
        val armLength = 20f
        canvas.drawLine(x - armLength, y, x + armLength, y, markerPaint)
        canvas.drawLine(x, y - armLength, x, y + armLength, markerPaint)
        canvas.drawCircle(x, y, 6f, markerPaint)
    }
}
