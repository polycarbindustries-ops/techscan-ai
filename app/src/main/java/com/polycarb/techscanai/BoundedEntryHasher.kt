package com.polycarb.techscanai

import java.io.InputStream
import java.security.MessageDigest

data class BoundedHashResult(val sha256: String?, val bytesRead: Long, val complete: Boolean)

/** Hashes at most maxBytes from a stream and refuses to label a truncated prefix as a file hash. */
object BoundedEntryHasher {
    fun sha256(input: InputStream, maxBytes: Long): BoundedHashResult {
        require(maxBytes >= 0L) { "Hash byte limit must not be negative." }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val remaining = maxBytes - total
            val request = minOf(buffer.size.toLong(), remaining + 1L).toInt().coerceAtLeast(1)
            val count = input.read(buffer, 0, request)
            if (count < 0) {
                return BoundedHashResult(
                    digest.digest().joinToString("") { "%02x".format(it) },
                    total,
                    true
                )
            }
            if (count.toLong() > remaining) {
                return BoundedHashResult(null, total, false)
            }
            digest.update(buffer, 0, count)
            total += count
        }
    }
}
