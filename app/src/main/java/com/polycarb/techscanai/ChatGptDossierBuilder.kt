package com.polycarb.techscanai

import org.json.JSONObject
import java.security.MessageDigest

data class ChatGptDossierResult(
    val ready: Boolean,
    val content: String,
    val appName: String,
    val packageName: String,
    val evidenceJsonSha256: String,
    val reportSha256: String,
    val byteCount: Int,
    val status: String
)

/**
 * Produces one UTF-8 handoff file containing the complete readable report and
 * the complete machine-readable evidence JSON. It validates the envelope,
 * not factual correctness or complete target-app understanding.
 */
object ChatGptDossierBuilder {
    const val MAX_DOSSIER_BYTES = 28 * 1024 * 1024
    const val JSON_START = "===== BEGIN COMPLETE EVIDENCE.JSON ====="
    const val JSON_END = "===== END COMPLETE EVIDENCE.JSON ====="

    fun build(report: String, evidenceJson: String): ChatGptDossierResult {
        val root = try { JSONObject(evidenceJson) } catch (e: Exception) {
            return failure("Evidence JSON is invalid: ${e.message ?: "parse error"}")
        }
        val app = root.optJSONObject("app")
        val appName = app?.optString("name", "").orEmpty()
        val packageName = app?.optString("package", "").orEmpty()
        val version = app?.optString("version", "").orEmpty()
        val missing = mutableListOf<String>()
        if (report.isBlank()) missing += "human-readable final report"
        if (appName.isBlank()) missing += "app.name"
        if (packageName.isBlank()) missing += "app.package"
        if (version.isBlank()) missing += "app.version"
        if (root.optJSONObject("evidence_ledger") == null) missing += "evidence_ledger"
        if (root.optJSONObject("evidence_coverage") == null) missing += "evidence_coverage"
        if (root.optJSONObject("unity_structure") == null) missing += "unity_structure"
        if (root.optJSONObject("research_completeness") == null) missing += "research_completeness"
        if (root.optJSONObject("gameplay_evidence_analysis") == null) missing += "gameplay_evidence_analysis"
        if (root.optJSONObject("universal_app_profile") == null) missing += "universal_app_profile"
        if (root.optJSONObject("external_tool_reports") == null) missing += "external_tool_reports"
        if (root.optString("full_text_report").isBlank()) missing += "full_text_report"
        if (missing.isNotEmpty()) return failure("Missing required dossier content: " + missing.joinToString())

        val reportHash = sha256(report.toByteArray(Charsets.UTF_8))
        val jsonHash = sha256(evidenceJson.toByteArray(Charsets.UTF_8))
        val content = buildString {
            appendLine("TECHSCAN AI — SINGLE-FILE CHATGPT RECONSTRUCTION DOSSIER")
            appendLine("Dossier format: 1.0")
            appendLine("Target: $appName")
            appendLine("Package: $packageName")
            appendLine("Version: $version")
            appendLine("Collected at UTC: ${root.optString("collected_at_utc", "UNKNOWN")}")
            appendLine("Report UTF-8 bytes: ${report.toByteArray(Charsets.UTF_8).size}")
            appendLine("Evidence JSON UTF-8 bytes: ${evidenceJson.toByteArray(Charsets.UTF_8).size}")
            appendLine("Report UTF-8 bytes: ${report.toByteArray(Charsets.UTF_8).size}")
            appendLine("Evidence JSON UTF-8 bytes: ${evidenceJson.toByteArray(Charsets.UTF_8).size}")
            appendLine("Report SHA-256: $reportHash")
            appendLine("Evidence JSON SHA-256: $jsonHash")
            appendLine()
            appendLine("[CHATGPT HANDOFF INSTRUCTIONS]")
            appendLine("Read this entire file. The human-readable report explains the findings and limitations. The complete JSON appendix preserves structured evidence, paths, counts, hashes, source provenance, analyzer outputs and evidence-ledger records. Use both; do not treat the same claim repeated in both sections as independent corroboration.")
            appendLine("First confirm that this file is fully accessible and that the JSON appendix parses. If truncated, identify the exact missing section and do not claim complete review.")
            appendLine("Separate VERIFIED, PROBABLE, UNKNOWN, ASSUMED and NOT_APPLICABLE. VERIFIED applies only to the narrow directly observed fact. Filename matches, fingerprints and heuristics are not proof of active runtime behavior.")
            appendLine("Use the UNIVERSAL APP & GAME INTELLIGENCE PROFILE to select a suitable app-specific research plan. Do not force a game model onto non-game software or force Ludo rules onto another game. For puzzle apps, inspect board topology, pieces, legal moves, objectives, hints, difficulty and solvability. For non-games, map user roles, screens, workflows, data, integrations and failure recovery.")
            appendLine("Treat every imported JADX, Apktool, MobSF, Ghidra, IDA, Frida or Objection report as EXTERNAL_UNVERIFIED unless independently corroborated. File hashes prove byte identity only, not report authenticity or claim accuracy. Preserve tool name, file name, SHA-256, parse status and warnings.")
            appendLine("Use evidence paths and ledger IDs when explaining architecture or behavior. Preserve contradictions and alternative explanations. Never invent unseen source, private server behavior, APIs, credentials, exact game rules or test results.")
            appendLine("The goal is maximum evidence-backed understanding and an original implementation specification—not recovery of proprietary source code, bypassing protections, or copying protected assets/branding. Where behavior is unknown, request authorized observations or choose a clearly labeled original design assumption.")
            appendLine("A valid dossier or hash proves file integrity only; it does not prove factual accuracy, source authenticity, completeness, or that the target app is fully understood.")
            appendLine()
            appendLine("===== BEGIN COMPLETE HUMAN-READABLE FINAL REPORT =====")
            appendLine(report)
            appendLine("===== END COMPLETE HUMAN-READABLE FINAL REPORT =====")
            appendLine()
            appendLine(JSON_START)
            appendLine(root.toString(2))
            appendLine(JSON_END)
        }
        val byteCount = content.toByteArray(Charsets.UTF_8).size
        if (byteCount > MAX_DOSSIER_BYTES) return failure(
            "Dossier is $byteCount bytes, above the $MAX_DOSSIER_BYTES-byte safety limit. Export the report and evidence JSON separately."
        )
        return ChatGptDossierResult(
            ready = true,
            content = content,
            appName = appName,
            packageName = packageName,
            evidenceJsonSha256 = jsonHash,
            reportSha256 = reportHash,
            byteCount = byteCount,
            status = "READY — one file contains the full report and structured evidence JSON."
        )
    }

    private fun failure(message: String) = ChatGptDossierResult(
        ready = false, content = "", appName = "", packageName = "",
        evidenceJsonSha256 = "", reportSha256 = "", byteCount = 0, status = message
    )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
