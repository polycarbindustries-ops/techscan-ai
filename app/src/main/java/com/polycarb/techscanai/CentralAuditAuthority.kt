package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

enum class AuditScope {
    STATIC_APK_ANALYSIS,
    MANIFEST_REVIEW,
    ASSET_INVENTORY,
    SOURCE_IMPORT,
    MANUAL_GAMEPLAY_OBSERVATION,
    SCREENSHOT_IMPORT,
    EXTERNAL_TOOL_REPORT_IMPORT,
    USER_SUPPLIED_SERVER_EVIDENCE
}

data class AuditAuthorization(
    val hasWrittenPermission: Boolean,
    val authorizationStatus: String,
    val permissionReference: String,
    val targetPackageId: String,
    val targetVersion: String,
    val scopes: Set<AuditScope>
) {
    fun allows(scope: AuditScope, packageId: String, version: String): Boolean =
        hasWrittenPermission &&
            authorizationStatus == "OWNER_ATTESTED" &&
            targetPackageId == packageId &&
            targetVersion == version &&
            scope in scopes

    fun toJson(): JSONObject = JSONObject()
        .put("authorization_status", authorizationStatus)
        .put("has_written_permission", hasWrittenPermission)
        .put("permission_reference", permissionReference)
        .put("target_package_id", targetPackageId)
        .put("target_version", targetVersion)
        .put("scopes", JSONArray(scopes.map { it.name }))
        .put("independent_document_verification", false)
}

/**
 * Single authority source for TechScan's local evidence workflows.
 *
 * OWNER_AUTHORITY_ENABLED represents the company owner's attestation; it is
 * not cryptographic verification of an email or contract. Grants are bound
 * to the selected package and version so one target's approval is not silently
 * reused as proof for a different package/version.
 *
 * This gate authorizes evidence collection/import workflows only. It does not
 * grant permission to bypass app protections, access private services, or
 * perform automated network interception.
 */
object CentralAuditAuthority {
    const val OWNER_AUTHORITY_ENABLED: Boolean = true
    const val DEFAULT_PERMISSION_REFERENCE: String =
        "Company owner attestation: written authorization is held by the owner"

    private val ownerScopes = setOf(
        AuditScope.STATIC_APK_ANALYSIS,
        AuditScope.MANIFEST_REVIEW,
        AuditScope.ASSET_INVENTORY,
        AuditScope.SOURCE_IMPORT,
        AuditScope.MANUAL_GAMEPLAY_OBSERVATION,
        AuditScope.SCREENSHOT_IMPORT,
        AuditScope.EXTERNAL_TOOL_REPORT_IMPORT,
        AuditScope.USER_SUPPLIED_SERVER_EVIDENCE
    )

    fun resolveAndVerify(
        selectedPackage: String,
        targetVersion: String = "unknown"
    ): Result<AuditAuthorization> {
        if (!OWNER_AUTHORITY_ENABLED) {
            return Result.failure(SecurityException("Owner authority is disabled."))
        }
        val packageId = selectedPackage.trim()
        val version = targetVersion.trim().ifBlank { "unknown" }
        if (packageId.isBlank()) {
            return Result.failure(SecurityException("A target package ID is required."))
        }
        return Result.success(
            AuditAuthorization(
                hasWrittenPermission = true,
                authorizationStatus = "OWNER_ATTESTED",
                permissionReference = DEFAULT_PERMISSION_REFERENCE,
                targetPackageId = packageId,
                targetVersion = version,
                scopes = ownerScopes
            )
        )
    }
}
