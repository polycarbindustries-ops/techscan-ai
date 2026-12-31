package com.polycarb.techscanai

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ApkTextFile(val apkRole: String, val path: String, val bytes: Int, val sha256: String, val lines: Int, val language: String)
data class ApkAssetAnalysis(
    val files: List<ApkTextFile>, val observations: List<String>,
    val skipped: Int, val truncated: Int, val totalBytes: Long, val containersInspected: Int, val report: String
)

/** Bounded, read-only text inspection across base and split APK archives. Scripts are never executed. */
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

    fun analyze(baseApkPath: String, splitApkPaths: List<String> = emptyList()): ApkAssetAnalysis {
        val files = mutableListOf<ApkTextFile>()
        val observations = linkedSetOf<String>()
        var skipped = 0
        var truncated = 0
        var total = 0L
        var containersInspected = 0
        val inputs = listOf("base" to baseApkPath) + splitApkPaths.mapIndexed { index, path -> "split-${index + 1}" to path }
        inputs.forEach { (role, apkPath) ->
            if (apkPath.isBlank() || files.size >= MAX_FILES || total >= MAX_TOTAL_BYTES) {
                skipped++
                return@forEach
            }
            try {
                ZipFile(apkPath).use { zip ->
                    containersInspected++
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val path = entry.name
                        val ext = path.substringAfterLast('.', "").lowercase()
                        if (ext !in extensions || path.startsWith("META-INF/")) continue
                        if (files.size >= MAX_FILES || total >= MAX_TOTAL_BYTES) { skipped++; continue }
                        if (entry.size > MAX_FILE_BYTES) { skipped++; truncated++; continue }
                        val remainingTotal = (MAX_TOTAL_BYTES - total).toInt().coerceAtLeast(0)
                        val limit = minOf(MAX_FILE_BYTES, remainingTotal)
                        val bytes = try {
                            zip.getInputStream(entry).use { input ->
                                val out = ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                var over = false
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    if (out.size() + count > limit) {
                                        val allowed = (limit - out.size()).coerceAtLeast(0)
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
                        if (text.contains('\uFFFD')) skipped++ else inspectText(role, path, text, observations)
                        total += bytes.size
                        files.add(ApkTextFile(role, path, bytes.size, sha256(bytes), text.lines().size, language(ext)))
                    }
                }
            } catch (e: Exception) {
                skipped++
                observations.add("APK container $role inspection unavailable: " + e.javaClass.simpleName)
            }
        }
        return buildResult(files, observations, skipped, truncated, total, containersInspected)
    }

    private fun inspectText(role: String, path: String, text: String, out: MutableSet<String>) {
        text.lineSequence().take(12000).forEachIndexed { index, raw ->
            val line = raw.take(1200)
            val source = "$role:$path:" + (index + 1)
            routePattern.findAll(line).forEach { out.add("ROUTE_OR_NAVIGATION PROBABLE $source value=" + redact(it.groupValues[1]).take(160)) }
            urlPattern.findAll(line).forEach { out.add("NETWORK_REFERENCE PROBABLE $source value=" + redact(it.value).take(180)) }
            importPattern.findAll(line).forEach { out.add("MODULE_OR_ASSET_REFERENCE PROBABLE $source value=" + redact(it.groupValues[1]).take(140)) }
            labelPattern.findAll(line).forEach { out.add("UI_TEXT_CANDIDATE PROBABLE $source value=" + redact(it.groupValues[1]).take(100)) }
            if (secretPattern.containsMatchIn(line)) {
                val key = secretPattern.find(line)?.groupValues?.getOrNull(1) ?: "credential"
                out.add("POSSIBLE_SECRET PROBABLE $source key=$key value=[REDACTED]")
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

    private fun buildResult(files: List<ApkTextFile>, observations: Set<String>, skipped: Int, truncated: Int, total: Long, containers: Int): ApkAssetAnalysis {
        val report = buildString {
            appendLine("[READABLE APK ASSETS — OFFLINE STATIC INSPECTION]")
            appendLine("APK containers inspected: $containers")
            appendLine("Text files inventoried: " + files.size)
            appendLine("Bytes read: " + total)
            appendLine("Skipped entries/containers: " + skipped + "; bounded/truncated entries: " + truncated)
            appendLine("Global bounds: $MAX_FILES files, $MAX_FILE_BYTES bytes/file, $MAX_TOTAL_BYTES bytes total across base and split APKs.")
            appendLine("Each listed file has a SHA-256 hash of observed bytes and retains its base/split APK provenance.")
            appendLine()
            appendLine("FILE INVENTORY")
            files.forEach { appendLine(it.apkRole + " | " + it.path + " | " + it.language + " | " + it.bytes + " bytes | " + it.lines + " lines | SHA256=" + it.sha256) }
            appendLine()
            appendLine("STATIC CONTENT CLUES — PROBABLE, NOT PROOF")
            if (observations.isEmpty()) appendLine("No configured clue patterns matched in successfully decoded text.")
            observations.take(2500).forEach { appendLine(it) }
            if (observations.size > 2500) appendLine("Additional clues omitted: " + (observations.size - 2500))
            appendLine()
            appendLine("LIMITS: Scripts are not executed. Minified/bundled assets are not original source. References may be dead code, examples, test data or unused configuration. No server endpoint is contacted.")
        }
        return ApkAssetAnalysis(files, observations.toList(), skipped, truncated, total, containers, report)
    }
}
