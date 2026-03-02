package com.icarus.snip

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class OcrProcessor {

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Runs ML Kit text recognition on [bitmap].
     * The bitmap is recycled in onComplete regardless of success/failure.
     */
    fun processImage(
        bitmap: Bitmap,
        onResult: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val inputImage = InputImage.fromBitmap(bitmap, 0)

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                onResult(visionText.text)
            }
            .addOnFailureListener { e ->
                onError(e)
            }
            .addOnCompleteListener {
                // Always recycle the bitmap after processing
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
    }

    fun close() {
        recognizer.close()
    }
}
