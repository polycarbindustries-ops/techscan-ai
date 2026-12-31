package com.polycarb.techscanai

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ApkTextFile(val path: String, val bytes: Int, val sha256: String, val lines: Int, val language: String)
data class ApkAssetAnalysis(
    val files: List<ApkTextFile>, val observations: List<String>,
    val skipped: Int, val truncated: Int, val totalBytes: Long, val report: String
)

/** Bounded, read-only APK text inspection. Scripts are never executed. */
object ApkAssetAnalyzer {
    private const val MAX_FILES = 600
    private const val MAX_FILE_BYTES = 512 * 1024
    private const val MAX_TOTAL_BYTES = 12 * 1024 * 1024
    private val extensions = setOf("html", "htm", "js", "mjs", "cjs", "css", "json", "xml", "txt", "yaml", "yml", "properties", "gradle", "config", "md", "svg")
    private val routePattern = Regex("""(?i)(?:path|route|href|to)\s*[:=]\s*["']([^"'\s]{1,180})["']""")
    private val urlPattern = Regex("""https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]{5,240}""")
    private val importPattern = Regex("""(?i)(?:import\s+.*?from\s+|require\s*\(|src\s*=\s*["']|href\s*=\s*["'])([^"'\s)]+)""")
    private val labelPattern = Regex("""(?i)(?:title|label|text|placeholder|aria-label)\s*[:=]\s*["']([^"'\n]{2,100})["']""")
    private val secretPattern = Regex("""(?i)(api[_-]?key|client[_-]?secret|password|passwd|access[_-]?token|refresh[_-]?token|private[_-]?key)\s*([:=])\s*["'][^"']{4,}["']""")

    fun analyze(apkPath: String): ApkAssetAnalysis {
        val files = mutableListOf<ApkTextFile>()
        val observations = linkedSetOf<String>()
        var skipped = 0
        var truncated = 0
        var total = 0L
        if (apkPath.isBlank()) return buildResult(files, observations, 1, 0, 0L, "APK path unavailable.")
        try {
            ZipFile(apkPath).use { zip ->
                val entries = zip.entries()
                var seen = 0
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val path = entry.name
                    val ext = path.substringAfterLast('.', "").lowercase()
                    if (ext !in extensions || path.startsWith("META-INF/")) continue
                    if (seen++ >= MAX_FILES || total >= MAX_TOTAL_BYTES) { skipped++; continue }
                    if (entry.size > MAX_FILE_BYTES) { skipped++; truncated++; continue }
                    val bytes = try {
                        zip.getInputStream(entry).use { input ->
                            val out = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            var over = false
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (out.size().toLong() + count > MAX_FILE_BYTES || total + out.size().toLong() + count > MAX_TOTAL_BYTES) {
                                    val allowed = minOf(MAX_FILE_BYTES - out.size(), (MAX_TOTAL_BYTES - total - out.size()).toInt().coerceAtLeast(0))
                                    if (allowed > 0) out.write(buffer, 0, allowed)
                                    over = true
                                    break
                                }
                                out.write(buffer, 0, count)
                            }
                            if (over) truncated++
                            out.toByteArray()
                        }
                    } catch (_: Exception) { skipped++; continue }
                    if (bytes.isEmpty() || bytes.any { it == 0.toByte() }) { skipped++; continue }
                    val text = bytes.toString(Charsets.UTF_8)
                    if (text.contains('\uFFFD')) skipped++ else inspectText(path, text, observations)
                    total += bytes.size
                    files.add(ApkTextFile(path, bytes.size, sha256(bytes), text.lines().size, language(ext)))
                }
            }
        } catch (e: Exception) {
            observations.add("APK text inspection unavailable: " + e.javaClass.simpleName)
        }
        return buildResult(files, observations, skipped, truncated, total, null)
    }

    private fun inspectText(path: String, text: String, out: MutableSet<String>) {
        text.lineSequence().take(12000).forEachIndexed { index, raw ->
            val line = raw.take(1200)
            routePattern.findAll(line).forEach { out.add("ROUTE_OR_NAVIGATION PROBABLE " + path.take(180) + ":" + (index + 1) + " value=" + redact(it.groupValues[1]).take(160)) }
            urlPattern.findAll(line).forEach { out.add("NETWORK_REFERENCE PROBABLE " + path.take(180) + ":" + (index + 1) + " value=" + redact(it.value).take(180)) }
            importPattern.findAll(line).forEach { out.add("MODULE_OR_ASSET_REFERENCE PROBABLE " + path.take(180) + ":" + (index + 1) + " value=" + redact(it.groupValues[1]).take(140)) }
            labelPattern.findAll(line).forEach { out.add("UI_TEXT_CANDIDATE PROBABLE " + path.take(180) + ":" + (index + 1) + " value=" + redact(it.groupValues[1]).take(100)) }
            if (secretPattern.containsMatchIn(line)) {
                val key = secretPattern.find(line)?.groupValues?.getOrNull(1) ?: "credential"
                out.add("POSSIBLE_SECRET PROBABLE " + path.take(180) + ":" + (index + 1) + " key=" + key + " value=[REDACTED]")
            }
        }
    }

    private fun redact(value: String): String {
        var safe = secretPattern.replace(value) { it.groupValues[1] + it.groupValues[2] + "=[REDACTED]" }
        safe = Regex("""(?i)([?&](?:token|key|secret|password|auth)=)[^&\s]+""").replace(safe) { it.groupValues[1] + "[REDACTED]" }
        return safe
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun language(ext: String): String = when (ext) {
        "html", "htm" -> "HTML"
        "js", "mjs", "cjs" -> "JavaScript"
        "css" -> "CSS"
        "json" -> "JSON"
        "xml", "svg" -> "XML/SVG"
        "yaml", "yml" -> "YAML"
        "properties", "config" -> "Properties/Config"
        "gradle" -> "Gradle"
        "md" -> "Markdown"
        else -> "Text"
    }

    private fun buildResult(files: List<ApkTextFile>, observations: Set<String>, skipped: Int, truncated: Int, total: Long, error: String?): ApkAssetAnalysis {
        val report = buildString {
            appendLine("[READABLE APK ASSETS — OFFLINE STATIC INSPECTION]")
            appendLine("Text files inventoried: " + files.size)
            appendLine("Bytes read: " + total)
            appendLine("Skipped entries: " + skipped + "; bounded/truncated entries: " + truncated)
            appendLine("Each listed file has a SHA-256 hash of observed bytes.")
            if (error != null) appendLine(error)
            appendLine()
            appendLine("FILE INVENTORY")
            files.forEach { appendLine(it.path + " | " + it.language + " | " + it.bytes + " bytes | " + it.lines + " lines | SHA256=" + it.sha256) }
            appendLine()
            appendLine("STATIC CONTENT CLUES — PROBABLE, NOT PROOF")
            if (observations.isEmpty()) appendLine("No configured clue patterns matched in successfully decoded text.")
            observations.take(2500).forEach { appendLine(it) }
            if (observations.size > 2500) appendLine("Additional clues omitted: " + (observations.size - 2500))
            appendLine()
            appendLine("LIMITS: Scripts are not executed. Minified/bundled assets are not original source. References may be dead code, examples, test data or unused configuration. No server endpoint is contacted.")
        }
        return ApkAssetAnalysis(files, observations.toList(), skipped, truncated, total, report)
    }
}
