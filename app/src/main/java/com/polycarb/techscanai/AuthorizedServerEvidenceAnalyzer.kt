package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class AuthorizedServerEvidenceInput(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val truncated: Boolean = false
)

data class AuthorizedServerEvidenceResult(
    val report: String,
    val json: JSONObject,
    val acceptedRecords: Int,
    val skippedRecords: Int
)

/**
 * Parses user-supplied evidence from systems they own or are authorized to assess.
 * This analyzer never makes network requests and treats every assertion as supplied,
 * not independently verified.
 */
object AuthorizedServerEvidenceAnalyzer {
    const val MAX_FILES = 10
    const val MAX_FILE_BYTES = 4 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 10 * 1024 * 1024
    const val MAX_RECORDS = 500
    const val MAX_TEXT_CHARS = 100_000
    private val secret = Regex("""(?i)(authorization\s*[:=]\s*(?:bearer\s+)?|(?:access[_-]?token|refresh[_-]?token|api[_-]?key|client[_-]?secret|password|passwd|signature|session[_-]?token)\s*["']?\s*[:=]\s*["']?)[^\s,"'&}]+""")
    private val url = Regex("""(?i)https?://[A-Za-z0-9.-]+(?::\d{1,5})?(?:/[^\s"'<>]*)?""")
    private val hostLine = Regex("""(?i)(?:host|hostname|domain|name|server_name)\s*[:=]\s*([A-Za-z0-9.-]+\.[A-Za-z]{2,24})""")
    private val dnsLine = Regex("""(?i)(?:^|\s)(?:A|AAAA|CNAME|NS|MX)\s+(?:[0-9]+\s+)?(?:IN\s+)?([A-Za-z0-9.-]+\.[A-Za-z]{2,24})""")
    private val dnsAnswerLine = Regex("""(?im)^([A-Za-z0-9.-]+\.[A-Za-z]{2,24})\.?\s+(?:[0-9]+\s+)?(?:IN\s+)?(?:A|AAAA|CNAME|NS|MX)\s+""")
    private val tlsLine = Regex("""(?i)(subject|issuer|not before|not after|valid from|valid to|sha-?256 fingerprint)\s*[:=]\s*([^\r\n]{1,300})""")
    private val pathKey = setOf("path", "paths", "url", "uri", "endpoint", "servers", "host", "hostname", "domain", "name")

