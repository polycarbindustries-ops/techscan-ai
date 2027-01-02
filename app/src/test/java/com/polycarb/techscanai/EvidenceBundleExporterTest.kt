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
    fun includesSingleFileDossierInBundleAndManifest() {
        val dossier = "SINGLE FILE DOSSIER — complete report and evidence JSON"
        val entries = unzip(EvidenceBundleExporter.build(
            report = "FINAL",
            evidenceJson = "{}",
            evidenceCsv = "field,value",
            masterPrompt = "MASTER",
            screenshot = null,
            singleFileDossier = dossier
        ))
        assertEquals(dossier, String(entries.getValue("CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt"), Charsets.UTF_8))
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

    @Test
    fun includesOptionalChatGptResearchReportsAndHashesThem() {
        val entries = unzip(EvidenceBundleExporter.build(
            report = "FINAL",
            evidenceJson = "{}",
            evidenceCsv = "field,value",
            masterPrompt = "MASTER",
            screenshot = null,
            deepResearchPrompt = "DEEP RESEARCH PROMPT",
            sourceArchitectureReport = "ARCHITECTURE MAP",
            researchAnalysisReport = "GAP AND CONTRADICTION REVIEW",
            cleanRoomBrief = "SOURCE-FREE BRIEF",
            assetCollectionReport = "ASSET RIGHTS SUMMARY"
        ))
        assertEquals("DEEP RESEARCH PROMPT", String(entries.getValue("deep_research_prompt.txt"), Charsets.UTF_8))
        assertEquals("ARCHITECTURE MAP", String(entries.getValue("source_architecture_map.txt"), Charsets.UTF_8))
        assertEquals("GAP AND CONTRADICTION REVIEW", String(entries.getValue("research_gap_and_contradiction_review.txt"), Charsets.UTF_8))
        assertEquals("SOURCE-FREE BRIEF", String(entries.getValue("clean_room_source_free_brief.txt"), Charsets.UTF_8))
        assertEquals("ASSET RIGHTS SUMMARY", String(entries.getValue("smart_asset_collection_report.txt"), Charsets.UTF_8))
        assertManifestHashes(entries)
    }

    @Test
    fun includesMultipleAdditionalScreenshotsWithManifestHashes() {
        val firstBytes = byteArrayOf(1, 2, 3)
        val secondBytes = byteArrayOf(4, 5, 6)
        val first = ScreenshotEvidence("home.png", "image/png", firstBytes, sha256(firstBytes), "now")
        val second = ScreenshotEvidence("settings.webp", "image/webp", secondBytes, sha256(secondBytes), "now")
        val entries = unzip(EvidenceBundleExporter.build(
            report = "FINAL", evidenceJson = "{}", evidenceCsv = "field,value",
            masterPrompt = "MASTER", screenshot = null,
            additionalScreenshots = listOf(first, second)
        ))
        val images = entries.keys.filter { it.startsWith("screenshots/") }
        assertEquals(2, images.size)
        assertTrue(images.any { it.endsWith(".png") })
        assertTrue(images.any { it.endsWith(".webp") })
        val manifest = JSONObject(String(entries.getValue("manifest.json"), Charsets.UTF_8))
        assertEquals(2, manifest.getJSONArray("screenshots").length())
        assertManifestHashes(entries)
    }

    @Test
    fun sanitizesBatchScreenshotPathsAndPreservesVideoFrameProvenance() {
        val imageBytes = byteArrayOf(7, 8, 9)
        val frame = ScreenshotEvidence(
            fileName = "../..//private..capture.webp",
            mimeType = "image/webp",
            bytes = imageBytes,
            sha256 = sha256(imageBytes),
            addedAtUtc = "2027-01-01T00:00:00Z",
            ocrText = "Play\nContinue",
            ocrStatus = "COMPLETED_LATIN_TEXT_DETECTED",
            ocrLineCount = 2,
            sourceType = "VIDEO_FRAME",
            sourceVideoName = "sample.mp4",
            frameTimestampMs = 2_500L
        )
        val entries = unzip(EvidenceBundleExporter.build(
            report = "FINAL", evidenceJson = "{}", evidenceCsv = "field,value",
            masterPrompt = "MASTER", screenshot = null,
            additionalScreenshots = listOf(frame)
        ))
        val imagePath = entries.keys.single { it.startsWith("screenshots/") }
        assertEquals("screenshots/batch-1-private_capture.webp", imagePath)
        assertFalse(imagePath.contains("../"))
        val manifest = JSONObject(String(entries.getValue("manifest.json"), Charsets.UTF_8))
        val metadata = manifest.getJSONArray("screenshots").getJSONObject(0)
        assertEquals("VIDEO_FRAME", metadata.getString("source_type"))
        assertEquals("COMPLETED_LATIN_TEXT_DETECTED", metadata.getString("ocr_status"))
        assertEquals(2, metadata.getInt("ocr_line_count"))
        assertEquals("Play\nContinue".length, metadata.getInt("ocr_text_char_count"))
        assertEquals("sample.mp4", metadata.getString("source_video_name"))
        assertEquals(2_500L, metadata.getLong("frame_timestamp_ms"))
        assertManifestHashes(entries)
    }

}
