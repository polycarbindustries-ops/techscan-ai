package com.polycarb.techscanai

/**
 * Builds a genre-adaptive research plan for any Android game.
 * Prompts are executable research instructions, not claims that hidden behavior
 * has been observed. Each item must be closed only by cited evidence.
 */
data class GameResearchPrompt(
    val id: String,
    val domain: String,
    val instruction: String,
    val evidenceNeeded: String,
    val methods: List<String>,
    val priority: Int = 2
)

data class GameResearchPlan(
    val detectedGenre: String,
    val prompts: List<GameResearchPrompt>,
    val executionPolicy: String
)

object UniversalGameResearchPromptEngine {
    private val base = listOf(
        p("IDENTITY","Identity","Identify package, version, signing lineage clues, min/target SDK, engine, architecture and distribution variants.","Package metadata, manifest, APK hashes","static_apk"),
        p("GENRE","Identity","Classify primary and secondary game genres from multiple independent signals; retain alternatives and confidence.","Matched signals with source locators","static_apk,user_observation"),
        p("MODES","Game modes","Enumerate every mode, player count, roles, variants and unlock requirements.","Menus, public docs, source strings, direct observation","public_docs,video,manual"),
        p("SCREENS","UX","Build a screen inventory and navigation graph including dialogs, overlays, settings and error states.","Screenshot IDs, screen names, transitions and timecodes","screenshots,video,manual"),
        p("ONBOARDING","UX","Map first launch, permissions, account/guest onboarding, tutorials and consent flows.","Ordered screen evidence","video,manual"),
        p("CONTROLS","UX","Map every input, gesture, key/controller action, focus behavior and accessibility alternative.","Control-to-result observations","video,manual"),
        p("CORE_LOOP","Gameplay","Describe the complete core loop from entry to completion, restart and replay.","Timecoded gameplay sequences","video,manual"),
        p("WORLD_BOARD","World","Map board, world, grid, track, arena or level topology and coordinate conventions.","Screenshots, asset references, scene metadata","screenshots,video,assets"),
        p("ENTITIES","World","Inventory player entities, pieces, units, characters, objects, hazards and their states.","Entity catalogue and state evidence","assets,video,static_apk"),
        p("RULES","Mechanics","Record legal actions, preconditions, effects, invalid actions, exceptions and terminal conditions.","Repeated observations or authorized source","video,manual,authorized_source"),
        p("STATE","Mechanics","Build explicit state machines and transitions; preserve unobserved states as unknown.","From-state/action/to-state records","video,manual,authorized_source"),
        p("RANDOMNESS","Mechanics","Identify random inputs, visible outcomes, reproducibility limits and any published probability disclosures; do not infer odds from samples.","Observed samples and source-backed disclosures","video,public_docs,authorized_source"),
        p("AI","Gameplay","Characterize bots/NPCs by observable decisions, difficulty settings and repeatability; do not claim internal algorithms from behavior alone.","Controlled repeated observations","video,manual"),
        p("SCORING","Gameplay","Map scoring, win/loss, ranking, tie resolution, penalties and match completion.","Outcome examples and rule evidence","video,manual,public_docs"),
        p("DIFFICULTY","Gameplay","Map difficulty, level progression, adaptive challenge and fail/retry behavior.","Multiple level observations","video,manual"),
        p("PROGRESSION","Progression","Map levels, XP, unlocks, quests, achievements, checkpoints and reset conditions.","Progression records with before/after evidence","video,manual,static_apk"),
        p("ECONOMY","Progression","Map currencies, resources, rewards, costs, caps, sinks, sources and uncertainty; separate virtual and real-money value.","Observed ledger and published terms","video,manual,public_docs"),
        p("INVENTORY","Progression","Map inventory, equipment, skins, upgrades, crafting and ownership state.","Item evidence and transitions","video,manual,assets"),
        p("SOCIAL","Online","Map friends, parties, chat, clans, invites, moderation and privacy controls.","UI evidence and published documentation","video,public_docs"),
        p("MULTIPLAYER","Online","Map lobby, matchmaking, rooms, player slots, host/client roles and supported network modes.","Observed workflows and official docs","video,public_docs"),
        p("SYNC","Online","Assess synchronization, authoritative-state clues, latency handling and conflict behavior only from authorized evidence.","User-owned logs, supplied schemas, observation","authorized_logs,video"),
        p("OFFLINE","Online","Determine which features work offline, degraded states, reconnection and local fallback.","Controlled online/offline comparisons","manual,video"),
        p("PERSISTENCE","Data","Map local save, cloud save, account binding, restore, migration and data deletion behavior.","Authorized app exports, source or observed tests","authorized_source,manual"),
        p("BACKEND","Data","Correlate passive APK endpoint/SDK clues with user-authorized server schemas/logs; never probe private endpoints.","Static strings and authorized supplied evidence","static_apk,authorized_logs"),
        p("ASSETS","Assets","Inventory images, audio, fonts, models, animations and bundles; track hash, origin and licence status.","Asset path, type, hash, provenance","static_apk,assets"),
        p("ENGINE","Architecture","Map engine/runtime, modules, scenes, bundles, native libraries and plugin boundaries within safe parser limits.","Static inventories and authorized source","static_apk,authorized_source"),
        p("SECURITY","Trust","Review permissions, exported components, data handling and static risk indicators without claiming exploitability.","Manifest, code references, official docs","static_apk,authorized_source"),
        p("MONETIZATION","Business","Map ads, IAP, subscriptions, offers and reward mechanics; do not purchase or access age-restricted services.","Store listing, UI evidence, manifest clues","public_docs,video,static_apk"),
        p("PERFORMANCE","Quality","Assess startup, frame pacing, memory, battery, network resilience and device compatibility using reproducible measurements.","Device, OS, test conditions and measurements","device_test,authorized_logs"),
        p("FAILURE","Quality","Map crashes, disconnects, invalid states, recovery, retry and data-loss scenarios without intentionally harming accounts or services.","Repro steps, logs with secrets redacted","device_test,authorized_logs"),
        p("ACCESSIBILITY","Quality","Review language, text scaling, contrast, screen readers, color dependence, audio/haptics and input alternatives.","UI and device observations","manual,video"),
        p("COMPATIBILITY","Quality","Compare OS/API levels, screen sizes, architectures, feature flags and version differences.","Device matrix and APK metadata","static_apk,device_test"),
        p("TESTS","Validation","Generate positive, negative, boundary, regression and state-transition test cases for every evidenced feature.","Traceable requirement-to-test mapping","all_evidence"),
        p("RECONSTRUCTION","Output","Produce an original implementation specification with modules, data models, state machines, interfaces, tests and explicit assumptions; exclude proprietary code/assets/branding.","Evidence-linked requirements and unresolved gaps","all_evidence"),
        p("COVERAGE","Output","Calculate transparent weighted evidence coverage by domain, independence, confidence and contradiction status; never equate coverage with certainty.","Evidence ledger and domain weights","all_evidence")
    )

