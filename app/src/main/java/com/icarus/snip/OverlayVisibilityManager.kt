package com.icarus.snip

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

class OverlayVisibilityManager(
    context: Context,
    private val windowManager: WindowManager
) {

    private val components = mutableListOf<VisibilityControllable>()

    var isShown = false
        private set

    private val sentinelView: View
    private val sentinelParams: WindowManager.LayoutParams

    init {
        sentinelView = object : View(context) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    toggle()
                }
                return super.onTouchEvent(event)
            }
        }

        sentinelParams = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0f
        }

        windowManager.addView(sentinelView, sentinelParams)
    }

    fun register(component: VisibilityControllable) {
        components.add(component)
    }

    fun toggle() {
        if (isShown) forceHide() else forceShow()
    }

    fun forceShow() {
        if (isShown) return
        isShown = true
        components.forEach { it.showOverlay() }
    }

    fun forceHide() {
        isShown = false
        components.forEach { it.hideOverlay() }
    }

    fun destroy() {
        try {
            windowManager.removeView(sentinelView)
        } catch (_: IllegalArgumentException) { /* already removed */ }
    }
}