    fun import(
        inputs: List<AuthorizedServerEvidenceInput>,
        staticEvidence: ServerIntelligenceResult?,
        importedAtUtc: String,
        authorizationConfirmed: Boolean
    ): AuthorizedServerEvidenceResult {
        val records = JSONArray()
        val evidenceHosts = linkedSetOf<String>()
        var skipped = 0
        var accepted = 0
        var total = 0
        inputs.take(MAX_FILES).forEach { input ->
            val bytes = input.bytes
            val invalid = bytes.isEmpty() || input.truncated || bytes.size > MAX_FILE_BYTES || total + bytes.size > MAX_TOTAL_BYTES
            val hash = sha256(bytes)
            val name = input.fileName.take(180)
            if (invalid) {
                skipped++
                records.put(JSONObject().put("file_name", name).put("sha256", hash)
                    .put("bytes", bytes.size).put("status", "INCOMPLETE_OR_LIMIT_EXCEEDED")
                    .put("claim_trust", "EXTERNAL_UNVERIFIED"))
            } else {
                total += bytes.size
                val raw = String(bytes, Charsets.UTF_8).take(MAX_TEXT_CHARS)
                val ext = name.substringAfterLast('.', "").lowercase()
                val expectsJson = ext == "json" || input.mimeType.contains("json", true)
                val structured = if (expectsJson) runCatching { JSONObject(raw) }.getOrNull() else null
                val urls = linkedSetOf<String>()
                val hosts = linkedSetOf<String>()
                val tls = linkedSetOf<String>()
                url.findAll(raw).take(MAX_RECORDS).forEach { match ->
                    val safe = redact(match.value)
                    urls.add(safe)
                    runCatching { java.net.URI(safe).host?.lowercase() }.getOrNull()?.let { hosts.add(it) }
                }
                hostLine.findAll(raw).take(MAX_RECORDS).forEach { hosts.add(it.groupValues[1].lowercase().trimEnd('.')) }
                dnsLine.findAll(raw).take(MAX_RECORDS).forEach { hosts.add(it.groupValues[1].lowercase().trimEnd('.')) }
                dnsAnswerLine.findAll(raw).take(MAX_RECORDS).forEach { hosts.add(it.groupValues[1].lowercase().trimEnd('.')) }
                tlsLine.findAll(raw).take(100).forEach { tls.add(redact(it.value).take(320)) }
                if (structured != null) collectJsonHosts(structured, hosts, urls, 0)
                val safePreview = redact(raw).take(2500)
                val status = when {
                    structured != null -> "JSON_PARSED_SUPPLIED_EVIDENCE"
                    expectsJson -> "JSON_PARSE_FAILED"
                    raw.isNotBlank() -> "TEXT_PARSED_SUPPLIED_EVIDENCE"
                    else -> "EMPTY_CONTENT"
                }
                val auth = if (authorizationConfirmed) "USER_CONFIRMED_AUTHORIZED_SCOPE" else "AUTHORIZATION_NOT_CONFIRMED"
                records.put(JSONObject()
                    .put("file_name", name).put("mime_type", input.mimeType.take(100))
                    .put("bytes", bytes.size).put("sha256", hash).put("imported_at_utc", importedAtUtc)
                    .put("status", status).put("authorization_status", auth)
                    .put("claim_trust", "USER_SUPPLIED_AUTHORIZED_EVIDENCE_NOT_INDEPENDENTLY_VERIFIED")
                    .put("candidate_urls", JSONArray(urls.take(MAX_RECORDS)))
                    .put("candidate_hosts", JSONArray(hosts.take(MAX_RECORDS)))
                    .put("tls_summary_lines", JSONArray(tls.take(100)))
                    .put("redacted_preview", safePreview)
                    .put("warning", (if (expectsJson && structured == null) "JSON syntax was not parsed. " else "") + (if (raw.length >= MAX_TEXT_CHARS) "Text preview/analysis was bounded. " else "") + "Source origin, scope, timestamp and factual accuracy are not independently verified; credentials are redacted.")
                )
                evidenceHosts.addAll(hosts)
                accepted++
            }
        }
        if (inputs.size > MAX_FILES) skipped += inputs.size - MAX_FILES
        val apkHosts = staticEvidence?.domains.orEmpty().map { it.lowercase() }.toSet()
        val matches = evidenceHosts.intersect(apkHosts).sorted()
        val suppliedOnly = evidenceHosts.subtract(apkHosts).sorted()
        val apkOnly = apkHosts.subtract(evidenceHosts).sorted()
        val correlation = JSONObject()
            .put("matching_hosts", JSONArray(matches))
            .put("supplied_hosts_not_in_apk_static_evidence", JSONArray(suppliedOnly))
            .put("apk_static_hosts_not_in_supplied_evidence", JSONArray(apkOnly))
            .put("correlation_limit", "String overlap only; does not prove runtime use, ownership, or server behavior.")
        val json = JSONObject()
            .put("schema_version", "1.0")
            .put("collection_mode", "USER_SUPPLIED_PASSIVE_SERVER_EVIDENCE_IMPORT")
            .put("network_requests_made", false)
            .put("private_server_accessed", false)
            .put("authorization_confirmed_by_user", authorizationConfirmed)
            .put("records", records)
            .put("accepted_file_count", accepted)
            .put("skipped_file_count", skipped)
            .put("apk_static_correlation", correlation)
            .put("all_claims_independently_verified", false)
        val report = buildString {
            appendLine("[AUTHORIZED SERVER EVIDENCE — USER-SUPPLIED]")
            appendLine("Files accepted: $accepted | skipped/limited: $skipped")
            appendLine("Authorization confirmation: ${if (authorizationConfirmed) "USER CONFIRMED" else "NOT CONFIRMED"}")
            appendLine("Network requests made: NO | Private server accessed: NO")
            appendLine("APK/static host overlap: ${matches.size}")
            appendLine("Supplied hosts not seen in APK strings: ${suppliedOnly.size}")
            appendLine("APK static hosts absent from supplied evidence: ${apkOnly.size}")
            appendLine()
            appendLine("MATCHING HOSTS: ${matches.joinToString().ifBlank { "None" }}")
            appendLine("SUPPLIED-ONLY HOSTS: ${suppliedOnly.joinToString().ifBlank { "None" }}")
            appendLine("APK-ONLY HOSTS: ${apkOnly.joinToString().ifBlank { "None" }}")
            appendLine()
            appendLine("Each record retains file name, byte count, SHA-256, import time, parse status and redacted preview.")
            appendLine("DNS/TLS/OpenAPI/log assertions are user-supplied and NOT independently verified. Host overlap is not proof of runtime use, publisher ownership, live server state or backend implementation.")
            appendLine("Credentials and common secret fields are redacted. Do not import private user data or credentials.")
        }
        json.put("report", report)
        return AuthorizedServerEvidenceResult(report, json, accepted, skipped)
    }

    private fun collectJsonHosts(value: Any?, hosts: MutableSet<String>, urls: MutableSet<String>, depth: Int) {
        if (depth > 12 || hosts.size >= MAX_RECORDS || urls.size >= MAX_RECORDS) return
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = value.opt(key)
                    if (key.lowercase() in pathKey && child is String) {
                        url.findAll(child).forEach { match ->
                            val safe = redact(match.value)
                            urls.add(safe)
                            runCatching { java.net.URI(safe).host?.lowercase() }.getOrNull()?.let { hosts.add(it) }
                        }
                        if (child.matches(Regex("""(?i)[A-Za-z0-9.-]+\.[A-Za-z]{2,24}"""))) hosts.add(child.lowercase())
                    }
                    collectJsonHosts(child, hosts, urls, depth + 1)
                }
            }
            is JSONArray -> for (i in 0 until minOf(value.length(), MAX_RECORDS)) collectJsonHosts(value.opt(i), hosts, urls, depth + 1)
        }
    }

    private fun redact(value: String): String = secret.replace(value) { it.groupValues[1] + "[REDACTED]" }
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
