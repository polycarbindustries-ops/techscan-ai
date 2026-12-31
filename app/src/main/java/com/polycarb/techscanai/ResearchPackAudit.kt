package com.polycarb.techscanai

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class ResearchPackAuditResult(val ready: Boolean, val archiveEntries: Int, val verifiedFiles: Int, val issues: List<String>, val report: String)

object ResearchPackAudit {
    const val MAX_ARCHIVE_BYTES = 64 * 1024 * 1024
    const val MAX_ARCHIVE_ENTRIES = 50
    const val MAX_ENTRY_BYTES = 32 * 1024 * 1024
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 96L * 1024 * 1024
    private val requiredFiles = setOf("FINAL_CHATGPT_REPORT.txt", "evidence.json", "evidence.csv", "chatgpt_master_prompt.txt", "deep_research_prompt.txt", "CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt")

    fun validate(archive: ByteArray): ResearchPackAuditResult {
        val issues = mutableListOf<String>()
        if (archive.isEmpty()) return result(0, 0, listOf("Archive is empty."))
        if (archive.size > MAX_ARCHIVE_BYTES) return result(0, 0, listOf("Archive exceeds the " + MAX_ARCHIVE_BYTES + "-byte safety limit."))
        val files = linkedMapOf<String, ByteArray>()
        var entriesSeen = 0
        var totalBytes = 0L
        try {
            ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entriesSeen++
                    if (entriesSeen > MAX_ARCHIVE_ENTRIES) return result(entriesSeen, 0, listOf("Archive entry count exceeds the " + MAX_ARCHIVE_ENTRIES + "-entry safety limit."))
                    if (entry.isDirectory) return result(entriesSeen, files.size, listOf("Directory entries are not accepted in the evidence bundle."))
                    if (!isSafePath(entry.name)) return result(entriesSeen, files.size, listOf("Unsafe archive path rejected: " + entry.name.take(160)))
                    if (files.containsKey(entry.name)) return result(entriesSeen, files.size, listOf("Duplicate archive entry: " + entry.name))
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var entryBytes = 0
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        entryBytes += count
                        totalBytes += count
                        if (entryBytes > MAX_ENTRY_BYTES) return result(entriesSeen, files.size, listOf("Entry exceeds per-file safety limit: " + entry.name))
                        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) return result(entriesSeen, files.size, listOf("Archive exceeds total uncompressed safety limit."))
                        output.write(buffer, 0, count)
                    }
                    files[entry.name] = output.toByteArray()
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            issues.add("ZIP could not be safely read: " + (e.message ?: e.javaClass.simpleName).take(180))
        }
        val manifestBytes = files["manifest.json"]
        if (manifestBytes == null) { issues.add("manifest.json is missing or unreadable."); return result(entriesSeen, 0, issues) }
        val manifest = try { JSONObject(decodeUtf8(manifestBytes)) } catch (_: Exception) {
            issues.add("manifest.json is not valid UTF-8 JSON."); return result(entriesSeen, 0, issues)
        }
        val listed = linkedMapOf<String, Pair<Int, String>>()
        try {
            val items = manifest.getJSONArray("bundle_contents")
            for (index in 0 until items.length()) {
                val item = items.getJSONObject(index)
                val path = item.getString("path")
                if (!isSafePath(path)) { issues.add("Manifest contains an unsafe path: " + path.take(160)); continue }
                if (path == "manifest.json") { issues.add("Manifest must not include its own hash entry."); continue }
                if (listed.containsKey(path)) { issues.add("Manifest contains duplicate path: " + path); continue }
                val expectedBytes = item.getInt("bytes")
                val expectedHash = item.getString("sha256")
                if (expectedBytes < 0) { issues.add("Manifest contains a negative byte size: " + path); continue }
                if (!Regex("(?i)^[a-f0-9]{64}$").matches(expectedHash)) { issues.add("Manifest contains an invalid SHA-256 value: " + path); continue }
                listed[path] = expectedBytes to expectedHash
            }
        } catch (_: Exception) { issues.add("Manifest bundle_contents is missing or malformed.") }
        val payloadPaths = files.keys - "manifest.json"
        val unlisted = payloadPaths - listed.keys
        val missing = listed.keys - payloadPaths
        if (unlisted.isNotEmpty()) issues.add("Unlisted archive payload file(s): " + unlisted.take(5).joinToString())
        if (missing.isNotEmpty()) issues.add("Manifest references missing file(s): " + missing.take(5).joinToString())
        var verified = 0
        listed.forEach { (path, expected) ->
            val data = files[path] ?: return@forEach
            when {
                data.size != expected.first -> issues.add("Byte-size mismatch: " + path)
                sha256(data) != expected.second -> issues.add("SHA-256 mismatch: " + path)
                else -> verified++
            }
        }
        val absent = requiredFiles - files.keys
        if (absent.isNotEmpty()) issues.add("Required ChatGPT upload file(s) missing: " + absent.sorted().joinToString())
        requiredFiles.filter { it.endsWith(".txt") }.forEach { path ->
            files[path]?.let { bytes -> try { decodeUtf8(bytes) } catch (_: Exception) { issues.add("Required TXT file is not valid UTF-8: " + path) } }
        }
        files["evidence.json"]?.let { bytes -> try { JSONObject(decodeUtf8(bytes)) } catch (_: Exception) { issues.add("evidence.json is not valid UTF-8 JSON.") } }
        files["CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt"]?.let { bytes ->
            try {
                val dossier = decodeUtf8(bytes)
                val jsonStart = dossier.indexOf(ChatGptDossierBuilder.JSON_START)
                val jsonEnd = dossier.indexOf(ChatGptDossierBuilder.JSON_END)
                if (jsonStart < 0 || jsonEnd <= jsonStart) issues.add("Single-file dossier JSON appendix markers are missing or out of order.")
                else {
                    val jsonText = dossier.substring(jsonStart + ChatGptDossierBuilder.JSON_START.length, jsonEnd).trim()
                    val root = JSONObject(jsonText)
                    val app = root.optJSONObject("app")
                    if (app == null || listOf("name", "package", "version").any { app.optString(it).isBlank() }) {
                        issues.add("Single-file dossier JSON appendix lacks complete app identity.")
                    }
                    if (root.optJSONObject("evidence_ledger") == null || root.optJSONObject("research_completeness") == null ||
                        root.optString("full_text_report").isBlank()) {
                        issues.add("Single-file dossier JSON appendix is missing core evidence sections.")
                    }
                }
            } catch (_: Exception) { issues.add("Single-file reconstruction dossier is not valid UTF-8 or contains invalid JSON appendix.") }
        }
        if (manifest.optString("schema_version") != "1.0") issues.add("Manifest schema_version is missing or unsupported.")
        val screenshot = manifest.optJSONObject("screenshot")
        if (screenshot?.optBoolean("included", false) == true) {
            val screenshotPath = screenshot.optString("path")
            val screenshotBytes = files[screenshotPath]
            if (!isSafePath(screenshotPath)) issues.add("Screenshot manifest path is unsafe.")
            else if (screenshotBytes == null) issues.add("Screenshot manifest references a missing file.")
            else {
                if (screenshot.optInt("bytes", -1) != screenshotBytes.size) issues.add("Screenshot metadata byte-size mismatch.")
                if (screenshot.optString("sha256") != sha256(screenshotBytes)) issues.add("Screenshot metadata SHA-256 mismatch.")
                if (!listed.containsKey(screenshotPath)) issues.add("Screenshot file is not included in bundle_contents.")
            }
        }
        return result(entriesSeen, verified, issues)
    }

    private fun result(entries: Int, verified: Int, issues: List<String>): ResearchPackAuditResult {
        val ready = issues.isEmpty()
        val report = buildString {
            appendLine("TECHSCAN AI — RESEARCH PACK INTEGRITY AUDIT")
            appendLine("Upload structure ready: " + if (ready) "YES" else "NO")
            appendLine("Structural/hash integrity: " + if (ready) "PASS" else "FAIL")
            appendLine("Archive entries observed: " + entries)
            appendLine("Payload files hash-verified: " + verified)
            appendLine("Issues: " + issues.size)
            if (issues.isEmpty()) appendLine("All required upload files, manifest paths, byte sizes and SHA-256 hashes passed structural checks.")
            else issues.forEachIndexed { index, issue -> appendLine((index + 1).toString() + ". " + issue) }
            appendLine()
            appendLine("This audit checks package structure and byte integrity only. It does not validate factual accuracy, source authenticity, copyright/licence rights, completeness of app understanding or ChatGPT platform upload limits.")
        }
        return ResearchPackAuditResult(ready, entries, verified, issues, report)
    }

    private fun isSafePath(path: String): Boolean = path.isNotBlank() && !path.startsWith("/") &&
        !path.contains(92.toChar()) && path.split('/').none { it.isBlank() || it == "." || it == ".." }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun decodeUtf8(bytes: ByteArray): String = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()
}
