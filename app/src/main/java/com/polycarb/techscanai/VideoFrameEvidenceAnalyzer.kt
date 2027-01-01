package com.polycarb.techscanai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream

data class ExtractedVideoFrame(val timestampMs: Long, val bytes: ByteArray)

data class VideoFrameExtractionResult(
    val status: String,
    val durationMs: Long?,
    val frames: List<ExtractedVideoFrame>,
    val detail: String
)

/** Bounded local extraction from a video explicitly selected by the user. */
object VideoFrameEvidenceAnalyzer {
    const val MAX_VIDEO_BYTES = 100L * 1024L * 1024L
    const val MAX_DURATION_MS = 5L * 60L * 1000L
    const val MAX_FRAMES = 8
    private const val MAX_FRAME_EDGE = 1_280
    private const val MAX_FRAME_BYTES = 2 * 1024 * 1024

    fun frameTimestampsMs(durationMs: Long, maxFrames: Int = MAX_FRAMES): List<Long> {
        if (durationMs <= 0L || maxFrames <= 0) return emptyList()
        val count = minOf(maxFrames, MAX_FRAMES, durationMs.coerceAtMost(MAX_FRAMES.toLong()).toInt())
        return (1..count).map { index ->
            (durationMs / (count + 1) * index + (durationMs % (count + 1) * index) / (count + 1)).coerceIn(0L, durationMs - 1L)
        }.distinct()
    }

    fun extract(context: Context, uri: Uri): VideoFrameExtractionResult {
        val size = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE)) else -1L
            } ?: -1L
        } catch (_: Exception) { -1L }
        if (size <= 0L) return failed("VIDEO_SIZE_UNKNOWN", "The selected provider did not report a reliable video file size; choose a local file with size metadata.")
        if (size > MAX_VIDEO_BYTES) return failed("VIDEO_LIMIT_EXCEEDED", "Video exceeds the 100 MB import limit.")

        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<ExtractedVideoFrame>()
        var duration: Long? = null
        try {
            retriever.setDataSource(context, uri)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val durationMs = duration ?: return failed("VIDEO_DURATION_UNKNOWN", "Video duration could not be read.")
            if (durationMs <= 0L) return failed("VIDEO_DURATION_INVALID", "Video duration is invalid.")
            if (durationMs > MAX_DURATION_MS) return failed("VIDEO_DURATION_LIMIT_EXCEEDED", "Video exceeds the 5 minute analysis limit.")
            frameTimestampsMs(durationMs).forEach { timestamp ->
                val original = retriever.getFrameAtTime(timestamp * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return@forEach
                var scaled: Bitmap? = null
                try {
                    val factor = minOf(1.0, MAX_FRAME_EDGE.toDouble() / maxOf(original.width, original.height))
                    scaled = if (factor < 1.0) Bitmap.createScaledBitmap(
                        original,
                        (original.width * factor).toInt().coerceAtLeast(1),
                        (original.height * factor).toInt().coerceAtLeast(1),
                        true
                    ) else original
                    val encoded = encodeBoundedJpeg(scaled)
                    if (encoded != null) frames += ExtractedVideoFrame(timestamp, encoded)
                } finally {
                    if (scaled != null && scaled !== original) scaled.recycle()
                    original.recycle()
                }
            }
            if (frames.isEmpty()) return VideoFrameExtractionResult(
                "NO_FRAMES_EXTRACTED", durationMs, emptyList(),
                "The Android decoder returned no usable frames within the bounded sample."
            )
            return VideoFrameExtractionResult(
                "FRAMES_EXTRACTED", durationMs, frames,
                "Extracted ${frames.size} sampled frame(s) locally from a ${durationMs} ms video. At most $MAX_FRAMES frames; each JPEG is limited to 2 MB and 1,280 px on its longest edge."
            )
        } catch (e: Exception) {
            return VideoFrameExtractionResult(
                "VIDEO_DECODE_FAILED", duration, frames,
                "Local video frame extraction failed: ${e.javaClass.simpleName}."
            )
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun encodeBoundedJpeg(bitmap: Bitmap): ByteArray? {
        for (quality in listOf(82, 72, 62, 52, 42)) {
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) return null
            val bytes = output.toByteArray()
            if (bytes.size <= MAX_FRAME_BYTES) return bytes
        }
        return null
    }

    private fun failed(status: String, detail: String) =
        VideoFrameExtractionResult(status, null, emptyList(), detail)
}
