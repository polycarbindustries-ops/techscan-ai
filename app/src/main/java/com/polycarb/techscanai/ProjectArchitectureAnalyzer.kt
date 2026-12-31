package com.polycarb.techscanai

/** Bounded heuristic module map; analyzes supplied text only and never executes code. */
object ProjectArchitectureAnalyzer {
    private const val MAX_FILES = 500
    private const val MAX_LINES_PER_FILE = 5000
    private const val MAX_EDGES = 1000

    fun buildReport(files: List<SourceInput>): String {
        val included = files.take(MAX_FILES)
        val packages = linkedMapOf<String, String>()
        val imports = linkedMapOf<String, MutableSet<String>>()
        var linesScanned = 0
        included.forEach { file ->
            var pkg = ""
            val refs = linkedSetOf<String>()
            file.text.lineSequence().take(MAX_LINES_PER_FILE).forEach { raw ->
                linesScanned++
                val line = raw.take(500).trim()
                if (pkg.isBlank()) pkg = Regex("""^package\\s+([A-Za-z_][A-Za-z0-9_.]*)""").find(line)?.groupValues?.get(1) ?: ""
                Regex("""^import\\s+(?:static\\s+)?([A-Za-z_][A-Za-z0-9_.*]*)""").find(line)?.groupValues?.get(1)?.removeSuffix(".*")?.let { refs.add(it) }
            }
            packages[file.path] = pkg
            imports[file.path] = refs
        }
        val owners = packages.entries.filter { it.value.isNotBlank() }.groupBy({ it.value }, { it.key })
        val edges = linkedSetOf<Pair<String, String>>()
        imports.forEach { (source, refs) -> refs.forEach { ref ->
            val target = owners.entries.firstOrNull { (pkg, _) -> ref == pkg || ref.startsWith(pkg + ".") }?.value?.firstOrNull()
            if (target != null && target != source && edges.size < MAX_EDGES) edges.add(source to target)
        } }
        return buildString {
            appendLine("[PROJECT ARCHITECTURE MAP — HEURISTIC]")
            appendLine("Files considered: ${included.size}" + if (files.size > included.size) " (files omitted by limit)" else "")
            appendLine("Lines scanned: $linesScanned")
            appendLine("Files with package declarations: ${packages.values.count { it.isNotBlank() }}")
            appendLine("Local import relationships: ${edges.size}")
            if (edges.isEmpty()) appendLine("No local package relationship could be established from supplied imports.")
            edges.forEachIndexed { index, edge -> appendLine("${index + 1}. ${edge.first} -> ${edge.second}") }
            appendLine("Files without recognized package declarations: ${packages.filterValues { it.isBlank() }.keys.joinToString().ifBlank { "None" }}")
            appendLine("Limits: $MAX_FILES files, $MAX_LINES_PER_FILE lines per file, $MAX_EDGES relationships.")
            appendLine("Confidence: PROBABLE. Package/import matching may miss aliases, source sets, generated code, dynamic loading and non-JVM module systems.")
            appendLine("Not a complete dependency graph, compiler analysis, call graph, or proof of runtime architecture.")
        }
    }
}