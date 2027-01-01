package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameMechanicsEvidenceAnalyzerTest {
    @Test fun parsesTriggerConditionsAndEffectsWithoutVerifyingClaims() {
        val result = GameMechanicsEvidenceAnalyzer.analyze(
            "Token capture | token lands on opponent | opponent token is not on safe square | opponent token returns to base | screen-12.png",
            "2027-01-01T00:00:00Z"
        )
        assertEquals(1, result.mechanics.size)
        assertEquals("token lands on opponent", result.mechanics.first().trigger)
        assertEquals("opponent token is not on safe square", result.mechanics.first().conditions)
        assertTrue(result.json.toString().contains("USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED"))
        assertTrue(result.report.contains("do not generalize"))
    }

    @Test fun flagsIncompleteLinesAndBoundsInputAndRecords() {
        val input = buildString {
            appendLine("Token move | player taps token |")
            repeat(GameMechanicsEvidenceAnalyzer.MAX_RECORDS + 3) {
                appendLine("Score | match ends | valid match | add points | result-$it")
            }
        }
        val result = GameMechanicsEvidenceAnalyzer.analyze(input)
        assertEquals(GameMechanicsEvidenceAnalyzer.MAX_RECORDS, result.mechanics.size)
        assertTrue(result.incompleteLines.contains(1))
        assertTrue(result.json.optBoolean("input_or_record_truncated"))
    }

    @Test fun emptyInputDoesNotInventRules() {
        val result = GameMechanicsEvidenceAnalyzer.analyze("")
        assertTrue(result.mechanics.isEmpty())
        assertTrue(result.report.contains("remain UNKNOWN"))
    }
}
