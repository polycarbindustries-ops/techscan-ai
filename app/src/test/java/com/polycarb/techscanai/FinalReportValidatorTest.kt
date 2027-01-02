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
            "gameplay_evidence_analysis":{},
            "universal_app_profile":{"primary_category":"GENERAL_OR_UNCLASSIFIED","expected_research_areas":[],"matched_signals":[]},
            "external_tool_reports":{"records":[],"all_claims_verified":false},
            "evidence_coverage":{"score":0},
            "unity_structure":{"engine_fingerprint_status":"NO_KNOWN_UNITY_PATHS_FOUND","indicator_paths":[],"managed_assembly_paths":[]},
            "research_completeness":{"evidence_records":{},"quality_review":{},"analyzer_execution":{},"research_areas":[]},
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

    @Test fun detectsMismatchBetweenReadableReportAndJsonAppendix() {
        val json = """{
            "schema_version":"1.4",
            "collected_at_utc":"2026-12-31T00:00:00Z",
            "app":{"name":"Demo","package":"example.demo","version":"1"},
            "permissions":[],
            "gameplay_evidence_analysis":{},
            "universal_app_profile":{"primary_category":"GENERAL_OR_UNCLASSIFIED","expected_research_areas":[],"matched_signals":[]},
            "external_tool_reports":{"records":[],"all_claims_verified":false},
            "evidence_coverage":{"score":0},
            "unity_structure":{"engine_fingerprint_status":"NO_KNOWN_UNITY_PATHS_FOUND","indicator_paths":[],"managed_assembly_paths":[]},
            "research_completeness":{"evidence_records":{},"quality_review":{},"analyzer_execution":{},"research_areas":[]},
            "evidence_ledger":{"entry_count":0,"omitted_count":0,"entries":[]},
            "full_text_report":"different report"
        }"""
        val result = FinalReportValidator.validate("actual report", json)
        assertFalse(result.checks.single { it.name == "Report and JSON text consistency" }.passed)
        assertTrue(result.checks.single { it.name == "Evidence ledger count consistency" }.passed)
    }

    @Test fun detectsEvidenceLedgerCountMismatch() {
        val json = """{
            "schema_version":"1.4",
            "collected_at_utc":"2026-12-31T00:00:00Z",
            "app":{"name":"Demo","package":"example.demo","version":"1"},
            "permissions":[],
            "gameplay_evidence_analysis":{},
            "universal_app_profile":{"primary_category":"GENERAL_OR_UNCLASSIFIED","expected_research_areas":[],"matched_signals":[]},
            "external_tool_reports":{"records":[],"all_claims_verified":false},
            "evidence_coverage":{"score":0},
            "unity_structure":{"engine_fingerprint_status":"NO_KNOWN_UNITY_PATHS_FOUND","indicator_paths":[],"managed_assembly_paths":[]},
            "research_completeness":{"evidence_records":{},"quality_review":{},"analyzer_execution":{},"research_areas":[]},
            "evidence_ledger":{"entry_count":2,"omitted_count":0,"entries":[]},
            "full_text_report":"actual report"
        }"""
        val result = FinalReportValidator.validate("actual report", json)
        assertFalse(result.checks.single { it.name == "Evidence ledger count consistency" }.passed)
        assertTrue(result.checks.single { it.name == "Evidence schema version" }.passed)
    }

    @Test
    fun rejectsJsonArrayAsEvidenceObject() {
        val result = FinalReportValidator.validate("minimal report", """[]""")
        assertFalse(result.checks.single { it.name == "Supporting JSON parses" }.passed)
        assertFalse(result.checks.single { it.name == "Supporting JSON evidence schema" }.passed)
    }
}
