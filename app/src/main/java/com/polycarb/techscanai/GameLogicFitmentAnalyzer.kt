package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class GameSubsystemFitment(
    val subsystem: String,
    val purpose: String,
    val status: String,
    val evidenceClasses: List<String>,
    val evidenceReferences: List<String>,
    val candidateFitment: String,
    val alternatives: String,
    val confidence: String,
    val verificationNeeded: String
)

data class GameLogicFitmentResult(
    val genreCandidate: String,
    val baselineStatus: String,
    val records: List<GameSubsystemFitment>,
    val json: JSONObject,
    val report: String
)

/**
 * Evidence-indexed reconstruction planning. This analyzer does not claim to recover
 * hidden target rules; it records whether supplied evidence exists and what must be
 * verified next. Public genre baselines are listed as questions/checklists only.
 */
object GameLogicFitmentAnalyzer {
    const val MAX_EVIDENCE_CHARS = 100_000
    private data class Spec(val name: String, val purpose: String, val keywords: List<String>, val verify: String)

    private val specs = listOf(
        Spec("CORE_LOOP", "Primary repeatable player activity", listOf("core loop", "round", "match", "level", "gameplay"), "Observe a complete start-to-finish session and record state changes."),
        Spec("INPUT_AND_CONTROLS", "Player input and control mapping", listOf("tap", "swipe", "button", "control", "input"), "Record each control, its context, and the visible result."),
        Spec("RULES_AND_LEGAL_ACTIONS", "Conditions that permit or reject actions", listOf("rule", "legal", "invalid", "condition", "turn", "dice", "move"), "Capture positive and rejected examples, including edge cases."),
        Spec("STATE_TRANSITIONS", "Named states and transitions between them", listOf("state", "transition", "menu", "playing", "paused", "finished"), "Observe entry/exit conditions and cancellation/recovery paths."),
        Spec("SCORING_AND_WIN_LOSS", "Scoring, completion and failure conditions", listOf("score", "win", "lose", "finish", "result", "rank"), "Record scoring events, tie-breaks and end-state outcomes."),
        Spec("PROGRESSION_AND_CONTENT", "Levels, unlocks, upgrades and progression", listOf("level", "unlock", "upgrade", "quest", "checkpoint", "xp"), "Observe gates, rewards, costs, resets and caps."),
        Spec("AI_AND_OPPONENTS", "Bots, NPCs and decision behaviour", listOf("bot", "npc", "ai", "opponent", "difficulty"), "Record repeated controlled situations and resulting opponent actions."),
        Spec("MULTIPLAYER_AND_NETWORK", "Online rooms, matchmaking and synchronization", listOf("multiplayer", "matchmaking", "room", "lobby", "network", "server"), "Use only authorized logs or user-observed session evidence; never probe private services."),
        Spec("PERSISTENCE_AND_RECOVERY", "Save/load, reconnect and resume behavior", listOf("save", "load", "resume", "reconnect", "restore", "storage"), "Test app restart and interrupted-session recovery with permission."),
        Spec("ECONOMY_AND_MONETIZATION", "Currencies, rewards, purchases and ads", listOf("currency", "coin", "reward", "purchase", "ads", "price"), "Record displayed values and user-observed flows; do not infer hidden rates or prices.")
    )

