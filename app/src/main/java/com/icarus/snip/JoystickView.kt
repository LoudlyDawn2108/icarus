package com.icarus.snip

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

class JoystickView(context: Context) : View(context) {

    enum class Action { TAP, UP, DOWN, LEFT, RIGHT }

    var onJoystickAction: ((Action) -> Unit)? = null
    var isLocked: Boolean = false

    private val tapThresholdPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 8f, resources.displayMetrics
    )
    private val pullThresholdPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 80f, resources.displayMetrics
    )
    private val TAP_MAX_DURATION_MS = 200L

    private var anchorRawX = 0f
    private var anchorRawY = 0f
    private var downTimestamp = 0L

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(64, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1.5f, resources.displayMetrics
        )
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(16, 255, 255, 255)
        style = Paint.Style.FILL
    }

    init {
        setOnTouchListener { _, event ->
            if (isLocked) return@setOnTouchListener true

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    anchorRawX = event.rawX
                    anchorRawY = event.rawY
                    downTimestamp = System.currentTimeMillis()
                }
                MotionEvent.ACTION_UP -> {
                    val deltaX = event.rawX - anchorRawX
                    val deltaY = event.rawY - anchorRawY
                    val distance = hypot(deltaX.toDouble(), deltaY.toDouble()).toFloat()
                    val elapsed = System.currentTimeMillis() - downTimestamp

                    when {
                        distance <= tapThresholdPx && elapsed <= TAP_MAX_DURATION_MS -> {
                            onJoystickAction?.invoke(Action.TAP)
                        }
                        distance >= pullThresholdPx -> {
                            val action = if (abs(deltaX) > abs(deltaY)) {
                                if (deltaX < 0) Action.LEFT else Action.RIGHT
                            } else {
                                if (deltaY < 0) Action.UP else Action.DOWN
                            }
                            onJoystickAction?.invoke(action)
                        }
                    }
                }
            }
            true
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = (minOf(width, height) / 2f) - strokePaint.strokeWidth
        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }
}
