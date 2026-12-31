package com.polycarb.techscanai

/**
 * Finds narrow contradiction candidates only when records share category and locator.
 * It never resolves a conflict; humans must inspect original evidence and timestamps.
 */
object EvidenceContradictionAnalyzer {
    const val MAX_FINDINGS = 100
    private data class PolarityRule(val positive: String, val negative: String)
    private val rules = listOf(
        PolarityRule("present", "absent"), PolarityRule("enabled", "disabled"),
        PolarityRule("granted", "denied"), PolarityRule("requested", "not requested"),
        PolarityRule("supported", "unsupported"), PolarityRule("true", "false"),
        PolarityRule("allowed", "blocked"), PolarityRule("included", "excluded"),
        PolarityRule("available", "unavailable"), PolarityRule("active", "inactive")
    )

    fun buildReport(entries: List<EvidenceLedgerEntry>): String {
        val bounded = entries.take(EvidenceLedgerBuilder.MAX_ENTRIES)
        val groups = bounded.filter { it.category.isNotBlank() && it.locator.isNotBlank() }
            .groupBy { it.category.trim().lowercase() + "|" + it.locator.trim().lowercase() }
        val candidates = mutableListOf<String>()
        groups.values.forEach groupLoop@ { group ->
            if (candidates.size >= MAX_FINDINGS) return@groupLoop
            val records = group.take(100)
            rules.forEach ruleLoop@ { rule ->
                if (candidates.size >= MAX_FINDINGS) return@ruleLoop
                val positive = records.filter { hasPolarity(it.claim, rule.positive, rule.negative) == 1 }
                val negative = records.filter { hasPolarity(it.claim, rule.positive, rule.negative) == -1 }
                if (positive.isNotEmpty() && negative.isNotEmpty()) {
                    candidates.add(
                        "Category/locator: " + records.first().category + " | " + records.first().locator +
                            "\n  Positive record(s): " + positive.take(3).joinToString("; ") { it.id + " [" + it.label + "] " + it.claim.take(180) } +
                            "\n  Opposing record(s): " + negative.take(3).joinToString("; ") { it.id + " [" + it.label + "] " + it.claim.take(180) } +
                            "\n  Opposed terms: " + rule.positive + " vs " + rule.negative
                    )
                }
            }
        }
        return buildString {
            appendLine("TECHSCAN AI — EVIDENCE CONTRADICTION REVIEW")
            appendLine("Ledger records considered: " + bounded.size)
            appendLine("Same-category/locator groups: " + groups.size)
            appendLine("Contradiction candidates: " + candidates.size)
            appendLine()
            appendLine("[POTENTIAL CONFLICTS — PROBABLE, NOT RESOLVED]")
            if (candidates.isEmpty()) appendLine("No supported opposite-term pattern was found. This does not prove that evidence is consistent.")
            else candidates.forEachIndexed { index, item -> appendLine((index + 1).toString() + ". " + item) }
            appendLine()
            appendLine("[REVIEW REQUIRED]")
            appendLine("A candidate is raised only when records share a normalized category and locator and contain a supported opposing-term pair.")
            appendLine("Check source authenticity, collection time, version, method and context. Newer evidence does not automatically override older evidence.")
            appendLine("This detector is heuristic, may miss paraphrases/negation and may produce false positives. It does not decide which claim is true.")
        }
    }

    private fun hasPolarity(claim: String, positive: String, negative: String): Int {
        val text = claim.lowercase()
        val negativeMatch = when (negative) {
            "not requested" -> Regex("\\bnot\\s+requested\\b").containsMatchIn(text)
            else -> Regex("\\b" + Regex.escape(negative) + "\\b").containsMatchIn(text)
        }
        if (negativeMatch) return -1
        val positiveMatch = Regex("\\b" + Regex.escape(positive) + "\\b").containsMatchIn(text)
        return if (positiveMatch) 1 else 0
    }
}
