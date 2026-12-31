package com.polycarb.techscanai

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

data class BinaryArtifact(
    val apkRole: String,
    val apkPath: String,
    val entryPath: String,
    val kind: String,
    val architecture: String,
    val bytes: Long,
    val sha256: String?,
    val hashStatus: String
)

data class BinaryInventory(
    val artifacts: List<BinaryArtifact>,
    val dexCount: Int,
    val nativeCount: Int,
    val architectures: List<String>,
    val skipped: Int,
    val report: String
)

/** Inventory only: no DEX decompilation, native disassembly, loading, or execution. */
object ApkBinaryAnalyzer {
    private const val MAX_ARTIFACTS = 1200
    private const val MAX_HASH_BYTES = 64L * 1024 * 1024
    private const val MAX_ARCHIVE_ENTRIES = 10_000

    fun analyze(baseApk: String, splitApks: List<String>): BinaryInventory {
        val artifacts = mutableListOf<BinaryArtifact>()
        val architectures = linkedSetOf<String>()
        var skipped = 0
        val inputs = listOf("base" to baseApk) + splitApks.mapIndexed { index, path -> "split-${index + 1}" to path }
        inputs.forEach { (role, path) ->
            if (path.isBlank() || !File(path).isFile) {
                skipped++
                return@forEach
            }
            try {
                ZipFile(path).use { zip ->
                    val entries = zip.entries()
                    var inspectedEntries = 0
                    while (entries.hasMoreElements() && inspectedEntries < MAX_ARCHIVE_ENTRIES) {
                        val entry = entries.nextElement()
                        inspectedEntries++
                        if (entry.isDirectory) continue
                        val lower = entry.name.lowercase()
                        val isDex = lower.matches(Regex(""".*classes(\d*)\.dex"""))
                        val isNative = lower.endsWith(".so")
                        if (!isDex && !isNative) continue
                        if (artifacts.size >= MAX_ARTIFACTS) {
                            skipped++
                            continue
                        }
                        val arch = if (isNative) {
                            listOf("arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86", "riscv64")
                                .firstOrNull { lower.contains("/" + it + "/") } ?: "architecture-not-labelled"
                        } else "DEX-bytecode"
                        if (isNative) architectures.add(arch)
                        val digest = if (entry.size in 0..MAX_HASH_BYTES) {
                            try {
                                val md = MessageDigest.getInstance("SHA-256")
                                zip.getInputStream(entry).use { input ->
                                    val buffer = ByteArray(16 * 1024)
                                    while (true) {
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        md.update(buffer, 0, n)
                                    }
                                }
                                md.digest().joinToString("") { "%02x".format(it) }
                            } catch (_: Exception) { null }
                        } else null
                        artifacts.add(BinaryArtifact(
                            role, path, entry.name, if (isDex) "DEX" else "NATIVE_LIBRARY",
                            arch, entry.size, digest,
                            if (digest != null) "SHA256_VERIFIED" else "HASH_NOT_COMPUTED"
                        ))
                    }
                    if (entries.hasMoreElements()) skipped++
                }
            } catch (_: Exception) { skipped++ }
        }
        val dex = artifacts.count { it.kind == "DEX" }
        val native = artifacts.count { it.kind == "NATIVE_LIBRARY" }
        val report = buildString {
            appendLine("[DEX / NATIVE BINARY INVENTORY — VERIFIED ZIP OBSERVATIONS]")
            appendLine("APK containers inspected: " + inputs.size)
            appendLine("DEX entries: " + dex)
            appendLine("Native libraries: " + native)
            appendLine("Native architectures observed: " + (architectures.joinToString(", ").ifBlank { "none identified" }))
            appendLine("Unavailable/skipped containers or entries: " + skipped)
            appendLine("Archive traversal limit: $MAX_ARCHIVE_ENTRIES ZIP entries per APK container.")
            appendLine()
            artifacts.forEach {
                appendLine(it.apkRole + " | " + it.kind + " | " + it.architecture + " | " +
                    it.entryPath + " | " + it.bytes + " bytes | SHA256=" +
                    (it.sha256 ?: "not-computed") + " | " + it.hashStatus)
            }
            appendLine()
            appendLine("LIMITS: This is archive-level inventory only. DEX bytecode is not decompiled and native libraries are not disassembled or executed. Presence does not prove a module is active or explain its behavior. Hashes identify observed file bytes, not publisher trust.")
        }
        return BinaryInventory(artifacts, dex, native, architectures.toList(), skipped, report)
    }
}

data class CoverageDomain(val name: String, val status: String, val detail: String)
data class EvidenceCoverage(val score: Int, val domains: List<CoverageDomain>, val report: String)

object EvidenceCoverageCalculator {
    fun calculate(
        hasIdentity: Boolean,
        componentCount: Int,
        permissionCount: Int,
        readableAssetCount: Int,
        dexCount: Int,
        nativeCount: Int,
        hasManualObservations: Boolean,
        hasSourceImport: Boolean
    ): EvidenceCoverage {
        val domains = listOf(
            CoverageDomain("App identity", if (hasIdentity) "OBSERVED" else "UNKNOWN", "Package label, package name and version"),
            CoverageDomain("Manifest components", if (componentCount > 0) "OBSERVED" else "LIMITED", "$componentCount components returned by PackageManager"),
            CoverageDomain("Permissions", if (permissionCount > 0) "OBSERVED" else "LIMITED", "$permissionCount permission records"),
            CoverageDomain("Readable packaged assets", if (readableAssetCount > 0) "OBSERVED" else "NOT_OBSERVED", "$readableAssetCount text assets decoded"),
            CoverageDomain("DEX bytecode", if (dexCount > 0) "INVENTORIED_ONLY" else "NOT_OBSERVED", "$dexCount DEX entries; no decompilation"),
            CoverageDomain("Native binaries", if (nativeCount > 0) "INVENTORIED_ONLY" else "NOT_OBSERVED", "$nativeCount native libraries; no disassembly"),
            CoverageDomain("Manual runtime observations", if (hasManualObservations) "USER_SUPPLIED" else "UNKNOWN", if (hasManualObservations) "User-entered observations exist; not independently verified" else "No manual observations supplied"),
            CoverageDomain("Authorized source import", if (hasSourceImport) "AVAILABLE_SEPARATELY" else "NOT_PROVIDED", if (hasSourceImport) "Source import is a separate evidence set and is not assumed to belong to this installed package" else "No source project linked to this scan"),
            CoverageDomain("Runtime/network/server behavior", "NOT_COLLECTED", "No runtime instrumentation, endpoint probing or server-side inspection")
        )
        // Weighted observability score, not a percentage of code understood.
        val weights = listOf(10, 15, 10, 15, 10, 10, 10, 10, 10)
        val earned = domains.indices.sumOf { i ->
            val status = domains[i].status
            weights[i] * when (status) {
                "OBSERVED", "USER_SUPPLIED", "INVENTORIED_ONLY", "AVAILABLE_SEPARATELY" -> 1.0
                "LIMITED" -> 0.5
                else -> 0.0
            }
        }
        val score = earned.toInt()
        val report = buildString {
            appendLine("[EVIDENCE COVERAGE — OBSERVABILITY SCORE]")
            appendLine("Evidence observability score: $score/100")
            appendLine("This score measures which evidence domains have observations; it is NOT the percentage of app code recovered, analyzed, or understood.")
            domains.forEach { appendLine(it.name + " | " + it.status + " | " + it.detail) }
            appendLine("Runtime behavior, network traffic and server-side logic remain unobserved unless separately and lawfully documented.")
        }
        return EvidenceCoverage(score, domains, report)
    }
}
