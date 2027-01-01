package com.polycarb.techscanai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PermissionRiskAnalyzerTest {
    @Test fun separatesDeclaredPermissionsFromStaticApiIndicators() {
        val result = PermissionRiskAnalyzer.analyze(
            listOf("android.permission.RECORD_AUDIO", "android.permission.INTERNET"),
            "Landroid/media/MediaRecorder;->start()V"
        )
        val root = JSONObject(result.json)
        val findings = root.getJSONArray("findings")
        assertTrue((0 until findings.length()).any { findings.getJSONObject(it).optString("label") == "VERIFIED_DECLARATION" })
        assertTrue(result.report.contains("not proof it was granted"))
        assertTrue(findings.length() >= 2)
    }

    @Test fun unknownPermissionsAreNotAssignedInventedRisk() {
        val result = PermissionRiskAnalyzer.analyze(listOf("example.permission.UNKNOWN"), "")
        assertTrue(result.findings.isEmpty())
        assertTrue(result.report.contains("No mapped permission"))
    }
}
