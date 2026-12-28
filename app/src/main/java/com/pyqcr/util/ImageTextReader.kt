package com.pyqcr.util

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.pyqcr.ai.CropRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * On-device text extraction (OCR) for gallery images.
 *
 * Uses ML Kit's bundled Chinese recogniser, which also reads Latin script, so
 * it needs no network, no API key and no Play Services model download — the
 * same offline promise as [QrCodeReader].
 */
object ImageTextReader {

    private const val MAX_DECODE_DIM = 3000

    /**
     * Extract the text in [source] (content:// URI or absolute file path).
     * When [cropRect] is provided only that normalized region is read;
     * null reads the full image. Returns null when nothing was recognised or
     * the image could not be read.
     */
    suspend fun extract(
        context: Context,
        source: String,
        cropRect: CropRect? = null
    ): String? = withContext(Dispatchers.IO) {
        val original = ImageSourceBitmap.load(context, source, MAX_DECODE_DIM)
            ?: return@withContext null
        var bitmap: Bitmap = original
        if (cropRect != null && cropRect.isValid()) {
            val left = (cropRect.left * original.width).toInt().coerceIn(0, original.width - 1)
            val top = (cropRect.top * original.height).toInt().coerceIn(0, original.height - 1)
            val right = (cropRect.right * original.width).toInt().coerceIn(left + 1, original.width)
            val bottom = (cropRect.bottom * original.height).toInt().coerceIn(top + 1, original.height)
            val width = right - left
            val height = bottom - top
            if (width > 0 && height > 0) {
                val cropped = Bitmap.createBitmap(original, left, top, width, height)
                if (cropped !== original) {
                    original.recycle()
                    bitmap = cropped
                }
            }
        }
        val recognizer = TextRecognition.getClient(
            ChineseTextRecognizerOptions.Builder().build()
        )
        try {
            val text = suspendCancellableCoroutine<String?> { continuation ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { result ->
                        continuation.resume(textOf(result))
                    }
                    .addOnFailureListener {
                        continuation.resume(null)
                    }
            }
            text?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
            recognizer.close()
        }
    }

    /** Keep block/paragraph line breaks so the copied text stays readable. */
    private fun textOf(result: com.google.mlkit.vision.text.Text): String =
        result.textBlocks
            .joinToString("\n\n") { it.text }
            .trim()
}