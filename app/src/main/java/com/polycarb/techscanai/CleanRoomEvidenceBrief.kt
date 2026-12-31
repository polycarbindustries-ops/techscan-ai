package com.polycarb.techscanai

import java.security.MessageDigest

/**
 * Produces a source-free handoff boundary brief for a clean-room workflow.
 * It inventories authorized inputs without copying source text, identifiers, imports or snippets.
 * This is process support, not a legal certification or proof of independent development.
 */
object CleanRoomEvidenceBrief {
    private val ignoredSegments = setOf("node_modules", "vendor", "build", "dist", ".git", ".gradle", "target")

    fun buildReport(files: List<SourceInput>, skipped: Int, inputName: String): String {
        val accepted = files.filter { file ->
            file.path.split('/').none { it in ignoredSegments } && SourceCodeAnalyzer.isSupportedPath(file.path)
        }
        val out = StringBuilder()
        out.appendLine("TECHSCAN AI — CLEAN-ROOM EVIDENCE BOUNDARY BRIEF")
        out.appendLine("Input package: $inputName")
        out.appendLine("Mode: offline metadata-only inventory; no source text is reproduced in this brief")
        out.appendLine("Purpose: help separate evidence collection from an independent implementation workflow.")
        out.appendLine()
        out.appendLine("[INPUT INVENTORY — VERIFIED]")
        out.appendLine("Accepted source/config text files: ${accepted.size}")
        out.appendLine("Skipped, unsupported or excluded entries: $skipped")
        out.appendLine("The inventory records paths, byte counts, line counts and SHA-256 fingerprints only.")
        accepted.forEach { file ->
            val bytes = file.text.toByteArray(Charsets.UTF_8)
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            out.appendLine("${file.path} | ${bytes.size} bytes | ${file.text.lines().size} lines | SHA256=$hash")
        }
        out.appendLine()
        out.appendLine("[CLEAN-ROOM HANDOFF RULES]")
        out.appendLine("1. Keep imported source, decompiler output, proprietary identifiers and source excerpts in the restricted evidence workspace.")
        out.appendLine("2. A separate specification author should use only independently recorded visible behaviour, user observations, public documentation and approved requirements.")
        out.appendLine("3. The implementation worker should receive only the reviewed specification, acceptance criteria and permitted public references — not restricted source files or decompiler output.")
        out.appendLine("4. Record each requirement with its observation/reference, collection method, timestamp, confidence and reviewer decision.")
        out.appendLine("5. Mark unsupported behaviour UNKNOWN. Do not turn names, imports, strings or heuristic patterns into verified feature claims.")
        out.appendLine("6. Review generated code and assets for copied expression, branding or protected material before release.")
        out.appendLine()
        out.appendLine("[BOUNDARY AND LIMITATIONS]")
        out.appendLine("This brief does not contain source code, code snippets, symbol names, imports, secrets or inferred feature descriptions.")
        out.appendLine("This inventory does not itself establish independent creation, ownership, licence rights, non-infringement or legal clean-room compliance.")
        out.appendLine("No AI model, network service, external API or paid service is called by this offline brief generator.")
        out.appendLine("A genuine clean-room process still requires independent personnel/workspaces, approved requirements, provenance records and human legal/IP review where appropriate.")
        out.appendLine("Do not distribute the separate full-source appendix as part of a clean-room implementation handoff.")
        return out.toString()
    }
}
