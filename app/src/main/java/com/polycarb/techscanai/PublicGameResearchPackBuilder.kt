package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class PublicGameResearchPack(
    val report: String,
    val json: JSONObject,
    val chatGptPrompt: String
)

/**
 * Creates game-specific public-web research queries and a ChatGPT handoff.
 * This is deliberately a prompt/query generator: it does not claim that this
 * offline-first Android app has fetched or verified web pages.
 */
object PublicGameResearchPackBuilder {
    fun build(
        appName: String,
        packageName: String,
        primaryCategory: String,
        secondaryCategories: List<String>,
        plan: GameResearchPlan
    ): PublicGameResearchPack {
        val safeName = appName.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(120)
        val safePackage = packageName.take(180)
        val queries = listOf(
            "\"$safeName\" Android game official website developer",
            "\"$safeName\" \"$safePackage\" Google Play listing",
            "\"$safeName\" official help support FAQ game modes rules",
            "\"$safeName\" official update notes changelog version history",
            "\"$safeName\" official privacy policy data safety permissions",
            "\"$safeName\" gameplay modes mechanics rules guide official",
            "\"$safeName\" multiplayer matchmaking offline mode official",
            "\"$safeName\" levels progression rewards items official",
            "\"$safeName\" accessibility language supported devices official",
            "\"$safeName\" developer interview technical postmortem game engine",
            "\"$safeName\" public SDK integration developer documentation",
            "\"$safeName\" known issues compatibility release notes"
        )
        val queryJson = JSONArray(queries.map { q ->
            JSONObject().put("query", q).put("status", "NOT_FETCHED_BY_APP")
                .put("required_output", "URL, page title, publisher, publication/update date, accessed date, short supported finding")
        })
        val promptRows = plan.prompts.mapIndexed { index, p ->
            "${index + 1}. [${p.id}] ${p.domain} (priority ${p.priority})\n" +
                "   Research task: ${p.instruction}\n" +
                "   Evidence needed: ${p.evidenceNeeded}\n" +
                "   Methods: ${p.methods.joinToString(", ")}\n" +
                "   Initial status: UNKNOWN"
        }.joinToString("\n")
        val prompt = """
SELECTED GAME PUBLIC-WEB RESEARCH + EVIDENCE GAP CLOSURE

Game/app: $safeName
Package: $safePackage
Heuristic primary category: $primaryCategory
Secondary category candidates: ${secondaryCategories.joinToString().ifBlank { "NONE" }}

You must perform fresh public-web research now; do not assume this Android app already fetched the web. Search official developer/game pages, official store listing, official help/rules, release notes, privacy/data-safety disclosures, official community announcements and reputable technical documentation. Prefer primary sources. Record exact URLs, page titles, publishers, publication/update dates and access date. Cite every externally derived claim. Distinguish official claims, independent reporting, user/community reports and model inference. Search current version as well as relevant historical changes. Do not use private endpoints, authentication bypass, credential discovery, scraping behind access controls or instructions for unauthorized access.

Search queries to execute:
${queries.mapIndexed { i, q -> "${i + 1}. $q" }.joinToString("\n")}

For every research prompt below:
- Search public sources where useful; otherwise state why public information is unavailable.
- Compare findings with this report's APK/static evidence and user-provided gameplay evidence.
- Record status as VERIFIED, PROBABLE, UNKNOWN, ASSUMED, NOT_APPLICABLE or EXTERNAL_UNVERIFIED.
- Attach URL/source, exact claim supported, date, confidence, contradictions and next safe evidence-collection step.
- Do not mark a prompt complete just because it was searched.
- Do not infer private server implementation, hidden algorithms, source code, random odds or runtime behavior from marketing copy or keyword strings.
- Where external facts are unavailable, output a tailored follow-up ChatGPT prompt that can use gameplay videos, screenshots, authorized logs or user-owned source.
- Do not reproduce proprietary source/assets or claim that public research reconstructs the original implementation. Create an original specification only.

GENRE-ADAPTIVE RESEARCH TASKS:
$promptRows

FINAL OUTPUT:
1. Source-backed public research findings with citations and dates.
2. Updated app-specific feature/mechanics/architecture matrix.
3. Old-vs-current version changes and what remains uncertain.
4. Evidence gap list with ready-to-run prompts for each gap.
5. Contradiction register and confidence assessment.
6. Original implementation specification, explicitly separating verified facts from assumptions.
7. A refreshed machine-readable JSON evidence update.
""".trimIndent()
        val report = buildString {
            appendLine("TECHSCAN AI — PUBLIC WEB RESEARCH HANDOFF")
            appendLine("Selected app: $safeName ($safePackage)")
            appendLine("Primary category candidate: $primaryCategory")
            appendLine("Secondary candidates: ${secondaryCategories.joinToString().ifBlank { "NONE" }}")
            appendLine("App network research status: NOT PERFORMED — offline-first scanner does not fetch public web pages.")
            appendLine("The queries below are pre-generated for ChatGPT/public-browser execution; they are not findings.")
            appendLine()
            appendLine("[PUBLIC RESEARCH QUERIES — NOT YET EXECUTED]")
            queries.forEachIndexed { i, q -> appendLine("${i + 1}. $q") }
            appendLine()
            appendLine("[GENRE-ADAPTIVE PROMPT STATUS]")
            appendLine("Total prompts: ${plan.prompts.size}; all start UNKNOWN until source-backed evidence is attached.")
            plan.prompts.forEach { p ->
                appendLine("- ${p.id} | ${p.domain} | UNKNOWN | ${p.instruction}")
                appendLine("  Evidence: ${p.evidenceNeeded}; methods: ${p.methods.joinToString(", ")}")
            }
            appendLine()
            appendLine("[EXECUTION POLICY]")
            appendLine(plan.executionPolicy)
            appendLine()
            appendLine("[CHATGPT WEB RESEARCH PROMPT]")
            appendLine(prompt)
        }
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("app_name", safeName)
            .put("package_name", safePackage)
            .put("primary_category_candidate", primaryCategory)
            .put("secondary_category_candidates", JSONArray(secondaryCategories))
            .put("app_fetched_public_web", false)
            .put("research_queries", queryJson)
            .put("prompt_count", plan.prompts.size)
            .put("prompt_ids", JSONArray(plan.prompts.map { it.id }))
            .put("all_initial_status", "UNKNOWN")
            .put("chatgpt_web_research_prompt", prompt)
            .put("execution_policy", plan.executionPolicy)
        return PublicGameResearchPack(report, json, prompt)
    }
}
