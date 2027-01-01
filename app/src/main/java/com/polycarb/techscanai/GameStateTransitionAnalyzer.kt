package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class ExplicitGameTransition(val lineNumber: Int, val fromState: String, val action: String, val toState: String, val reference: String)
data class GameTransitionAnalysis(val transitions: List<ExplicitGameTransition>, val incompleteLines: List<Int>, val json: JSONObject, val report: String)

/** Extracts only explicitly supplied transitions; it never infers unseen game states. */
object GameStateTransitionAnalyzer {
    const val MAX_INPUT_CHARS = 100_000
    const val MAX_TRANSITIONS = 500
    fun analyze(input: String): GameTransitionAnalysis {
        val bounded = input.take(MAX_INPUT_CHARS)
        val transitions = mutableListOf<ExplicitGameTransition>()
        val incomplete = mutableListOf<Int>()
        val candidateCount = bounded.lineSequence().count { it.isNotBlank() && !it.trim().startsWith("#") && !it.trim().startsWith("from state", true) }
        bounded.lineSequence().take(MAX_TRANSITIONS * 2).forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#") || line.startsWith("from state", true)) return@forEachIndexed
            val fields = line.split("|").map { it.trim() }
            if (fields.size < 4 || fields.take(3).any { it.isBlank() }) { incomplete += index + 1; return@forEachIndexed }
            val arrow = fields[2].indexOf("->")
            if (arrow <= 0 || arrow >= fields[2].lastIndex - 1) { incomplete += index + 1; return@forEachIndexed }
            val from = fields[2].substring(0, arrow).trim().take(200)
            val to = fields[2].substring(arrow + 2).trim().take(200)
            if (from.isBlank() || to.isBlank() || from.equals(to, true)) { incomplete += index + 1; return@forEachIndexed }
            if (transitions.size < MAX_TRANSITIONS) transitions += ExplicitGameTransition(index + 1, from, fields[1].take(500), to, fields[3].take(300))
        }
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
            .put("transition_count", transitions.size)
            .put("incomplete_line_numbers", JSONArray(incomplete))
            .put("input_truncated", input.length > bounded.length)
            .put("records_truncated", candidateCount > MAX_TRANSITIONS)
            .put("transitions", JSONArray(transitions.map { t -> JSONObject().put("line_number", t.lineNumber).put("from_state", t.fromState).put("action", t.action).put("to_state", t.toState).put("evidence_reference", t.reference).put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED") }))
        val report = buildString {
            appendLine("TECHSCAN AI — EXPLICIT GAME STATE TRANSITIONS")
            appendLine("Transitions recorded: ${transitions.size}")
            appendLine("Incomplete lines: ${incomplete.size}")
            appendLine("Input truncated: ${input.length > bounded.length}")
            if (transitions.isEmpty()) appendLine("No explicit transitions supplied; game state graph remains UNKNOWN.")
            transitions.forEach { appendLine("- ${it.fromState} --${it.action}--> ${it.toState} | line ${it.lineNumber} | ${it.reference}") }
            appendLine("All transitions are user-reported and not independently verified. Missing edges are UNKNOWN, not proof that a transition is impossible.")
        }
        return GameTransitionAnalysis(transitions, incomplete, json, report)
    }
}