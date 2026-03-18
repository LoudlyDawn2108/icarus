package com.icarus.snip

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class TextBufferWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val title: String,
    private val verticalPosition: VerticalPosition = VerticalPosition.CENTER
) {

    enum class VerticalPosition { TOP, BOTTOM, CENTER }

    companion object {
        private const val HANDLE_HEIGHT_DP = 36
        private const val WINDOW_WIDTH_RATIO = 0.85f
        private const val WINDOW_HEIGHT_RATIO = 0.4f
        private const val CORNER_RADIUS_DP = 16f
        private const val SEPARATOR = "\n────────────────\n"
        private const val EDGE_MARGIN_RATIO = 0.03f
    }

    private val rootLayout: LinearLayout
    private val textView: TextView
    private val scrollView: ScrollView
    private val layoutParams: WindowManager.LayoutParams
    private val buffer = StringBuilder()
    private val entries = mutableListOf<String>()

    private var isAttached = false
    private var visible = false

    // Drag tracking for the handle
    private var lastRawX = 0f
    private var lastRawY = 0f

    init {
        val density = context.resources.displayMetrics.density
        val screenWidth = context.resources.displayMetrics.widthPixels
        val screenHeight = context.resources.displayMetrics.heightPixels

        val handleHeightPx = (HANDLE_HEIGHT_DP * density).toInt()
        val cornerRadiusPx = CORNER_RADIUS_DP * density
        val paddingPx = (12 * density).toInt()

        // ── Root container ──
        val bgDrawable = GradientDrawable().apply {
            setColor(Color.parseColor("#1A1E1E1E"))
            cornerRadius = cornerRadiusPx
        }

        rootLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = bgDrawable
            clipChildren = true
            clipToPadding = true
        }

        // ── Drag handle ──
        val handleDrawable = GradientDrawable().apply {
            setColor(Color.parseColor("#1A333333"))
            cornerRadii = floatArrayOf(
                cornerRadiusPx, cornerRadiusPx,   // top-left
                cornerRadiusPx, cornerRadiusPx,   // top-right
                0f, 0f,                            // bottom-right
                0f, 0f                             // bottom-left
            )
        }

        val titleView = TextView(context).apply {
            text = title
            setTextColor(Color.parseColor("#33FFFFFF"))
            textSize = 12f
            gravity = Gravity.CENTER
            background = handleDrawable
            setPadding(paddingPx, 0, paddingPx, 0)
        }

        titleView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - lastRawX
                    val dy = event.rawY - lastRawY
                    layoutParams.x += dx.toInt()
                    layoutParams.y += dy.toInt()
                    windowManager.updateViewLayout(rootLayout, layoutParams)
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    true
                }
                else -> false
            }
        }

        rootLayout.addView(titleView, LinearLayout.LayoutParams(MATCH_PARENT, handleHeightPx))

        // ── ScrollView + TextView ──
        textView = TextView(context).apply {
            setTextColor(Color.parseColor("#55FFFFFF"))
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
        }

        scrollView = ScrollView(context).apply {
            addView(textView, LinearLayout.LayoutParams(MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        rootLayout.addView(scrollView, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // ── WindowManager LayoutParams ──
        val windowWidth = (screenWidth * WINDOW_WIDTH_RATIO).toInt()
        val windowHeight = (screenHeight * WINDOW_HEIGHT_RATIO).toInt()
        val edgeMargin = (screenHeight * EDGE_MARGIN_RATIO).toInt()

        val defaultY = when (verticalPosition) {
            VerticalPosition.TOP -> edgeMargin
            VerticalPosition.BOTTOM -> screenHeight - windowHeight - edgeMargin
            VerticalPosition.CENTER -> (screenHeight - windowHeight) / 2
        }

        layoutParams = WindowManager.LayoutParams(
            windowWidth,
            windowHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenWidth - windowWidth) / 2
            y = defaultY
        }

        // Add to WindowManager but hidden initially
        rootLayout.visibility = View.GONE
        windowManager.addView(rootLayout, layoutParams)
        isAttached = true
    }

    fun show() {
        if (isAttached) {
            rootLayout.visibility = View.VISIBLE
            visible = true
        }
    }

    fun hide() {
        if (isAttached) {
            rootLayout.visibility = View.GONE
            visible = false
        }
    }

    fun isVisible(): Boolean = visible

    fun appendText(text: String) {
        entries.add(text)
        if (buffer.isNotEmpty()) {
            buffer.append(SEPARATOR)
        }
        buffer.append(text)
        textView.text = buffer.toString()
        // Auto-scroll to bottom
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    fun getText(): String = buffer.toString()

    fun undoLast() {
        if (entries.isEmpty()) return
        entries.removeAt(entries.lastIndex)
        rebuildBuffer()
    }

    fun clearText() {
        entries.clear()
        rebuildBuffer()
    }

    private fun rebuildBuffer() {
        buffer.clear()
        entries.forEachIndexed { index, entry ->
            if (index > 0) buffer.append(SEPARATOR)
            buffer.append(entry)
        }
        textView.text = buffer.toString()
    }

    fun destroy() {
        if (isAttached) {
            try {
                windowManager.removeView(rootLayout)
            } catch (_: IllegalArgumentException) { /* already removed */ }
            isAttached = false
        }
    }
}