    private val genrePrompts = mapOf(
        "BOARD_CARD" to listOf(
            p("BOARD_TURNS","Board/card","Map turn order, legal moves, hand/deck/board state, draw/discard, captures, scoring and tie-breaks.","Repeated turn examples","video,manual"),
            p("BOARD_TOPOLOGY","Board/card","Map spaces, routes, safe zones, adjacency, home/finish zones and piece movement.","Annotated board evidence","screenshots,video"),
            p("CARD_RULES","Board/card","Map deck composition clues, card effects, hand limits, reshuffle and discard rules.","Authorized rule docs and observations","public_docs,video")
        ),
        "PUZZLE" to listOf(
            p("PUZZLE_GRID","Puzzle","Map grid topology, pieces, legal placements, objectives, hints, undo and completion rules.","Level screenshots and move sequences","screenshots,video"),
            p("PUZZLE_GENERATION","Puzzle","Assess level generation, solvability and difficulty progression without assuming algorithm internals.","Multiple level samples or source","video,authorized_source")
        ),
        "RACING" to listOf(
            p("VEHICLE","Racing","Map vehicle attributes, handling controls, upgrades, damage and observable physics.","Controlled driving clips","video"),
            p("TRACK","Racing","Map track geometry, checkpoints, laps, penalties, hazards and race modes.","Track walkthrough and outcomes","video,screenshots")
        ),
        "SPORTS" to listOf(
            p("SPORTS_RULES","Sports","Map teams, match duration, scoring, fouls, substitutions, tactics and tournament rules.","Match observations and published rules","video,public_docs"),
            p("SPORTS_INPUT","Sports","Map player control, aiming, timing, physics feedback and assist options.","Input/result observations","video")
        ),
        "RPG" to listOf(
            p("CHARACTER","RPG","Map attributes, skills, classes, abilities, status effects, equipment and progression.","Character sheets and battle evidence","video,screenshots"),
            p("QUEST","RPG","Map quests, objectives, branching dialogue, factions, world zones and quest outcomes.","Quest logs and observed branches","video,manual")
        ),
        "STRATEGY" to listOf(
            p("STRATEGY_MAP","Strategy","Map resources, units, terrain, visibility, action points, map control and turn phases.","Match states and source evidence","video,authorized_source"),
            p("STRATEGY_AI","Strategy","Characterize opponent decisions and difficulty from repeated controlled scenarios.","Comparable match recordings","video")
        ),
        "SIMULATION" to listOf(
            p("SIM_ECONOMY","Simulation","Map production chains, simulation time, resource constraints, NPC routines and emergent systems.","Before/after world states","video,manual"),
            p("SIM_PERSISTENCE","Simulation","Map world persistence, save cadence, offline simulation and recovery.","Authorized saves and observations","manual,authorized_source")
        ),
        "ARCADE" to listOf(
            p("ARCADE_LOOP","Arcade","Map timing, hazards, spawn pacing, score/combo, lives, power-ups and restart loop.","Timecoded gameplay","video"),
            p("ARCADE_DIFFICULTY","Arcade","Map speed/rate changes and difficulty escalation across repeated runs.","Comparable run observations","video")
        ),
        "SANDBOX" to listOf(
            p("SANDBOX_BUILD","Sandbox","Map building, crafting, physics interactions, permissions and player-created content boundaries.","Observed interaction matrix","video,manual"),
            p("SANDBOX_WORLD","Sandbox","Map world generation, entities, persistence, multiplayer ownership and reset rules.","World-state evidence","video,authorized_source")
        )
    )

