package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class ExplicitGameMechanic(
    val lineNumber: Int,
    val mechanic: String,
    val trigger: String,
    val conditions: String,
    val effect: String,
    val evidenceReference: String
)

data class GameMechanicsEvidenceResult(
    val mechanics: List<ExplicitGameMechanic>,
    val incompleteLines: List<Int>,
    val json: JSONObject,
    val report: String
)

/**
 * Parses explicit user-supplied mechanic/rule observations only.
 * It does not infer hidden rules, execute game actions or validate outcomes.
 *
 * Format: mechanic | trigger | conditions | effect/result | evidence reference
 */
object GameMechanicsEvidenceAnalyzer {
    const val MAX_INPUT_CHARS = 100_000
    const val MAX_RECORDS = 500
    fun analyze(input: String, collectedAtUtc: String = "NOT_SUPPLIED"): GameMechanicsEvidenceResult {
        val bounded = input.take(MAX_INPUT_CHARS)
        val mechanics = mutableListOf<ExplicitGameMechanic>()
        val incomplete = mutableListOf<Int>()
        val lines = bounded.lineSequence()
        var candidates = 0
        lines.forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#") || line.startsWith("mechanic |", true)) return@forEachIndexed
            candidates++
            val fields = line.split("|", limit = 5).map { it.trim() }
            if (fields.size < 5 || fields.any { it.isBlank() }) {
                if (incomplete.size < MAX_RECORDS) incomplete += index + 1
                return@forEachIndexed
            }
            if (mechanics.size < MAX_RECORDS) mechanics += ExplicitGameMechanic(
                index + 1, fields[0].take(200), fields[1].take(400),
                fields[2].take(600), fields[3].take(800), fields[4].take(300)
            )
        }
        val truncated = input.length > bounded.length || candidates > MAX_RECORDS
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
            .put("input_format", "mechanic | trigger | conditions | effect/result | evidence reference")
            .put("mechanic_count", mechanics.size)
            .put("incomplete_line_numbers", JSONArray(incomplete))
            .put("input_or_record_truncated", truncated)
            .put("collected_at_utc", collectedAtUtc)
            .put("mechanics", JSONArray(mechanics.map { item ->
                JSONObject().put("line_number", item.lineNumber)
                    .put("mechanic", item.mechanic).put("trigger", item.trigger)
                    .put("conditions", item.conditions).put("effect_or_result", item.effect)
                    .put("evidence_reference", item.evidenceReference)
                    .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
            }))
        val report = buildString {
            appendLine("TECHSCAN AI — EXPLICIT GAME MECHANICS & RULE EVIDENCE")
            appendLine("Mechanics recorded: ${mechanics.size}; incomplete lines: ${incomplete.size}; truncated: $truncated")
            appendLine("Format: mechanic | trigger | conditions | effect/result | evidence reference")
            if (mechanics.isEmpty()) appendLine("No complete mechanics supplied. Exact rules and effects remain UNKNOWN.")
            mechanics.forEach { item ->
                appendLine("- ${item.mechanic}")
                appendLine("  Trigger: ${item.trigger}")
                appendLine("  Conditions: ${item.conditions}")
                appendLine("  Effect/result: ${item.effect}")
                appendLine("  Evidence: ${item.evidenceReference} (line ${item.lineNumber})")
            }
            appendLine("All entries are user-reported, not independently verified. Preserve unknown conditions, exceptions, random outcomes, tie-breaks and contradictory observations; do not generalize one example into a universal rule.")
        }
        return GameMechanicsEvidenceResult(mechanics, incomplete, json, report)
    }
}
