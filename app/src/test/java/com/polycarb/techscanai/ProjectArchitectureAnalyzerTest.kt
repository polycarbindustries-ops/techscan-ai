package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectArchitectureAnalyzerTest {
    @Test fun mapsLocalPackageImportsToOwningFiles() {
        val report = ProjectArchitectureAnalyzer.buildReport(listOf(
            SourceInput("src/core/Core.kt", "package sample.core\nclass Core"),
            SourceInput("src/ui/Screen.kt", "package sample.ui\nimport sample.core.Core\nclass Screen")
        ))
        assertTrue(report.contains("src/ui/Screen.kt -> src/core/Core.kt"))
        assertTrue(report.contains("Local import relationships: 1"))
        assertTrue(report.contains("Confidence: PROBABLE"))
    }
    @Test fun ignoresExternalAndSelfImports() {
        val report = ProjectArchitectureAnalyzer.buildReport(listOf(
            SourceInput("src/app/App.kt", "package sample.app\nimport kotlin.collections.List\nimport sample.app.Model"),
            SourceInput("src/app/Model.kt", "package sample.app\nclass Model")
        ))
        assertTrue(report.contains("Local import relationships: 0"))
    }
    @Test fun handlesEmptyInput() {
        val report = ProjectArchitectureAnalyzer.buildReport(emptyList())
        assertTrue(report.contains("Files considered: 0"))
        assertTrue(report.contains("No local package relationship"))
    }
}