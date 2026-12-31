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
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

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
            assetCollectionReport = "Asset rights report"
        )

    @Test
    fun acceptsCompleteChatGptUploadPackAndVerifiedManifest() {
        val audit = ResearchPackAudit.validate(validPack())
        assertTrue(audit.report, audit.ready)
        assertTrue(audit.verifiedFiles >= 9)
        assertTrue(audit.report.contains("Upload structure ready: YES"))
    }

    @Test
    fun detectsPayloadTamperingAfterManifestWasCreated() {
        val entries = unzip(validPack())
        entries["FINAL_CHATGPT_REPORT.txt"] = "Changed after export".toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("SHA-256 mismatch") || it.contains("Byte-size mismatch") })
    }

    @Test
    fun requiresStandaloneDeepResearchPromptForChatGptUpload() {
        val audit = ResearchPackAudit.validate(validPack(deepPrompt = ""))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("deep_research_prompt.txt") })
    }

    @Test
    fun rejectsUnsafeArchivePaths() {
        val archive = rezip(mapOf("../outside.txt" to "unsafe".toByteArray(Charsets.UTF_8)))
        val audit = ResearchPackAudit.validate(archive)
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("Unsafe archive path") })
    }

    @Test
    fun rejectsInvalidEvidenceJson() {
        val entries = unzip(validPack())
        entries["evidence.json"] = "{broken".toByteArray(Charsets.UTF_8)
        val audit = ResearchPackAudit.validate(rezip(entries))
        assertFalse(audit.ready)
        assertTrue(audit.issues.any { it.contains("evidence.json is not valid") || it.contains("SHA-256 mismatch") })
    }
}
