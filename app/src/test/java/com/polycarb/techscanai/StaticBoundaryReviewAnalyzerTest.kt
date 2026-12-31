package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class StaticBoundaryReviewAnalyzerTest {
    @Test
    fun reportsInputAndSensitiveOperationIndicatorsWithoutClaimingFlow() {
        val report = StaticBoundaryReviewAnalyzer.buildReport(
            listOf(
                SourceInput("src/Web.kt", "val value = intent.getStringExtra(\"q\"); webView.loadUrl(value)"),
                SourceInput("src/Db.kt", "db.rawQuery(sql, null)")
            )
        )
        assertTrue(report.contains("Input-like and sensitive-operation indicators on same line — src/Web.kt:1"))
        assertTrue(report.contains("Sensitive-operation API indicator: rawQuery — src/Db.kt:1"))
        assertTrue(report.contains("not proof of a data-flow path"))
    }
}
