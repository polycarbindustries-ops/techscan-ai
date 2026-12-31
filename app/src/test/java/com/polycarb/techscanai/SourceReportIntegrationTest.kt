package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class SourceReportIntegrationTest {
    @Test
    fun includesAllEvidenceSectionsInSingleChatGptReadyReport() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(
                SourceInput("src/Main.kt", "import kotlin.String\nclass Main\nfun start() { val api_key = \"private-fixture-value\" }"),
                SourceInput("package.json", """{"dependencies":{"sample-lib":"1.0.0"}}""")
            ),
            skipped = 1,
            inputName = "integration-fixture"
        )

        listOf(
            "TECHSCAN AI — SOURCE CODE ANALYSIS REPORT",
            "DEPENDENCY MANIFEST INVENTORY",
            "SOURCE CROSS-REFERENCE INDEX",
            "SENSITIVE DATA REVIEW",
            "STATIC INPUT / OPERATION REVIEW",
            "SOURCE EVIDENCE LEDGER",
            "VERIFIED",
            "PROBABLE",
            "UNKNOWN"
        ).forEach { section -> assertTrue("Missing report section: $section", report.contains(section)) }
        assertTrue(report.contains("private-fixture-value") == false)
        assertTrue(report.contains("sample-lib @ 1.0.0"))
    }
}
