package com.polycarb.techscanai

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class CollectedVisualAsset(
    val apkRole: String,
    val originalPath: String,
    val stockPath: String,
    val format: String,
    val bytes: Int,
    val sha256: String,
    val licenseStatus: String
)

data class VisualAssetCollection(
    val assets: List<CollectedVisualAsset>,
    val skipped: Int,
    val duplicates: Int,
    val totalBytes: Long,
    val report: String,
    val archive: ByteArray
)

/**
 * Bounded, read-only collection of directly accessible visual assets from APK ZIP containers.
 * Fail-closed reuse policy: only paths independently verified as Public Domain or CC0 may be exported.
 * The caller must supply that verified allowlist; APK contents alone cannot prove reuse rights.
 * Does not decrypt, execute, unpack proprietary runtime bundles or bypass access controls.
 */
object ApkVisualAssetCollector {
    private const val MAX_ENTRIES_PER_APK = 10_000
    private const val MAX_ASSETS = 150
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 24 * 1024 * 1024
    private val supported = setOf("glb", "gltf", "png", "jpg", "jpeg", "webp", "ktx", "ktx2")

    fun collect(
        baseApkPath: String,
        splitApkPaths: List<String> = emptyList(),
        verifiedPublicDomainOrCc0Paths: Set<String> = emptySet()
    ): VisualAssetCollection {
        val collected = mutableListOf<CollectedVisualAsset>()
        val payloads = linkedMapOf<String, ByteArray>()
        val hashes = mutableSetOf<String>()
        val gltfFiles = mutableListOf<String>()
        var skipped = 0
        var duplicates = 0
        var totalBytes = 0L
        val containers = listOf("base" to baseApkPath) +
            splitApkPaths.mapIndexed { index, path -> "split-${index + 1}" to path }

        containers.forEach { (role, path) ->
            if (path.isBlank()) {
                skipped++
                return@forEach
            }
            try {
                ZipFile(path).use { zip ->
                    val entries = zip.entries()
                    var inspected = 0
                    while (entries.hasMoreElements() && inspected < MAX_ENTRIES_PER_APK) {
                        val entry = entries.nextElement()
                        inspected++
                        if (entry.isDirectory) continue
                        val original = entry.name
                        if (!isSafeArchivePath(original)) {
                            skipped++
                            continue
                        }
                        val ext = original.substringAfterLast('.', "").lowercase()
                        if (ext !in supported || original.startsWith("META-INF/")) continue
                        // Unknown-rights assets are retained only in a clearly quarantined folder.
                        // They are never treated as reusable stock without an independent PD/CC0 allowlist.
                        val isVerifiedReuseSafe = original in verifiedPublicDomainOrCc0Paths
                        if (collected.size >= MAX_ASSETS || totalBytes >= MAX_TOTAL_BYTES) {
                            skipped++
                            continue
                        }
                        if (entry.size > MAX_FILE_BYTES) {
                            skipped++
                            continue
                        }
                        val remaining = (MAX_TOTAL_BYTES - totalBytes).toInt().coerceAtLeast(0)
                        val limit = minOf(MAX_FILE_BYTES, remaining)
                        val readResult = try {
                            zip.getInputStream(entry).use { input ->
                                val output = ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                var overLimit = false
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    if (output.size() + count > limit) {
                                        overLimit = true
                                        break
                                    }
                                    output.write(buffer, 0, count)
                                }
                                output.toByteArray() to overLimit
                            }
                        } catch (_: Exception) {
                            skipped++
                            continue
                        }
                        val bytes = readResult.first
                        if (readResult.second || bytes.isEmpty() || bytes.size > MAX_FILE_BYTES) {
                            skipped++
                            continue
                        }
                        val hash = sha256(bytes)
                        if (!hashes.add(hash)) {
                            duplicates++
                            continue
                        }
                        val licenseStatus = if (isVerifiedReuseSafe) "VERIFIED_PUBLIC_DOMAIN_OR_CC0" else "UNVERIFIED_QUARANTINE"
                        val folder = if (isVerifiedReuseSafe) "VERIFIED_REUSE_SAFE" else "UNVERIFIED"
                        val safePath = "$folder/$role/$original"
                        collected.add(CollectedVisualAsset(role, original, safePath, ext.uppercase(), bytes.size, hash, licenseStatus))
                        payloads[safePath] = bytes
                        totalBytes += bytes.size
                        if (ext == "gltf") gltfFiles.add("$role:$original")
                    }
                    if (entries.hasMoreElements()) skipped++
                }
            } catch (_: Exception) {
                skipped++
            }
        }

