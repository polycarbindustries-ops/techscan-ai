package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ScreenshotEvidenceLedgerMapperTest {
    private fun shot(
        name: String = "screen.png",
        text: String = "",
        sourceType: String = "USER_SELECTED_SCREENSHOT",
        videoName: String = "",
        timestamp: Long? = null,
        bytesOverride: ByteArray? = null
    ): ScreenshotEvidence {
        val bytes = bytesOverride ?: name.toByteArray()
        return ScreenshotEvidence(
            name, "image/png", bytes, EvidenceBundleExporter.sha256(bytes), "2027-01-01T00:00:00Z",
            ocrText = text, ocrStatus = if (text.isBlank()) "COMPLETED_NO_TEXT_DETECTED" else "COMPLETED_LATIN_TEXT_DETECTED",
            ocrLineCount = if (text.isBlank()) 0 else 1,
            sourceType = sourceType, sourceVideoName = videoName, frameTimestampMs = timestamp
        )
    }

    @Test fun recordsImportedFileMetadataWithoutClaimingGameplayTruth() {
        val entry = ScreenshotEvidenceLedgerMapper.toEntries(listOf(shot())).single()
        assertEquals("VERIFIED", entry.label)
        assertTrue(entry.locator.contains("SHA-256="))
        assertTrue(entry.limitations.contains("not the depicted gameplay"))
    }

    @Test fun keepsOcrAsLowConfidenceProbableEvidence() {
        val entries = ScreenshotEvidenceLedgerMapper.toEntries(listOf(shot(text = "PLAY NOW")))
        assertEquals(2, entries.size)
        val ocr = entries[1]
        assertEquals("PROBABLE", ocr.label)
        assertEquals("LOW", ocr.confidence)
        assertTrue(ocr.claim.contains("PLAY NOW"))
        assertTrue(ocr.limitations.contains("not verified gameplay logic"))
    }

    @Test fun preservesVideoFrameNameAndTimestamp() {
        val entry = ScreenshotEvidenceLedgerMapper.toEntries(
            listOf(shot(sourceType = "VIDEO_FRAME", videoName = "match.mp4", timestamp = 12500))
        ).single()
        assertTrue(entry.locator.contains("video=match.mp4"))
        assertTrue(entry.locator.contains("timestamp_ms=12500"))
    }

    @Test fun deduplicatesByHashAndBoundsRecords() {
        val duplicate = shot(name = "renamed.png", bytesOverride = "screen.png".toByteArray())
        assertEquals(1, ScreenshotEvidenceLedgerMapper.toEntries(listOf(shot(), duplicate)).size)
        assertTrue(ScreenshotEvidenceLedgerMapper.toEntries((1..110).map { shot(name = "s$it.png") }).size <= 100)
    }
}
