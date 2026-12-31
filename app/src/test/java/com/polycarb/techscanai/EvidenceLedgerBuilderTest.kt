package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class EvidenceLedgerBuilderTest {
    @Test fun preservesProvenanceAndLabels() {
        val result = EvidenceLedgerBuilder.build(listOf(EvidenceLedgerEntry(
            "APK-1", "Package metadata", "Package read from manifest", "VERIFIED",
            "base.apk", "AndroidManifest.xml/package", "Binary XML parser",
            "2026-12-31T10:00:00Z", "HIGH", "Does not prove server ownership"
        )))
        assertTrue(result.markdown.contains("APK-1"))
        assertTrue(result.markdown.contains("VERIFIED"))
        assertTrue(result.markdown.contains("Does not prove server ownership"))
        assertTrue(result.json.contains("\"locator\": \"AndroidManifest.xml/package\""))
        assertEquals(1, org.json.JSONObject(result.json).getJSONArray("entries").length())
    }
    @Test fun invalidLabelAndConfidenceBecomeUnknown() {
        val result = EvidenceLedgerBuilder.build(listOf(EvidenceLedgerEntry(
            "x", "test", "claim", "CERTAIN", "source", "loc", "manual", "today", "ABSOLUTE"
        )))
        assertEquals("UNKNOWN", result.entries.single().label)
        assertEquals("NOT_RATED", result.entries.single().confidence)
    }
    @Test fun boundsEntryCountAndReportsOmissions() {
        val input = (1..(EvidenceLedgerBuilder.MAX_ENTRIES + 2)).map { n ->
            EvidenceLedgerEntry("id-" + n, "test", "claim", "PROBABLE", "source", "loc", "static", "time", "LOW")
        }
        val result = EvidenceLedgerBuilder.build(input)
        assertEquals(EvidenceLedgerBuilder.MAX_ENTRIES, result.entries.size)
        assertEquals(2, result.omittedCount)
        assertTrue(result.json.contains("\"omitted_count\": 2"))
    }
    @Test fun sanitizesMultilineFieldsAndProducesValidJson() {
        val result = EvidenceLedgerBuilder.build(listOf(EvidenceLedgerEntry(
            "id", "category", "line one\nline two", "ASSUMED", "source", "loc", "method", "time", "MEDIUM"
        )))
        assertFalse(result.entries.single().claim.contains("\n"))
        assertEquals(1, org.json.JSONObject(result.json).getJSONArray("entries").length())
    }
}
