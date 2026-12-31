package com.polycarb.techscanai

import java.security.MessageDigest

/** Produces an explicit evidence ledger; it never upgrades heuristic findings to verified facts. */
object SourceEvidenceLedger {
    fun buildReport(files: List<SourceInput>, skipped: Int, inputName: String): String {
        val totalBytes = files.sumOf { it.text.toByteArray(Charsets.UTF_8).size.toLong() }
        val hashes = files.take(500).map { file ->
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(file.text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            "${file.path} | SHA256=$digest"
        }
        return buildString {
            appendLine("[SOURCE EVIDENCE LEDGER]")
            appendLine("Input label: $inputName")
            appendLine("VERIFIED — user-supplied readable files enumerated: ${files.size}")
            appendLine("VERIFIED — readable source text bytes: $totalBytes")
            appendLine("VERIFIED — skipped, unsupported or excluded entries reported by importer: $skipped")
            appendLine("VERIFIED — SHA-256 fingerprints below identify the imported text snapshots, not the original project files.")
            hashes.forEach { appendLine(it) }
            if (files.size > 500) appendLine("Additional file fingerprints omitted by ledger display limit: ${files.size - 500}")
            appendLine("PROBABLE — declaration, import, dependency and review indicators are pattern-based interpretations.")
            appendLine("UNKNOWN — whether supplied files are complete, current, buildable, or identical to the installed application.")
            appendLine("UNKNOWN — server-side code, remote services, runtime-only behavior, dynamically loaded modules and unprovided assets.")
            appendLine("UNKNOWN — dependencies resolved transitively or fetched outside the supplied manifests.")
            appendLine("Coverage rule: file counts and hashes measure observed evidence only; they are not a percentage of the application's code understood.")
        }
    }
}
