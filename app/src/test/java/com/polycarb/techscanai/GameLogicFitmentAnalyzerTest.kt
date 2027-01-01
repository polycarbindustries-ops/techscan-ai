package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameLogicFitmentAnalyzerTest {
    @Test fun unknownGenreDoesNotInventGenreRules() {
        val result = GameLogicFitmentAnalyzer.analyze("UNKNOWN", "", "", "")
        assertEquals("NOT_CREATED_GENRE_UNCONFIRMED", result.baselineStatus)
        assertTrue(result.json.getJSONArray("public_baseline_checklist").length() > 0)
        assertTrue(result.records.all { it.status == "UNKNOWN_NO_MATCHING_EVIDENCE" })
    }

    @Test fun ludoGenreProducesChecklistNotRecoveredRules() {
        val result = GameLogicFitmentAnalyzer.analyze("Ludo", "Observed turn order on board screen", "", "")
        assertEquals("CHECKLIST_ONLY_PUBLIC_RULES_NOT_ASSERTED", result.baselineStatus)
        val checklist = result.json.getJSONArray("public_baseline_checklist").toString()
        assertTrue(checklist.contains("turn order"))
        assertTrue(checklist.contains("variants"))
        assertTrue(result.report.contains("does not assert target-game rules"))
        assertTrue(result.records.any { it.evidenceClasses.contains("USER_OBSERVED") })
    }

    @Test fun keywordMatchesRemainLowConfidenceAndExplicitlyUnverified() {
        val result = GameLogicFitmentAnalyzer.analyze(
            "Puzzle", "User observed score after move",
            "Token move | player taps token | legal condition | token moves | screen-1",
            "LEVEL | 2 | unlock | reward | screen-2",
            "contains server SDK strings"
        )
        val rules = result.records.first { it.subsystem == "RULES_AND_LEGAL_ACTIONS" }
        assertEquals("EVIDENCE_PRESENT_REQUIRES_VERIFICATION", rules.status)
        assertEquals("LOW_KEYWORD_MATCH_ONLY", rules.confidence)
        assertTrue(rules.alternatives.contains("unrelated"))
        assertTrue(result.json.getString("interpretation").contains("do not prove"))
    }

    @Test fun emptyEvidenceKeepsAllSubsystemsUnknown() {
        val result = GameLogicFitmentAnalyzer.analyze("Racing", "", "", "", "")
        assertEquals(10, result.records.size)
        assertTrue(result.records.all { it.evidenceReferences.isEmpty() })
        assertTrue(result.report.contains("No exact target-specific probabilities"))
    }
}
