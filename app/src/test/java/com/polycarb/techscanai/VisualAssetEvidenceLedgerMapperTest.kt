package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class VisualAssetEvidenceLedgerMapperTest {
    private fun asset(
        role: String = "base",
        path: String = "assets/texture.png",
        license: String = "UNVERIFIED_QUARANTINE"
    ) = CollectedVisualAsset(role, path, "UNVERIFIED/$role/$path", "PNG", 128, "abc123", license)

    @Test fun mapsExactPathHashAndQuarantineRights() {
        val collection = VisualAssetCollection(listOf(asset()), 2, 1, 128, "report", byteArrayOf())
        val entry = VisualAssetEvidenceLedgerMapper.toEntries(collection, "2027-01-02T00:00:00Z").single()
        assertEquals("VERIFIED", entry.label)
        assertEquals("base:assets/texture.png", entry.locator)
        assertTrue(entry.claim.contains("SHA-256=abc123"))
        assertTrue(entry.limitations.contains("remains quarantined"))
        assertTrue(entry.limitations.contains("does not grant reuse rights"))
    }

    @Test fun preservesSplitAndAllowlistedStatusWithoutClaimingRuntimeUse() {
        val collection = VisualAssetCollection(
            listOf(asset("split-2", "assets/model.glb", "VERIFIED_PUBLIC_DOMAIN_OR_CC0")),
            0, 0, 128, "report", byteArrayOf()
        )
        val entry = VisualAssetEvidenceLedgerMapper.toEntries(collection, "now").single()
        assertEquals("split-2:assets/model.glb", entry.locator)
        assertTrue(entry.claim.contains("VERIFIED_PUBLIC_DOMAIN_OR_CC0"))
        assertTrue(entry.limitations.contains("does not prove runtime use"))
        assertTrue(entry.limitations.contains("verify the underlying licence evidence"))
    }

    @Test fun emitsUnknownWhenNoAssetsWereCollected() {
        val collection = VisualAssetCollection(emptyList(), 4, 0, 0, "report", byteArrayOf())
        val entry = VisualAssetEvidenceLedgerMapper.toEntries(collection, "now").single()
        assertEquals("UNKNOWN", entry.label)
        assertTrue(entry.limitations.contains("does not prove visual assets are absent"))
    }

    @Test fun capsLedgerEntries() {
        val assets = (1..(VisualAssetEvidenceLedgerMapper.MAX_LEDGER_ASSETS + 5))
            .map { asset(path = "assets/$it.png") }
        val collection = VisualAssetCollection(assets, 0, 0, 0, "report", byteArrayOf())
        assertEquals(
            VisualAssetEvidenceLedgerMapper.MAX_LEDGER_ASSETS,
            VisualAssetEvidenceLedgerMapper.toEntries(collection, "now").size
        )
    }
}
