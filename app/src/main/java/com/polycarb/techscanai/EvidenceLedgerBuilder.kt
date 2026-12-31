package com.polycarb.techscanai

data class EvidenceLedgerEntry(
    val id: String, val category: String, val claim: String, val label: String,
    val source: String, val locator: String, val method: String, val collectedAt: String,
    val confidence: String, val limitations: String = ""
)
data class EvidenceLedgerResult(
    val entries: List<EvidenceLedgerEntry>, val omittedCount: Int,
    val markdown: String, val json: String
)
object EvidenceLedgerBuilder {
    const val MAX_ENTRIES = 5_000
    private const val MAX_FIELD_LENGTH = 1_000
    private val labels = setOf("VERIFIED", "PROBABLE", "UNKNOWN", "NOT_APPLICABLE", "ASSUMED")
    private val confidenceValues = setOf("HIGH", "MEDIUM", "LOW", "NOT_RATED")

    fun build(input: List<EvidenceLedgerEntry>): EvidenceLedgerResult {
        val entries = input.take(MAX_ENTRIES).mapIndexed { index, item ->
            item.copy(
                id = clean(item.id).ifBlank { "EVD-" + (index + 1) },
                category = clean(item.category).ifBlank { "Uncategorized" },
                claim = clean(item.claim).ifBlank { "No claim supplied" },
                label = item.label.trim().uppercase().takeIf { it in labels } ?: "UNKNOWN",
                source = clean(item.source).ifBlank { "Not supplied" },
                locator = clean(item.locator).ifBlank { "Not supplied" },
                method = clean(item.method).ifBlank { "Not supplied" },
                collectedAt = clean(item.collectedAt).ifBlank { "Not supplied" },
                confidence = item.confidence.trim().uppercase().takeIf { it in confidenceValues } ?: "NOT_RATED",
                limitations = clean(item.limitations)
            )
        }
        val omitted = (input.size - entries.size).coerceAtLeast(0)
        val markdown = buildString {
            appendLine("# TECHSCAN AI — EVIDENCE LEDGER")
            appendLine()
            appendLine("Entries recorded: " + entries.size)
            appendLine("Entries omitted by safety bound: " + omitted)
            appendLine("This ledger organizes supplied evidence; it does not independently verify the underlying claim.")
            appendLine()
            entries.forEach { e ->
                appendLine("## " + e.id + " — " + e.category)
                appendLine("- Label: " + e.label)
                appendLine("- Claim / observation: " + e.claim)
                appendLine("- Source: " + e.source)
                appendLine("- Locator: " + e.locator)
                appendLine("- Collection method: " + e.method)
                appendLine("- Collected at: " + e.collectedAt)
                appendLine("- Confidence: " + e.confidence)
                if (e.limitations.isNotBlank()) appendLine("- Limitations: " + e.limitations)
                appendLine()
            }
            appendLine("## Interpretation rules")
            appendLine("- VERIFIED means the stated file, metadata field, or observation was directly recorded; it does not automatically prove broader conclusions.")
            appendLine("- PROBABLE means a heuristic or indirect inference.")
            appendLine("- UNKNOWN means the evidence does not establish the point.")
            appendLine("- ASSUMED means an explicit working assumption, not a fact.")
        }
        val json = buildString {
            appendLine("{")
            appendLine("  \"schema_version\": \"1.0\",")
            appendLine("  \"entry_count\": " + entries.size + ",")
            appendLine("  \"omitted_count\": " + omitted + ",")
            appendLine("  \"entries\": [")
            entries.forEachIndexed { index, e ->
                appendLine("    {")
                appendLine("      \"id\": " + quote(e.id) + ",")
                appendLine("      \"category\": " + quote(e.category) + ",")
                appendLine("      \"claim\": " + quote(e.claim) + ",")
                appendLine("      \"label\": " + quote(e.label) + ",")
                appendLine("      \"source\": " + quote(e.source) + ",")
                appendLine("      \"locator\": " + quote(e.locator) + ",")
                appendLine("      \"method\": " + quote(e.method) + ",")
                appendLine("      \"collected_at\": " + quote(e.collectedAt) + ",")
                appendLine("      \"confidence\": " + quote(e.confidence) + ",")
                appendLine("      \"limitations\": " + quote(e.limitations))
                append("    }")
                if (index != entries.lastIndex) append(",")
                appendLine()
            }
            appendLine("  ]")
            appendLine("}")
        }
        return EvidenceLedgerResult(entries, omitted, markdown, json)
    }
    private fun clean(value: String): String =
        value.replace(Regex("[\\r\\n\\t]+"), " ").replace(Regex("\\s{2,}"), " ").take(MAX_FIELD_LENGTH)
    private fun quote(value: String): String {
        val escaped = value.replace("\\\\", "\\\\\\\\").replace("\"", "\\\\"")
            .replace("\n", "\\\\n").replace("\r", "\\\\r").replace("\t", "\\\\t")
        return "\"$escaped\""
    }
}
