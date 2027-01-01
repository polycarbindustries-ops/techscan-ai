package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class UniversalAppProfileAnalyzerTest {
    @Test
    fun detectsPuzzleGameAndAddsPuzzleSpecificResearchAreas() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Tile Puzzle", "com.example.tilepuzzle", emptyList(),
            listOf("assets/tiles/grid.png", "classes.dex"),
            listOf("Unity"), listOf("puzzle board tile match score"),
            "Board | tap tile | match | matched | shot.png", "", ""
        )
        assertEquals("PUZZLE_GAME", result.primaryCategory)
        assertTrue(result.expectedResearchAreas.contains("Puzzle type, board/grid topology and cell model"))
        assertTrue(result.expectedResearchAreas.contains("Move legality, turn limits and action economy"))
        assertTrue(result.report.contains("UNKNOWN_UNTIL_EVIDENCED"))
        assertFalse(result.json.getBoolean("runtime_category_verified"))
    }

    @Test
    fun detectsNonGameProductivityAppWithoutGameAssumptions() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Daily Planner", "com.example.planner", emptyList(),
            listOf("res/layout/calendar.xml"), emptyList(),
            listOf("task reminder calendar schedule"), "", "", ""
        )
        assertEquals("PRODUCTIVITY", result.primaryCategory)
        assertTrue(result.expectedResearchAreas.contains("Task/document lifecycle and editing operations"))
        assertFalse(result.expectedResearchAreas.contains("Dice behaviour"))
        assertTrue(result.json.getJSONArray("expected_research_areas").length() <= 100)
    }

    @Test
    fun unclassifiedAppsRemainGeneralAndLowConfidence() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Sample", "com.example.sample", emptyList(), emptyList(), emptyList(), emptyList(), "", "", ""
        )
        assertEquals("GENERAL_OR_UNCLASSIFIED", result.primaryCategory)
        assertEquals("LOW", result.confidence)
        assertTrue(result.secondaryCategories.isEmpty())
    }

    @Test
    fun mixedSignalsKeepSecondaryCandidatesAndBoundOutput() {
        val huge = "puzzle game calendar task video ".repeat(30_000)
        val result = UniversalAppProfileAnalyzer.analyze(
            "Mixed", "com.example.mixed", emptyList(), emptyList(), emptyList(),
            listOf(huge), "", "", ""
        )
        assertTrue(result.secondaryCategories.isNotEmpty())
        assertTrue(result.signals.size <= UniversalAppProfileAnalyzer.MAX_SIGNALS)
        assertTrue(result.expectedResearchAreas.size <= 100)
    }
    @Test
    fun boardCardIdentityOutranksGenericPuzzleResourceKeywords() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Ludo King", "com.king.ludoking", emptyList(),
            listOf("assets/board/grid.png", "assets/tiles/token.png", "res/drawable/puzzle_badge.png"),
            emptyList(), listOf("ludo board dice token multiplayer puzzle tile grid"),
            "", "", ""
        )
        assertEquals("BOARD_CARD_GAME", result.primaryCategory)
        assertTrue(result.expectedResearchAreas.contains("Turn sequence, valid actions and rule enforcement"))
        assertTrue(result.expectedResearchAreas.contains("Randomness, shuffling, dice and reproducibility"))
        assertTrue(result.json.getJSONArray("matched_signals").toString().contains("PUZZLE_GAME"))
    }

    @Test
    fun detectsBoardCardGameAndAddsRuleResearch() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Ludo Arena", "com.example.ludo", emptyList(), emptyList(), emptyList(),
            listOf("ludo board game dice token"), "", "", ""
        )
        assertEquals("BOARD_CARD_GAME", result.primaryCategory)
        assertTrue(result.expectedResearchAreas.contains("Turn sequence, valid actions and rule enforcement"))
        assertFalse(result.json.getBoolean("runtime_category_verified"))
    }

    @Test
    fun detectsRacingAndSportsGameGenres() {
        val racing = UniversalAppProfileAnalyzer.analyze(
            "Racing Legends", "com.example.race", emptyList(), emptyList(), emptyList(),
            listOf("car racing vehicle racing"), "", "", ""
        )
        assertEquals("RACING_GAME", racing.primaryCategory)
        assertTrue(racing.expectedResearchAreas.contains("Physics, collision, traction and handling model"))

        val sports = UniversalAppProfileAnalyzer.analyze(
            "Cricket League", "com.example.cricket", emptyList(), emptyList(), emptyList(),
            listOf("cricket game sports game match scoring"), "", "", ""
        )
        assertEquals("SPORTS_GAME", sports.primaryCategory)
        assertTrue(sports.expectedResearchAreas.contains("Match rules, periods, scoring and tie resolution"))
    }

    @Test
    fun detectsStrategySimulationRpgAndArcadeGenres() {
        val cases = listOf(
            Triple("Tower Defense", "tower defense strategy game", "STRATEGY_GAME"),
            Triple("City Builder", "city builder simulation game", "SIMULATION_GAME"),
            Triple("Fantasy Quest", "rpg game quest system character class", "RPG_GAME"),
            Triple("Endless Runner", "endless runner arcade game", "ARCADE_GAME")
        )
        cases.forEach { (name, clue, expected) ->
            val result = UniversalAppProfileAnalyzer.analyze(name, "com.example.game", emptyList(), emptyList(), emptyList(), listOf(clue), "", "", "")
            assertEquals(expected, result.primaryCategory)
        }
    }

}
