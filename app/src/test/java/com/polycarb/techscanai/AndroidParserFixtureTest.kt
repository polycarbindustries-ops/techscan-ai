package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AndroidParserFixtureTest {
    @Test
    fun decodesMinimalSyntheticBinaryXmlStringPool() {
        val apk = zipOf("AndroidManifest.xml" to minimalBinaryXml())
        val result = AndroidBinaryXmlAnalyzer.analyze(apk.absolutePath)

        assertEquals(1, result.files.size)
        assertEquals("DECODED", result.files.single().status)
        assertTrue(result.files.single().xml.isEmpty())
        assertEquals(0, result.files.single().elements)
    }

    @Test
    fun reportsOutOfBoundsBinaryXmlChunkAsDecodeFailureNotCrash() {
        val malformed = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 3)
            putShort(2, 8)
            putInt(4, 16)
            putShort(8, 1)
            putShort(10, 8)
            putInt(12, 128)
        }.array()
        val apk = zipOf("AndroidManifest.xml" to malformed)
        val result = AndroidBinaryXmlAnalyzer.analyze(apk.absolutePath)

        assertEquals(1, result.files.size)
        assertTrue(result.files.single().status.startsWith("DECODE_FAILED:"))
        assertTrue(result.files.single().xml.contains("failed safely"))
    }

    @Test
    fun acceptsMinimalResourceTableHeaderWithoutInventingPackageData() {
        val table = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 2)
            putShort(2, 12)
            putInt(4, 12)
            putInt(8, 0)
        }.array()
        val apk = zipOf("resources.arsc" to table)
        val result = AndroidResourceTableAnalyzer.analyze(apk.absolutePath, emptyList())

        assertEquals(1, result.files.size)
        assertTrue(result.files.single().status.contains("valid table header"))
        assertEquals(null, result.files.single().packageName)
        assertEquals(0, result.files.single().resourceEntryCount)
    }

    @Test
    fun skipsMalformedAndTruncatedResourceTablesSafely() {
        val malformed = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 2)
            putShort(2, 12)
            putInt(4, 4096)
            putInt(8, 0)
        }.array()
        val apk = zipOf("resources.arsc" to malformed)
        val result = AndroidResourceTableAnalyzer.analyze(apk.absolutePath, emptyList())

        assertTrue(result.files.isEmpty())
        assertEquals(1, result.skipped)
        assertFalse(result.truncated)
    }

    @Test
    fun rejectsResourceTableChildChunkWithInvalidDeclaredBounds() {
        val malformed = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 2) // RES_TABLE_TYPE
            putShort(2, 12)
            putInt(4, 20)
            putInt(8, 1)
            putShort(12, 0x0200) // RES_TABLE_PACKAGE_TYPE
            putShort(14, 8)
            putInt(16, 4) // Smaller than the chunk header.
        }.array()
        val apk = zipOf("resources.arsc" to malformed)
        try {
            val result = AndroidResourceTableAnalyzer.analyze(apk.absolutePath, emptyList())
            assertTrue(result.files.isEmpty())
            assertEquals(1, result.skipped)
        } finally {
            apk.delete()
        }
    }

    @Test
    fun boundsOversizedBinaryXmlAndHandlesCorruptZipWithoutThrowing() {
        val oversized = zipOf("AndroidManifest.xml" to ByteArray(256 * 1024 + 1))
        val oversizedResult = AndroidBinaryXmlAnalyzer.analyze(oversized.absolutePath)
        assertTrue(oversizedResult.files.isEmpty())
        assertTrue(oversizedResult.truncated > 0)
        assertTrue(oversizedResult.skipped > 0)

        val corrupt = File.createTempFile("techscan-corrupt", ".apk").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        }
        try {
            val corruptResult = AndroidBinaryXmlAnalyzer.analyze(corrupt.absolutePath)
            assertTrue(corruptResult.files.isEmpty())
            assertEquals(1, corruptResult.skipped)
        } finally {
            corrupt.delete()
        }
    }

    @Test
    fun skipsOversizedResourceTableWithinDeclaredZipEntryLimit() {
        val oversized = zipOf("resources.arsc" to ByteArray(8 * 1024 * 1024 + 1))
        try {
            val result = AndroidResourceTableAnalyzer.analyze(oversized.absolutePath, emptyList())
            assertTrue(result.files.isEmpty())
            assertEquals(1, result.skipped)
            assertTrue(result.truncated)
        } finally {
            oversized.delete()
        }
    }

    @Test
    fun enforcesAggregateResourceTableByteLimitAcrossBaseAndSplits() {
        val payload = minimalResourceTable(6 * 1024 * 1024)
        val base = zipOf("resources.arsc" to payload)
        val splitOne = zipOf("resources.arsc" to payload)
        val splitTwo = zipOf("resources.arsc" to payload)
        try {
            val result = AndroidResourceTableAnalyzer.analyze(
                base.absolutePath,
                listOf(splitOne.absolutePath, splitTwo.absolutePath)
            )
            assertEquals(3, result.containersInspected)
            assertEquals(2, result.files.size)
            assertEquals(1, result.skipped)
            assertTrue(result.truncated)
            assertEquals(12 * 1024 * 1024, result.files.sumOf { it.bytes })
        } finally {
            base.delete()
            splitOne.delete()
            splitTwo.delete()
        }
    }

    private fun minimalResourceTable(size: Int): ByteArray {
        require(size >= 12)
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 2) // RES_TABLE_TYPE
            putShort(2, 12) // header size
            putInt(4, size) // declared table size
            putInt(8, 0) // package count
        }.array()
    }

    private fun minimalBinaryXml(): ByteArray {
        // Root XML chunk (8 bytes) + one UTF-8 string-pool chunk (36 bytes).
        val bytes = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        bytes.putShort(0, 3)
        bytes.putShort(2, 8)
        bytes.putInt(4, 44)

        val p = 8
        bytes.putShort(p, 1)       // RES_STRING_POOL_TYPE
        bytes.putShort(p + 2, 28) // string-pool header size
        bytes.putInt(p + 4, 36)   // chunk size
        bytes.putInt(p + 8, 1)    // string count
        bytes.putInt(p + 12, 0)   // style count
        bytes.putInt(p + 16, 0x100) // UTF-8 flag
        bytes.putInt(p + 20, 32)  // strings start
        bytes.putInt(p + 24, 0)   // styles start
        bytes.putInt(p + 28, 0)   // first string offset
        // UTF-8 string payload: UTF-16 length, byte length, character, NUL.
        bytes.put(p + 32, 1)
        bytes.put(p + 33, 1)
        bytes.put(p + 34, 'x'.code.toByte())
        bytes.put(p + 35, 0)
        return bytes.array()
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): File {
        val file = File.createTempFile("techscan-fixture", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }
}
