package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class VisualWorkflowEvidenceAnalyzerTest {
    private fun observation(screen: String, action: String, reference: String) = GameplayObservation(1, screen, action, "Expected", "Observed", reference, "Home and navigation")

    @Test fun mapsScreensAndKeepsDestinationUnknown() {
        val result = VisualWorkflowEvidenceAnalyzer.analyze(listOf(observation("Home", "Tap Play", "home.png"), observation("Home", "Open settings", "")), emptyList())
        assertEquals(1, result.screenCount)
        assertEquals(0, result.linkedObservationCount)
        val transition = result.json.getJSONArray("transitions").getJSONObject(0)
        assertTrue(transition.isNull("destination_screen"))
        assertEquals("UNKNOWN_NOT_EXPLICITLY_RECORDED", transition.getString("destination_status"))
    }

    @Test fun matchesScreenshotReferencesByFilenameOnly() {
        val bytes = byteArrayOf(1, 2, 3)
        val shot = ScreenshotEvidence("home.png", "image/png", bytes, EvidenceBundleExporter.sha256(bytes), "now")
        val result = VisualWorkflowEvidenceAnalyzer.analyze(listOf(observation("Home", "Tap Play", "screens/home.png")), listOf(shot))
        assertEquals(1, result.linkedObservationCount)
        assertEquals("home.png", result.json.getJSONArray("transitions").getJSONObject(0).getString("matched_screenshot"))
        assertEquals("NOT_AVAILABLE", result.json.getJSONArray("screenshots").getJSONObject(0).getString("ocr_status"))
    }

    @Test fun doesNotPromoteScreenshotOrUserNotesToVerified() {
        val result = VisualWorkflowEvidenceAnalyzer.analyze(listOf(observation("Settings", "Toggle sound", "")), emptyList())
        assertTrue(result.report.contains("NOT INDEPENDENTLY VERIFIED"))
        assertFalse(result.json.getJSONArray("screens").getJSONObject(0).getBoolean("visual_confirmation"))
    }

    @Test
    fun usesOnlyExplicitDestinationScreenAsUserReported() {
        val item = GameplayObservation(1, "Home", "Tap Play", "Game opens", "Game shown", "home.png", "Home and navigation", "Game")
        val result = VisualWorkflowEvidenceAnalyzer.analyze(listOf(item), emptyList())
        val transition = result.json.getJSONArray("transitions").getJSONObject(0)
        assertEquals("Game", transition.getString("destination_screen"))
        assertEquals("USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED", transition.getString("destination_status"))
    }

    @Test fun boundsScreenshotsAndObservations() {
        val shots = (1..55).map { n -> val bytes = byteArrayOf(n.toByte()); ScreenshotEvidence("screen-$n.png", "image/png", bytes, EvidenceBundleExporter.sha256(bytes), "now") }
        val observations = (1..510).map { n -> observation("Screen $n", "Action", "") }
        val result = VisualWorkflowEvidenceAnalyzer.analyze(observations, shots)
        assertEquals(50, result.json.getJSONArray("screenshots").length())
        assertEquals(500, result.json.getJSONArray("transitions").length())
        assertTrue(result.json.getBoolean("truncated"))
    }
}
