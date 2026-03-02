package com.icarus.snip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.util.Log

class CaptureEngine(
    private val context: Context,
    private val resultCode: Int,
    private val data: Intent,
    private val handler: Handler
) {

    companion object {
        private const val TAG = "CaptureEngine"
    }

    @Volatile
    var isCapturing = false
        private set

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    /**
     * Lazily creates a VirtualDisplay, captures the first available frame,
     * crops it to [rect], and returns the cropped Bitmap via [callback].
     * Tears everything down immediately after capture.
     */
    fun capture(rect: Rect, callback: (Bitmap?) -> Unit) {
        if (isCapturing) {
            Log.w(TAG, "Capture already in progress, ignoring.")
            callback(null)
            return
        }

        // Skip empty / zero-size rects
        if (rect.width() <= 0 || rect.height() <= 0) {
            callback(null)
            return
        }

        isCapturing = true

        val metrics = context.resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val densityDpi = metrics.densityDpi

        try {
            // Create ImageReader
            imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)

            // Obtain MediaProjection
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mpm.getMediaProjection(resultCode, data)

            val projection = mediaProjection ?: run {
                Log.e(TAG, "Failed to obtain MediaProjection")
                release()
                callback(null)
                return
            }

            // API 34+ requires registering a callback before createVirtualDisplay
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                projection.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.d(TAG, "MediaProjection stopped by system")
                        release()
                    }
                }, handler)
            }

            // Listener: capture the first frame that arrives
            imageReader!!.setOnImageAvailableListener({ reader ->
                // Only capture once
                reader.setOnImageAvailableListener(null, null)

                var image: Image? = null
                try {
                    image = reader.acquireLatestImage()
                    if (image == null) {
                        Log.e(TAG, "acquireLatestImage returned null")
                        handler.post { callback(null) }
                        return@setOnImageAvailableListener
                    }

                    val cropped = cropImage(image, screenWidth, screenHeight, rect)
                    handler.post { callback(cropped) }
                } catch (e: Exception) {
                    Log.e(TAG, "Error during image capture", e)
                    handler.post { callback(null) }
                } finally {
                    image?.close()
                    release()
                }
            }, handler)

            // Create virtual display — this starts frame production
            virtualDisplay = projection.createVirtualDisplay(
                "IcarusCapture",
                screenWidth,
                screenHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface,
                null,
                handler
            )

        } catch (e: Exception) {
            Log.e(TAG, "Failed to set up capture", e)
            release()
            callback(null)
        }
    }

    /**
     * Extracts the pixel buffer from [image], handles row stride padding,
     * creates a full-screen Bitmap, and crops it to [rect].
     */
    private fun cropImage(image: Image, screenWidth: Int, screenHeight: Int, rect: Rect): Bitmap? {
        val plane = image.planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * screenWidth

        // Create bitmap with padding-adjusted width
        val bitmapWidth = screenWidth + rowPadding / pixelStride
        val fullBitmap = Bitmap.createBitmap(bitmapWidth, screenHeight, Bitmap.Config.ARGB_8888)
        fullBitmap.copyPixelsFromBuffer(plane.buffer)

        // Clamp rect to bitmap bounds
        val clampedLeft = rect.left.coerceIn(0, screenWidth - 1)
        val clampedTop = rect.top.coerceIn(0, screenHeight - 1)
        val clampedRight = rect.right.coerceIn(clampedLeft + 1, screenWidth)
        val clampedBottom = rect.bottom.coerceIn(clampedTop + 1, screenHeight)

        val cropped = Bitmap.createBitmap(
            fullBitmap,
            clampedLeft,
            clampedTop,
            clampedRight - clampedLeft,
            clampedBottom - clampedTop
        )
        fullBitmap.recycle()
        return cropped
    }

    /**
     * Tears down VirtualDisplay, ImageReader, and MediaProjection.
     */
    fun release() {
        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        mediaProjection?.stop()
        mediaProjection = null

        isCapturing = false
    }
}
