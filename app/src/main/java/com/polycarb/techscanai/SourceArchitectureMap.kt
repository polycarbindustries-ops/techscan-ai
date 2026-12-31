package com.polycarb.techscanai

/**
 * Produces a bounded file/path-based architecture map from user-supplied source.
 * Layer and entry-point classifications are heuristic, not compiler/runtime facts.
 */
object SourceArchitectureMap {
    const val MAX_FILES = 1_000
    private val ignored = setOf("node_modules", "vendor", "build", "dist", ".git", ".gradle", "target")

    fun buildReport(files: List<SourceInput>, inputName: String): String {
        val candidates = files.filter { file ->
            file.path.isNotBlank() &&
                !file.path.startsWith("/") &&
                !file.path.split('/').any { it == ".." || it in ignored }
        }.take(MAX_FILES)
        val omitted = (files.size - candidates.size).coerceAtLeast(0)
        val layers = linkedMapOf<String, MutableList<String>>()
        val extensions = linkedMapOf<String, Int>()
        val entryHints = mutableListOf<String>()
        candidates.forEach { file ->
            val normalized = file.path.lowercase()
            val layer = when {
                listOf("/ui/", "/screen", "/activity", "/view", "/component").any { normalized.contains(it) } -> "UI / presentation (PROBABLE)"
                listOf("/domain/", "/usecase", "/use-case", "/interactor").any { normalized.contains(it) } -> "Domain / use cases (PROBABLE)"
                listOf("/data/", "/repository", "/datasource", "/dao").any { normalized.contains(it) } -> "Data / repositories (PROBABLE)"
                listOf("/network/", "/api/", "/http/", "/client").any { normalized.contains(it) } -> "Network / API (PROBABLE)"
                listOf("/database/", "/db/", "/storage/", "/persistence").any { normalized.contains(it) } -> "Storage / persistence (PROBABLE)"
                listOf("/test/", "/tests/", "test/").any { normalized.contains(it) } -> "Tests (VERIFIED path; role inferred)"
                listOf("/config/", "/configuration/", "gradle", "manifest", ".yml", ".yaml", ".properties").any { normalized.contains(it) } -> "Configuration / build (PROBABLE)"
                listOf("/assets/", "/res/", "/resources/").any { normalized.contains(it) } -> "Assets / resources (VERIFIED path)"
                else -> "Unclassified source / project files"
            }
            layers.getOrPut(layer) { mutableListOf() }.add(file.path)
            val ext = file.path.substringAfterLast('.', "").lowercase().ifBlank { "[no extension]" }
            extensions[ext] = (extensions[ext] ?: 0) + 1
            val name = file.path.substringAfterLast('/').lowercase()
            if (name in setOf("main.kt", "main.java", "mainactivity.kt", "app.kt", "index.js", "index.ts", "main.py", "program.cs", "main.go")) {
                entryHints.add(file.path + " — filename resembles an entry point; execution role UNKNOWN without build/runtime evidence")
            }
        }
        return buildString {
            appendLine("TECHSCAN AI — SOURCE ARCHITECTURE MAP")
            appendLine("Input: " + inputName)
            appendLine("Files mapped: " + candidates.size)
            appendLine("Files omitted by bound/filter: " + omitted)
            appendLine("Method: read-only path, extension and bounded filename-pattern classification.")
            appendLine()
            appendLine("[PROJECT STRUCTURE — VERIFIED PATHS]")
            candidates.forEach { appendLine("- " + it.path) }
            appendLine()
            appendLine("[LIKELY ARCHITECTURAL AREAS — PROBABLE]")
            if (layers.isEmpty()) appendLine("No eligible files were supplied.")
            layers.forEach { (name, paths) ->
                appendLine(name + " — " + paths.size + " file(s)")
                paths.take(100).forEach { appendLine("  - " + it) }
                if (paths.size > 100) appendLine("  - " + (paths.size - 100) + " additional paths omitted in this section")
            }
            appendLine()
            appendLine("[FILE TYPE COUNTS — VERIFIED]")
            extensions.forEach { (ext, count) -> appendLine(ext + ": " + count) }
            appendLine()
            appendLine("[POSSIBLE ENTRY-POINT FILENAMES — PROBABLE]")
            if (entryHints.isEmpty()) appendLine("No common entry-point filename pattern detected; this does not prove absence.")
            else entryHints.forEach { appendLine("- " + it) }
            appendLine()
            appendLine("[LIMITATIONS — UNKNOWN]")
            appendLine("No imports are resolved, no compiler or build graph is evaluated, and no call graph, dependency injection graph, runtime startup path or server architecture is established.")
            appendLine("Folder names and filenames can be misleading. A file may participate in multiple layers or be generated, unused or conditionally compiled.")
            appendLine("This map is a navigation aid for further research, not a verified architecture specification.")
        }
    }
}
