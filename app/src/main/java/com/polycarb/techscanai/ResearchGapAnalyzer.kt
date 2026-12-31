package com.polycarb.techscanai

/**
 * Finds missing or weakly supported expected research areas from a supplied evidence ledger.
 * It never treats absence from the ledger as proof that a feature or component is absent.
 */
object ResearchGapAnalyzer {
    const val MAX_EXPECTED_AREAS = 100
    private val defaults = listOf(
        "App identity", "Requested permissions", "APK assets and resources",
        "Binary XML and resource table", "DEX and native code clues",
        "Authorized source project", "Dependencies and licences",
        "Architecture and module relationships", "Screens and user workflows",
        "Runtime behaviour", "Network and server-side behaviour",
        "Asset reuse rights", "Security and privacy", "Compatibility and performance",
        "Manual observations and screenshot evidence"
    )

    fun buildReport(entries: List<EvidenceLedgerEntry>, expectedAreas: List<String> = defaults): String {
        val boundedAreas = expectedAreas.filter { it.isNotBlank() }.distinct().take(MAX_EXPECTED_AREAS)
        val boundedEntries = entries.take(EvidenceLedgerBuilder.MAX_ENTRIES)
        val gaps = boundedAreas.map { area ->
            val matching = boundedEntries.filter { it.category.contains(area, ignoreCase = true) || area.contains(it.category, ignoreCase = true) }
            val verified = matching.count { it.label == "VERIFIED" }
            val probable = matching.count { it.label == "PROBABLE" }
            val unknown = matching.count { it.label == "UNKNOWN" || it.label == "ASSUMED" }
            val status = when {
                verified > 0 -> "EVIDENCE_RECORDED"
                probable > 0 -> "NEEDS_VERIFICATION"
                else -> "UNKNOWN_GAP"
            }
            Triple(area, status, "records=" + matching.size + ", verified=" + verified + ", probable=" + probable + ", unknown/assumed=" + unknown)
        }
        val unknown = gaps.count { it.second == "UNKNOWN_GAP" }
        val verify = gaps.count { it.second == "NEEDS_VERIFICATION" }
        return buildString {
            appendLine("TECHSCAN AI — RESEARCH EVIDENCE GAP ANALYSIS")
            appendLine("Ledger entries considered: " + boundedEntries.size)
            appendLine("Expected areas considered: " + boundedAreas.size)
            appendLine("Unknown gaps: " + unknown)
            appendLine("Areas needing verification: " + verify)
            appendLine()
            appendLine("[PRIORITIZED EVIDENCE COVERAGE REVIEW]")
            gaps.forEachIndexed { index, item ->
                appendLine((index + 1) + ". [" + item.second + "] " + item.first)
                appendLine("   " + item.third)
                when (item.second) {
                    "UNKNOWN_GAP" -> appendLine("   Next step: collect an authorized source or direct observation; do not infer absence.")
                    "NEEDS_VERIFICATION" -> appendLine("   Next step: corroborate the heuristic/indirect evidence with an authoritative source or observation.")
                    else -> appendLine("   Next step: inspect provenance and check whether evidence supports the intended conclusion.")
                }
            }
            appendLine()
            appendLine("[LIMITATIONS]")
            appendLine("This is a category-presence heuristic over supplied ledger records, not a completeness score or proof of missing functionality.")
            appendLine("A category match does not prove evidence sufficiency, accuracy or independence. Review each record's provenance and limitations.")
            appendLine("No ledger entry means UNKNOWN, not absent. No external research or network calls are performed.")
        }
    }
}
