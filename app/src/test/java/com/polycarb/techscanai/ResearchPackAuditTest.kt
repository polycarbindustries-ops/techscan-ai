package com.polycarb.techscanai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ResearchPackAuditTest {
    private fun unzip(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        return entries
    }

    private fun rezip(entries: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun validDossier(): String = """
        TECHSCAN AI — SINGLE-FILE CHATGPT RECONSTRUCTION DOSSIER
        ${ChatGptDossierBuilder.JSON_START}
        {"app":{"name":"Sample","package":"sample.app","version":"1"},"evidence_ledger":{},"research_completeness":{},"full_text_report":"Report"}
        ${ChatGptDossierBuilder.JSON_END}
    """.trimIndent()

    private fun validPack(deepPrompt: String = "Research prompt"): ByteArray =
        EvidenceBundleExporter.build(
            report = "Final report",
            evidenceJson = """{"schema_version":"1.0"}""",
            evidenceCsv = "field,value",
            masterPrompt = "Master prompt",
            screenshot = null,
            deepResearchPrompt = deepPrompt,
            sourceArchitectureReport = "Architecture map",
            researchAnalysisReport = "Research gap analysis",
            cleanRoomBrief = "Clean-room brief",
            assetCollectionReport = "Asset rights report",
            singleFileDossier = validDossier()
        )

    @Test fun acceptsCompleteChatGptUploadPackAndVerifiedManifest() {
        val audit = ResearchPackAudit.validate(validPack())
        assertTrue(audit.report, audit.ready)
        assertTrue(audit.verifiedFiles >= 9)
        assertTrue(audit.report.contains("Upload structure ready: YES"))
    }

    @Test fun rejectsMissingSingleFileDossier() {
        val entries = unzip(validPack())
        entries.remove("CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt")
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt") })
    }

    @Test fun rejectsMalformedJsonAppendixInSingleFileDossier() {
        val entries = unzip(validPack())
        entries["CHATGPT_SINGLE_FILE_RECONSTRUCTION_DOSSIER.txt"] =
            ("HEADER\n" + ChatGptDossierBuilder.JSON_START + "\n{broken\n" + ChatGptDossierBuilder.JSON_END).toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("invalid JSON appendix") })
    }

    @Test fun detectsPayloadTamperingAfterManifestWasCreated() {
        val entries = unzip(validPack())
        entries["FINAL_CHATGPT_REPORT.txt"] = "Changed after export".toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("SHA-256 mismatch") || it.contains("Byte-size mismatch") })
    }

    @Test fun requiresStandaloneDeepResearchPromptForChatGptUpload() {
        val audit = ResearchPackAudit.validate(validPack(deepPrompt = ""))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("deep_research_prompt.txt") })
    }

    @Test fun rejectsUnsafeArchivePaths() {
        val archive = rezip(mapOf("../outside.txt" to "unsafe".toByteArray(Charsets.UTF_8)))
        val audit = ResearchPackAudit.validate(archive)
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("Unsafe archive path") })
    }

    @Test fun rejectsMalformedManifestSha256() {
        val entries = unzip(validPack())
        val manifest = org.json.JSONObject(entries.getValue("manifest.json").toString(Charsets.UTF_8))
        val contents = manifest.getJSONArray("bundle_contents")
        contents.getJSONObject(0).put("sha256", "not-a-sha256")
        entries["manifest.json"] = manifest.toString().toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("invalid SHA-256") })
    }

    @Test fun verifiesScreenshotManifestMetadataAgainstActualBytes() {
        val screenshotBytes = byteArrayOf(1, 2, 3, 4)
        val valid = EvidenceBundleExporter.build(
            report = "Final report",
            evidenceJson = """{"schema_version":"1.0"}""",
            evidenceCsv = "field,value",
            masterPrompt = "Master prompt",
            screenshot = ScreenshotEvidence("review.png", "image/png", screenshotBytes,
                EvidenceBundleExporter.sha256(screenshotBytes), "2026-12-31T00:00:00Z"),
            deepResearchPrompt = "Research prompt",
            singleFileDossier = validDossier()
        )
        val entries = unzip(valid)
        val manifest = org.json.JSONObject(entries.getValue("manifest.json").toString(Charsets.UTF_8))
        manifest.getJSONObject("screenshot").put("sha256", "0".repeat(64))
        entries["manifest.json"] = manifest.toString().toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("Screenshot metadata SHA-256 mismatch") })
    }

    @Test fun rejectsInvalidEvidenceJson() {
        val entries = unzip(validPack())
        entries["evidence.json"] = "{broken".toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("evidence.json is not valid") || it.contains("SHA-256 mismatch") })
    }
}
