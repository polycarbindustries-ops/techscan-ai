package com.polycarb.techscanai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepResearchPromptBuilderTest {
    @Test
    fun promptDefinesResearchFirstWorkflowAndEvidenceBoundaries() {
        val json = """{"schema_version":"1.4","collected_at_utc":"2026-12-31T10:00:00Z","app":{"name":"Sample","package":"com.example.sample","version":"1"}}"""
        val prompt = DeepResearchPromptBuilder.build("report contents", json, "Observed home screen", "User note")

        assertTrue(prompt.contains("DEEP RESEARCH / MINI-FORENSIC HANDOFF"))
        assertTrue(prompt.contains("Target app: Sample"))
        assertTrue(prompt.contains("VERIFIED/PROBABLE/UNKNOWN/ASSUMED"))
        assertTrue(prompt.contains("External research bibliography"))
        assertTrue(prompt.contains("plain UTF-8 .txt files"))
        assertTrue(prompt.contains("Attach this TechScanAI-Deep-Research-Prompt.txt"))
        assertTrue(prompt.contains("Research gap analysis and contradiction candidates"))
        assertTrue(prompt.contains("Research first"))
        assertTrue(prompt.contains("Native ELF library inventory"))
        assertTrue(prompt.contains("Base APK and matching split APK inventory"))
        assertTrue(prompt.contains("A symbol name is not implementation"))
        assertTrue(prompt.contains("Do not assume a selected set is complete"))
        assertTrue(prompt.contains("wait for the user's next instruction"))
        assertTrue(prompt.contains("Observed home screen"))
        assertTrue(prompt.contains("User note"))
        assertFalse(prompt.contains("report contents"))
    }

    @Test
    fun missingEvidenceIsExplicitlyUnknown() {
        val prompt = DeepResearchPromptBuilder.build("", "{}", "", "")

        assertTrue(prompt.contains("Target app: UNKNOWN"))
        assertTrue(prompt.contains("UNKNOWN — no manual observations supplied"))
        assertTrue(prompt.contains("Schema version: UNKNOWN"))
        assertTrue(prompt.contains("not embedded in this prompt"))
    }

    @Test
    fun invalidJsonDoesNotCrashOrClaimValidation() {
        val prompt = DeepResearchPromptBuilder.build("report", "not-json", "observation", "note")

        assertTrue(prompt.contains("JSON parseable by prompt builder: false"))
        assertTrue(prompt.contains("Do not interpret the prompt-builder's successful JSON parse as factual validation"))
    }
}
