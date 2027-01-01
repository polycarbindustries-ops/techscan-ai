package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class ResearchStage(val name: String, val status: String, val observed: Int = 0, val skipped: Int = 0, val detail: String = "")
data class ResearchCompletenessResult(
    val report: String, val json: String, val verified: Int, val probable: Int, val unknown: Int,
    val assumed: Int, val notApplicable: Int, val duplicateRecords: Int,
    val missingProvenanceRecords: Int, val stageScore: Int, val coverageScore: Int
)

/** Separates evidence-record quality, research-area coverage and analyzer execution. */
object ResearchCompletenessAnalyzer {
    private val allowedStatuses = setOf("COMPLETED", "PARTIAL", "NOT_RUN", "UNKNOWN", "NOT_APPLICABLE")
    private val defaultExpectedAreas = listOf(
        "App identity" to listOf("App identity"),
        "Permissions and components" to listOf("Requested permissions", "App identity"),
        "APK files and assets" to listOf("APK assets and resources"),
        "DEX and native code" to listOf("DEX and native code clues"),
        "Android XML and resources" to listOf("Binary XML and resource table"),
        "Unity / game engine structure" to listOf("Engine and framework indicators"),
        "Authorized source code" to listOf("Authorized source project"),
        "Dependencies and licence evidence" to listOf("Dependencies and licences"),
        "Architecture and module relationships" to listOf("Architecture and module relationships"),
        "Screens and navigation" to listOf("Screens and user workflows"),
        "Runtime gameplay behaviour" to listOf("Runtime behaviour"),
        "Multiplayer and server behaviour" to listOf("Network and server-side behaviour"),
        "Asset reuse rights" to listOf("Asset reuse rights"),
        "Security and privacy" to listOf("Security and privacy"),
        "Compatibility and performance" to listOf("Compatibility and performance"),
        "Gameplay rules and core loop" to listOf("Gameplay rules and core loop"),
        "Manual observations and screenshots" to listOf("Manual observations and screenshot evidence", "Screens and user workflows")
    )

