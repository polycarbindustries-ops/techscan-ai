package com.polycarb.techscanai

data class ReportCheck(val name: String, val passed: Boolean, val detail: String)
data class FinalReportValidation(val ready: Boolean, val checks: List<ReportCheck>, val report: String)

object FinalReportValidator {
    private val requiredSections = listOf(
        "FINAL CHATGPT REPORT",
        "Report metadata",
        "APP IDENTITY",
        "REQUESTED PERMISSIONS",
        "ANDROID PACKAGE METADATA",
        "READABLE APK ASSETS",
        "FULL READABLE APK TEXT APPENDIX",
        "DEX / NATIVE BINARY INVENTORY",
        "DEX / NATIVE CODE STRINGS",
        "DEX STRUCTURE AND BOUNDED SMALI-LIKE LISTING",
        "ANDROID BINARY XML",
        "UNITY PACKAGE STRUCTURE FINGERPRINT",
        "RESEARCH COMPLETENESS AND EVIDENCE QUALITY",
        "APK CODE RECOVERY STATUS",
        "Full source-code appendix status",
        "GAME RECONSTRUCTION BLUEPRINT",
        "EVIDENCE COVERAGE",
        "Authorized source-project analysis",
        "Evidence provenance and collection methods",
        "Unknowns and evidence gaps",
        "STRUCTURED GAMEPLAY EVIDENCE ANALYSIS",
        "UNIVERSAL APP & GAME INTELLIGENCE PROFILE",
        "EXTERNAL ANALYSIS TOOL REPORT IMPORT",
        "CHATGPT ONE-PASS RECONSTRUCTION AND BUILD DIRECTIVE",
        "MANUAL OBSERVATIONS"
    )

