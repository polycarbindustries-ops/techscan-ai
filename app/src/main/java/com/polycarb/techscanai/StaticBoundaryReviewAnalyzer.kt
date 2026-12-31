package com.polycarb.techscanai

/**
 * Lists source-like input and sensitive-operation indicators on the same source line.
 * It deliberately does not claim that data reaches a sink.
 */
object StaticBoundaryReviewAnalyzer {
    private const val MAX_FILES = 500
    private const val MAX_LINES_PER_FILE = 5000
    private const val MAX_FINDINGS = 300

    private val inputPattern = Regex("""(?i)(getStringExtra|getIntExtra|request\\.getParameter|Intent\\.get|\.text\\.toString\\(\\)|getQueryParameter)""")
    private val operationPattern = Regex("""(?i)(loadUrl|evaluateJavascript|rawQuery|execSQL|Runtime\\.getRuntime\\(\\)\\.exec|ProcessBuilder|FileOutputStream)""")

    fun buildReport(files: List<SourceInput>): String {
        val findings = mutableListOf<String>()
        var linesScanned = 0
        files.take(MAX_FILES).forEach { file ->
            file.text.lineSequence().take(MAX_LINES_PER_FILE).forEachIndexed { index, raw ->
                linesScanned++
                val line = raw.take(500)
                val hasInput = inputPattern.containsMatchIn(line)
                val operation = operationPattern.find(line)?.value
                if ((hasInput || operation != null) && findings.size < MAX_FINDINGS) {
                    val kind = when {
                        hasInput && operation != null -> "Input-like and sensitive-operation indicators on same line"
                        hasInput -> "Input-like API indicator"
                        else -> "Sensitive-operation API indicator: $operation"
                    }
                    findings.add("$kind — ${file.path}:${index + 1}; source text omitted")
                }
            }
        }
        return buildString {
            appendLine("[STATIC INPUT / OPERATION REVIEW — PROBABLE]")
            appendLine("Files scanned: ${minOf(files.size, MAX_FILES)}")
            appendLine("Lines scanned: $linesScanned")
            appendLine("Review indicators: ${findings.size}")
            if (findings.isEmpty()) appendLine("No supported indicators matched; this does not establish absence of risky flows.")
            findings.forEachIndexed { i, value -> appendLine("${i + 1}. $value") }
            appendLine("Important: same-line pattern matches are not proof of a data-flow path or vulnerability. No AST, taint tracking, call graph or runtime execution is performed.")
            appendLine("Limits: first $MAX_FILES files, first $MAX_LINES_PER_FILE lines per file, and $MAX_FINDINGS findings.")
        }
    }
}
