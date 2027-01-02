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
        assertEquals("NOT_RUN", result.json.getJSONArray("screenshots").getJSONObject(0).getString("ocr_status"))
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


    @Test fun includesScreenshotHeaderDimensionsAndExactDuplicateGroups() {
        val bytes = ByteArray(24)
        byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a).copyInto(bytes)
        "IHDR".toByteArray().copyInto(bytes, 12)
        bytes[18] = 0x02
        bytes[23] = 0x03
        val sha = EvidenceBundleExporter.sha256(bytes)
        val shots = listOf(
            ScreenshotEvidence("a.png", "image/png", bytes, sha, "now"),
            ScreenshotEvidence("copy.png", "image/png", bytes.copyOf(), sha, "now")
        )
        val result = VisualWorkflowEvidenceAnalyzer.analyze(emptyList(), shots)
        val first = result.json.getJSONArray("screenshots").getJSONObject(0)
        val meta = first.getJSONObject("image_header_analysis")
        assertEquals("PNG", meta.getString("format"))
        assertEquals(512, meta.getInt("width"))
        assertEquals(3, meta.getInt("height"))
        assertEquals(1, result.json.getJSONArray("screenshot_duplicate_groups").length())
        assertEquals(2, result.json.getJSONArray("screenshot_duplicate_groups").getJSONObject(0).getInt("count"))
        assertEquals("NOT_RUN", first.getString("ocr_status"))
    }

    @Test fun recordsVideoFrameSourceAndTimestampExplicitly() {
        val bytes = byteArrayOf(4, 5, 6)
        val shot = ScreenshotEvidence(
            "video_demo_at_1250ms.jpg", "image/jpeg", bytes,
            EvidenceBundleExporter.sha256(bytes), "now",
            sourceType = "VIDEO_FRAME", sourceVideoName = "demo.mp4", frameTimestampMs = 1_250L
        )
        val result = VisualWorkflowEvidenceAnalyzer.analyze(emptyList(), listOf(shot))
        val item = result.json.getJSONArray("screenshots").getJSONObject(0)
        assertEquals("VIDEO_FRAME", item.getString("source_type"))
        assertEquals("demo.mp4", item.getString("source_video_name"))
        assertEquals(1_250L, item.getLong("frame_timestamp_ms"))
        assertTrue(result.report.contains("timestamp=1250 ms"))
    }

    @Test fun includesOnDeviceOcrTextAndStatusInScreenshotEvidence() {
        val bytes = byteArrayOf(1, 2, 3)
        val shot = ScreenshotEvidence(
            "screen.png", "image/png", bytes, EvidenceBundleExporter.sha256(bytes), "now",
            ocrText = "Play\nSettings", ocrStatus = "COMPLETED_TEXT_DETECTED", ocrLineCount = 2
        )
        val result = VisualWorkflowEvidenceAnalyzer.analyze(emptyList(), listOf(shot))
        val item = result.json.getJSONArray("screenshots").getJSONObject(0)
        assertEquals("COMPLETED_TEXT_DETECTED", item.getString("ocr_status"))
        assertEquals("Play\nSettings", item.getString("ocr_text"))
        assertEquals(2, item.getInt("ocr_line_count"))
        assertTrue(result.report.contains("Play | Settings"))
    }

    @Test fun includesBoundedPixelFingerprintAndDoesNotClaimSemanticInterpretation() {
        val bytes = byteArrayOf(1, 2, 3)
        val shot = ScreenshotEvidence("screen.png", "image/png", bytes, EvidenceBundleExporter.sha256(bytes), "now")
        val result = VisualWorkflowEvidenceAnalyzer.analyze(emptyList(), listOf(shot))
        val item = result.json.getJSONArray("screenshots").getJSONObject(0)
        assertTrue(item.has("pixel_fingerprint"))
        assertTrue(item.getJSONObject("pixel_fingerprint").has("status"))
        assertEquals("SEMANTIC_INTERPRETATION_NOT_PERFORMED", item.getString("visual_interpretation"))
        assertTrue(result.json.getString("pixel_analysis").contains("difference hash"))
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
