package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ResearchCompletenessAnalyzerTest {
    private fun entry(id: String, label: String = "VERIFIED", category: String = "APK assets and resources",
        locator: String = "assets/a.png", method: String = "ZIP inventory", claim: String = "Entry observed") =
        EvidenceLedgerEntry(id, category, claim, label, "base.apk", locator, method, "2026-12-31T00:00:00Z", "HIGH")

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
}
