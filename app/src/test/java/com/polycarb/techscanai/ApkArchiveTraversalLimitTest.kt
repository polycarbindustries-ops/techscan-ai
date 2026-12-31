package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkArchiveTraversalLimitTest {
    @Test
    fun analyzersStopAfterBoundedNumberOfZipEntries() {
        val apk = createArchiveWithLateEvidenceEntry()
        try {
            val assets = ApkAssetAnalyzer.analyze(apk.absolutePath)
            assertTrue(assets.files.isEmpty())
            assertTrue(assets.skipped > 0)
            assertTrue(assets.report.contains("10000 ZIP entries inspected per APK container"))

            val clues = ApkCodeClueAnalyzer.analyze(apk.absolutePath, emptyList())
            assertEquals(0, clues.dexFilesParsed)
            assertTrue(clues.skipped > 0)
            assertTrue(clues.report.contains("10000 ZIP entries inspected per APK container"))

            val binaries = ApkBinaryAnalyzer.analyze(apk.absolutePath, emptyList())
            assertEquals(0, binaries.dexCount)
            assertTrue(binaries.skipped > 0)
            assertTrue(binaries.report.contains("10000 ZIP entries per APK container"))
        } finally {
            apk.delete()
        }
    }

    private fun createArchiveWithLateEvidenceEntry(): File {
        val file = File.createTempFile("techscan-entry-limit", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            repeat(10_000) { index ->
                zip.putNextEntry(ZipEntry("ignored/entry-$index.bin"))
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("assets/late.txt"))
            zip.write("late evidence".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        return file
    }
}
