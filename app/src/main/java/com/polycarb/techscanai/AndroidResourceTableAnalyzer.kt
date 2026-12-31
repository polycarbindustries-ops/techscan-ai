package com.polycarb.techscanai

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ResourceTableFile(
    val apkRole: String,
    val bytes: Int,
    val sha256: String,
    val packageName: String?,
    val globalStringCount: Int,
    val resourceEntryCount: Int,
    val decodedValueCount: Int,
    val strings: List<String>,
    val entries: List<String>,
    val status: String
)

data class ResourceTableAnalysis(
    val containersInspected: Int,
    val files: List<ResourceTableFile>,
    val skipped: Int,
    val truncated: Boolean,
    val report: String
)

/**
 * Bounded, read-only structural decoder for Android resources.arsc.
 * It resolves only data explicitly stored in the table; it does not attempt
 * theme/style inheritance, runtime overlays, split/resource selection, or UI reconstruction.
 */
object AndroidResourceTableAnalyzer {
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 16 * 1024 * 1024
    private const val MAX_FILES = 12
    private const val MAX_STRINGS = 2500
    private const val MAX_ENTRIES = 12000
    private const val MAX_OUTPUT_STRINGS = 400
    private const val MAX_OUTPUT_ENTRIES = 1600
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202
    private const val RES_TABLE_LIBRARY_TYPE = 0x0203

