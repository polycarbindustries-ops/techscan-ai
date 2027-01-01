package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class OcrTextFormatterTest {
    @Test fun labelsLatinAndDevanagariSeparately() {
        val result = OcrTextFormatter.format("Play Settings", "खेल सेटिंग")
        assertEquals("COMPLETED_LATIN_AND_DEVANAGARI_TEXT_DETECTED", result.status)
        assertTrue(result.text.contains("[LATIN OCR]\nPlay Settings"))
        assertTrue(result.text.contains("[DEVANAGARI OCR]\nखेल सेटिंग"))
    }

    @Test fun reportsLatinOnlyAndDevanagariOnly() {
        assertEquals("COMPLETED_LATIN_TEXT_DETECTED", OcrTextFormatter.format("Play", "").status)
        assertEquals("COMPLETED_DEVANAGARI_TEXT_DETECTED", OcrTextFormatter.format("", "खेल").status)
    }

    @Test fun reportsNoTextWhenBothRecognizersAreBlank() {
        val result = OcrTextFormatter.format("  ", "\n ")
        assertEquals("COMPLETED_NO_TEXT_DETECTED", result.status)
        assertEquals("", result.text)
    }

    @Test fun outputIsBoundedAndNegativeLimitProducesEmptyText() {
        assertEquals(12, OcrTextFormatter.format("abcdefghijklmnop", "", 12).text.length)
        assertEquals("", OcrTextFormatter.format("Play", "खेल", -1).text)
    }
}
