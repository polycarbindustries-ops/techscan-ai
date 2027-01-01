package com.polycarb.techscanai

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class BoundedEntryHasherTest {
    private fun expected(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun hashesCompleteStreamBelowLimit() {
        val bytes = "techscan-evidence".toByteArray()
        val result = BoundedEntryHasher.sha256(ByteArrayInputStream(bytes), 100)
        assertTrue(result.complete)
        assertEquals(bytes.size.toLong(), result.bytesRead)
        assertEquals(expected(bytes), result.sha256)
    }

    @Test fun hashesStreamExactlyAtLimit() {
        val bytes = ByteArray(64) { it.toByte() }
        val result = BoundedEntryHasher.sha256(ByteArrayInputStream(bytes), 64)
        assertTrue(result.complete)
        assertEquals(expected(bytes), result.sha256)
    }

    @Test fun refusesToHashStreamThatExceedsLimit() {
        val bytes = ByteArray(65) { it.toByte() }
        val result = BoundedEntryHasher.sha256(ByteArrayInputStream(bytes), 64)
        assertFalse(result.complete)
        assertNull(result.sha256)
        assertEquals(64L, result.bytesRead)
    }

    @Test fun supportsEmptyStream() {
        val result = BoundedEntryHasher.sha256(ByteArrayInputStream(ByteArray(0)), 0)
        assertTrue(result.complete)
        assertEquals(expected(ByteArray(0)), result.sha256)
    }

    @Test fun rejectsNegativeLimit() {
        try {
            BoundedEntryHasher.sha256(ByteArrayInputStream(ByteArray(0)), -1)
            fail("Expected negative limit to be rejected.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("not be negative"))
        }
    }
}
