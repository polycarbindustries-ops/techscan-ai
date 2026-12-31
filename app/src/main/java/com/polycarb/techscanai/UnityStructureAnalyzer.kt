package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipFile

data class UnityStructureResult(
    val containersInspected: Int,
    val entriesInspected: Int,
    val skippedContainers: Int,
    val truncatedContainers: Int,
    val indicators: List<String>,
    val managedAssemblies: List<String>,
    val report: String,
    val json: String
)

/** Read-only, bounded Unity packaging fingerprint. It records paths, not game semantics. */
object UnityStructureAnalyzer {
    const val MAX_ENTRIES_PER_CONTAINER = 10_000
    const val MAX_RECORDED_PATHS = 300
    private val unityPatterns = listOf(
        Regex("(?i)^assets/bin/data/(globalgamemanagers|resources\\.assets|sharedassets[0-9]+\\.assets|level[0-9]+|boot\\.config)$"),
        Regex("(?i)^assets/bin/data/managed/.*\\.dll$"),
        Regex("(?i)^assets/bin/data/(il2cpp_data/metadata|managed/metadata)/global-metadata\\.dat$"),
        Regex("(?i)^assets/bin/data/.*\\.(bundle|unity3d)$"),
        Regex("(?i)^lib/[^/]+/libunity\\.so$"),
        Regex("(?i)^lib/[^/]+/libil2cpp\\.so$"),
        Regex("(?i)unityplayeractivity")
    )
    private val managedPattern = Regex("(?i)^assets/bin/data/managed/.*\\.dll$")

    fun analyze(baseApkPath: String, splitApkPaths: List<String> = emptyList()): UnityStructureResult {
        val containers = listOf("base" to baseApkPath) + splitApkPaths.mapIndexed { i, path -> "split-${i + 1}" to path }
        val indicators = linkedSetOf<String>()
        val assemblies = linkedSetOf<String>()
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
                        if (unityPatterns.any { it.containsMatchIn(normalized) } && indicators.size < MAX_RECORDED_PATHS) {
                            indicators.add("$role:$normalized")
                        }
                        if (managedPattern.matches(normalized) && assemblies.size < MAX_RECORDED_PATHS) {
                            assemblies.add("$role:$normalized")
                        }
                    }
                    if (entries.hasMoreElements()) truncated++
                }
            } catch (_: Exception) { skipped++ }
        }
        val engineStatus = when {
            indicators.isEmpty() -> "NO_KNOWN_UNITY_PATHS_FOUND"
            indicators.any { it.contains("globalgamemanagers", true) || it.contains("libunity.so", true) || it.contains("global-metadata.dat", true) } -> "UNITY_INDICATORS_FOUND"
            else -> "POSSIBLE_UNITY_INDICATORS_FOUND"
        }
        val json = JSONObject().put("schema_version", "1.0")
            .put("engine_fingerprint_status", engineStatus)
            .put("containers_inspected", inspectedContainers)
            .put("entries_inspected", inspectedEntries)
            .put("skipped_containers", skipped)
            .put("truncated_containers", truncated)
            .put("indicator_paths", JSONArray(indicators.toList()))
            .put("managed_assembly_paths", JSONArray(assemblies.toList()))
            .put("interpretation", "Paths are directly observed ZIP entries. Engine identity is a probable fingerprint; file presence does not prove runtime use or expose game rules.")
        val report = buildString {
            appendLine("TECHSCAN AI — UNITY PACKAGE STRUCTURE FINGERPRINT")
            appendLine("Status: $engineStatus")
            appendLine("APK containers inspected: $inspectedContainers")
            appendLine("ZIP entries inspected: $inspectedEntries")
            appendLine("Containers skipped: $skipped")
            appendLine("Containers truncated at $MAX_ENTRIES_PER_CONTAINER entries: $truncated")
            appendLine("Unity indicator paths recorded: ${indicators.size}")
            appendLine("Managed assembly paths recorded: ${assemblies.size}")
            appendLine()
            appendLine("[DIRECTLY OBSERVED PATH INDICATORS]")
            if (indicators.isEmpty()) appendLine("No recognized Unity path indicator found within inspected bounds; this does not prove Unity is absent.")
            else indicators.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[MANAGED ASSEMBLY PATHS — NOT DECOMPILED]")
            if (assemblies.isEmpty()) appendLine("No Managed/*.dll paths were observed within inspected bounds.")
            else assemblies.forEach { appendLine("- $it") }
            appendLine()
            appendLine("[LIMITATIONS]")
            appendLine("This is a bounded ZIP-path fingerprint only. It does not parse Unity serialized assets, scenes, prefabs, bundles, textures, meshes, animation controllers, scripts, IL2CPP metadata, game rules or runtime object graphs.")
            appendLine("Managed DLL path presence does not reveal source code or prove the assembly is active. No code is executed, decrypted or bypassed.")
            appendLine("Exact gameplay, UI navigation, multiplayer/server behavior and original project structure remain UNKNOWN unless supported by separate authorized evidence.")
        }
        return UnityStructureResult(inspectedContainers, inspectedEntries, skipped, truncated, indicators.toList(), assemblies.toList(), report, json.toString(2))
    }
}
