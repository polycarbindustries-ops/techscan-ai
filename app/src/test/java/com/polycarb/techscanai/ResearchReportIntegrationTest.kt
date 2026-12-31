package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchReportIntegrationTest {
    @Test fun sourceReportIncludesArchitectureAndEvidenceGapSections() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(
                SourceInput("src/core/Core.kt", "package sample.core\nclass Core"),
                SourceInput("src/ui/Screen.kt", "package sample.ui\nimport sample.core.Core\nclass Screen"),
                SourceInput("README.md", "Project documentation")
            ),
            skipped = 0,
            inputName = "synthetic-project"
        )
        assertTrue(report.contains("[PROJECT ARCHITECTURE MAP — HEURISTIC]"))
        assertTrue(report.contains("src/ui/Screen.kt -> src/core/Core.kt"))
        assertTrue(report.contains("[RESEARCH EVIDENCE GAPS — HEURISTIC]"))
        assertTrue(report.contains("OBSERVED: Documentation"))
    }
}