package com.polycarb.techscanai

import org.json.JSONObject

/**
 * Builds a research-first handoff prompt for ChatGPT from the evidence TechScan collected.
 * It does not make network calls, infer missing facts, or perform analysis itself.
 */
object DeepResearchPromptBuilder {
    fun build(report: String, evidenceJson: String, observations: String, notes: String): String {
        val root = try { JSONObject(evidenceJson) } catch (_: Exception) { JSONObject() }
        val app = root.optJSONObject("app") ?: JSONObject()
        val profile = root.optJSONObject("universal_app_profile") ?: JSONObject()
        val gameplay = root.optJSONObject("gameplay_evidence_analysis") ?: JSONObject()
        val profileAreas = profile.optJSONArray("expected_research_areas")
        val gameplayAreas = gameplay.optJSONArray("areas")
        val inventory = listOf(
            "App identity and requested permissions",
            "APK file inventory and SDK/engine fingerprints",
            "Package metadata, components and signing indicators",
            "Readable APK assets and text resources",
            "DEX/native inventories and bounded code-string clues",
            "DEX class/method and Smali-like structural listings",
            "Decoded Android binary XML and resources.arsc samples",
            "Evidence coverage, collection methods and limitations",
            "Authorized source-project analysis, dependency manifests and cross-references (if supplied)",
            "Sensitive-data review findings (heuristic only)",
            "Evidence ledger with source, locator, method, timestamp, label, confidence and limitations (if exported)",
            "Source architecture map and probable layer groupings (if exported)",
            "Research gap analysis and contradiction candidates (if exported)",
            "Source-free clean-room brief and independent observations (if exported)",
            "Smart Asset Stock ZIP manifest with VERIFIED_REUSE_SAFE and UNVERIFIED quarantine counts (if supplied)",
            "Manual observations, user notes and reviewed screenshot metadata (if supplied)",
            "Universal app/game profile, genre candidate, confidence and expected research areas (if supplied)",
            "Genre-aware gameplay evidence matrix, observation counts and UNKNOWN gaps (if supplied)"
        )
        return buildString {
            appendLine("TECHSCAN AI — DEEP RESEARCH / MINI-FORENSIC HANDOFF")
            appendLine("Mission: turn the supplied evidence into the most detailed, source-backed technical research dossier possible.")
            appendLine("Target app: ${app.optString("name", "UNKNOWN")} | package: ${app.optString("package", "UNKNOWN")} | version: ${app.optString("version", "UNKNOWN")}")
            appendLine("Category candidate: ${profile.optString("primary_category", "UNKNOWN")} | confidence: ${profile.optString("classification_confidence", "UNKNOWN")} | runtime verified: ${profile.optBoolean("runtime_category_verified", false)}")
            appendLine()
            appendLine("[APP / GAME RESEARCH MATRIX]")
            if (profileAreas == null || profileAreas.length() == 0) {
                appendLine("UNKNOWN — no universal app/game research matrix was included in the evidence JSON.")
            } else {
                for (index in 0 until profileAreas.length()) {
                    appendLine("${index + 1}. ${profileAreas.optString(index)}")
                }
            }
            appendLine()
            appendLine("[STRUCTURED GAMEPLAY EVIDENCE MATRIX]")
            appendLine("Game category candidate: ${gameplay.optString("game_category", profile.optString("primary_category", "UNKNOWN"))}")
            appendLine("Gameplay matrix schema: ${gameplay.optString("schema_version", "UNKNOWN")}")
            if (gameplayAreas == null || gameplayAreas.length() == 0) {
                appendLine("UNKNOWN — no structured gameplay area matrix was included. Do not invent observed mechanics.")
            } else {
                for (index in 0 until gameplayAreas.length()) {
                    val area = gameplayAreas.optJSONObject(index) ?: JSONObject()
                    appendLine("- ${area.optString("area", "UNKNOWN")}: ${area.optString("status", "UNKNOWN_GAP")} (${area.optInt("observation_count", 0)} observations; independently verified=${area.optBoolean("independently_verified", false)})")
                }
            }
            appendLine("Genre classification is a heuristic candidate only. Do not infer that a mechanic exists or works merely because it appears in a genre research matrix.")
            appendLine()
            appendLine("FIRST: confirm exactly which attached files you can access and read. If the report, JSON, ZIP, screenshot or any appendix is absent/unreadable, list it as MISSING; never pretend to have inspected it.")
            appendLine("Treat TechScan data as evidence, not as a complete forensic image or a guarantee of truth. Do not claim full source recovery, complete runtime visibility or server-side access.")
            appendLine()
            appendLine("[EXPECTED EVIDENCE AREAS]")
            inventory.forEachIndexed { index, item -> appendLine("${index + 1}. $item") }
            appendLine()
            appendLine("[RESEARCH METHOD]")
            appendLine("1. Build an evidence catalogue. For each material claim, give evidence ID, VERIFIED/PROBABLE/UNKNOWN/ASSUMED status, exact file/APK path and line/entry where available, collection method, timestamp if available, and confidence with rationale.")
            appendLine("2. Separate direct observations, static indicators, user statements, external public sources and AI hypotheses. Never merge them into one fact.")
            appendLine("3. Reconstruct the app's purpose, architecture, modules, screens, user journeys, state transitions, data models, assets, dependencies, platform integrations, permissions, monetization clues, network indicators and operational constraints only to the extent supported.")
            appendLine("4. Identify every small detail that may matter: naming clues, resource keys, layouts, navigation, configuration, strings, file formats, dependency declarations, error messages, accessibility/localization clues, build metadata and version compatibility.")
            appendLine("5. Research missing context using lawful public sources where browsing is available: official documentation, publisher pages, public repositories, release notes, standards and reputable technical references. Cite exact URLs, publication/update dates and access dates. Label external evidence separately from the supplied app evidence.")
            appendLine("6. Compare sources and versions. Record contradictions, stale sources, ambiguous matches and confidence changes. Do not infer private APIs, credentials, hidden endpoints or server behaviour.")
            appendLine("7. For assets, do not assume that inclusion in an APK grants reuse rights. Mark licence/ownership UNKNOWN unless independently verified. Only independently verified Public Domain/CC0 material can enter a reuse-safe list.")
            appendLine("8. Suggest additional safe, authorized observations or tests that would close the highest-value evidence gaps. Do not bypass authentication, DRM, access controls, private storage or rate limits; do not execute imported code.")
            appendLine()
            appendLine("[REQUIRED DELIVERABLES]")
            appendLine("A. Executive summary with scope and confidence.")
            appendLine("B. Detailed technical dossier, module by module.")
            appendLine("C. Evidence ledger with provenance and confidence.")
            appendLine("D. Architecture map and component/dependency relationship map; clearly mark inferred links.")
            appendLine("E. Screen/feature/workflow matrix with supported, probable and unknown details.")
            appendLine("F. Asset catalogue and rights-verification status.")
            appendLine("G. Security/privacy/reliability/compatibility review findings, clearly separating indicators from confirmed vulnerabilities.")
            appendLine("H. External research bibliography with exact citations and dates.")
            appendLine("I. Contradictions, missing evidence and prioritized research questions.")
            appendLine("J. Safe next-step test plan and a clean-room functional specification based only on approved observations/public requirements.")
            appendLine("K. Research-gap priority list and contradiction review, preserving conflicting records without silently choosing a winner.")
            appendLine()
            appendLine("[IMPORTANT WORKFLOW]")
            appendLine("Research first. Do not start coding, cloning or reconstruction in this pass. Finish the dossier, list assumptions separately, and wait for the user's next instruction before implementation.")
            appendLine("Use Hindi/Hinglish explanations where helpful; preserve exact technical identifiers. Be exhaustive but never invent details.")
            appendLine()
            appendLine("[MANUAL OBSERVATIONS]")
            appendLine(observations.ifBlank { "UNKNOWN — no manual observations supplied." })
            appendLine()
            appendLine("[USER NOTES]")
            appendLine(notes.ifBlank { "None supplied." })
            appendLine()
            appendLine("[TECHSCAN REPORT ATTACHMENT]")
            appendLine("UPLOAD FORMAT: this prompt and the generated reports are plain UTF-8 .txt files and can be uploaded directly to ChatGPT.")
            appendLine("Attach this TechScanAI-Deep-Research-Prompt.txt together with FINAL_CHATGPT_REPORT.txt and TechScanAI-evidence-bundle.zip. Attach evidence.json or evidence.csv separately if needed.")
            appendLine("If separately exported, also attach the evidence ledger, source architecture map, research-gap report, contradiction report, clean-room brief and Smart Asset Stock ZIP when relevant.")
            appendLine("Confirm each attachment is actually accessible before analyzing it. Never assume that a ZIP or screenshot was read if it is unavailable.")
            appendLine("The report has ${report.length} characters; it is not embedded in this prompt to avoid duplicate oversized exports.")
            appendLine()
            appendLine("[EVIDENCE JSON STATUS]")
            appendLine("JSON parseable by prompt builder: ${root.length() > 0}")
            appendLine("Schema version: ${root.optString("schema_version", "UNKNOWN")}")
            appendLine("Collection timestamp: ${root.optString("collected_at_utc", "UNKNOWN")}")
            appendLine("Do not interpret the prompt-builder's successful JSON parse as factual validation.")
        }
    }
}
