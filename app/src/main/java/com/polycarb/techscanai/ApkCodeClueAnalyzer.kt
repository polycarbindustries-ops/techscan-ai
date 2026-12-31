package com.polycarb.techscanai

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

data class CodeStringClue(
    val apkRole: String,
    val entryPath: String,
    val kind: String,
    val value: String
)

data class ApkCodeClueAnalysis(
    val clues: List<CodeStringClue>,
    val dexFilesParsed: Int,
    val nativeFilesSampled: Int,
    val skipped: Int,
    val report: String
)

/**
 * Read-only extraction of bounded DEX string-table entries and printable native-library strings.
 * This is not decompilation, disassembly, execution, or proof that a string is used at runtime.
 */
object ApkCodeClueAnalyzer {
    private const val MAX_DEX_BYTES = 64 * 1024 * 1024
    private const val MAX_NATIVE_SAMPLE_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_CLUES = 4000
    private const val MAX_PER_FILE_CLUES = 1200
    private const val MAX_STRING_BYTES = 2048
    private const val MAX_ARCHIVE_ENTRIES = 10_000

    fun analyze(baseApk: String, splitApks: List<String>): ApkCodeClueAnalysis {
        val clues = linkedSetOf<CodeStringClue>()
        var dexParsed = 0
        var nativeSampled = 0
        var skipped = 0
        val inputs = listOf("base" to baseApk) + splitApks.mapIndexed { index, path -> "split-${index + 1}" to path }
        inputs.forEach { (role, path) ->
            if (clues.size >= MAX_TOTAL_CLUES) return@forEach
            try {
                ZipFile(path).use { zip ->
                    val entries = zip.entries()
                    var inspectedEntries = 0
                    while (entries.hasMoreElements() && clues.size < MAX_TOTAL_CLUES &&
                        inspectedEntries < MAX_ARCHIVE_ENTRIES) {
                        val entry = entries.nextElement()
                        inspectedEntries++
                        if (!entry.isDirectory) {
                            val lower = entry.name.lowercase()
                            when {
                                lower.matches(Regex(""".*classes(\d*)\.dex""")) -> {
                                    if (entry.size in 112..MAX_DEX_BYTES.toLong()) {
                                        val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_DEX_BYTES) }
                                        if (bytes != null) {
                                            val parsed = extractDexStrings(role, entry.name, bytes, clues)
                                            if (parsed) dexParsed++ else skipped++
                                        } else skipped++
                                    } else skipped++
                                }
                                lower.endsWith(".so") -> {
                                    val bytes = zip.getInputStream(entry).use { readPrefix(it, MAX_NATIVE_SAMPLE_BYTES) }
                                    if (bytes != null) {
                                        val before = clues.size
                                        extractNativeStrings(role, entry.name, bytes, clues)
                                        if (clues.size > before) nativeSampled++
                                    } else skipped++
                                }
                            }
                        }
                    }
                    if (entries.hasMoreElements() && inspectedEntries >= MAX_ARCHIVE_ENTRIES) skipped++
                }
            } catch (_: Exception) { skipped++ }
        }
        val report = buildString {
            appendLine("[DEX / NATIVE CODE STRINGS — READ-ONLY STATIC CLUES]")
            appendLine("DEX files with readable string tables: $dexParsed")
            appendLine("Native libraries yielding printable strings: $nativeSampled")
            appendLine("Clues retained: ${clues.size}; skipped/unreadable files: $skipped")
            appendLine("Limits: up to 64 MiB per DEX, 8 MiB sampled per native library, $MAX_TOTAL_CLUES clues total, $MAX_ARCHIVE_ENTRIES ZIP entries inspected per APK container.")
            appendLine()
            if (clues.isEmpty()) appendLine("No strings were extracted within the configured limits.")
            clues.forEach { appendLine("${it.apkRole} | ${it.entryPath} | ${it.kind} | ${it.value}") }
            appendLine()
            appendLine("LIMITS: DEX strings are constants, not recovered source code or proof of executed behavior. This analyzer does not reconstruct methods, control flow, classes, call graphs, native instructions, or runtime data. Strings may be unused, obfuscated, generated, localized, or misleading. No code is executed and no endpoints are contacted.")
        }
        return ApkCodeClueAnalysis(clues.toList(), dexParsed, nativeSampled, skipped, report)
    }

    private fun extractDexStrings(
        role: String,
        path: String,
        bytes: ByteArray,
        out: MutableSet<CodeStringClue>
    ): Boolean {
        if (bytes.size < 112 || bytes[0] != 'd'.code.toByte() ||
            bytes[1] != 'e'.code.toByte() || bytes[2] != 'x'.code.toByte()) return false
        return try {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val count = buffer.getInt(56)
            val offset = buffer.getInt(60)
            if (count !in 0..2_000_000 || offset < 0 || offset.toLong() + count.toLong() * 4L > bytes.size) return false
            var extracted = 0
            for (index in 0 until count) {
                if (out.size >= MAX_TOTAL_CLUES || extracted >= MAX_PER_FILE_CLUES) break
                val stringOffset = buffer.getInt(offset + index * 4)
                if (stringOffset !in 112 until bytes.size) continue
                val cursor = skipUleb128(bytes, stringOffset) ?: continue
                var end = cursor
                val maxEnd = minOf(bytes.size, cursor + MAX_STRING_BYTES)
                while (end < maxEnd && bytes[end] != 0.toByte()) end++
                if (end == maxEnd || end == cursor) continue
                val value = bytes.copyOfRange(cursor, end).toString(Charsets.UTF_8)
                    .replace(Regex("[\\u0000-\\u001F]"), " ").trim()
                if (isUseful(value)) {
                    val safe = redact(value)
                    val clue = CodeStringClue(role, path, classify(safe), safe)
                    if (out.add(clue)) extracted++
                }
            }
            true
        } catch (_: Exception) { false }
    }

    private fun skipUleb128(bytes: ByteArray, start: Int): Int? {
        var cursor = start
        var count = 0
        while (cursor < bytes.size && count < 5) {
            val value = bytes[cursor++].toInt() and 0xff
            count++
            if ((value and 0x80) == 0) return cursor
        }
        return null
    }

    private fun extractNativeStrings(role: String, path: String, bytes: ByteArray, out: MutableSet<CodeStringClue>) {
        var start = -1
        for (index in 0..bytes.size) {
            val printable = index < bytes.size && (bytes[index].toInt() and 0xff) in 32..126
            if (printable && start < 0) start = index
            if ((!printable || index == bytes.size) && start >= 0) {
                val length = index - start
                if (length in 4..180 && out.size < MAX_TOTAL_CLUES) {
                    val value = bytes.copyOfRange(start, index).toString(Charsets.US_ASCII).trim()
                    if (isUseful(value)) {
                        val safe = redact(value)
                        out.add(CodeStringClue(role, path, classify(safe), safe))
                    }
                }
                start = -1
            }
        }
    }

    private fun isUseful(value: String): Boolean =
        value.length in 4..180 && value.any { it.isLetterOrDigit() } &&
            !value.all { it.isDigit() || it in "abcdefABCDEF" }

    private fun classify(value: String): String = when {
        Regex("""(?i)^https?://""").containsMatchIn(value) -> "NETWORK_URL_STRING"
        Regex("""(?i)(screen|scene|menu|button|dialog|settings|lobby|level|score|player|match|quest|inventory|shop|board|dice|pawn|turn|win|lose)""").containsMatchIn(value) -> "GAME_OR_UI_STRING"
        Regex("""^[A-Za-z_][A-Za-z0-9_$.]{2,}$""").matches(value) -> "SYMBOL_OR_IDENTIFIER_CANDIDATE"
        else -> "STRING_CONSTANT"
    }

    private fun redact(value: String): String {
        var safe = Regex("""(?i)([?&](?:token|key|secret|password|auth)=)[^&\s]+""")
            .replace(value) { it.groupValues[1] + "[REDACTED]" }
        safe = Regex("""(?i)(bearer\s+)[A-Za-z0-9._~-]{12,}""")
            .replace(safe) { it.groupValues[1] + "[REDACTED]" }
        safe = Regex("""(?i)(api[_-]?key|client[_-]?secret|password|passwd|access[_-]?token|refresh[_-]?token|private[_-]?key)(["']?\s*[:=]\s*["']?)[A-Za-z0-9._~+/-]{8,}""")
            .replace(safe) { it.groupValues[1] + it.groupValues[2] + "[REDACTED]" }
        return safe.take(180)
    }

    private fun readPrefix(input: java.io.InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (output.size() < limit) {
            val count = input.read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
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
