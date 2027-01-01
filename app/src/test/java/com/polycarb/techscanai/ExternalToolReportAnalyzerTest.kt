package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExternalToolReportAnalyzerTest {
    private fun input(name: String, text: String) =
        ExternalToolInput(name, "text/plain", text.toByteArray(Charsets.UTF_8))

    @Test fun emptyFileIsExplicitlyMarked() {
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(ExternalToolInput("empty.txt", "text/plain", byteArrayOf())), "2027-01-01T00:00:00Z")
        assertEquals("EMPTY_FILE", result.records.single().status)
    }

    @Test fun validJsonIsStructurallyValidatedButNotTrusted() {
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(input("mobsf-report.json", """{"tool":"MobSF","findings":[]}""")), "now")
        val item = result.records.single()
        assertEquals("VALIDATED", item.status)
        assertEquals("MobSF", item.detectedTool)
        assertEquals("EXTERNAL_UNVERIFIED", item.toJson().getString("claim_trust"))
    }

    @Test fun invalidJsonRemainsIncomplete() {
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(input("report.json", """{"findings":""")), "now")
        assertEquals("INCOMPLETE", result.records.single().status)
    }

    @Test fun malformedCsvRemainsIncomplete() {
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(input("report.csv", "name,detail\n\"open,quote")), "now")
        assertEquals("INCOMPLETE", result.records.single().status)
    }

    @Test fun zipTraversalEntriesAreSkipped() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("../escape.txt"))
            zip.write("unsafe".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("reports/scan.txt"))
            zip.write("JADX report".toByteArray())
            zip.closeEntry()
        }
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(ExternalToolInput("bundle.zip", "application/zip", out.toByteArray())), "now")
        assertEquals(2, result.records.size)
        assertEquals("ZIP", result.records.first().format)
        assertEquals("IMPORTED_UNVERIFIED", result.records.first().status)
        assertEquals("JADX", result.records.last().detectedTool)
        assertEquals(64, result.records.first().sha256.length)
        assertTrue(result.skipped >= 1)
    }

    @Test fun zipEntryCountIsBounded() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            repeat(ExternalToolReportAnalyzer.MAX_ZIP_ENTRIES + 2) { index ->
                zip.putNextEntry(ZipEntry("r$index.txt"))
                zip.write("report".toByteArray())
                zip.closeEntry()
            }
        }
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(ExternalToolInput("many.zip", "application/zip", out.toByteArray())), "now")
        // One additional record represents the ZIP container itself; entry records remain capped.
        assertTrue(result.records.size <= ExternalToolReportAnalyzer.MAX_ZIP_ENTRIES + 1)
        assertTrue(result.records.count { it.fileName != "many.zip" } <= ExternalToolReportAnalyzer.MAX_ZIP_ENTRIES)
        assertTrue(result.skipped > 0)
    }

    @Test fun sha256IsRecordedAndMatchesKnownValue() {
        val item = ExternalToolReportAnalyzer.importFiles(listOf(input("report.txt", "abc")), "now").records.single()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", item.sha256)
    }

    @Test fun oversizedInputIsNotParsed() {
        val bytes = ByteArray(ExternalToolReportAnalyzer.MAX_FILE_BYTES + 1) { 65 }
        val result = ExternalToolReportAnalyzer.importFiles(
            listOf(ExternalToolInput("large.txt", "text/plain", bytes)), "now")
        assertEquals("INCOMPLETE", result.records.single().status)
    }
}
