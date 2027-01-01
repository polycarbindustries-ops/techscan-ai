package com.polycarb.techscanai

data class OcrTextFormat(val text: String, val status: String)

/** Pure formatter for independently labelled Latin and Devanagari OCR results. */
object OcrTextFormatter {
    fun format(latinText: String, devanagariText: String, maxChars: Int = 12_000): OcrTextFormat {
        val latin = latinText.trim()
        val devanagari = devanagariText.trim()
        val sections = buildList {
            if (latin.isNotBlank()) add("[LATIN OCR]\n$latin")
            if (devanagari.isNotBlank()) add("[DEVANAGARI OCR]\n$devanagari")
        }
        val status = when {
            latin.isNotBlank() && devanagari.isNotBlank() -> "COMPLETED_LATIN_AND_DEVANAGARI_TEXT_DETECTED"
            latin.isNotBlank() -> "COMPLETED_LATIN_TEXT_DETECTED"
            devanagari.isNotBlank() -> "COMPLETED_DEVANAGARI_TEXT_DETECTED"
            else -> "COMPLETED_NO_TEXT_DETECTED"
        }
        return OcrTextFormat(sections.joinToString("\n\n").take(maxChars.coerceAtLeast(0)), status)
    }
}
