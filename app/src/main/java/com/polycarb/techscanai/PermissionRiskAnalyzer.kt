package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject

data class PermissionRiskResult(val findings: List<JSONObject>, val report: String, val json: String, val status: String)

/** Maps declared permissions and static DEX text indicators; never infers runtime use from declarations alone. */
object PermissionRiskAnalyzer {
    private val permissionMap = mapOf(
        "android.permission.INTERNET" to ("NETWORK" to "Network access capability; endpoints and transmitted data are not established."),
        "android.permission.ACCESS_FINE_LOCATION" to ("PRECISE_LOCATION" to "Precise location capability; actual collection/use is unknown."),
        "android.permission.ACCESS_COARSE_LOCATION" to ("APPROX_LOCATION" to "Approximate location capability; actual collection/use is unknown."),
        "android.permission.RECORD_AUDIO" to ("MICROPHONE" to "Microphone capability; recording or voice-chat use is not established."),
        "android.permission.CAMERA" to ("CAMERA" to "Camera capability; capture behavior is not established."),
        "android.permission.READ_CONTACTS" to ("CONTACTS" to "Contacts read capability; access to contact records is not established."),
        "android.permission.WRITE_CONTACTS" to ("CONTACTS_WRITE" to "Contacts modification capability; actual changes are not established."),
        "android.permission.READ_SMS" to ("SMS" to "SMS read capability; message access is not established."),
        "android.permission.SEND_SMS" to ("SMS_SEND" to "SMS send capability; message sending is not established."),
        "android.permission.READ_CALL_LOG" to ("CALL_LOG" to "Call-log read capability; actual access is not established."),
        "android.permission.READ_PHONE_STATE" to ("PHONE_STATE" to "Phone-state capability; actual collection is not established."),
        "android.permission.READ_EXTERNAL_STORAGE" to ("SHARED_STORAGE" to "Legacy shared-storage read capability; actual file access is not established."),
        "android.permission.WRITE_EXTERNAL_STORAGE" to ("SHARED_STORAGE_WRITE" to "Legacy shared-storage write capability; actual file modification is not established."),
        "android.permission.MANAGE_EXTERNAL_STORAGE" to ("ALL_FILES_ACCESS" to "Broad shared-storage capability; actual file access is not established."),
        "android.permission.SYSTEM_ALERT_WINDOW" to ("OVERLAY" to "Overlay capability; display behavior is not established."),
        "android.permission.REQUEST_INSTALL_PACKAGES" to ("PACKAGE_INSTALL" to "Package-install request capability; installation behavior is not established."),
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to ("ACCESSIBILITY" to "Accessibility service declaration; service activation and use are unknown."),
        "android.permission.POST_NOTIFICATIONS" to ("NOTIFICATIONS" to "Notification posting capability; notification content/use is unknown.")
    )

    private data class ApiPattern(val id: String, val needles: List<String>, val category: String, val caution: String)
    private val apiPatterns = listOf(
        ApiPattern("LOCATION_API", listOf("android/location/locationmanager", "android/location/fusedlocationproviderclient"), "LOCATION", "Location API reference in static DEX listing; call reachability and runtime use are unknown."),
        ApiPattern("MICROPHONE_API", listOf("android/media/mediarecorder", "android/media/audiorecord"), "MICROPHONE", "Audio capture API reference; recording behavior is not established."),
        ApiPattern("CAMERA_API", listOf("android/hardware/camera", "androidx/camera"), "CAMERA", "Camera API reference; capture behavior is not established."),
        ApiPattern("CONTACTS_API", listOf("contactscontract", "content://com.android.contacts"), "CONTACTS", "Contacts provider reference; actual queries are not established."),
        ApiPattern("SMS_API", listOf("android/telephony/smsmanager", "telephony/sms"), "SMS", "SMS API reference; message access or sending is not established."),
        ApiPattern("NETWORK_API", listOf("java/net/socket", "javax/net/ssl", "okhttp3/", "retrofit2/"), "NETWORK", "Network library/API reference; destination and payload are unknown."),
        ApiPattern("ACCESSIBILITY_API", listOf("accessibilityservice", "performglobalaction"), "ACCESSIBILITY", "Accessibility API reference; user-interface interaction is not established."),
        ApiPattern("DYNAMIC_EXECUTION_API", listOf("java/lang/runtime;->exec", "java/lang/processbuilder", "dalvik/system/dexclassloader"), "DYNAMIC_EXECUTION", "Dynamic execution/loading API reference; actual invocation is not established.")
    )

    fun analyze(requestedPermissions: List<String>, dexEvidence: String): PermissionRiskResult {
        val findings = mutableListOf<JSONObject>()
        requestedPermissions.distinct().sorted().forEach { permission ->
            val mapped = permissionMap[permission] ?: return@forEach
            findings += JSONObject().put("type", "DECLARED_PERMISSION").put("id", permission)
                .put("category", mapped.first).put("label", "VERIFIED_DECLARATION")
                .put("interpretation", mapped.second).put("confidence", "HIGH_FOR_DECLARATION_ONLY")
        }
        val normalized = dexEvidence.lowercase()
        apiPatterns.forEach { pattern ->
            val matches = pattern.needles.filter { normalized.contains(it) }
            if (matches.isNotEmpty()) findings += JSONObject()
                .put("type", "STATIC_API_INDICATOR").put("id", pattern.id)
                .put("category", pattern.category).put("label", "PROBABLE")
                .put("matched_tokens", JSONArray(matches))
                .put("interpretation", pattern.caution).put("confidence", "LOW_TO_MEDIUM")
        }
        val report = buildString {
            appendLine("TECHSCAN AI — PERMISSION AND SENSITIVE API RISK MAP")
            appendLine("Mapped declared permissions: ${findings.count { it.optString("type") == "DECLARED_PERMISSION" }}")
            appendLine("Static API indicators: ${findings.count { it.optString("type") == "STATIC_API_INDICATOR" }}")
            appendLine()
            findings.forEach { item ->
                appendLine("- ${item.optString("label")} | ${item.optString("category")} | ${item.optString("id")}")
                appendLine("  ${item.optString("interpretation")}")
            }
            if (findings.isEmpty()) appendLine("No mapped permission or selected API token was observed in the supplied evidence.")
            appendLine()
            appendLine("LIMITATIONS: A requested permission is not proof it was granted, exercised, or abused. A static API token is not proof of a reachable call path or runtime behavior. This analyzer does not execute code, inspect private app data, or probe network endpoints.")
        }
        val status = if (findings.isEmpty()) "COMPLETED" else "COMPLETED"
        return PermissionRiskResult(findings, report, JSONObject().put("schema_version", "1.0")
            .put("findings", JSONArray(findings)).put("interpretation", "Capability and static-reference indicators only; no runtime behavior is inferred.").toString(2), status)
    }
}
