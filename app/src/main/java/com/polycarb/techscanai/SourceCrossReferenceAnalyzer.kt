package com.polycarb.techscanai

/**
 * Builds a bounded, heuristic cross-reference index from supplied source text.
 * It does not resolve symbols or construct a compiler-accurate call graph.
 */
object SourceCrossReferenceAnalyzer {
    private const val MAX_FILES = 500
    private const val MAX_LINES_PER_FILE = 5000
    private const val MAX_ENTRIES = 1000

    fun buildReport(files: List<SourceInput>): String {
        val included = files.take(MAX_FILES)
        val declarations = mutableListOf<String>()
        val imports = mutableListOf<String>()
        var scannedLines = 0

        included.forEach { file ->
            file.text.lineSequence().take(MAX_LINES_PER_FILE).forEachIndexed { index, raw ->
                scannedLines++
                val line = raw.take(500)
                val lineNumber = index + 1
                val declaration = Regex("""\\b(class|interface|object|fun|function|def|fn|struct|enum|type)\\s+([A-Za-z_][A-Za-z0-9_]*)""").find(line)
                if (declaration != null && declarations.size < MAX_ENTRIES) {
                    declarations.add("${declaration.groupValues[1]} ${declaration.groupValues[2]} — ${file.path}:$lineNumber")
                }
                val imported = Regex("""^\\s*(?:import|from|using)\\s+([^;]+)""").find(line)
                if (imported != null && imports.size < MAX_ENTRIES) {
                    imports.add("${imported.groupValues[1].trim()} — ${file.path}:$lineNumber")
                }
            }
        }

        return buildString {
            appendLine("[SOURCE CROSS-REFERENCE INDEX — HEURISTIC]")
            appendLine("Files scanned: ${included.size}" + if (files.size > included.size) " (additional files omitted by limit)" else "")
            appendLine("Lines scanned: $scannedLines")
            appendLine("Declaration-like symbols: ${declarations.size}")
            declarations.forEachIndexed { i, value -> appendLine("${i + 1}. $value") }
            appendLine("Import-like references: ${imports.size}")
            imports.forEachIndexed { i, value -> appendLine("${i + 1}. $value") }
            appendLine("Limits: first $MAX_FILES files, first $MAX_LINES_PER_FILE lines per file, and $MAX_ENTRIES entries per category.")
            appendLine("Confidence: PROBABLE. Patterns are language-agnostic heuristics; aliases, overloads, scopes, generated code and dynamic imports may be missed or misidentified.")
            appendLine("Not a compiler symbol table, complete dependency graph, or call graph.")
        }
    }
}
