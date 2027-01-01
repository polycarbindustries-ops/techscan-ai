package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class ExternalToolInput(val name: String, val mimeType: String, val bytes: ByteArray, val truncated: Boolean = false)

data class ExternalToolReportRecord(
    val fileName: String,
    val format: String,
    val detectedTool: String,
    val status: String,
    val byteCount: Int,
    val sha256: String,
    val importedAtUtc: String,
    val entryCount: Int,
    val warning: String,
    val preview: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("file_name", fileName)
        .put("format", format)
        .put("detected_tool", detectedTool)
        .put("status", status)
        .put("bytes", byteCount)
        .put("sha256", sha256)
        .put("imported_at_utc", importedAtUtc)
        .put("entry_count", entryCount)
        .put("warning", warning)
        .put("content_preview", preview)
        .put("claim_trust", "EXTERNAL_UNVERIFIED")
}

data class ExternalToolImportResult(
    val records: List<ExternalToolReportRecord>,
    val skipped: Int,
    val report: String,
    val json: JSONObject
)

object ExternalToolReportAnalyzer {
    const val MAX_FILES = 10
    const val MAX_FILE_BYTES = 8 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 20 * 1024 * 1024
    const val MAX_ZIP_ENTRIES = 100
    const val MAX_ZIP_ENTRY_BYTES = 2 * 1024 * 1024
    const val MAX_ZIP_EXPANDED_BYTES = 8 * 1024 * 1024
    const val MAX_PREVIEW_CHARS = 12_000

    fun importFiles(inputs: List<ExternalToolInput>, importedAtUtc: String): ExternalToolImportResult {
        val records = mutableListOf<ExternalToolReportRecord>()
        var skipped = 0
        var acceptedBytes = 0
        inputs.take(MAX_FILES).forEach { input ->
            if (input.bytes.isEmpty() || input.truncated || input.bytes.size > MAX_FILE_BYTES ||
                acceptedBytes + input.bytes.size > MAX_TOTAL_BYTES) {
                records += record(input.name, "UNKNOWN", "UNKNOWN", if (input.bytes.isEmpty()) "EMPTY_FILE" else "INCOMPLETE",
                    input.bytes, importedAtUtc, 0, if (input.truncated || input.bytes.size > MAX_FILE_BYTES || acceptedBytes + input.bytes.size > MAX_TOTAL_BYTES) "File truncated or import size budget exceeded." else "File is empty.", "")
                skipped++
            } else {
                acceptedBytes += input.bytes.size
                if (isZip(input.bytes)) {
                    val result = importZip(input, importedAtUtc)
                    records += result.first
                    skipped += result.second
                } else {
                    val parsed = parseText(input.name, input.mimeType, input.bytes, importedAtUtc)
                    records += parsed
                    if (parsed.status in setOf("READ_FAILED", "UNSUPPORTED_FORMAT", "INCOMPLETE", "EMPTY_FILE")) skipped++
                }
            }
        }
        if (inputs.size > MAX_FILES) skipped += inputs.size - MAX_FILES
        val report = buildString {
            appendLine("EXTERNAL ANALYSIS TOOL REPORT IMPORT")
            appendLine("Imported records: ${records.size} | Skipped/limited: $skipped")
            appendLine("All imported content is third-party/user-supplied evidence. It is NOT independently verified by TechScan AI.")
            appendLine("No imported code, scripts, APKs or commands are executed.")
            records.forEachIndexed { index, item ->
                appendLine()
                appendLine("${index + 1}. ${item.fileName}")
                appendLine("Format: ${item.format} | Detected tool: ${item.detectedTool} | Status: ${item.status}")
                appendLine("Bytes: ${item.byteCount} | SHA-256: ${item.sha256}")
                appendLine("ZIP entries inspected: ${item.entryCount}")
                appendLine("Trust: EXTERNAL_UNVERIFIED")
                if (item.warning.isNotBlank()) appendLine("Warning: ${item.warning}")
                if (item.preview.isNotBlank()) appendLine("Bounded preview (not a complete reproduction):\n${item.preview}")
            }
            appendLine()
            appendLine("Interpretation rule: external findings remain claims attributed to their source file. Corroborate against APK evidence or independent authorized observations before labelling any claim VERIFIED.")
            appendLine("Limits: file hashes establish byte identity only; they do not establish report authenticity, tool execution, target-app identity, factual accuracy or completeness.")
        }
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("records", JSONArray(records.map { it.toJson() }))
            .put("record_count", records.size)
            .put("skipped_or_limited_count", skipped)
            .put("all_claims_verified", false)
            .put("execution_policy", "Imported content is parsed as data only; no code or commands are executed.")
            .put("report", report)
        return ExternalToolImportResult(records, skipped, report, json)
    }

