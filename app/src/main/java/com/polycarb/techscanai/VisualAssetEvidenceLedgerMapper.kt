package com.polycarb.techscanai

/** Maps imported visual-asset byte metadata into the common evidence ledger. */
object VisualAssetEvidenceLedgerMapper {
    const val MAX_LEDGER_ASSETS = 300

    fun toEntries(collection: VisualAssetCollection, collectedAt: String): List<EvidenceLedgerEntry> {
        val selected = collection.assets.take(MAX_LEDGER_ASSETS)
        if (selected.isEmpty()) {
            return listOf(EvidenceLedgerEntry(
                id = "APK-VISUAL-ASSET-UNKNOWN",
                category = "Visual asset inventory",
                claim = "No supported visual asset was collected within the bounded APK inspection.",
                label = "UNKNOWN",
                source = "TechScan AI Smart Asset Collector",
                locator = "base APK and selected split APKs",
                method = "Bounded read-only ZIP entry inspection and content hashing",
                collectedAt = collectedAt,
                confidence = "NOT_RATED",
                limitations = "This does not prove visual assets are absent. Unsupported, encrypted, oversized, inaccessible, runtime-generated or bundled assets may remain unavailable."
            ))
        }
        return selected.mapIndexed { index, asset ->
            val rights = if (asset.licenseStatus == "VERIFIED_PUBLIC_DOMAIN_OR_CC0") {
                "An independent PD/CC0 allowlist entry was supplied to the collector; verify the underlying licence evidence before reuse."
            } else {
                "Rights are unverified and the asset remains quarantined; APK presence does not grant reuse rights."
            }
            EvidenceLedgerEntry(
                id = "APK-VISUAL-${index + 1}",
                category = "Visual asset inventory",
                claim = "Visual asset bytes observed: format=${asset.format}; bytes=${asset.bytes}; SHA-256=${asset.sha256}; rights=${asset.licenseStatus}.",
                label = "VERIFIED",
                source = "TechScan AI Smart Asset Collector",
                locator = "${asset.apkRole}:${asset.originalPath}",
                method = "Bounded ZIP extraction and SHA-256 over collected asset bytes",
                collectedAt = collectedAt,
                confidence = "HIGH",
                limitations = "VERIFIED applies only to the extracted bytes, path, format, size and hash. It does not prove runtime use, semantic content, publisher ownership, licence authenticity or permission to reuse. $rights"
            )
        }
    }
}
