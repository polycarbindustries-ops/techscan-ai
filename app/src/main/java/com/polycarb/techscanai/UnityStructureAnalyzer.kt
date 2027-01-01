package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.zip.ZipFile

data class UnityArtifactRecord(
    val apkRole: String,
    val path: String,
    val declaredBytes: Long,
    val crc32: Long,
    val sha256: String?,
    val hashStatus: String
)

data class UnityStructureResult(
    val containersInspected: Int,
    val entriesInspected: Int,
    val skippedContainers: Int,
    val truncatedContainers: Int,
    val indicators: List<String>,
    val managedAssemblies: List<String>,
    val artifacts: List<UnityArtifactRecord>,
    val report: String,
    val json: String
)

/** Read-only, bounded Unity packaging fingerprint and byte-identity inventory; no game semantics are inferred. */
object UnityStructureAnalyzer {
    const val MAX_ENTRIES_PER_CONTAINER = 10_000
    const val MAX_RECORDED_PATHS = 300
    const val MAX_HASH_BYTES_PER_FILE = 16L * 1024 * 1024
    const val MAX_TOTAL_HASH_BYTES = 64L * 1024 * 1024
    private val unityPatterns = listOf(
        Regex("(?i)^assets/bin/data/(globalgamemanagers|resources\\.assets|sharedassets[0-9]+\\.assets|level[0-9]+|boot\\.config)$"),
        Regex("(?i)^assets/bin/data/(scriptingassemblies|runtimeinitializeonloads)\\.json$"),
        Regex("(?i)^assets/config/(localadconfig|test)\\.json$"),
        Regex("(?i)^assets/bin/data/managed/.*\\.dll$"),
        Regex("(?i)^assets/bin/data/(il2cpp_data/metadata|managed/metadata)/global-metadata\\.dat$"),
        Regex("(?i)^assets/bin/data/.*\\.(ab|assetbundle|bundle|unity3d)$"),
        Regex("(?i)^lib/[^/]+/libunity\\.so$"),
        Regex("(?i)^lib/[^/]+/libil2cpp\\.so$"),
        Regex("(?i)unityplayeractivity")
    )
    private val managedPattern = Regex("(?i)^assets/bin/data/managed/.*\\.dll$")
    private val configPattern = Regex("(?i)^(assets/bin/data/(scriptingassemblies|runtimeinitializeonloads)\\.json|assets/bin/data/boot\\.config|assets/config/(localadconfig|test)\\.json)$")
    private val bundlePattern = Regex("(?i)^assets/bin/data/.*\\.(ab|assetbundle|bundle|unity3d)$")

