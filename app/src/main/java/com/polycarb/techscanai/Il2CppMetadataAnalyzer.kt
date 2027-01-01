package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile

data class Il2CppMetadataResult(val status: String, val filesFound: Int, val report: String, val json: String)

/** Bounded read-only validation of the IL2CPP metadata header; does not decode tables or recover code. */
object Il2CppMetadataAnalyzer {
    const val MAX_ENTRIES_PER_APK = 10_000
    const val MAX_FILE_BYTES = 16L * 1024 * 1024
    const val MAX_HEADER_PAIRS = 32
    private const val MAGIC = 0xFAB11BAF.toInt()

    fun analyze(baseApkPath: String, splitApkPaths: List<String> = emptyList()): Il2CppMetadataResult {
        val containers = listOf("base" to baseApkPath) + splitApkPaths.mapIndexed { i, path -> "split-${i + 1}" to path }
        val records = mutableListOf<JSONObject>()
        var skipped = 0
        var truncatedContainers = 0
        containers.forEach { (role, path) ->
            if (path.isBlank()) { skipped++; return@forEach }
            try {
                ZipFile(path).use { zip ->
                    val entries = zip.entries()
                    var count = 0
                    while (entries.hasMoreElements() && count < MAX_ENTRIES_PER_APK) {
                        val entry = entries.nextElement()
                        count++
                        if (entry.isDirectory || !entry.name.substringAfterLast('/').equals("global-metadata.dat", true)) continue
                        if (entry.size < 8 || entry.size > MAX_FILE_BYTES) {
                            records += JSONObject().put("apk_role", role).put("path", entry.name)
                                .put("declared_bytes", entry.size).put("status", "SKIPPED_SIZE_LIMIT_OR_INVALID_SIZE")
                            continue
                        }
                        val header = ByteArray(8 + MAX_HEADER_PAIRS * 8)
                        var headerRead = 0
                        var totalRead = 0L
                        var tooLarge = false
                        val digest = MessageDigest.getInstance("SHA-256")
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                totalRead += n
                                if (totalRead > MAX_FILE_BYTES) { tooLarge = true; break }
                                digest.update(buffer, 0, n)
                                val copy = minOf(n, header.size - headerRead)
                                if (copy > 0) { System.arraycopy(buffer, 0, header, headerRead, copy); headerRead += copy }
                            }
                        }
                        if (tooLarge) {
                            records += JSONObject().put("apk_role", role).put("path", entry.name)
                                .put("declared_bytes", entry.size).put("status", "SKIPPED_STREAM_SIZE_LIMIT")
                            continue
                        }
                        if (headerRead < 8) continue
                        val bb = ByteBuffer.wrap(header, 0, headerRead).order(ByteOrder.LITTLE_ENDIAN)
                        val magic = bb.int
                        val version = bb.int
                        val headerPairs = JSONArray()
                        var validPairs = 0
                        var invalidPairs = 0
                        var emptyPairs = 0
                        var nonEmptyPairs = 0
                        var declaredTableBytes = 0L
                        val pairCount = minOf(MAX_HEADER_PAIRS, (headerRead - 8) / 8)
                        for (i in 0 until pairCount) {
                            val offset = bb.int
                            val size = bb.int
                            val end = offset.toLong() + size.toLong()
                            val empty = offset == 0 && size == 0
                            val valid = if (empty) true else
                                offset >= 8 && size > 0 && end >= offset.toLong() && end <= totalRead
                            if (empty) emptyPairs++ else {
                                nonEmptyPairs++
                                if (valid) declaredTableBytes += size.toLong()
                            }
                            if (valid) validPairs++ else invalidPairs++
                            if (!empty) headerPairs.put(JSONObject()
                                .put("index", i).put("offset", offset).put("size_bytes", size)
                                .put("range_end_exclusive", if (end >= 0) end else JSONObject.NULL)
                                .put("range_valid", valid))
                        }
                        val magicValid = magic == MAGIC
                        val supportedVersion = version in 16..100
                        val headerPlausible = magicValid && supportedVersion && pairCount >= 4 &&
                            invalidPairs == 0 && nonEmptyPairs > 0
                        records += JSONObject().put("apk_role", role).put("path", entry.name)
                            .put("declared_bytes", entry.size).put("actual_bytes_read", totalRead)
                            .put("size_matches_zip_entry", totalRead == entry.size)
                            .put("sha256", digest.digest().joinToString("") { "%02x".format(it) })
                            .put("magic_hex", "0x%08X".format(magic)).put("magic_valid", magicValid)
                            .put("metadata_version", version).put("metadata_version_supported_range", supportedVersion)
                            .put("header_bytes_read", headerRead).put("header_pairs_examined", pairCount)
                            .put("nonempty_table_ranges", headerPairs).put("nonempty_pairs", nonEmptyPairs)
                            .put("empty_pairs", emptyPairs).put("valid_pairs", validPairs)
                            .put("invalid_pairs", invalidPairs).put("declared_table_bytes_sum", declaredTableBytes)
                            .put("status", when {
                                !magicValid -> "INVALID_MAGIC"
                                !supportedVersion -> "UNSUPPORTED_METADATA_VERSION"
                                totalRead != entry.size -> "ACTUAL_SIZE_MISMATCH"
                                !headerPlausible -> "HEADER_UNCONFIRMED"
                                else -> "HEADER_STRUCTURALLY_PLAUSIBLE"
                            })
                    }
                    if (entries.hasMoreElements()) truncatedContainers++
                }
            } catch (_: Exception) { skipped++ }
        }
        val validated = records.count { it.optString("status") == "HEADER_STRUCTURALLY_PLAUSIBLE" }
        val status = when {
            records.isEmpty() -> if (skipped > 0 || truncatedContainers > 0) "PARTIAL" else "NOT_FOUND"
            validated > 0 && records.any { it.optString("status") != "HEADER_STRUCTURALLY_PLAUSIBLE" } -> "PARTIAL"
            validated > 0 -> "COMPLETED"
            else -> "UNKNOWN"
        }
        val report = buildString {
            appendLine("TECHSCAN AI — IL2CPP METADATA HEADER INSPECTION")
            appendLine("Status: $status | files found: ${records.size} | structurally plausible headers: $validated")
            records.forEach { item ->
                appendLine("- ${item.optString("apk_role")}:${item.optString("path")} | ${item.optString("status")} | version=${item.opt("metadata_version") ?: "UNKNOWN"} | bytes=${item.opt("declared_bytes")}")
                if (item.has("invalid_pairs")) appendLine("  Header pairs: valid=${item.optInt("valid_pairs")} invalid=${item.optInt("invalid_pairs")} examined=${item.optInt("header_pairs_examined")}")
            }
            appendLine("Containers skipped: $skipped | truncated: $truncatedContainers")
            appendLine("LIMITATIONS: Header validation only. No metadata table decoding, type/method reconstruction, native disassembly, decryption, IL2CPP runtime analysis, source recovery, or gameplay inference is performed. Header layout varies by Unity metadata version; structurally plausible does not prove every table is valid.")
        }
        val json = JSONObject().put("schema_version", "1.0").put("status", status)
            .put("files_found", records.size).put("validated_headers", validated)
            .put("skipped_containers", skipped).put("truncated_containers", truncatedContainers)
            .put("files", JSONArray(records))
            .put("limits", JSONObject().put("max_entries_per_apk", MAX_ENTRIES_PER_APK).put("max_file_bytes", MAX_FILE_BYTES).put("max_header_pairs", MAX_HEADER_PAIRS))
            .toString(2)
        return Il2CppMetadataResult(status, records.size, report, json)
    }
}
