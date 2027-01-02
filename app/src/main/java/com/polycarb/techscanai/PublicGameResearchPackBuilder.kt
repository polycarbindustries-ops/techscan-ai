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
            "\"$safeName\" known issues compatibility release notes",
            "\"$safeName\" game engine Unity Unreal developer technical",
            "\"$safeName\" official community announcement event feature",
            "\"$safeName\" public GitHub SDK package changelog",
            "\"$safeName\" historical version update gameplay changes",
            "\"$safeName\" accessibility support language devices"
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

RESEARCH QUALITY PROTOCOL:
- Resolve identity before researching: exact package name, developer/publisher, store listing, current version, platform and regional variants. Treat same-name games as separate candidates until package/publisher identity matches.
- Source order: official publisher/developer pages and support docs; official app-store listing and release notes; official public repositories/SDK documentation; platform/vendor documentation; then independent reporting and community discussions as discovery leads. Never treat a search snippet or AI summary as a verified source.
- For important or disputed claims, seek two genuinely independent source types. Copies of one press release, mirrors, affiliate pages and reposts are not independent corroboration.
- Check relevant historical versions and update dates. Record exact page URLs, page titles, publisher, publication/update date, access date, and the exact claim supported. If a page cannot be opened, label it SEARCH_RESULT_ONLY or NO_ACCESS.
- Use archives or historical snapshots only when relevant; distinguish archive capture time from original publication time. Do not claim a source was searched unless the search was actually executed.
- For code/tool discovery, prefer official repositories and documentation. Check licence, supported formats, last release/activity, platform requirements, privacy/cloud-upload defaults and whether paid keys are required before recommending any tool. Do not run downloaded target code or unknown scripts.
- Separate public product descriptions from implementation facts. Public marketing pages cannot establish hidden algorithms, server internals, anti-cheat design, exact random odds or private API behavior.
- Build a source register, claim-to-source map, contradiction register, version timeline and a gap list. Mark NOT_FOUND only for a defined search that was actually run; otherwise use NOT_CHECKED or NO_ACCESS.
- Keep the research free-only where possible. Do not assume paid APIs, subscriptions, cloud credits or private accounts are available.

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
8. A source register with source class, publisher, exact URL, dates, access result and supported claims.
9. A version timeline, contradiction register and explicit NOT_CHECKED / NO_ACCESS / NOT_FOUND coverage matrix.
10. A prioritized next-step plan that uses only safe, authorized and free methods unless the user separately approves otherwise.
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
            .put("schema_version", "1.1")
            .put("app_name", safeName)
            .put("package_name", safePackage)
            .put("primary_category_candidate", primaryCategory)
            .put("secondary_category_candidates", JSONArray(secondaryCategories))
            .put("app_fetched_public_web", false)
            .put("research_queries", queryJson)
            .put("research_quality_protocol", JSONArray(listOf(
                "Resolve exact package and publisher identity before matching same-name games.",
                "Prefer official primary sources; use independent sources for corroboration.",
                "Record exact URLs, titles, publishers, publication/update dates and access dates.",
                "Do not claim searches or checks that were not actually executed.",
                "Distinguish NOT_FOUND, NOT_CHECKED, NO_ACCESS and SEARCH_RESULT_ONLY.",
                "Do not infer private server internals or runtime behavior from public marketing text.",
                "Check tool licences, maintenance, privacy, supported formats and free/paid requirements."
            )))
            .put("prompt_count", plan.prompts.size)
            .put("prompt_ids", JSONArray(plan.prompts.map { it.id }))
            .put("all_initial_status", "UNKNOWN")
            .put("chatgpt_web_research_prompt", prompt)
            .put("execution_policy", plan.executionPolicy)
        return PublicGameResearchPack(report, json, prompt)
    }
}
