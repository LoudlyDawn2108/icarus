package com.icarus.snip

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log

class CaptureEngine(private val service: SnipService) {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    private var screenWidth = 0
    private var screenHeight = 0
    private var densityDpi = 0

    fun initialize(resultCode: Int, data: Intent) {
        val manager = service.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = manager.getMediaProjection(resultCode, data)
        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                release()
                service.onCaptureEngineStopped()
            }
        }, Handler(Looper.getMainLooper()))

        val metrics = service.resources.displayMetrics
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        densityDpi = metrics.densityDpi

        imageReader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "IcarusCapture",
            screenWidth,
            screenHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            null
        )

        handlerThread = HandlerThread("CaptureThread").apply { start() }
        handler = Handler(handlerThread!!.looper)
    }

    fun captureRegion(rect: Rect, onResult: (Bitmap?) -> Unit) {
        service.hideAllOverlays()
        Handler(Looper.getMainLooper()).postDelayed({
            val image = imageReader?.acquireLatestImage()
            if (image == null) {
                onResult(null)
                service.showAllOverlays()
                return@postDelayed
            }

            val fullBitmap = try {
                imageToBitmap(image)
            } catch (e: Exception) {
                Log.e("Icarus", "Failed to read image", e)
                null
            } finally {
                image.close()
            }

            if (fullBitmap == null) {
                onResult(null)
                service.showAllOverlays()
                return@postDelayed
            }

            val clampedLeft = rect.left.coerceIn(0, screenWidth)
            val clampedTop = rect.top.coerceIn(0, screenHeight)
            val clampedRight = rect.right.coerceIn(0, screenWidth)
            val clampedBottom = rect.bottom.coerceIn(0, screenHeight)
            val clampedWidth = (clampedRight - clampedLeft).coerceAtLeast(1)
            val clampedHeight = (clampedBottom - clampedTop).coerceAtLeast(1)

            val croppedBitmap = Bitmap.createBitmap(
                fullBitmap,
                clampedLeft,
                clampedTop,
                clampedWidth,
                clampedHeight
            )
            if (croppedBitmap != fullBitmap) {
                fullBitmap.recycle()
            }
            onResult(croppedBitmap)
            service.showAllOverlays()
        }, 16)
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val bitmapWidth = image.width + rowPadding / pixelStride
        val bitmap = Bitmap.createBitmap(bitmapWidth, image.height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(buffer)
        return if (bitmapWidth != image.width) {
            val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
            bitmap.recycle()
            cropped
        } else {
            bitmap
        }
    }

    fun release() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
        handlerThread?.quitSafely()
    }
}
