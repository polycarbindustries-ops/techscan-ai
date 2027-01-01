package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameProgressionEvidenceAnalyzerTest {
    @Test fun recordsLevelCurrencyUnlockAndEvidenceWithoutInferringRates() {
        val result = GameProgressionEvidenceAnalyzer.analyze(
            "LEVEL | Level 4 | complete stage 3 | level changes from 3 to 4 | level-up.png\n" +
            "CURRENCY | Coins | finish daily task | +50 coins | reward-screen.png\n" +
            "UNLOCK | Desert map | reach level 10 | map becomes selectable | map-menu.png"
        )
        assertEquals(3, result.records.size)
        assertEquals("CURRENCY", result.records[1].category)
        assertTrue(result.report.contains("No progression formula"))
        assertTrue(result.json.toString().contains("USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED"))
    }

    @Test fun flagsIncompleteLinesAndCapsRecords() {
        val input = buildString {
            appendLine("LEVEL | missing fields")
            repeat(GameProgressionEvidenceAnalyzer.MAX_RECORDS + 2) {
                appendLine("XP | XP | win match | +100 XP | result-$it")
            }
        }
        val result = GameProgressionEvidenceAnalyzer.analyze(input)
        assertEquals(GameProgressionEvidenceAnalyzer.MAX_RECORDS, result.records.size)
        assertTrue(result.incompleteLines.contains(1))
        assertTrue(result.json.optBoolean("input_or_record_truncated"))
    }

    @Test fun unknownCategoryIsRetainedAsOtherAndEmptyInputStaysUnknown() {
        val parsed = GameProgressionEvidenceAnalyzer.analyze("CUSTOM | badge | complete challenge | badge unlocked | badge.png")
        assertEquals("OTHER", parsed.records.single().category)
        val empty = GameProgressionEvidenceAnalyzer.analyze("")
        assertTrue(empty.records.isEmpty())
        assertTrue(empty.report.contains("remain UNKNOWN"))
    }
}
