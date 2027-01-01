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

    private val boardCardAreas = listOf(
        "Home and navigation", "Game mode selection", "Player setup",
        "Board layout", "Dice behaviour", "Token release and movement",
        "Token capture", "Safe squares", "Turn and extra-turn rules",
        "Winning conditions", "Rewards and progression", "Animations and effects",
        "Audio behaviour", "Online matchmaking", "Reconnect and network failure",
        "Settings and accessibility"
    )

    private val genericGameAreas = listOf(
        "Home and navigation", "Game mode selection", "Player and team setup",
        "World, board or arena layout", "Controls and input mapping",
        "Core mechanics and state transitions", "Objectives and victory conditions",
        "AI opponent behavior", "Multiplayer and synchronization",
        "Progression, rewards and economy", "Animation, audio and effects",
        "Settings and accessibility"
    )

    private fun areasForCategory(category: String): List<String> = when (category.uppercase()) {
        "BOARD_CARD_GAME" -> boardCardAreas
        "PUZZLE_GAME" -> listOf(
            "Home and navigation", "Puzzle mode and level selection", "Board and grid layout",
            "Pieces, tiles and matching rules", "Legal moves and action limits",
            "Objectives and completion conditions", "Hints, undo and assist systems",
            "Level difficulty and progression", "Scoring and rewards",
            "Animations and effects", "Audio behaviour", "Settings and accessibility"
        )
        "RACING_GAME" -> listOf(
            "Home and navigation", "Vehicle selection and garage", "Track layout and checkpoints",
            "Driving controls and input mapping", "Vehicle physics and collision",
            "Race modes and finish rules", "Opponent behavior and race fairness",
            "Vehicle upgrades and progression", "Multiplayer and synchronization",
            "Animations and effects", "Audio behaviour", "Settings and accessibility"
        )
        "SPORTS_GAME" -> listOf(
            "Home and navigation", "Team and player setup", "Match rules and scoring",
            "Controls, actions and timing", "Match lifecycle and result resolution",
            "Opponent AI and tactics", "Season and tournament progression",
            "Online match synchronization", "Animations and effects",
            "Audio behaviour", "Settings and accessibility"
        )
        "STRATEGY_GAME" -> listOf(
            "Home and navigation", "Scenario and map setup", "Resource economy and production",
            "Unit roster, abilities and upgrades", "Turn order and action points",
            "Combat and resolution rules", "Objectives and victory conditions",
            "AI opponent decisions", "Campaign and progression",
            "Multiplayer and synchronization", "Settings and accessibility"
        )
        "SIMULATION_GAME" -> listOf(
            "Home and navigation", "World and simulation setup", "Entities and resource systems",
            "Simulation time and update behavior", "Player decisions and consequences",
            "NPC behavior and interactions", "Objectives and progression",
            "Persistence and recovery", "Performance and settings"
        )
        "RPG_GAME" -> listOf(
            "Home and navigation", "Character creation and attributes", "World exploration and navigation",
            "Quest, dialogue and branching choices", "Combat and ability rules",
            "Inventory, crafting and equipment", "Progression and rewards",
            "Party and multiplayer behavior", "Animations and effects",
            "Audio behaviour", "Settings and accessibility"
        )
        "ARCADE_GAME" -> listOf(
            "Home and navigation", "Core gameplay loop", "Controls and movement",
            "Obstacles, hazards and collision", "Scoring, lives and combos",
            "Difficulty and spawn pacing", "Power-ups and collectibles",
            "Restart and session lifecycle", "Animations and effects",
            "Audio behaviour", "Settings and accessibility"
        )
        else -> genericGameAreas
    }

    fun analyze(
        input: String,
        collectedAtUtc: String = "NOT_SUPPLIED",
        gameCategory: String = "BOARD_CARD_GAME"
    ): GameplayEvidenceResult {
        val normalizedCategory = gameCategory.uppercase().take(80).ifBlank { "GAME" }
        val areas = areasForCategory(normalizedCategory)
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
                    category = classify(context, normalizedCategory),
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
            .put("schema_version", "1.1")
            .put("game_category", normalizedCategory)
            .put("research_area_count", areas.size)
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
            appendLine("Game category used for research matrix: $normalizedCategory (heuristic candidate; not runtime-verified)")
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
            appendLine("[GENRE-AWARE GAMEPLAY RESEARCH AREAS]")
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

    private fun classify(text: String, category: String): String {
        val value = text.lowercase()
        val rules: List<Pair<String, List<String>>> = when (category) {
            "RACING_GAME" -> listOf(
                "Vehicle selection and garage" to listOf("vehicle", "car", "garage", "kart"),
                "Track layout and checkpoints" to listOf("track", "checkpoint", "lap", "shortcut"),
                "Driving controls and input mapping" to listOf("steer", "steering", "accelerate", "brake", "driving control"),
                "Vehicle physics and collision" to listOf("physics", "collision", "traction", "drift", "handling"),
                "Race modes and finish rules" to listOf("race mode", "finish", "finish line", "race result"),
                "Opponent behavior and race fairness" to listOf("opponent", "rival", "bot", "ai"),
                "Vehicle upgrades and progression" to listOf("upgrade", "tuning", "unlock", "garage reward"),
                "Multiplayer and synchronization" to listOf("multiplayer", "online", "matchmaking", "reconnect")
            )
            "SPORTS_GAME" -> listOf(
                "Team and player setup" to listOf("team", "player roster", "lineup", "squad"),
                "Match rules and scoring" to listOf("score", "goal", "wicket", "foul", "match rule"),
                "Controls, actions and timing" to listOf("control", "pass", "shoot", "bat", "bowl", "serve"),
                "Match lifecycle and result resolution" to listOf("match start", "half time", "overtime", "match result"),
                "Opponent AI and tactics" to listOf("tactic", "formation", "opponent", "ai"),
                "Season and tournament progression" to listOf("season", "tournament", "league", "career")
            )
            "STRATEGY_GAME" -> listOf(
                "Scenario and map setup" to listOf("map", "scenario", "terrain", "fog of war"),
                "Resource economy and production" to listOf("resource", "economy", "production", "upkeep"),
                "Unit roster, abilities and upgrades" to listOf("unit", "ability", "upgrade", "technology tree"),
                "Turn order and action points" to listOf("turn", "action point", "initiative"),
                "Combat and resolution rules" to listOf("combat", "attack", "defend", "damage"),
                "Objectives and victory conditions" to listOf("objective", "victory", "win condition"),
                "AI opponent decisions" to listOf("opponent", "enemy ai", "bot")
            )
            "SIMULATION_GAME" -> listOf(
                "World and simulation setup" to listOf("world", "city", "farm", "simulation start"),
                "Entities and resource systems" to listOf("resource", "inventory", "production", "entity"),
                "Simulation time and update behavior" to listOf("time speed", "day cycle", "tick", "simulation time"),
                "Player decisions and consequences" to listOf("decision", "choice", "consequence"),
                "NPC behavior and interactions" to listOf("npc", "resident", "citizen", "schedule"),
                "Persistence and recovery" to listOf("save", "load", "restore", "autosave")
            )
            "RPG_GAME" -> listOf(
                "Character creation and attributes" to listOf("character", "class", "attribute", "skill point"),
                "World exploration and navigation" to listOf("explore", "map", "travel", "location"),
                "Quest, dialogue and branching choices" to listOf("quest", "dialogue", "conversation", "choice"),
                "Combat and ability rules" to listOf("combat", "spell", "ability", "damage"),
                "Inventory, crafting and equipment" to listOf("inventory", "craft", "equipment", "loot"),
                "Progression and rewards" to listOf("level up", "experience", "reward", "progression")
            )
            "ARCADE_GAME" -> listOf(
                "Core gameplay loop" to listOf("start", "restart", "core loop", "game over"),
                "Controls and movement" to listOf("move", "jump", "dash", "control"),
                "Obstacles, hazards and collision" to listOf("obstacle", "hazard", "collision", "barrier"),
                "Scoring, lives and combos" to listOf("score", "life", "lives", "combo"),
                "Difficulty and spawn pacing" to listOf("difficulty", "spawn", "speed increase", "wave"),
                "Power-ups and collectibles" to listOf("power up", "power-up", "collectible", "pickup")
            )
            "PUZZLE_GAME" -> listOf(
                "Board and grid layout" to listOf("board", "grid", "tile", "cell"),
                "Pieces, tiles and matching rules" to listOf("piece", "match", "matching", "merge"),
                "Legal moves and action limits" to listOf("legal move", "valid move", "move limit", "undo"),
                "Objectives and completion conditions" to listOf("objective", "goal", "complete", "solved"),
                "Hints, undo and assist systems" to listOf("hint", "undo", "shuffle", "assist"),
                "Level difficulty and progression" to listOf("level", "difficulty", "stage", "progress")
            )
            else -> listOf(
                "Token capture" to listOf("capture", "captured", "cut", "knock", "kill token"),
                "Safe squares" to listOf("safe square", "safe zone", "star cell"),
                "Dice behaviour" to listOf("dice", "roll", "random number"),
                "Turn and extra-turn rules" to listOf("turn", "extra turn", "bonus turn"),
                "Token release and movement" to listOf("token", "pawn", "goti", "move", "step", "home entry"),
                "Winning conditions" to listOf("win", "winner", "finish", "goal"),
                "Online matchmaking" to listOf("matchmaking", "online room", "invite"),
                "Reconnect and network failure" to listOf("reconnect", "disconnect", "network"),
                "Rewards and progression" to listOf("reward", "coin", "level", "progress"),
                "Animations and effects" to listOf("animation", "effect", "particle"),
                "Audio behaviour" to listOf("sound", "music", "audio"),
                "Settings and accessibility" to listOf("setting", "accessibility", "language"),
                "Board layout" to listOf("board", "layout", "cell", "square"),
                "Player setup" to listOf("player", "colour", "color", "avatar"),
                "Game mode selection" to listOf("mode", "classic", "quick", "team")
            )
        }
        return rules.firstOrNull { (area, keywords) -> area in areasForCategory(category) && keywords.any { it in value } }?.first
            ?: "Home and navigation"
    }
}
