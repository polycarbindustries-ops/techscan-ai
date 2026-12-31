package com.polycarb.techscanai

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.security.MessageDigest

data class PackageMetadataAnalysis(val components: List<String>, val permissions: List<String>, val signing: List<String>, val report: String)

/** Read-only inspection of metadata exposed by Android PackageManager. */
object PackageMetadataAnalyzer {
    @Suppress("DEPRECATION")
    fun analyze(info: PackageInfo?): PackageMetadataAnalysis {
        if (info == null) return PackageMetadataAnalysis(emptyList(), emptyList(), emptyList(),
            "[PACKAGE METADATA]\nPackageManager did not return package metadata.")
        val components = mutableListOf<String>()
        val permissions = mutableListOf<String>()
        val signing = mutableListOf<String>()
        val app = info.applicationInfo

        fun addComponent(kind: String, name: String?, enabled: Boolean, exported: Boolean, process: String?, permission: String?) {
            if (name == null) return
            components.add("$kind | $name | enabled=$enabled | exported=$exported | process=$process | permission=$permission")
        }
        info.activities?.forEach { addComponent("ACTIVITY", it.name, it.enabled, it.exported, it.processName, it.permission) }
        info.services?.forEach { addComponent("SERVICE", it.name, it.enabled, it.exported, it.processName, it.permission) }
        info.receivers?.forEach { addComponent("RECEIVER", it.name, it.enabled, it.exported, it.processName, it.permission) }
        info.providers?.forEach { addComponent("PROVIDER", it.name, it.enabled, it.exported, it.processName, it.readPermission ?: it.writePermission) }

        val requested = info.requestedPermissions ?: emptyArray()
        requested.forEachIndexed { index, permission ->
            val flags = info.requestedPermissionsFlags?.getOrNull(index) ?: 0
            val granted = (flags and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            permissions.add("$permission | granted=$granted")
        }
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        signatures?.forEachIndexed { index, signature -> signing.add("Signer " + (index + 1) + " SHA-256=" + sha256(signature.toByteArray())) }
        if (signing.isEmpty()) signing.add("Signing certificate fingerprints unavailable through PackageManager.")

        val splitPaths = app?.splitSourceDirs?.toList().orEmpty()
        val metaKeys = try { app?.metaData?.keySet()?.sorted().orEmpty() } catch (_: Exception) { emptyList() }
        val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val report = buildString {
            appendLine("[ANDROID PACKAGE METADATA — VERIFIED PACKAGE MANAGER OBSERVATIONS]")
            appendLine("Package: " + info.packageName)
            appendLine("Version name: " + (info.versionName ?: "unknown"))
            appendLine("Version code: " + versionCode)
            appendLine("First install time (epoch ms): " + info.firstInstallTime)
            appendLine("Last update time (epoch ms): " + info.lastUpdateTime)
            appendLine("Application enabled: " + app?.enabled)
            appendLine("System app flag: " + app?.let { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 })
            appendLine("Debuggable flag: " + app?.let { (it.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 })
            appendLine("Allow backup flag: " + app?.let { (it.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0 })
            appendLine("Target SDK: " + app?.targetSdkVersion)
            appendLine("Min SDK: " + if (Build.VERSION.SDK_INT >= 24) app?.minSdkVersion else "not exposed on this Android version")
            appendLine("Native library directory: " + (app?.nativeLibraryDir ?: "not exposed"))
            appendLine("Base APK path: " + (app?.sourceDir ?: "not exposed"))
            appendLine("Split APK paths: " + if (splitPaths.isEmpty()) "none reported" else splitPaths.joinToString("\n"))
            appendLine("Manifest metadata keys (values intentionally omitted): " + if (metaKeys.isEmpty()) "none reported" else metaKeys.joinToString(", "))
            appendLine()
            appendLine("COMPONENTS (" + components.size + ")")
            if (components.isEmpty()) appendLine("No components exposed; query flags or platform restrictions may limit visibility.")
            components.forEach { appendLine(it) }
            appendLine()
            appendLine("REQUESTED PERMISSIONS AND CURRENT GRANT FLAGS (" + permissions.size + ")")
            if (permissions.isEmpty()) appendLine("No requested permissions returned.")
            permissions.forEach { appendLine(it) }
            appendLine()
            appendLine("SIGNING CERTIFICATE FINGERPRINTS")
            signing.forEach { appendLine(it) }
            appendLine()
            appendLine("LIMITS: PackageManager metadata is not a raw binary AndroidManifest.xml decode. Exported/enabled flags describe declared package state; they do not prove a component is reachable or used. Signature hashes identify signing certificates and do not establish publisher identity without an independently trusted comparison.")
        }
        return PackageMetadataAnalysis(components, permissions, signing, report)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
