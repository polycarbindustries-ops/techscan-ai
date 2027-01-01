package com.polycarb.techscanai

import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class ScreenshotOcrResult(
    val status: String,
    val text: String,
    val lineCount: Int,
    val detail: String
)

/**
 * On-device OCR for user-selected screenshots. No image bytes are uploaded.
 * Dimensions and decoded pixel budget are checked before allocating a bitmap.
 */
object ScreenshotOcrAnalyzer {
    private const val MAX_DIMENSION = 10_000
    private const val MAX_PIXELS = 40_000_000L
    private const val MAX_DECODED_EDGE = 2_400
    private const val MAX_TEXT_CHARS = 12_000

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun analyze(bytes: ByteArray): ScreenshotOcrResult = withContext(Dispatchers.Default) {
        if (bytes.isEmpty()) return@withContext result("EMPTY_FILE", "No image bytes supplied.")
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@withContext result("IMAGE_DECODE_FAILED", "Image dimensions could not be decoded.")
            if (width > MAX_DIMENSION || height > MAX_DIMENSION || width.toLong() * height.toLong() > MAX_PIXELS) {
                return@withContext result("IMAGE_LIMIT_EXCEEDED", "Image dimensions exceed the safe OCR processing budget.")
            }
            var sample = 1
            while (width / sample > MAX_DECODED_EDGE || height / sample > MAX_DECODED_EDGE) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: return@withContext result("IMAGE_DECODE_FAILED", "Android could not decode the selected image.")
            try {
                val input = InputImage.fromBitmap(bitmap, 0)
                val latin: Text? = runCatching { latinRecognizer.process(input).await() }.getOrNull()
                val devanagari: Text? = runCatching { devanagariRecognizer.process(input).await() }.getOrNull()
                if (latin == null && devanagari == null) {
                    return@withContext result("OCR_FAILED", "Both bundled on-device OCR recognizers failed to process this image.")
                }
                val formatted = OcrTextFormatter.format(latin?.text.orEmpty(), devanagari?.text.orEmpty(), MAX_TEXT_CHARS)
                val safe = redactLikelyPersonalData(formatted.text)
                val lines = (latin?.textBlocks?.sumOf { block -> block.lines.size } ?: 0) +
                    (devanagari?.textBlocks?.sumOf { block -> block.lines.size } ?: 0)
                val status = if (latin == null || devanagari == null) {
                    "${formatted.status}_PARTIAL_RECOGNIZER_FAILURE"
                } else formatted.status
                ScreenshotOcrResult(
                    status = status,
                    text = safe,
                    lineCount = lines,
                    detail = "On-device ML Kit Latin and Devanagari OCR; image downsampled when required. Results from both recognizers are separately labelled; if a recognizer fails, available script output is retained. Review for accuracy and private information."
                )
            } finally {
                bitmap.recycle()
            }
        } catch (e: Exception) {
            result("OCR_FAILED", "On-device OCR could not complete: ${e.javaClass.simpleName}.")
        }
    }

    private fun redactLikelyPersonalData(value: String): String {
        val email = Regex("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b")
        val longNumber = Regex("(?<!\\d)(?:\\+?\\d[\\s().-]?){9,14}(?!\\d)")
        val bearer = Regex("(?i)\\b(?:bearer\\s+)[A-Za-z0-9._~+/-]{12,}")
        return value.replace(email, "[REDACTED_EMAIL]")
            .replace(longNumber, "[REDACTED_PHONE_OR_NUMBER]")
            .replace(bearer, "[REDACTED_TOKEN]")
            .take(MAX_TEXT_CHARS)
    }

    private fun result(status: String, detail: String) =
        ScreenshotOcrResult(status, "", 0, detail)
}
