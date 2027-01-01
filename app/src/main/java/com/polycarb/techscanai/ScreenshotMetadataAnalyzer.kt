package com.polycarb.techscanai

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ScreenshotMetadata(
    val format: String,
    val width: Int?,
    val height: Int?,
    val status: String,
    val detail: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("format", format)
        .put("width", width ?: JSONObject.NULL)
        .put("height", height ?: JSONObject.NULL)
        .put("status", status)
        .put("detail", detail)
}

/**
 * Read-only image-container header inspection. Does not decode pixels, run OCR,
 * infer screen contents, or modify the supplied bytes.
 */
object ScreenshotMetadataAnalyzer {
    private const val MAX_DIMENSION = 100_000

    fun analyze(bytes: ByteArray, declaredMimeType: String = ""): ScreenshotMetadata {
        if (bytes.isEmpty()) return unknown("EMPTY_FILE", "No image bytes supplied.")
        val parsed = when {
            isPng(bytes) -> png(bytes)
            isJpeg(bytes) -> jpeg(bytes)
            isGif(bytes) -> gif(bytes)
            isWebp(bytes) -> webp(bytes)
            isBmp(bytes) -> bmp(bytes)
            else -> unknown("UNSUPPORTED_OR_UNRECOGNIZED", "No supported image signature was recognized.")
        }
        if (parsed.width != null && parsed.height != null &&
            (parsed.width <= 0 || parsed.height <= 0 ||
                parsed.width > MAX_DIMENSION || parsed.height > MAX_DIMENSION)
        ) return parsed.copy(status = "INVALID_DIMENSIONS", detail = "Image header contains dimensions outside the accepted bounds.")
        val mime = declaredMimeType.trim().lowercase()
        val expected = when (parsed.format) {
            "PNG" -> "image/png"
            "JPEG" -> "image/jpeg"
            "GIF" -> "image/gif"
            "WEBP" -> "image/webp"
            "BMP" -> "image/bmp"
            else -> ""
        }
        return if (expected.isNotBlank() && mime.isNotBlank() && mime != expected &&
            !(parsed.format == "JPEG" && mime == "image/jpg")
        ) parsed.copy(status = "MIME_SIGNATURE_MISMATCH", detail = "Declared MIME type does not match the detected container signature.")
        else parsed
    }

    private fun png(b: ByteArray): ScreenshotMetadata {
        if (b.size < 24) return unknown("TRUNCATED_HEADER", "PNG signature exists but IHDR dimensions are incomplete.", "PNG")
        if (ascii(b, 12, 4) != "IHDR") return unknown("MALFORMED_HEADER", "PNG first chunk is not IHDR.", "PNG")
        val w = readInt32Be(b, 16)
        val h = readInt32Be(b, 20)
        return known("PNG", w, h)
    }

    private fun gif(b: ByteArray): ScreenshotMetadata {
        if (b.size < 10) return unknown("TRUNCATED_HEADER", "GIF logical screen descriptor is incomplete.", "GIF")
        return known("GIF", u16le(b, 6), u16le(b, 8))
    }

    private fun bmp(b: ByteArray): ScreenshotMetadata {
        if (b.size < 26) return unknown("TRUNCATED_HEADER", "BMP DIB dimensions are incomplete.", "BMP")
        return known("BMP", readInt32Le(b, 18), kotlin.math.abs(readInt32Le(b, 22)))
    }

