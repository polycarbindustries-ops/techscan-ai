package com.polycarb.techscanai

/** Reports observable evidence gaps without treating absent evidence as proof of absence. */
object ResearchGapAnalyzer {
    private const val MAX_FILES = 500
    private val categories = linkedMapOf(
        "Android manifest" to listOf("AndroidManifest.xml", "manifest.xml"),
        "Build configuration" to listOf("build.gradle", "build.gradle.kts", "pom.xml", "package.json", "Cargo.toml", "go.mod", "pyproject.toml", "requirements.txt"),
        "Documentation" to listOf("README", "README.md", "README.txt", "docs/"),
        "Automated tests" to listOf("src/test/", "src/androidTest/", "test/", "tests/")
    )
    fun buildReport(files: List<SourceInput>, skipped: Int): String {
        val paths = files.take(MAX_FILES).map { it.path.replace('\\\\', '/') }
        val normalized = paths.map { it.substringAfterLast('/') }
        return buildString {
            appendLine("[RESEARCH EVIDENCE GAPS — HEURISTIC]")
            appendLine("Files considered: ${paths.size}; skipped/unsupported count supplied by importer: $skipped")
            categories.forEach { (category, markers) ->
                val found = markers.any { marker ->
                    if (marker.endsWith("/")) paths.any { it.contains(marker, ignoreCase = true) }
                    else normalized.any { it.equals(marker, ignoreCase = true) || (marker == "README" && it.startsWith("README", true)) }
                }
                appendLine("${if (found) "OBSERVED" else "NOT OBSERVED"}: $category")
            }
            appendLine("Additional evidence needed: runtime behavior, network/API traffic captured with authorization, server-side implementation, complete build environment, dependency vulnerability data, and device-specific behavior are not established by a source-file inventory.")
            appendLine("Confidence: VERIFIED for the supplied file inventory only; category matches are heuristic. NOT OBSERVED does not mean absent from the actual project.")
            appendLine("Limits: first $MAX_FILES paths are considered. No files are executed, downloaded, or probed.")
        }
    }
}