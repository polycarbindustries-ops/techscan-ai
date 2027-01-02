package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class PublicGameResearchPackBuilderTest {
    @Test fun createsCompleteResearchHandoffWithoutClaimingWebWasFetched() {
        val plan = UniversalGameResearchPromptEngine.build("BOARD_CARD")
        val pack = PublicGameResearchPackBuilder.build(
            "Ludo King", "com.king.ludoking", "BOARD_CARD_GAME", listOf("SOCIAL_COMMUNITY"), plan
        )
        assertFalse(pack.json.getBoolean("app_fetched_public_web"))
        assertEquals("1.1", pack.json.getString("schema_version"))
        assertTrue(pack.json.getJSONArray("research_queries").length() >= 16)
        assertTrue(pack.chatGptPrompt.contains("two genuinely independent source types"))
        assertTrue(pack.chatGptPrompt.contains("NOT_CHECKED"))
        assertTrue(pack.chatGptPrompt.contains("exact package name"))
        assertTrue(pack.chatGptPrompt.contains("GENRE-ADAPTIVE RESEARCH TASKS"))
        assertTrue(pack.report.contains("NOT PERFORMED"))
    }

    @Test fun sameNameAndUnverifiedRuntimeClaimsAreExplicitlyGuarded() {
        val pack = PublicGameResearchPackBuilder.build(
            "Sample Game", "com.example.sample", "GENERAL_OR_UNCLASSIFIED", emptyList(),
            UniversalGameResearchPromptEngine.build("unknown")
        )
        assertTrue(pack.chatGptPrompt.contains("same-name games"))
        assertTrue(pack.chatGptPrompt.contains("private API behavior"))
        assertTrue(pack.chatGptPrompt.contains("NOT_FOUND"))
        assertTrue(pack.json.getJSONArray("research_quality_protocol").length() >= 6)
    }
}