    fun analyze(
        entries: List<EvidenceLedgerEntry>,
        stages: List<ResearchStage>,
        integrityStatus: String = "NOT_CHECKED",
        expectedAreas: List<Pair<String, List<String>>> = defaultExpectedAreas
    ): ResearchCompletenessResult {
        val bounded = entries.take(EvidenceLedgerBuilder.MAX_ENTRIES)
        val verified = bounded.count { it.label == "VERIFIED" }
        val probable = bounded.count { it.label == "PROBABLE" }
        val unknown = bounded.count { it.label == "UNKNOWN" }
        val assumed = bounded.count { it.label == "ASSUMED" }
        val notApplicable = bounded.count { it.label == "NOT_APPLICABLE" }
        fun norm(value: String) = value.trim().lowercase().replace(Regex("\\s+"), " ")
        val duplicateRecords = bounded.groupBy { listOf(norm(it.category), norm(it.locator), norm(it.claim)).joinToString("|") }
            .values.sumOf { (it.size - 1).coerceAtLeast(0) }
        val missingProvenance = bounded.count {
            it.source.isBlank() || it.locator.isBlank() || it.method.isBlank() ||
                it.source.equals("Not supplied", true) || it.locator.equals("Not supplied", true) || it.method.equals("Not supplied", true)
        }
        val suspiciousVerified = bounded.filter {
            it.label == "VERIFIED" && Regex("(?i)(heuristic|pattern|inferred|filename|guess|fingerprint)").containsMatchIn(it.method + " " + it.claim)
        }
        val normalizedStages = stages.map { stage ->
            stage.copy(
                status = stage.status.trim().uppercase().takeIf { it in allowedStatuses } ?: "UNKNOWN",
                observed = stage.observed.coerceAtLeast(0),
                skipped = stage.skipped.coerceAtLeast(0)
            )
        }
        val applicable = normalizedStages.filter { it.status != "NOT_APPLICABLE" }
        val weighted = applicable.sumOf { when (it.status) { "COMPLETED" -> 1.0; "PARTIAL" -> 0.5; else -> 0.0 } }
        val stageScore = if (applicable.isEmpty()) 0 else (weighted / applicable.size * 100.0).toInt()

        fun evidenceWeight(entry: EvidenceLedgerEntry): Double {
            val labelWeight = when (entry.label) {
                "VERIFIED" -> 1.0
                "PROBABLE" -> 0.65
                "ASSUMED" -> 0.30
                else -> 0.0
            }
            if (labelWeight == 0.0) return 0.0
            val confidenceWeight = when (entry.confidence) {
                "HIGH" -> 1.0
                "MEDIUM" -> 0.85
                "LOW" -> 0.65
                else -> 0.50
            }
            val provenanceComplete = entry.source.isNotBlank() && entry.locator.isNotBlank() && entry.method.isNotBlank() &&
                !entry.source.equals("Not supplied", true) && !entry.locator.equals("Not supplied", true) &&
                !entry.method.equals("Not supplied", true)
            val provenanceWeight = if (provenanceComplete) 1.0 else 0.60
            return labelWeight * confidenceWeight * provenanceWeight
        }

        val safeAreas = expectedAreas.filter { it.first.isNotBlank() && it.second.isNotEmpty() }.take(100)
        val areaRows = safeAreas.map { (area, categories) ->
            val matches = bounded.filter { entry -> categories.any { category ->
                entry.category.equals(category, true) || entry.category.contains(category, true)
            } }
            val status = when {
                matches.any { it.label == "VERIFIED" || it.label == "PROBABLE" } -> "EVIDENCE_RECORDED"
                matches.any { it.label == "UNKNOWN" || it.label == "ASSUMED" } -> "UNKNOWN_RECORDED"
                else -> "NO_MATCHING_RECORD"
            }
            val areaScore = (matches.maxOfOrNull { evidenceWeight(it) } ?: 0.0).let { (it * 100.0).toInt() }
            JSONObject().put("area", area).put("status", status).put("records", matches.size)
                .put("verified", matches.count { it.label == "VERIFIED" })
                .put("probable", matches.count { it.label == "PROBABLE" })
                .put("unknown", matches.count { it.label == "UNKNOWN" })
                .put("assumed", matches.count { it.label == "ASSUMED" })
                .put("evidence_quality_score_percent", areaScore)
        }
        val coverageScore = if (areaRows.isEmpty()) 0 else
            (areaRows.sumOf { it.getInt("evidence_quality_score_percent") } / areaRows.length().toDouble()).toInt()
        val json = JSONObject()
            .put("schema_version", "1.1")
            .put("evidence_records", JSONObject().put("total", bounded.size).put("verified", verified)
                .put("probable", probable).put("unknown", unknown).put("assumed", assumed).put("not_applicable", notApplicable))
            .put("quality_review", JSONObject().put("duplicate_records", duplicateRecords)
                .put("missing_provenance_records", missingProvenance)
                .put("verified_label_method_review_candidates", suspiciousVerified.size))
            .put("analyzer_execution", JSONObject().put("stage_score_percent", stageScore)
                .put("score_definition", "Weighted analyzer-stage execution score only: completed=1, partial=0.5, not-run/unknown=0; not app-understanding or source-recovery percentage.")
                .put("stages", JSONArray(normalizedStages.map { stage -> JSONObject().put("name", stage.name).put("status", stage.status)
                    .put("observed", stage.observed).put("skipped", stage.skipped).put("detail", stage.detail) })))
            .put("evidence_coverage_score_percent", coverageScore)
            .put("evidence_coverage_score_definition", "Mean of per-area best evidence quality: VERIFIED=1.0, PROBABLE=0.65, ASSUMED=0.30, UNKNOWN/NOT_APPLICABLE/no record=0; multiplied by confidence (HIGH=1.0, MEDIUM=0.85, LOW=0.65, NOT_RATED=0.50) and provenance completeness (complete=1.0, incomplete=0.60). Duplicate records do not increase a score. This is not target-game understanding, runtime validation, source recovery or reconstruction fidelity.")
            .put("research_areas", JSONArray(areaRows))
            .put("research_pack_integrity", integrityStatus)
        val report = buildString {
            appendLine("TECHSCAN AI — RESEARCH COMPLETENESS AND EVIDENCE QUALITY")
            appendLine("Evidence records: ${bounded.size} total")
            appendLine("VERIFIED: $verified | PROBABLE: $probable | UNKNOWN: $unknown | ASSUMED: $assumed | NOT_APPLICABLE: $notApplicable")
            appendLine("Potential duplicate records (not deleted): $duplicateRecords")
            appendLine("Records missing source/locator/method provenance: $missingProvenance")
            appendLine("VERIFIED-label records whose method/claim mentions heuristic indicators and need review: ${suspiciousVerified.size}")
            appendLine("Evidence coverage quality score: $coverageScore% (per-area best evidence quality adjusted for confidence and provenance; not a percentage of the target game understood).")
            appendLine("Analyzer-stage execution score: $stageScore% (completed=100%, partial=50%, not-run/unknown=0%; NOT a percentage of the target app understood).")
            appendLine()
            appendLine("[ANALYZER EXECUTION STATUS]")
            normalizedStages.forEach { stage -> appendLine("- ${stage.status} | ${stage.name} | observed=${stage.observed} | skipped=${stage.skipped} | ${stage.detail}") }
            appendLine()
            appendLine("[RESEARCH AREA STATUS — EVIDENCE QUALITY]")
            areaRows.forEach { row -> appendLine("- ${row.getString("status")} | ${row.getString("area")} | quality_score=${row.getInt("evidence_quality_score_percent")}% | records=${row.getInt("records")} (verified=${row.getInt("verified")}, probable=${row.getInt("probable")}, unknown=${row.getInt("unknown")}, assumed=${row.getInt("assumed")})") }
            appendLine()
            appendLine("[INTEGRITY]")
            appendLine("Research Pack integrity: $integrityStatus")
            appendLine()
            appendLine("[INTERPRETATION AND LIMITATIONS]")
            appendLine("- VERIFIED means a specific file, metadata field or user observation was directly recorded; it does not verify a broader conclusion.")
            appendLine("- A zero PROBABLE count is not proof that no uncertain inferences exist; review analyzer methods and classifications.")
            appendLine("- Duplicate candidates are reported, not deleted, because repeated observations can have distinct provenance; duplicates do not increase coverage score.")
            appendLine("- Research-area status indicates matching ledger records and their best quality score; it does not mean the area is fully understood.")
            appendLine("- Evidence coverage score is a transparent evidence-quality heuristic, not app understanding, source recovery, runtime validation or reconstruction fidelity.")
            appendLine("- Analyzer-stage score measures execution status of listed stages only. It is not APK coverage, source recovery, game understanding or product completeness.")
            appendLine("- NOT_RUN, UNKNOWN and PARTIAL are distinct from COMPLETED. Skipped, truncated and unsupported content remains a research gap.")
            appendLine("- Contradiction candidates are reviewed separately and are not silently resolved by this score; inspect the contradiction report before relying on a score.")
            appendLine("- Integrity status is structural/hash validation only and does not establish factual accuracy, legal rights or research completeness.")
        }
        return ResearchCompletenessResult(report, json.toString(2), verified, probable, unknown, assumed, notApplicable, duplicateRecords, missingProvenance, stageScore, coverageScore)
    }
}
