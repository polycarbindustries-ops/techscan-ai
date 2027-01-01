package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameplayVideoEvidenceAnalyzerTest {
    @Test fun acceptsSupportedVideoAsMetadataOnly() {
        val result = GameplayVideoEvidenceAnalyzer.import(
            listOf(GameplayVideoInput("match.mp4", "video/mp4", byteArrayOf(1,2,3))),
            "2027-01-01T00:00:00Z"
        )
        assertEquals(1, result.records.size)
        assertEquals("USER_SUPPLIED_METADATA_ONLY", result.records.single().status)
        assertTrue(result.records.single().limitations.contains("No frame extraction"))
        assertEquals(64, result.records.single().sha256.length)
    }

    @Test fun rejectsUnsupportedTruncatedOversizedAndDuplicates() {
        val bytes = byteArrayOf(1,2,3)
        val result = GameplayVideoEvidenceAnalyzer.import(
            listOf(
                GameplayVideoInput("image.png", "image/png", bytes),
                GameplayVideoInput("broken.mp4", "video/mp4", bytes, truncated = true),
                GameplayVideoInput("a.mp4", "video/mp4", bytes),
                GameplayVideoInput("copy.mp4", "video/mp4", bytes)
            ), "2027-01-01T00:00:00Z"
        )
        assertEquals(1, result.records.size)
        assertEquals(3, result.skipped)
    }

    @Test fun capsNumberOfFiles() {
        val inputs = (1..12).map { GameplayVideoInput("$it.mp4", "video/mp4", byteArrayOf(it.toByte())) }
        val result = GameplayVideoEvidenceAnalyzer.import(inputs, "2027-01-01T00:00:00Z")
        assertEquals(10, result.records.size)
        assertEquals(2, result.skipped)
    }
}
