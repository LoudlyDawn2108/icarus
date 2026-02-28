package com.icarus.snip

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.view.View
import android.view.WindowManager
import android.view.Gravity
import android.graphics.PixelFormat
import android.util.Log
import android.util.TypedValue
import androidx.core.app.NotificationCompat

class SnipService : Service() {

    companion object {
        const val CHANNEL_ID = "icarus_capture"
        const val NOTIFICATION_ID = 1001
        const val KEY_RESULT_CODE = "result_code"
        const val KEY_RESULT_DATA = "result_data"
        const val ACTION_STOP = "com.icarus.snip.ACTION_STOP"
        private const val TAG = "Icarus"
    }

    private lateinit var windowManager: WindowManager
    private val overlayViews = mutableListOf<View>()
    private var joystickView: JoystickView? = null
    private var captureEngine: CaptureEngine? = null
    private var isCapturing = false
    private val ocrBuffer = StringBuilder()
    private var ocrProcessor: OcrProcessor? = null
    private var ocrBufferWindow: BufferWindow? = null
    private var fetchBufferWindow: BufferWindow? = null
    private var ocrBufferVisible = false
    private var fetchBufferVisible = false
    private val savedOverlayParams = mutableMapOf<View, WindowManager.LayoutParams>()

    var resultCode: Int = 0
        private set
    var resultData: Intent? = null
        private set

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent.action == ACTION_STOP) {
            teardown()
            stopSelf()
            return START_NOT_STICKY
        }

        val code = intent.getIntExtra(KEY_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val data: Intent? = intent.getParcelableExtra(KEY_RESULT_DATA)

        if (code != 0 && data != null) {
            startCapture(code, data)
        } else {
            Log.e(TAG, "Invalid result code or data")
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        startForeground(NOTIFICATION_ID, buildNotification())

        this.resultCode = resultCode
        this.resultData = data

        showJoystick()
        captureEngine = CaptureEngine(this)
        captureEngine!!.initialize(resultCode, data)
        ocrProcessor = OcrProcessor()
    }

    private fun showJoystick() {
        val joystick = JoystickView(this)
        joystickView = joystick

        joystick.onJoystickAction = { action ->
            when (action) {
                JoystickView.Action.TAP -> toggleBufferWindow(BufferType.OCR)
                JoystickView.Action.UP -> {
                    if (!isCapturing) {
                        isCapturing = true
                        joystickView?.isLocked = true
                        showSelectionOverlay()
                    }
                }
                JoystickView.Action.DOWN -> {
                    Log.d(TAG, "Fetch triggered")
                    fetchBufferWindow?.updateText("")  // TODO: implement fetch
                }
                JoystickView.Action.LEFT -> toggleBufferWindow(BufferType.FETCH)
                JoystickView.Action.RIGHT -> {
                    ocrBuffer.clear()
                    Log.d(TAG, "OCR buffer cleared")
                    if (ocrBufferVisible) ocrBufferWindow?.updateText("")
                }
            }
        }

        val sizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 56f, resources.displayMetrics
        ).toInt()

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        addOverlayView(joystick, params)
    }

    private fun showSelectionOverlay() {
        val overlay = SelectionOverlayView(this)
        overlay.onRegionSelected = { rect ->
            removeOverlayView(overlay)
            captureEngine?.captureRegion(rect) { bitmap ->
                if (bitmap != null) {
                    Log.d(TAG, "Captured region: ${bitmap.width}x${bitmap.height}")
                    ocrProcessor?.processImage(bitmap) { text ->
                        bitmap.recycle()
                        if (text.isNotBlank()) {
                            if (ocrBuffer.isNotEmpty()) ocrBuffer.append("\n---\n")
                            ocrBuffer.append(text.trim())
                            Log.d(TAG, "OCR result appended to buffer")
                            if (ocrBufferVisible) ocrBufferWindow?.updateText(ocrBuffer.toString())
                        }
                        isCapturing = false
                        joystickView?.isLocked = false
                    }
                } else {
                    Log.e(TAG, "Capture returned null bitmap")
                    isCapturing = false
                    joystickView?.isLocked = false
                }
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        addOverlayView(overlay, params)
    }

    private fun hideJoystick() {
        joystickView?.let {
            removeOverlayView(it)
            joystickView = null
        }
    }

    private fun buildNotification(): android.app.Notification {
        val relaunchIntent = Intent(this, SnipActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val relaunchPending = PendingIntent.getActivity(
            this, 0, relaunchIntent, PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SnipService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Icarus Active")
            .setContentText("Screen capture ready")
            .setContentIntent(relaunchPending)
            .addAction(0, "Stop", stopPending)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Icarus Capture",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    fun addOverlayView(view: View, params: WindowManager.LayoutParams) {
        windowManager.addView(view, params)
        overlayViews.add(view)
    }

    fun removeOverlayView(view: View) {
        try {
            if (view.isAttachedToWindow) {
                windowManager.removeView(view)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove overlay view", e)
        }
        overlayViews.remove(view)
    }

    fun hideAllOverlays() {
        savedOverlayParams.clear()
        val viewsCopy = overlayViews.toList()
        for (view in viewsCopy) {
            try {
                if (view.isAttachedToWindow) {
                    savedOverlayParams[view] = view.layoutParams as WindowManager.LayoutParams
                    windowManager.removeView(view)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error hiding overlay", e)
            }
        }
    }

    fun showAllOverlays() {
        for ((view, params) in savedOverlayParams) {
            try {
                windowManager.addView(view, params)
            } catch (e: Exception) {
                Log.w(TAG, "Error showing overlay", e)
            }
        }
        savedOverlayParams.clear()
    }

    fun getOcrBufferText(): String = ocrBuffer.toString()

    private fun showBufferWindow(type: BufferType) {
        val window = BufferWindow(this, type)
        val widthPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 300f, resources.displayMetrics
        ).toInt()
        val heightPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 400f, resources.displayMetrics
        ).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
        when (type) {
            BufferType.OCR -> {
                ocrBufferWindow = window
                window.updateText(ocrBuffer.toString())
                ocrBufferVisible = true
            }
            BufferType.FETCH -> {
                fetchBufferWindow = window
                window.updateText("")
                fetchBufferVisible = true
            }
        }
        addOverlayView(window.rootView, params)
    }

    private fun hideBufferWindow(type: BufferType) {
        when (type) {
            BufferType.OCR -> {
                ocrBufferWindow?.let { removeOverlayView(it.rootView) }
                ocrBufferWindow = null
                ocrBufferVisible = false
            }
            BufferType.FETCH -> {
                fetchBufferWindow?.let { removeOverlayView(it.rootView) }
                fetchBufferWindow = null
                fetchBufferVisible = false
            }
        }
    }

    private fun toggleBufferWindow(type: BufferType) {
        val isVisible = when (type) {
            BufferType.OCR -> ocrBufferVisible
            BufferType.FETCH -> fetchBufferVisible
        }
        if (isVisible) hideBufferWindow(type) else showBufferWindow(type)
    }

    fun onCaptureEngineStopped() {
        Log.w(TAG, "MediaProjection stopped by system")
        captureEngine = null
        isCapturing = false
        joystickView?.isLocked = false
    }

    private fun teardown() {
        val viewsCopy = overlayViews.toList()
        for (view in viewsCopy) {
            try {
                if (view.isAttachedToWindow) {
                    windowManager.removeView(view)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error removing view during teardown", e)
            }
        }
        overlayViews.clear()

        captureEngine?.release()
        ocrProcessor?.close()
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
