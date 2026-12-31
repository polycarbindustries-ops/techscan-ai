package com.polycarb.techscanai

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class EvidenceBundleExporterTest {
    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertFalse("Duplicate ZIP entry: ${entry.name}", entries.containsKey(entry.name))
                entries[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        return entries
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun assertManifestHashes(entries: Map<String, ByteArray>) {
        val manifest = JSONObject(String(entries.getValue("manifest.json"), Charsets.UTF_8))
        val contents = manifest.getJSONArray("bundle_contents")
        val listedPaths = mutableSetOf<String>()
        for (index in 0 until contents.length()) {
            val item = contents.getJSONObject(index)
            val path = item.getString("path")
            assertTrue("Manifest references missing file: $path", entries.containsKey(path))
            assertTrue("Duplicate manifest path: $path", listedPaths.add(path))
            val data = entries.getValue(path)
            assertEquals(data.size, item.getInt("bytes"))
            assertEquals(sha256(data), item.getString("sha256"))
        }
        assertEquals(entries.keys - "manifest.json", listedPaths)
    }

    @Test
    fun exportsRequiredFilesAndValidHashesWithoutScreenshot() {
        val report = "FINAL REPORT"
        val json = """{"status":"VERIFIED"}"""
        val csv = "field,value"
        val prompt = "ONE-PASS BUILD MODE"

        val entries = unzip(EvidenceBundleExporter.build(report, json, csv, prompt, null))

        assertEquals(setOf(
            "FINAL_CHATGPT_REPORT.txt",
            "evidence.json",
            "evidence.csv",
            "chatgpt_master_prompt.txt",
            "manifest.json"
        ), entries.keys)
        assertEquals(report, String(entries.getValue("FINAL_CHATGPT_REPORT.txt"), Charsets.UTF_8))
        assertEquals(json, String(entries.getValue("evidence.json"), Charsets.UTF_8))
        assertEquals(csv, String(entries.getValue("evidence.csv"), Charsets.UTF_8))
        assertEquals(prompt, String(entries.getValue("chatgpt_master_prompt.txt"), Charsets.UTF_8))
        val manifest = JSONObject(String(entries.getValue("manifest.json"), Charsets.UTF_8))
        assertFalse(manifest.getJSONObject("screenshot").getBoolean("included"))
        assertManifestHashes(entries)
    }

    @Test
    fun includesOnlyExplicitScreenshotAndHashesExactBytes() {
        val imageBytes = byteArrayOf(0x50, 0x4E, 0x47, 0x01, 0x02)
        val screenshot = ScreenshotEvidence(
            fileName = "reviewed-screen.png",
            mimeType = "image/png",
            bytes = imageBytes,
            sha256 = EvidenceBundleExporter.sha256(imageBytes),
            addedAtUtc = "2026-12-31T00:00:00Z"
        )

        val entries = unzip(EvidenceBundleExporter.build("r", "{}", "c", "p", screenshot))

        assertTrue(entries.containsKey("screenshots/reviewed-screen.png"))
        assertArrayEquals(imageBytes, entries.getValue("screenshots/reviewed-screen.png"))
        val manifest = JSONObject(String(entries.getValue("manifest.json"), Charsets.UTF_8))
        val screenshotMetadata = manifest.getJSONObject("screenshot")
        assertTrue(screenshotMetadata.getBoolean("included"))
        assertEquals("screenshots/reviewed-screen.png", screenshotMetadata.getString("path"))
        assertEquals(sha256(imageBytes), screenshotMetadata.getString("sha256"))
        assertManifestHashes(entries)
    }

    @Test
    fun sanitizesScreenshotFilenameAndPreservesImageExtension() {
        val imageBytes = byteArrayOf(1, 2, 3)
        val screenshot = ScreenshotEvidence(
            fileName = "../../private..capture.jpeg",
            mimeType = "image/jpeg",
            bytes = imageBytes,
            sha256 = EvidenceBundleExporter.sha256(imageBytes),
            addedAtUtc = "2026-12-31T00:00:00Z"
        )

        val entries = unzip(EvidenceBundleExporter.build("r", "{}", "c", "p", screenshot))
        val imagePath = entries.keys.single { it.startsWith("screenshots/") }

        assertEquals("screenshots/private_capture.jpg", imagePath)
        assertFalse(imagePath.contains("../"))
        assertManifestHashes(entries)
    }

    @Test
    fun screenshotManifestHashUsesArchivedBytesNotCallerSuppliedHash() {
        val imageBytes = byteArrayOf(9, 8, 7, 6)
        val screenshot = ScreenshotEvidence(
            fileName = "hash-check.png",
            mimeType = "image/png",
            bytes = imageBytes,
            sha256 = "incorrect-caller-supplied-hash",
            addedAtUtc = "2026-12-31T00:00:00Z"
        )

        val entries = unzip(EvidenceBundleExporter.build("r", "{}", "c", "p", screenshot))
        val manifest = JSONObject(String(entries.getValue("manifest.json"), Charsets.UTF_8))
        val metadata = manifest.getJSONObject("screenshot")

        assertEquals(sha256(imageBytes), metadata.getString("sha256"))
        assertManifestHashes(entries)
    }

}
