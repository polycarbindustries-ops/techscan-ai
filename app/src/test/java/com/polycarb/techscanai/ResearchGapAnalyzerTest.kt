package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchGapAnalyzerTest {
    @Test fun identifiesObservedCategoriesFromSuppliedPaths() {
        val report = ResearchGapAnalyzer.buildReport(listOf(
            SourceInput("app/src/main/AndroidManifest.xml", "<manifest />"),
            SourceInput("app/build.gradle.kts", "plugins {}"),
            SourceInput("README.md", "Project")
        ), 2)
        assertTrue(report.contains("OBSERVED: Android manifest"))
        assertTrue(report.contains("OBSERVED: Build configuration"))
        assertTrue(report.contains("OBSERVED: Documentation"))
        assertTrue(report.contains("Files considered: 3"))
    }
    @Test fun labelsMissingCategoriesAsNotObservedNotAbsent() {
        val report = ResearchGapAnalyzer.buildReport(listOf(SourceInput("src/Main.kt", "class Main")), 0)
        assertTrue(report.contains("NOT OBSERVED: Automated tests"))
        assertTrue(report.contains("does not mean absent"))
    }
    @Test fun handlesEmptyInventory() {
        val report = ResearchGapAnalyzer.buildReport(emptyList(), 0)
        assertTrue(report.contains("Files considered: 0"))
        assertTrue(report.contains("runtime behavior"))
    }
}