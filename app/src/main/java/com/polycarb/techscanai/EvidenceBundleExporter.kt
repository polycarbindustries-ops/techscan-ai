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
    val addedAtUtc: String
)

object EvidenceBundleExporter {
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun build(
        report: String,
        evidenceJson: String,
        evidenceCsv: String,
        masterPrompt: String,
        screenshot: ScreenshotEvidence?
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
            .put("screenshot", screenshot?.let {
                JSONObject()
                    .put("included", true)
                    .put("path", screenshotPath)
                    .put("original_name", it.fileName)
                    .put("mime_type", it.mimeType)
                    .put("bytes", it.bytes.size)
                    .put("sha256", sha256(it.bytes))
                    .put("added_at_utc", it.addedAtUtc)
                    .put("interpretation", "Image bytes are included as user-selected evidence; TechScan AI does not interpret image contents.")
            } ?: JSONObject().put("included", false).put("reason", "No screenshot was explicitly imported."))
            .put("limitations", JSONArray(listOf(
                "Evidence coverage is not a measure of complete source-code recovery.",
                "APK-derived DEX and native evidence is not original source code.",
                "Imported source files are not cryptographically proven to match the installed APK.",
                "The bundle contains only files listed in this manifest; it does not upload data."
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
