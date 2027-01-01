package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UnityBundleHeaderAnalyzerTest {
    private fun u32(v: Long) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun u64(v: Long) = u32(v ushr 32) + u32(v and 0xffffffffL)
    private fun c(s: String) = s.toByteArray(Charsets.UTF_8) + byteArrayOf(0)

    @Test fun parsesBoundedUnityFsHeaderWithoutDecodingPayload() {
        val bytes = "UnityFS".toByteArray() + byteArrayOf(0) +
            u32(7) + c("2021.3.0f1") + c("release") + u64(1000) +
            u32(80) + u32(160) + u32(0x40) + ByteArray(16)
        val r = UnityBundleHeaderAnalyzer.parse("base", "assets/a.bundle", bytes, 1000)
        assertEquals("UnityFS", r.signature)
        assertEquals(7L, r.formatVersion)
        assertEquals("2021.3.0f1", r.unityVersion)
        assertEquals("release", r.unityRevision)
        assertEquals("HEADER_PARSED_PAYLOAD_NOT_DECODED", r.status)
        assertNull(r.status.takeIf { it.contains("DECODED") && !it.contains("NOT_DECODED") })
    }

    @Test fun reportsTruncatedUnityFsHeaderWithoutInventingFields() {
        val bytes = "UnityFS".toByteArray() + byteArrayOf(0) + u32(7) + c("2022")
        val r = UnityBundleHeaderAnalyzer.parse("base", "a.ab", bytes, 100)
        assertEquals("TRUNCATED_OR_MALFORMED_HEADER_PAYLOAD_NOT_DECODED", r.status)
        assertNull(r.formatVersion)
        assertNull(r.declaredFileBytes)
    }

    @Test fun unknownAndLegacySignaturesAreNotTreatedAsUnityFs() {
        val unknown = UnityBundleHeaderAnalyzer.parse("base", "a.bundle", byteArrayOf(1, 2, 3), 3)
        val legacy = UnityBundleHeaderAnalyzer.parse("base", "b.bundle", "UnityWeb".toByteArray() + byteArrayOf(0), 9)
        assertEquals("UNKNOWN", unknown.signature)
        assertEquals("SIGNATURE_NOT_RECOGNIZED_PAYLOAD_NOT_DECODED", unknown.status)
        assertEquals("UnityWeb", legacy.signature)
        assertEquals("LEGACY_SIGNATURE_ONLY_PAYLOAD_NOT_DECODED", legacy.status)
    }

    @Test fun scansOnlyBoundedBundleEntriesInsideApk() {
        val apk = File.createTempFile("bundle-header", ".apk")
        try {
            ZipOutputStream(apk.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("assets/test.bundle"))
                zip.write("UnityFS".toByteArray() + byteArrayOf(0) + u32(7) + c("v") + c("r") + u64(40) + u32(4) + u32(8) + u32(1))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("assets/not-a-bundle.txt"))
                zip.write("UnityFS".toByteArray())
                zip.closeEntry()
            }
            val records = UnityBundleHeaderAnalyzer.inspect(listOf("base" to apk.absolutePath))
            assertEquals(1, records.size)
            assertEquals("assets/test.bundle", records.single().path)
        } finally { apk.delete() }
    }
}
