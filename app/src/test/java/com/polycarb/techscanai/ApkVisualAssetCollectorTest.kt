package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.io.ByteArrayInputStream

class ApkVisualAssetCollectorTest {
    @Test
    fun collectsSupportedVisualAssetsAndWritesManifest() {
        val apk = archive(
            "assets/models/hero.glb" to byteArrayOf(0x67, 0x6c, 0x54, 0x46, 1, 2, 3),
            "res/drawable/splash.png" to byteArrayOf(1, 2, 3, 4),
            "assets/readme.txt" to "not a visual asset".toByteArray()
        )
        try {
            val result = ApkVisualAssetCollector.collect(apk.absolutePath, verifiedPublicDomainOrCc0Paths = setOf("assets/models/hero.glb", "res/drawable/splash.png"))
            assertEquals(2, result.assets.size)
            assertTrue(result.report.contains("hero.glb"))
            val manifestText = archiveText(result.archive, "manifest.json").orEmpty()
            assertTrue(manifestText.contains("extraction_status"))
            assertTrue(manifestText.contains("EXTRACTED"))
            assertTrue(result.archive.isNotEmpty())
        } finally {
            apk.delete()
        }
    }

    @Test
    fun skipsDuplicateContentAndUnsafePaths() {
        val same = byteArrayOf(9, 8, 7, 6)
        val apk = archive(
            "assets/a/icon.png" to same,
            "assets/b/icon.webp" to same,
            "../outside/secret.png" to byteArrayOf(3, 2, 1)
        )
        try {
            val result = ApkVisualAssetCollector.collect(apk.absolutePath, verifiedPublicDomainOrCc0Paths = setOf("assets/a/icon.png", "assets/b/icon.webp"))
            assertEquals(1, result.assets.size)
            assertEquals(1, result.duplicates)
            assertTrue(result.skipped > 0)
        } finally {
            apk.delete()
        }
    }

    @Test
    fun recordsGltfExternalDependencyLimitation() {
        val gltf = """{"asset":{"version":"2.0"},"buffers":[{"uri":"mesh.bin"}]}""".toByteArray()
        val apk = archive("assets/models/scene.gltf" to gltf)
        try {
            val result = ApkVisualAssetCollector.collect(apk.absolutePath, verifiedPublicDomainOrCc0Paths = setOf("assets/models/scene.gltf"))
            assertEquals(1, result.assets.size)
            assertTrue(result.report.contains("external dependencies may be missing"))
        } finally {
            apk.delete()
        }
    }


    @Test
    fun excludesAllAssetsWhenReuseRightsAreUnknown() {
        val apk = archive(
            "assets/models/unknown.glb" to byteArrayOf(1, 2, 3),
            "assets/images/unknown.png" to byteArrayOf(4, 5, 6)
        )
        try {
            val result = ApkVisualAssetCollector.collect(apk.absolutePath)
            assertEquals(2, result.assets.size)
            assertTrue(result.assets.all { it.licenseStatus == "UNVERIFIED_QUARANTINE" })
            assertTrue(result.assets.all { it.stockPath.startsWith("UNVERIFIED/") })
            assertTrue(result.report.contains("Unverified quarantine: 2"))
            assertTrue(result.archive.isNotEmpty())
        } finally {
            apk.delete()
        }
    }

    private fun archiveText(bytes: ByteArray, name: String): String? = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: return@use null
            if (entry.name == name) return@use zip.readBytes().toString(Charsets.UTF_8)
        }
        null
    }

    private fun archive(vararg entries: Pair<String, ByteArray>): File {
        val file = File.createTempFile("techscan-visual-assets", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }
}
