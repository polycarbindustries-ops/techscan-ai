package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class CentralAuditAuthorityTest {
    @Test fun ownerAuthorityIsEnabledForCompanyWorkflow() {
        assertTrue(CentralAuditAuthority.OWNER_AUTHORITY_ENABLED)
    }

    @Test fun createsOwnerAttestedGrantBoundToSelectedTarget() {
        val grant = CentralAuditAuthority.resolveAndVerify("com.example.game", "1.2.3").getOrThrow()
        assertTrue(grant.hasWrittenPermission)
        assertEquals("OWNER_ATTESTED", grant.authorizationStatus)
        assertEquals("com.example.game", grant.targetPackageId)
        assertEquals("1.2.3", grant.targetVersion)
        assertTrue(grant.allows(AuditScope.STATIC_APK_ANALYSIS, "com.example.game", "1.2.3"))
        assertTrue(grant.allows(AuditScope.MANIFEST_REVIEW, "com.example.game", "1.2.3"))
    }

    @Test fun grantCannotBeReusedForAnotherPackageOrVersion() {
        val grant = CentralAuditAuthority.resolveAndVerify("com.example.game", "1.2.3").getOrThrow()
        assertFalse(grant.allows(AuditScope.STATIC_APK_ANALYSIS, "com.other.game", "1.2.3"))
        assertFalse(grant.allows(AuditScope.STATIC_APK_ANALYSIS, "com.example.game", "1.2.4"))
    }

    @Test fun exposesEvidenceStatusWithoutClaimingDocumentVerification() {
        val grant = CentralAuditAuthority.resolveAndVerify("com.example.game").getOrThrow()
        val json = grant.toJson()
        assertEquals("OWNER_ATTESTED", json.getString("authorization_status"))
        assertFalse(json.getBoolean("independent_document_verification"))
        assertTrue(json.getJSONArray("scopes").length() > 0)
    }

    @Test fun rejectsBlankTargetPackage() {
        assertTrue(CentralAuditAuthority.resolveAndVerify(" ").isFailure)
    }
}