    fun build(detectedGenre: String, secondaryGenres: List<String> = emptyList()): GameResearchPlan {
        val normalized = normalize(detectedGenre)
        val selected = linkedMapOf<String, GameResearchPrompt>()
        (base + (genrePrompts[normalized] ?: emptyList()) +
            secondaryGenres.flatMap { genrePrompts[normalize(it)] ?: emptyList() })
            .forEach { selected.putIfAbsent(it.id, it) }
        return GameResearchPlan(
            detectedGenre = normalized,
            prompts = selected.values.toList(),
            executionPolicy = "Execute every prompt against available evidence. Mark each result VERIFIED, PROBABLE, UNKNOWN, ASSUMED, NOT_APPLICABLE or EXTERNAL_UNVERIFIED. Attach source locator, method, confidence, timestamp and contradictions. A prompt being generated or run does not mean its question is answered. No private endpoint probing, auth bypass, code execution from target APK, credential collection or unlicensed asset reuse."
        )
    }

    private fun normalize(value: String): String {
        val v = value.uppercase().replace('-', '_').replace(' ', '_')
        return when {
            v.contains("BOARD") || v.contains("CARD") || v.contains("LUDO") -> "BOARD_CARD"
            v.contains("PUZZLE") -> "PUZZLE"
            v.contains("RAC") -> "RACING"
            v.contains("SPORT") -> "SPORTS"
            v.contains("RPG") || v.contains("ROLE") -> "RPG"
            v.contains("STRATEG") -> "STRATEGY"
            v.contains("SIM") -> "SIMULATION"
            v.contains("ARCADE") -> "ARCADE"
            v.contains("SANDBOX") || v.contains("OPEN_WORLD") -> "SANDBOX"
            else -> v
        }
    }

    private fun p(id: String, domain: String, instruction: String, evidence: String, methods: String) =
        GameResearchPrompt(id, domain, instruction, evidence, methods.split(',').map { it.trim() })
}
