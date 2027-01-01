package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class GameProgressionRecord(
    val lineNumber: Int,
    val category: String,
    val entity: String,
    val triggerOrRequirement: String,
    val changeOrOutcome: String,
    val evidenceReference: String
)

data class GameProgressionEvidenceResult(
    val records: List<GameProgressionRecord>,
    val incompleteLines: List<Int>,
    val json: JSONObject,
    val report: String
)

/**
 * Records explicit, user-supplied progression/economy observations.
 * No balances, prices, reward rates, monetization or progression rules are inferred.
 *
 * Format: category | item/level/resource | trigger/requirement | change/outcome | evidence reference
 */
object GameProgressionEvidenceAnalyzer {
    const val MAX_INPUT_CHARS = 100_000
    const val MAX_RECORDS = 500
    private val allowedCategories = setOf(
        "LEVEL", "XP", "CURRENCY", "RESOURCE", "REWARD", "COST",
        "UNLOCK", "UPGRADE", "INVENTORY", "QUEST", "RANK", "ENERGY",
        "CHECKPOINT", "ACHIEVEMENT", "OTHER"
    )

    fun analyze(input: String, collectedAtUtc: String = "NOT_SUPPLIED"): GameProgressionEvidenceResult {
        val bounded = input.take(MAX_INPUT_CHARS)
        val records = mutableListOf<GameProgressionRecord>()
        val incomplete = mutableListOf<Int>()
        var candidateCount = 0
        bounded.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#") || line.startsWith("category |", true)) return@forEachIndexed
            candidateCount++
            val fields = line.split("|", limit = 5).map { it.trim() }
            if (fields.size != 5 || fields.any { it.isBlank() }) {
                if (incomplete.size < MAX_RECORDS) incomplete += index + 1
                return@forEachIndexed
            }
            if (records.size < MAX_RECORDS) records += GameProgressionRecord(
                index + 1,
                (fields[0].uppercase().takeIf { it in allowedCategories } ?: "OTHER"),
                fields[1].take(240), fields[2].take(500),
                fields[3].take(700), fields[4].take(300)
            )
        }
        val truncated = input.length > bounded.length || candidateCount > MAX_RECORDS
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
            .put("input_format", "category | item/level/resource | trigger/requirement | change/outcome | evidence reference")
            .put("record_count", records.size)
            .put("incomplete_line_numbers", JSONArray(incomplete))
            .put("input_or_record_truncated", truncated)
            .put("collected_at_utc", collectedAtUtc)
            .put("records", JSONArray(records.map { r ->
                JSONObject().put("line_number", r.lineNumber)
                    .put("category", r.category).put("entity", r.entity)
                    .put("trigger_or_requirement", r.triggerOrRequirement)
                    .put("change_or_outcome", r.changeOrOutcome)
                    .put("evidence_reference", r.evidenceReference)
                    .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
            }))
        val report = buildString {
            appendLine("TECHSCAN AI — GAME PROGRESSION & RESOURCE ECONOMY EVIDENCE")
            appendLine("Records: ${records.size}; incomplete lines: ${incomplete.size}; truncated: $truncated")
            appendLine("No progression formula, reward probability, currency value, real-money price or balance is inferred.")
            if (records.isEmpty()) appendLine("No complete records supplied. Progression and economy details remain UNKNOWN.")
            records.forEach { r ->
                appendLine("- [${r.category}] ${r.entity}")
                appendLine("  Trigger/requirement: ${r.triggerOrRequirement}")
                appendLine("  Change/outcome: ${r.changeOrOutcome}")
                appendLine("  Evidence: ${r.evidenceReference} (line ${r.lineNumber})")
            }
            appendLine("All records are user-reported, not independently verified. Preserve unknown rates, caps, exceptions, random rewards, reset rules and platform differences.")
        }
        return GameProgressionEvidenceResult(records, incomplete, json, report)
    }
}
