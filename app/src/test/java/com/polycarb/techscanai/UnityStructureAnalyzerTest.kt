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

    @Test fun noKnownPathsIsNotProofUnityIsAbsent() {
        val file = apk("assets/image.png")
        try {
            val result = UnityStructureAnalyzer.analyze(file.absolutePath)
            assertTrue(result.indicators.isEmpty())
            assertTrue(result.report.contains("does not prove Unity is absent"))
        } finally { file.delete() }
    }
}
