package com.polycarb.techscanai

import java.io.InputStream
import java.security.MessageDigest

data class BoundedHashResult(val sha256: String?, val bytesRead: Long, val complete: Boolean)

/** Hashes no more than maxBytes and reads at most one extra byte to detect truncation. */
object BoundedEntryHasher {
    fun sha256(input: InputStream, maxBytes: Long): BoundedHashResult {
        require(maxBytes >= 0L) { "Hash byte limit must not be negative." }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (total < maxBytes) {
            val request = minOf(buffer.size.toLong(), maxBytes - total).toInt()
            val count = input.read(buffer, 0, request)
            if (count < 0) {
                return BoundedHashResult(digest.digest().joinToString("") { "%02x".format(it) }, total, true)
            }
            if (count == 0) continue
            digest.update(buffer, 0, count)
            total += count
        }
        if (input.read() >= 0) return BoundedHashResult(null, total, false)
        return BoundedHashResult(digest.digest().joinToString("") { "%02x".format(it) }, total, true)
    }
}
