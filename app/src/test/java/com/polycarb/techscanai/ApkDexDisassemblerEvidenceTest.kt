package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkDexDisassemblerEvidenceTest {
    @Test
    fun malformedDexIsReportedAsSkippedWithoutCrashing() {
        val apk = File.createTempFile("techscan-dex-fixture", ".apk")
        try {
            ZipOutputStream(apk.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("classes.dex"))
                zip.write(ByteArray(128) { 0x41 })
                zip.closeEntry()
            }

            val result = ApkDexDisassembler.analyze(apk.absolutePath, emptyList())

            assertEquals(0, result.dexFilesParsed)
            assertEquals(1, result.skipped)
            assertTrue(result.report.contains("PARSE WARNING"))
        } finally {
            apk.delete()
        }
    }
}
