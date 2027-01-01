package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameStateTransitionAnalyzerTest {
    @Test fun recordsOnlyExplicitTransitionsAndPreservesProvenance() {
        val result = GameStateTransitionAnalyzer.analyze("Home | tap Play | Home -> Lobby | screen-01.png\nLobby | tap Start | Lobby -> Match | screen-02.png")
        assertEquals(2, result.transitions.size)
        assertEquals("Home", result.transitions.first().fromState)
        assertEquals("Match", result.transitions.last().toState)
        assertEquals("USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED", result.json.getString("status"))
        assertTrue(result.report.contains("Home --tap Play--> Lobby"))
    }
    @Test fun missingOrInvalidTransitionIsAnUnknownGap() {
        val result = GameStateTransitionAnalyzer.analyze("Home | tap Play | unknown | screen.png")
        assertTrue(result.transitions.isEmpty())
        assertEquals(listOf(1), result.incompleteLines)
        assertTrue(result.report.contains("game state graph remains UNKNOWN"))
    }
    @Test fun rejectsSelfTransitionsAndBoundsInputCount() {
        val self = GameStateTransitionAnalyzer.analyze("Home | refresh | Home -> Home | screen.png")
        assertTrue(self.transitions.isEmpty())
        val input = (1..600).joinToString("\n") { "S$it | action | S$it -> T$it | ref-$it" }
        val bounded = GameStateTransitionAnalyzer.analyze(input)
        assertEquals(GameStateTransitionAnalyzer.MAX_TRANSITIONS, bounded.transitions.size)
        assertTrue(bounded.json.getBoolean("input_truncated").not())
    }
    @Test fun capsVeryLargeInputAndReportsTruncation() {
        val result = GameStateTransitionAnalyzer.analyze("x".repeat(GameStateTransitionAnalyzer.MAX_INPUT_CHARS + 1))
        assertTrue(result.json.getBoolean("input_truncated"))
    }
}