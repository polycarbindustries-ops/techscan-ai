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
        val jsonValid = try {
            org.json.JSONObject(json)
            true
        } catch (_: Exception) { false }
        checks.add(ReportCheck("Supporting JSON parses", jsonValid, if (jsonValid) "Valid JSON object" else "JSON parse failed"))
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