    fun analyze(
        genreCandidate: String,
        gameplayObservations: String,
        mechanicsEvidence: String,
        progressionEvidence: String,
        codeAndAssetClues: String = ""
    ): GameLogicFitmentResult {
        val bounded = listOf(gameplayObservations, mechanicsEvidence, progressionEvidence, codeAndAssetClues)
            .joinToString("\n").take(MAX_EVIDENCE_CHARS)
        val genre = genreCandidate.trim().ifBlank { "UNKNOWN" }.take(100)
        val records = specs.map { spec ->
            val sources = mutableListOf<String>()
            if (gameplayObservations.isNotBlank() && spec.keywords.any { gameplayObservations.contains(it, true) }) sources += "USER_OBSERVED"
            if (mechanicsEvidence.isNotBlank() && spec.keywords.any { mechanicsEvidence.contains(it, true) }) sources += "USER_REPORTED_MECHANIC"
            if (progressionEvidence.isNotBlank() && spec.keywords.any { progressionEvidence.contains(it, true) }) sources += "USER_REPORTED_PROGRESSION"
            if (codeAndAssetClues.isNotBlank() && spec.keywords.any { codeAndAssetClues.contains(it, true) }) sources += "APK_CLUE_CANDIDATE"
            val hasEvidence = sources.isNotEmpty()
            GameSubsystemFitment(
                spec.name, spec.purpose,
                if (hasEvidence) "EVIDENCE_PRESENT_REQUIRES_VERIFICATION" else "UNKNOWN_NO_MATCHING_EVIDENCE",
                sources.distinct(),
                if (sources.isEmpty()) emptyList() else sources.map { "$it: keyword-level match only; inspect original record" },
                if (hasEvidence) "Review matching source records and test the subsystem; keyword match is not proof of implementation or behavior."
                else "No target-specific candidate can be asserted. Keep the subsystem open and request a suitable observation or authorized artifact.",
                "A keyword may refer to documentation, unused code, an SDK, a different screen, or unrelated text.",
                if (sources.isEmpty()) "NOT_RATED" else "LOW_KEYWORD_MATCH_ONLY",
                spec.verify
            )
        }
        val baselineStatus = when {
            genre.equals("UNKNOWN", true) -> "NOT_CREATED_GENRE_UNCONFIRMED"
            else -> "CHECKLIST_ONLY_PUBLIC_RULES_NOT_ASSERTED"
        }
        val baselineChecklist = when {
            genre.contains("ludo", true) || genre.contains("board", true) || genre.contains("card", true) ->
                listOf("turn order", "legal actions", "randomness", "safe/blocked states", "scoring", "end conditions", "tie resolution", "variants")
            genre.contains("racing", true) -> listOf("vehicle handling", "track/checkpoint rules", "race modes", "penalties", "finish conditions")
            genre.contains("puzzle", true) -> listOf("board topology", "piece rules", "legal moves", "objective", "hints", "solvability")
            genre.contains("strategy", true) -> listOf("turn/action economy", "resources", "unit rules", "map control", "combat resolution", "AI")
            else -> listOf("core loop", "player actions", "state transitions", "progression", "scoring", "failure/recovery")
        }
        val json = JSONObject().put("schema_version", "1.0")
            .put("genre_candidate", genre)
            .put("genre_status", if (genre == "UNKNOWN") "UNCONFIRMED" else "CANDIDATE_NOT_VERIFIED")
            .put("baseline_status", baselineStatus)
            .put("public_baseline_checklist", JSONArray(baselineChecklist))
            .put("evidence_input_truncated", listOf(gameplayObservations, mechanicsEvidence, progressionEvidence, codeAndAssetClues).joinToString("\n").length > bounded.length)
            .put("subsystems", JSONArray(records.map { r ->
                JSONObject().put("subsystem", r.subsystem).put("purpose", r.purpose)
                    .put("status", r.status).put("evidence_classes", JSONArray(r.evidenceClasses))
                    .put("evidence_references", JSONArray(r.evidenceReferences))
                    .put("candidate_fitment", r.candidateFitment).put("alternatives", r.alternatives)
                    .put("confidence", r.confidence).put("verification_needed", r.verificationNeeded)
            }))
            .put("interpretation", "Keyword matches are retrieval hints only. They do not prove a feature exists, is active, or behaves in a particular way. Public genre checklists are not target-specific recovered rules.")
        val report = buildString {
            appendLine("TECHSCAN AI — GAME LOGIC FITMENT MATRIX")
            appendLine("Genre candidate: $genre")
            appendLine("Public baseline: $baselineStatus")
            appendLine("The checklist below identifies questions to investigate; it does not assert target-game rules.")
            baselineChecklist.forEach { appendLine("- $it") }
            appendLine()
            records.forEach { r ->
                appendLine("[${r.subsystem}] ${r.status}")
                appendLine("Purpose: ${r.purpose}")
                appendLine("Evidence classes: ${r.evidenceClasses.joinToString().ifBlank { "NONE" }}")
                appendLine("Candidate: ${r.candidateFitment}")
                appendLine("Alternative: ${r.alternatives}")
                appendLine("Confidence: ${r.confidence}")
                appendLine("Verify: ${r.verificationNeeded}")
                appendLine()
            }
            appendLine("No exact target-specific probabilities, economy rates, matchmaking policy, bot difficulty or server validation are inferred.")
        }
        return GameLogicFitmentResult(genre, baselineStatus, records, json, report)
    }
}
