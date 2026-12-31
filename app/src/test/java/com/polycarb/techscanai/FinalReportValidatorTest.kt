package com.polycarb.techscanai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinalReportValidatorTest {
    private fun schemaCheck(json: String): ReportCheck =
        FinalReportValidator.validate("minimal report", json)
            .checks.single { it.name == "Supporting JSON evidence schema" }

    @Test
    fun acceptsRequiredEvidenceEnvelopeAndAppIdentity() {
        val json = """{
            "schema_version":"1.4",
            "collected_at_utc":"2026-12-31T00:00:00Z",
            "app":{"name":"Demo","package":"example.demo","version":"1"},
            "permissions":[],
            "evidence_coverage":{"score":0},
            "full_text_report":"Report text"
        }"""

        assertTrue(schemaCheck(json).passed)
    }

    @Test
    fun rejectsParseableJsonMissingRequiredEvidenceFields() {
        val check = schemaCheck("""{"schema_version":"1.4","app":{"name":"Demo"}}""")

        assertFalse(check.passed)
        assertTrue(check.detail.contains("Missing required keys") ||
            check.detail.contains("app.package"))
    }

    @Test
    fun rejectsJsonArrayAsEvidenceObject() {
        val result = FinalReportValidator.validate("minimal report", """[]""")
        assertFalse(result.checks.single { it.name == "Supporting JSON parses" }.passed)
        assertFalse(result.checks.single { it.name == "Supporting JSON evidence schema" }.passed)
    }
}
