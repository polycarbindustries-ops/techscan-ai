package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class UniversalAppProfileResult(
    val primaryCategory: String,
    val secondaryCategories: List<String>,
    val confidence: String,
    val signals: List<String>,
    val expectedResearchAreas: List<String>,
    val report: String,
    val json: JSONObject
)

/**
 * Genre-agnostic profile and research-plan generator.
 * It classifies only from supplied metadata/text clues and never claims that
 * keyword matches prove runtime functionality.
 */
object UniversalAppProfileAnalyzer {
    const val MAX_CORPUS_CHARS = 500_000
    const val MAX_SIGNALS = 80

    private val commonAreas = listOf(
        "Product purpose and target users",
        "App category and primary use case",
        "Screens, navigation and user workflows",
        "User roles, accounts and permissions",
        "Inputs, controls and accessibility",
        "Core workflow and state transitions",
        "Data model, persistence and synchronization",
        "APIs, external services and server boundaries",
        "Notifications and background work",
        "Search, filtering and personalization",
        "Settings, localization and theming",
        "Errors, recovery and offline behavior",
        "Security, privacy and trust boundaries",
        "Monetization, ads and subscriptions",
        "Dependencies, SDKs and licences",
        "Architecture, modules and entry points",
        "Assets, media and content provenance",
        "Performance, compatibility and platform support",
        "Installation, updates and lifecycle",
        "Runtime behavior and acceptance tests"
    )

    private data class Domain(val name: String, val keywords: List<String>, val areas: List<String>)

