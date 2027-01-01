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
    fun detectsAiMlToolsAndAddsModelLifecycleResearch() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Model Studio", "com.example.modelstudio", emptyList(), emptyList(),
            listOf("ONNX Runtime"), listOf("model inference embedding tensorflow"), "", "", ""
        )
        assertEquals("AI_ML", result.primaryCategory)
        assertTrue(result.expectedResearchAreas.contains("Inference inputs, outputs and preprocessing"))
        assertFalse(result.json.getBoolean("runtime_category_verified"))
    }

    @Test
    fun detectsIotAndAddsDeviceProvisioningResearch() {
        val result = UniversalAppProfileAnalyzer.analyze(
            "Smart Home", "com.example.home", emptyList(), emptyList(),
            listOf("MQTT", "Bluetooth LE"), listOf("sensor device pairing telemetry"), "", "", ""
        )
        assertEquals("IOT_SMART_HOME", result.primaryCategory)
        assertTrue(result.expectedResearchAreas.contains("Device identity, pairing and provisioning"))
    }

    @Test
    fun detectsEnterpriseAndTransportDomains() {
        val enterprise = UniversalAppProfileAnalyzer.analyze(
            "ERP Portal", "com.example.erp", emptyList(), emptyList(), emptyList(),
            listOf("ERP CRM approval workflow payroll"), "", "", ""
        )
        assertEquals("ENTERPRISE_BUSINESS", enterprise.primaryCategory)
        assertTrue(enterprise.expectedResearchAreas.contains("Approval chains, audit trails and delegation"))

        val transport = UniversalAppProfileAnalyzer.analyze(
            "Fleet Dispatch", "com.example.fleet", emptyList(), emptyList(), emptyList(),
            listOf("fleet driver dispatch delivery tracking shipment"), "", "", ""
        )
        assertEquals("TRANSPORT_DELIVERY", transport.primaryCategory)
        assertTrue(transport.expectedResearchAreas.contains("Order/job assignment and dispatch lifecycle"))
    }

}
