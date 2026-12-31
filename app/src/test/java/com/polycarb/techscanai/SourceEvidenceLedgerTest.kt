package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class SourceEvidenceLedgerTest {
    @Test
    fun separatesObservedEvidenceFromUnknowns() {
        val report = SourceEvidenceLedger.buildReport(
            listOf(SourceInput("src/Main.kt", "class Main")),
            skipped = 2,
            inputName = "fixture.zip"
        )
        assertTrue(report.contains("VERIFIED — user-supplied readable files enumerated: 1"))
        assertTrue(report.contains("VERIFIED — skipped, unsupported or excluded entries"))
        assertTrue(report.contains("PROBABLE — declaration, import, dependency"))
        assertTrue(report.contains("UNKNOWN — server-side code"))
        assertTrue(report.contains("not a percentage"))
        assertTrue(report.contains("SHA256="))
    }
}