        val manifestAssets = JSONArray()
        collected.forEach { asset ->
            manifestAssets.put(JSONObject()
                .put("apk_role", asset.apkRole)
                .put("original_path", asset.originalPath)
                .put("stock_path", asset.stockPath)
                .put("format", asset.format)
                .put("bytes", asset.bytes)
                .put("sha256", asset.sha256)
                .put("extraction_status", "EXTRACTED")
                .put("license_status", asset.licenseStatus)
                .put("reuse_policy", if (asset.licenseStatus == "VERIFIED_PUBLIC_DOMAIN_OR_CC0") "PD/CC0 independently verified; no attribution, payment or additional permission condition recorded" else "QUARANTINED: rights unknown; do not reuse until authoritative PD/CC0 evidence is verified"))
        }
        val manifest = JSONObject()
            .put("schema_version", "1.0")
            .put("collector", "TechScan AI Smart Asset Collector")
            .put("collection_mode", "bounded, read-only extraction with strict reuse-rights allowlist")
            .put("rights_policy", "Independently verified Public Domain/CC0 assets are stored under VERIFIED_REUSE_SAFE; unknown or unverified rights assets are stored separately under UNVERIFIED and are not approved for reuse.")
            .put("asset_count", collected.size)
            .put("verified_reuse_safe_count", collected.count { it.licenseStatus == "VERIFIED_PUBLIC_DOMAIN_OR_CC0" })
            .put("unverified_quarantine_count", collected.count { it.licenseStatus == "UNVERIFIED_QUARANTINE" })
            .put("total_bytes", totalBytes)
            .put("duplicates_skipped", duplicates)
            .put("entries_or_files_skipped", skipped)
            .put("assets", manifestAssets)
            .put("gltf_dependency_note", "GLTF JSON files may reference external .bin or texture files. Dependencies are not automatically resolved; check the original_path references.")
            .put("limitations", JSONArray(listOf(
                "Only directly readable, supported files found in APK ZIP containers are collected.",
                "Encrypted, inaccessible, oversized, unsupported, runtime-generated or proprietary bundled assets may be unavailable.",
                "No DRM, authentication or encryption is bypassed; no imported code is executed.",
                "Only independently verified Public Domain/CC0 assets are placed in VERIFIED_REUSE_SAFE.",
                "Unknown, proprietary or conditionally licensed assets may be retained in UNVERIFIED quarantine but are not approved for reuse.",
                "APK contents alone do not establish rights. The allowlist must be based on authoritative rights evidence; a filename, app manifest or unsupported self-claim is insufficient."
            )))

        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            payloads.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val verifiedCount = collected.count { it.licenseStatus == "VERIFIED_PUBLIC_DOMAIN_OR_CC0" }
        val unverifiedCount = collected.count { it.licenseStatus == "UNVERIFIED_QUARANTINE" }
        val report = buildString {
            appendLine("[SMART ASSET COLLECTOR — VERIFIED AND QUARANTINED FILE OBSERVATIONS]")
            appendLine("Assets collected: ${collected.size}")
            appendLine("Verified reuse-safe (PD/CC0): $verifiedCount")
            appendLine("Unverified quarantine: $unverifiedCount")
            appendLine("Rights policy: only VERIFIED_REUSE_SAFE is approved for reuse; UNVERIFIED is quarantine only.")
            appendLine("Total original bytes collected: $totalBytes")
            appendLine("Content duplicates skipped: $duplicates")
            appendLine("Skipped entries/files/containers: $skipped")
            appendLine("Bounds: $MAX_ENTRIES_PER_APK ZIP entries/APK, $MAX_ASSETS files, $MAX_FILE_BYTES bytes/file, $MAX_TOTAL_BYTES bytes total.")
            appendLine("Formats: GLB, GLTF, PNG, JPG/JPEG, WebP, KTX and KTX2.")
            collected.forEach { asset ->
                appendLine("${asset.apkRole}:${asset.originalPath} | ${asset.format} | ${asset.bytes} bytes | SHA256=${asset.sha256} | ${asset.licenseStatus} | ${asset.stockPath}")
            }
            if (gltfFiles.isNotEmpty()) {
                appendLine("GLTF external dependencies may be missing: " + gltfFiles.joinToString(", "))
            }
            appendLine("Folder policy: VERIFIED_REUSE_SAFE contains independently verified PD/CC0 only; UNVERIFIED contains quarantined candidates and must not be reused.")
            appendLine("An APK cannot establish reuse rights by itself. Attribution/payment/permission-conditional assets must never be promoted to VERIFIED_REUSE_SAFE.")
            appendLine("No code execution, DRM bypass, decryption or private data access was performed.")
        }
        return VisualAssetCollection(collected, skipped, duplicates, totalBytes, report, archive.toByteArray())
    }

    private fun isSafeArchivePath(path: String): Boolean =
        path.isNotBlank() && !path.startsWith("/") && !path.startsWith("\\") &&
            !path.contains('\\') && path.split('/').none { it.isBlank() || it == "." || it == ".." }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