    fun validate(report: String, json: String): FinalReportValidation {
        val checks = mutableListOf<ReportCheck>()
        checks.add(ReportCheck("Report non-empty", report.isNotBlank(), "Characters: ${report.length}"))
        requiredSections.forEach { section ->
            val found = report.contains(section, ignoreCase = true)
            checks.add(ReportCheck("Section: $section", found, if (found) "Present" else "Missing"))
        }
        val evidenceObject = try {
            org.json.JSONObject(json)
        } catch (_: Exception) { null }
        val jsonValid = evidenceObject != null
        checks.add(ReportCheck("Supporting JSON parses", jsonValid, if (jsonValid) "Valid JSON object" else "JSON parse failed"))
        val requiredJsonKeys = listOf(
            "schema_version", "collected_at_utc", "app", "permissions",
            "gameplay_evidence_analysis", "universal_app_profile", "external_tool_reports",
            "evidence_coverage", "unity_structure", "research_completeness", "full_text_report"
        )
        val missingJsonKeys = requiredJsonKeys.filter { evidenceObject?.has(it) != true || evidenceObject?.isNull(it) != false }
        val appObject = evidenceObject?.optJSONObject("app")
        val appIdentityValid = appObject != null &&
            listOf("name", "package", "version").all { appObject.has(it) && !appObject.isNull(it) }
        val reportTextValid = evidenceObject?.optString("full_text_report", "")?.isNotBlank() == true
        val schemaValid = jsonValid && missingJsonKeys.isEmpty() && appIdentityValid && reportTextValid
        val schemaDetail = when {
            !jsonValid -> "Cannot inspect schema because JSON did not parse"
            missingJsonKeys.isNotEmpty() -> "Missing required keys: ${missingJsonKeys.joinToString()}"
            !appIdentityValid -> "app.name, app.package and app.version are required"
            !reportTextValid -> "full_text_report must be non-empty"
            else -> "Required evidence envelope and app identity are present"
        }
        checks.add(ReportCheck("Supporting JSON evidence schema", schemaValid, schemaDetail))
        val schemaVersionValid = evidenceObject?.optString("schema_version")?.isNotBlank() == true
        checks.add(ReportCheck("Evidence schema version", schemaVersionValid,
            if (schemaVersionValid) "Schema version is declared" else "schema_version is missing or blank"))
        val reportMatchesJson = evidenceObject?.optString("full_text_report") == report
        checks.add(ReportCheck("Report and JSON text consistency", reportMatchesJson,
            if (reportMatchesJson) "Human-readable report matches full_text_report in JSON"
            else "Report text differs from JSON full_text_report; regenerate both from the same scan result"))
        val ledger = evidenceObject?.optJSONObject("evidence_ledger")
        val ledgerEntries = ledger?.optJSONArray("entries")
        val ledgerCount = ledger?.optInt("entry_count", -1) ?: -1
        val ledgerValid = ledger != null && ledgerEntries != null && ledgerCount == ledgerEntries.length() &&
            ledgerCount >= 0 && ledger.optInt("omitted_count", -1) >= 0
        checks.add(ReportCheck("Evidence ledger count consistency", ledgerValid,
            if (ledgerValid) "Ledger entry_count matches the entries array"
            else "Evidence ledger is missing or entry_count does not match entries array"))

        val unityObject = evidenceObject?.optJSONObject("unity_structure")
        val unityValid = unityObject != null && unityObject.has("engine_fingerprint_status") &&
            unityObject.has("indicator_paths") && unityObject.has("managed_assembly_paths")
        checks.add(ReportCheck("Unity structure evidence object", unityValid,
            if (unityValid) "Bounded Unity path fingerprint object is present" else "Unity structure evidence object is missing or malformed"))
        val universalProfile = evidenceObject?.optJSONObject("universal_app_profile")
        val universalProfileValid = universalProfile != null &&
            universalProfile.optString("primary_category").isNotBlank() &&
            universalProfile.optJSONArray("expected_research_areas") != null &&
            universalProfile.optJSONArray("matched_signals") != null
        checks.add(ReportCheck("Universal app intelligence profile", universalProfileValid,
            if (universalProfileValid) "Category candidates and adaptive research matrix are present" else "Universal app profile is missing or malformed"))
        val externalReports = evidenceObject?.optJSONObject("external_tool_reports")
        val externalReportsValid = externalReports != null && externalReports.optJSONArray("records") != null && externalReports.has("all_claims_verified") && !externalReports.optBoolean("all_claims_verified", true)
        checks.add(ReportCheck("External analysis report imports", externalReportsValid,
            if (externalReportsValid) "Imported reports retain provenance and unverified claim status" else "External report import object is missing or malformed"))
        val completenessObject = evidenceObject?.optJSONObject("research_completeness")
        val completenessValid = completenessObject != null &&
            completenessObject.optJSONObject("evidence_records") != null &&
            completenessObject.optJSONObject("quality_review") != null &&
            completenessObject.optJSONObject("analyzer_execution") != null &&
            completenessObject.optJSONArray("research_areas") != null
        checks.add(ReportCheck("Research completeness evidence object", completenessValid,
            if (completenessValid) "Evidence counts, quality review, analyzer stages and research areas are present" else "Research completeness object is missing or malformed"))
        val noTemplateTokens = !report.contains("TODO_INSERT") && !report.contains("PLACEHOLDER_REQUIRED")
        checks.add(ReportCheck("No known template tokens", noTemplateTokens, if (noTemplateTokens) "No known unresolved template markers" else "Template marker remains"))
        val ready = checks.all { it.passed }
        val validationReport = buildString {
            appendLine("[FINAL CHATGPT REPORT — PRE-EXPORT VALIDATION]")
            appendLine("Status: " + if (ready) "READY" else "INCOMPLETE")
            appendLine("Checks passed: ${checks.count { it.passed }}/${checks.size}")
            checks.forEach { appendLine((if (it.passed) "PASS" else "WARN") + " | " + it.name + " | " + it.detail) }
            appendLine("This validator checks report structure and JSON syntax only. It does not prove evidence accuracy, complete coverage, source authenticity or successful ChatGPT ingestion.")
        }
        return FinalReportValidation(ready, checks, validationReport)
    }
}
