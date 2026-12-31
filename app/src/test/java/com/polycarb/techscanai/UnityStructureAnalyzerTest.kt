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

    @Test fun recordsUnityPathsWithoutClaimingGameUnderstanding() {
        val file = apk("assets/bin/Data/globalgamemanagers", "assets/bin/Data/Managed/Assembly-CSharp.dll", "assets/bin/Data/resources.assets")
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            assertEquals(1, result.containersInspected)
            assertTrue(result.indicators.any { it.contains("globalgamemanagers") })
            assertTrue(result.managedAssemblies.any { it.contains("Assembly-CSharp.dll") })
            assertTrue(result.report.contains("does not parse Unity serialized assets", ignoreCase = true))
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

    @Test fun noKnownPathsIsNotProofUnityIsAbsent() {
        val file = apk("assets/image.png")
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            assertTrue(result.indicators.isEmpty())
            assertTrue(result.report.contains("does not prove Unity is absent"))
        } finally { file.delete() }
    }
}