    fun analyze(baseApk: String, splitApks: List<String>): ResourceTableAnalysis {
        val results = mutableListOf<ResourceTableFile>()
        var skipped = 0
        var total = 0
        var truncated = false
        val containers = (listOf("base" to baseApk) + splitApks.mapIndexed { i, path -> "split-${i + 1}" to path })
        for ((role, path) in containers) {
            if (results.size >= MAX_FILES || total >= MAX_TOTAL_BYTES) { skipped++; truncated = true; continue }
            if (path.isBlank() || !File(path).isFile) { skipped++; continue }
            try {
                ZipFile(path).use { zip ->
                    val entry = zip.getEntry("resources.arsc") ?: return@use
                    if (entry.size > MAX_FILE_BYTES || entry.size < 12 || total + entry.size > MAX_TOTAL_BYTES) {
                        skipped++; truncated = true; return@use
                    }
                    val bytes = zip.getInputStream(entry).use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (out.size() + n > MAX_FILE_BYTES || total + out.size() + n > MAX_TOTAL_BYTES) {
                                truncated = true
                                break
                            }
                            out.write(buffer, 0, n)
                        }
                        out.toByteArray()
                    }
                    total += bytes.size
                    if (bytes.size < 12) { skipped++; return@use }
                    val decoded = decode(bytes)
                    results.add(ResourceTableFile(
                        role, bytes.size, sha256(bytes), decoded.packageName,
                        decoded.globalStrings.size, decoded.entryCount, decoded.decodedValues,
                        decoded.globalStrings.take(MAX_OUTPUT_STRINGS),
                        decoded.entries.take(MAX_OUTPUT_ENTRIES), decoded.status
                    ))
                }
            } catch (_: Exception) { skipped++ }
        }
        val report = buildString {
            appendLine("Method: bounded read-only resources.arsc chunk/string/resource-table inspection.")
            appendLine("Containers inspected: ${containers.size}; decoded tables: ${results.size}; skipped: $skipped; bytes: $total; truncated: $truncated.")
            if (results.isEmpty()) appendLine("No accessible resources.arsc table was decoded.")
            results.forEach { file ->
                appendLine("\n[${file.apkRole}] resources.arsc — ${file.bytes} bytes; SHA-256 ${file.sha256}")
                appendLine("Package: ${file.packageName ?: "unknown"}; global strings: ${file.globalStringCount}; resource entries: ${file.resourceEntryCount}; decoded values: ${file.decodedValueCount}; status: ${file.status}")
                appendLine("Global string pool samples:")
                file.strings.forEach { appendLine("  ${safe(it)}") }
                appendLine("Resource entry samples (IDs, type/key labels and literal values):")
                file.entries.forEach { appendLine("  ${safe(it)}") }
            }
            appendLine("\nLimitations: this is not a full Android resource resolver. Resource references are reported as IDs; style/theme inheritance, overlays, runtime-selected configurations, dynamic feature delivery, and resources.arsc semantics beyond supported chunk/value forms remain unknown. Split APK selection and runtime UI are not inferred.")
        }
        return ResourceTableAnalysis(containers.size, results, skipped, truncated, report)
    }

    private data class Decoded(
        val packageName: String?,
        val globalStrings: List<String>,
        val entryCount: Int,
        val decodedValues: Int,
        val entries: List<String>,
        val status: String
    )

    private fun decode(bytes: ByteArray): Decoded {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val type = u16(b, 0)
        val headerSize = u16(b, 2)
        val declaredSize = u32(b, 4).toInt()
        require(type == RES_TABLE_TYPE && headerSize >= 12 && declaredSize in headerSize..bytes.size)
        val chunkEnd = declaredSize
        var globalStrings = emptyList<String>()
        var packageName: String? = null
        val output = mutableListOf<String>()
        var entryCount = 0
        var decodedValues = 0
        var cursor = headerSize
        var packages = 0
        while (cursor + 8 <= chunkEnd) {
            val chunkType = u16(b, cursor)
            val hSize = u16(b, cursor + 2)
            val size = u32(b, cursor + 4).toInt()
            if (hSize == 0 && size == 0) break // Zero-filled trailing padding is not a child chunk.\n            require(hSize >= 8 && size >= hSize && cursor.toLong() + size <= chunkEnd) { "invalid resource table child chunk bounds at offset $cursor" }
            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    val strings = parseStringPool(b, cursor, size)
                    if (globalStrings.isEmpty()) globalStrings = strings
                }
                RES_TABLE_PACKAGE_TYPE -> {
                    packages++
                    val pkg = parsePackage(b, cursor, size, globalStrings)
                    if (packageName == null) packageName = pkg.name
                    output.addAll(pkg.entries)
                    entryCount += pkg.entryCount
                    decodedValues += pkg.decodedValues
                }
                RES_TABLE_TYPE_SPEC_TYPE, RES_TABLE_LIBRARY_TYPE -> {
                    if (output.size < MAX_OUTPUT_ENTRIES) output.add("Chunk 0x${chunkType.toString(16)} at offset $cursor (size $size); structural metadata only.")
                }
            }
            cursor += size
        }
        val status = if (packages > 0) "decoded supported package/type/value structures" else "valid table header; package chunks not found or unsupported"
        return Decoded(packageName, globalStrings, entryCount, decodedValues, output, status)
    }

    private data class PackageDecoded(val name: String, val entryCount: Int, val decodedValues: Int, val entries: List<String>)

    private fun parsePackage(b: ByteBuffer, start: Int, size: Int, global: List<String>): PackageDecoded {
        val end = start + size
        val headerSize = u16(b, start + 2)
        require(headerSize >= 284 && start + headerSize <= end)
        val packageId = u32(b, start + 8)
        val name = readUtf16Fixed(b, start + 12, 256).ifBlank { "package-$packageId" }
        val typeStringsOffset = u32(b, start + 268).toInt()
        val keyStringsOffset = u32(b, start + 276).toInt()
        val typeStrings = if (typeStringsOffset in headerSize until size) parseStringPool(b, start + typeStringsOffset, end - (start + typeStringsOffset)) else emptyList()
        val keyStrings = if (keyStringsOffset in headerSize until size) parseStringPool(b, start + keyStringsOffset, end - (start + keyStringsOffset)) else emptyList()
        val output = mutableListOf<String>()
        var count = 0
        var values = 0
        var cursor = start + headerSize
        while (cursor + 8 <= end && output.size < MAX_OUTPUT_ENTRIES) {
            val type = u16(b, cursor)
            val hSize = u16(b, cursor + 2)
            val chunkSize = u32(b, cursor + 4).toInt()
            if (hSize < 8 || chunkSize < hSize || cursor.toLong() + chunkSize > end) break
            if (type == RES_TABLE_TYPE_TYPE) {
                val decoded = parseTypeChunk(b, cursor, chunkSize, packageId, typeStrings, keyStrings, global)
                count += decoded.first
                values += decoded.second
                output.addAll(decoded.third)
            }
            cursor += chunkSize
        }
        return PackageDecoded(name, count, values, output)
    }

    private fun parseTypeChunk(
        b: ByteBuffer, start: Int, size: Int, packageId: Long,
        typeNames: List<String>, keyNames: List<String>, global: List<String>
    ): Triple<Int, Int, List<String>> {
        val headerSize = u16(b, start + 2)
        if (headerSize < 24 || headerSize > size) return Triple(0, 0, emptyList())
        val typeId = b.get(start + 8).toInt() and 0xff
        val flags = b.get(start + 9).toInt() and 0xff
        val entryTotal = u32(b, start + 12).toInt().coerceIn(0, MAX_ENTRIES)
        val entriesStart = u32(b, start + 16).toInt()
        val typeName = typeNames.getOrNull(typeId - 1) ?: "type-$typeId"
        val offsetBase = start + headerSize
        val out = mutableListOf<String>()
        var found = 0
        var decoded = 0
        val sparse = (flags and 0x01) != 0
        val offset16 = (flags and 0x02) != 0
        val indexes = if (sparse) {
            val list = mutableListOf<Pair<Int, Int>>()
            var p = offsetBase
            repeat(minOf(entryTotal, (size - headerSize) / 4)) {
                if (p + 4 <= start + size) {
                    val index = u16(b, p)
                    val off = u16(b, p + 2)
                    if (off != 0xffff) list.add(index to (off * 4))
                    p += 4
                }
            }
            list
        } else {
            val list = mutableListOf<Pair<Int, Int>>()
            repeat(entryTotal) { index ->
                val p = offsetBase + index * if (offset16) 2 else 4
                if (p + (if (offset16) 2 else 4) <= start + size) {
                    val off = if (offset16) u16(b, p).let { if (it == 0xffff) -1 else it * 4 } else u32(b, p).toInt()
                    if (off >= 0) list.add(index to off)
                }
            }
            list
        }
        for ((index, relativeOffset) in indexes) {
            if (found >= MAX_OUTPUT_ENTRIES) break
            val entryPos = start + entriesStart + relativeOffset
            if (entryPos < start || entryPos + 8 > start + size) continue
            val entrySize = u16(b, entryPos)
            val entryFlags = u16(b, entryPos + 2)
            val keyIndex = u32(b, entryPos + 4).toInt()
            if (entrySize < 8 || entryPos + entrySize > start + size) continue
            val key = keyNames.getOrNull(keyIndex) ?: "key-$keyIndex"
            val resourceId = "0x${(packageId.toInt() shl 24 or (typeId shl 16) or index).toUInt().toString(16).padStart(8, '0')}"
            var value = "complex/unsupported"
            if ((entryFlags and 0x0001) != 0) {
                if (entryPos + entrySize + 8 <= start + size) {
                    val parent = u32(b, entryPos + entrySize)
                    val mapCount = u32(b, entryPos + entrySize + 4).toInt().coerceIn(0, 256)
                    value = "complex(parent=0x${parent.toString(16)}, maps=$mapCount)"
                }
            } else {
                val valuePos = entryPos + entrySize
                if (valuePos + 8 <= start + size) {
                    val valueSize = u16(b, valuePos)
                    val dataType = b.get(valuePos + 3).toInt() and 0xff
                    val data = u32(b, valuePos + 4)
                    if (valueSize >= 8) {
                        value = formatValue(dataType, data, global)
                        decoded++
                    }
                }
            }
            out.add("$resourceId $typeName/$key = $value")
            found++
        }
        return Triple(found, decoded, out)
    }

    private fun formatValue(type: Int, data: Long, strings: List<String>): String = when (type) {
        0x00 -> "null"
        0x01 -> "reference(@0x${data.toString(16)})"
        0x02 -> "attribute(?0x${data.toString(16)})"
        0x03 -> "string(${strings.getOrNull(data.toInt())?.let { safe(it) } ?: "index-$data"})"
        0x04 -> "float(${java.lang.Float.intBitsToFloat(data.toInt())})"
        0x05 -> "dimension(0x${data.toString(16)})"
        0x06 -> "fraction(0x${data.toString(16)})"
        0x10 -> "int-decimal($data)"
        0x11 -> "int-hex(0x${data.toString(16)})"
        0x12 -> "boolean(${data != 0L})"
        in 0x1c..0x1f -> "color(0x${data.toString(16)})"
        else -> "typed-value(type=0x${type.toString(16)}, data=0x${data.toString(16)})"
    }

    private fun parseStringPool(b: ByteBuffer, start: Int, available: Int): List<String> {
        if (available < 28 || start < 0 || start + available > b.limit()) return emptyList()
        val type = u16(b, start)
        val headerSize = u16(b, start + 2)
        val size = u32(b, start + 4).toInt()
        if (type != RES_STRING_POOL_TYPE || headerSize < 28 || size < headerSize || size > available) return emptyList()
        val count = u32(b, start + 8).toInt().coerceIn(0, MAX_STRINGS)
        val flags = u32(b, start + 16).toInt()
        val stringsStart = u32(b, start + 20).toInt()
        val out = mutableListOf<String>()
        for (i in 0 until count) {
            val offPos = start + headerSize + i * 4
            if (offPos + 4 > start + size) break
            val relative = u32(b, offPos).toInt()
            val p = start + stringsStart + relative
            if (p < start || p >= start + size) { out.add(""); continue }
            out.add(if ((flags and 0x100) != 0) readUtf8PoolString(b, p, start + size) else readUtf16PoolString(b, p, start + size))
        }
        return out
    }

    private fun readUtf8PoolString(b: ByteBuffer, p0: Int, end: Int): String {
        var p = p0
        val first = readLength8(b, p, end); p = first.second
        val second = readLength8(b, p, end); p = second.second
        val n = second.first.coerceIn(0, minOf(65536, end - p))
        val bytes = ByteArray(n)
        for (i in 0 until n) bytes[i] = b.get(p + i)
        return String(bytes, Charsets.UTF_8)
    }

    private fun readUtf16PoolString(b: ByteBuffer, p0: Int, end: Int): String {
        val first = readLength16(b, p0, end)
        val n = first.first.coerceIn(0, minOf(32768, (end - first.second) / 2))
        val chars = CharArray(n)
        for (i in 0 until n) chars[i] = b.getShort(first.second + i * 2).toInt().toChar()
        return String(chars)
    }

    private fun readLength8(b: ByteBuffer, p: Int, end: Int): Pair<Int, Int> {
        if (p >= end) return 0 to p
        val a = b.get(p).toInt() and 0xff
        return if ((a and 0x80) != 0 && p + 1 < end) (((a and 0x7f) shl 8) or (b.get(p + 1).toInt() and 0xff)) to (p + 2) else a to (p + 1)
    }

    private fun readLength16(b: ByteBuffer, p: Int, end: Int): Pair<Int, Int> {
        if (p + 2 > end) return 0 to p
        val a = u16(b, p)
        return if ((a and 0x8000) != 0 && p + 4 <= end) (((a and 0x7fff) shl 16) or u16(b, p + 2)) to (p + 4) else a to (p + 2)
    }

    private fun readUtf16Fixed(b: ByteBuffer, start: Int, bytes: Int): String {
        val chars = CharArray(bytes / 2)
        for (i in chars.indices) {
            val c = b.getShort(start + i * 2).toInt().toChar()
            if (c == '\u0000') return String(chars, 0, i)
            chars[i] = c
        }
        return String(chars)
    }

    private fun u16(b: ByteBuffer, p: Int): Int = b.getShort(p).toInt() and 0xffff
    private fun u32(b: ByteBuffer, p: Int): Long = b.getInt(p).toLong() and 0xffffffffL
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun safe(s: String): String = s.replace(Regex("(?i)(token|secret|password|api[_-]?key)(\\s*[:=]\\s*)[^\\s,;]+"), "$1$2[REDACTED]").take(500)
}
