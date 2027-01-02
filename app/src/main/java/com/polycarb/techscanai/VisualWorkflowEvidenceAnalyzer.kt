package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class VisualWorkflowEvidenceResult(val report: String, val json: JSONObject, val screenCount: Int, val linkedObservationCount: Int, val unlinkedObservationCount: Int)

/** Builds a cautious screen inventory. Screenshot bytes are identified, never visually interpreted. */
object VisualWorkflowEvidenceAnalyzer {
    const val MAX_SCREENSHOTS = 50
    const val MAX_OBSERVATIONS = 500

    fun analyze(observations: List<GameplayObservation>, screenshots: List<ScreenshotEvidence>, collectedAtUtc: String = "NOT_SUPPLIED"): VisualWorkflowEvidenceResult {
        val shots = screenshots.take(MAX_SCREENSHOTS)
        val notes = observations.take(MAX_OBSERVATIONS)
        val byName = shots.associateBy { it.fileName.lowercase() }
        val screens = notes.map { it.screen.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        var linked = 0
        val transitions = notes.mapIndexed { index, item ->
            val ref = item.evidenceReference.trim()
            val match = if (ref.isBlank()) null else byName[ref.substringAfterLast('/').lowercase()]
            if (match != null) linked++
            JSONObject().put("transition_id", "OBS-${index + 1}")
                .put("from_screen", item.screen).put("action", item.action)
                .put("expected_result", item.expected).put("observed_result", item.observed)
                .put("destination_screen", item.destinationScreen.ifBlank { JSONObject.NULL })
                .put("destination_status", if (item.destinationScreen.isBlank()) "UNKNOWN_NOT_EXPLICITLY_RECORDED" else "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
                .put("evidence_reference", ref.ifBlank { JSONObject.NULL })
                .put("matched_screenshot", match?.fileName ?: JSONObject.NULL)
                .put("status", "USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED")
        }
        val shotJson = shots.map { shot ->
            val metadata = ScreenshotMetadataAnalyzer.analyze(shot.bytes, shot.mimeType)
            val pixelFingerprint = ScreenshotPixelAnalyzer.analyze(shot.bytes)
            JSONObject().put("file_name", shot.fileName)
                .put("mime_type", shot.mimeType).put("bytes", shot.bytes.size).put("sha256", shot.sha256)
                .put("added_at_utc", shot.addedAtUtc)
                .put("source_type", shot.sourceType)
                .put("source_video_name", shot.sourceVideoName.ifBlank { JSONObject.NULL })
                .put("frame_timestamp_ms", shot.frameTimestampMs ?: JSONObject.NULL)
                .put("image_header_analysis", metadata.toJson())
                .put("pixel_fingerprint", pixelFingerprint.toJson())
                .put("visual_interpretation", "SEMANTIC_INTERPRETATION_NOT_PERFORMED")
                .put("ocr_status", shot.ocrStatus).put("ocr_text", shot.ocrText).put("ocr_line_count", shot.ocrLineCount).put("status", "USER_SELECTED_IMAGE_WITH_ON_DEVICE_OCR")
        }
        val duplicateGroups = shots.groupBy { it.sha256.lowercase() }.values
            .filter { it.size > 1 }.map { group -> JSONObject()
                .put("sha256", group.first().sha256)
                .put("file_names", JSONArray(group.map { it.fileName }))
                .put("count", group.size)
                .put("meaning", "BYTE_IDENTICAL_FILES_NOT_INDEPENDENT_VISUAL_EVIDENCE")
            }
        val json = JSONObject().put("schema_version", "1.0").put("collected_at_utc", collectedAtUtc)
            .put("screens", JSONArray(screens.map { name -> JSONObject().put("screen_name", name)
                .put("status", "USER_REPORTED_SCREEN_NAME").put("visual_confirmation", false) }))
            .put("transitions", JSONArray(transitions)).put("screenshots", JSONArray(shotJson))
            .put("screenshot_duplicate_groups", JSONArray(duplicateGroups))
            .put("screenshot_header_analysis", "PNG/JPEG/GIF/WEBP/BMP container dimensions and signature parsed from headers")
            .put("pixel_analysis", "Bounded local luminance statistics, coarse 4x4 brightness grid and 64-bit difference hash; semantic interpretation is not performed")
            .put("ocr_engine", "Google ML Kit bundled Latin and Devanagari text recognizers; on-device processing; no image upload")
            .put("screen_count", screens.size).put("transition_count", transitions.size)
            .put("linked_observation_count", linked).put("unlinked_observation_count", transitions.size - linked)
            .put("truncated", screenshots.size > MAX_SCREENSHOTS || observations.size > MAX_OBSERVATIONS)
            .put("interpretation_policy", "OCR is performed locally for imported screenshots using separate Latin and Devanagari recognizers; outputs are labelled by script and may contain errors. Screen names, actions and outcomes remain user-entered observations. Screenshot hashes establish byte identity only.")
        val report = buildString {
            appendLine("SCREENSHOT & SCREEN-TO-SCREEN WORKFLOW EVIDENCE")
            appendLine("Screens named in observations: ${screens.size}")
            appendLine("User-reported workflow observations: ${transitions.size}")
            appendLine("Observation references matched to imported screenshots by filename: $linked")
            appendLine("Observations without a matching imported screenshot: ${transitions.size - linked}")
            appendLine("Screenshots imported: ${shots.size} (maximum $MAX_SCREENSHOTS)")
            appendLine("\n[SCREEN INVENTORY — USER REPORTED]")
            if (screens.isEmpty()) appendLine("No screen names supplied.")
            screens.forEachIndexed { i, name -> appendLine("${i + 1}. $name — USER_REPORTED; visual confirmation not performed") }
            appendLine("\n[WORKFLOW OBSERVATIONS — NOT INDEPENDENTLY VERIFIED]")
            if (notes.isEmpty()) appendLine("No structured screen/workflow observations supplied.")
            transitions.forEach { item ->
                appendLine("- ${item.getString("from_screen")} | ${item.getString("action")}")
                appendLine("  Expected: ${item.getString("expected_result")}")
                appendLine("  Observed: ${item.getString("observed_result")}")
                appendLine("  Destination screen: ${if (item.isNull("destination_screen")) "UNKNOWN — not explicitly recorded" else item.getString("destination_screen")}")
                appendLine("  Screenshot match: ${if (item.isNull("matched_screenshot")) "NONE" else item.getString("matched_screenshot")}")
            }
            appendLine("\n[SCREENSHOT HEADER INVENTORY]")
            if (shots.isEmpty()) appendLine("No screenshots imported.")
            shotJson.forEach { item ->
                val meta = item.getJSONObject("image_header_analysis")
                val dimensions = if (meta.isNull("width") || meta.isNull("height")) "UNKNOWN" else "${meta.getInt("width")}x${meta.getInt("height")}"
                appendLine("- ${item.getString("file_name")} | ${item.getString("mime_type")} | ${item.getInt("bytes")} bytes | SHA-256 ${item.getString("sha256")}")
                appendLine("  Header: ${meta.getString("format")} | $dimensions | ${meta.getString("status")}")
                appendLine("  Pixel statistics: ${item.getJSONObject("pixel_fingerprint").optString("status", "NOT_RUN")} | dHash=${item.getJSONObject("pixel_fingerprint").optString("difference_hash_64", "UNAVAILABLE")}")
                appendLine("  OCR: ${item.optString("ocr_status", "NOT_RUN")} | lines=${item.optInt("ocr_line_count", 0)}")
                appendLine("  Source: ${item.optString("source_type", "USER_SELECTED_SCREENSHOT")}" + if (item.isNull("frame_timestamp_ms")) "" else " | video=${item.optString("source_video_name")} | timestamp=${item.optLong("frame_timestamp_ms")} ms")
                val extracted = item.optString("ocr_text", "")
                if (extracted.isNotBlank()) appendLine("  Extracted text (redacted preview): ${extracted.take(1200).replace("\n", " | ")}")
            }
            appendLine("Byte-identical duplicate groups: ${duplicateGroups.size} (reported, not removed)")
            appendLine("\n[LIMITATIONS]")
            appendLine("A filename match links a user-entered reference to an imported file; it does not prove the image depicts the claimed screen or action.")
            appendLine("Destination screens are populated only from the optional sixth user-entered field; they remain user-reported, not independently verified.")
            appendLine("PNG/JPEG/GIF/WEBP/BMP dimensions and container signatures are inspected from headers. Pixel analysis computes bounded local luminance statistics, a coarse brightness grid and a 64-bit difference hash; it does not classify screens, recognize objects or establish gameplay meaning. Similarity hashes are heuristic and must be reviewed. Pixel samples are not exported. OCR runs locally using bundled ML Kit Latin and Devanagari models; no image upload occurs. The two script recognizers may produce incomplete or overlapping text, and OCR can be inaccurate or miss text. Extracted text is bounded and common email/phone/token patterns are redacted; review before sharing. No navigation automation, target-app interaction or private server inspection is performed.\nByte-identical hashes identify exact duplicate files only.")
        }
        return VisualWorkflowEvidenceResult(report, json, screens.size, linked, transitions.size - linked)
    }
}
