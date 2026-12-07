package com.icarus.snip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.widget.Toast

class SnipService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"
        const val CHANNEL_ID = "snip_channel"
        const val NOTIFICATION_ID = 1
        private const val TAG = "SnipService"

        @Volatile
        var isRunning = false
            private set
    }

    private lateinit var windowManager: WindowManager
    private lateinit var handler: Handler

    private lateinit var joystickManager: JoystickManager
    private lateinit var ocrBufferWindow: TextBufferWindow
    private lateinit var apiResultWindow: TextBufferWindow
    private lateinit var captureEngine: CaptureEngine
    private lateinit var ocrProcessor: OcrProcessor
    private lateinit var apiClient: GeminiApiClient
    private lateinit var captureRegionOverlay: CaptureRegionOverlay
    private lateinit var toggleButtonsOverlay: ToggleButtonsOverlay

    private var selectionOverlay: SelectionOverlayView? = null
    private var isInitialized = false
    private var isRequesting = false
    private var savedCaptureRect: Rect? = null
    private var lastPullRightTime = 0L
    private var overlaysVisible = true
    private var buffersWereVisible = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        handler = Handler(Looper.getMainLooper())
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Handle stop action from notification
        if (intent.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }

        // ── Notification channel + foreground notification ──
        createNotificationChannel()
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        // ── Extract MediaProjection data ──
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Int.MIN_VALUE)
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode == Int.MIN_VALUE || data == null) {
            Log.e(TAG, "Missing MediaProjection data (resultCode=$resultCode, data=$data), stopping.")
            stopSelf()
            return START_NOT_STICKY
        }
        Log.d(TAG, "MediaProjection data received: resultCode=$resultCode")

        // Guard against double initialization
        if (isInitialized) {
            Log.w(TAG, "Service already initialized, ignoring duplicate onStartCommand.")
            return START_NOT_STICKY
        }

        // ── Initialize components ──
        try {
            captureEngine = CaptureEngine(this, resultCode, data, handler)
            ocrProcessor = OcrProcessor()
            apiClient = GeminiApiClient()

            // Text buffer windows (added BEFORE joystick for z-order: buffers below joystick)
            ocrBufferWindow = TextBufferWindow(this, windowManager, "OCR Buffer", TextBufferWindow.VerticalPosition.BOTTOM)
            apiResultWindow = TextBufferWindow(this, windowManager, "API Result", TextBufferWindow.VerticalPosition.TOP)

            // Capture region overlay (between buffer windows and joystick in z-order)
            captureRegionOverlay = CaptureRegionOverlay(this, windowManager)

            // Joystick (added AFTER buffers so it's on top)
            joystickManager = JoystickManager(this, windowManager, object : JoystickManager.Callback {
                override fun onPullUp() = triggerCapture()
                override fun onPullDown() = performApiFetch()
                override fun onPullLeft() {}
                override fun onPullRight() = clearOcrBuffer()
                override fun onTap() = toggleBuffers()
                override fun onFlickUp() = changeRegion()
            })

            // Toggle buttons (added AFTER joystick so they're always tappable on top)
            toggleButtonsOverlay = ToggleButtonsOverlay(
                this, windowManager,
                onToggleAll = { toggleAllOverlays() }
            )

            isInitialized = true
            Log.d(TAG, "Service fully initialized. Joystick added.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize components", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    // ── Joystick action handlers ──

    private fun triggerCapture() {
        if (captureEngine.isCapturing) return

        val rect = savedCaptureRect
        if (rect != null) {
            // Reuse saved region — capture immediately
            performCapture(rect)
        } else {
            // No saved region — open selection overlay
            openSelectionOverlay()
        }
    }

    private fun changeRegion() {
        if (captureEngine.isCapturing) return
        openSelectionOverlay()
    }

    private fun openSelectionOverlay() {
        if (selectionOverlay != null) return

        val overlay = SelectionOverlayView(this) { rect ->
            onSelectionComplete(rect)
        }
        selectionOverlay = overlay
        joystickManager.setSelectionMode(true)
        windowManager.addView(overlay, SelectionOverlayView.createLayoutParams())
    }

    private fun onSelectionComplete(rect: Rect) {
        // Remove overlay reference
        val overlay = selectionOverlay ?: return
        selectionOverlay = null
        joystickManager.setSelectionMode(false)

        // Safely remove the overlay from WindowManager
        try {
            if (overlay.isAttachedToWindow) {
                windowManager.removeView(overlay)
            }
        } catch (_: IllegalArgumentException) { /* already removed */ }

        // Save the region if it's valid (non-zero)
        if (rect.width() > 0 && rect.height() > 0) {
            savedCaptureRect = rect
            captureRegionOverlay.updateRect(rect)
            performCapture(rect)
        }
    }

    private fun performCapture(rect: Rect) {
        // Delay capture to let the compositor render without the overlay
        handler.postDelayed({
            captureEngine.capture(rect) { bitmap ->
                if (bitmap != null) {
                    ocrProcessor.processImage(bitmap,
                        onResult = { text ->
                            handler.post {
                                if (text.isNotBlank()) {
                                    ocrBufferWindow.appendText(text)
                                }
                            }
                        },
                        onError = { e ->
                            Log.e(TAG, "OCR failed", e)
                            handler.post {
                                Toast.makeText(this, "OCR failed: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                } else {
                    Log.e(TAG, "Capture returned null bitmap")
                }
            }
        }, 80)
    }

    private fun toggleBuffers() {
        val anyVisible = ocrBufferWindow.isVisible() || apiResultWindow.isVisible()
        if (anyVisible) {
            ocrBufferWindow.hide()
            apiResultWindow.hide()
        } else {
            ocrBufferWindow.show()
            apiResultWindow.show()
        }
    }

    private fun toggleAllOverlays() {
        if (overlaysVisible) {
            buffersWereVisible = ocrBufferWindow.isVisible() || apiResultWindow.isVisible()
            joystickManager.setHidden(true)
            captureRegionOverlay.setUserHidden(true)
            ocrBufferWindow.hide()
            apiResultWindow.hide()
            overlaysVisible = false
        } else {
            joystickManager.setHidden(false)
            captureRegionOverlay.setUserHidden(false)
            if (buffersWereVisible) {
                ocrBufferWindow.show()
                apiResultWindow.show()
            }
            overlaysVisible = true
        }
    }

    private fun clearOcrBuffer() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPullRightTime < 500L) {
            // Double pull-right: clear all
            ocrBufferWindow.clearText()
            Toast.makeText(this, "Buffer cleared", Toast.LENGTH_SHORT).show()
            lastPullRightTime = 0L
        } else {
            // Single pull-right: undo last
            ocrBufferWindow.undoLast()
            lastPullRightTime = now
        }
    }

    private fun performApiFetch() {
        if (isRequesting) {
            Toast.makeText(this, "Request in progress, please wait", Toast.LENGTH_SHORT).show()
            return
        }
        val prompt = "Trả lời các câu hỏi sau một cách ngắn gọn và chính sác dựa trên các thông tin trên web:\n" + ocrBufferWindow.getText()
        if (prompt.isBlank()) {
            Toast.makeText(this, "No OCR text to send", Toast.LENGTH_SHORT).show()
            return
        }
        isRequesting = true
        joystickManager.setRequestingMode(true)
        apiClient.sendMessage(
            prompt = prompt,
            onSuccess = { _, text ->
                handler.post {
                    isRequesting = false
                    joystickManager.setRequestingMode(false)
                    Toast.makeText(this, "Gemini response received", Toast.LENGTH_SHORT).show()
                    apiResultWindow.clearText()
                    apiResultWindow.appendText(text)
                    if (!apiResultWindow.isVisible()) apiResultWindow.show()
                }
            },
            onError = { e ->
                Log.e(TAG, "API call failed", e)
                handler.post {
                    isRequesting = false
                    joystickManager.setRequestingMode(false)
                    Toast.makeText(this, "API call failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // ── Notification ──

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Icarus Capture",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent notification for the Icarus screen OCR service"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        // Stop action
        val stopIntent = Intent(this, SnipService::class.java).apply {
            action = "STOP"
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Icarus")
            .setContentText("Screen OCR active")
            .addAction(Notification.Action.Builder(null, "Stop", stopPendingIntent).build())
            .setOngoing(true)
            .build()
    }

    // ── Lifecycle ──

    override fun onDestroy() {
        isRunning = false

        // Remove overlay if somehow still present
        selectionOverlay?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        selectionOverlay = null

        if (::joystickManager.isInitialized) joystickManager.destroy()
        if (::toggleButtonsOverlay.isInitialized) toggleButtonsOverlay.destroy()
        if (::captureRegionOverlay.isInitialized) captureRegionOverlay.destroy()
        if (::ocrBufferWindow.isInitialized) ocrBufferWindow.destroy()
        if (::apiResultWindow.isInitialized) apiResultWindow.destroy()
        if (::captureEngine.isInitialized) captureEngine.release()
        if (::ocrProcessor.isInitialized) ocrProcessor.close()
        if (::apiClient.isInitialized) apiClient.shutdown()

        super.onDestroy()
    }
}
