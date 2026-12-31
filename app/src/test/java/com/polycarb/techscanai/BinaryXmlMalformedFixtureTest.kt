package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BinaryXmlMalformedFixtureTest {
    @Test
    fun rejectsRootChunkDeclaredBeyondAvailableBytesWithoutCrashing() {
        val bytes = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 3)
            putShort(2, 8)
            putInt(4, 4096)
        }.array()
        val apk = zipOf("AndroidManifest.xml" to bytes)
        try {
            val result = AndroidBinaryXmlAnalyzer.analyze(apk.absolutePath)
            assertEquals(1, result.files.size)
            assertTrue(result.files.single().status.startsWith("DECODE_FAILED:"))
            assertTrue(result.files.single().xml.contains("failed safely"))
        } finally {
            apk.delete()
        }
    }

    @Test
    fun rejectsStringPoolOffsetOutsideItsChunkWithoutCrashing() {
        val bytes = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 3)
            putShort(2, 8)
            putInt(4, 44)
            putShort(8, 1)       // RES_STRING_POOL_TYPE
            putShort(10, 28)     // header size
            putInt(12, 36)       // chunk size
            putInt(16, 1)        // string count
            putInt(20, 0)        // style count
            putInt(24, 0x100)    // UTF-8
            putInt(28, 32)       // strings start
            putInt(32, 0)        // styles start
            putInt(36, 0x7fff)   // invalid string offset
        }.array()
        val apk = zipOf("AndroidManifest.xml" to bytes)
        try {
            val result = AndroidBinaryXmlAnalyzer.analyze(apk.absolutePath)
            assertEquals(1, result.files.size)
            assertTrue(result.files.single().status.startsWith("DECODE_FAILED:"))
        } finally {
            apk.delete()
        }
    }

    private fun zipOf(name: String, bytes: ByteArray): File {
        val file = File.createTempFile("techscan-xml-fixture", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
        return file
    }
}
