package com.polycarb.techscanai

import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

data class PublicOnlineEvidenceResult(
    val success: Boolean,
    val report: String,
    val sourceUrl: String,
    val sha256: String = "",
    val status: String
)

/** User-confirmed, read-only importer for one public HTTPS document. */
object PublicOnlineEvidenceFetcher {
    const val MAX_BYTES = 256 * 1024
    private const val TIMEOUT_MS = 7000
    private const val MAX_REDIRECTS = 3

    fun validatePublicHttpsUrl(raw: String): String? {
        val uri = try { URI(raw.trim()) } catch (_: Exception) { return "Invalid URL." }
        if (!uri.scheme.equals("https", ignoreCase = true)) return "Only HTTPS public pages are allowed."
        if (uri.rawUserInfo != null) return "URLs containing usernames or passwords are not allowed."
        val host = uri.host?.lowercase() ?: return "URL must contain a valid public hostname."
        if (!host.contains('.') || host == "localhost" || host.endsWith(".local")) return "Local or incomplete hostnames are not allowed."
        if (uri.port != -1 && uri.port != 443) return "Only the standard HTTPS port is allowed."
        if (host.matches(Regex("[0-9.]+")) || host.contains(':')) return "IP-address URLs are not allowed; use a public domain name."
        return null
    }

    fun fetch(rawUrl: String, userConfirmedPublicAuthorization: Boolean): PublicOnlineEvidenceResult {
        if (!userConfirmedPublicAuthorization) return failure(rawUrl, "User confirmation is required before online access.")
        validatePublicHttpsUrl(rawUrl)?.let { return failure(rawUrl, it) }
        var current = URI(rawUrl.trim()).normalize()
        val originalHost = current.host.lowercase()
        repeat(MAX_REDIRECTS + 1) { redirectIndex ->
            val host = current.host.lowercase()
            if (host != originalHost) return failure(rawUrl, "Cross-domain redirects are blocked.")
            val addresses = try { InetAddress.getAllByName(host) } catch (_: Exception) {
                return failure(rawUrl, "Public hostname could not be resolved.")
            }
            if (addresses.isEmpty() || addresses.any {
                    it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress ||
                        it.isSiteLocalAddress || it.isMulticastAddress
                }) return failure(rawUrl, "Private, local or reserved network destinations are blocked.")

            var connection: HttpsURLConnection? = null
            try {
                connection = current.toURL().openConnection() as HttpsURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "text/html,text/plain,application/json,application/xml;q=0.9")
                connection.setRequestProperty("User-Agent", "TechScanAI-PublicEvidence/1.0")
                connection.setRequestProperty("Accept-Encoding", "identity")
                val status = connection.responseCode
                if (status in 300..399) {
                    if (redirectIndex >= MAX_REDIRECTS) return failure(rawUrl, "Redirect limit reached.")
                    val location = connection.getHeaderField("Location") ?: return failure(rawUrl, "Redirect did not include a destination.")
                    val next = current.resolve(location).normalize()
                    validatePublicHttpsUrl(next.toString())?.let { return failure(rawUrl, "Redirect blocked: $it") }
                    if (!next.host.equals(originalHost, ignoreCase = true)) return failure(rawUrl, "Cross-domain redirects are blocked.")
                    current = next
                    return@repeat
                }
                if (status !in 200..299) return failure(rawUrl, "Public page returned HTTP $status.")
                val contentType = connection.contentType.orEmpty().lowercase()
                if (!(contentType.startsWith("text/") || contentType.contains("json") || contentType.contains("xml"))) {
                    return failure(rawUrl, "Only readable text, HTML, JSON or XML documents are accepted.")
                }
                if (connection.contentLengthLong > MAX_BYTES) return failure(rawUrl, "Document exceeds the 262144 byte safety limit.")
                val bytes = connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (output.size() + n > MAX_BYTES) return failure(rawUrl, "Document exceeded the 262144 byte safety limit.")
                        output.write(buffer, 0, n)
                    }
                    output.toByteArray()
                }
                val body = bytes.toString(Charsets.UTF_8)
                val readable = body.replace(Regex("(?is)<script[^>]*>.*?</script>|<style[^>]*>.*?</style>"), " ")
                    .replace(Regex("(?s)<[^>]+>"), " ")
                    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
                    .replace(Regex("\\s+"), " ").trim()
                    .take(18000)
                val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                val report = buildString {
                    appendLine("PUBLIC ONLINE SOURCE — EXTERNAL / NOT INDEPENDENTLY VERIFIED")
                    appendLine("Requested URL: $rawUrl")
                    appendLine("Final URL: $current")
                    appendLine("HTTP status: $status")
                    appendLine("Content-Type: $contentType")
                    appendLine("Fetched UTC: " + java.time.Instant.now())
                    appendLine("Downloaded bytes: " + bytes.size)
                    appendLine("SHA-256: $digest")
                    appendLine("Evidence status: EXTERNAL_UNVERIFIED")
                    appendLine("Method: user-confirmed, read-only HTTPS GET; no credentials; no scripts executed.")
                    appendLine("Content excerpt (maximum 18,000 characters):")
                    appendLine(readable.ifBlank { "[No readable text extracted]" })
                    appendLine()
                    appendLine("ChatGPT instruction: verify publisher, date and claims independently; cite the original page; do not treat this imported page as proof of private runtime/server behaviour.")
                }
                return PublicOnlineEvidenceResult(true, report, current.toString(), digest, "Public page imported as EXTERNAL_UNVERIFIED.")
            } catch (e: Exception) {
                return failure(rawUrl, "Fetch failed safely: " + e.javaClass.simpleName + ".")
            } finally {
                connection?.disconnect()
            }
        }
        return failure(rawUrl, "No document was imported.")
    }

    private fun failure(url: String, message: String) =
        PublicOnlineEvidenceResult(false, "", url, status = message)
}
