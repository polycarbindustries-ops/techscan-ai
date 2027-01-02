package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ApkAssetEvidenceLedgerMapperTest {
    private fun asset(role: String, path: String, hash: String) =
        ApkTextFile(role, path, 12, hash, 2, "JSON", "{\"ok\":true}")

    @Test fun mapsReadableAssetWithExactProvenanceAndHash() {
        val entry = ApkAssetEvidenceLedgerMapper.toEntries(
            listOf(asset("split-2", "assets/config.json", "abc123")),
            "2027-01-02T00:00:00Z"
        ).single()
        assertEquals("VERIFIED", entry.label)
        assertEquals("split-2:assets/config.json", entry.locator)
        assertTrue(entry.claim.contains("SHA-256=abc123"))
        assertTrue(entry.limitations.contains("does not prove runtime use"))
    }

    @Test fun emitsUnknownWhenNoReadableAssetsExist() {
        val entry = ApkAssetEvidenceLedgerMapper.toEntries(emptyList(), "now").single()
        assertEquals("UNKNOWN", entry.label)
        assertTrue(entry.limitations.contains("does not prove the APK contains no assets"))
    }

    @Test fun boundsLedgerEntries() {
        val files = (1..(ApkAssetEvidenceLedgerMapper.MAX_LEDGER_ASSETS + 10))
            .map { asset("base", "assets/$it.json", "hash-$it") }
        val entries = ApkAssetEvidenceLedgerMapper.toEntries(files, "now")
        assertEquals(ApkAssetEvidenceLedgerMapper.MAX_LEDGER_ASSETS, entries.size)
    }
}