    private fun importZip(input: ExternalToolInput, importedAtUtc: String): Pair<List<ExternalToolReportRecord>, Int> {
        val records = mutableListOf<ExternalToolReportRecord>()
        var skipped = 0
        var count = 0
        var expanded = 0
        try {
            ZipInputStream(ByteArrayInputStream(input.bytes)).use { zip ->
                while (count < MAX_ZIP_ENTRIES) {
                    val entry = zip.nextEntry ?: break
                    count++
                    val path = entry.name
                    val safe = !entry.isDirectory && !path.startsWith("/") &&
                        !path.startsWith("\\") && !path.split('/', '\\').any { it == ".." } &&
                        !path.contains(":")
                    if (!safe || !isSupportedName(path)) {
                        skipped++
                        zip.closeEntry()
                        continue
                    }
                    val remaining = minOf(MAX_ZIP_ENTRY_BYTES, MAX_ZIP_EXPANDED_BYTES - expanded)
                    if (remaining <= 0) {
                        skipped++
                        break
                    }
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var entryTruncated = false
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > remaining) {
                            val allowed = remaining - out.size()
                            if (allowed > 0) out.write(buffer, 0, allowed)
                            entryTruncated = true
                            break
                        }
                        out.write(buffer, 0, n)
                    }
                    val bytes = out.toByteArray()
                    expanded += bytes.size
                    if (entryTruncated) {
                        records += record(path, extension(path), "UNKNOWN", "INCOMPLETE", bytes,
                            importedAtUtc, count, "ZIP entry exceeded bounded expansion limit.", preview(bytes))
                        skipped++
                        break
                    }
                    val parsed = parseText(path, mimeFor(path), bytes, importedAtUtc, count)
                    records += parsed
                    if (parsed.status in setOf("READ_FAILED", "UNSUPPORTED_FORMAT", "INCOMPLETE", "EMPTY_FILE")) skipped++
                    zip.closeEntry()
                }
            }
            if (count >= MAX_ZIP_ENTRIES) skipped++
        } catch (e: Exception) {
            records += record(input.name, "ZIP", "UNKNOWN", "READ_FAILED", input.bytes,
                importedAtUtc, count, "ZIP parsing failed: ${e.javaClass.simpleName}", "")
            skipped++
        }
        if (records.isEmpty()) records += record(input.name, "ZIP", "UNKNOWN", "UNSUPPORTED_FORMAT",
            input.bytes, importedAtUtc, count, "No supported TXT, CSV or JSON report entries found.", "")
        records.add(0, record(input.name, "ZIP", "UNKNOWN", "IMPORTED_UNVERIFIED",
            input.bytes, importedAtUtc, count, "Container archive SHA-256 recorded; extracted entries are listed separately. Archive origin and claims remain unverified.", ""))
        return records to skipped
    }

    private fun parseText(
        name: String,
        mime: String,
        bytes: ByteArray,
        importedAtUtc: String,
        zipEntries: Int = 0
    ): ExternalToolReportRecord {
        val format = extension(name)
        if (bytes.isEmpty()) return record(name, format, "UNKNOWN", "EMPTY_FILE", bytes, importedAtUtc, zipEntries, "File contains no bytes.", "")
        if (bytes.size > MAX_FILE_BYTES) return record(name, format, "UNKNOWN", "INCOMPLETE", bytes, importedAtUtc, zipEntries, "File exceeds per-file limit.", "")
        if (format !in setOf("TXT", "CSV", "JSON")) return record(name, format, "UNKNOWN", "UNSUPPORTED_FORMAT", bytes, importedAtUtc, zipEntries, "Only TXT, CSV and JSON reports are supported.", "")
        val text = try { String(bytes, Charsets.UTF_8) } catch (_: Exception) {
            return record(name, format, "UNKNOWN", "READ_FAILED", bytes, importedAtUtc, zipEntries, "UTF-8 decoding failed.", "")
        }
        if (text.isBlank()) return record(name, format, "UNKNOWN", "EMPTY_FILE", bytes, importedAtUtc, zipEntries, "File contains no readable text.", "")
        val tool = detectTool(name, text)
        val validation = when (format) {
            "JSON" -> try {
                val trimmed = text.trim()
                if (trimmed.startsWith("{")) JSONObject(trimmed)
                else if (trimmed.startsWith("[")) JSONArray(trimmed)
                else throw IllegalArgumentException("JSON must start with an object or array.")
                "VALIDATED" to "JSON syntax parsed successfully; factual claims remain unverified."
            } catch (e: Exception) { "INCOMPLETE" to "JSON parse failed: ${e.message ?: "invalid JSON"}" }
            "CSV" -> validateCsv(text)
            else -> "IMPORTED_UNVERIFIED" to "Plain text imported; no semantic validation performed."
        }
        return record(name, format, tool, validation.first, bytes, importedAtUtc, zipEntries,
            validation.second, text.take(MAX_PREVIEW_CHARS))
    }

    private fun validateCsv(text: String): Pair<String, String> {
        var quoted = false
        text.forEachIndexed { index, char ->
            if (char == '"') {
                if (quoted && index + 1 < text.length && text[index + 1] == '"') return@forEachIndexed
                quoted = !quoted
            }
        }
        if (quoted) return "INCOMPLETE" to "CSV contains an unclosed quoted field."
        val lines = text.lineSequence().filter { it.isNotBlank() }.take(501).toList()
        if (lines.size < 2) return "INCOMPLETE" to "CSV needs a header and at least one data row."
        val headerColumns = lines.first().count { it == ',' } + 1
        if (headerColumns < 2) return "INCOMPLETE" to "CSV header has fewer than two columns."
        val mismatched = lines.drop(1).indexOfFirst { it.count { c -> c == ',' } + 1 != headerColumns }
        return if (mismatched >= 0) "INCOMPLETE" to "CSV row ${mismatched + 2} has a different column count (simple structural check)."
        else "VALIDATED" to "CSV basic row/column structure passed; quoted commas are not fully normalized and claims remain unverified."
    }

    private fun detectTool(name: String, content: String): String {
        val haystack = (name + "\n" + content.take(100_000)).lowercase()
        return when {
            "mobsf" in haystack || "mobile security framework" in haystack -> "MobSF"
            "apktool" in haystack || "apktool.yml" in haystack -> "Apktool"
            "jadx" in haystack || "jadx-gui" in haystack -> "JADX"
            "ghidra" in haystack -> "Ghidra"
            "ida pro" in haystack || "ida database" in haystack -> "IDA"
            "frida" in haystack -> "Frida"
            "objection" in haystack -> "Objection"
            else -> "UNKNOWN"
        }
    }

    private fun record(name: String, format: String, tool: String, status: String, bytes: ByteArray,
                       at: String, entries: Int, warning: String, preview: String) =
        ExternalToolReportRecord(name.take(240), format, tool, status, bytes.size,
            sha256(bytes), at, entries, warning.take(500), preview.take(MAX_PREVIEW_CHARS))

    private fun preview(bytes: ByteArray) = String(bytes, Charsets.UTF_8).take(MAX_PREVIEW_CHARS)
    private fun isZip(bytes: ByteArray) = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()
    private fun extension(name: String) = name.substringAfterLast('.', "").uppercase().ifBlank { "UNKNOWN" }
    private fun isSupportedName(name: String) = extension(name) in setOf("TXT", "CSV", "JSON")
    private fun mimeFor(name: String) = when (extension(name)) { "JSON" -> "application/json"; "CSV" -> "text/csv"; else -> "text/plain" }
    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
