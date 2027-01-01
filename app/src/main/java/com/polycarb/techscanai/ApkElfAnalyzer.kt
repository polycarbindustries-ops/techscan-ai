package com.polycarb.techscanai

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ElfLibraryEvidence(
    val apkRole: String,
    val path: String,
    val bytes: Int,
    val sha256: String,
    val elfClass: String,
    val endian: String,
    val machine: String,
    val entryPoint: String,
    val programHeaders: Int,
    val sectionHeaders: Int,
    val sections: List<String>,
    val symbols: List<String>,
    val dependencies: List<String>,
    val status: String
)

data class ElfAnalysisResult(
    val libraries: List<ElfLibraryEvidence>,
    val skipped: Int,
    val truncated: Boolean,
    val report: String
)

/** Bounded read-only ELF metadata parser. Never loads or executes native code. */
object ApkElfAnalyzer {
    private const val MAX_LIBRARIES = 24
    private const val MAX_FILE_BYTES = 4 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 24 * 1024 * 1024
    private const val MAX_SECTIONS = 128
    private const val MAX_SYMBOLS = 300
    private const val MAX_NAME_BYTES = 512

    private data class Section(val nameOffset: Long, val type: Long, val offset: Long, val size: Long, val link: Long, val entrySize: Long)

    fun analyze(baseApk: String, splitApks: List<String>): ElfAnalysisResult {
        val results = mutableListOf<ElfLibraryEvidence>()
        var skipped = 0
        var total = 0
        var truncated = false
        val inputs = listOf("base" to baseApk) + splitApks.mapIndexed { i, p -> "split-${i + 1}" to p }
        for ((role, apk) in inputs) {
            try {
                ZipFile(apk).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.endsWith(".so", true)) continue
                        if (results.size >= MAX_LIBRARIES || total >= MAX_TOTAL_BYTES) {
                            truncated = true
                            break
                        }
                        if (entry.size !in 52..MAX_FILE_BYTES.toLong() || entry.size > MAX_TOTAL_BYTES - total) {
                            skipped++
                            continue
                        }
                        val bytes = zip.getInputStream(entry).use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                if (out.size() + n > MAX_FILE_BYTES || out.size() + n > MAX_TOTAL_BYTES - total) return@use null
                                out.write(buffer, 0, n)
                            }
                            out.toByteArray()
                        }
                        if (bytes == null) { skipped++; continue }
                        total += bytes.size
                        val parsed = parse(role, entry.name, bytes)
                        if (parsed == null) skipped++ else results += parsed
                    }
                }
            } catch (_: Exception) { skipped++ }
        }
        val report = buildString {
            appendLine("[NATIVE ELF STRUCTURE — STATIC READ-ONLY INSPECTION]")
            appendLine("ELF libraries parsed: ${results.size}; skipped: $skipped; truncated: $truncated; bytes read: $total")
            appendLine("Bounds: $MAX_LIBRARIES libraries, $MAX_FILE_BYTES bytes/library, $MAX_TOTAL_BYTES total, $MAX_SECTIONS sections/library, $MAX_SYMBOLS symbols/library.")
            results.forEach { lib ->
                appendLine()
                appendLine("===== ${lib.apkRole}:${lib.path} =====")
                appendLine("bytes=${lib.bytes}; SHA256=${lib.sha256}; class=${lib.elfClass}; endian=${lib.endian}")
                appendLine("machine=${lib.machine}; entry=${lib.entryPoint}; program_headers=${lib.programHeaders}; section_headers=${lib.sectionHeaders}; status=${lib.status}")
                appendLine("SECTIONS:")
                lib.sections.forEach { appendLine("  $it") }
                appendLine("SYMBOLS (bounded names only; imports/exports are not runtime call proof):")
                lib.symbols.forEach { appendLine("  $it") }
                appendLine("DYNAMIC DEPENDENCIES / SONAME:")
                lib.dependencies.forEach { appendLine("  $it") }
            }
            appendLine()
            appendLine("LIMITS: ELF headers, section metadata and bounded symbol names only. No native disassembly, decompilation, execution, dynamic loading, relocation, control-flow or call graph is performed. Stripped binaries may contain few/no useful symbols. Symbol presence does not prove execution.")
        }
        return ElfAnalysisResult(results, skipped, truncated, report)
    }

    private fun parse(role: String, path: String, bytes: ByteArray): ElfLibraryEvidence? {
        if (bytes.size < 52 || bytes[0] != 0x7f.toByte() || bytes[1] != 'E'.code.toByte() ||
            bytes[2] != 'L'.code.toByte() || bytes[3] != 'F'.code.toByte()) return null
        val cls = bytes[4].toInt() and 0xff
        val data = bytes[5].toInt() and 0xff
        if (cls !in 1..2 || data !in 1..2) return null
        val order = if (data == 1) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val b = ByteBuffer.wrap(bytes).order(order)
        fun u16(o: Int) = b.getShort(o).toInt() and 0xffff
        fun u32(o: Int) = b.getInt(o).toLong() and 0xffffffffL
        fun u64(o: Int): Long = b.getLong(o)
        val is64 = cls == 2
        val machineId = u16(18)
        val machine = when (machineId) {
            3 -> "x86"; 40 -> "ARM"; 62 -> "x86_64"; 183 -> "AArch64"; 243 -> "RISC-V"; 8 -> "MIPS"; else -> "ELF-machine-$machineId"
        }
        val entry = if (is64) u64(24) else u32(24)
        val phoff = if (is64) u64(32) else u32(28)
        val shoff = if (is64) u64(40) else u32(32)
        val phentsize = u16(if (is64) 54 else 42)
        val phnum = u16(if (is64) 56 else 44)
        val shentsize = u16(if (is64) 58 else 46)
        val shnum = u16(if (is64) 60 else 48)
        val shstrndx = u16(if (is64) 62 else 50)
        val expectedSectionHeaderSize = if (is64) 64 else 40
        val expectedProgramHeaderSize = if (is64) 56 else 32
        if (shnum > MAX_SECTIONS || (shnum > 0 && (shentsize < expectedSectionHeaderSize || !range(shoff, shentsize.toLong() * shnum, bytes.size)))) {
            return basic(role, path, bytes, cls, data, machine, entry, phnum, shnum, "INVALID_SECTION_TABLE")
        }
        if (phnum > 0 && (phentsize < expectedProgramHeaderSize || !range(phoff, phentsize.toLong() * phnum, bytes.size))) {
            return basic(role, path, bytes, cls, data, machine, entry, phnum, shnum, "INVALID_PROGRAM_TABLE")
        }
        val sections = ArrayList<Section>()
        repeat(shnum) { i ->
            val o = (shoff + i.toLong() * shentsize).toInt()
            val name = u32(o)
            val type = u32(o + 4)
            val off = if (is64) u64(o + 24) else u32(o + 16)
            val size = if (is64) u64(o + 32) else u32(o + 20)
            val link = u32(o + if (is64) 40 else 24)
            val entsize = if (is64) u64(o + 56) else u32(o + 36)
            sections += Section(name, type, off, size, link, entsize)
        }
        val names = if (shstrndx in sections.indices) sections[shstrndx] else null
        val sectionNames = sections.map { sec -> readCString(bytes, names?.let { it.offset + sec.nameOffset } ?: -1, names?.size ?: 0) }
        val sectionLines = sections.mapIndexed { i, sec ->
            val label = sectionNames.getOrNull(i).orEmpty().ifBlank { "<unnamed>" }
            "$label | type=${sec.type} | offset=0x${sec.offset.toString(16)} | size=${sec.size}"
        }
        val symbolLines = mutableListOf<String>()
        val dependencyNames = linkedSetOf<String>()
        sections.forEachIndexed { index, sec ->
            if (sec.type == 6L && sec.link >= 0 && sec.link < sections.size.toLong() && sec.entrySize > 0 &&
                range(sec.offset, sec.size, bytes.size)) {
                val str = sections[sec.link.toInt()]
                if (range(str.offset, str.size, bytes.size)) {
                    val dynCount = minOf(256L, sec.size / sec.entrySize).toInt()
                    repeat(dynCount) { n ->
                        val o = (sec.offset + n.toLong() * sec.entrySize).toInt()
                        val tag = if (is64) u64(o) else u32(o)
                        val value = if (is64) u64(o + 8) else u32(o + 4)
                        if (tag == 1L || tag == 14L) {
                            val name = readCString(bytes, str.offset + value, str.size)
                            if (name.isNotBlank()) dependencyNames += (if (tag == 14L) "SONAME=" else "NEEDED=") + name
                        }
                    }
                }
            }
            if (sec.type != 2L && sec.type != 11L) return@forEachIndexed // SYMTAB / DYNSYM
            if (sec.link < 0 || sec.link >= sections.size.toLong() || sec.entrySize <= 0) return@forEachIndexed
            val str = sections[sec.link.toInt()]
            if (!range(sec.offset, sec.size, bytes.size) || !range(str.offset, str.size, bytes.size)) return@forEachIndexed
            val count = minOf(MAX_SYMBOLS - symbolLines.size, (sec.size / sec.entrySize).toInt().coerceAtLeast(0))
            repeat(count) { n ->
                val o = (sec.offset + n.toLong() * sec.entrySize).toInt()
                val nameOffset = u32(o)
                val name = readCString(bytes, str.offset + nameOffset, str.size)
                if (name.isNotBlank()) {
                    val info = bytes[o + if (is64) 4 else 12].toInt() and 0xff
                    val binding = when (info shr 4) { 0 -> "LOCAL"; 1 -> "GLOBAL"; 2 -> "WEAK"; else -> "BIND-${info shr 4}" }
                    val type = when (info and 0xf) { 0 -> "NOTYPE"; 1 -> "OBJECT"; 2 -> "FUNC"; 3 -> "SECTION"; 4 -> "FILE"; 6 -> "TLS"; else -> "TYPE-${info and 0xf}" }
                    symbolLines += "$binding $type $name"
                }
            }
        }
        return ElfLibraryEvidence(role, path, bytes.size, sha(bytes), if (is64) "ELF64" else "ELF32",
            if (data == 1) "LITTLE_ENDIAN" else "BIG_ENDIAN", machine, "0x${entry.toString(16)}", phnum, shnum,
            sectionLines, symbolLines, dependencyNames.toList(), "PARSED")
    }

    private fun basic(role: String, path: String, bytes: ByteArray, cls: Int, data: Int, machine: String, entry: Long, ph: Int, sh: Int, status: String) =
        ElfLibraryEvidence(role, path, bytes.size, sha(bytes), if (cls == 2) "ELF64" else "ELF32",
            if (data == 1) "LITTLE_ENDIAN" else "BIG_ENDIAN", machine, "0x${entry.toString(16)}", ph, sh, emptyList(), emptyList(), emptyList(), status)

    private fun range(offset: Long, size: Long, total: Int): Boolean =
        offset >= 0 && size >= 0 && offset <= total.toLong() && size <= total.toLong() - offset

    private fun readCString(bytes: ByteArray, offset: Long, size: Long): String {
        if (!range(offset, size, bytes.size) || size == 0L) return ""
        val start = offset.toInt()
        val end = minOf(bytes.size.toLong(), offset + minOf(size, MAX_NAME_BYTES.toLong())).toInt()
        var stop = start
        while (stop < end && bytes[stop].toInt() != 0) stop++
        return String(bytes, start, stop - start, Charsets.UTF_8).replace(Regex("[\\r\\n\\t]"), " ")
    }

    private fun sha(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
