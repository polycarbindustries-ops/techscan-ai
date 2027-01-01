package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class UniversalGameResearchPromptEngineTest {
    @Test fun everyGameGetsUniversalResearchPrompts() {
        val plan = UniversalGameResearchPromptEngine.build("unknown")
        assertTrue(plan.prompts.size >= 30)
        assertTrue(plan.prompts.any { it.id == "RECONSTRUCTION" })
        assertTrue(plan.prompts.any { it.id == "COVERAGE" })
    }

    @Test fun genreAddsSpecificPromptsWithoutDroppingBase() {
        val plan = UniversalGameResearchPromptEngine.build("Ludo board game")
        assertEquals("BOARD_CARD", plan.detectedGenre)
        assertTrue(plan.prompts.any { it.id == "BOARD_TURNS" })
        assertTrue(plan.prompts.any { it.id == "IDENTITY" })
    }

    @Test fun secondaryGenresAreMergedAndDeduplicated() {
        val plan = UniversalGameResearchPromptEngine.build("RPG", listOf("Strategy", "Racing"))
        val ids = plan.prompts.map { it.id }
        assertTrue(ids.contains("CHARACTER"))
        assertTrue(ids.contains("STRATEGY_MAP"))
        assertTrue(ids.contains("VEHICLE"))
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun promptExecutionPolicyNeverEquatesPromptWithFinding() {
        val policy = UniversalGameResearchPromptEngine.build("Puzzle").executionPolicy
        assertTrue(policy.contains("does not mean its question is answered"))
        assertTrue(policy.contains("UNKNOWN"))
    }
}
