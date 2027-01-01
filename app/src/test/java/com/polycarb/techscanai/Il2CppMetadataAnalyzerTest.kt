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

    @Test fun reportsNotFoundWithoutClaimingUnityAbsent() {
        val file = File.createTempFile("empty-il2cpp", ".apk")
        ZipOutputStream(file.outputStream()).use { }
        try { assertEquals("NOT_FOUND", Il2CppMetadataAnalyzer.analyze(file.absolutePath).status) }
        finally { file.delete() }
    }
}
