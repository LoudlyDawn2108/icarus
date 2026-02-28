package com.icarus.snip

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

class SelectionOverlayView(context: Context) : View(context) {

    var onRegionSelected: ((Rect) -> Unit)? = null

    private val dimPaint = Paint().apply {
        color = Color.argb(120, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private val rectStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#39FF14")
        style = Paint.Style.STROKE
        strokeWidth = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 3f, resources.displayMetrics
        )
    }

    private val rectFillPaint = Paint().apply {
        color = Color.argb(30, 57, 255, 20)
        style = Paint.Style.FILL
    }

    private var isDrawing = false
    private var startX = 0f
    private var startY = 0f
    private val currentRect = RectF()

    private val minSizePx = 20 // Minimum 20px selection rect (Metis guardrail)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.rawX
                startY = event.rawY
                isDrawing = true
                currentRect.setEmpty()
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDrawing) {
                    currentRect.set(
                        min(startX, event.rawX),
                        min(startY, event.rawY),
                        max(startX, event.rawX),
                        max(startY, event.rawY)
                    )
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (isDrawing) {
                    isDrawing = false
                    currentRect.set(
                        min(startX, event.rawX),
                        min(startY, event.rawY),
                        max(startX, event.rawX),
                        max(startY, event.rawY)
                    )

                    val rectWidth = currentRect.width().toInt()
                    val rectHeight = currentRect.height().toInt()

                    if (rectWidth >= minSizePx && rectHeight >= minSizePx) {
                        val result = Rect(
                            currentRect.left.toInt(),
                            currentRect.top.toInt(),
                            currentRect.right.toInt(),
                            currentRect.bottom.toInt()
                        )
                        onRegionSelected?.invoke(result)
                    }

                    currentRect.setEmpty()
                    invalidate()
                }
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!isDrawing || currentRect.isEmpty) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
            return
        }

        val left = currentRect.left
        val top = currentRect.top
        val right = currentRect.right
        val bottom = currentRect.bottom
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.drawRect(0f, 0f, w, top, dimPaint)
        canvas.drawRect(0f, bottom, w, h, dimPaint)
        canvas.drawRect(0f, top, left, bottom, dimPaint)
        canvas.drawRect(right, top, w, bottom, dimPaint)

        canvas.drawRect(currentRect, rectFillPaint)
        canvas.drawRect(currentRect, rectStrokePaint)
    }
}