    private val domains = listOf(
        Domain("GAME", listOf("game", "unity", "unreal", "godot", "level", "leaderboard", "lobby", "gameplay", "sprite", "arcade"), listOf(
            "Game genre, modes and session lifecycle", "World, board, map and camera", "Characters, entities, objects and abilities",
            "Player count, teams and opponent behavior", "Controls, gestures and input mapping", "Rules, mechanics and state machine",
            "Level design, difficulty and progression", "Scoring, rewards, inventory and economy", "Win, loss, draw, pause and restart",
            "AI opponent behavior and decision rules", "Physics, collision and movement", "Animation, audio, haptics and visual effects",
            "Multiplayer, matchmaking and synchronization", "Save data, checkpoints and replay"
        )),
        Domain("PUZZLE_GAME", listOf("puzzle", "match3", "match-3", "tile", "block", "word", "crossword", "sudoku", "merge", "brain", "solver", "grid", "jigsaw"), listOf(
            "Puzzle type, board/grid topology and cell model", "Piece/tile types, matching and placement rules",
            "Move legality, turn limits and action economy", "Objectives, goals, fail states and completion conditions",
            "Hint, undo, shuffle and assist systems", "Level generation, difficulty curve and progression",
            "Scoring, stars, streaks and reward logic", "Randomness, seeds and reproducibility",
            "Puzzle validation and solvability constraints"
        )),
        Domain("STRATEGY_GAME", listOf("strategy game", "real-time strategy", "turn-based strategy", "tower defense", "tower defence", "4x strategy", "tactical combat"), listOf(
            "Resource economy, production and upkeep", "Unit types, abilities, counters and upgrade trees",
            "Turn order, action points and combat resolution", "Map control, fog of war and objective systems",
            "AI difficulty, decision behavior and fairness", "Campaign, missions, progression and balance"
        )),
        Domain("BOARD_CARD_GAME", listOf("board game", "card game", "ludo", "chess", "poker", "rummy", "solitaire", "deck builder", "trick taking"), listOf(
            "Board topology, pieces, decks and legal state model", "Turn sequence, valid actions and rule enforcement",
            "Randomness, shuffling, dice and reproducibility", "Player seats, teams, ranking and match lifecycle",
            "Scoring, end conditions, draw and tie resolution", "Bot opponents, hints and player assistance"
        )),
        Domain("RACING_GAME", listOf("racing game", "car racing", "kart racing", "driving simulator", "drift racing", "vehicle racing"), listOf(
            "Vehicle roster, stats, upgrades and unlocks", "Track layout, checkpoints, laps and shortcuts",
            "Steering, acceleration, braking and control mapping", "Physics, collision, traction and handling model",
            "Race modes, opponents, ranking and finish rules", "Garage, tuning, rewards and progression"
        )),
        Domain("SPORTS_GAME", listOf("sports game", "football game", "soccer game", "cricket game", "basketball game", "tennis game", "sports simulation"), listOf(
            "Teams, players, positions and attributes", "Match rules, periods, scoring and tie resolution",
            "Controls, actions, timing and referee logic", "Season, tournament, career and roster progression",
            "Opponent AI, tactics, difficulty and balancing", "Online match state, fairness and synchronization"
        )),
        Domain("SIMULATION_GAME", listOf("simulation game", "city builder", "farming simulator", "flight simulator", "life simulator", "management sim", "tycoon game"), listOf(
            "World model, entities and simulation time", "Resources, production chains and economy",
            "Player decisions, constraints and consequence systems", "Progression, unlocks, objectives and sandbox modes",
            "Simulation update loop, persistence and performance", "NPC behavior, schedules and emergent interactions"
        )),
        Domain("RPG_GAME", listOf("role-playing game", "role playing game", "rpg game", "action rpg", "jrpg", "mmorpg", "character class", "quest system"), listOf(
            "Character attributes, classes, skills and equipment", "Quest, dialogue, branching choices and consequences",
            "Combat loop, abilities, status effects and progression", "World zones, exploration, encounters and navigation",
            "Inventory, crafting, loot and economy", "Party, guild, multiplayer and persistence"
        )),
        Domain("ARCADE_GAME", listOf("arcade game", "endless runner", "platformer", "side scroller", "shoot em up", "bullet hell", "rhythm game"), listOf(
            "Core loop, session length and restart behavior", "Input timing, movement and collision rules",
            "Difficulty ramp, spawn patterns and level pacing", "Score, combo, lives and leaderboard logic",
            "Power-ups, hazards and collectible behavior", "Frame pacing, effects and responsive controls"
        )),
        Domain("PRODUCTIVITY", listOf("task", "todo", "calendar", "note", "document", "office", "workflow", "reminder", "planner", "kanban"), listOf(
            "Task/document lifecycle and editing operations", "Projects, folders, labels and collaboration",
            "Scheduling, reminders and recurrence", "Import/export and file formats", "Search, sorting and filtering",
            "Autosave, version history and conflict resolution"
        )),
        Domain("SOCIAL_COMMUNITY", listOf("social", "chat", "community", "feed", "post", "comment", "follow", "profile", "friend", "message"), listOf(
            "Profiles, identity and relationships", "Feed ranking, posting and engagement workflows",
            "Messaging, groups and moderation", "Privacy controls, blocking and reporting",
            "Media upload, sharing and notifications"
        )),
        Domain("COMMERCE", listOf("cart", "checkout", "product", "catalog", "order", "payment", "shipping", "store", "shop", "merchant"), listOf(
            "Catalog, product variants and discovery", "Cart, checkout and order state machine",
            "Pricing, tax, discounts and promotions", "Payment provider integration boundaries",
            "Shipping, fulfilment, returns and refunds", "Seller/admin operations and inventory"
        )),
        Domain("FINANCE", listOf("bank", "wallet", "finance", "transaction", "account balance", "invoice", "budget", "trading", "portfolio"), listOf(
            "Account and ledger data model", "Transaction lifecycle and reconciliation",
            "Balances, limits, fees and statements", "Risk controls, authentication and audit trails",
            "External financial data/provider boundaries"
        )),
        Domain("EDUCATION", listOf("learn", "course", "lesson", "quiz", "exam", "student", "teacher", "education", "flashcard"), listOf(
            "Courses, lessons and learning paths", "Question types, grading and answer validation",
            "Progress tracking, mastery and spaced repetition", "Teacher/admin and learner roles",
            "Certificates, reports and assessment integrity"
        )),
        Domain("MEDIA", listOf("video", "audio", "music", "stream", "player", "playlist", "podcast", "camera", "photo", "gallery"), listOf(
            "Media ingestion, formats and codecs", "Playback, seeking, queue and playlist state",
            "Capture, editing, filters and export", "Streaming, buffering and offline downloads",
            "Content metadata, captions and accessibility"
        )),
        Domain("COMMUNICATION", listOf("voip", "call", "conference", "meeting", "rtc", "webrtc", "telephony", "sms", "email"), listOf(
            "Call/meeting lifecycle and participant states", "Signaling, transport and connection recovery",
            "Devices, microphone, camera and permissions", "Chat, files and screen-sharing workflows",
            "Encryption and communication privacy boundaries"
        )),
        Domain("HEALTH_FITNESS", listOf("fitness", "workout", "step", "health", "sleep", "nutrition", "exercise", "heart rate"), listOf(
            "Activity and measurement data model", "Goals, plans and progress calculations",
            "Device/sensor integrations and data provenance", "Consent, privacy and sensitive-data handling",
            "Alerts, trends and export workflows"
        )),
        Domain("TRAVEL_MAPS", listOf("map", "navigation", "route", "location", "booking", "hotel", "flight", "trip", "geofence"), listOf(
            "Map, location and coordinate systems", "Search, route planning and navigation states",
            "Bookings, reservations and itinerary lifecycle", "Offline maps, caching and location permissions",
            "External maps, travel and booking provider boundaries"
        )),
        Domain("UTILITIES", listOf("calculator", "converter", "scanner", "flashlight", "qr", "barcode", "file manager", "cleaner"), listOf(
            "Utility inputs, calculations and validation", "Device capabilities and permission requirements",
            "File import/export and format handling", "Background execution and battery behavior"
        )),
        Domain("DEVELOPER_TOOLS", listOf("terminal", "compiler", "editor", "debug", "git", "repository", "code", "ide", "api client"), listOf(
            "Workspace, project and file model", "Editing, build, run and debug lifecycle",
            "Version control, branches and change history", "Sandboxing, secrets and execution boundaries",
            "Language/toolchain support and diagnostics"
        ))
    )

