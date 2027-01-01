package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UnityStructureAnalyzerTest {
    private fun apk(vararg paths: String): File {
        val file = File.createTempFile("unity-fixture", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            paths.forEach { path ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()
            }
        }
        return file
    }

    private fun apkWithContents(entries: Map<String, String>): File {
        val file = File.createTempFile("unity-config-fixture", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, value) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    @Test fun recordsUnityPathsWithoutClaimingGameUnderstanding() {
        val file = apk("assets/bin/Data/globalgamemanagers", "assets/bin/Data/Managed/Assembly-CSharp.dll", "assets/bin/Data/resources.assets")
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            assertEquals(1, result.containersInspected)
            assertTrue(result.indicators.any { it.contains("globalgamemanagers") })
            assertTrue(result.managedAssemblies.any { it.contains("Assembly-CSharp.dll") })
            assertTrue(result.report.contains("serialized assets", ignoreCase = true))
            assertTrue(result.report.contains("not parsed", ignoreCase = true))
            assertEquals(1, org.json.JSONObject(result.json).getJSONArray("managed_assembly_paths").length())
        } finally { file.delete() }
    }

    @Test fun recordsUnityArtifactSizeCrcAndSha256WithoutDecompiling() {
        val file = apk("assets/bin/Data/globalgamemanagers", "assets/bin/Data/Managed/Assembly-CSharp.dll")
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            val root = org.json.JSONObject(result.json)
            val artifacts = root.getJSONArray("artifact_byte_identity")
            assertEquals(2, artifacts.length())
            val assembly = (0 until artifacts.length()).map { artifacts.getJSONObject(it) }
                .first { it.getString("path").endsWith("Assembly-CSharp.dll") }
            assertEquals(3, assembly.getLong("declared_bytes"))
            assertEquals("SHA256_VERIFIED_BYTES", assembly.getString("hash_status"))
            assertEquals(64, assembly.getString("sha256").length)
            assertTrue(result.report.contains("UNITY ARTIFACT BYTE IDENTITY"))
            assertTrue(result.report.contains("do not reveal source code"))
        } finally { file.delete() }
    }

    @Test fun inventoriesUnityConfigAndAssetBundlePathsWithoutClaimingTheyWereParsed() {
        val file = apk(
            "assets/bin/Data/ScriptingAssemblies.json",
            "assets/bin/Data/RuntimeInitializeOnLoads.json",
            "assets/bin/Data/boot.config",
            "assets/config/localAdConfig.json",
            "assets/config/test.json",
            "assets/gameresources/blockboard_normal.ab"
        )
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            val root = org.json.JSONObject(result.json)
            assertEquals(5, root.getJSONArray("unity_configuration_paths").length())
            assertEquals(1, root.getJSONArray("asset_bundle_paths").length())
            assertEquals("NOT_PERFORMED_INVENTORY_ONLY", root.getString("semantic_parsing_status"))
            assertTrue(result.report.contains("content parsing NOT_PERFORMED"))
            assertTrue(result.report.contains("bundle parsing NOT_PERFORMED"))
            assertEquals(1, root.getJSONArray("asset_bundle_header_analysis").length())
            assertTrue(root.getJSONArray("asset_bundle_header_analysis").getJSONObject(0).getString("status").contains("PAYLOAD_NOT_DECODED"))
        } finally { file.delete() }
    }

    @Test fun readsUnityConfigStructureButNeverReportsConfigValues() {
        val file = apkWithContents(mapOf(
            "assets/bin/Data/ScriptingAssemblies.json" to """{"names":["Assembly-CSharp.dll"],"apiKey":"SHOULD_NOT_APPEAR"}""",
            "assets/bin/Data/boot.config" to "scripting-runtime-version=4.0\napi-token=DO_NOT_REPORT"
        ))
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            val root = org.json.JSONObject(result.json)
            val records = root.getJSONArray("unity_configuration_structure")
            assertEquals(2, records.length())
            val jsonRecord = (0 until records.length()).map { records.getJSONObject(it) }
                .first { it.getString("path").endsWith("ScriptingAssemblies.json") }
            assertEquals("JSON_OBJECT_STRUCTURE_ONLY", jsonRecord.getString("status"))
            assertTrue(jsonRecord.getJSONArray("top_level_keys").toString().contains("names"))
            assertFalse(result.report.contains("SHOULD_NOT_APPEAR"))
            assertFalse(result.report.contains("DO_NOT_REPORT"))
            assertTrue(result.report.contains("scripting-runtime-version"))
            assertTrue(result.report.contains("api-token"))
        } finally { file.delete() }
    }

    @Test fun noKnownPathsIsNotProofUnityIsAbsent() {
        val file = apk("assets/image.png")
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            assertTrue(result.indicators.isEmpty())
            assertTrue(result.report.contains("does not prove Unity is absent"))
        } finally { file.delete() }
    }
}
