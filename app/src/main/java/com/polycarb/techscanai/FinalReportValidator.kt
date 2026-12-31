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
            "evidence_coverage", "full_text_report"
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
