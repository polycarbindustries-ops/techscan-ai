package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class AssetCategorySummary(val category: String, val count: Int, val samplePaths: List<String>)
data class ApkAssetCategoryResult(
    val inspectedPaths: Int,
    val truncated: Boolean,
    val categories: List<AssetCategorySummary>,
    val report: String,
    val json: String
)

/** Classifies archive paths only; it does not decode or semantically inspect asset payloads. */
object ApkAssetCategoryAnalyzer {
    const val MAX_INPUT_PATHS = 20_000
    const val MAX_SAMPLES_PER_CATEGORY = 30

    private val extensions = mapOf(
        "IMAGE_TEXTURE" to setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "ktx", "ktx2", "astc", "pvr", "dds"),
        "MODEL_3D" to setOf("glb", "gltf", "obj", "fbx", "dae", "blend", "mesh", "3ds"),
        "AUDIO" to setOf("ogg", "mp3", "wav", "m4a", "aac", "flac", "opus", "mid", "midi"),
        "FONT" to setOf("ttf", "otf", "woff", "woff2"),
        "ANIMATION" to setOf("anim", "animator", "controller", "spine", "skel", "atlas"),
        "VIDEO" to setOf("mp4", "webm", "mov", "m4v", "avi"),
        "SHADER" to setOf("shader", "glsl", "vert", "frag", "spv", "cginc", "hlsl"),
        "LOCALIZATION" to setOf("strings", "po", "mo", "arb", "locres")
    )
    private val dataExtensions = setOf("json", "xml", "csv", "txt", "db", "sqlite", "dat", "bin", "bytes", "yaml", "yml", "properties")

    fun analyze(paths: List<String>): ApkAssetCategoryResult {
        val selected = paths.take(MAX_INPUT_PATHS)
        val counts = linkedMapOf<String, Int>()
        val samples = linkedMapOf<String, MutableList<String>>()
        selected.forEach { locator ->
            val archivePath = locator.substringAfter(':', locator)
            val lower = archivePath.lowercase()
            val extension = archivePath.substringAfterLast('.', "").lowercase()
            val category = when {
                listOf("/locales/", "/locale/", "/i18n/", "/languages/").any { it in lower } &&
                    (extension in dataExtensions || extension in extensions["LOCALIZATION"].orEmpty()) -> "LOCALIZATION"
                else -> extensions.entries.firstOrNull { extension in it.value }?.key
                    ?: if (extension in dataExtensions) "CONFIG_DATA" else "OTHER_PACKAGED_RESOURCE"
            }
            counts[category] = (counts[category] ?: 0) + 1
            val bucket = samples.getOrPut(category) { mutableListOf() }
            if (bucket.size < MAX_SAMPLES_PER_CATEGORY) bucket += locator
        }
        val categories = counts.entries.sortedBy { it.key }.map { (category, count) ->
            AssetCategorySummary(category, count, samples[category].orEmpty())
        }
        val json = JSONObject()
            .put("inspected_paths", selected.size)
            .put("input_paths_total", paths.size)
            .put("truncated", paths.size > MAX_INPUT_PATHS)
            .put("categories", JSONArray(categories.map { item -> JSONObject()
                .put("category", item.category)
                .put("count", item.count)
                .put("sample_paths", JSONArray(item.samplePaths)) }))
            .put("interpretation_limit", "Classification is based on archive path and extension only. It does not prove asset content, runtime use, game meaning, completeness or reuse rights.")
            .toString(2)
        val report = buildString {
            appendLine("[APK ASSET CATEGORY INVENTORY — PATH/EXTENSION HEURISTICS]")
            appendLine("Paths classified: ${selected.size} / ${paths.size}")
            appendLine("Input truncated: ${paths.size > MAX_INPUT_PATHS}")
            categories.forEach { item ->
                appendLine("${item.category}: ${item.count}")
                item.samplePaths.forEach { appendLine("  ${it}") }
                if (item.count > item.samplePaths.size) appendLine("  ... ${item.count - item.samplePaths.size} additional path(s) not shown")
            }
            appendLine("LIMITS: Categories are filename/extension hints only. A path does not prove payload format, semantic content, runtime use or completeness. Unknown extensions are retained as OTHER_PACKAGED_RESOURCE.")
        }
        return ApkAssetCategoryResult(selected.size, paths.size > MAX_INPUT_PATHS, categories, report, json)
    }
}
