package com.polycarb.techscanai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Il2CppMetadataAnalyzerTest {
    private fun apk(metadata: ByteArray): File {
        val file = File.createTempFile("il2cpp-fixture", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("assets/bin/Data/il2cpp_data/Metadata/global-metadata.dat"))
            zip.write(metadata)
            zip.closeEntry()
        }
        return file
    }

    @Test fun validatesMagicVersionAndBoundedHeaderRanges() {
        val bytes = ByteBuffer.allocate(280).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0xFAB11BAF.toInt()).putInt(29)
            .putInt(264).putInt(16).array()
        val file = apk(bytes)
        try {
            val result = Il2CppMetadataAnalyzer.analyze(file.absolutePath)
            val root = JSONObject(result.json)
            assertEquals(1, root.getInt("validated_headers"))
            assertEquals("COMPLETED", result.status)
            assertTrue(result.report.contains("Header validation only"))
        } finally { file.delete() }
    }

    @Test fun rejectsInvalidMagic() {
        val bytes = ByteBuffer.allocate(280).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x12345678).putInt(29).putInt(264).putInt(16).array()
        val file = apk(bytes)
        try {
            val result = Il2CppMetadataAnalyzer.analyze(file.absolutePath)
            assertEquals(0, JSONObject(result.json).getInt("validated_headers"))
            assertTrue(result.report.contains("INVALID_MAGIC"))
        } finally { file.delete() }
    }

    @Test fun rejectsOutOfBoundsAndNegativeTableRanges() {
        val bytes = ByteBuffer.allocate(280).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0xFAB11BAF.toInt()).putInt(29)
            .putInt(276).putInt(16).array()
        val file = apk(bytes)
        try {
            val root = JSONObject(Il2CppMetadataAnalyzer.analyze(file.absolutePath).json)
            val item = root.getJSONArray("files").getJSONObject(0)
            assertEquals("HEADER_UNCONFIRMED", item.getString("status"))
            assertTrue(item.getInt("invalid_pairs") > 0)
        } finally { file.delete() }
    }

    @Test fun labelsUnsupportedMetadataVersionSeparately() {
        val bytes = ByteBuffer.allocate(280).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0xFAB11BAF.toInt()).putInt(999)
            .putInt(264).putInt(16).array()
        val file = apk(bytes)
        try {
            val item = JSONObject(Il2CppMetadataAnalyzer.analyze(file.absolutePath).json)
                .getJSONArray("files").getJSONObject(0)
            assertEquals("UNSUPPORTED_METADATA_VERSION", item.getString("status"))
            assertFalse(item.getBoolean("metadata_version_supported_range"))
        } finally { file.delete() }
    }

    @Test fun exposesOnlyBoundedTableRangesAndByteIdentity() {
        val bytes = ByteBuffer.allocate(280).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0xFAB11BAF.toInt()).putInt(29)
            .putInt(264).putInt(16).array()
        val file = apk(bytes)
        try {
            val item = JSONObject(Il2CppMetadataAnalyzer.analyze(file.absolutePath).json)
                .getJSONArray("files").getJSONObject(0)
            assertEquals(264, item.getInt("header_bytes_read"))
            assertEquals(280, item.getInt("actual_bytes_read"))
            assertTrue(item.getBoolean("size_matches_zip_entry"))
            assertEquals(64, item.getString("sha256").length)
            assertEquals(1, item.getInt("nonempty_pairs"))
            assertTrue(item.getJSONArray("nonempty_table_ranges").length() == 1)
        } finally { file.delete() }
    }

    @Test fun reportsNotFoundWithoutClaimingUnityAbsent() {
        val file = File.createTempFile("empty-il2cpp", ".apk")
        ZipOutputStream(file.outputStream()).use { }
        try { assertEquals("NOT_FOUND", Il2CppMetadataAnalyzer.analyze(file.absolutePath).status) }
        finally { file.delete() }
    }
}
