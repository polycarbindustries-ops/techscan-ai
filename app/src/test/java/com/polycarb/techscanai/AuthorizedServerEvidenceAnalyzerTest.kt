package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class AuthorizedServerEvidenceAnalyzerTest {
    @Test fun importsDnsAndTlsTextAndCorrelatesWithApkStaticHosts() {
        val static = ServerIntelligenceAnalyzer.analyze(listOf(
            CodeStringClue("base", "classes.dex", "URL", "https://api.game.example.com/v1")
        ))
        val text = """
            A api.game.example.com
            host: api.game.example.com
            subject: CN=api.game.example.com
            issuer: CN=Example Test CA
            not after: 2030-01-01
        """.trimIndent()
        val result = AuthorizedServerEvidenceAnalyzer.import(
            listOf(AuthorizedServerEvidenceInput("dns-tls.txt", "text/plain", text.toByteArray())),
            static, "2027-01-01T00:00:00Z", true
        )
        assertEquals(1, result.acceptedRecords)
        assertTrue(result.json.toString().contains("api.game.example.com"))
        assertTrue(result.report.contains("APK/static host overlap: 1"))
        assertFalse(result.json.optBoolean("all_claims_independently_verified"))
    }

    @Test fun redactsCredentialsFromUrlsAndPreview() {
        val text = """{"endpoint":"https://api.example.com/v1?api_key=SUPERSECRET","password":"TOPSECRET"}"""
        val result = AuthorizedServerEvidenceAnalyzer.import(
            listOf(AuthorizedServerEvidenceInput("openapi.json", "application/json", text.toByteArray())),
            null, "2027-01-01T00:00:00Z", true
        )
        val serialized = result.json.toString()
        assertFalse(serialized.contains("SUPERSECRET"))
        assertFalse(serialized.contains("TOPSECRET"))
        assertTrue(serialized.contains("[REDACTED]"))
    }

    @Test fun marksAuthorizationUnconfirmedAndNeverMakesNetworkRequests() {
        val result = AuthorizedServerEvidenceAnalyzer.import(
            listOf(AuthorizedServerEvidenceInput("trace.txt", "text/plain", "host: api.example.com".toByteArray())),
            null, "2027-01-01T00:00:00Z", false
        )
        assertTrue(result.json.toString().contains("AUTHORIZATION_NOT_CONFIRMED"))
        assertFalse(result.json.optBoolean("network_requests_made", true))
        assertTrue(result.report.contains("NOT CONFIRMED"))
    }

    @Test fun rejectsOversizedAndMalformedJsonWithoutTrustingClaims() {
        val oversized = ByteArray(AuthorizedServerEvidenceAnalyzer.MAX_FILE_BYTES + 1) { 65 }
        val malformed = """{"openapi":"""
        val result = AuthorizedServerEvidenceAnalyzer.import(
            listOf(
                AuthorizedServerEvidenceInput("large.txt", "text/plain", oversized),
                AuthorizedServerEvidenceInput("bad.json", "application/json", malformed.toByteArray())
            ), null, "2027-01-01T00:00:00Z", true
        )
        assertEquals(1, result.skippedRecords)
        assertEquals(2, result.acceptedRecords)
        assertTrue(result.json.toString().contains("USER_SUPPLIED_AUTHORIZED_EVIDENCE_NOT_INDEPENDENTLY_VERIFIED"))
        assertTrue(result.json.toString().contains("JSON_PARSE_FAILED"))
        assertTrue(result.json.toString().contains("apk_static_correlation"))
    }
}
