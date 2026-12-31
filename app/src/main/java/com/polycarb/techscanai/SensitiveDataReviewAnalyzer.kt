package com.polycarb.techscanai

/**
 * Detects likely sensitive values without copying matched values into the report.
 * Results are heuristic review prompts, not proof that a secret is valid.
 */
object SensitiveDataReviewAnalyzer {
    private const val MAX_FILES = 500
    private const val MAX_LINES_PER_FILE = 5000
    private const val MAX_FINDINGS = 300

    fun buildReport(files: List<SourceInput>): String {
        val findings = mutableListOf<String>()
        var scanned = 0
        val credential = Regex("""(?i)\\b(api[_-]?key|client[_-]?secret|secret|password|passwd|access[_-]?token|refresh[_-]?token)\\s*[:=]\\s*(['"])[^'"]{6,}\\2""")
        val bearer = Regex("""(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]{12,}""")
        val privateKey = Regex("""-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----""")
        files.take(MAX_FILES).forEach { file ->
            file.text.lineSequence().take(MAX_LINES_PER_FILE).forEachIndexed { index, line ->
                scanned++
                val category = when {
                    privateKey.containsMatchIn(line) -> "Private-key block marker"
                    bearer.containsMatchIn(line) -> "Bearer token-like value"
                    credential.containsMatchIn(line) -> "Credential-like assignment"
                    else -> null
                }
                if (category != null && findings.size < MAX_FINDINGS) {
                    findings.add("${category} — ${file.path}:${index + 1}; matched value withheld")
                }
            }
        }
        return buildString {
            appendLine("[SENSITIVE DATA REVIEW — PROBABLE]")
            appendLine("Files scanned: ${minOf(files.size, MAX_FILES)}")
            appendLine("Lines scanned: $scanned")
            appendLine("Potential indicators: ${findings.size}" + if (findings.size == MAX_FINDINGS) " (report cap reached)" else "")
            if (findings.isEmpty()) appendLine("No supported sensitive-value pattern matched. This does not prove that no secrets exist.")
            findings.forEachIndexed { i, value -> appendLine("${i + 1}. $value") }
            appendLine("Matched values are never included. Review surrounding source locally before sharing.")
            appendLine("Limitations: heuristic patterns can miss secrets, flag placeholders, or fail on encoded/obfuscated values. No credential validation is performed.")
        }
    }
}
