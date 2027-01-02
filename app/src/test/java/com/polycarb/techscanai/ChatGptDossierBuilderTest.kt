package com.polycarb.techscanai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChatGptDossierBuilderTest {
    private fun evidence(): String = JSONObject()
        .put("schema_version", "1.6")
        .put("collected_at_utc", "2026-12-31T00:00:00Z")
        .put("app", JSONObject().put("name", "Sample Game").put("package", "example.game").put("version", "1"))
        .put("evidence_ledger", JSONObject().put("records", org.json.JSONArray()))
        .put("evidence_coverage", JSONObject().put("score", 0))
        .put("unity_structure", JSONObject().put("indicator_paths", org.json.JSONArray()))
        .put("research_completeness", JSONObject().put("evidence_records", JSONObject()))
        .put("gameplay_evidence_analysis", JSONObject().put("observations", org.json.JSONArray()))
        .put("universal_app_profile", JSONObject().put("primary_category", "PUZZLE_GAME").put("expected_research_areas", org.json.JSONArray()).put("matched_signals", org.json.JSONArray()))
        .put("external_tool_reports", JSONObject().put("records", org.json.JSONArray()).put("all_claims_verified", false))
        .put("package_metadata", JSONObject())
        .put("apk_inventory", org.json.JSONArray())
        .put("asset_category_analysis", JSONObject())
        .put("apk_readable_asset_index", JSONObject())
        .put("visual_asset_collection", JSONObject())
        .put("binary_inventory", JSONObject())
        .put("dex_disassembly", JSONObject())
        .put("dex_call_references", JSONObject())
        .put("native_elf_analysis", JSONObject())
        .put("code_string_analysis", JSONObject())
        .put("android_binary_xml", JSONObject())
        .put("android_resource_table", JSONObject())
        .put("permission_risk_analysis", JSONObject())
        .put("server_intelligence", JSONObject())
        .put("authorized_server_evidence", JSONObject())
        .put("full_text_report", "Readable report")
        .toString(2)

    @Test fun createsSingleFileWithReadableReportAndCompleteJsonAppendix() {
        val result = ChatGptDossierBuilder.build("Readable report body", evidence())
        assertTrue(result.status, result.ready)
        assertTrue(result.content.contains("BEGIN COMPLETE HUMAN-READABLE FINAL REPORT"))
        assertTrue(result.content.contains(ChatGptDossierBuilder.JSON_START))
        assertTrue(result.content.contains(ChatGptDossierBuilder.JSON_END))
        assertTrue(result.content.contains("example.game"))
        val jsonText = result.content.substringAfter(ChatGptDossierBuilder.JSON_START).substringBefore(ChatGptDossierBuilder.JSON_END).trim()
        assertEquals("Sample Game", JSONObject(jsonText).getJSONObject("app").getString("name"))
        assertEquals(result.byteCount, result.content.toByteArray(Charsets.UTF_8).size)
        assertEquals(1, Regex("Report UTF-8 bytes:").findAll(result.content).count())
        assertEquals(1, Regex("Evidence JSON UTF-8 bytes:").findAll(result.content).count())
        assertTrue(result.content.contains("Primary game category candidate: PUZZLE_GAME"))
        assertTrue(result.content.contains("Build a technical reconstruction matrix for every expected subsystem"))
        assertTrue(result.content.contains("Asset presence inside an APK does not establish reuse rights"))
        assertTrue(result.content.contains("PRIMARY MISSION — TECHNICAL APK UNDERSTANDING"))
        assertTrue(result.content.contains("NOT primarily a public-web game research task"))
        assertTrue(result.content.contains("dependency-aware architecture map"))
        assertTrue(result.content.contains("source-code generation plan"))
        assertTrue(result.content.contains("Public web research is optional secondary support"))
        assertEquals(64, result.evidenceJsonSha256.length)
        assertEquals(64, result.reportSha256.length)
    }

    @Test fun refusesMissingUnityStructureInsteadOfClaimingCompleteEngineEvidence() {
        val root = JSONObject(evidence()).remove("unity_structure")
        val result = ChatGptDossierBuilder.build("Readable report", root.toString())
        assertFalse(result.ready)
        assertTrue(result.status.contains("unity_structure"))
    }

    @Test fun refusesMissingTechnicalIndexesInsteadOfExportingAnIncompleteHandoff() {
        val root = JSONObject(evidence()).remove("visual_asset_collection")
        val result = ChatGptDossierBuilder.build("Readable report", root.toString())
        assertFalse(result.ready)
        assertTrue(result.status.contains("visual_asset_collection"))
    }

    @Test fun refusesMissingAssetCategoryAnalysisInsteadOfExportingAnIncompleteHandoff() {
        val root = JSONObject(evidence()).remove("asset_category_analysis")
        val result = ChatGptDossierBuilder.build("Readable report", root.toString())
        assertFalse(result.ready)
        assertTrue(result.status.contains("asset_category_analysis"))
    }

    @Test fun refusesMalformedEvidenceJson() {
        val result = ChatGptDossierBuilder.build("Readable report", "{broken")
        assertFalse(result.ready)
        assertTrue(result.content.isEmpty())
        assertTrue(result.status.contains("invalid"))
    }

    @Test fun refusesMissingEvidenceSectionsInsteadOfMakingAnIncompleteDossier() {
        val result = ChatGptDossierBuilder.build("Readable report", """{"app":{"name":"A","package":"a","version":"1"}}""")
        assertFalse(result.ready)
        assertTrue(result.status.contains("evidence_ledger"))
    }
}
