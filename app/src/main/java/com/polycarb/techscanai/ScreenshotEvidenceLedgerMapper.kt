package com.polycarb.techscanai

/**
 * Adds traceable visual-import records to the common evidence ledger.
 * File/hash metadata is directly recorded; OCR remains a low-confidence hypothesis.
 */
object ScreenshotEvidenceLedgerMapper {
    const val MAX_RECORDS = 100

    fun toEntries(input: List<ScreenshotEvidence>): List<EvidenceLedgerEntry> {
        return input.distinctBy { it.sha256 }.take(MAX_RECORDS).flatMapIndexed { index, shot ->
            val number = index + 1
            val sourceType = shot.sourceType.take(40).ifBlank { "USER_SELECTED_SCREENSHOT" }
            val videoContext = if (shot.sourceType == "VIDEO_FRAME") {
                " | video=${shot.sourceVideoName.take(80)} | timestamp_ms=${shot.frameTimestampMs ?: "UNKNOWN"}"
            } else ""
            val locator = "${shot.fileName.take(120)} | SHA-256=${shot.sha256}$videoContext"
            val metadata = EvidenceLedgerEntry(
                id = "VISUAL-$number",
                category = "Visual evidence provenance",
                claim = "User-selected visual evidence imported; source_type=$sourceType; mime=${shot.mimeType.take(80)}; bytes=${shot.bytes.size}.",
                label = "VERIFIED",
                source = "User-selected local image/video frame",
                locator = locator,
                method = "Local import metadata and SHA-256 fingerprint recorded",
                collectedAt = shot.addedAtUtc,
                confidence = "HIGH",
                limitations = "This verifies only the imported bytes and recorded metadata, not the depicted gameplay, screen meaning, authenticity of the original capture, or ownership."
            )
            val ocr = if (shot.ocrText.isBlank()) emptyList() else listOf(
                EvidenceLedgerEntry(
                    id = "VISUAL-OCR-$number",
                    category = "OCR text observation",
                    claim = "Machine-extracted text from ${shot.fileName.take(120)}: ${shot.ocrText.take(700)}",
                    label = "PROBABLE",
                    source = "On-device ML Kit OCR",
                    locator = locator,
                    method = "Bundled Latin/Devanagari OCR; status=${shot.ocrStatus}; lines=${shot.ocrLineCount}",
                    collectedAt = shot.addedAtUtc,
                    confidence = "LOW",
                    limitations = "OCR may omit, misread, reorder or invent characters. Treat as a search/review hint only; compare against the original image before relying on it. It is not verified gameplay logic."
                )
            )
            listOf(metadata) + ocr
        }
    }
}