    private fun webp(b: ByteArray): ScreenshotMetadata {
        if (b.size < 30) return unknown("TRUNCATED_HEADER", "WebP container header is incomplete.", "WEBP")
        return when (ascii(b, 12, 4)) {
            "VP8X" -> known("WEBP", u24le(b, 24) + 1, u24le(b, 27) + 1)
            "VP8L" -> {
                if (b.size < 25 || b[20].toInt() and 0xff != 0x2f)
                    unknown("MALFORMED_HEADER", "WebP lossless signature is invalid.", "WEBP")
                else {
                    val bits = (b[21].toLong() and 0xff) or ((b[22].toLong() and 0xff) shl 8) or
                        ((b[23].toLong() and 0xff) shl 16) or ((b[24].toLong() and 0xff) shl 24)
                    known("WEBP", ((bits and 0x3fff) + 1).toInt(), (((bits shr 14) and 0x3fff) + 1).toInt())
                }
            }
            "VP8 " -> {
                if (b.size < 30) unknown("TRUNCATED_HEADER", "WebP lossy frame header is incomplete.", "WEBP")
                else known("WEBP", u16le(b, 26) and 0x3fff, u16le(b, 28) and 0x3fff)
            }
            else -> unknown("UNSUPPORTED_WEBP_VARIANT", "WebP chunk variant is not recognized.", "WEBP")
        }
    }

    private fun jpeg(b: ByteArray): ScreenshotMetadata {
        var i = 2
        while (i + 3 < b.size) {
            if ((b[i].toInt() and 0xff) != 0xff) { i++; continue }
            while (i < b.size && (b[i].toInt() and 0xff) == 0xff) i++
            if (i >= b.size) break
            val marker = b[i].toInt() and 0xff
            i++
            if (marker == 0xd9 || marker == 0xda) break
            if (marker == 0x01 || marker in 0xd0..0xd7) continue
            if (i + 1 >= b.size) break
            val length = u16be(b, i)
            if (length < 2 || i + length > b.size) return unknown("TRUNCATED_OR_MALFORMED_HEADER", "JPEG segment length exceeds available bytes.", "JPEG")
            if (marker in setOf(0xc0,0xc1,0xc2,0xc3,0xc5,0xc6,0xc7,0xc9,0xca,0xcb,0xcd,0xce,0xcf)) {
                if (length < 7) return unknown("MALFORMED_HEADER", "JPEG frame header is too short.", "JPEG")
                return known("JPEG", u16be(b, i + 5), u16be(b, i + 3))
            }
            i += length
        }
        return unknown("DIMENSIONS_NOT_FOUND", "JPEG frame dimensions were not found in the available header bytes.", "JPEG")
    }

    private fun known(format: String, width: Int, height: Int) =
        ScreenshotMetadata(format, width, height, "HEADER_PARSED", "Container dimensions parsed from file header only.")
    private fun unknown(status: String, detail: String, format: String = "UNKNOWN") =
        ScreenshotMetadata(format, null, null, status, detail)
    private fun isPng(b: ByteArray) = b.size >= 8 && b.sliceArray(0..7).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))
    private fun isJpeg(b: ByteArray) = b.size >= 3 && b[0] == 0xff.toByte() && b[1] == 0xd8.toByte() && b[2] == 0xff.toByte()
    private fun isGif(b: ByteArray) = b.size >= 6 && (ascii(b,0,6) == "GIF87a" || ascii(b,0,6) == "GIF89a")
    private fun isWebp(b: ByteArray) = b.size >= 12 && ascii(b,0,4) == "RIFF" && ascii(b,8,4) == "WEBP"
    private fun isBmp(b: ByteArray) = b.size >= 2 && ascii(b,0,2) == "BM"
    private fun ascii(b: ByteArray, at: Int, count: Int) = String(b, at, count, Charsets.US_ASCII)
    private fun u16le(b: ByteArray, at: Int) = (b[at].toInt() and 0xff) or ((b[at+1].toInt() and 0xff) shl 8)
    private fun u16be(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at+1].toInt() and 0xff)
    private fun u24le(b: ByteArray, at: Int) = (b[at].toInt() and 0xff) or ((b[at+1].toInt() and 0xff) shl 8) or ((b[at+2].toInt() and 0xff) shl 16)
    private fun readInt32Be(b: ByteArray, at: Int) = ByteBuffer.wrap(b, at, 4).order(ByteOrder.BIG_ENDIAN).int
    private fun readInt32Le(b: ByteArray, at: Int) = ByteBuffer.wrap(b, at, 4).order(ByteOrder.LITTLE_ENDIAN).int
}
