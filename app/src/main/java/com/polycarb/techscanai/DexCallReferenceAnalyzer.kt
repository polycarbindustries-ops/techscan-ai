package com.polycarb.techscanai

import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.MethodReference
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile

data class DexCallEdge(
    val dexPath: String,
    val caller: String,
    val callee: String,
    val opcode: String,
    val codeOffset: Int
)

data class DexCallReferenceResult(
    val dexFilesParsed: Int,
    val methodsInspected: Int,
    val edges: List<DexCallEdge>,
    val skipped: Int,
    val truncated: Boolean,
    val json: JSONObject,
    val report: String
)

/**
 * Bounded static index of explicit DEX method-invocation references.
 * It records encoded references only; it does not execute code or resolve runtime dispatch.
 */
object DexCallReferenceAnalyzer {
    const val MAX_DEX_BYTES = 16 * 1024 * 1024
    const val MAX_TOTAL_DEX_BYTES = 32 * 1024 * 1024
    const val MAX_METHODS = 5_000
    const val MAX_EDGES = 15_000
    const val MAX_REPORT_EDGES = 1_500

    fun analyze(baseApk: String, splitApks: List<String>): DexCallReferenceResult {
        val edges = linkedMapOf<String, DexCallEdge>()
        var dexCount = 0
        var methods = 0
        var skipped = 0
        var totalBytes = 0
        var truncated = false
        val inputs = listOf("base" to baseApk) + splitApks.mapIndexed { index, path -> "split-${index + 1}" to path }
        for ((role, path) in inputs) {
            if (methods >= MAX_METHODS || edges.size >= MAX_EDGES || totalBytes >= MAX_TOTAL_DEX_BYTES) {
                truncated = true
                break
            }
            try {
                ZipFile(path).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.matches(Regex(""".*classes(\\d*)\\.dex"""))) continue
                        if (methods >= MAX_METHODS || edges.size >= MAX_EDGES || totalBytes >= MAX_TOTAL_DEX_BYTES) {
                            truncated = true
                            break
                        }
                        if (entry.size !in 112..MAX_DEX_BYTES.toLong()) {
                            skipped++
                            continue
                        }
                        val limit = minOf(MAX_DEX_BYTES, MAX_TOTAL_DEX_BYTES - totalBytes)
                        val bytes = zip.getInputStream(entry).use { readBounded(it, limit) }
                        if (bytes == null) {
                            skipped++
                            continue
                        }
                        totalBytes += bytes.size
                        try {
                            val dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), ByteArrayInputStream(bytes))
                            dexCount++
                            for (classDef in dex.classes) {
                                for (method in classDef.methods) {
                                    if (methods >= MAX_METHODS || edges.size >= MAX_EDGES) {
                                        truncated = true
                                        break
                                    }
                                    methods++
                                    val impl = method.implementation ?: continue
                                    val caller = "${classDef.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
                                    var offset = 0
                                    for (instruction in impl.instructions) {
                                        if (instruction.opcode.name.startsWith("INVOKE")) {
                                            val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                                            if (ref != null) {
                                                val callee = "${ref.definingClass}->${ref.name}(${ref.parameterTypes.joinToString("")})${ref.returnType}"
                                                val edge = DexCallEdge(role + ":" + entry.name, caller, callee, instruction.opcode.name, offset)
                                                val key = edge.dexPath + "|" + edge.caller + "|" + edge.callee + "|" + edge.opcode + "|" + edge.codeOffset
                                                if (edges.size < MAX_EDGES) edges.putIfAbsent(key, edge) else truncated = true
                                            }
                                        }
                                        offset += instruction.codeUnits
                                    }
                                }
                                if (truncated && (methods >= MAX_METHODS || edges.size >= MAX_EDGES)) break
                            }
                        } catch (_: Exception) { skipped++ }
                    }
                }
            } catch (_: Exception) { skipped++ }
        }
        return buildResult(dexCount, methods, edges.values.toList(), skipped, truncated)
    }

    fun buildResult(
        dexFilesParsed: Int,
        methodsInspected: Int,
        inputEdges: List<DexCallEdge>,
        skipped: Int = 0,
        truncated: Boolean = false
    ): DexCallReferenceResult {
        val edges = inputEdges.distinctBy { listOf(it.dexPath, it.caller, it.callee, it.opcode, it.codeOffset).joinToString("|") }.take(MAX_EDGES)
        val report = buildString {
            appendLine("TECHSCAN AI — STATIC DEX CALL-REFERENCE INDEX")
            appendLine("DEX files parsed: $dexFilesParsed | methods inspected: $methodsInspected")
            appendLine("Explicit method-reference edges: ${edges.size} | skipped: $skipped | truncated: $truncated")
            appendLine("The index records encoded invoke references, not proven runtime execution or complete call paths.")
            appendLine()
            edges.take(MAX_REPORT_EDGES).forEachIndexed { index, edge ->
                appendLine("${index + 1}. [${edge.opcode}] ${edge.caller} -> ${edge.callee}")
                appendLine("   DEX: ${edge.dexPath} | code-unit offset: ${edge.codeOffset}")
            }
            if (edges.size > MAX_REPORT_EDGES) appendLine("${edges.size - MAX_REPORT_EDGES} additional edges are retained in structured JSON but omitted from this text preview.")
            appendLine()
            appendLine("LIMITATIONS: virtual/interface dispatch targets may differ at runtime; reflection, JNI, dynamic loading, callbacks, generated code, obfuscation and native calls may be unresolved. An encoded reference does not prove the callee runs. This is not a compiler-accurate call graph, vulnerability verdict, source recovery or server map. No code is executed and no network endpoints are contacted.")
        }
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("status", if (truncated || skipped > 0) "PARTIAL_STATIC_REFERENCE_INDEX" else "STATIC_REFERENCE_INDEXED")
            .put("dex_files_parsed", dexFilesParsed)
            .put("methods_inspected", methodsInspected)
            .put("edge_count", edges.size)
            .put("unique_callers", edges.map { it.caller }.distinct().size)
            .put("unique_callees", edges.map { it.callee }.distinct().size)
            .put("skipped", skipped)
            .put("truncated", truncated || inputEdges.size > MAX_EDGES)
            .put("edges", JSONArray(edges.map { edge ->
                JSONObject().put("dex_path", edge.dexPath).put("caller", edge.caller)
                    .put("callee", edge.callee).put("opcode", edge.opcode)
                    .put("code_unit_offset", edge.codeOffset)
                    .put("status", "STATIC_REFERENCE_NOT_RUNTIME_PROOF")
            }))
            .put("limitations", "Encoded DEX invoke references only; not runtime execution, complete call graph, or proof of behavior.")
        return DexCallReferenceResult(dexFilesParsed, methodsInspected, edges, skipped, truncated || inputEdges.size > MAX_EDGES, json, report)
    }

    private fun readBounded(input: java.io.InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val remaining = limit - out.size()
            val count = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (count < 0) return out.toByteArray()
            if (count > remaining) return null
            out.write(buffer, 0, count)
        }
    }
}
