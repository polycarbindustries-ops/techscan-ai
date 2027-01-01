package com.polycarb.techscanai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt

data class ScreenshotPixelFingerprint(
    val status: String,
    val width: Int?,
    val height: Int?,
    val averageLuminance: Double?,
    val luminanceStdDev: Double?,
    val luminanceHistogram: List<Int>,
    val coarseBrightnessGrid: List<Int>,
    val differenceHash: String?,
    val detail: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("status", status)
        .put("width", width ?: JSONObject.NULL)
        .put("height", height ?: JSONObject.NULL)
        .put("average_luminance_0_255", averageLuminance ?: JSONObject.NULL)
        .put("luminance_standard_deviation", luminanceStdDev ?: JSONObject.NULL)
        .put("luminance_histogram_5_bins", JSONArray(luminanceHistogram))
        .put("coarse_brightness_grid_4x4", JSONArray(coarseBrightnessGrid))
        .put("difference_hash_64", differenceHash ?: JSONObject.NULL)
        .put("detail", detail)
}

/**
 * Bounded, on-device image statistics only. It does not classify screens,
 * recognize objects, or claim semantic visual understanding.
 */
object ScreenshotPixelAnalyzer {
    private const val MAX_DIMENSION = 10_000
    private const val MAX_PIXELS = 40_000_000L
    private const val SAMPLE_EDGE = 128

    fun analyze(bytes: ByteArray): ScreenshotPixelFingerprint {
        if (bytes.isEmpty()) return failed("EMPTY_FILE", "No image bytes supplied.")
        var bitmap: Bitmap? = null
        var hashBitmap: Bitmap? = null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return failed("IMAGE_DECODE_FAILED", "Image dimensions could not be decoded.")
            if (width > MAX_DIMENSION || height > MAX_DIMENSION || width.toLong() * height.toLong() > MAX_PIXELS) {
                return failed("IMAGE_LIMIT_EXCEEDED", "Image exceeds the bounded pixel-analysis budget.")
            }
            var sample = 1
            while (width / sample > SAMPLE_EDGE || height / sample > SAMPLE_EDGE) sample *= 2
            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return failed("IMAGE_DECODE_FAILED", "Android could not decode the selected image.")
            val image = bitmap!!
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            val luminance = DoubleArray(pixels.size) { index ->
                val color = pixels[index]
                0.2126 * ((color shr 16) and 0xff) +
                    0.7152 * ((color shr 8) and 0xff) +
                    0.0722 * (color and 0xff)
            }
            val average = luminance.average()
            val variance = luminance.map { (it - average) * (it - average) }.average()
            val histogram = MutableList(5) { 0 }
            luminance.forEach { value -> histogram[(value / 51.2).toInt().coerceIn(0, 4)]++ }
            val grid = ArrayList<Int>(16)
            for (gy in 0 until 4) for (gx in 0 until 4) {
                val left = gx * image.width / 4
                val right = ((gx + 1) * image.width / 4).coerceAtLeast(left + 1).coerceAtMost(image.width)
                val top = gy * image.height / 4
                val bottom = ((gy + 1) * image.height / 4).coerceAtLeast(top + 1).coerceAtMost(image.height)
                var sum = 0.0
                var count = 0
                for (y in top until bottom) for (x in left until right) {
                    sum += luminance[y * image.width + x]
                    count++
                }
                grid.add(if (count == 0) 0 else (sum / count).toInt())
            }
            hashBitmap = Bitmap.createScaledBitmap(image, 9, 8, true)
            val hashPixels = IntArray(72)
            hashBitmap!!.getPixels(hashPixels, 0, 9, 0, 0, 9, 8)
            val hash = buildString(16) {
                var nibble = 0
                var bits = 0
                for (y in 0 until 8) for (x in 0 until 8) {
                    val a = hashPixels[y * 9 + x]
                    val b = hashPixels[y * 9 + x + 1]
                    val la = 0.2126 * ((a shr 16) and 0xff) + 0.7152 * ((a shr 8) and 0xff) + 0.0722 * (a and 0xff)
                    val lb = 0.2126 * ((b shr 16) and 0xff) + 0.7152 * ((b shr 8) and 0xff) + 0.0722 * (b and 0xff)
                    nibble = (nibble shl 1) or if (la > lb) 1 else 0
                    bits++
                    if (bits == 4) { append(nibble.toString(16)); nibble = 0; bits = 0 }
                }
            }
            ScreenshotPixelFingerprint(
                status = "PIXEL_STATISTICS_COMPLETED",
                width = width,
                height = height,
                averageLuminance = (average * 100.0).toInt() / 100.0,
                luminanceStdDev = (sqrt(variance) * 100.0).toInt() / 100.0,
                luminanceHistogram = histogram,
                coarseBrightnessGrid = grid,
                differenceHash = hash,
                detail = "Local sampled pixel statistics and 64-bit difference hash. These can help find visually similar files; they do not identify screen meaning or prove gameplay behavior."
            )
        } catch (e: Exception) {
            failed("PIXEL_ANALYSIS_FAILED", "Local pixel analysis failed: ${e.javaClass.simpleName}.")
        } finally {
            hashBitmap?.recycle()
            bitmap?.recycle()
        }
    }

    private fun failed(status: String, detail: String) = ScreenshotPixelFingerprint(
        status, null, null, null, null, emptyList(), emptyList(), null, detail
    )
}
