package com.polycarb.techscanai

import java.security.MessageDigest

data class GameplayVideoInput(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val truncated: Boolean = false
)

data class GameplayVideoRecord(
    val evidenceId: String,
    val fileName: String,
    val mimeType: String,
    val byteCount: Int,
    val sha256: String,
    val importedAtUtc: String,
    val status: String,
    val limitations: String
)

data class GameplayVideoImportResult(
    val records: List<GameplayVideoRecord>,
    val skipped: Int,
    val totalBytes: Long,
    val report: String
)

/**
 * Metadata/provenance-only intake. It deliberately does not decode, execute,
 * upload, play or interpret video frames.
 */
object GameplayVideoEvidenceAnalyzer {
    const val MAX_FILES = 10
    const val MAX_FILE_BYTES = 100 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 200 * 1024 * 1024
    private val supportedMime = setOf("video/mp4", "video/webm", "video/quicktime", "video/x-matroska")

    fun import(inputs: List<GameplayVideoInput>, importedAtUtc: String): GameplayVideoImportResult {
        val records = mutableListOf<GameplayVideoRecord>()
        val hashes = mutableSetOf<String>()
        var skipped = 0
        var total = 0L
        inputs.take(MAX_FILES).forEachIndexed { index, input ->
            val mime = input.mimeType.substringBefore(';').trim().lowercase()
            if (input.truncated || input.bytes.isEmpty() || input.bytes.size > MAX_FILE_BYTES ||
                mime !in supportedMime || total + input.bytes.size > MAX_TOTAL_BYTES) {
                skipped++
                return@forEachIndexed
            }
            val hash = sha256(input.bytes)
            if (!hashes.add(hash)) {
                skipped++
                return@forEachIndexed
            }
            total += input.bytes.size
            val safeName = input.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "gameplay-video" }
            records += GameplayVideoRecord(
                "GAME-VIDEO-${records.size + 1}", safeName, mime, input.bytes.size, hash,
                importedAtUtc, "USER_SUPPLIED_METADATA_ONLY",
                "No frame extraction, OCR, playback, visual interpretation, upload or gameplay inference performed."
            )
        }
        val report = buildString {
            appendLine("GAMEPLAY VIDEO EVIDENCE — METADATA ONLY")
            appendLine("Accepted: ${records.size}; skipped/limited/duplicate: $skipped; retained bytes: $total")
            records.forEach { appendLine("${it.evidenceId} | ${it.fileName} | ${it.mimeType} | bytes=${it.byteCount} | SHA-256=${it.sha256} | ${it.status}") }
            appendLine("Video metadata is not evidence of the gameplay events depicted. No semantic video analysis was performed.")
        }.trim()
        return GameplayVideoImportResult(records, skipped + (inputs.size - minOf(inputs.size, MAX_FILES)), total, report)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
