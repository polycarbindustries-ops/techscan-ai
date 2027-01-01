package com.polycarb.techscanai

/** Converts bounded readable APK text inventory into provenance-aware ledger entries. */
object ApkAssetEvidenceLedgerMapper {
    const val MAX_LEDGER_ASSETS = 300

    fun toEntries(files: List<ApkTextFile>, collectedAt: String): List<EvidenceLedgerEntry> {
        val selected = files.take(MAX_LEDGER_ASSETS)
        if (selected.isEmpty()) {
            return listOf(
                EvidenceLedgerEntry(
                    id = "APK-TEXT-UNKNOWN",
                    category = "Readable packaged text assets",
                    claim = "No readable packaged text asset was recovered within the bounded inspection.",
                    label = "UNKNOWN",
                    source = "Bounded APK text asset analyzer",
                    locator = "base APK and selected split APKs",
                    method = "Read-only ZIP entry inspection and bounded UTF-8 decoding",
                    collectedAt = collectedAt,
                    confidence = "NOT_RATED",
                    limitations = "No readable text does not prove the APK contains no assets; binary, encrypted, unsupported, oversized or unselected split content may remain."
                )
            )
        }
        return selected.mapIndexed { index, file ->
            EvidenceLedgerEntry(
                id = "APK-TEXT-${index + 1}",
                category = "Readable packaged text assets",
                claim = "Readable packaged text file observed: ${file.language}; ${file.bytes} bytes; ${file.lines} decoded lines; SHA-256=${file.sha256}.",
                label = "VERIFIED",
                source = "Bounded APK text asset analyzer",
                locator = "${file.apkRole}:${file.path}",
                method = "Bounded ZIP extraction, UTF-8 decoding and SHA-256 over original observed bytes",
                collectedAt = collectedAt,
                confidence = "HIGH",
                limitations = "Hash identifies the inspected file bytes; displayed text may have likely secrets redacted. Presence does not prove runtime use, original source status, publisher ownership or reuse rights."
            )
        }
    }
}
