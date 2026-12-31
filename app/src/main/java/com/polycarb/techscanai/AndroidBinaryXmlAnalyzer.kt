package com.polycarb.techscanai

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile

data class DecodedAndroidXml(
    val apkRole: String,
    val path: String,
    val bytes: Int,
    val sha256: String,
    val elements: Int,
    val attributes: Int,
    val status: String,
    val xml: String
)

data class AndroidBinaryXmlAnalysis(
    val files: List<DecodedAndroidXml>,
    val containersInspected: Int,
    val skipped: Int,
    val truncated: Int,
    val totalBytes: Long,
    val report: String
)

/**
 * Bounded, read-only decoder for Android compiled binary XML chunks.
 * It does not decode resources.arsc, resolve all resource IDs, or execute app code.
 */
object AndroidBinaryXmlAnalyzer {
    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_START_NAMESPACE_TYPE = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE = 0x0101
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103
    private const val RES_XML_CDATA_TYPE = 0x0104
    private const val TYPE_STRING = 0x03
    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_ATTRIBUTE = 0x02
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val UTF8_FLAG = 0x100
    private const val MAX_FILES = 180
    private const val MAX_FILE_BYTES = 256 * 1024
    private const val MAX_TOTAL_BYTES = 4 * 1024 * 1024

    private data class Pool(val strings: List<String>)
    private data class Parsed(val xml: String, val elements: Int, val attributes: Int)

