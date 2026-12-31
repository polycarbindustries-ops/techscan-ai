package com.polycarb.techscanai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveDataReviewAnalyzerTest {
    @Test
    fun reportsLocationsWithoutExportingMatchedValues() {
        val report = SensitiveDataReviewAnalyzer.buildReport(
            listOf(SourceInput("config/app.kt", "val api_key = \"very-private-test-value\"\nAuthorization: Bearer abcdefghijklmnop"))
        )
        assertTrue(report.contains("Credential-like assignment — config/app.kt:1"))
        assertTrue(report.contains("Bearer token-like value — config/app.kt:2"))
        assertFalse(report.contains("very-private-test-value"))
        assertFalse(report.contains("abcdefghijklmnop"))
    }

    @Test
    fun reportsNoMatchWithoutClaimingAbsenceOfSecrets() {
        val report = SensitiveDataReviewAnalyzer.buildReport(listOf(SourceInput("Main.kt", "class Main")))
        assertTrue(report.contains("No supported sensitive-value pattern matched"))
        assertTrue(report.contains("does not prove that no secrets exist"))
    }
}
