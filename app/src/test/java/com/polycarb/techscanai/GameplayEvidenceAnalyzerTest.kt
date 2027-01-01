package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameplayEvidenceAnalyzerTest {
    @Test
    fun parsesStructuredObservationWithoutClaimingIndependentVerification() {
        val result = GameplayEvidenceAnalyzer.analyze(
            "Board | Dice roll | Dice shows a number | Dice showed 6 | screen-01.png"
        )
        assertEquals(1, result.observations.size)
        assertEquals("Dice behaviour", result.observations.single().category)
        assertTrue(result.report.contains("USER REPORTED, NOT INDEPENDENTLY VERIFIED"))
        assertEquals("PROBABLE", result.ledgerEntries.single().label)
        assertEquals("LOW", result.ledgerEntries.single().confidence)
        assertEquals("USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED", result.json.getJSONArray("observations").getJSONObject(0).getString("status"))
    }

    @Test
    fun marksUnobservedAreasAsUnknownRatherThanAbsent() {
        val result = GameplayEvidenceAnalyzer.analyze("")
        val areas = result.json.getJSONArray("areas")
        assertEquals(16, areas.length())
        for (index in 0 until areas.length()) {
            assertEquals("UNKNOWN_GAP", areas.getJSONObject(index).getString("status"))
        }
    }

    @Test
    fun incompleteLinesAreReportedAndNotPromotedToEvidence() {
        val result = GameplayEvidenceAnalyzer.analyze("Board | Dice roll | |")
        assertTrue(result.observations.isEmpty())
        assertEquals(listOf(1), result.incompleteLines)
        assertTrue(result.report.contains("Incomplete input lines: 1"))
    }

    @Test
    fun boundsRecordCountAndInputSize() {
        val input = (1..600).joinToString("\n") { "Home | open | home opens | home shown | ref-$it" }
        val result = GameplayEvidenceAnalyzer.analyze(input)
        assertEquals(GameplayEvidenceAnalyzer.MAX_RECORDS, result.observations.size)
        assertTrue(result.json.getBoolean("records_truncated"))
    }
    @Test
    fun parsesOptionalDestinationScreenWithoutClaimingVerification() {
        val result = GameplayEvidenceAnalyzer.analyze("Home | Tap Play | Game opens | Game screen shown | home.png | Game")
        val item = result.observations.single()
        assertEquals("Game", item.destinationScreen)
        assertEquals("Game", result.json.getJSONArray("observations").getJSONObject(0).getString("destination_screen"))
        assertTrue(result.report.contains("Destination screen: Game"))
    }

}
    @Test
    fun parsesOptionalDestinationScreenWithoutClaimingVerification() {
        val result = GameplayEvidenceAnalyzer.analyze("Home | Tap Play | Game opens | Game screen shown | home.png | Game")
        val item = result.observations.single()
        assertEquals("Game", item.destinationScreen)
        assertEquals("Game", result.json.getJSONArray("observations").getJSONObject(0).getString("destination_screen"))
        assertTrue(result.report.contains("Destination screen: Game"))
    }

