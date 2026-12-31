package com.polycarb.techscanai

/**
 * Extracts dependency coordinates from common build manifests as static text.
 * This is a bounded heuristic inventory, not a resolver or vulnerability audit.
 */
object DependencyManifestAnalyzer {
    private const val MAX_MANIFESTS = 50
    private const val MAX_MANIFEST_BYTES = 512 * 1024
    private const val MAX_DEPENDENCIES = 300

    private val supportedNames = setOf(
        "package.json", "requirements.txt", "pyproject.toml", "cargo.toml",
        "go.mod", "pom.xml", "build.gradle", "build.gradle.kts"
    )

    fun buildReport(files: List<SourceInput>): String {
        val candidates = files.filter {
            it.path.substringAfterLast('/').lowercase() in supportedNames &&
                it.text.toByteArray(Charsets.UTF_8).size <= MAX_MANIFEST_BYTES
        }.take(MAX_MANIFESTS)
        val totalManifestCount = files.count { it.path.substringAfterLast('/').lowercase() in supportedNames }
        val dependencies = linkedSetOf<String>()
        candidates.forEach { file ->
            when (file.path.substringAfterLast('/').lowercase()) {
                "package.json" -> parsePackageJson(file, dependencies)
                "requirements.txt" -> parseRequirements(file, dependencies)
                "pyproject.toml" -> parsePyProject(file, dependencies)
                "cargo.toml" -> parseCargo(file, dependencies)
                "go.mod" -> parseGoMod(file, dependencies)
                "pom.xml" -> parsePom(file, dependencies)
                "build.gradle", "build.gradle.kts" -> parseGradle(file, dependencies)
            }
        }

        val out = StringBuilder()
        out.appendLine("[DEPENDENCY MANIFEST INVENTORY — STATIC EVIDENCE]")
        out.appendLine("Manifest files inspected: " + candidates.size + if (totalManifestCount > candidates.size) " (additional manifests omitted by limit)" else "")
        out.appendLine("Dependency coordinates extracted: " + dependencies.size)
        if (dependencies.isEmpty()) {
            out.appendLine("No supported dependency declarations were extracted. This does not prove that the project has no dependencies.")
        } else {
            dependencies.take(MAX_DEPENDENCIES).forEachIndexed { index, entry ->
                out.appendLine((index + 1).toString() + ". " + entry)
            }
        }
        out.appendLine("Method: bounded, read-only text patterns; declarations may be missed or misinterpreted.")
        out.appendLine("Not performed: dependency resolution, package downloads, build-script execution, license review, or vulnerability database checks.")
        return out.toString()
    }

    private fun parsePackageJson(file: SourceInput, out: MutableSet<String>) {
        val sections = Regex("(?s)\\"(?:dependencies|devDependencies|peerDependencies|optionalDependencies)\\"\\s*:\\s*\\{([^}]*)\\}")
        val item = Regex("\\"([^\\"]+)\\"\\s*:\\s*\\"([^\\"]+)\\"")
        sections.findAll(file.text).forEach { section ->
            item.findAll(section.groupValues[1]).forEach {
                out.add(file.path + ": " + it.groupValues[1] + " @ " + it.groupValues[2])
            }
        }
    }

    private fun parseRequirements(file: SourceInput, out: MutableSet<String>) {
        val pattern = Regex("^\\s*([A-Za-z0-9_.-]+)(?:\\[[^]]+])?\\s*(===|==|~=|>=|<=|!=|>|<)?\\s*([A-Za-z0-9*_.!+-]+)?")
        file.text.lineSequence().take(5000).forEach { raw ->
            val line = raw.substringBefore("#").trim()
            val match = pattern.find(line) ?: return@forEach
            val packageName = match.groupValues[1]
            if (packageName.isNotBlank() && !packageName.startsWith("-")) {
                val version = (match.groupValues[2] + match.groupValues[3]).ifBlank { "version unspecified" }
                out.add(file.path + ": " + packageName + " " + version)
            }
        }
    }

    private fun parsePyProject(file: SourceInput, out: MutableSet<String>) {
        val inDependencies = Regex("(?s)\\[project\\].*?dependencies\\s*=\\s*\\[([^]]*)]")
            .find(file.text)?.groupValues?.get(1) ?: return
        val item = Regex("\\"([A-Za-z0-9_.-]+)([^\\"]*)\\"")
        item.findAll(inDependencies).forEach {
            out.add(file.path + ": " + it.groupValues[1] + it.groupValues[2].trim().ifBlank { " (version unspecified)" })
        }
    }

    private fun parseCargo(file: SourceInput, out: MutableSet<String>) {
        var section = ""
        val simple = Regex("^\\s*([A-Za-z0-9_-]+)\\s*=\\s*\\"([^\\"]+)\\"")
        val inline = Regex("^\\s*([A-Za-z0-9_-]+)\\s*=\\s*\\{[^}]*version\\s*=\\s*\\"([^\\"]+)\\"")
        file.text.lineSequence().take(5000).forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) section = trimmed
            if (section in setOf("[dependencies]", "[dev-dependencies]", "[build-dependencies]")) {
                val match = inline.find(line) ?: simple.find(line)
                if (match != null) out.add(file.path + ": " + match.groupValues[1] + " @ " + match.groupValues[2])
            }
        }
    }

    private fun parseGoMod(file: SourceInput, out: MutableSet<String>) {
        val pattern = Regex("^\\s*([A-Za-z0-9._~/-]+)\\s+(v[0-9][^\\s]+)")
        var inRequire = false
        file.text.lineSequence().take(5000).forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("require (")) { inRequire = true; return@forEach }
            if (inRequire && trimmed == ")") { inRequire = false; return@forEach }
            val candidate = if (inRequire) line else line.removePrefix("require ")
            if (!inRequire && !line.trimStart().startsWith("require ")) return@forEach
            val match = pattern.find(candidate) ?: return@forEach
            out.add(file.path + ": " + match.groupValues[1] + " @ " + match.groupValues[2])
        }
    }

    private fun parsePom(file: SourceInput, out: MutableSet<String>) {
        val blocks = Regex("(?s)<dependency>(.*?)</dependency>")
        val group = Regex("<groupId>\\s*([^<]+)\\s*</groupId>")
        val artifact = Regex("<artifactId>\\s*([^<]+)\\s*</artifactId>")
        val version = Regex("<version>\\s*([^<]+)\\s*</version>")
        blocks.findAll(file.text).take(1000).forEach { block ->
            val body = block.groupValues[1]
            val g = group.find(body)?.groupValues?.get(1)?.trim() ?: return@forEach
            val a = artifact.find(body)?.groupValues?.get(1)?.trim() ?: return@forEach
            val v = version.find(body)?.groupValues?.get(1)?.trim() ?: "version unspecified"
            out.add(file.path + ": " + g + ":" + a + ":" + v)
        }
    }

    private fun parseGradle(file: SourceInput, out: MutableSet<String>) {
        val pattern = Regex("(?:implementation|api|runtimeOnly|testImplementation|compileOnly|kapt)\\s*\\(?\\s*[\\"']([^:\\"']+):([^\\"']+):([^\\"']+)[\\"']")
        pattern.findAll(file.text).take(1000).forEach {
            out.add(file.path + ": " + it.groupValues[1] + ":" + it.groupValues[2] + ":" + it.groupValues[3])
        }
    }
}
