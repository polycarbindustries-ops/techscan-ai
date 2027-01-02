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
        // Require the technical indexes that make this a useful APK-first handoff.
        listOf(
            "package_metadata", "apk_inventory", "asset_category_analysis", "apk_readable_asset_index",
            "visual_asset_collection", "binary_inventory", "dex_disassembly", "dex_call_references",
            "native_elf_analysis", "code_string_analysis", "android_binary_xml",
            "android_resource_table", "permission_risk_analysis", "server_intelligence",
            "authorized_server_evidence"
        ).forEach { key -> if (root.optJSONObject(key) == null && root.optJSONArray(key) == null) missing += key }
        if (root.optString("full_text_report").isBlank()) missing += "full_text_report"
        if (missing.isNotEmpty()) return failure("Missing required dossier content: " + missing.joinToString())

        val reportBytes = report.toByteArray(Charsets.UTF_8).size
        val evidenceBytes = evidenceJson.toByteArray(Charsets.UTF_8).size
        val reportHash = sha256(report.toByteArray(Charsets.UTF_8))
        val jsonHash = sha256(evidenceJson.toByteArray(Charsets.UTF_8))
        val profile = root.optJSONObject("universal_app_profile")
        val category = profile?.optString("primary_category", "UNKNOWN").orEmpty().ifBlank { "UNKNOWN" }
        val content = buildString {
            appendLine("TECHSCAN AI — SINGLE-FILE CHATGPT RECONSTRUCTION DOSSIER")
            appendLine("Dossier format: 1.2")
            appendLine("Target: $appName")
            appendLine("Package: $packageName")
            appendLine("Version: $version")
            appendLine("Primary game category candidate: $category")
            appendLine("Collected at UTC: ${root.optString("collected_at_utc", "UNKNOWN")}")
            appendLine("Report UTF-8 bytes: $reportBytes")
            appendLine("Evidence JSON UTF-8 bytes: $evidenceBytes")
            appendLine("Report SHA-256: $reportHash")
            appendLine("Evidence JSON SHA-256: $jsonHash")
            appendLine()
            appendLine("[CHATGPT HANDOFF INSTRUCTIONS]")
            appendLine("[PRIMARY MISSION — TECHNICAL APK UNDERSTANDING AND CLEAN-ROOM RECONSTRUCTION]")
            appendLine("This is NOT primarily a public-web game research task. Your primary job is to inspect the selected APK evidence supplied below and explain what this exact installed package contains, how its software appears to be structured, what can and cannot be inferred, and how to build a high-quality original compatible game from the evidence.")
            appendLine("Do not spend the response on generic facts about the game or broad internet research. Do not substitute store-page summaries for APK analysis. Public documentation is supplementary only when it resolves a specific technical ambiguity; label it separately from APK-derived evidence.")
            appendLine("Perform a systematic technical inventory: manifest/package identity; activities, services, receivers and providers; permissions and exported-component risk; DEX files, packages, classes, methods and bounded instruction evidence; native libraries and ABI; resources, assets, fonts, audio, images, models and bundles; engine/framework fingerprints; dependencies/SDKs; embedded URLs/domains and passive backend clues; local storage and persistence indicators; UI/navigation clues; localization; monetization indicators; security/privacy indicators; and performance/compatibility constraints.")
            appendLine("For every subsystem, provide: observed evidence and exact path/record ID; likely purpose; confidence; alternative explanations; runtime facts not proven by static inspection; and the next safe method to verify it. Prioritize high-information evidence over raw counts. Counts are inventory, not understanding.")
            appendLine("Construct a dependency-aware architecture map: app entry points, major modules/packages, important class clusters, probable call/data flows, native boundaries, SDK boundaries, resource ownership, storage boundaries and network boundaries. Never invent a call graph when only strings or class names are available; label inferred edges.")
            appendLine("Extract and normalize every useful technical clue into a feature-to-evidence matrix. Identify duplicate files by hash, related resource families, naming conventions, configuration constants, localization tables, level/scene catalogs and serialization clues where parsers expose them. Preserve original file paths and hashes.")
            appendLine("MANDATORY A-TO-Z REVIEW OF THE NEW STRUCTURED INDEXES: inspect apk_readable_asset_index and visual_asset_collection in the JSON appendix. Account for every indexed file by original APK path, container/split, size, language/format, SHA-256, collection status, skip/truncation reason and rights status. Group images, textures, 3D models, audio, fonts, animation, UI resources, configuration, localization, level/scene data and bundles where evidence exists. Do not assume an absent category is absent from the game; check the scanned paths and parser coverage.")
            appendLine("Review asset_category_analysis as a bounded path/extension classification. Compare its category counts and sample paths against apk_inventory, apk_readable_asset_index and visual_asset_collection. Treat categories as filename hints only, not proof of decoded content, runtime use, or complete coverage. Flag unknown extensions and truncated inventories.")
            appendLine("Review native_elf_analysis per library: ELF class, ABI/machine, endianness, sections, bounded symbols and dynamic dependencies. Review dex_disassembly class/method/instruction/annotation/debug/exception evidence. Keep exact descriptors and paths; a method reference is not automatically a runtime call edge.")
            appendLine("For source code: distinguish user-authorized source project files from APK-derived bytecode or decompiler-style representations. If original source was supplied and its provenance/authorization is documented, analyze its file tree, modules, dependencies, UI, logic, assets and build configuration. If only an APK exists, do not claim source recovery; provide structured DEX/Smali-like evidence, symbols, strings, metadata, resource mappings and original clean-room pseudocode/specifications instead.")
            appendLine("For UI: inventory layouts, menus, navigation, screens, controls, icons, fonts, themes, strings and visual references where statically present. Distinguish extracted resources from rendered screenshots and from inferred screen behavior. Never invent a screen based only on a filename.")
            appendLine("For game systems: build a coverage matrix spanning boot/initialization, UI/navigation, input/control, core loop, rules/physics, entities, levels/scenes, progression, economy, inventory, save/load, networking/multiplayer, ads/IAP, analytics/SDKs, audio, animation, localization, accessibility, security, crash/error recovery, performance and device compatibility. For each item state evidence, confidence, gaps and whether the information is static, imported, user-observed or inferred.")
            appendLine("The final objective is maximum authorized, technically available evidence from this selected package in one handoff. Preserve source paths, hashes, counts and omissions. Never silently drop oversized files or imply that a bounded scan is exhaustive. Raw copyrighted proprietary source or protected assets must not be reproduced as a substitute for permission; use structural evidence and metadata, and analyze source/assets supplied with authorization.")
            appendLine("Explain what the evidence suggests about gameplay implementation only where supported: state models, entities, board/scene topology, rules, transitions, scoring, randomness, AI, progression and multiplayer. Distinguish code/resource indicators from behavior actually observed during play.")
            appendLine("Create a reconstruction blueprint suitable for a coding agent: recommended original project architecture; module boundaries; data models; state machines; UI screen tree; asset placeholders and licensing-safe replacements; service interfaces; persistence schema; networking abstraction; deterministic test fixtures; edge cases; acceptance criteria; and implementation milestones.")
            appendLine("Then provide a source-code generation plan. Identify which files can be authored confidently now, which require a design assumption, and which require more evidence. Generate original clean-room code only when requested; do not claim it is the recovered original source code. Never copy proprietary code, protected assets, branding or secrets.")
            appendLine("If evidence is insufficient, do not stop at saying UNKNOWN: explain exactly what artifact is missing, why it matters, whether it can be extracted automatically from the existing APK, and the safest next collection method. Do not ask the user to repeat steps already completed.")
            appendLine("Prioritize one complete, readable technical explanation and reconstruction blueprint over unrelated research output. Public web research is optional secondary support, never a substitute for examining the APK evidence.")
            appendLine("Read this entire file. The human-readable report explains findings and limitations. The complete JSON appendix preserves structured evidence, paths, counts, hashes, source provenance, analyzer outputs and evidence-ledger records. Use both; repeated claims in both sections are not independent corroboration.")
            appendLine("First confirm that this file is fully accessible and that the JSON appendix parses. If truncated, identify the exact missing section and do not claim complete review.")
            appendLine("Separate VERIFIED, PROBABLE, UNKNOWN, ASSUMED and NOT_APPLICABLE. VERIFIED applies only to the narrow directly observed fact. Filename matches, fingerprints and heuristics are not proof of active runtime behavior.")
            appendLine("Treat the primary game category as a heuristic candidate, not a fact. Review secondary categories and matched signals before selecting the research plan. Do not force Ludo rules onto another genre.")
            appendLine("MISSING-LOGIC RECONSTRUCTION POLICY: When exact game logic is absent from APK evidence, do not leave the entire subsystem blank. First identify the game genre and variant from direct evidence. Then create a separate BASELINE_RULE_MODEL using widely established public rules for that genre (for example, standard Ludo turn order, dice outcomes, token entry, legal movement, safe squares, captures, home path, finishing and win conditions only when Ludo is supported). Mark every such rule ASSUMED_BASELINE, cite the public rule convention or state that variants differ, and never present it as the target game's recovered logic.")
            appendLine("For each inferred subsystem, produce a FITMENT_ANALYSIS: list the target-specific evidence clues, candidate rule/module, where it would fit in the architecture or state machine, alternative explanations, confidence, and the exact observation or authorized source needed to verify it. Distinguish BASELINE_PUBLIC_RULE, APK_OBSERVED, USER_OBSERVED, INFERRED_TARGET_BEHAVIOR and ORIGINAL_DESIGN_CHOICE.")
            appendLine("If evidence conflicts with common genre rules, prioritize the target-specific evidence and preserve the conflict. Do not silently fill missing values such as dice probabilities, matchmaking policy, bot difficulty, economy rates, server validation, anti-cheat, rewards or monetization. Provide a configurable clean-room implementation proposal for these gaps, with explicit assumptions and tests.")
            appendLine("Build a subsystem completeness matrix that scores coverage by evidence availability and verification state, not by unsupported percentages of original source recovery. Report what was inspected, what was parsed, what was inferred, what was not accessible, and what remains to be tested. A 99% product-quality target is an engineering goal, not a claim that 99% of the original game internals were recovered.")
            appendLine("For puzzle games inspect grid/board topology, pieces, legal moves, objectives, hints, undo, difficulty, level generation and solvability. For strategy games inspect resources, units, turns/action points, map control, combat resolution and AI decisions. For board/card games inspect board/deck state, legal actions, turn order, randomness, scoring and tie resolution.")
            appendLine("Review game_mechanics_evidence as explicit user-supplied trigger/condition/effect records. Do not infer rules from one example; preserve exceptions, random outcomes, tie-breaks, contradictory observations and UNKNOWN gaps. User-reported mechanics are not independently verified.")
            appendLine("Review game_progression_evidence as user-supplied observations only. Preserve level gates, resource/currency changes, reward and cost observations, unlocks, inventory, resets, caps and unknown rates. Do not infer reward probabilities, economy balance, real-money prices or universal progression rules. Entries are not independently verified.")
            appendLine("For racing games inspect vehicles, handling/physics clues, tracks, checkpoints, race modes and upgrades. For sports games inspect teams, match rules, scoring, timing, tactics, tournaments and synchronization. For simulation games inspect world entities, simulation time, resource/production chains, NPC behavior, persistence and emergent interactions.")
            appendLine("For RPG games inspect character attributes, skills, quests, dialogue branches, combat, inventory, crafting, progression and world zones. For arcade games inspect the core loop, timing, controls, hazards, spawn pacing, score/combo, lives and restart behavior. For every genre also examine screens, state transitions, save data, monetization, accessibility, offline behavior and failure recovery.")
            appendLine("Build a technical reconstruction matrix for every expected subsystem: current evidence, exact source/locator, evidence status, confidence, contradictions, missing information and the next best authorized collection method. An empty area is UNKNOWN, not proof the feature does not exist.")
            appendLine("Treat every imported JADX, Apktool, MobSF, Ghidra, IDA, Frida or Objection report as EXTERNAL_UNVERIFIED unless independently corroborated. File hashes prove byte identity only, not report authenticity or claim accuracy. Preserve tool name, file name, SHA-256, parse status and warnings.")
            appendLine("Use evidence paths and ledger IDs when explaining architecture or behavior. Preserve contradictions and alternative explanations. Never invent unseen source, private server behavior, APIs, credentials, exact game rules or test results.")
            appendLine("Review server_intelligence separately: endpoint/domain strings and provider/game-backend indicators are passive APK clues, not proof of live or publisher-owned services. Do not infer API behavior from a path alone. DNS, TLS, live headers, request/response schemas and runtime traffic are NOT COLLECTED unless a separate authorized evidence set explicitly supplies them. Never expose credentials; preserve redaction and source locators.")
            appendLine("Review authorized_server_evidence as user-supplied material only. Preserve authorization status, source filename, import timestamp, byte count, SHA-256, parse status, redacted preview and APK-host overlap/mismatch lists. A user checkbox is an assertion, not independent proof of permission. Malformed JSON stays unparsed. Host matches are string correlations only; never claim DNS/TLS/API facts are independently verified or that an endpoint was contacted.")
            appendLine("Asset presence inside an APK does not establish reuse rights. Mark an asset reusable only when its licence/provenance is independently verified as permitting the intended use; otherwise keep it UNVERIFIED and quarantined.")
            appendLine("The goal is maximum evidence-backed understanding and an original implementation specification—not recovery of proprietary source code, bypassing protections, or copying protected assets/branding. Where behavior is unknown, request authorized observations or choose a clearly labeled original design assumption.")
            appendLine("A valid dossier or hash proves file integrity only; it does not prove factual accuracy, source authenticity, completeness, or that the target game is fully understood.")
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
            status = "READY — one file contains the full technical report and structured evidence JSON."
        )
    }

    private fun failure(message: String) = ChatGptDossierResult(
        ready = false, content = "", appName = "", packageName = "",
        evidenceJsonSha256 = "", reportSha256 = "", byteCount = 0, status = message
    )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
