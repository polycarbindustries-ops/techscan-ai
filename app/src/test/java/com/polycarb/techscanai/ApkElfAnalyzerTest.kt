package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkElfAnalyzerTest {
    @Test
    fun inventoriesValidMinimalElfHeaderAndRejectsNonElfLibrary() {
        val apk = File.createTempFile("techscan-elf-fixture", ".apk")
        try {
            val elf = ByteArray(64)
            elf[0] = 0x7f
            elf[1] = 'E'.code.toByte()
            elf[2] = 'L'.code.toByte()
            elf[3] = 'F'.code.toByte()
            elf[4] = 2 // ELF64
            elf[5] = 1 // little endian
            elf[6] = 1 // ELF version
            elf[16] = 3 // ET_DYN
            elf[18] = 183.toByte() // AArch64
            ZipOutputStream(apk.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("lib/arm64-v8a/libsample.so"))
                zip.write(elf)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("lib/arm64-v8a/libnotelf.so"))
                zip.write(ByteArray(64) { 1 })
                zip.closeEntry()
            }

            val result = ApkElfAnalyzer.analyze(apk.absolutePath, emptyList())

            assertEquals(1, result.libraries.size)
            assertEquals("ELF64", result.libraries.single().elfClass)
            assertEquals("AArch64", result.libraries.single().machine)
            assertEquals("PARSED", result.libraries.single().status)
            assertEquals(1, result.skipped)
            assertTrue(result.report.contains("STATIC READ-ONLY INSPECTION"))
            assertFalse(result.report.contains("disassembly performed"))
        } finally {
            apk.delete()
        }
    }
}
