package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class GameplayObservation(
    val lineNumber: Int,
    val screen: String,
    val action: String,
    val expected: String,
    val observed: String,
    val evidenceReference: String,
    val category: String,
    val destinationScreen: String = ""
)

data class GameplayEvidenceResult(
    val observations: List<GameplayObservation>,
    val incompleteLines: List<Int>,
    val report: String,
    val json: JSONObject,
    val ledgerEntries: List<EvidenceLedgerEntry>
)

/**
 * Converts user-entered, structured gameplay notes into traceable evidence.
 * It never promotes user notes to independently verified game behaviour.
 *
 * Input format, one observation per line:
 * screen | action | expected result | observed result | screenshot/file reference | destination screen (optional)
 */
object GameplayEvidenceAnalyzer {
    const val MAX_INPUT_CHARS = 100_000
    const val MAX_RECORDS = 500
    private val areas = listOf(
        "Home and navigation", "Game mode selection", "Player setup",
        "Board layout", "Dice behaviour", "Token release and movement",
        "Token capture", "Safe squares", "Turn and extra-turn rules",
        "Winning conditions", "Rewards and progression", "Animations and effects",
        "Audio behaviour", "Online matchmaking", "Reconnect and network failure",
        "Settings and accessibility"
    )

    fun analyze(input: String, collectedAtUtc: String = "NOT_SUPPLIED"): GameplayEvidenceResult {
        val bounded = input.take(MAX_INPUT_CHARS)
        val valid = mutableListOf<GameplayObservation>()
        val incomplete = mutableListOf<Int>()
        bounded.lineSequence().take(MAX_RECORDS * 2).forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#") || line.startsWith("screen |", true)) return@forEachIndexed
            val fields = line.split("|", limit = 6).map { it.trim() }
            if (fields.size < 5 || fields.take(4).any { it.isBlank() }) {
                incomplete += index + 1
                return@forEachIndexed
            }
            if (valid.size < MAX_RECORDS) {
                val reference = fields.getOrElse(4) { "" }
                val context = listOf(fields[0], fields[1], fields[3]).joinToString(" ")
                valid += GameplayObservation(
                    lineNumber = index + 1,
                    screen = fields[0].take(300),
                    action = fields[1].take(500),
                    expected = fields[2].take(500),
                    observed = fields[3].take(1000),
                    evidenceReference = reference.take(300),
                    category = classify(context),
                    destinationScreen = fields.getOrElse(5) { "" }.take(300)
                )
            }
        }
        val byArea = areas.map { area ->
            val matching = valid.filter { it.category == area }
            JSONObject()
                .put("area", area)
                .put("status", if (matching.isEmpty()) "UNKNOWN_GAP" else "USER_REPORTED_OBSERVATIONS")
                .put("observation_count", matching.size)
                .put("independently_verified", false)
        }
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("input_format", "screen | action | expected result | observed result | screenshot/file reference | destination screen (optional)")
            .put("observations", JSONArray(valid.map { item ->
                JSONObject()
                    .put("line_number", item.lineNumber)
                    .put("screen", item.screen)
                    .put("action", item.action)
                    .put("expected", item.expected)
                    .put("observed", item.observed)
                    .put("evidence_reference", item.evidenceReference)
                    .put("destination_screen", item.destinationScreen.ifBlank { JSONObject.NULL })
                    .put("category", item.category)
                    .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
            }))
            .put("areas", JSONArray(byArea))
            .put("incomplete_line_numbers", JSONArray(incomplete))
            .put("records_truncated", bounded.length < input.length || input.lineSequence().count { it.isNotBlank() && !it.trim().startsWith("#") && !it.trim().startsWith("screen |", true) } > MAX_RECORDS)
            .put("collected_at_utc", collectedAtUtc)
        val report = buildString {
            appendLine("TECHSCAN AI — GAMEPLAY EVIDENCE ANALYSIS")
            appendLine("Structured observations accepted: ${valid.size}")
            appendLine("Incomplete lines ignored: ${incomplete.size}")
            appendLine("Observation input truncated: ${bounded.length < input.length}")
            appendLine("Format: screen | action | expected result | observed result | screenshot/file reference | destination screen (optional)")
            appendLine()
            appendLine("[OBSERVATIONS — USER REPORTED, NOT INDEPENDENTLY VERIFIED]")
            if (valid.isEmpty()) appendLine("No valid structured gameplay observations supplied.")
            valid.forEach { item ->
                appendLine("- Line ${item.lineNumber} | ${item.category}")
                appendLine("  Screen: ${item.screen}")
                appendLine("  Action: ${item.action}")
                appendLine("  Expected: ${item.expected}")
                appendLine("  Observed: ${item.observed}")
                appendLine("  Evidence reference: ${item.evidenceReference.ifBlank { "NOT_ATTACHED" }}")
                appendLine("  Destination screen: ${item.destinationScreen.ifBlank { "UNKNOWN_NOT_RECORDED" }}")
            }
            appendLine()
            appendLine("[GAMEPLAY RESEARCH AREAS]")
            byArea.forEach { area ->
                appendLine("- ${area.getString("area")}: ${area.getString("status")} (${area.getInt("observation_count")} records)")
            }
            if (incomplete.isNotEmpty()) appendLine("Incomplete input lines: ${incomplete.joinToString()}")
            appendLine()
            appendLine("[INTERPRETATION LIMITS]")
            appendLine("Typed notes prove only that a user supplied the observation; they do not independently prove the game rule or runtime result.")
            appendLine("A screenshot/file reference is recorded as a reference string only. The referenced file is not automatically opened, parsed or authenticated by this analyzer.")
            appendLine("No observation for an area means UNKNOWN, not that the game lacks the feature.")
            appendLine("Private server logic, hidden algorithms and unobserved game states remain outside this report.")
        }
        val ledger = valid.mapIndexed { index, item ->
            EvidenceLedgerEntry(
                id = "GAMEPLAY-USER-${index + 1}",
                category = "Gameplay observations — ${item.category}",
                claim = "User reports: screen=${item.screen}; action=${item.action}; expected=${item.expected}; observed=${item.observed}",
                label = "PROBABLE",
                source = "User-entered gameplay observation",
                locator = "Observation input line ${item.lineNumber}; reference=${item.evidenceReference.ifBlank { "NOT_ATTACHED" }}",
                method = "Structured manual observation; not independently reproduced",
                collectedAt = collectedAtUtc,
                confidence = "LOW",
                limitations = "Records user statement only; does not verify game behaviour or authenticate referenced screenshot/file."
            )
        }
        return GameplayEvidenceResult(valid, incomplete, report, json, ledger)
    }

    private fun classify(text: String): String {
        val value = text.lowercase()
        return when {
            listOf("dice", "roll", "random number").any { it in value } -> "Dice behaviour"
            listOf("token", "pawn", "goti", "move", "step", "home entry").any { it in value } -> "Token release and movement"
            listOf("capture", "cut", "kill", "knock").any { it in value } -> "Token capture"
            listOf("safe square", "safe zone", "star cell").any { it in value } -> "Safe squares"
            listOf("win", "winner", "finish", "goal").any { it in value } -> "Winning conditions"
            listOf("turn", "extra turn", "bonus turn").any { it in value } -> "Turn and extra-turn rules"
            listOf("matchmaking", "online room", "invite").any { it in value } -> "Online matchmaking"
            listOf("reconnect", "disconnect", "network").any { it in value } -> "Reconnect and network failure"
            listOf("reward", "coin", "level", "progress").any { it in value } -> "Rewards and progression"
            listOf("animation", "effect", "particle").any { it in value } -> "Animations and effects"
            listOf("sound", "music", "audio").any { it in value } -> "Audio behaviour"
            listOf("setting", "accessibility", "language").any { it in value } -> "Settings and accessibility"
            listOf("board", "layout", "cell", "square").any { it in value } -> "Board layout"
            listOf("player", "colour", "color", "avatar").any { it in value } -> "Player setup"
            listOf("mode", "classic", "quick", "team").any { it in value } -> "Game mode selection"
            else -> "Home and navigation"
        }
    }
}
