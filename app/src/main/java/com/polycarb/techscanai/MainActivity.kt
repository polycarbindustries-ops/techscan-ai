package com.polycarb.techscanai

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

private const val MAX_ARCHIVE_BYTES = 20 * 1024 * 1024
private const val MAX_ENTRY_BYTES = 512 * 1024
private const val MAX_ARCHIVE_TEXT_BYTES = 15 * 1024 * 1024
private const val MAX_SOURCE_FILES = 300

private fun readBounded(input: InputStream, limit: Int): Pair<ByteArray, Boolean> {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var truncated = false
    while (true) {
        val remaining = limit - output.size()
        val count = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
        if (count < 0) break
        if (count > remaining) {
            if (remaining > 0) output.write(buffer, 0, remaining)
            truncated = true
            break
        }
        output.write(buffer, 0, count)
    }
    return output.toByteArray() to truncated
}

data class InstalledApp(val label: String, val packageName: String, val version: String, val apkPath: String, val permissions: List<String>)

class MainActivity : ComponentActivity() {
    private var exportText by mutableStateOf("")
    private val createDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(exportText) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { TechScanScreen(onExport = { text ->
            exportText = text
            createDocument.launch("TechScanAI-report.txt")
        }) } }
    }
}

@Composable
fun TechScanScreen(onExport: (String) -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<InstalledApp?>(null) }
    var report by remember { mutableStateOf("") }
    var sourceReport by remember { mutableStateOf("") }
    var sourceStatus by remember { mutableStateOf("Import your own or authorized source-code project ZIP to learn how it works.") }
    var notes by remember { mutableStateOf("") }
    var observations by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Tap Refresh to discover installed third-party apps.") }

    val sourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            sourceStatus = "No source file selected."
        } else {
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open selected file")
                val (raw, tooLarge) = input.use { readBounded(it, MAX_ARCHIVE_BYTES) }
                if (tooLarge) throw IllegalArgumentException("Input exceeds the 20 MB compressed/file limit.")
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "selected-source"
                val sourceFiles = mutableListOf<SourceInput>()
                var skipped = 0
                if (raw.size >= 2 && raw[0] == 0x50.toByte() && raw[1] == 0x4b.toByte()) {
                    var totalTextBytes = 0
                    ZipInputStream(ByteArrayInputStream(raw)).use { zip ->
                        var entryCount = 0
                        while (entryCount < MAX_SOURCE_FILES) {
                            val entry = zip.nextEntry ?: break
                            entryCount++
                            val path = entry.name
                            val safePath = !entry.isDirectory && !path.startsWith("/") &&
                                !path.split('/').any { it == ".." }
                            val (bytes, truncated) = readBounded(zip, MAX_ENTRY_BYTES)
                            totalTextBytes += bytes.size
                            if (truncated || totalTextBytes > MAX_ARCHIVE_TEXT_BYTES) {
                                skipped++
                                break
                            }
                            if (safePath && SourceCodeAnalyzer.isSupportedPath(path)) {
                                val ignored = path.split('/').any {
                                    it in setOf("node_modules", "vendor", "build", "dist", ".git", ".gradle", "target")
                                }
                                if (!ignored) {
                                    sourceFiles.add(SourceInput(path, String(bytes, Charsets.UTF_8)))
                                } else skipped++
                            } else skipped++
                            zip.closeEntry()
                        }
                    }
                } else {
                    if (!SourceCodeAnalyzer.isSupportedPath(name)) {
                        throw IllegalArgumentException("Unsupported source-file extension. Choose a project ZIP or supported text source file.")
                    }
                    sourceFiles.add(SourceInput(name, String(raw, Charsets.UTF_8)))
                }
                sourceReport = SourceCodeAnalyzer.buildReport(sourceFiles, skipped, name)
                sourceStatus = "Source analysis complete: ${sourceFiles.size} text files inspected. Report is ready to export."
            } catch (e: Exception) {
                sourceReport = ""
                sourceStatus = "Source analysis could not complete: ${e.message ?: "unknown error"}"
            }
        }
    }

    fun refresh() {
        apps = try {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).mapNotNull { p ->
                val ai = p.applicationInfo ?: return@mapNotNull null
                val pkg = p.packageName
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val googleOwned = pkg.startsWith("com.google.") || pkg.startsWith("com.android.") ||
                    pkg.startsWith("com.android.providers.") || pkg.startsWith("com.google.android.")
                if (system || googleOwned) return@mapNotNull null
                InstalledApp(
                    pm.getApplicationLabel(ai).toString(), pkg,
                    p.versionName ?: "unknown", ai.sourceDir ?: "",
                    p.requestedPermissions?.toList() ?: emptyList()
                )
            }.sortedBy { it.label.lowercase() }
        } catch (e: Exception) { status = "App discovery failed: ${e.message}"; emptyList() }
        status = "Found ${apps.size} eligible third-party apps. System/Google-owned apps are filtered."
    }

    fun scan(app: InstalledApp) {
        val p = try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        } catch (_: Exception) { null }
        val entries = mutableListOf<String>()
        val fingerprints = mutableListOf<String>()
        try {
            if (app.apkPath.isNotBlank()) ZipFile(app.apkPath).use { zip ->
                val e = zip.entries()
                while (e.hasMoreElements()) {
                    val name = e.nextElement().name
                    if (name.startsWith("assets/") || name.startsWith("res/") ||
                        name.endsWith(".so") || name.endsWith(".dex") ||
                        name.endsWith(".png") || name.endsWith(".webp") ||
                        name.endsWith(".jpg") || name.endsWith(".ogg") ||
                        name.endsWith(".mp3") || name.endsWith(".ttf") ||
                        name.endsWith(".otf")) entries.add(name)
                    val lower = name.lowercase()
                    when {
                        "unity" in lower -> fingerprints.add("Unity indicator: $name")
                        "godot" in lower -> fingerprints.add("Godot indicator: $name")
                        "unreal" in lower || "ue4" in lower -> fingerprints.add("Unreal indicator: $name")
                        "cocos" in lower -> fingerprints.add("Cocos indicator: $name")
                        "libflutter" in lower -> fingerprints.add("Flutter indicator: $name")
                        "photon" in lower -> fingerprints.add("Photon SDK indicator: $name")
                        "firebase" in lower -> fingerprints.add("Firebase indicator: $name")
                        "admob" in lower || "play-services-ads" in lower -> fingerprints.add("Ads SDK indicator: $name")
                    }
                }
            }
        } catch (e: Exception) { entries.add("APK inventory unavailable: ${e.message}") }

        val permissions = p?.requestedPermissions?.joinToString("\n") { "• $it" } ?: "Not accessible"
        val assetLines = entries.distinct().take(1200).joinToString("\n").ifBlank { "No accessible asset entries found." }
        val engineLines = fingerprints.distinct().joinToString("\n").ifBlank { "No known engine/SDK filename indicators found. This does not prove absence." }
        report = """
TECHSCAN AI — TECHNICAL EVIDENCE REPORT
Finding labels: Verified = directly observed; Probable = heuristic indicator; Unknown = not established.

[APP IDENTITY — VERIFIED]
Name: ${app.label}
Package: ${app.packageName}
Version: ${app.version}
Installed APK path: ${app.apkPath}

[REQUESTED PERMISSIONS — VERIFIED]
$permissions

[ENGINE / SDK FINGERPRINTS — PROBABLE]
$engineLines

[APK CONTENT INVENTORY — VERIFIED FILENAMES]
$assetLines

[CODE EVIDENCE — LIMITATION]
DEX/native library filenames may be listed above. This scan does not recover original source code or proprietary algorithms.

[MANUAL OBSERVATIONS]
$observations

[USER NOTES]
$notes

[UNKNOWN / NOT COLLECTED]
Runtime behavior, private app data, server-side logic, complete source, exact game rules, performance metrics, and full UI navigation require authorized source material or manual evidence.
""".trimIndent()
        status = "Scan completed for ${app.label}. Findings are ready to export."
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("TechScan AI", style = MaterialTheme.typography.headlineMedium)
        Text("Offline-first technical evidence collector")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { refresh() }) { Text("Refresh apps") }
            OutlinedButton(onClick = { selected = null; report = ""; status = "Select an app to scan." }) { Text("Home") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { sourcePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Import source ZIP / code file")
        }
        Text(sourceStatus, style = MaterialTheme.typography.bodySmall)
        if (sourceReport.isNotBlank()) {
            OutlinedButton(onClick = { onExport(sourceReport) }, modifier = Modifier.fillMaxWidth()) {
                Text("Export source analysis report (.txt)")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(status, style = MaterialTheme.typography.bodySmall)
        if (selected == null) {
            OutlinedTextField(query, { query = it }, label = { Text("Search installed apps") }, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f)) {
                items(apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }) { app ->
                    Column(Modifier.fillMaxWidth().clickable { selected = app }.padding(vertical = 10.dp)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                    }
                }
            }
        } else {
            Text("Selected: ${selected!!.label}", style = MaterialTheme.typography.titleLarge)
            Text(selected!!.packageName, style = MaterialTheme.typography.bodySmall)
            Button(onClick = { scan(selected!!) }, modifier = Modifier.fillMaxWidth()) { Text("Scan technical evidence") }
            OutlinedTextField(observations, { observations = it }, label = { Text("Gameplay / screen observations") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            OutlinedTextField(notes, { notes = it }, label = { Text("Personal notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            if (report.isNotBlank()) {
                Button(onClick = { onExport(report) }, modifier = Modifier.fillMaxWidth()) { Text("Export report (.txt)") }
                Text("Report generated. Export includes metadata, permissions, APK entry inventory, heuristic fingerprints, notes and limitations.")
            }
            TextButton(onClick = { selected = null }) { Text("Choose another app") }
        }
    }
}
