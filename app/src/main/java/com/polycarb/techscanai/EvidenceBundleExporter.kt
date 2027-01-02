package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ScreenshotEvidence(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val sha256: String,
    val addedAtUtc: String,
    val ocrText: String = "",
    val ocrStatus: String = "NOT_RUN",
    val ocrLineCount: Int = 0,
    val sourceType: String = "USER_SELECTED_SCREENSHOT",
    val sourceVideoName: String = "",
    val frameTimestampMs: Long? = null
)

object EvidenceBundleExporter {
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun build(
        report: String,
        evidenceJson: String,
        evidenceCsv: String,
        masterPrompt: String,
        screenshot: ScreenshotEvidence?,
        deepResearchPrompt: String = "",
        sourceArchitectureReport: String = "",
        researchAnalysisReport: String = "",
        cleanRoomBrief: String = "",
        assetCollectionReport: String = "",
        singleFileDossier: String = "",
        additionalScreenshots: List<ScreenshotEvidence> = emptyList()
    ): ByteArray {
        val files = linkedMapOf(
            "FINAL_CHATGPT_REPORT.txt" to report.toByteArray(Charsets.UTF_8),
            "evidence.json" to evidenceJson.toByteArray(Charsets.UTF_8),
            "evidence.csv" to evidenceCsv.toByteArray(Charsets.UTF_8),
            "chatgpt_master_prompt.txt" to masterPrompt.toByteArray(Charsets.UTF_8)
        )
        val screenshotPath = screenshot?.let {
            val extension = when (it.mimeType.lowercase()) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/webp" -> "webp"
                else -> "png"
            }
            val rawName = it.fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
            val safeName = rawName.substringBeforeLast('.', rawName).replace(Regex("\\.{2,}"), "_").trim('.').ifBlank { "screenshot" }
            "screenshots/" + safeName + "." + extension
        }
        if (screenshot != null && screenshotPath != null) files[screenshotPath] = screenshot.bytes
        val extraScreenshots = additionalScreenshots.distinctBy { sha256(it.bytes) }
            .filterNot { it.sha256 == screenshot?.let { primary -> sha256(primary.bytes) } }
            .take((VisualWorkflowEvidenceAnalyzer.MAX_SCREENSHOTS - if (screenshot != null) 1 else 0).coerceAtLeast(0))
        extraScreenshots.forEachIndexed { index, shot ->
            val ext = when (shot.mimeType.lowercase()) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/webp" -> "webp"
                else -> "png"
            }
            val raw = shot.fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").take(70)
            val safe = raw.substringBeforeLast('.', raw).replace(Regex("\\.{2,}"), "_").trim('.').ifBlank { "screen" }
            files["screenshots/batch-${index + 1}-${safe}.${ext}"] = shot.bytes
        }
        if (deepResearchPrompt.isNotBlank()) files["deep_research_prompt.txt"] = deepResearchPrompt.toByteArray(Charsets.UTF_8)
        if (sourceArchitectureReport.isNotBlank()) files["source_architecture_map.txt"] = sourceArchitectureReport.toByteArray(Charsets.UTF_8)
        if (researchAnalysisReport.isNotBlank()) files["research_gap_and_contradiction_review.txt"] = researchAnalysisReport.toByteArray(Charsets.UTF_8)
        if (cleanRoomBrief.isNotBlank()) files["clean_room_source_free_brief.txt"] = cleanRoomBrief.toByteArray(Charsets.UTF_8)
        if (assetCollectionReport.isNotBlank()) files["smart_asset_collection_report.txt"] = assetCollectionReport.toByteArray(Charsets.UTF_8)
        if (singleFileDossier.isNotBlank()) files["CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt"] = singleFileDossier.toByteArray(Charsets.UTF_8)

        val manifestFiles = JSONArray()
        files.forEach { (name, bytes) ->
            manifestFiles.put(JSONObject()
                .put("path", name)
                .put("bytes", bytes.size)
                .put("sha256", sha256(bytes)))
        }
        val manifest = JSONObject()
            .put("schema_version", "1.0")
            .put("generated_at_utc", Instant.now().toString())
            .put("bundle_contents", manifestFiles)
            .put("manifest_hash_note", "manifest.json is intentionally excluded from its own file hash list.")
            .put("screenshots", JSONArray((listOfNotNull(screenshot) + extraScreenshots).map { shot -> JSONObject()
                .put("original_name", shot.fileName).put("mime_type", shot.mimeType).put("bytes", shot.bytes.size)
                .put("sha256", sha256(shot.bytes)).put("added_at_utc", shot.addedAtUtc)
                .put("ocr_status", shot.ocrStatus)
                .put("ocr_line_count", shot.ocrLineCount)
                .put("ocr_text_char_count", shot.ocrText.length)
                .put("source_type", shot.sourceType)
                .put("source_video_name", if (shot.sourceVideoName.isBlank()) JSONObject.NULL else shot.sourceVideoName)
                .put("frame_timestamp_ms", shot.frameTimestampMs ?: JSONObject.NULL)
                .put("interpretation", "User-selected screenshot or sampled video-frame bytes; OCR may be included when completed locally, but semantic visual interpretation is not performed.") }))
            .put("screenshot", screenshot?.let {
                JSONObject()
                    .put("included", true)
                    .put("path", screenshotPath)
                    .put("original_name", it.fileName)
                    .put("mime_type", it.mimeType)
                    .put("bytes", it.bytes.size)
                    .put("sha256", sha256(it.bytes))
                    .put("added_at_utc", it.addedAtUtc)
                    .put("ocr_status", it.ocrStatus)
                    .put("ocr_line_count", it.ocrLineCount)
                    .put("ocr_text_char_count", it.ocrText.length)
                    .put("source_type", it.sourceType)
                    .put("source_video_name", if (it.sourceVideoName.isBlank()) JSONObject.NULL else it.sourceVideoName)
                    .put("frame_timestamp_ms", it.frameTimestampMs ?: JSONObject.NULL)
                    .put("interpretation", "Image bytes are included as user-selected evidence; local OCR may be included, but TechScan AI does not perform semantic visual interpretation.")
            } ?: JSONObject().put("included", false).put("reason", "No screenshot was explicitly imported."))
            .put("limitations", JSONArray(listOf(
                "Evidence coverage is not a measure of complete source-code recovery.",
                "APK-derived DEX and native evidence is not original source code.",
                "Imported source files are not cryptographically proven to match the installed APK.",
                "The bundle contains only files listed in this manifest; it does not upload data.",
                "Plain UTF-8 TXT files can also be exported separately and uploaded directly to ChatGPT; ZIP ingestion availability depends on the receiving platform."
            )))

        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }
}
