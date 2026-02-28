package com.icarus.snip

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class BufferWindow(private val context: Context, val bufferType: BufferType) {
    val rootView: LinearLayout
    private val textView: TextView
    private val scrollView: ScrollView

    init {
        rootView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC1A1A2E"))
                cornerRadius = dpToPx(12f)
            }
            elevation = dpToPx(8f)
        }

        // Drag handle
        val dragHandle = View(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#40FFFFFF"))
                cornerRadii = floatArrayOf(
                    dpToPx(12f), dpToPx(12f), dpToPx(12f), dpToPx(12f),
                    0f, 0f, 0f, 0f
                )
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(32f).toInt()
            )
        }

        var initialTouchX = 0f
        var initialTouchY = 0f
        var initialX = 0
        var initialY = 0

        dragHandle.setOnTouchListener { _, event ->
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    val lp = rootView.layoutParams as? WindowManager.LayoutParams
                    if (lp != null) {
                        initialX = lp.x
                        initialY = lp.y
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val lp = rootView.layoutParams as? WindowManager.LayoutParams ?: return@setOnTouchListener true
                    lp.x = initialX + (event.rawX - initialTouchX).toInt()
                    lp.y = initialY + (event.rawY - initialTouchY).toInt()
                    try {
                        wm.updateViewLayout(rootView, lp)
                    } catch (e: Exception) {
                        // View may not be attached
                    }
                }
            }
            true
        }

        textView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            val pad = dpToPx(12f).toInt()
            setPadding(pad, pad, pad, pad)
        }

        scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(textView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        rootView.addView(dragHandle)
        rootView.addView(scrollView)
    }

    fun updateText(text: String) {
        textView.text = text
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    fun getText(): String = textView.text.toString()

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)
    }
}
