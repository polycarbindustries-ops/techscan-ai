package com.polycarb.techscanai

data class ApkSetPart(
    val filePath: String,
    val packageName: String?,
    val versionCode: Long,
    val splitName: String?,
    val isBase: Boolean,
    val signerSha256: Set<String> = emptySet()
)

data class ApkSetValidationResult(
    val valid: Boolean,
    val error: String = "",
    val baseFilePath: String = "",
    val splitFilePaths: List<String> = emptyList(),
    val signerStatus: String = "UNAVAILABLE"
)

/** Validates selected APK-set metadata without installing or executing any APK. */
object ApkSetIntegrityValidator {
    fun validate(parts: List<ApkSetPart>): ApkSetValidationResult {
        if (parts.isEmpty()) return ApkSetValidationResult(false, "Select at least one APK.")
        if (parts.any { it.filePath.isBlank() }) return ApkSetValidationResult(false, "An APK file path is missing.")
        if (parts.map { it.filePath }.distinct().size != parts.size) return ApkSetValidationResult(false, "The same APK file was selected more than once.")
        val packageName = parts.first().packageName?.takeIf { it.isNotBlank() }
            ?: return ApkSetValidationResult(false, "APK package identifier is missing.")
        val version = parts.first().versionCode
        if (parts.any { it.packageName != packageName || it.versionCode != version }) {
            return ApkSetValidationResult(false, "All selected APKs must belong to the same package and version.")
        }
        val bases = parts.filter { it.isBase }
        if (bases.size != 1) return ApkSetValidationResult(false, "Select exactly one base APK together with any split APKs.")
        val splits = parts.filterNot { it.isBase }
        if (splits.any { it.splitName.isNullOrBlank() }) {
            return ApkSetValidationResult(false, "Every non-base APK must expose exactly one split name.")
        }
        val splitNames = splits.map { it.splitName!! }
        if (splitNames.distinct().size != splitNames.size) {
            return ApkSetValidationResult(false, "Duplicate split APK names were selected.")
        }
        val signerSets = parts.map { it.signerSha256 }
        val available = signerSets.filter { it.isNotEmpty() }
        if (available.size > 1 && available.distinct().size != 1) {
            return ApkSetValidationResult(false, "APK signer certificates do not match across the selected set.")
        }
        val signerStatus = when {
            available.isEmpty() -> "UNAVAILABLE"
            available.size != parts.size -> "PARTIAL"
            else -> "MATCHED"
        }
        return ApkSetValidationResult(
            valid = true,
            baseFilePath = bases.single().filePath,
            splitFilePaths = splits.map { it.filePath },
            signerStatus = signerStatus
        )
    }
}