    fun analyze(baseApkPath: String, splitApkPaths: List<String> = emptyList()): AndroidBinaryXmlAnalysis {
        val decoded = mutableListOf<DecodedAndroidXml>()
        var containers = 0
        var skipped = 0
        var truncated = 0
        var total = 0L
        val inputs = listOf("base" to baseApkPath) + splitApkPaths.mapIndexed { i, p -> "split-${i + 1}" to p }
        inputs.forEach { (role, path) ->
            if (path.isBlank() || decoded.size >= MAX_FILES || total >= MAX_TOTAL_BYTES) {
                skipped++
                return@forEach
            }
            try {
                ZipFile(path).use { zip ->
                    containers++
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !isTarget(entry.name)) continue
                        if (decoded.size >= MAX_FILES || total >= MAX_TOTAL_BYTES) {
                            skipped++
                            continue
                        }
                        if (entry.size > MAX_FILE_BYTES) {
                            skipped++
                            truncated++
                            continue
                        }
                        val limit = minOf(MAX_FILE_BYTES.toLong(), MAX_TOTAL_BYTES - total).toInt()
                        val out = ByteArrayOutputStream()
                        var over = false
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                val remaining = limit - out.size()
                                if (n > remaining) {
                                    if (remaining > 0) out.write(buffer, 0, remaining)
                                    over = true
                                    break
                                }
                                out.write(buffer, 0, n)
                            }
                        }
                        val bytes = out.toByteArray()
                        total += bytes.size
                        if (over) {
                            truncated++
                            skipped++
                            continue
                        }
                        if (bytes.isEmpty() || bytes[0].toInt().toChar() == '<') {
                            skipped++
                            continue
                        }
                        val hash = sha256(bytes)
                        val result = try {
                            val parsed = decode(bytes)
                            DecodedAndroidXml(role, entry.name, bytes.size, hash, parsed.elements,
                                parsed.attributes, "DECODED", parsed.xml)
                        } catch (e: Exception) {
                            DecodedAndroidXml(role, entry.name, bytes.size, hash, 0, 0,
                                "DECODE_FAILED: ${e.javaClass.simpleName}", "Binary XML decode failed safely: ${e.javaClass.simpleName}")
                        }
                        decoded.add(result)
                    }
                }
            } catch (e: Exception) {
                skipped++
            }
        }
        return buildResult(decoded, containers, skipped, truncated, total)
    }

    private fun isTarget(path: String): Boolean {
        if (path == "AndroidManifest.xml") return true
        if (!path.startsWith("res/") || !path.endsWith(".xml")) return false
        val group = path.removePrefix("res/").substringBefore('/')
        return group == "layout" || group.startsWith("layout-") ||
            group == "menu" || group.startsWith("menu-") ||
            group == "navigation" || group.startsWith("navigation-") ||
            group == "xml" || group.startsWith("xml-")
    }

    private fun decode(bytes: ByteArray): Parsed {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 8) { "short file" }
        require(u16(b, 0) == RES_XML_TYPE) { "not compiled Android XML" }
        val rootSize = u32(b, 4).toInt()
        require(rootSize in 8..bytes.size) { "invalid root size" }
        var pos = u16(b, 2)
        var pool = Pool(emptyList())
        var resourceIds = IntArray(0)
        val out = StringBuilder()
        val stack = ArrayDeque<String>()
        val namespacePrefixes = linkedMapOf<Int, String>()
        var namespaceDeclarationsWritten = false
        var elements = 0
        var attributes = 0
        while (pos + 8 <= rootSize) {
            val type = u16(b, pos)
            val headerSize = u16(b, pos + 2)
            val chunkSize = u32(b, pos + 4).toInt()
            require(headerSize >= 8 && chunkSize >= headerSize && pos + chunkSize <= rootSize) { "invalid chunk bounds" }
            when (type) {
                RES_STRING_POOL_TYPE -> pool = parsePool(b, pos, headerSize, chunkSize)
                RES_XML_START_NAMESPACE_TYPE -> {
                    require(chunkSize >= 24) { "short namespace-start chunk" }
                    val ext = pos + 16
                    val prefixIndex = u32(b, ext).toInt()
                    val uriIndex = u32(b, ext + 4).toInt()
                    namespacePrefixes[uriIndex] = pool.getOrNull(prefixIndex).orEmpty()
                }
                RES_XML_END_NAMESPACE_TYPE -> {
                    require(chunkSize >= 24) { "short namespace-end chunk" }
                    val uriIndex = u32(b, pos + 20).toInt()
                    namespacePrefixes.remove(uriIndex)
                }
                RES_XML_RESOURCE_MAP_TYPE -> {
                    val count = (chunkSize - headerSize) / 4
                    resourceIds = IntArray(count) { i -> u32(b, pos + headerSize + i * 4).toInt() }
                }
                RES_XML_START_ELEMENT_TYPE -> {
                    require(chunkSize >= 36) { "short start-element chunk" }
                    val ext = pos + 16
                    val ns = u32(b, ext).toInt()
                    val nameIndex = u32(b, ext + 4).toInt()
                    val tag = qualifiedName(ns, nameIndex, pool, namespacePrefixes)
                    val attrStart = u16(b, ext + 8)
                    val attrSize = u16(b, ext + 10)
                    val attrCount = u16(b, ext + 12)
                    require(attrSize >= 20 && attrCount <= 2048) { "invalid attribute table" }
                    val attrBase = ext + attrStart
                    require(attrBase >= pos + headerSize && attrBase + attrCount * attrSize <= pos + chunkSize) { "attribute table outside chunk" }
                    out.append("  ".repeat(stack.size)).append('<').append(tag)
                    if (!namespaceDeclarationsWritten) {
                        namespacePrefixes.forEach { (uriIndex, prefix) ->
                            val uri = pool.getOrNull(uriIndex).orEmpty()
                            if (prefix.isNotBlank() && uri.isNotBlank()) {
                                out.append(" xmlns:").append(prefix).append("=\"").append(escape(uri)).append('"')
                            }
                        }
                        namespaceDeclarationsWritten = true
                    }
                    for (i in 0 until attrCount) {
                        val a = attrBase + i * attrSize
                        val attrNameIndex = u32(b, a + 4).toInt()
                        val rawIndex = u32(b, a + 8).toInt()
                        val valueType = b.get(a + 15).toInt() and 0xff
                        val valueData = u32(b, a + 16).toInt()
                        val attrNamespace = u32(b, a).toInt()
                        val attrName = qualifiedName(attrNamespace, attrNameIndex, pool, namespacePrefixes)
                        val raw = pool.getOrNull(rawIndex)
                        val value = safeAttribute(attrName, raw ?: typedValue(valueType, valueData, pool))
                        val resourceId = resourceIds.getOrNull(attrNameIndex)
                        out.append("\n").append("  ".repeat(stack.size + 1))
                            .append(attrName).append("=\"").append(escape(value)).append("\"")
                        if (resourceId != null && resourceId != 0) out.append(" [attribute-resource=0x").append(resourceId.toUInt().toString(16)).append(']')
                        attributes++
                    }
                    if (attrCount > 0) out.append("\n").append("  ".repeat(stack.size))
                    out.append('>')
                    stack.addLast(tag)
                    elements++
                }
                RES_XML_END_ELEMENT_TYPE -> {
                    val ext = pos + 16
                    val namespaceIndex = u32(b, ext).toInt()
                    val tag = qualifiedName(namespaceIndex, u32(b, ext + 4).toInt(), pool, namespacePrefixes)
                    if (stack.isNotEmpty()) stack.removeLast()
                    out.append("\n").append("  ".repeat(stack.size)).append("</").append(tag).append('>')
                }
                RES_XML_CDATA_TYPE -> {
                    val dataIndex = u32(b, pos + 16).toInt()
                    val valueType = b.get(pos + 23).toInt() and 0xff
                    val valueData = u32(b, pos + 24).toInt()
                    val text = pool.getOrNull(dataIndex) ?: typedValue(valueType, valueData, pool)
                    out.append(escape(redact(text)))
                }
            }
            pos += chunkSize
        }
        require(pool.strings.isNotEmpty()) { "missing string pool" }
        return Parsed(out.toString(), elements, attributes)
    }

    private fun parsePool(b: ByteBuffer, pos: Int, headerSize: Int, chunkSize: Int): Pool {
        require(headerSize >= 28) { "short string-pool header" }
        val count = u32(b, pos + 8).toInt()
        val flags = u32(b, pos + 16).toInt()
        val stringsStart = u32(b, pos + 20).toInt()
        require(count in 0..200000 && stringsStart in headerSize..chunkSize) { "invalid string-pool bounds" }
        require(pos + headerSize + count * 4 <= pos + chunkSize) { "string offsets outside chunk" }
        val strings = ArrayList<String>(count)
        repeat(count) { i ->
            val offset = u32(b, pos + headerSize + i * 4).toInt()
            val start = pos + stringsStart + offset
            require(start in pos until (pos + chunkSize)) { "string offset outside pool" }
            strings.add(if ((flags and UTF8_FLAG) != 0) readUtf8(b, start, pos + chunkSize) else readUtf16(b, start, pos + chunkSize))
        }
        return Pool(strings)
    }

    private fun readUtf8(b: ByteBuffer, start: Int, end: Int): String {
        var p = start
        val (_, p1) = length8(b, p, end); p = p1
        val (length, p2) = length8(b, p, end); p = p2
        require(length >= 0 && p + length <= end) { "invalid UTF-8 string length" }
        val bytes = ByteArray(length)
        for (i in 0 until length) bytes[i] = b.get(p + i)
        return String(bytes, Charsets.UTF_8)
    }

    private fun length8(b: ByteBuffer, p: Int, end: Int): Pair<Int, Int> {
        require(p < end) { "short UTF-8 length" }
        val first = b.get(p).toInt() and 0xff
        return if ((first and 0x80) == 0) first to (p + 1) else {
            require(p + 1 < end) { "short UTF-8 length pair" }
            (((first and 0x7f) shl 8) or (b.get(p + 1).toInt() and 0xff)) to (p + 2)
        }
    }

    private fun readUtf16(b: ByteBuffer, start: Int, end: Int): String {
        require(start + 2 <= end) { "short UTF-16 length" }
        val first = u16(b, start)
        val length: Int
        val p: Int
        if ((first and 0x8000) == 0) {
            length = first
            p = start + 2
        } else {
            require(start + 4 <= end) { "short UTF-16 length pair" }
            length = ((first and 0x7fff) shl 16) or u16(b, start + 2)
            p = start + 4
        }
        require(length >= 0 && p + length * 2 <= end) { "invalid UTF-16 string length" }
        val chars = CharArray(length) { i -> b.getShort(p + i * 2).toInt().toChar() }
        return String(chars)
    }

    private fun typedValue(type: Int, data: Int, pool: Pool): String = when (type) {
        TYPE_STRING -> pool.getOrNull(data) ?: "<bad-string-index:$data>"
        TYPE_REFERENCE -> "@0x" + data.toUInt().toString(16).padStart(8, '0')
        TYPE_ATTRIBUTE -> "?0x" + data.toUInt().toString(16).padStart(8, '0')
        TYPE_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
        TYPE_INT_DEC -> data.toString()
        TYPE_INT_HEX -> "0x" + data.toUInt().toString(16)
        TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
        else -> "typed-value(type=0x${type.toString(16)}, data=0x${data.toUInt().toString(16).padStart(8, '0')})"
    }

    private fun qualifiedName(namespaceIndex: Int, nameIndex: Int, pool: Pool, prefixes: Map<Int, String>): String {
        val local = pool.get(nameIndex)
        val prefix = prefixes[namespaceIndex].orEmpty()
        return if (prefix.isBlank()) local else "$prefix:$local"
    }

    private fun safeAttribute(name: String, value: String): String {
        val sensitive = Regex("(?i).*(token|secret|password|passwd|api.?key|authorization|credential).*").matches(name)
        return if (sensitive) "[REDACTED]" else redact(value)
    }

    private fun redact(value: String): String {
        var safe = Regex("(?i)(bearer\\s+)[A-Za-z0-9._~-]{12,}").replace(value) { it.groupValues[1] + "[REDACTED]" }
        safe = Regex("(?i)([?&](?:token|access_token|refresh_token|key|secret|password|auth)=)[^&\\s]+").replace(safe) { it.groupValues[1] + "[REDACTED]" }
        safe = Regex("(?i)\\b(api[_-]?key|client[_-]?secret|access[_-]?token|refresh[_-]?token|password|passwd|authorization|credential)\\b(\\s*[:=]\\s*)[\\\"']?[^\\s\\\"',;<>]+").replace(safe) { it.groupValues[1] + it.groupValues[2] + "[REDACTED]" }
        safe = Regex("(?is)-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----").replace(safe, "[REDACTED PRIVATE KEY BLOCK]")
        return safe
    }

    private fun escape(value: String): String = value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    private fun Pool.get(index: Int): String = getOrNull(index) ?: "<string-index:$index>"
    private fun Pool.getOrNull(index: Int): String? = if (index >= 0) strings.getOrNull(index) else null
    private fun u16(b: ByteBuffer, p: Int): Int = b.getShort(p).toInt() and 0xffff
    private fun u32(b: ByteBuffer, p: Int): Long = b.getInt(p).toLong() and 0xffffffffL

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun buildResult(files: List<DecodedAndroidXml>, containers: Int, skipped: Int, truncated: Int, total: Long): AndroidBinaryXmlAnalysis {
        val report = buildString {
            appendLine("[ANDROID BINARY XML — DECODED STRUCTURE]")
            appendLine("APK containers inspected: $containers; binary XML files decoded/attempted: ${files.size}; skipped: $skipped; truncated: $truncated; bytes read: $total")
            appendLine("Bounds: $MAX_FILES files, $MAX_FILE_BYTES bytes/file, $MAX_TOTAL_BYTES bytes total across base and split APKs.")
            appendLine("This decodes compiled XML chunk structure, element names, attributes and typed values. Attribute resource IDs may remain unresolved as @0x... / ?0x...; resource table (resources.arsc) is NOT decoded.")
            files.forEach { file ->
                appendLine()
                appendLine("===== ${file.apkRole}:${file.path} | ${file.status} | ${file.bytes} bytes | SHA256=${file.sha256} | elements=${file.elements} | attributes=${file.attributes} =====")
                appendLine(file.xml)
                appendLine("===== END ${file.path} =====")
            }
            if (files.isEmpty()) appendLine("No target binary XML files were decoded. This may mean none were present, files were plain text, or collection limits/format prevented decoding.")
            appendLine("LIMITS: Does not reconstruct source layout files, styles/theme inheritance, resource aliases, full resources.arsc values, runtime view hierarchy, or dynamic UI. No app code is executed.")
        }
        return AndroidBinaryXmlAnalysis(files, containers, skipped, truncated, total, report)
    }
}
