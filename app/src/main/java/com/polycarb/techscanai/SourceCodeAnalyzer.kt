package com.polycarb.techscanai

data class SourceInput(val path: String, val text: String)

object SourceCodeAnalyzer {
    private data class Finding(
        val severity: String,
        val confidence: String,
        val rule: String,
        val path: String,
        val line: Int,
        val evidence: String,
        val explanation: String
    )

    private val sourceExtensions = setOf(
        "kt", "kts", "java", "js", "jsx", "ts", "tsx", "py", "pyw",
        "c", "h", "cc", "cpp", "hpp", "cs", "go", "rs", "swift",
        "php", "rb", "dart", "html", "css", "sql", "sh", "yaml", "yml",
        "json", "xml", "gradle", "properties"
    )

    fun isSupportedPath(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in sourceExtensions
    }

    fun buildReport(files: List<SourceInput>, skipped: Int, inputName: String): String {
        val findings = mutableListOf<Finding>()
        val languages = linkedMapOf<String, Int>()
        var totalLines = 0
        var totalBytes = 0L
        var declarations = 0
        var imports = 0
        var todoCount = 0

        val ignoredSegments = setOf("node_modules", "vendor", "build", "dist", ".git", ".gradle", "target")
        val analyzed = files.filter { file ->
            file.path.split('/').none { it in ignoredSegments } && isSupportedPath(file.path)
        }

        analyzed.forEach { file ->
            val ext = file.path.substringAfterLast('.', "").lowercase()
            languages[languageFor(ext)] = (languages[languageFor(ext)] ?: 0) + 1
            totalBytes += file.text.toByteArray(Charsets.UTF_8).size
            val lines = file.text.lines()
            totalLines += lines.size
            lines.forEachIndexed { index, raw ->
                val line = raw.take(500)
                val n = index + 1
                if (Regex("""\\b(class|interface|object|fun|function|def|fn|struct|enum|type)\\s+[A-Za-z_][A-Za-z0-9_]*""").containsMatchIn(line)) declarations++
                if (Regex("""^\\s*(import|from|using|require\\s*\\(|#include)\\b""").containsMatchIn(line)) imports++
                if (Regex("""TODO|FIXME|XXX""", RegexOption.IGNORE_CASE).containsMatchIn(line)) todoCount++

                fun add(severity: String, rule: String, evidence: String, explanation: String) {
                    findings.add(Finding(severity, "PROBABLE", rule, file.path, n, evidence, explanation))
                }

                if (Regex("""(?i)(api[_-]?key|secret|password|passwd|access[_-]?token)\\s*[:=]\\s*['"][^'"]{8,}['"]""").containsMatchIn(line)) {
                    add("HIGH", "Possible hard-coded credential", "Credential-like assignment detected; value withheld.", "Code mein credential jaisa fixed value dikh raha hai. Agar real secret hai to use source control se hata kar secure secret storage mein rakhein. Pattern false positive bhi ho sakta hai.")
                }
                if (Regex("""https?://""", RegexOption.IGNORE_CASE).containsMatchIn(line) &&
                    !Regex("""https://""", RegexOption.IGNORE_CASE).containsMatchIn(line) &&
                    !Regex("""localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
                    add("MEDIUM", "Plain HTTP URL", "An http:// URL appears in source.", "Plain HTTP connection transit mein encryption provide nahi karti. Confirm karein ki endpoint public/test-only nahi hai aur HTTPS available hai.")
                }
                if (Regex("""(?i)javaScriptEnabled\\s*=\\s*true""").containsMatchIn(line)) {
                    add("MEDIUM", "WebView JavaScript enabled", "JavaScript-enabled WebView setting detected.", "WebView JavaScript tabhi enable karein jab zaroori ho; untrusted content, unsafe bridges aur navigation restrictions ka review karein.")
                }
                if (Regex("""(?i)Runtime\\.getRuntime\\(\\)\\.exec|ProcessBuilder\\s*\\(""").containsMatchIn(line)) {
                    add("MEDIUM", "Process execution API", "A process-launch API is referenced.", "App external process start kar sakta hai. Inputs trusted aur validated hain ya nahi, aur platform restrictions kya hain, review karein.")
                }
                if (Regex("""(?i)innerHTML\\s*=""").containsMatchIn(line)) {
                    add("MEDIUM", "HTML injection review point", "A direct innerHTML assignment appears.", "Agar assigned content untrusted user input hai to HTML/script injection ka risk ho sakta hai. Context aur sanitization manually verify karein.")
                }
                if (Regex("""(?i)(SELECT|UPDATE|DELETE|INSERT)\\b.*['"]\\s*\\+|\\+\\s*.*['"]\\s*(WHERE|AND|OR)\\b""").containsMatchIn(line)) {
                    add("MEDIUM", "Possible SQL string concatenation", "SQL-like statement and concatenation appear on one line.", "SQL query string concatenation user input ke saath unsafe ho sakti hai. Parameterized queries prefer karein; static pattern akela vulnerability prove nahi karta.")
                }
            }
        }

        val out = StringBuilder()
        out.appendLine("TECHSCAN AI — SOURCE CODE ANALYSIS REPORT")
        out.appendLine("Input: $inputName")
        out.appendLine("Analysis mode: Offline, read-only, heuristic source inspection")
        out.appendLine("Evidence labels: VERIFIED = file/text directly observed; PROBABLE = pattern-based risk indicator; UNKNOWN = not established.")
        out.appendLine()
        out.appendLine("[PROJECT INVENTORY — VERIFIED]")
        out.appendLine("Supported text files analyzed: ${analyzed.size}")
        out.appendLine("Skipped / unsupported / excluded entries: $skipped")
        out.appendLine("Approximate source lines: $totalLines")
        out.appendLine("Analyzed text size: $totalBytes bytes")
        out.appendLine("Declaration-like lines: $declarations")
        out.appendLine("Import-like lines: $imports")
        out.appendLine("TODO / FIXME / XXX markers: $todoCount")
        out.appendLine("File types: " + (languages.entries.joinToString { "${it.key}=${it.value}" }.ifBlank { "Not identified" }))
        out.appendLine()
        out.appendLine("[POSSIBLE REVIEW FINDINGS — PROBABLE]")
        if (findings.isEmpty()) {
            out.appendLine("No supported heuristic pattern matched. This is not proof that the project is secure or bug-free.")
        } else {
            findings.take(300).forEachIndexed { i, f ->
                out.appendLine("${i + 1}. [${f.severity}] ${f.rule}")
                out.appendLine("   Confidence: ${f.confidence}")
                out.appendLine("   Location: ${f.path}:${f.line}")
                out.appendLine("   Evidence: ${f.evidence}")
                out.appendLine("   Explanation: ${f.explanation}")
            }
            if (findings.size > 300) out.appendLine("Additional findings omitted from this report: ${findings.size - 300}")
        }
        out.appendLine()
        out.appendLine("[LEARNING SUMMARY]")
        out.appendLine("Declaration-like lines and imports are structural indicators, not a complete parser or call graph.")
        out.appendLine("Findings are review prompts. A human must inspect surrounding code, data flow, configuration and runtime behavior.")
        out.appendLine()
        out.appendLine("[LIMITATIONS — UNKNOWN]")
        out.appendLine("No code is executed. No dependency vulnerability database, full compiler, AST, control-flow analysis, runtime testing, server-side inspection or binary decompilation is performed.")
        out.appendLine("Comments, generated files, obfuscation, split projects and unsupported formats may reduce coverage. Secrets are never printed in findings.")
        out.appendLine("Only analyze projects and source files you own or are authorized to inspect.")
        return out.toString()
    }

    private fun languageFor(ext: String): String = when (ext) {
        "kt", "kts" -> "Kotlin"
        "java" -> "Java"
        "js", "jsx" -> "JavaScript"
        "ts", "tsx" -> "TypeScript"
        "py", "pyw" -> "Python"
        "c", "h", "cc", "cpp", "hpp" -> "C/C++"
        "cs" -> "C#"
        "go" -> "Go"
        "rs" -> "Rust"
        "swift" -> "Swift"
        "php" -> "PHP"
        "rb" -> "Ruby"
        "dart" -> "Dart"
        "html", "css" -> "Web"
        "sql" -> "SQL"
        "sh" -> "Shell"
        "yaml", "yml", "json", "xml", "gradle", "properties" -> "Configuration"
        else -> "Other"
    }
}
