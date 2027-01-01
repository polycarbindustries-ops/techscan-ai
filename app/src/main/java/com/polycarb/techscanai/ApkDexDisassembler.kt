package com.polycarb.techscanai

import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.instruction.WideLiteralInstruction
import org.jf.dexlib2.util.ReferenceUtil
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile

data class DexDisassemblyResult(
    val dexFilesParsed: Int,
    val classesRead: Int,
    val methodsRead: Int,
    val instructionsRead: Int,
    val skipped: Int,
    val truncated: Boolean,
    val report: String
)

/** Bounded, read-only DEX structural inspection and Smali-like instruction listing. */
object ApkDexDisassembler {
    private const val MAX_DEX_BYTES = 24 * 1024 * 1024
    private const val MAX_TOTAL_DEX_BYTES = 48 * 1024 * 1024
    private const val MAX_CLASSES = 1200
    private const val MAX_METHODS = 6000
    private const val MAX_FIELDS = 20000
    private const val MAX_INSTRUCTIONS = 60000
    private const val MAX_INSTRUCTIONS_PER_METHOD = 100

    fun analyze(baseApk: String, splitApks: List<String>): DexDisassemblyResult {
        var dexFiles = 0
        var classes = 0
        var methods = 0
        var fields = 0
        var instructions = 0
        var skipped = 0
        var totalBytes = 0
        var truncated = false
        val report = StringBuilder()
        report.appendLine("[DEX STRUCTURE AND BOUNDED SMALI-LIKE LISTING — READ ONLY]")
        report.appendLine("This is static bytecode inspection, not original Java/Kotlin source recovery.")
        val inputs = listOf("base" to baseApk) + splitApks.mapIndexed { index, path -> "split-${index + 1}" to path }

        for ((role, apkPath) in inputs) {
            if (classes >= MAX_CLASSES || methods >= MAX_METHODS || fields >= MAX_FIELDS || instructions >= MAX_INSTRUCTIONS ||
                totalBytes >= MAX_TOTAL_DEX_BYTES) {
                truncated = true
                break
            }
            try {
                ZipFile(apkPath).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.matches(Regex(""".*classes(\d*)\.dex"""))) continue
                        if (classes >= MAX_CLASSES || methods >= MAX_METHODS || fields >= MAX_FIELDS || instructions >= MAX_INSTRUCTIONS ||
                            totalBytes >= MAX_TOTAL_DEX_BYTES) {
                            truncated = true
                            break
                        }
                        val allowed = minOf(MAX_DEX_BYTES, MAX_TOTAL_DEX_BYTES - totalBytes)
                        if (entry.size !in 112..allowed.toLong()) {
                            skipped++
                            report.appendLine("SKIPPED | $role:${entry.name} | size outside configured DEX bounds (${entry.size} bytes)")
                            continue
                        }
                        val bytes = zip.getInputStream(entry).use { readBounded(it, allowed) }
                        if (bytes == null) {
                            skipped++
                            continue
                        }
                        totalBytes += bytes.size
                        try {
                            val dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), ByteArrayInputStream(bytes))
                            dexFiles++
                            report.appendLine()
                            report.appendLine("===== DEX: $role:${entry.name} | ${bytes.size} bytes | classes=${dex.classes.size} =====")
                            for (classDef in dex.classes) {
                                if (classes >= MAX_CLASSES || methods >= MAX_METHODS || instructions >= MAX_INSTRUCTIONS) {
                                    truncated = true
                                    break
                                }
                                classes++
                                report.appendLine()
                                report.appendLine(".class ${flags(classDef.accessFlags)} ${classDef.type}")
                                report.appendLine(".super ${classDef.superclass ?: "L<none>;"}")
                                classDef.interfaces.forEach { report.appendLine(".implements $it") }
                                classDef.sourceFile?.let { report.appendLine(".source \"" + safeText(it, 160) + "\"") }
                                appendAnnotations(report, "class", classDef.annotations)
                                classDef.fields.forEach { field ->
                                    if (fields >= MAX_FIELDS) { truncated = true } else {
                                        report.appendLine(".field ${flags(field.accessFlags)} ${field.name}:${field.type}")
                                        appendAnnotations(report, "field " + field.name, field.annotations)
                                        fields++
                                    }
                                }
                                for (method in classDef.methods) {
                                    if (methods >= MAX_METHODS || instructions >= MAX_INSTRUCTIONS) {
                                        truncated = true
                                        break
                                    }
                                    methods++
                                    val params = method.parameterTypes.joinToString("") { it.toString() }
                                    report.appendLine()
                                    report.appendLine(".method ${flags(method.accessFlags)} ${method.name}($params)${method.returnType}")
                                    method.parameters.forEachIndexed { index, parameter ->
                                        val parameterName = parameter.name?.let { safeText(it, 100) } ?: "<unnamed>"
                                        report.appendLine("    .param[" + index + "] " + parameterName + ":" + parameter.type)
                                        appendAnnotations(report, "parameter[" + index + "]", parameter.annotations, "    ")
                                    }
                                    appendAnnotations(report, "method " + method.name, method.annotations)
                                    val impl = method.implementation
                                    if (impl == null) {
                                        report.appendLine("    # no code body (abstract/native/extern)")
                                    } else {
                                        impl.tryBlocks.forEach { block ->
                                            report.appendLine("    .try start=" + block.startCodeAddress + " length=" + block.codeUnitCount)
                                            block.exceptionHandlers.forEach { handler ->
                                                report.appendLine("        .catch " + (handler.exceptionType ?: "Ljava/lang/Throwable;") + " -> " + handler.handlerCodeAddress)
                                            }
                                        }
                                        var offset = 0
                                        var methodCount = 0
                                        for (instruction in impl.instructions) {
                                            if (methodCount >= MAX_INSTRUCTIONS_PER_METHOD || instructions >= MAX_INSTRUCTIONS) {
                                                report.appendLine("    # instruction listing truncated by safety limit")
                                                truncated = true
                                                break
                                            }
                                            val detail = when (instruction) {
                                                is ReferenceInstruction -> " " + safeReference(instruction)
                                                is WideLiteralInstruction -> " # " + instruction.wideLiteral
                                                is NarrowLiteralInstruction -> " # " + instruction.narrowLiteral
                                                else -> ""
                                            }
                                            report.appendLine("    ${offset.toString(16).padStart(4, '0')}: ${instruction.opcode.name}$detail")
                                            offset += instruction.codeUnits
                                            methodCount++
                                            instructions++
                                        }
                                    }
                                    report.appendLine(".end method")
                                }
                            }
                        } catch (e: Exception) {
                            skipped++
                            report.appendLine("PARSE WARNING | $role:${entry.name} | ${e.javaClass.simpleName}")
                        }
                    }
                }
            } catch (e: Exception) {
                skipped++
                report.appendLine("CONTAINER WARNING | $role | ${e.javaClass.simpleName}")
            }
        }

        report.appendLine()
        report.appendLine("[DEX DISASSEMBLY SUMMARY]")
        report.appendLine("DEX parsed=$dexFiles; classes listed=$classes; fields listed=$fields; methods listed=$methods; instructions listed=$instructions; skipped=$skipped; bytes parsed=$totalBytes")
        report.appendLine("Bounds: $MAX_DEX_BYTES bytes/DEX, $MAX_TOTAL_DEX_BYTES total DEX bytes, $MAX_CLASSES classes, $MAX_FIELDS fields, $MAX_METHODS methods, $MAX_INSTRUCTIONS instructions, $MAX_INSTRUCTIONS_PER_METHOD instructions/method.")
        report.appendLine("LIMITS: Smali-like opcode listings and descriptors are reconstructed from DEX metadata. They are not original source, comments, variable names, exact control-flow diagrams, or proof of runtime behavior. Obfuscation, reflection, dynamic loading and native code can hide behavior. Output is bounded and may be truncated. No code is executed.")
        return DexDisassemblyResult(dexFiles, classes, methods, instructions, skipped, truncated, report.toString())
    }

    private fun appendAnnotations(report: StringBuilder, owner: String, annotations: Set<org.jf.dexlib2.iface.Annotation>, indent: String = "") {
        annotations.sortedBy { it.type }.forEach { annotation ->
            // Encoded values are omitted because they may contain secrets or large blobs.
            report.appendLine(indent + ".annotation " + annotation.visibility + " " + annotation.type + " // owner=" + owner)
        }
    }

    private fun safeText(value: String, maxLength: Int): String =
        value.replace(Regex("[\\r\\n\\t]"), " ").take(maxLength)

    private fun safeReference(instruction: ReferenceInstruction): String =
        try {
            var value: String = ReferenceUtil.getReferenceString(instruction.reference) ?: "<reference-unavailable>"
            value = Regex("""(?i)([?&](?:token|key|secret|password|auth)=)[^&\s]+""")
                .replace(value) { it.groupValues[1] + "[REDACTED]" }
            value = Regex("""(?i)(bearer\s+)[A-Za-z0-9._~-]{12,}""")
                .replace(value) { it.groupValues[1] + "[REDACTED]" }
            value = Regex("""(?i)(api[_-]?key|client[_-]?secret|password|passwd|access[_-]?token|refresh[_-]?token|private[_-]?key)(\s*[:=]\s*)[A-Za-z0-9._~+/-]{8,}""")
                .replace(value) { it.groupValues[1] + it.groupValues[2] + "[REDACTED]" }
            value.take(240)
        } catch (_: Exception) { "<reference-unavailable>" }

    private fun flags(value: Int): String {
        val names = listOf(
            0x1 to "public", 0x2 to "private", 0x4 to "protected", 0x8 to "static",
            0x10 to "final", 0x20 to "synchronized", 0x40 to "bridge/volatile",
            0x80 to "varargs/transient", 0x100 to "native", 0x200 to "interface",
            0x400 to "abstract", 0x800 to "strictfp", 0x1000 to "synthetic",
            0x2000 to "annotation", 0x4000 to "enum", 0x10000 to "constructor"
        )
        return names.filter { (bit, _) -> value and bit != 0 }.joinToString(" ") { it.second }
    }

    private fun readBounded(input: java.io.InputStream, limit: Int): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > limit) return null
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