    fun analyze(
        appName: String,
        packageName: String,
        permissions: List<String>,
        apkPaths: List<String>,
        sdkClues: List<String>,
        codeClues: List<String>,
        observations: String,
        notes: String,
        sourceSummary: String
    ): UniversalAppProfileResult {
        val corpus = (listOf(appName, packageName) + permissions + apkPaths + sdkClues + codeClues +
            listOf(observations, notes, sourceSummary)).joinToString("\n").take(MAX_CORPUS_CHARS).lowercase()
        val scored = domains.map { domain ->
            val hits = domain.keywords.filter { keyword ->
                Regex("(?<![a-z0-9])" + Regex.escape(keyword) + "(?![a-z0-9])").containsMatchIn(corpus)
            }
            domain to hits
        }.filter { it.second.isNotEmpty() }.sortedByDescending { it.second.size }
        val primary = scored.firstOrNull()
        val puzzleCandidate = scored.firstOrNull { it.first.name == "PUZZLE_GAME" }
        val genreCandidates = setOf("STRATEGY_GAME", "BOARD_CARD_GAME", "RACING_GAME", "SPORTS_GAME", "SIMULATION_GAME", "RPG_GAME", "ARCADE_GAME")
        val specificGenre = scored.firstOrNull { it.first.name in genreCandidates }
        val secondary = scored.filter { it.first.name != (specificGenre?.first?.name ?: puzzleCandidate?.first?.name ?: primary?.first?.name) }.take(4)
        // Prefer an explicit/specific game genre over broad puzzle keywords.
        // Ludo and similar board games often contain generic "tile", "grid" or
        // "puzzle" strings in bundled resources; those must not override the
        // stronger board/card identity signal.
        val primaryName = when {
            specificGenre != null -> specificGenre.first.name
            puzzleCandidate != null && puzzleCandidate.second.size >= 2 -> "PUZZLE_GAME"
            primary == null -> "GENERAL_OR_UNCLASSIFIED"
            else -> primary.first.name
        }
        val primaryHits = scored.firstOrNull { it.first.name == primaryName }?.second.orEmpty()
        val confidence = when {
            primary == null -> "LOW"
            primaryHits.size >= 5 -> "MEDIUM"
            else -> "LOW"
        }
        val signals = scored.flatMap { (domain, hits) -> hits.map { "${domain.name}: $it" } }.distinct().take(MAX_SIGNALS)
        val selectedDomains = (listOfNotNull(scored.firstOrNull { it.first.name == primaryName }?.first) +
            scored.map { it.first }.filter { it.name != primaryName }).distinct().take(3)
        val expected = (commonAreas + selectedDomains.flatMap { it.areas }).distinct().take(100)
        val domainJson = JSONArray(scored.map { (domain, hits) ->
            JSONObject().put("category", domain.name).put("keyword_hits", JSONArray(hits))
                .put("matched_keyword_count", hits.size).put("classification_confidence", if (hits.size >= 5) "MEDIUM" else "LOW")
                .put("is_runtime_verified", false)
        })
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("primary_category", primaryName)
            .put("secondary_categories", JSONArray(secondary.map { it.first.name }))
            .put("classification_confidence", confidence)
            .put("classification_method", "Bounded keyword/path/metadata heuristic over supplied local evidence")
            .put("runtime_category_verified", false)
            .put("matched_signals", JSONArray(signals))
            .put("domain_candidates", domainJson)
            .put("expected_research_area_count", expected.size)
            .put("expected_research_areas", JSONArray(expected))
            .put("limitations", JSONArray(listOf(
                "Category matches are heuristic clues, not proof of active features or runtime behavior.",
                "A multi-purpose app may belong to several categories; review secondary candidates.",
                "No external network research, app execution, private endpoint probing or source recovery is performed.",
                "Unknown research areas remain explicit gaps; ChatGPT may propose clearly labelled assumptions but must not turn them into facts."
            )))
        val report = buildString {
            appendLine("TECHSCAN AI — UNIVERSAL APP & GAME INTELLIGENCE PROFILE")
            appendLine("Primary category candidate: $primaryName")
            appendLine("Secondary category candidates: ${secondary.joinToString { it.first.name }.ifBlank { "NONE DETECTED" }}")
            appendLine("Classification confidence: $confidence (heuristic only; not runtime-verified)")
            appendLine("Research areas planned: ${expected.size}")
            appendLine()
            appendLine("[CATEGORY SIGNALS — PROBABLE, NOT PROOF]")
            if (signals.isEmpty()) appendLine("No strong category keywords detected. Treat as GENERAL_OR_UNCLASSIFIED.")
            signals.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[UNIVERSAL RESEARCH MATRIX]")
            expected.forEachIndexed { index, area -> appendLine("${index + 1}. UNKNOWN_UNTIL_EVIDENCED | $area") }
            appendLine()
            appendLine("[CHATGPT GAP-CLOSING INSTRUCTIONS]")
            appendLine("Use the category candidates only to prioritize investigation. Read all supplied evidence and attachments, then build an app-specific feature/workflow matrix.")
            appendLine("For games, identify genre-specific mechanics; for puzzle games, separately inspect grid topology, pieces, legal moves, objectives, hints, difficulty and solvability; for non-games, map user roles, screens, inputs, workflows, data, integrations and failure recovery.")
            appendLine("For each research area, state evidence, source locator, confidence, missing information and the next best authorized way to obtain it.")
            appendLine("If a fact cannot be established from the dossier, leave it UNKNOWN. ChatGPT may fill non-blocking design gaps only as clearly labelled ASSUMPTIONS, never as recovered facts.")
            appendLine()
            appendLine("[LIMITATIONS]")
            appendLine("This profile is genre-agnostic and heuristic. A low confidence result is not a failure; it means the evidence does not justify a strong category claim.")
        }
        return UniversalAppProfileResult(primaryName, secondary.map { it.first.name }, confidence, signals, expected, report, json)
    }
}
