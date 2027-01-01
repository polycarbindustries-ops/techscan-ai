package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

data class UnityBundleHeaderRecord(
    val apkRole: String,
    val path: String,
    val signature: String,
    val bytesRead: Int,
    val status: String,
    val formatVersion: Long?,
    val unityVersion: String?,
    val unityRevision: String?,
    val declaredFileBytes: Long?,
    val compressedInfoBytes: Long?,
    val uncompressedInfoBytes: Long?,
    val flags: Long?
)

/**
 * Bounded, read-only Unity bundle header inspection. Payload blocks are not decoded.
 * Header fields are emitted only when the signature and required byte ranges validate.
 */
object UnityBundleHeaderAnalyzer {
    const val MAX_HEADER_BYTES = 64 * 1024
    const val MAX_BUNDLES = 100
    private val knownSignatures = listOf("UnityFS", "UnityWeb", "UnityRaw")

    fun inspect(apkPaths: List<Pair<String, String>>): List<UnityBundleHeaderRecord> {
        val records = mutableListOf<UnityBundleHeaderRecord>()
        apkPaths.forEach { (role, apkPath) ->
            if (records.size >= MAX_BUNDLES || apkPath.isBlank()) return@forEach
            try {
                ZipFile(apkPath).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements() && records.size < MAX_BUNDLES) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.substringAfterLast('.', "").lowercase()
                                .let { it in setOf("ab", "assetbundle", "bundle", "unity3d") }) continue
                        val bytes = zip.getInputStream(entry).use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(4096)
                            var total = 0
                            while (total < MAX_HEADER_BYTES) {
                                val n = input.read(buffer, 0, minOf(buffer.size, MAX_HEADER_BYTES - total))
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                total += n
                            }
                            out.toByteArray()
                        }
                        records += parse(role, entry.name, bytes, entry.size)
                    }
                }
            } catch (_: Exception) { /* container failure is reported by the parent analyzer */ }
        }
        return records
    }

    fun parse(role: String, path: String, bytes: ByteArray, declaredBytes: Long): UnityBundleHeaderRecord {
        val signature = knownSignatures.firstOrNull { name ->
            bytes.size >= name.length + 1 &&
                bytes.copyOfRange(0, name.length).toString(Charsets.US_ASCII) == name &&
                bytes[name.length].toInt() == 0
        } ?: return UnityBundleHeaderRecord(role, path, "UNKNOWN", bytes.size,
            "SIGNATURE_NOT_RECOGNIZED_PAYLOAD_NOT_DECODED", null, null, null, null, null, null, null)

        if (signature != "UnityFS") {
            return UnityBundleHeaderRecord(role, path, signature, bytes.size,
                "LEGACY_SIGNATURE_ONLY_PAYLOAD_NOT_DECODED", null, null, null, null, null, null, null)
        }
        return try {
            val cursor = Cursor(bytes, signature.length + 1)
            val version = cursor.u32()
            val unityVersion = cursor.cString(128)
            val revision = cursor.cString(128)
            val fileBytes = cursor.u64()
            val compressed = cursor.u32()
            val uncompressed = cursor.u32()
            val flags = cursor.u32()
            val valid = version in 6L..100L && fileBytes >= 0 && compressed <= MAX_HEADER_BYTES.toLong() * 1024 &&
                uncompressed <= 512L * 1024 * 1024
            if (!valid) UnityBundleHeaderRecord(role, path, signature, bytes.size,
                "HEADER_FIELDS_OUT_OF_SUPPORTED_RANGE_PAYLOAD_NOT_DECODED", null, null, null, null, null, null, null)
            else UnityBundleHeaderRecord(role, path, signature, bytes.size,
                if (declaredBytes > 0 && fileBytes != declaredBytes) "HEADER_PARSED_SIZE_MISMATCH_PAYLOAD_NOT_DECODED"
                else "HEADER_PARSED_PAYLOAD_NOT_DECODED",
                version, unityVersion, revision, fileBytes, compressed, uncompressed, flags)
        } catch (_: Exception) {
            UnityBundleHeaderRecord(role, path, signature, bytes.size,
                "TRUNCATED_OR_MALFORMED_HEADER_PAYLOAD_NOT_DECODED", null, null, null, null, null, null, null)
        }
    }

    fun toJson(records: List<UnityBundleHeaderRecord>): JSONArray = JSONArray(records.map { r ->
        JSONObject().put("apk_role", r.apkRole).put("path", r.path).put("signature", r.signature)
            .put("bytes_read", r.bytesRead).put("status", r.status)
            .put("format_version", r.formatVersion ?: JSONObject.NULL)
            .put("unity_version", r.unityVersion ?: JSONObject.NULL)
            .put("unity_revision", r.unityRevision ?: JSONObject.NULL)
            .put("declared_file_bytes", r.declaredFileBytes ?: JSONObject.NULL)
            .put("compressed_info_bytes", r.compressedInfoBytes ?: JSONObject.NULL)
            .put("uncompressed_info_bytes", r.uncompressedInfoBytes ?: JSONObject.NULL)
            .put("flags", r.flags ?: JSONObject.NULL)
    })

    private class Cursor(private val data: ByteArray, private var pos: Int) {
        private fun requireBytes(n: Int) { require(n >= 0 && pos <= data.size - n) { "truncated" } }
        fun u32(): Long {
            requireBytes(4)
            val v = ((data[pos].toLong() and 255) shl 24) or
                ((data[pos + 1].toLong() and 255) shl 16) or
                ((data[pos + 2].toLong() and 255) shl 8) or
                (data[pos + 3].toLong() and 255)
            pos += 4
            return v
        }
        fun u64(): Long {
            val hi = u32()
            val lo = u32()
            require(hi <= 0x7fffffffL) { "overflow" }
            return (hi shl 32) or lo
        }
        fun cString(max: Int): String {
            val start = pos
            while (pos < data.size && pos - start <= max && data[pos].toInt() != 0) pos++
            require(pos < data.size && pos - start <= max) { "unterminated string" }
            val value = data.copyOfRange(start, pos).toString(Charsets.UTF_8)
            pos++
            return value
        }
    }
}