    fun analyze(baseApkPath: String, splitApkPaths: List<String> = emptyList()): UnityStructureResult {
        val containers = listOf("base" to baseApkPath) + splitApkPaths.mapIndexed { i, path -> "split-${i + 1}" to path }
        val indicators = linkedSetOf<String>()
        val assemblies = linkedSetOf<String>()
        val candidates = linkedMapOf<String, Triple<String, Long, Long>>()
        var inspectedContainers = 0
        var inspectedEntries = 0
        var skipped = 0
        var truncated = 0

        containers.forEach { (role, path) ->
            if (path.isBlank()) { skipped++; return@forEach }
            try {
                ZipFile(path).use { zip ->
                    inspectedContainers++
                    val entries = zip.entries()
                    var count = 0
                    while (entries.hasMoreElements() && count < MAX_ENTRIES_PER_CONTAINER) {
                        val entry = entries.nextElement()
                        count++
                        inspectedEntries++
                        if (entry.isDirectory) continue
                        val normalized = entry.name.replace('\\', '/')
                        val isIndicator = unityPatterns.any { it.matches(normalized) }
                        val isAssembly = managedPattern.matches(normalized)
                        if (isIndicator && indicators.size < MAX_RECORDED_PATHS) indicators.add("$role:$normalized")
                        if (isAssembly && assemblies.size < MAX_RECORDED_PATHS) assemblies.add("$role:$normalized")
                        if ((isIndicator || isAssembly) && candidates.size < MAX_RECORDED_PATHS) {
                            candidates["$role:$normalized"] = Triple(path, entry.size, entry.crc)
                        }
                    }
                    if (entries.hasMoreElements()) truncated++
                }
            } catch (_: Exception) { skipped++ }
        }

        var totalHashedBytes = 0L
        val artifacts = candidates.map { (key, metadata) ->
            val role = key.substringBefore(':')
            val entryPath = key.substringAfter(':')
            val (apkPath, declaredBytes, crc) = metadata
            if (declaredBytes > MAX_HASH_BYTES_PER_FILE) {
                UnityArtifactRecord(role, entryPath, declaredBytes, crc, null, "SKIPPED_FILE_SIZE_LIMIT")
            } else if (totalHashedBytes >= MAX_TOTAL_HASH_BYTES) {
                UnityArtifactRecord(role, entryPath, declaredBytes, crc, null, "SKIPPED_TOTAL_HASH_BUDGET")
            } else {
                try {
                    ZipFile(apkPath).use { zip ->
                        val entry = zip.getEntry(entryPath)
                            ?: return@use UnityArtifactRecord(role, entryPath, declaredBytes, crc, null, "ENTRY_NOT_FOUND_ON_REOPEN")
                        val digest = MessageDigest.getInstance("SHA-256")
                        var fileBytes = 0L
                        var exceeded = false
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                fileBytes += read
                                if (fileBytes > MAX_HASH_BYTES_PER_FILE || totalHashedBytes + fileBytes > MAX_TOTAL_HASH_BYTES) {
                                    exceeded = true
                                    break
                                }
                                digest.update(buffer, 0, read)
                            }
                        }
                        if (exceeded) {
                            val consumed = fileBytes.coerceAtMost(MAX_HASH_BYTES_PER_FILE)
                            totalHashedBytes = (totalHashedBytes + consumed).coerceAtMost(MAX_TOTAL_HASH_BYTES)
                            UnityArtifactRecord(role, entryPath, declaredBytes, crc, null, "SKIPPED_STREAM_SIZE_LIMIT")
                        } else {
                            totalHashedBytes += fileBytes
                            UnityArtifactRecord(role, entryPath, declaredBytes, crc,
                                digest.digest().joinToString("") { "%02x".format(it) }, "SHA256_VERIFIED_BYTES")
                        }
                    } ?: UnityArtifactRecord(role, entryPath, declaredBytes, crc, null, "ENTRY_NOT_FOUND_ON_REOPEN")
                } catch (_: Exception) {
                    UnityArtifactRecord(role, entryPath, declaredBytes, crc, null, "HASH_READ_FAILED")
                }
            }
        }

        val configPaths = indicators.filter { configPattern.matches(it.substringAfter(":")) }
        val assetBundlePaths = indicators.filter { bundlePattern.matches(it.substringAfter(":")) }
        val engineStatus = when {
            indicators.isEmpty() -> "NO_KNOWN_UNITY_PATHS_FOUND"
            indicators.any { it.contains("globalgamemanagers", true) || it.contains("libunity.so", true) || it.contains("global-metadata.dat", true) } -> "UNITY_INDICATORS_FOUND"
            else -> "POSSIBLE_UNITY_INDICATORS_FOUND"
        }
        val artifactJson = JSONArray(artifacts.map { item -> JSONObject()
            .put("apk_role", item.apkRole).put("path", item.path)
            .put("declared_bytes", item.declaredBytes).put("crc32", item.crc32)
            .put("sha256", item.sha256 ?: JSONObject.NULL).put("hash_status", item.hashStatus)
        })
        val json = JSONObject().put("schema_version", "1.1")
            .put("engine_fingerprint_status", engineStatus)
            .put("containers_inspected", inspectedContainers)
            .put("entries_inspected", inspectedEntries)
            .put("skipped_containers", skipped)
            .put("truncated_containers", truncated)
            .put("indicator_paths", JSONArray(indicators.toList()))
            .put("managed_assembly_paths", JSONArray(assemblies.toList()))
            .put("unity_configuration_paths", JSONArray(configPaths))
            .put("asset_bundle_paths", JSONArray(assetBundlePaths))
            .put("semantic_parsing_status", "NOT_PERFORMED_INVENTORY_ONLY")
            .put("artifact_byte_identity", artifactJson)
            .put("hash_budget", JSONObject()
                .put("max_bytes_per_file", MAX_HASH_BYTES_PER_FILE)
                .put("max_total_bytes", MAX_TOTAL_HASH_BYTES)
                .put("bytes_hashed", totalHashedBytes))
            .put("interpretation", "Paths, sizes and CRC values are ZIP metadata. SHA-256 identifies the exact bytes read. Engine identity remains a probable fingerprint; file presence does not prove runtime use or expose game rules.")
        val report = buildString {
            appendLine("TECHSCAN AI — UNITY PACKAGE STRUCTURE FINGERPRINT")
            appendLine("Status: $engineStatus")
            appendLine("APK containers inspected: $inspectedContainers")
            appendLine("ZIP entries inspected: $inspectedEntries")
            appendLine("Containers skipped: $skipped")
            appendLine("Containers truncated at $MAX_ENTRIES_PER_CONTAINER entries: $truncated")
            appendLine("Unity indicator paths recorded: ${indicators.size}")
            appendLine("Managed assembly paths recorded: ${assemblies.size}")
            appendLine("Unity configuration paths recorded: ${configPaths.size} (content parsing NOT_PERFORMED)")
            appendLine("AssetBundle paths recorded: ${assetBundlePaths.size} (bundle parsing NOT_PERFORMED)")
            appendLine("Artifact metadata records: ${artifacts.size}")
            appendLine("Bytes SHA-256 hashed: $totalHashedBytes (per-file cap $MAX_HASH_BYTES_PER_FILE; total cap $MAX_TOTAL_HASH_BYTES)")
            appendLine()
            appendLine("[DIRECTLY OBSERVED PATH INDICATORS]")
            if (indicators.isEmpty()) appendLine("No recognized Unity path indicator found within inspected bounds; this does not prove Unity is absent.")
            else indicators.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[MANAGED ASSEMBLY PATHS — NOT DECOMPILED]")
            if (assemblies.isEmpty()) appendLine("No Managed/*.dll paths were observed within inspected bounds.")
            else assemblies.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[UNITY CONFIGURATION FILE PATHS — INVENTORY ONLY]")
            if (configPaths.isEmpty()) appendLine("No recognized Unity configuration paths found within inspected bounds.")
            else configPaths.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[ASSETBUNDLE PATHS — INVENTORY ONLY]")
            if (assetBundlePaths.isEmpty()) appendLine("No recognized AssetBundle paths found within inspected bounds.")
            else assetBundlePaths.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[UNITY ARTIFACT BYTE IDENTITY]")
            artifacts.forEach { item ->
                appendLine("- ${item.apkRole}:${item.path} | bytes=${item.declaredBytes} | crc32=${item.crc32} | sha256=${item.sha256 ?: "NOT_HASHED"} | ${item.hashStatus}")
            }
            appendLine()
            appendLine("[LIMITATIONS]")
            appendLine("This remains a bounded ZIP inventory and byte-identity pass. Unity configuration and AssetBundle files are identified by path only; their contents, serialized assets, scenes, prefabs, textures, meshes, animation controllers, scripts, IL2CPP metadata tables, game rules and runtime object graphs are not parsed.")
            appendLine("Managed DLL path presence and hashes do not reveal source code or prove the assembly is active. No code is executed, decrypted or bypassed.")
            appendLine("Exact gameplay, UI navigation, multiplayer/server behavior and original project structure remain UNKNOWN unless supported by separate authorized evidence.")
        }
        return UnityStructureResult(inspectedContainers, inspectedEntries, skipped, truncated,
            indicators.toList(), assemblies.toList(), artifacts, report, json.toString(2))
    }
}
