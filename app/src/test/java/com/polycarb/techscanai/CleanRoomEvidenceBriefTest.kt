package com.polycarb.techscanai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanRoomEvidenceBriefTest {
    @Test
    fun briefContainsProvenanceButNeverCopiesSourceText() {
        val source = "class ProprietaryController { val secret = \"do-not-leak-this\" }"
        val brief = CleanRoomEvidenceBrief.buildReport(
            listOf(SourceInput("src/Controller.kt", source)),
            skipped = 2,
            inputName = "authorized-source.zip"
        )

        assertTrue(brief.contains("src/Controller.kt"))
        assertTrue(brief.contains("SHA256="))
        assertTrue(brief.contains("Skipped, unsupported or excluded entries: 2"))
        assertTrue(brief.contains("not reproduce"))
        assertFalse(brief.contains("ProprietaryController"))
        assertFalse(brief.contains("do-not-leak-this"))
        assertFalse(brief.contains("class ProprietaryController"))
    }

    @Test
    fun briefDefinesSeparateSpecificationAndImplementationBoundaries() {
        val brief = CleanRoomEvidenceBrief.buildReport(
            listOf(SourceInput("src/Main.kt", "fun main() = Unit")),
            skipped = 0,
            inputName = "fixture"
        )

        assertTrue(brief.contains("separate specification author"))
        assertTrue(brief.contains("implementation worker"))
        assertTrue(brief.contains("Mark unsupported behaviour UNKNOWN"))
        assertTrue(brief.contains("does not itself establish independent creation"))
        assertTrue(brief.contains("No AI model, network service, external API or paid service"))
    }

    @Test
    fun excludesGeneratedAndUnsupportedFilesFromInventory() {
        val brief = CleanRoomEvidenceBrief.buildReport(
            listOf(
                SourceInput("src/Keep.kt", "class Keep"),
                SourceInput("build/generated/Generated.kt", "class Generated"),
                SourceInput("assets/logo.png", "binary placeholder")
            ),
            skipped = 1,
            inputName = "fixture"
        )

        assertTrue(brief.contains("Accepted source/config text files: 1"))
        assertTrue(brief.contains("src/Keep.kt"))
        assertFalse(brief.contains("Generated.kt"))
        assertFalse(brief.contains("assets/logo.png"))
    }
}
