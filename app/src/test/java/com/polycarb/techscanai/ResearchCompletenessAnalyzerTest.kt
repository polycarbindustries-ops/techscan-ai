package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ResearchCompletenessAnalyzerTest {
    private fun entry(id: String, label: String = "VERIFIED", category: String = "APK assets and resources",
        locator: String = "assets/a.png", method: String = "ZIP inventory", claim: String = "Entry observed",
        confidence: String = "HIGH", source: String = "base.apk") =
        EvidenceLedgerEntry(id, category, claim, label, source, locator, method, "2026-12-31T00:00:00Z", confidence)

    private val twoAreas = listOf("Area A" to listOf("Area A"), "Area B" to listOf("Area B"))

    @Test fun reportsLabelsDuplicatesAndMissingProvenanceSeparately() {
        val result = ResearchCompletenessAnalyzer.analyze(
            listOf(entry("1"), entry("2"), entry("3", "PROBABLE", locator = "other"), entry("4", locator = "x", method = "Not supplied")),
            listOf(ResearchStage("APK", "COMPLETED"))
        )
        assertEquals(3, result.verified)
        assertEquals(1, result.probable)
        assertEquals(1, result.duplicateRecords)
        assertEquals(1, result.missingProvenanceRecords)
        assertTrue(result.report.contains("not a percentage of the target app understood", ignoreCase = true))
        assertEquals(1, org.json.JSONObject(result.json).getJSONObject("evidence_records").getInt("probable"))
    }

    @Test fun partialAndNotRunStagesDoNotPretendToBeComplete() {
        val result = ResearchCompletenessAnalyzer.analyze(emptyList(), listOf(
            ResearchStage("APK", "COMPLETED"), ResearchStage("DEX", "PARTIAL", observed = 3, skipped = 2),
            ResearchStage("Runtime", "NOT_RUN")
        ))
        assertEquals(50, result.stageScore)
        assertTrue(result.report.contains("PARTIAL | DEX"))
        assertTrue(result.report.contains("NOT_RUN | Runtime"))
    }

    @Test fun stageScoreExcludesNotApplicableAndZeroIsNotAppUnderstanding() {
        val result = ResearchCompletenessAnalyzer.analyze(emptyList(),
            listOf(ResearchStage("Not relevant", "NOT_APPLICABLE"), ResearchStage("Runtime", "NOT_RUN")), "NOT_CHECKED")
        assertEquals(0, result.stageScore)
        assertTrue(result.report.contains("Research Pack integrity: NOT_CHECKED"))
        assertTrue(result.json.contains("not app-understanding"))
    }

    @Test fun invalidStageStatusFailsClosedToUnknown() {
        val result = ResearchCompletenessAnalyzer.analyze(emptyList(), listOf(ResearchStage("Unknown status", "MAGIC_COMPLETE")))
        assertTrue(result.report.contains("UNKNOWN | Unknown status"))
    }

    @Test fun noEvidenceProducesZeroCoverageAndExplicitUnknownAreas() {
        val result = ResearchCompletenessAnalyzer.analyze(emptyList(), emptyList(), expectedAreas = twoAreas)
        assertEquals(0, result.coverageScore)
        val areas = org.json.JSONObject(result.json).getJSONArray("research_areas")
        assertEquals("NO_MATCHING_RECORD", areas.getJSONObject(0).getString("status"))
        assertEquals(0, areas.getJSONObject(1).getInt("evidence_quality_score_percent"))
    }

    @Test fun fullyProvenancedHighConfidenceVerifiedEvidenceScoresOneHundred() {
        val result = ResearchCompletenessAnalyzer.analyze(
            listOf(entry("a", category = "Area A"), entry("b", category = "Area B")),
            emptyList(), expectedAreas = twoAreas
        )
        assertEquals(100, result.coverageScore)
        assertTrue(result.report.contains("Evidence coverage quality score: 100%"))
    }

    @Test fun probableLowConfidenceEvidenceScoresBelowVerifiedEvidence() {
        val result = ResearchCompletenessAnalyzer.analyze(
            listOf(entry("a", "PROBABLE", "Area A", confidence = "LOW")),
            emptyList(), expectedAreas = listOf(twoAreas[0])
        )
        assertEquals(42, result.coverageScore)
        assertTrue(result.json.contains("PROBABLE=0.65"))
    }

    @Test fun unknownAndAssumedRecordsCannotMasqueradeAsVerifiedCoverage() {
        val result = ResearchCompletenessAnalyzer.analyze(
            listOf(entry("a", "UNKNOWN", "Area A"), entry("b", "ASSUMED", "Area B")),
            emptyList(), expectedAreas = twoAreas
        )
        assertEquals(15, result.coverageScore)
        assertTrue(result.report.contains("UNKNOWN_RECORDED"))
    }

    @Test fun incompleteProvenanceReducesEvidenceQualityScore() {
        val result = ResearchCompletenessAnalyzer.analyze(
            listOf(entry("a", category = "Area A", source = "Not supplied")),
            emptyList(), expectedAreas = listOf(twoAreas[0])
        )
        assertEquals(60, result.coverageScore)
        assertEquals(1, result.missingProvenanceRecords)
    }
}
