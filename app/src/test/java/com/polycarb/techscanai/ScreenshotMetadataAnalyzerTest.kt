package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ScreenshotMetadataAnalyzerTest {
    @Test fun parsesPngDimensionsFromHeader() {
        val b = ByteArray(24)
        byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a).copyInto(b)
        "IHDR".toByteArray().copyInto(b, 12)
        b[19] = 0x02
        b[23] = 0x03
        val result = ScreenshotMetadataAnalyzer.analyze(b, "image/png")
        assertEquals("HEADER_PARSED", result.status)
        assertEquals(512, result.width)
        assertEquals(3, result.height)
    }

    @Test fun identifiesMimeSignatureMismatch() {
        val b = ByteArray(24)
        byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a).copyInto(b)
        "IHDR".toByteArray().copyInto(b, 12)
        b[19] = 1
        b[23] = 1
        assertEquals("MIME_SIGNATURE_MISMATCH", ScreenshotMetadataAnalyzer.analyze(b, "image/jpeg").status)
    }

    @Test fun reportsTruncatedPngHeader() {
        val b = byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a)
        assertEquals("TRUNCATED_HEADER", ScreenshotMetadataAnalyzer.analyze(b).status)
    }

    @Test fun reportsUnknownForUnrecognizedBytes() {
        assertEquals("UNSUPPORTED_OR_UNRECOGNIZED", ScreenshotMetadataAnalyzer.analyze(byteArrayOf(1,2,3)).status)
    }

    @Test fun parsesGifDimensions() {
        val b = ByteArray(10)
        "GIF89a".toByteArray().copyInto(b)
        b[6] = 0x80.toByte()
        b[8] = 0x40
        val result = ScreenshotMetadataAnalyzer.analyze(b, "image/gif")
        assertEquals(128, result.width)
        assertEquals(64, result.height)
    }
}
