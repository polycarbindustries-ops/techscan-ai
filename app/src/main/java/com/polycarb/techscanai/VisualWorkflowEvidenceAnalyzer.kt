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
        val transitionGroups = notes.groupBy {
            (it.screen.trim().lowercase() + "|" + it.action.trim().lowercase())
        }
        val conflictGroups = transitionGroups.values.filter { group ->
            group.map { it.observed.trim().lowercase() + "|" + it.destinationScreen.trim().lowercase() }.distinct().size > 1
        }
        val conflictKeys = conflictGroups.map { group ->
            group.first().screen.trim().lowercase() + "|" + group.first().action.trim().lowercase()
        }.toSet()
        transitions.forEach { item ->
            val key = item.optString("from_screen").trim().lowercase() + "|" + item.optString("action").trim().lowercase()
            item.put("observation_consistency", when {
                key in conflictKeys -> "CONTRADICTORY_USER_OBSERVATIONS"
                (transitionGroups[key]?.size ?: 0) > 1 -> "REPEATED_SAME_ACTION_OBSERVATIONS"
                else -> "SINGLE_USER_OBSERVATION"
            })
        }
        val screenNodes = screens.map { name ->
            val outgoing = transitions.count { it.optString("from_screen").equals(name, true) }
            val incoming = transitions.count { !it.isNull("destination_screen") && it.optString("destination_screen").equals(name, true) }
            JSONObject().put("screen_name", name).put("status", "USER_REPORTED_SCREEN_NAME")
                .put("visual_confirmation", false).put("outgoing_observation_count", outgoing)
                .put("incoming_observation_count", incoming)
        }
        val shotJson = shots.map { shot -> JSONObject().put("file_name", shot.fileName)
            .put("mime_type", shot.mimeType).put("bytes", shot.bytes.size).put("sha256", shot.sha256)
            .put("added_at_utc", shot.addedAtUtc).put("visual_interpretation", "NOT_PERFORMED")
            .put("ocr_status", "NOT_AVAILABLE").put("status", "USER_SELECTED_IMAGE_BYTES_ONLY") }
        val json = JSONObject().put("schema_version", "1.1").put("collected_at_utc", collectedAtUtc)
            .put("screens", JSONArray(screenNodes))
            .put("transitions", JSONArray(transitions)).put("screenshots", JSONArray(shotJson))
            .put("contradictory_action_groups", JSONArray(conflictGroups.map { group ->
                JSONObject().put("screen", group.first().screen).put("action", group.first().action)
                    .put("observation_count", group.size).put("status", "USER_REPORTED_CONFLICT_REQUIRES_REVIEW")
            }))
            .put("contradictory_action_group_count", conflictGroups.size)
            .put("screen_count", screens.size).put("transition_count", transitions.size)
            .put("linked_observation_count", linked).put("unlinked_observation_count", transitions.size - linked)
            .put("truncated", screenshots.size > MAX_SCREENSHOTS || observations.size > MAX_OBSERVATIONS)
            .put("interpretation_policy", "No OCR or image interpretation is performed. Screen names, actions and outcomes come from user-entered observations. Screenshot hashes establish byte identity only.")
        val report = buildString {
            appendLine("SCREENSHOT & SCREEN-TO-SCREEN WORKFLOW EVIDENCE")
            appendLine("Screens named in observations: ${screens.size}")
            appendLine("User-reported workflow observations: ${transitions.size}")
            appendLine("Observation references matched to imported screenshots by filename: $linked")
            appendLine("Observations without a matching imported screenshot: ${transitions.size - linked}")
            appendLine("Repeated/contradictory screen-action groups: ${conflictGroups.size}")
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
            appendLine("\n[SCREENSHOT BYTE INVENTORY]")
            if (shots.isEmpty()) appendLine("No screenshots imported.")
            shots.forEach { shot -> appendLine("- ${shot.fileName} | ${shot.mimeType} | ${shot.bytes.size} bytes | SHA-256 ${shot.sha256}\n  OCR / visual interpretation: NOT PERFORMED") }
            appendLine("\n[LIMITATIONS]")
            appendLine("A filename match links a user-entered reference to an imported file; it does not prove the image depicts the claimed screen or action.")
            appendLine("Destination screens are populated only from the optional sixth user-entered field; they remain user-reported, not independently verified.")
            appendLine("Review and redact screenshots before sharing. No OCR, navigation automation, target-app interaction or private server inspection is performed.")
        }
        return VisualWorkflowEvidenceResult(report, json, screens.size, linked, transitions.size - linked)
    }
}
