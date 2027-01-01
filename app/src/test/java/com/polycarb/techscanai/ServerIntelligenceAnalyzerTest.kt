package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ServerIntelligenceAnalyzerTest {
    @Test fun extractsEndpointAndHostWithSource() {
        val result = ServerIntelligenceAnalyzer.analyze(listOf(
            CodeStringClue("base", "classes.dex", "NETWORK_URL_STRING", "https://api.example.com/v1/match?token=abcdefghijklmnop")
        ))
        assertEquals(1, result.endpoints.size)
        assertEquals("api.example.com", result.endpoints.first().host)
        assertTrue(result.endpoints.first().value.contains("[REDACTED]"))
        assertEquals("APK_STATIC_STRING", result.endpoints.first().status)
    }

    @Test fun detectsGameBackendFeatureCandidatesWithoutClaimingProof() {
        val result = ServerIntelligenceAnalyzer.analyze(listOf(
            CodeStringClue("base", "classes.dex", "STRING_CONSTANT", "matchmaking leaderboard cloud save player profile")
        ))
        assertTrue(result.gameBackendSignals.contains("Matchmaking / multiplayer"))
        assertTrue(result.gameBackendSignals.contains("Leaderboard / ranking"))
        assertTrue(result.report.contains("PROBABLE clue only"))
    }

    @Test fun reportsPassiveOnlyAndNoNetworkAccess() {
        val result = ServerIntelligenceAnalyzer.analyze(emptyList())
        assertTrue(result.json.contains("\"network_requests_made\": false"))
        assertTrue(result.report.contains("No network requests were made"))
        assertTrue(result.report.contains("DNS answers"))
    }

    @Test fun endpointAndInputLimitsAreBounded() {
        val clues = (1..5000).map {
            CodeStringClue("base", "classes.dex", "NETWORK_URL_STRING", "https://host$it.example.com/api")
        }
        val result = ServerIntelligenceAnalyzer.analyze(clues)
        assertTrue(result.endpoints.size <= ServerIntelligenceAnalyzer.MAX_ENDPOINTS)
        assertTrue(result.domains.size <= ServerIntelligenceAnalyzer.MAX_DOMAINS)
    }
}
