package com.polycarb.techscanai

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


private fun formatCount(value: Int): String =
    java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(value)

private const val MAX_SOURCE_INPUT_BYTES = 20 * 1024 * 1024
private const val MAX_SOURCE_ENTRY_BYTES = 512 * 1024
private const val MAX_SOURCE_TOTAL_BYTES = 15 * 1024 * 1024
private const val MAX_SOURCE_FILES = 300

private fun readSourceBounded(input: InputStream, limit: Int): Pair<ByteArray, Boolean> {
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

data class InstalledApp(val label: String, val packageName: String, val version: String, val apkPath: String, val permissions: List<String>, val splitApkPaths: List<String> = emptyList(), val importValidationNote: String = "")

class MainActivity : ComponentActivity() {
    private var exportText by mutableStateOf("")
    private var exportZipBytes by mutableStateOf<ByteArray?>(null)
    private var exportAssetZipBytes by mutableStateOf<ByteArray?>(null)
    private val zipDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val bytes = exportZipBytes
        if (uri != null && bytes != null) contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        exportZipBytes = null
    }
    private val assetZipDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val bytes = exportAssetZipBytes
        if (uri != null && bytes != null) contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        exportAssetZipBytes = null
    }
    private val jsonDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(exportText) } }
    private val csvDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if (uri != null) contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(exportText) } }
    private val createDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(exportText) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { TechScanScreen(onExport = { kind, text ->
            exportText = text
            when (kind) {
                "json" -> jsonDocument.launch("TechScanAI-evidence.json")
                "csv" -> csvDocument.launch("TechScanAI-evidence.csv")
                "prompt" -> createDocument.launch("TechScanAI-ChatGPT-Prompt.txt")
                "research" -> createDocument.launch("TechScanAI-Deep-Research-Prompt.txt")
                "architecture" -> createDocument.launch("TechScanAI-Source-Architecture-Map.txt")
                "research_analysis" -> createDocument.launch("TechScanAI-Research-Gap-Analysis.txt")
                "cleanroom" -> createDocument.launch("TechScanAI-Clean-Room-Brief.txt")
                "cleanroom_ai" -> createDocument.launch("TechScanAI-Clean-Room-AI-Prompt.txt")
                "research_pack_audit" -> createDocument.launch("TechScanAI-Research-Pack-Integrity-Audit.txt")
                "dossier" -> createDocument.launch("TechScanAI-Single-File-Reconstruction-Dossier.txt")
                else -> createDocument.launch("TechScanAI-report.txt")
            }
        }, onExportZip = { bytes ->
            exportZipBytes = bytes
            zipDocument.launch("TechScanAI-evidence-bundle.zip")
        }, onExportAssetZip = { bytes ->
            exportAssetZipBytes = bytes
            assetZipDocument.launch("TechScanAI-asset-stock.zip")
        }) } }
    }
}

@Composable
fun TechScanScreen(onExport: (String, String) -> Unit, onExportZip: (ByteArray) -> Unit, onExportAssetZip: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<InstalledApp?>(null) }
    var report by remember { mutableStateOf("") }
    var evidenceSummary by remember { mutableStateOf("") }
    var jsonReport by remember { mutableStateOf("") }
    var csvReport by remember { mutableStateOf("") }
    var masterPrompt by remember { mutableStateOf("") }
    var chatGptDossier by remember { mutableStateOf("") }
    var dossierStatus by remember { mutableStateOf("Single-file dossier is generated after a successful scan.") }
    var deepResearchPrompt by remember { mutableStateOf("") }
    var assetCollection by remember { mutableStateOf<VisualAssetCollection?>(null) }
    var assetStatus by remember { mutableStateOf("No assets collected yet.") }
    var assetCollecting by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var observations by remember { mutableStateOf("") }
    var mechanicsNotes by remember { mutableStateOf("") }
    var progressionNotes by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Select an app to scan.") }
    var appListStatus by remember { mutableStateOf("Tap Refresh to discover installed third-party apps.") }
    var apkImportBusy by remember { mutableStateOf(false) }
    var apkImportStatus by remember { mutableStateOf("You can import an authorized standalone APK directly, even if it is not installed.") }
    var sourceReport by remember { mutableStateOf("") }
    var sourceArchitectureReport by remember { mutableStateOf("") }
    var cleanRoomBrief by remember { mutableStateOf("") }
    var researchAnalysisReport by remember { mutableStateOf("") }
    var sourceStatus by remember { mutableStateOf("Only import code you own or have permission to inspect.") }
    var externalToolImport by remember { mutableStateOf(ExternalToolReportAnalyzer.importFiles(emptyList(), java.time.Instant.now().toString())) }
    var externalImportBusy by remember { mutableStateOf(false) }
    var externalImportStatus by remember { mutableStateOf("Optional: import reports from JADX, Apktool, MobSF, Ghidra, IDA, Frida or Objection.") }
    var authorizedServerEvidence by remember { mutableStateOf(AuthorizedServerEvidenceAnalyzer.import(emptyList(), null, java.time.Instant.now().toString(), false)) }
    var latestServerIntelligence by remember { mutableStateOf<ServerIntelligenceResult?>(null) }
    var authorizedServerImportBusy by remember { mutableStateOf(false) }
    var authorizedServerAuthorizationConfirmed by remember { mutableStateOf(false) }
    var authorizedServerImportStatus by remember { mutableStateOf("Optional: import DNS, TLS, OpenAPI or server logs only for systems you own or are authorized to assess.") }
    var publicEvidenceUrl by remember { mutableStateOf("") }
    var publicEvidenceConsent by remember { mutableStateOf(false) }
    var publicEvidenceBusy by remember { mutableStateOf(false) }
    var publicEvidenceStatus by remember { mutableStateOf("Optional online mode: fetch a public documentation page you selected. No private endpoint scanning.") }
    var inspectionStatus by remember { mutableStateOf("Launch the app to inspect visible screens, then return here to record observations.") }
    var captureStatus by remember { mutableStateOf("Screen capture is optional and requires Android system consent.") }
    var screenshotEvidence by remember { mutableStateOf<ScreenshotEvidence?>(null) }
    var screenshotEvidenceList by remember { mutableStateOf<List<ScreenshotEvidence>>(emptyList()) }
    var screenshotBatchStatus by remember { mutableStateOf("No additional screenshots imported.") }
    var screenshotStatus by remember { mutableStateOf("No screenshot attached. Import only a screenshot you've reviewed and intend to share.") }
    var videoFrameStatus by remember { mutableStateOf("No video frames imported. Select a video you are authorized to inspect.") }
    var researchPackAuditReport by remember { mutableStateOf("Bundle integrity not checked yet.") }
    var showAdvancedExports by remember { mutableStateOf(false) }
    var pendingProjectionCode by remember { mutableIntStateOf(0) }
    var pendingProjectionData by remember { mutableStateOf<Intent?>(null) }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                apkImportBusy = true
                apkImportStatus = "Copying and validating selected APK set locally..."
                try {
                    val imported = withContext(Dispatchers.IO) {
                        val copiedFiles = mutableListOf<java.io.File>()
                        try {
                            var totalBytes = 0L
                            val archives = uris.mapIndexed { index: Int, uri: android.net.Uri ->
                                val file = java.io.File(context.cacheDir, "techscan-import-${System.currentTimeMillis()}-${index}.apk")
                                copiedFiles += file
                                val input = context.contentResolver.openInputStream(uri)
                                    ?: throw IllegalStateException("Unable to open one of the selected APK files.")
                                input.use { source ->
                                    java.io.FileOutputStream(file).use { output ->
                                        val buffer = ByteArray(64 * 1024)
                                        while (true) {
                                            val count = source.read(buffer)
                                            if (count < 0) break
                                            totalBytes += count
                                            if (totalBytes > 250L * 1024L * 1024L) {
                                                throw IllegalArgumentException("Selected APK set exceeds the 250 MB total import limit.")
                                            }
                                            output.write(buffer, 0, count)
                                        }
                                    }
                                }
                                if (file.length() < 1L) throw IllegalArgumentException("One selected APK is empty.")
                                val archiveFlags = PackageManager.GET_PERMISSIONS or
                                    if (android.os.Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
                                    else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
                                @Suppress("DEPRECATION")
                                val archive = pm.getPackageArchiveInfo(file.absolutePath, archiveFlags)
                                    ?: throw IllegalArgumentException("One selected file is not a readable APK.")
                                file to archive
                            }
                            val parts = archives.map { (file, archive) ->
                                val signerBytes = if (android.os.Build.VERSION.SDK_INT >= 28) {
                                    archive.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
                                } else {
                                    @Suppress("DEPRECATION")
                                    archive.signatures?.map { it.toByteArray() }.orEmpty()
                                }
                                ApkSetPart(
                                    filePath = file.absolutePath,
                                    packageName = archive.packageName,
                                    versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong(),
                                    splitName = archive.applicationInfo?.splitNames?.singleOrNull(),
                                    isBase = archive.applicationInfo?.splitNames?.singleOrNull().isNullOrBlank(),
                                    signerSha256 = signerBytes.map { bytes -> java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } }.toSet()
                                )
                            }
                            val validation = ApkSetIntegrityValidator.validate(parts)
                            if (!validation.valid) throw IllegalArgumentException(validation.error)
                            val base = archives.single { (file, _) -> file.absolutePath == validation.baseFilePath }
                            val baseFile = base.first
                            val baseArchive = base.second
                            val packageName = baseArchive.packageName ?: throw IllegalArgumentException("APK package identifier is missing.")
                            val baseInfo = baseArchive.applicationInfo
                                ?: throw IllegalArgumentException("Base APK application metadata is missing.")
                            baseInfo.sourceDir = baseFile.absolutePath
                            baseInfo.publicSourceDir = baseFile.absolutePath
                            val label = try { pm.getApplicationLabel(baseInfo).toString() }
                                catch (_: Exception) { packageName }
                            val splitFiles = archives.filter { it.first != baseFile }.map { it.first.absolutePath }
                            InstalledApp(
                                label = label.ifBlank { packageName },
                                packageName = packageName,
                                version = baseArchive.versionName ?: "unknown",
                                apkPath = baseFile.absolutePath,
                                permissions = baseArchive.requestedPermissions?.toList() ?: emptyList(),
                                splitApkPaths = splitFiles,
                                importValidationNote = when (validation.signerStatus) {
                                    "MATCHED" -> "Signer certificate fingerprints matched across all selected APKs."
                                    "UNAVAILABLE" -> "Signer certificate fingerprints were unavailable; package/version/split structure was checked."
                                    else -> "Signer evidence was incomplete; package/version/split structure was checked."
                                }
                            )
                        } catch (error: Exception) {
                            copiedFiles.forEach { it.delete() }
                            throw error
                        }
                    }
                    apps = (listOf(imported) + apps.filterNot { it.packageName == imported.packageName && it.version == imported.version })
                    selected = imported
                    query = ""
                    apkImportStatus = "Imported ${imported.label} v${imported.version} with ${imported.splitApkPaths.size} split APK(s). ${imported.importValidationNote} All files are stored locally; tap Scan to create the evidence dossier."
                    appListStatus = "Imported APK set selected: ${imported.packageName}."
                    status = "Ready to scan imported APK set: ${imported.label}."
                } catch (error: Exception) {
                    apkImportStatus = "APK import failed: ${error.message ?: error.javaClass.simpleName}"
                } finally {
                    apkImportBusy = false
                }
            }
        }
    }

    val captureDestination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val data = pendingProjectionData
        if (uri == null || data == null || pendingProjectionCode == 0) {
            captureStatus = "Capture cancelled; no screenshot saved."
        } else {
            try {
                val serviceIntent = Intent(context, ScreenCaptureService::class.java)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, pendingProjectionCode)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
                    .putExtra(ScreenCaptureService.EXTRA_OUTPUT_URI, uri)
                if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(serviceIntent)
                else context.startService(serviceIntent)
                captureStatus = "Capture started. Switch to the target app now; one frame is captured after 8 seconds. Review the PNG before sharing."
            } catch (e: Exception) {
                captureStatus = "Could not start capture: " + e.javaClass.simpleName
            } finally {
                pendingProjectionData = null
                pendingProjectionCode = 0
            }
        }
    }
    val captureConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            pendingProjectionCode = result.resultCode
            pendingProjectionData = result.data
            captureDestination.launch("TechScan-screen-capture.png")
        } else {
            captureStatus = "Android screen-capture consent was declined."
        }
    }

    val sourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            sourceStatus = "No source file selected."
        } else {
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open selected file")
                val (raw, tooLarge) = input.use { readSourceBounded(it, MAX_SOURCE_INPUT_BYTES) }
                if (tooLarge) throw IllegalArgumentException("Input exceeds the 20 MB limit.")
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "selected-source"
                val sourceFiles = mutableListOf<SourceInput>()
                var skipped = 0
                if (raw.size >= 2 && raw[0] == 0x50.toByte() && raw[1] == 0x4b.toByte()) {
                    var totalBytes = 0
                    ZipInputStream(ByteArrayInputStream(raw)).use { zip ->
                        var count = 0
                        while (count < MAX_SOURCE_FILES) {
                            val entry = zip.nextEntry ?: break
                            count++
                            val path = entry.name
                            val safe = !entry.isDirectory && !path.startsWith("/") &&
                                !path.split('/').any { it == ".." }
                            val (bytes, truncated) = readSourceBounded(zip, MAX_SOURCE_ENTRY_BYTES)
                            totalBytes += bytes.size
                            if (truncated || totalBytes > MAX_SOURCE_TOTAL_BYTES) {
                                skipped++
                                break
                            }
                            val ignored = path.split('/').any {
                                it in setOf("node_modules", "vendor", "build", "dist", ".git", ".gradle", "target")
                            }
                            if (safe && !ignored && SourceCodeAnalyzer.isSupportedPath(path)) {
                                sourceFiles.add(SourceInput(path, String(bytes, Charsets.UTF_8)))
                            } else skipped++
                            zip.closeEntry()
                        }
                    }
                } else {
                    if (!SourceCodeAnalyzer.isSupportedPath(name)) {
                        throw IllegalArgumentException("Unsupported extension. Select a supported text source file or project ZIP.")
                    }
                    sourceFiles.add(SourceInput(name, String(raw, Charsets.UTF_8)))
                }
                sourceReport = SourceCodeAnalyzer.buildReport(sourceFiles, skipped, name)
                sourceArchitectureReport = SourceArchitectureMap.buildReport(sourceFiles, name)
                cleanRoomBrief = CleanRoomEvidenceBrief.buildReport(sourceFiles, skipped, name)
                sourceStatus = "Source analysis complete: ${sourceFiles.size} files inspected. Architecture map and source-free clean-room brief are ready."
            } catch (e: Exception) {
                sourceReport = ""
                sourceArchitectureReport = ""
                cleanRoomBrief = ""
                sourceStatus = "Source analysis failed: ${e.message ?: "unknown error"}"
            }
        }
    }

    val externalReportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) {
            externalImportStatus = "External report import cancelled."
        } else {
            externalImportBusy = true
            externalImportStatus = "Reading selected external reports safely..."
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val inputs = mutableListOf<ExternalToolInput>()
                        var total = 0
                        uris.take(ExternalToolReportAnalyzer.MAX_FILES).forEach { uri ->
                            val stream = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("A selected report could not be opened.")
                            val (bytes, truncated) = stream.use {
                                readSourceBounded(it, ExternalToolReportAnalyzer.MAX_FILE_BYTES)
                            }
                            val overBudget = total + bytes.size > ExternalToolReportAnalyzer.MAX_TOTAL_BYTES
                            if (!overBudget) total += bytes.size
                            inputs += ExternalToolInput(
                                uri.lastPathSegment?.substringAfterLast('/') ?: "external-report",
                                context.contentResolver.getType(uri) ?: "application/octet-stream",
                                bytes,
                                truncated || overBudget
                            )
                        }
                        ExternalToolReportAnalyzer.importFiles(inputs, java.time.Instant.now().toString())
                    }
                    externalToolImport = result
                    externalImportStatus = "Imported ${result.records.size} report record(s); ${result.skipped} skipped or limited. External claims remain UNVERIFIED."
                } catch (e: Exception) {
                    externalImportStatus = "External report import failed: ${e.javaClass.simpleName}"
                } finally {
                    externalImportBusy = false
                }
            }
        }
    }

    val authorizedServerEvidencePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) {
            authorizedServerImportStatus = "Server evidence import cancelled."
        } else {
            authorizedServerImportBusy = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val inputs = mutableListOf<AuthorizedServerEvidenceInput>()
                        var total = 0
                        uris.take(AuthorizedServerEvidenceAnalyzer.MAX_FILES).forEach { uri ->
                            val stream = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("A selected server evidence file could not be opened.")
                            val (bytes, truncated) = stream.use {
                                readSourceBounded(it, AuthorizedServerEvidenceAnalyzer.MAX_FILE_BYTES)
                            }
                            val overBudget = total + bytes.size > AuthorizedServerEvidenceAnalyzer.MAX_TOTAL_BYTES
                            if (!overBudget) total += bytes.size
                            inputs += AuthorizedServerEvidenceInput(
                                uri.lastPathSegment?.substringAfterLast('/') ?: "server-evidence",
                                context.contentResolver.getType(uri) ?: "application/octet-stream",
                                bytes,
                                truncated || overBudget
                            )
                        }
                        val apkServerEvidence = latestServerIntelligence
                        AuthorizedServerEvidenceAnalyzer.import(
                            inputs, apkServerEvidence, java.time.Instant.now().toString(),
                            authorizedServerAuthorizationConfirmed
                        )
                    }
                    authorizedServerEvidence = result
                    authorizedServerImportStatus = "Imported ${result.acceptedRecords} file(s); ${result.skippedRecords} skipped/limited. Claims remain unverified."
                } catch (e: Exception) {
                    authorizedServerImportStatus = "Server evidence import failed: ${e.javaClass.simpleName}"
                } finally {
                    authorizedServerImportBusy = false
                }
            }
        }
    }

    val screenshotPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            screenshotStatus = "Screenshot import cancelled."
        } else scope.launch {
            try {
                screenshotStatus = "Importing screenshot and running on-device OCR..."
                val (mime, safeName, bytes) = withContext(Dispatchers.IO) {
                    val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    if (mimeType !in setOf("image/png", "image/jpeg", "image/webp")) throw IllegalArgumentException("Choose a PNG, JPEG or WebP screenshot.")
                    val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot open selected image.")
                    val output = ByteArrayOutputStream()
                    input.use { stream ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            if (output.size() + count > 12 * 1024 * 1024) throw IllegalArgumentException("Screenshot exceeds the 12 MB limit.")
                            output.write(buffer, 0, count)
                        }
                    }
                    val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "screen-capture"
                    Triple(mimeType, rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "screen-capture" }, output.toByteArray())
                }
                val ocr = ScreenshotOcrAnalyzer.analyze(bytes)
                screenshotEvidence = ScreenshotEvidence(safeName, mime, bytes, EvidenceBundleExporter.sha256(bytes), java.time.Instant.now().toString(), ocr.text, ocr.status, ocr.lineCount)
                screenshotStatus = "Screenshot attached: $safeName | OCR: ${ocr.status} | ${ocr.lineCount} lines. Review extracted text before exporting."
            } catch (e: Exception) {
                screenshotEvidence = null
                screenshotStatus = "Screenshot import failed: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    val screenshotBatchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) screenshotBatchStatus = "Multi-screenshot import cancelled."
        else scope.launch {
            screenshotBatchStatus = "Reading selected screenshots within local size limits..."
            val imported = mutableListOf<ScreenshotEvidence>()
            var totalBytes = 0
            var skipped = 0
            withContext(Dispatchers.IO) {
                uris.take(VisualWorkflowEvidenceAnalyzer.MAX_SCREENSHOTS).forEach { uri ->
                    try {
                        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        if (mime !in setOf("image/png", "image/jpeg", "image/webp")) skipped++
                        else {
                            val stream = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot open selected image")
                            val (bytes, truncated) = stream.use { readSourceBounded(it, 12 * 1024 * 1024) }
                            if (truncated || bytes.isEmpty() || totalBytes + bytes.size > 30 * 1024 * 1024) skipped++
                            else {
                                totalBytes += bytes.size
                                val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "screen"
                                val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "screen" }
                                imported += ScreenshotEvidence(safeName, mime, bytes, EvidenceBundleExporter.sha256(bytes), java.time.Instant.now().toString())
                            }
                        }
                    } catch (_: Exception) { skipped++ }
                }
            }
            val ocrImported = imported.map { shot ->
                val ocr = ScreenshotOcrAnalyzer.analyze(shot.bytes)
                shot.copy(ocrText = ocr.text, ocrStatus = ocr.status, ocrLineCount = ocr.lineCount)
            }
            var retainedBytes = 0
            val combined = (screenshotEvidenceList + ocrImported).distinctBy { it.sha256 }.take(VisualWorkflowEvidenceAnalyzer.MAX_SCREENSHOTS)
            screenshotEvidenceList = combined.filter { shot ->
                if (retainedBytes + shot.bytes.size > 30 * 1024 * 1024) false
                else { retainedBytes += shot.bytes.size; true }
            }
            screenshotBatchStatus = "Added ${imported.size} screenshot(s); total ${screenshotEvidenceList.size}; skipped/limited ${skipped}. OCR runs on-device; extracted text is available for review."
        }
    }

    val videoFramePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) videoFrameStatus = "Video import cancelled."
        else scope.launch {
            videoFrameStatus = "Checking video limits and extracting a small local frame sample..."
            try {
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                if (!mime.startsWith("video/")) throw IllegalArgumentException("Choose a supported video file.")
                val extracted = withContext(Dispatchers.IO) { VideoFrameEvidenceAnalyzer.extract(context, uri) }
                if (extracted.status != "FRAMES_EXTRACTED") {
                    videoFrameStatus = "${extracted.status}: ${extracted.detail}"
                } else {
                    val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "selected-video"
                    val safeVideoName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).ifBlank { "selected-video" }
                    val imported = extracted.frames.map { frame ->
                        val ocr = ScreenshotOcrAnalyzer.analyze(frame.bytes)
                        val fileName = "video_${safeVideoName}_at_${frame.timestampMs}ms.jpg"
                        ScreenshotEvidence(
                            fileName, "image/jpeg", frame.bytes, EvidenceBundleExporter.sha256(frame.bytes),
                            java.time.Instant.now().toString(), ocr.text, ocr.status, ocr.lineCount,
                            sourceType = "VIDEO_FRAME", sourceVideoName = safeVideoName, frameTimestampMs = frame.timestampMs
                        )
                    }
                    var retainedBytes = screenshotEvidence?.bytes?.size ?: 0
                    screenshotEvidenceList = (screenshotEvidenceList + imported)
                        .distinctBy { it.sha256 }
                        .take((VisualWorkflowEvidenceAnalyzer.MAX_SCREENSHOTS - if (screenshotEvidence != null) 1 else 0).coerceAtLeast(0))
                        .filter { shot ->
                            if (retainedBytes + shot.bytes.size > 30 * 1024 * 1024) false
                            else { retainedBytes += shot.bytes.size; true }
                        }
                    videoFrameStatus = "${extracted.detail} Added ${imported.size} frame record(s); retained screenshot/frame records: ${screenshotEvidenceList.size}. OCR is local; review extracted text before export."
                }
            } catch (e: Exception) {
                videoFrameStatus = "Video import failed: ${e.message ?: e.javaClass.simpleName}"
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
                    p.requestedPermissions?.toList() ?: emptyList(), ai.splitSourceDirs?.toList() ?: emptyList()
                )
            }.sortedBy { it.label.lowercase() }
        } catch (e: Exception) { appListStatus = "App discovery failed: ${e.message}"; emptyList() }
        if (apps.isNotEmpty()) appListStatus = "${formatCount(apps.size)} eligible third-party apps found (system and Google apps excluded)."
        else if (appListStatus.startsWith("App discovery failed:").not()) appListStatus = "No eligible third-party apps found (system and Google apps excluded)."
    }

    fun scan(app: InstalledApp) {
        val authorization = CentralAuditAuthority.resolveAndVerify(app.packageName, app.version)
            .getOrElse { error ->
                status = "Audit blocked by central owner authority: ${error.message ?: "authorization unavailable"}"
                return
            }
        if (!authorization.allows(AuditScope.STATIC_APK_ANALYSIS, app.packageName, app.version)) {
            status = "Audit blocked: selected target is outside the recorded authorization scope."
            return
        }
        status = "Owner authority accepted for ${app.packageName} v${app.version}; local static audit starting."
        val packageFlags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val p = try {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(app.apkPath, packageFlags)
                ?: pm.getPackageInfo(app.packageName, packageFlags)
        } catch (_: Exception) {
            try {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(app.packageName, packageFlags)
            } catch (_: Exception) { null }
        }
        val entries = mutableListOf<String>()
        val fingerprints = mutableListOf<String>()
        val architecture = mutableListOf<String>()
        var inventorySkipped = 0
        var inventoryTruncated = 0
        var inventoryContainers = 0
        val inventoryLimitPerContainer = 10_000
        val apkContainers = listOf("base" to app.apkPath) + app.splitApkPaths.mapIndexed { index, path -> "split-${index + 1}" to path }
        apkContainers.forEach { (role, apkPath) ->
            if (apkPath.isBlank()) { inventorySkipped++; return@forEach }
            try {
                ZipFile(apkPath).use { zip ->
                    inventoryContainers++
                    val e = zip.entries()
                    var inspected = 0
                    while (e.hasMoreElements() && inspected < inventoryLimitPerContainer) {
                        val name = e.nextElement().name
                        inspected++
                        val located = "$role:$name"
                        if (name.startsWith("assets/") || name.startsWith("res/") ||
                            name.endsWith(".so") || name.endsWith(".dex") ||
                            name.endsWith(".png") || name.endsWith(".webp") ||
                            name.endsWith(".jpg") || name.endsWith(".ogg") ||
                            name.endsWith(".mp3") || name.endsWith(".ttf") ||
                            name.endsWith(".otf")) entries.add(located)
                        val lower = name.lowercase()
                        when {
                            "assets/capacitor.config.json" in lower -> architecture.add("$role: Capacitor config: $name")
                            "capacitor.plugins.json" in lower -> architecture.add("$role: Capacitor plugin registry: $name")
                            "cordova.js" in lower || "cordova_plugins.js" in lower -> architecture.add("$role: Cordova bridge: $name")
                            "assets/public/index.html" in lower -> architecture.add("$role: Packaged web entry: $name")
                            "unity" in lower -> fingerprints.add("$role: Unity indicator: $name")
                            "godot" in lower -> fingerprints.add("$role: Godot indicator: $name")
                            "unreal" in lower || "ue4" in lower -> fingerprints.add("$role: Unreal indicator: $name")
                            "cocos" in lower -> fingerprints.add("$role: Cocos indicator: $name")
                            "libflutter" in lower -> fingerprints.add("$role: Flutter indicator: $name")
                            "photon" in lower -> fingerprints.add("$role: Photon SDK indicator: $name")
                            "firebase" in lower -> fingerprints.add("$role: Firebase SDK indicator: $name")
                            "admob" in lower || "play-services-ads" in lower -> fingerprints.add("$role: Ads SDK indicator: $name")
                        }
                    }
                    if (e.hasMoreElements()) inventoryTruncated++
                }
            } catch (_: Exception) { inventorySkipped++ }
        }

        val readableAssetAnalysis = ApkAssetAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        // Automatically collect bounded, read-only visual asset evidence during every scan.
        // Unknown-rights files remain quarantined and are never approved for reuse.
        val automaticAssetCollection = ApkVisualAssetCollector.collect(app.apkPath, app.splitApkPaths)
        assetCollection = automaticAssetCollection
        assetStatus = "Automatic scan collection: ${automaticAssetCollection.assets.size} assets • ${automaticAssetCollection.skipped} skipped • ${automaticAssetCollection.duplicates} duplicates. Unknown-rights files remain quarantined."
        val packageMetadataAnalysis = PackageMetadataAnalyzer.analyze(p)
        val binaryInventory = ApkBinaryAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val elfAnalysis = ApkElfAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val codeClues = ApkCodeClueAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val serverIntelligence = ServerIntelligenceAnalyzer.analyze(codeClues.clues)
        latestServerIntelligence = serverIntelligence
        val dexDisassembly = ApkDexDisassembler.analyze(app.apkPath, app.splitApkPaths)
        val dexCallReferences = DexCallReferenceAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val permissionRisk = PermissionRiskAnalyzer.analyze(app.permissions, dexDisassembly.report)
        val binaryXmlAnalysis = AndroidBinaryXmlAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val resourceTableAnalysis = AndroidResourceTableAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val coverage = EvidenceCoverageCalculator.calculate(
            hasIdentity = app.packageName.isNotBlank(),
            componentCount = packageMetadataAnalysis.components.size,
            permissionCount = packageMetadataAnalysis.permissions.size,
            readableAssetCount = readableAssetAnalysis.files.size,
            dexCount = binaryInventory.dexCount,
            nativeCount = binaryInventory.nativeCount,
            hasManualObservations = observations.isNotBlank(),
            hasSourceImport = sourceReport.isNotBlank()
        )
        val permissions = p?.requestedPermissions?.joinToString("\n") { "• $it" } ?: "Not accessible"
        val architectureLines = architecture.distinct().joinToString("\n").ifBlank { "No specific hybrid framework indicators detected." }
        val permissionCaution = if (app.permissions.contains("android.permission.RECORD_AUDIO")) "Microphone permission requested: VERIFIED. Actual use and activation timing are UNKNOWN; voice-chat purpose is only a hypothesis." else "No RECORD_AUDIO permission listed."
        val assetLines = entries.distinct().take(1200).joinToString("\n").ifBlank { "No accessible asset entries found." }
        val assetCategoryAnalysis = ApkAssetCategoryAnalyzer.analyze(entries.distinct())
        val engineLines = fingerprints.distinct().joinToString("\n").ifBlank { "No known engine/SDK filename indicators found. This does not prove absence." }
        val collectedAt = java.time.Instant.now().toString()
        val ledgerEntries = mutableListOf<EvidenceLedgerEntry>()
        ledgerEntries.addAll(ApkAssetEvidenceLedgerMapper.toEntries(readableAssetAnalysis.files, collectedAt))
        ledgerEntries.addAll(VisualAssetEvidenceLedgerMapper.toEntries(automaticAssetCollection, collectedAt))
        fun addLedger(id: String, category: String, claim: String, label: String, source: String, locator: String, method: String, confidence: String, limitations: String = "") {
            ledgerEntries.add(EvidenceLedgerEntry(id, category, claim, label, source, locator, method, collectedAt, confidence, limitations))
        }
        addLedger("APP-IDENTITY", "App identity", "App name=${app.label}; package=${app.packageName}; version=${app.version}", "VERIFIED", "Android PackageManager", "PackageInfo/applicationInfo", "Installed package metadata read", "HIGH")
        app.permissions.distinct().forEachIndexed { index, permission ->
            addLedger("PERM-${index + 1}", "Requested permissions", "Permission requested: $permission", "VERIFIED", "Android PackageManager", "requestedPermissions[$index]", "Installed package metadata read", "HIGH", "Requested permission does not prove runtime use or user grant.")
        }
        entries.distinct().take(300).forEachIndexed { index, item ->
            addLedger("APK-ENTRY-${index + 1}", "APK assets and resources", "APK entry observed: $item", "VERIFIED", "Installed APK ZIP inventory", item, "Bounded ZIP entry listing", "HIGH", "Entry presence does not prove runtime use or reuse rights.")
        }
        packageMetadataAnalysis.components.take(150).forEachIndexed { index, item ->
            addLedger("COMP-${index + 1}", "App identity", "Component metadata: $item", "VERIFIED", "PackageManager", item, "Package metadata inspection", "HIGH", "Component declaration does not prove runtime activation.")
        }
        binaryXmlAnalysis.files.take(100).forEachIndexed { index, file ->
            addLedger("XML-${index + 1}", "Binary XML and resource table", "Decoded XML evidence status: ${file.status}", "VERIFIED", file.apkRole, file.path, "Bounded binary XML parser", "HIGH", "Decoded subset only; unsupported XML semantics may remain unknown.")
        }
        resourceTableAnalysis.files.take(100).forEachIndexed { index, file ->
            addLedger("RES-${index + 1}", "Binary XML and resource table", "Resource table status=${file.status}; entries=${file.resourceEntryCount}", "VERIFIED", file.apkRole, "resources.arsc", "Bounded resource table parser", "HIGH", "Not a complete runtime resource resolver.")
        }
        binaryInventory.artifacts.take(150).forEachIndexed { index, item ->
            addLedger("BIN-${index + 1}", "DEX and native code clues", "Binary artifact observed: ${item.kind} ${item.entryPath}", "VERIFIED", item.apkRole, item.entryPath, "Bounded APK binary inventory", "HIGH", "Inventory does not recover original source code.")
        }
        elfAnalysis.libraries.take(24).forEachIndexed { index, lib ->
            addLedger(
                "ELF-${index + 1}", "DEX and native code clues",
                "Native ELF library observed: ${lib.path}; ABI/machine=${lib.machine}; class=${lib.elfClass}; endian=${lib.endian}; sections=${lib.sectionHeaders}; bounded_symbols=${lib.symbols.size}; dependencies=${lib.dependencies.size}; parse_status=${lib.status}; SHA-256=${lib.sha256}",
                "VERIFIED", "Installed APK ZIP container", "${lib.apkRole}:${lib.path}",
                "Bounded read-only ELF header, section, symbol-name and dynamic-dependency parsing", "HIGH",
                "This verifies the inspected library bytes and parsed metadata only; it does not prove the library loads, executes, or implements a particular game feature. No native disassembly or execution was performed."
            )
        }
        var elfDetailRecords = 0
        elfAnalysis.libraries.forEachIndexed { libraryIndex, lib ->
            lib.dependencies.forEachIndexed { dependencyIndex, dependency ->
                if (elfDetailRecords < 300) {
                    addLedger(
                        "ELF-DEP-${elfDetailRecords + 1}", "Native library dependencies",
                        "ELF dynamic dependency metadata: ${dependency} in ${lib.path} (${lib.machine}).",
                        "VERIFIED", "Installed APK ELF dynamic section", "${lib.apkRole}:${lib.path}",
                        "Bounded read-only ELF DT_NEEDED / DT_SONAME string extraction", "HIGH",
                        "This records a dependency name encoded in the ELF dynamic section; it does not prove the dependency is packaged, resolved, loaded, or used at runtime."
                    )
                    elfDetailRecords++
                }
            }
            lib.symbols.forEachIndexed { symbolIndex, symbol ->
                if (elfDetailRecords < 300) {
                    addLedger(
                        "ELF-SYM-${elfDetailRecords + 1}", "Native library symbols",
                        "ELF symbol-table entry: ${symbol} in ${lib.path} (${lib.machine}).",
                        "VERIFIED", "Installed APK ELF symbol table", "${lib.apkRole}:${lib.path}",
                        "Bounded read-only ELF SYMTAB/DYNSYM name and binding/type extraction", "HIGH",
                        "Symbol presence identifies a name and declared symbol type/binding only; it does not reveal function implementation, prove execution, or establish a game feature. Stripped binaries may omit symbols."
                    )
                    elfDetailRecords++
                }
            }
        }
        if (elfAnalysis.libraries.isEmpty()) {
            addLedger(
                "ELF-UNKNOWN", "DEX and native code clues",
                "No native ELF library was successfully parsed within the bounded APK inspection.",
                "UNKNOWN", "Bounded APK ELF analyzer", "lib/**/*.so",
                "Read-only ELF signature and structure inspection", "NOT_RATED",
                "No parsed library does not prove the game has no native code; unsupported, packed, split, oversized or malformed content may remain."
            )
        }
        dexCallReferences.edges.take(250).forEachIndexed { index, edge ->
            addLedger(
                "DEX-REF-${index + 1}", "DEX and native code clues",
                "Encoded method invocation reference: ${edge.caller} -> ${edge.callee} [${edge.opcode}] at code-unit offset ${edge.codeOffset}.",
                "PROBABLE", "Bounded static DEX invoke-reference index", "${edge.dexPath}:${edge.codeOffset}",
                "Static DEX instruction reference parsing", "LOW",
                "STATIC_REFERENCE_NOT_RUNTIME_PROOF: this encoded reference does not establish runtime execution, dynamic dispatch target, reachability, or a complete call graph."
            )
        }
        if (dexCallReferences.edges.isEmpty()) {
            addLedger(
                "DEX-REF-UNKNOWN", "DEX and native code clues",
                "No explicit DEX method-invocation references were recovered within the bounded static inspection.",
                "UNKNOWN", "Bounded static DEX invoke-reference index", "classes*.dex",
                "Read-only DEX instruction reference parsing", "NOT_RATED",
                "This does not prove the application has no method calls; DEX files may be absent, unsupported, truncated, obfuscated or beyond inspection bounds."
            )
        }
        if (sourceReport.isNotBlank()) {
            addLedger("SRC-IMPORT", "Authorized source project", "User-selected source project was imported and statically inspected.", "VERIFIED", "User-selected file", "Source analysis report", "Offline bounded source analysis", "HIGH", "Imported source is not cryptographically linked to the installed APK.")
            addLedger("DEP-STATIC", "Dependencies and licences", "Static dependency manifest inventory is included; dependency licence rights were not audited.", "PROBABLE", "User-selected source project", "Dependency manifest inventory", "Bounded text-pattern extraction", "MEDIUM", "No dependency resolution, licence review or vulnerability database check.")
            addLedger("ARCH-SOURCE", "Architecture and module relationships", "Path-based architecture map and source cross-reference clues are available.", "PROBABLE", "User-selected source project", "Source architecture report", "Path and declaration heuristic", "MEDIUM", "Not a compiler graph or runtime architecture proof.")
            addLedger("SEC-SOURCE", "Security and privacy", "Static sensitive-data review and heuristic source findings are included.", "PROBABLE", "User-selected source project", "Source analysis report", "Bounded static pattern review", "LOW", "Indicators are not confirmed vulnerabilities; false negatives are possible.")
        } else {
            addLedger("SRC-UNKNOWN", "Authorized source project", "No authorized source project was supplied.", "UNKNOWN", "TechScan collection state", "Source import", "Not collected", "NOT_RATED")
            addLedger("DEP-UNKNOWN", "Dependencies and licences", "Dependency manifests and licence rights were not supplied.", "UNKNOWN", "TechScan collection state", "Dependency manifests", "Not collected", "NOT_RATED")
            addLedger("ARCH-UNKNOWN", "Architecture and module relationships", "Source architecture cannot be mapped without source files.", "UNKNOWN", "TechScan collection state", "Source project", "Not collected", "NOT_RATED")
        }
        addLedger("GAMEPLAY-UNKNOWN", "Gameplay rules and core loop", "Exact game rules, turn/state transitions, scoring and win conditions were not independently verified by this static scan.", "UNKNOWN", "TechScan scope", "Runtime gameplay rules", "Not collected", "NOT_RATED", "User notes may provide clues but do not independently establish the complete rule system.")
        if (observations.isNotBlank()) addLedger("OBS-USER", "Screens and user workflows", "User supplied manual observations are available.", "PROBABLE", "User statement", "Manual observations field", "Manual user observation; not independently corroborated", "LOW")
        else addLedger("OBS-UNKNOWN", "Screens and user workflows", "No manual screen/workflow observations were supplied.", "UNKNOWN", "TechScan collection state", "Manual observations field", "Not collected", "NOT_RATED")
        addLedger("RUNTIME-UNKNOWN", "Runtime behaviour", "Runtime execution paths and live behaviour were not instrumented.", "UNKNOWN", "TechScan scope", "Runtime observation", "Not collected", "NOT_RATED")
        addLedger("SERVER-UNKNOWN", "Network and server-side behaviour", "Private server implementation and hidden endpoints were not inspected.", "UNKNOWN", "TechScan scope", "Server-side behaviour", "Not collected", "NOT_RATED")
        addLedger("COMPAT-UNKNOWN", "Compatibility and performance", "Cross-device compatibility and performance benchmarks were not measured.", "UNKNOWN", "TechScan scope", "Runtime performance", "Not collected", "NOT_RATED")
        if (assetCollection != null) {
            assetCollection!!.assets.take(150).forEachIndexed { index, asset ->
                addLedger("ASSET-${index + 1}", "APK assets and resources", "Collected ${asset.format} asset with SHA-256 ${asset.sha256}", "VERIFIED", asset.apkRole, asset.originalPath, "Bounded local APK asset extraction", "HIGH", "File collection does not establish reuse rights.")
                addLedger("RIGHTS-${index + 1}", "Asset reuse rights", "Asset rights status: ${asset.licenseStatus}", if (asset.licenseStatus == "VERIFIED_PUBLIC_DOMAIN_OR_CC0") "VERIFIED" else "UNKNOWN", "Independent rights allowlist", asset.originalPath, "Fail-closed rights classification", if (asset.licenseStatus == "VERIFIED_PUBLIC_DOMAIN_OR_CC0") "HIGH" else "NOT_RATED", "APK inclusion alone does not establish rights.")
            }
        } else addLedger("RIGHTS-UNKNOWN", "Asset reuse rights", "No independent rights verification was performed for collected assets.", "UNKNOWN", "TechScan scope", "Asset licence review", "Not collected", "NOT_RATED")
        if (screenshotEvidence != null) addLedger("SHOT-USER", "Manual observations and screenshot evidence", "User-selected screenshot file and SHA-256 metadata are attached.", "VERIFIED", "User-selected image", screenshotEvidence!!.fileName, "File metadata and SHA-256 recorded; image content not interpreted", "HIGH", "Review screenshot for private content before sharing.")
        fingerprints.distinct().take(100).forEachIndexed { index, clue ->
            addLedger("SDK-CLUE-${index + 1}", "Engine and framework indicators", "Possible engine/SDK clue observed: $clue", "PROBABLE", "Installed APK ZIP inventory", clue, "Filename/path heuristic", "MEDIUM", "File-name indicators do not prove the SDK is initialized, active or used for a specific feature.")
        }
        architecture.distinct().take(100).forEachIndexed { index, clue ->
            addLedger("ARCH-CLUE-${index + 1}", "Architecture and module relationships", "Possible hybrid/web architecture clue observed: $clue", "PROBABLE", "Installed APK ZIP inventory", clue, "Filename/path heuristic", "MEDIUM", "A config or bridge file does not establish the complete runtime architecture.")
        }
        val unityStructure = UnityStructureAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        val il2cppMetadata = Il2CppMetadataAnalyzer.analyze(app.apkPath, app.splitApkPaths)
        permissionRisk.findings.forEachIndexed { index, finding ->
            val declared = finding.optString("type") == "DECLARED_PERMISSION"
            addLedger("RISK-MAP-${index + 1}", "Permission and sensitive API risk",
                "${finding.optString("id")} | ${finding.optString("interpretation")}",
                if (declared) "VERIFIED" else "PROBABLE",
                if (declared) "Android PackageManager requested-permission metadata" else "Bounded DEX static listing",
                finding.optString("id"), "Permission taxonomy or static token matching",
                if (declared) "HIGH" else "LOW_TO_MEDIUM",
                "Capability declaration or static API reference does not prove runtime use, reachability, collection, or misuse.")
        }
        if (il2cppMetadata.filesFound == 0) {
            addLedger("IL2CPP-METADATA-NOT-FOUND", "IL2CPP metadata structure",
                "No global-metadata.dat file was found in inspected APK containers.", "UNKNOWN",
                "Bounded installed APK ZIP inventory", "global-metadata.dat", "Filename search within bounded ZIP entry scan",
                "NOT_RATED", "Absence within bounds does not prove the app is not IL2CPP-based.")
        } else {
            addLedger("IL2CPP-METADATA-FILES", "IL2CPP metadata structure",
                "${il2cppMetadata.filesFound} global-metadata.dat candidate file(s) observed; status=${il2cppMetadata.status}.", "VERIFIED",
                "Installed APK ZIP containers", "global-metadata.dat", "Bounded filename discovery and read-only header validation",
                "HIGH_FOR_FILE_PRESENCE", "Header validation is structural only; no table decoding or source recovery.")
        }
        unityStructure.indicators.take(100).forEachIndexed { index, path ->
            addLedger("UNITY-PATH-${index + 1}", "Engine and framework indicators", "Unity-related APK path observed: $path", "VERIFIED", "Installed APK ZIP container", path, "Bounded ZIP path fingerprint", "HIGH", "Path presence does not prove runtime use or reveal game logic.")
        }
        unityStructure.artifacts.take(300).forEachIndexed { index, artifact ->
            val hashDetail = artifact.sha256?.let { "SHA-256 $it" } ?: "SHA-256 not collected: ${artifact.hashStatus}"
            addLedger("UNITY-ARTIFACT-${index + 1}", "Unity package artifact identity",
                "Unity-related container entry observed: ${artifact.path}; declared bytes=${artifact.declaredBytes}; CRC32=${artifact.crc32}; $hashDetail",
                "VERIFIED", "Installed APK ZIP container", "${artifact.apkRole}:${artifact.path}",
                "ZIP central-directory metadata plus bounded read-only SHA-256 when available", "HIGH",
                "Byte identity does not decompile the artifact, establish its runtime use, or reveal scene/gameplay semantics.")
        }
        if (unityStructure.indicators.isNotEmpty()) {
            addLedger("UNITY-FINGERPRINT", "Engine and framework indicators", "Unity engine is a PROBABLE packaging fingerprint based on observed Unity-related paths.", "PROBABLE", "Installed APK ZIP containers", "Unity package structure fingerprint", "Filename/path heuristic", "MEDIUM", "No Unity project, scenes, serialized assets, source code or runtime behavior was recovered.")
        } else {
            addLedger("UNITY-UNKNOWN", "Engine and framework indicators", "No recognized Unity package paths were found within the bounded inspection.", "UNKNOWN", "Installed APK ZIP containers", "Unity package structure fingerprint", "Bounded ZIP path fingerprint", "NOT_RATED", "This does not prove Unity is absent.")
        }
        val universalProfile = UniversalAppProfileAnalyzer.analyze(
            app.label, app.packageName, app.permissions, entries.distinct(),
            fingerprints + architecture, codeClues.clues.map { it.value },
            observations, notes, sourceReport
        )
        val gameResearchPlan = UniversalGameResearchPromptEngine.build(
            universalProfile.primaryCategory, universalProfile.secondaryCategories
        )
        val publicGameResearchPack = PublicGameResearchPackBuilder.build(
            app.label, app.packageName, universalProfile.primaryCategory,
            universalProfile.secondaryCategories, gameResearchPlan
        )
        val gameplayEvidence = GameplayEvidenceAnalyzer.analyze(observations, collectedAt, universalProfile.primaryCategory)
        val mechanicsEvidence = GameMechanicsEvidenceAnalyzer.analyze(mechanicsNotes, collectedAt)
        val progressionEvidence = GameProgressionEvidenceAnalyzer.analyze(progressionNotes, collectedAt)
        val visualWorkflowEvidence = VisualWorkflowEvidenceAnalyzer.analyze(gameplayEvidence.observations, (listOfNotNull(screenshotEvidence) + screenshotEvidenceList).distinctBy { it.sha256 }, collectedAt)
        ledgerEntries.addAll(gameplayEvidence.ledgerEntries)
        externalToolImport.records.forEachIndexed { index, item ->
            addLedger(
                "EXT-${index + 1}",
                "External analysis report",
                "External report imported: ${item.fileName}; tool candidate=${item.detectedTool}; parser status=${item.status}.",
                "UNKNOWN",
                "User-selected external report",
                "${item.fileName} | SHA-256 ${item.sha256}",
                "Bounded TXT/CSV/JSON/ZIP data parser",
                "NOT_RATED",
                "External claims are not independently verified. Hash proves byte identity only, not report authenticity or factual accuracy."
            )
        }

        val visualEvidenceForLedger = (listOfNotNull(screenshotEvidence) + screenshotEvidenceList)
            .distinctBy { it.sha256 }
        ledgerEntries.addAll(ScreenshotEvidenceLedgerMapper.toEntries(visualEvidenceForLedger))
        val ledger = EvidenceLedgerBuilder.build(ledgerEntries)
        val contradictionReviewReport = EvidenceContradictionAnalyzer.buildReport(ledger.entries)
        val verifiedEvidenceCount = ledger.entries.count { it.label == "VERIFIED" }
        val probableEvidenceCount = ledger.entries.count { it.label == "PROBABLE" }
        val unknownEvidenceCount = ledger.entries.count { it.label == "UNKNOWN" }
        val evidenceSummaryText = buildString {
            appendLine("EVIDENCE RECORDS: ${ledger.entries.size} total")
            appendLine("Verified: $verifiedEvidenceCount | Probable: $probableEvidenceCount | Unknown: $unknownEvidenceCount")
            appendLine("Analyzer outputs (counts are observed results; zero does not mean failure):")
            appendLine("Package metadata: ${formatCount(packageMetadataAnalysis.components.size)} components, ${formatCount(packageMetadataAnalysis.permissions.size)} permissions — COMPLETED")
            appendLine("Selected APK entries (filtered file types): ${formatCount(entries.distinct().size)} across ${formatCount(inventoryContainers)} containers; ${formatCount(inventorySkipped)} skipped, ${formatCount(inventoryTruncated)} truncated — ${if (inventorySkipped > 0 || inventoryTruncated > 0) "PARTIAL" else "COMPLETED"}")
            appendLine("Readable APK assets: ${formatCount(readableAssetAnalysis.files.size)} files, ${formatCount(readableAssetAnalysis.skipped)} skipped — COMPLETED")
            appendLine("DEX/native inventory: ${formatCount(binaryInventory.dexCount)} DEX, ${formatCount(binaryInventory.nativeCount)} native libraries, ${formatCount(binaryInventory.skipped)} skipped — COMPLETED")
            appendLine("DEX listing: ${formatCount(dexDisassembly.classesRead)} classes, ${formatCount(dexDisassembly.methodsRead)} methods, ${formatCount(dexDisassembly.instructionsRead)} instructions, ${formatCount(dexDisassembly.skipped)} skipped — COMPLETED")
            appendLine("DEX static invoke references: ${formatCount(dexCallReferences.edges.size)} edges across ${formatCount(dexCallReferences.methodsInspected)} methods; skipped ${formatCount(dexCallReferences.skipped)}; truncated=${dexCallReferences.truncated}")
            appendLine("Server intelligence: ${formatCount(serverIntelligence.endpoints.size)} endpoint candidates, ${formatCount(serverIntelligence.domains.size)} domains, ${formatCount(serverIntelligence.gameBackendSignals.size)} game-backend indicators — PASSIVE STATIC ONLY")
            appendLine("Binary XML: ${formatCount(binaryXmlAnalysis.files.size)} files, ${formatCount(binaryXmlAnalysis.skipped)} skipped — COMPLETED")
            appendLine("Resource table: ${formatCount(resourceTableAnalysis.files.size)} ${if (resourceTableAnalysis.files.size == 1) "file" else "files"}, ${formatCount(resourceTableAnalysis.skipped)} skipped — COMPLETED")
            appendLine("Authorized source: ${if (sourceReport.isNotBlank()) "SUPPLIED" else "NOT SUPPLIED"}")
            appendLine("Manual observations: ${if (observations.isNotBlank()) "SUPPLIED" else "NOT SUPPLIED"}")
            appendLine("Visual assets: ${formatCount(assetCollection?.assets?.size ?: 0)} collected, ${formatCount(assetCollection?.skipped ?: 0)} skipped — ${when { assetCollection == null -> "NOT RUN"; (assetCollection?.skipped ?: 0) > 0 -> "PARTIAL"; else -> "COMPLETED" }}")
            appendLine("Unity package paths: ${formatCount(unityStructure.indicators.size)} indicators, ${formatCount(unityStructure.artifacts.size)} artifact metadata records, ${formatCount(unityStructure.artifacts.count { it.sha256 != null })} SHA-256 hashes")
        }.trim()
        val researchStages = listOf(
            ResearchStage("Package metadata", if (p != null) "COMPLETED" else "UNKNOWN", packageMetadataAnalysis.components.size + packageMetadataAnalysis.permissions.size, detail = "Installed package metadata; declarations do not prove runtime use."),
            ResearchStage("Filtered APK ZIP inventory", if (inventorySkipped > 0 || inventoryTruncated > 0) "PARTIAL" else "COMPLETED", entries.distinct().size, inventorySkipped + inventoryTruncated, "Selected entry types only; bounded to $inventoryLimitPerContainer entries per APK across base and split APKs."),
            ResearchStage("Readable APK text assets", if (readableAssetAnalysis.skipped > 0 || readableAssetAnalysis.truncated > 0) "PARTIAL" else "COMPLETED", readableAssetAnalysis.files.size, readableAssetAnalysis.skipped, "Bounded text extraction."),
            ResearchStage("DEX and native inventory", if (binaryInventory.skipped > 0) "PARTIAL" else "COMPLETED", binaryInventory.dexCount + binaryInventory.nativeCount, binaryInventory.skipped, "Inventory is not source recovery."),
            ResearchStage("DEX structure listing", if (dexDisassembly.skipped > 0 || dexDisassembly.truncated) "PARTIAL" else "COMPLETED", dexDisassembly.classesRead + dexDisassembly.methodsRead, dexDisassembly.skipped, "Bounded metadata/opcode listing."),
            ResearchStage("DEX static invoke-reference index", if (dexCallReferences.truncated || dexCallReferences.skipped > 0) "PARTIAL" else "COMPLETED", dexCallReferences.edges.size, dexCallReferences.skipped, "Encoded invoke references only; not runtime execution or a complete call graph."),
            ResearchStage("Permission and sensitive API risk map", "COMPLETED", permissionRisk.findings.size, detail = "Declared capabilities and static API tokens only; no runtime-use inference."),
            ResearchStage("Passive APK server intelligence", "COMPLETED", serverIntelligence.endpoints.size + serverIntelligence.domains.size, detail = "Static URL/domain/provider/game-backend clues only; no DNS lookup, network request, private endpoint probing or runtime traffic capture."),
            ResearchStage("IL2CPP metadata header", when { il2cppMetadata.status == "NOT_FOUND" -> "NOT_APPLICABLE"; il2cppMetadata.status == "PARTIAL" -> "PARTIAL"; il2cppMetadata.status == "COMPLETED" -> "COMPLETED"; else -> "UNKNOWN" }, il2cppMetadata.filesFound, detail = "Bounded header validation only; no metadata table or code reconstruction."),
            ResearchStage("Compiled Android XML", if (binaryXmlAnalysis.skipped > 0 || binaryXmlAnalysis.truncated > 0) "PARTIAL" else "COMPLETED", binaryXmlAnalysis.files.size, binaryXmlAnalysis.skipped, "Selected XML only; resource references may remain unresolved."),
            ResearchStage("Android resource table", if (resourceTableAnalysis.skipped > 0 || resourceTableAnalysis.truncated) "PARTIAL" else "COMPLETED", resourceTableAnalysis.files.size, resourceTableAnalysis.skipped, "Bounded parser; not a complete runtime resolver."),
            ResearchStage("Unity package structure", when { unityStructure.skippedContainers > 0 || unityStructure.truncatedContainers > 0 -> "PARTIAL"; unityStructure.indicators.isEmpty() -> "NOT_APPLICABLE"; else -> "COMPLETED" }, unityStructure.indicators.size, unityStructure.skippedContainers + unityStructure.truncatedContainers, "Path fingerprint only; no scenes or serialized asset parsing."),
            ResearchStage("Unity artifact byte identity", when { unityStructure.artifacts.isEmpty() && unityStructure.indicators.isEmpty() -> "NOT_APPLICABLE"; unityStructure.artifacts.isEmpty() -> "UNKNOWN"; unityStructure.artifacts.any { it.sha256 == null } -> "PARTIAL"; else -> "COMPLETED" }, unityStructure.artifacts.size, unityStructure.artifacts.count { it.sha256 == null }, "Bounded file sizes, CRC metadata and SHA-256 of bytes read; not decompilation or semantic parsing."),
            ResearchStage("Authorized source project", if (sourceReport.isNotBlank()) "COMPLETED" else "NOT_RUN", detail = if (sourceReport.isNotBlank()) "User-selected source files were supplied." else "No authorized source project supplied."),
            ResearchStage("Manual screen/gameplay observations", if (observations.isNotBlank()) "COMPLETED" else "NOT_RUN", detail = "User notes are not independently corroborated."),
            ResearchStage("Runtime gameplay and navigation tests", "NOT_RUN", detail = "TechScan does not automatically exercise the target app."),
            ResearchStage("User-selected screenshots and workflow references", if (screenshotEvidence != null || screenshotEvidenceList.isNotEmpty()) "COMPLETED" else "NOT_RUN", screenshotEvidenceList.size + if (screenshotEvidence != null) 1 else 0, detail = "Bounded local image import and filename reference matching only; no OCR or visual interpretation."),
            ResearchStage("Visual asset extraction", when { assetCollection == null -> "NOT_RUN"; assetCollection!!.skipped > 0 -> "PARTIAL"; else -> "COMPLETED" }, assetCollection?.assets?.size ?: 0, assetCollection?.skipped ?: 0, "Bounded asset collection; rights remain separate."),
            ResearchStage("Private server-side implementation", "NOT_RUN", detail = "Not inspected; no private endpoint probing.")
        )
        val completeness = ResearchCompletenessAnalyzer.analyze(ledger.entries, researchStages, "NOT_CHECKED")
        val finalEvidenceSummaryText = evidenceSummaryText + "\n\n" + completeness.report
        evidenceSummary = finalEvidenceSummaryText
        val researchGapReport = ResearchGapAnalyzer.buildReport(ledger.entries, universalProfile.expectedResearchAreas)
        researchAnalysisReport = researchGapReport
        report = """
# TECHSCAN AI — FINAL CHATGPT REPORT

## Report metadata
Collection timestamp (UTC): $collectedAt
Report schema: 1.6
Finding labels: Verified = directly observed; Probable = heuristic indicator; Unknown = not established.

[APP IDENTITY — VERIFIED]
Name: ${app.label}
Package: ${app.packageName}
Version: ${app.version}
Installed APK path: ${app.apkPath}

[REQUESTED PERMISSIONS — VERIFIED]
$permissions

[PERMISSION INTERPRETATION — CAUTIOUS]
$permissionCaution

[PERMISSION AND SENSITIVE API RISK MAP]
${permissionRisk.report}

[HYBRID / WEB ARCHITECTURE INDICATORS]
$architectureLines

[ENGINE / SDK FINGERPRINTS — PROBABLE]
$engineLines

[UNITY PACKAGE STRUCTURE FINGERPRINT]
${unityStructure.report}

[IL2CPP METADATA STRUCTURAL INSPECTION]
${il2cppMetadata.report}

[APK CONTENT INVENTORY — VERIFIED FILENAMES]
$assetLines

[APK ASSET CATEGORY INVENTORY — PATH/EXTENSION HINTS]
${assetCategoryAnalysis.report}

[ANDROID PACKAGE METADATA — COMPONENTS / SIGNING / GRANT STATUS]
${packageMetadataAnalysis.report}

[READABLE APK ASSETS — DETAILED STATIC ANALYSIS]
${readableAssetAnalysis.report}

[DEX / NATIVE BINARY INVENTORY]
${binaryInventory.report}

[NATIVE ELF STRUCTURE — READ-ONLY STATIC ANALYSIS]
${elfAnalysis.report}

[DEX / NATIVE CODE STRINGS — READ-ONLY STATIC CLUES]
${codeClues.report}

[SERVER INTELLIGENCE — PASSIVE APK EVIDENCE]
${serverIntelligence.report}

[DEX STRUCTURE AND BOUNDED SMALI-LIKE LISTING]
${dexDisassembly.report}

[STATIC DEX CALL-REFERENCE INDEX]
${dexCallReferences.report}

[ANDROID BINARY XML — DECODED STRUCTURE]
${binaryXmlAnalysis.report}

[EVIDENCE COVERAGE]
${coverage.report}

## Authorized source-project analysis (separate evidence set)
${sourceReport.ifBlank { "NOT PROVIDED. No user-selected source project was imported for this scan." }}

## Full source-code appendix status
${if (sourceReport.isNotBlank()) "AUTHORIZED SOURCE APPENDIX INCLUDED in the source-analysis section above; supported imported text files are reproduced with heuristic secret redaction." else "NOT PROVIDED. No authorized source project was imported. APK-only analysis cannot restore original source files."}

## APK CODE RECOVERY STATUS — HONEST LIMITS
- Original source files recovered from installed APK: NOT RECOVERED.
- DEX: archive inventory, hashes, string constants, class/method descriptors and bounded Smali-like opcode/reference/literal listings; not original Java/Kotlin source and not a complete call graph.
- Native libraries: archive inventory, hashes and bounded printable strings only; no native disassembly or decompilation.
- Android resources: readable text XML, bounded compiled binary XML and a bounded resources.arsc parser extract supported package/type/key/string/simple-value evidence. Resource references, complete resource resolution, styles/theme inheritance, overlays and runtime configuration selection remain incomplete or UNKNOWN.
- If the user supplies authorized original source, the accepted supported files are included in the source appendix. This is the only current route for full readable source text.
- No imported code is executed; no private app data is accessed; no authentication/DRM bypass or private endpoint probing is performed.

## GAME RECONSTRUCTION BLUEPRINT — REQUIRED FEATURE/EVIDENCE MATRIX
ChatGPT must fill each row from the evidence above and preserve the status. If evidence is absent, mark UNKNOWN rather than guessing a fact; non-blocking design choices may then be marked ASSUMED in the implementation plan.

- Product purpose / genre / target audience — VERIFIED / PROBABLE / UNKNOWN / ASSUMED
- Camera, projection, orientation, viewport and visual perspective — same status labels
- World/board/map layout, scale, lanes, zones and navigation — same status labels
- Player count, player roles, teams, characters and progression — same status labels
- Controls, input gestures, key bindings and accessibility — same status labels
- Core loop, rules, turn order, state transitions, timers and constraints — same status labels
- Entities, objects, components, stats, interactions and AI behavior — same status labels
- Screens, menus, HUD, dialogs, navigation and screen transitions — same status labels
- Scoring, rewards, inventory, currency, economy and progression — same status labels
- Win/loss/draw, restart, pause, save/load and checkpoints — same status labels
- Animation, particles, physics, collision, sound and haptics — same status labels
- Multiplayer, networking, matchmaking, lobby, synchronization and voice clues — same status labels
- Ads, in-app purchases, monetization and store integration clues — same status labels
- Art, models, textures, sprites, fonts, icons, audio and localization assets — same status labels
- Engine, frameworks, SDKs, libraries, dependencies and version clues — same status labels
- Platform, device, orientation, performance and build configuration — same status labels
- Persistence, local storage, database, data formats and save schema — same status labels
- APIs, external services and server boundaries — same status labels; do not probe private services
- Security/privacy permissions and trust boundaries — same status labels
- Source modules, entry points, symbols, imports and architecture relationships — same status labels; graph edges require evidence

## Evidence provenance and collection methods
- App identity / requested permissions: Android PackageManager metadata.
- Components / signing / grant flags: PackageManager; signing fingerprint is not independent publisher verification.
- APK text files: bounded ZIP-entry reads; complete accepted decoded text is included in a redacted appendix; SHA-256 hashes identify original observed bytes; heuristic clues are PROBABLE.
- DEX/native files: ZIP inventory and SHA-256; bounded DEX string-table extraction plus class/field/method/opcode/reference/literal listing; native printable-string extraction only; no original-source recovery or code execution.
- Compiled Android XML: bounded chunk decoder for manifest and selected res XML entries; file path, base/split role, size, SHA-256 and decode status retained; resource table values may remain unresolved.
- Framework/SDK clues: filename-based heuristics only; presence does not prove active use.
- Manual observations: user-supplied and not independently verified.
- Source import: independently selected authorized text files; file inventory, SHA-256 and full code appendix are included after heuristic secret redaction; not assumed to match the installed package.

## Reconstruction hypotheses — NOT VERIFIED
Use only observed PROBABLE clues to form testable hypotheses. Do not invent missing classes, call graphs, APIs, server behavior, game rules or original source. Cite supporting file paths and list alternative explanations.

## CHATGPT ONE-PASS RECONSTRUCTION AND BUILD DIRECTIVE

This report is intended to support one-pass engineering. Read the complete report and all attached supporting evidence before designing. Do not ask routine clarification questions. If a detail is missing but does not block a safe, playable implementation, choose a sensible, genre-appropriate default and record it in an ASSUMPTIONS register with rationale and confidence. Never present an assumption as an observed fact.

For a game target:
1. Extract every observed game clue: genre, camera/view, board/world layout, player count, controls, rules, turns, entities, UI screens, progression, scoring, win/loss states, animation/audio cues, online/multiplayer indicators, monetization indicators, assets, engine and platform constraints.
2. Create a feature/evidence matrix with VERIFIED, PROBABLE, UNKNOWN and ASSUMED labels, tied to evidence paths or explicitly marked as assumptions.
3. Resolve non-blocking unknowns autonomously using coherent defaults that produce a complete, enjoyable, playable game. Prefer robust simple mechanics over elaborate unsupported invention.
4. Build an ORIGINAL implementation. Do not copy proprietary source, reuse protected assets, reproduce branding, or claim exact fidelity where evidence is missing. Use original placeholder art/audio where needed.
5. Deliver working source and project files, not just a proposal or pseudocode. Implement the core loop, input, game state, rules, UI, feedback, win/restart flow and responsive layout.
6. Run available builds/tests, fix errors, and report exact verified commands/results. If the environment cannot build the target, state the blocker and provide complete files plus precise next steps.
7. Finish with acceptance checks, implemented-vs-assumed features, known limitations and run instructions.

For non-game software, use the same one-pass approach for the relevant workflow: infer non-blocking defaults, build an original working implementation, validate it and document assumptions. Ask only when a missing fact makes safe or technically meaningful progress impossible; otherwise proceed without interrupting the user.

Never invent inaccessible backend behavior, unseen source, runtime results, API contracts or successful tests. A valid report structure is not proof of complete target understanding.

## Unknowns and evidence gaps
- Runtime execution paths, screen transitions and performance were not instrumented.
- Private application data and remote server implementation were not inspected.
- DEX bytecode: bounded class/method metadata and Smali-like opcode listings are included. This is not original Java/Kotlin source, a full call graph, or complete control-flow reconstruction. Native libraries remain inventory/printable-string evidence only.
- Filename fingerprints can be stale, unused, bundled or misleading.
- Imported source is not cryptographically linked to the installed APK.

This scan does not recover original source code or proprietary algorithms from APK binaries. If an authorized source project is imported, accepted supported text files are included in the source appendix after heuristic secret redaction.

[MANUAL OBSERVATIONS]
$observations

[STRUCTURED GAMEPLAY EVIDENCE ANALYSIS]
${gameplayEvidence.report}

[EXPLICIT GAME MECHANICS & RULE EVIDENCE]
${mechanicsEvidence.report}

[GAME PROGRESSION & RESOURCE ECONOMY EVIDENCE]
${progressionEvidence.report}

[UNIVERSAL APP & GAME INTELLIGENCE PROFILE]
${universalProfile.report}

[PUBLIC WEB RESEARCH HANDOFF — QUERIES GENERATED, NOT FETCHED BY APP]
${publicGameResearchPack.report}

[USER NOTES]
$notes

[USER-SELECTED SCREENSHOT EVIDENCE]
${screenshotEvidence?.let { "File: ${it.fileName}\nMIME: ${it.mimeType}\nBytes: ${it.bytes.size}\nSHA-256: ${it.sha256}\nAdded UTC: ${it.addedAtUtc}\nOrigin: user-selected image; visual contents not interpreted by TechScan AI." } ?: "NOT ATTACHED. Import a reviewed screenshot to include it in this bundle."}

[UNKNOWN / NOT COLLECTED]
Runtime behavior, private app data, server-side logic, source files not supplied by the user, exact game rules, performance metrics, and full UI navigation require authorized source material or manual evidence.
""".trimIndent()
        report += "\n\n## Scan evidence counts and analyzer status\n\n" + finalEvidenceSummaryText
        report += "\n\n" + visualWorkflowEvidence.report
        report += "\n\n" + ledger.markdown
        report += "\n\n" + contradictionReviewReport
        report += "\n\n" + (sourceArchitectureReport.ifBlank { "SOURCE ARCHITECTURE MAP: UNKNOWN — no authorized source project was imported." })
        report += "\n\n" + researchGapReport
        if (cleanRoomBrief.isNotBlank()) report += "\n\n" + cleanRoomBrief
        if (assetCollection != null) report += "\n\n" + assetCollection!!.report
        report += "\n\n" + externalToolImport.report
        report += "\n\n" + authorizedServerEvidence.report
        val evidence = JSONObject().put("schema_version", "1.8")
            .put("collected_at_utc", collectedAt)
            .put("collection_methods", JSONArray(listOf("PackageManager metadata", "bounded APK ZIP inspection", "SHA-256 file hashing", "heuristic static text analysis", "DEX string-table extraction", "bounded DEX class/method and Smali-like opcode listing", "bounded native printable-string extraction", "user-supplied authorized source text analysis and appendix", "user-supplied manual observations", "structured gameplay observation parsing with explicit uncertainty labels", "genre-agnostic universal app/game category profiling and adaptive research matrix", "bounded external tool report import with SHA-256 and provenance labels", "bounded Unity package structure path fingerprint", "permission and sensitive API capability mapping", "bounded IL2CPP metadata header validation", "passive APK server intelligence (static URL/domain/provider/game-backend clues; no network access)", "user-supplied authorized DNS/TLS/API evidence import with redaction and passive APK host correlation (no network access)", "research completeness and evidence quality audit", "same-category and same-locator heuristic contradiction candidate review")))
            .put("app", JSONObject().put("name", app.label).put("package", app.packageName).put("version", app.version))
            .put("permissions", JSONArray(app.permissions))
            .put("evidence_counts", JSONObject()
                .put("total_records", ledger.entries.size)
                .put("verified", verifiedEvidenceCount)
                .put("probable", probableEvidenceCount)
                .put("unknown", unknownEvidenceCount)
                .put("assumed", completeness.assumed)
                .put("not_applicable", completeness.notApplicable)
                .put("duplicate_record_candidates", completeness.duplicateRecords)
                .put("missing_provenance_records", completeness.missingProvenanceRecords)
                .put("analyzer_stage_score_percent", completeness.stageScore)
                .put("analyzer_outputs", JSONArray(listOf(
                    "Package metadata: ${packageMetadataAnalysis.components.size} components; ${packageMetadataAnalysis.permissions.size} permissions",
                    "APK ZIP inventory: ${entries.distinct().size} entries",
                    "Readable APK assets: ${readableAssetAnalysis.files.size} files; ${readableAssetAnalysis.skipped} skipped",
                    "DEX/native inventory: ${binaryInventory.dexCount} DEX; ${binaryInventory.nativeCount} native libraries",
                    "DEX listing: ${dexDisassembly.classesRead} classes; ${dexDisassembly.methodsRead} methods; ${dexDisassembly.instructionsRead} instructions",
                    "Binary XML: ${binaryXmlAnalysis.files.size} files; ${binaryXmlAnalysis.skipped} skipped",
                    "Resource table: ${resourceTableAnalysis.files.size} files; ${resourceTableAnalysis.skipped} skipped",
                    "Unity structure: ${unityStructure.indicators.size} paths; ${unityStructure.skippedContainers} skipped containers; ${unityStructure.truncatedContainers} truncated"
                ))))
            .put("architecture_indicators", JSONArray(architecture.distinct()))
            .put("sdk_fingerprints", JSONArray(fingerprints.distinct()))
            .put("unity_structure", JSONObject(unityStructure.json))
            .put("permission_risk_analysis", JSONObject(permissionRisk.json))
            .put("il2cpp_metadata_analysis", JSONObject(il2cppMetadata.json))
            .put("research_completeness", JSONObject(completeness.json))
            .put("universal_app_profile", universalProfile.json)
            .put("game_research_plan", JSONObject()
                .put("detected_genre", gameResearchPlan.detectedGenre)
                .put("prompt_count", gameResearchPlan.prompts.size)
                .put("prompts", JSONArray(gameResearchPlan.prompts.map { item -> JSONObject()
                    .put("id", item.id).put("domain", item.domain)
                    .put("instruction", item.instruction).put("evidence_needed", item.evidenceNeeded)
                    .put("methods", JSONArray(item.methods)).put("priority", item.priority)
                    .put("status", "UNKNOWN") }))
                .put("execution_policy", gameResearchPlan.executionPolicy))
            .put("public_game_research", publicGameResearchPack.json)
            .put("external_tool_reports", externalToolImport.json)
            .put("apk_inventory", JSONArray(entries.distinct()))
            .put("asset_category_analysis", JSONObject(assetCategoryAnalysis.json))
            .put("package_metadata", JSONObject()
                .put("components", JSONArray(packageMetadataAnalysis.components))
                .put("permissions", JSONArray(packageMetadataAnalysis.permissions))
                .put("signing", JSONArray(packageMetadataAnalysis.signing))
                .put("report", packageMetadataAnalysis.report))
            .put("server_intelligence", JSONObject(serverIntelligence.json))
            .put("apk_readable_asset_index", JSONObject()
                .put("files_read", readableAssetAnalysis.files.size)
                .put("skipped", readableAssetAnalysis.skipped)
                .put("truncated", readableAssetAnalysis.truncated)
                .put("total_bytes", readableAssetAnalysis.totalBytes)
                .put("containers_inspected", readableAssetAnalysis.containersInspected)
                .put("files", JSONArray(readableAssetAnalysis.files.map { file -> JSONObject()
                    .put("apk_role", file.apkRole).put("path", file.path).put("bytes", file.bytes)
                    .put("sha256", file.sha256).put("lines", file.lines).put("language", file.language) }))
                .put("observations", JSONArray(readableAssetAnalysis.observations))
                .put("report", readableAssetAnalysis.report))
            .put("visual_asset_collection", JSONObject()
                .put("asset_count", automaticAssetCollection.assets.size)
                .put("skipped", automaticAssetCollection.skipped)
                .put("duplicates", automaticAssetCollection.duplicates)
                .put("total_bytes", automaticAssetCollection.totalBytes)
                .put("archive_bytes", automaticAssetCollection.archive.size)
                .put("archive_sha256", EvidenceBundleExporter.sha256(automaticAssetCollection.archive))
                .put("assets", JSONArray(automaticAssetCollection.assets.map { asset -> JSONObject()
                    .put("apk_role", asset.apkRole).put("original_path", asset.originalPath)
                    .put("stored_path", asset.stockPath).put("format", asset.format)
                    .put("bytes", asset.bytes).put("sha256", asset.sha256)
                    .put("license_status", asset.licenseStatus) }))
                .put("report", automaticAssetCollection.report))
            .put("authorized_server_evidence", authorizedServerEvidence.json)
            .put("code_string_analysis", JSONObject()
                .put("dex_files_parsed", codeClues.dexFilesParsed)
                .put("native_files_sampled", codeClues.nativeFilesSampled)
                .put("skipped", codeClues.skipped)
                .put("clues", JSONArray(codeClues.clues.map { clue -> JSONObject()
                    .put("apk_role", clue.apkRole).put("entry_path", clue.entryPath)
                    .put("kind", clue.kind).put("value", clue.value) }))
                .put("report", codeClues.report))
            .put("native_elf_analysis", JSONObject()
                .put("skipped", elfAnalysis.skipped)
                .put("truncated", elfAnalysis.truncated)
                .put("libraries", JSONArray(elfAnalysis.libraries.map { lib -> JSONObject()
                    .put("apk_role", lib.apkRole).put("path", lib.path).put("bytes", lib.bytes)
                    .put("sha256", lib.sha256).put("elf_class", lib.elfClass).put("endian", lib.endian)
                    .put("machine", lib.machine).put("entry_point", lib.entryPoint)
                    .put("program_headers", lib.programHeaders).put("section_headers", lib.sectionHeaders)
                    .put("sections", JSONArray(lib.sections)).put("symbols", JSONArray(lib.symbols))
                    .put("dynamic_dependencies", JSONArray(lib.dependencies)).put("status", lib.status) }))
                .put("report", elfAnalysis.report))
            .put("dex_disassembly", JSONObject()
                .put("dex_files_parsed", dexDisassembly.dexFilesParsed)
                .put("classes_read", dexDisassembly.classesRead)
                .put("methods_read", dexDisassembly.methodsRead)
                .put("instructions_read", dexDisassembly.instructionsRead)
                .put("skipped", dexDisassembly.skipped)
                .put("truncated", dexDisassembly.truncated)
                .put("report", dexDisassembly.report))
            .put("dex_call_references", dexCallReferences.json)
            .put("android_resource_table", JSONObject()
                .put("containers_inspected", resourceTableAnalysis.containersInspected)
                .put("skipped", resourceTableAnalysis.skipped)
                .put("truncated", resourceTableAnalysis.truncated)
                .put("files", JSONArray(resourceTableAnalysis.files.map { file -> JSONObject()
                    .put("apk_role", file.apkRole).put("bytes", file.bytes).put("sha256", file.sha256)
                    .put("package_name", file.packageName ?: JSONObject.NULL)
                    .put("global_string_count", file.globalStringCount).put("resource_entry_count", file.resourceEntryCount)
                    .put("decoded_value_count", file.decodedValueCount).put("strings", JSONArray(file.strings))
                    .put("entries", JSONArray(file.entries)).put("status", file.status) }))
                .put("report", resourceTableAnalysis.report))
            .put("android_binary_xml", JSONObject()
                .put("containers_inspected", binaryXmlAnalysis.containersInspected)
                .put("skipped", binaryXmlAnalysis.skipped)
                .put("truncated", binaryXmlAnalysis.truncated)
                .put("total_bytes", binaryXmlAnalysis.totalBytes)
                .put("files", JSONArray(binaryXmlAnalysis.files.map { file -> JSONObject()
                    .put("apk_role", file.apkRole).put("path", file.path).put("bytes", file.bytes)
                    .put("sha256", file.sha256).put("elements", file.elements)
                    .put("attributes", file.attributes).put("status", file.status).put("xml", file.xml) }))
                .put("report", binaryXmlAnalysis.report))
            .put("binary_inventory", JSONObject()
                .put("dex_count", binaryInventory.dexCount)
                .put("native_count", binaryInventory.nativeCount)
                .put("architectures", JSONArray(binaryInventory.architectures))
                .put("skipped", binaryInventory.skipped)
                .put("artifacts", JSONArray(binaryInventory.artifacts.map { item -> JSONObject()
                    .put("apk_role", item.apkRole).put("entry_path", item.entryPath)
                    .put("kind", item.kind).put("architecture", item.architecture)
                    .put("bytes", item.bytes).put("sha256", item.sha256 ?: JSONObject.NULL)
                    .put("hash_status", item.hashStatus) }))
                .put("report", binaryInventory.report))
            .put("evidence_coverage", JSONObject()
                .put("score", coverage.score)
                .put("domains", JSONArray(coverage.domains.map { d -> JSONObject()
                    .put("name", d.name).put("status", d.status).put("detail", d.detail) }))
                .put("report", coverage.report))
            .put("readable_asset_analysis", JSONObject()
                .put("files", JSONArray(readableAssetAnalysis.files.map { file -> JSONObject()
                    .put("apk_role", file.apkRole).put("path", file.path).put("bytes", file.bytes).put("sha256", file.sha256)
                    .put("lines", file.lines).put("language", file.language).put("content", file.content) }))
                .put("observations", JSONArray(readableAssetAnalysis.observations))
                .put("skipped", readableAssetAnalysis.skipped)
                .put("truncated", readableAssetAnalysis.truncated)
                .put("containers_inspected", readableAssetAnalysis.containersInspected)
                .put("total_bytes", readableAssetAnalysis.totalBytes)
                .put("report", readableAssetAnalysis.report))
            .put("evidence_ledger", JSONObject(ledger.json))
            .put("evidence_contradiction_review", contradictionReviewReport)
            .put("source_architecture_map", sourceArchitectureReport)
            .put("research_gap_analysis", researchGapReport)
            .put("universal_app_profile_report", universalProfile.report)
            .put("clean_room_brief", cleanRoomBrief)
            .put("smart_asset_collection_report", assetCollection?.report ?: JSONObject.NULL)
            .put("authorized_source_analysis", sourceReport)
            .put("manual_observations", observations)
            .put("gameplay_evidence_analysis", gameplayEvidence.json)
            .put("game_mechanics_evidence", mechanicsEvidence.json)
            .put("game_progression_evidence", progressionEvidence.json)
            .put("visual_workflow_evidence", visualWorkflowEvidence.json)
            .put("user_notes", notes)
            .put("screenshot_evidence", screenshotEvidence?.let { shot -> JSONObject()
                .put("file_name", shot.fileName).put("mime_type", shot.mimeType)
                .put("bytes", shot.bytes.size).put("sha256", shot.sha256)
                .put("added_at_utc", shot.addedAtUtc)
                .put("origin", "user-selected image; visual contents not interpreted") } ?: JSONObject.NULL)
            .put("full_text_report", report)
        jsonReport = evidence.toString(2)
        val reportValidation = FinalReportValidator.validate(report, jsonReport)
        report += "\n\n" + reportValidation.report
        evidence.put("final_report_validation", JSONObject()
            .put("ready", reportValidation.ready)
            .put("checks", JSONArray(reportValidation.checks.map { check -> JSONObject()
                .put("name", check.name).put("passed", check.passed).put("detail", check.detail) }))
            .put("report", reportValidation.report))
            .put("full_text_report", report)
        jsonReport = evidence.toString(2)
        val dossierResult = ChatGptDossierBuilder.build(report, jsonReport)
        chatGptDossier = if (reportValidation.ready && dossierResult.ready) dossierResult.content else ""
        dossierStatus = when {
            !reportValidation.ready -> "FINAL CHECK INCOMPLETE — ${reportValidation.checks.count { it.passed }}/${reportValidation.checks.size} checks passed. Fix warnings before export."
            else -> dossierResult.status + " | Final checks: ${reportValidation.checks.count { it.passed }}/${reportValidation.checks.size} passed."
        }
        deepResearchPrompt = DeepResearchPromptBuilder.build(report, jsonReport, observations, notes) +
            "\\n\\n[ADDITIONAL GAME-SPECIFIC PUBLIC WEB RESEARCH PROMPT]\\n" + publicGameResearchPack.chatGptPrompt
        fun csvCell(s: String) = "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""
        csvReport = "field,value\n" + listOf("app_name" to app.label, "package" to app.packageName, "version" to app.version, "permissions" to app.permissions.joinToString(";"), "architecture" to architecture.joinToString(";"), "sdk_fingerprints" to fingerprints.joinToString(";"), "observations" to observations, "notes" to notes, "screenshot_file" to (screenshotEvidence?.fileName ?: "not attached"), "screenshot_sha256" to (screenshotEvidence?.sha256 ?: "not attached"), "evidence_total" to ledger.entries.size.toString(), "evidence_verified" to verifiedEvidenceCount.toString(), "evidence_probable" to probableEvidenceCount.toString(), "evidence_unknown" to unknownEvidenceCount.toString(), "evidence_assumed" to completeness.assumed.toString(), "duplicate_record_candidates" to completeness.duplicateRecords.toString(), "missing_provenance_records" to completeness.missingProvenanceRecords.toString(), "analyzer_stage_score_percent" to completeness.stageScore.toString(), "research_pack_integrity_at_scan" to "NOT_CHECKED").joinToString("\n") { csvCell(it.first) + "," + csvCell(it.second) }
        masterPrompt = "ONE-PASS BUILD MODE: Read the entire FINAL CHATGPT REPORT, every file in the evidence ZIP including any user-selected screenshot attachment, full readable APK text appendix, full authorized source-code appendix, DEX class/method/opcode listing, decoded Android binary XML for manifest/layout/menu/navigation resources, decoded resources.arsc package/type/key/value samples, DEX/native string clues and inventories and every supplied attachment before acting. Confirm exactly which files were read and identify unreadable/missing files. Review the Unity package path fingerprint and its limits, research-completeness report, evidence-quality metrics, analyzer execution states and research gaps. Never treat the analyzer-stage execution score as a percentage of the app understood. Treat imported source as user-supplied evidence, not proof it matches the installed APK. Do not ask routine questions. Separate VERIFIED, PROBABLE, UNKNOWN and ASSUMED; cite exact APK paths, source paths and line numbers. For non-blocking gaps, choose sensible genre-appropriate defaults, record rationale/confidence in an ASSUMPTIONS register, and continue. Use the UNIVERSAL APP & GAME INTELLIGENCE PROFILE to choose the correct domain-specific research matrix. For games, inspect genre-specific mechanics, camera/world, entities, player roles, controls, rules/state transitions, AI, scoring/progression, win/loss/restart, audio/visuals and multiplayer. For puzzle games, separately inspect board topology, pieces, legal moves, objectives, hints, difficulty, generation and solvability. For non-game apps, map roles, screens, forms, workflows, data models, integrations, notifications, permissions, error recovery, offline behavior and business rules. Use every relevant code clue, resource, config, manifest/component, dependency and supplied source file. Do not claim DEX strings are decompiled source: if a proper authorized decompiler/parser is unavailable, state that limitation and continue from available evidence. Implement an ORIGINAL, complete, playable game with working project/source files, core loop, input, state, rules, UI, feedback, win/restart and responsive behavior. For non-game software, implement the core workflow end-to-end. Use original/properly licensed assets; never copy proprietary code, protected assets or branding. Run builds/tests where available, fix failures and report exact verified results. Never invent unseen source, server behavior, APIs, credentials or test outcomes. Ask only if a missing fact blocks safe or technically meaningful progress. Finish with implemented-vs-assumed matrix, acceptance tests, exact test evidence, run instructions and limitations. Use Hindi/Hinglish; preserve code identifiers.\n\n" + report
        status = "Scan complete for ${app.label}."
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 64.dp)) {
        Text("TechScan AI", style = MaterialTheme.typography.headlineMedium)
        Text("Offline-first technical evidence collector")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { refresh() }) { Text("Refresh apps") }
            OutlinedButton(onClick = { selected = null; report = ""; chatGptDossier = ""; dossierStatus = "Single-file dossier is generated after a successful scan."; status = "Select an app to scan." }) { Text("Home") }
        }
        OutlinedButton(
            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
            enabled = !apkImportBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (apkImportBusy) "Importing APK..." else "Import APK / split APK set") }
        Text(apkImportStatus, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Text(appListStatus, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { sourcePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Import source ZIP / code file")
        }
        Text(sourceStatus, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(
            onClick = { externalReportPicker.launch(arrayOf("text/plain", "text/csv", "application/json", "application/zip", "application/octet-stream")) },
            enabled = !externalImportBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (externalImportBusy) "Importing external reports..." else "Import external analysis reports (TXT / CSV / JSON / ZIP)") }
        Text(externalImportStatus, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(checked = authorizedServerAuthorizationConfirmed, onCheckedChange = { authorizedServerAuthorizationConfirmed = it })
            Text("I own these systems or have permission to assess them", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = { authorizedServerEvidencePicker.launch(arrayOf("text/plain", "application/json", "text/csv", "application/octet-stream")) },
            enabled = !authorizedServerImportBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (authorizedServerImportBusy) "Importing server evidence..." else "Import authorized DNS / TLS / API evidence") }
        Text(authorizedServerImportStatus, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { screenshotPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Import reviewed screenshot")
        }
        Text(screenshotStatus, style = MaterialTheme.typography.bodySmall)
        screenshotEvidence?.takeIf { it.ocrText.isNotBlank() }?.let { shot ->
            Text("OCR TEXT REVIEW — ${shot.fileName}", style = MaterialTheme.typography.labelLarge)
            Text(shot.ocrText.take(2_000), style = MaterialTheme.typography.bodySmall, maxLines = 14)
            Text("Check names, numbers and game labels manually; OCR may be inaccurate.", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { screenshotBatchPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }, modifier = Modifier.fillMaxWidth()) { Text("Import multiple screen screenshots (up to 50)") }
        Text(screenshotBatchStatus, style = MaterialTheme.typography.bodySmall)
        val reviewableOcr = screenshotEvidenceList.filter { it.ocrText.isNotBlank() }
        if (reviewableOcr.isNotEmpty()) {
            Text("OCR REVIEW — ${reviewableOcr.size} screenshot/video-frame record(s)", style = MaterialTheme.typography.labelLarge)
            reviewableOcr.take(5).forEach { shot ->
                Text("${shot.fileName} | ${shot.ocrStatus}", style = MaterialTheme.typography.labelMedium)
                Text(shot.ocrText.take(500), style = MaterialTheme.typography.bodySmall, maxLines = 5)
            }
            if (reviewableOcr.size > 5) Text("Preview limited to first 5 records; full bounded OCR text is included in the evidence dossier.", style = MaterialTheme.typography.bodySmall)
            Text("Review extracted text before sharing; OCR can be incomplete or inaccurate.", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { videoFramePicker.launch(arrayOf("video/mp4", "video/webm", "video/3gpp", "video/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Import video and extract up to 8 frames (5 min / 100 MB max)") }
        Text(videoFrameStatus, style = MaterialTheme.typography.bodySmall)
        if (screenshotEvidence != null) {
            TextButton(onClick = { screenshotEvidence = null; screenshotStatus = "Screenshot removed from the pending evidence bundle." }) {
                Text("Remove attached screenshot")
            }
        }
        if (sourceReport.isNotBlank()) {
            OutlinedButton(onClick = { onExport("txt", sourceReport) }, modifier = Modifier.fillMaxWidth()) {
                Text("Export source analysis report (.txt)")
            }
            OutlinedButton(onClick = { onExport("architecture", sourceArchitectureReport) }, modifier = Modifier.fillMaxWidth()) {
                Text("Export SOURCE ARCHITECTURE MAP (.txt)")
            }
            OutlinedButton(onClick = { onExport("cleanroom", cleanRoomBrief) }, modifier = Modifier.fillMaxWidth()) {
                Text("Export CLEAN-ROOM BRIEF — source-free (.txt)")
            }
            OutlinedButton(onClick = { onExport("cleanroom_ai", CleanRoomEvidenceBrief.buildAiHandoffPrompt(cleanRoomBrief, observations)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Export CLEAN-ROOM AI SPECIFICATION PROMPT (.txt)")
            }
        }
        if (selected == null) {
            OutlinedTextField(query, { query = it }, label = { Text("Search installed apps") }, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 500.dp)) {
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
            Text(status, style = MaterialTheme.typography.bodySmall)
            if (evidenceSummary.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    evidenceSummary.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                        Text(
                            line,
                            style = if (line.startsWith("EVIDENCE RECORDS") || line.startsWith("Analyzer outputs"))
                                MaterialTheme.typography.titleSmall
                            else MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (isScanning) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            OutlinedButton(onClick = {
                val target = selected!!
                val launchIntent = pm.getLaunchIntentForPackage(target.packageName)
                if (launchIntent == null) {
                    inspectionStatus = "No launchable activity found. You can still inspect manually and record notes."
                } else {
                    try {
                        launchIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                        inspectionStatus = "Opened " + target.label + ". Sign in directly if needed—never enter passwords or OTPs into TechScan AI. Return here to record what you see."
                    } catch (e: Exception) {
                        inspectionStatus = "Could not open target app: " + e.javaClass.simpleName
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Open target app for manual inspection") }
            Text(inspectionStatus, style = MaterialTheme.typography.bodySmall)
            Text("OPTIONAL ONLINE PUBLIC EVIDENCE", style = MaterialTheme.typography.titleMedium)
            Text("Paste a public HTTPS documentation or official information page. TechScan AI performs one bounded read-only fetch only after your confirmation. APK-discovered API/server URLs are clues only and are never contacted automatically.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(publicEvidenceUrl, { publicEvidenceUrl = it }, label = { Text("Public HTTPS documentation URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = publicEvidenceConsent, onCheckedChange = { publicEvidenceConsent = it })
                Text("I confirm this is a public page I am allowed to access and it contains no passwords, tokens or private data.", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(
                onClick = {
                    publicEvidenceBusy = true
                    publicEvidenceStatus = "Fetching the selected public page with safety limits..."
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            PublicOnlineEvidenceFetcher.fetch(publicEvidenceUrl, publicEvidenceConsent)
                        }
                        publicEvidenceBusy = false
                        publicEvidenceStatus = result.status
                        if (result.success) {
                            val combinedReport = report + "\n\n" + result.report
                            report = combinedReport
                            try {
                                val root = JSONObject(jsonReport)
                                root.put("full_text_report", combinedReport)
                                val sources = root.optJSONArray("public_online_sources") ?: JSONArray()
                                sources.put(JSONObject()
                                    .put("url", result.sourceUrl)
                                    .put("sha256", result.sha256)
                                    .put("status", "EXTERNAL_UNVERIFIED")
                                    .put("fetched_at_utc", java.time.Instant.now().toString()))
                                root.put("public_online_sources", sources)
                                jsonReport = root.toString(2)
                                val dossier = ChatGptDossierBuilder.build(combinedReport, jsonReport)
                                if (dossier.ready) chatGptDossier = dossier.content
                                else dossierStatus = "Online evidence added; regenerate the dossier after checking: " + dossier.status
                            } catch (e: Exception) {
                                publicEvidenceStatus = "Page imported into readable report, but JSON update needs review: " + e.javaClass.simpleName
                            }
                        }
                    }
                },
                enabled = !publicEvidenceBusy && publicEvidenceUrl.isNotBlank() && publicEvidenceConsent && report.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (publicEvidenceBusy) "Fetching public evidence..." else "Fetch selected public page") }
            Text(publicEvidenceStatus, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                val manager = context.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                captureConsent.launch(manager.createScreenCaptureIntent())
            }, modifier = Modifier.fillMaxWidth()) { Text("Capture visible screen") }
            Text(captureStatus, style = MaterialTheme.typography.bodySmall)
            Text("Warning: Capture may include private screen content. Check the target screen first and review the image before sharing. Some apps block screenshots.", style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    val target = selected ?: return@Button
                    isScanning = true
                    status = "Scanning " + target.label + "; this may take a little while..."
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                Snapshot.withMutableSnapshot {
                                    scan(target)
                                }
                            }
                        } catch (e: Exception) {
                            status = "Scan failed safely: " + e.javaClass.simpleName + ". No complete report was generated."
                        } finally {
                            isScanning = false
                        }
                    }
                },
                enabled = !isScanning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isScanning) "Scanning technical evidence..." else "Scan technical evidence")
            }
            Text("Visual asset collection now runs automatically during Scan. Supported: GLB, GLTF, images, and KTX; unknown-rights files stay quarantined and are not approved for reuse.", style = MaterialTheme.typography.bodySmall)
            Text(assetStatus, style = MaterialTheme.typography.bodySmall)
            if (assetCollection != null) {
                OutlinedButton(onClick = { onExportAssetZip(assetCollection!!.archive) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Export asset stock (ZIP)")
                }
            }
            OutlinedTextField(observations, { observations = it }, label = { Text("Gameplay or screen observations") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Text("Structured format (one per line): screen | action | expected result | observed result | screenshot/file reference. Example: Board | Dice roll | Dice shows a number | Dice showed 6 | screen-01.png. The analyzer marks these as user-reported, not independently verified.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(mechanicsNotes, { mechanicsNotes = it }, label = { Text("Game mechanics: triggers, conditions and effects") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            OutlinedTextField(progressionNotes, { progressionNotes = it }, label = { Text("Game progression: levels, XP, rewards, resources and unlocks") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Text("One per line: category | item/level/resource | trigger/requirement | change/outcome | evidence reference. Categories: LEVEL, XP, CURRENCY, RESOURCE, REWARD, COST, UNLOCK, UPGRADE, INVENTORY, QUEST, RANK, ENERGY, CHECKPOINT, ACHIEVEMENT, OTHER. Entries remain user-reported.", style = MaterialTheme.typography.bodySmall)
            Text("One per line: mechanic | trigger | conditions | effect/result | evidence reference. Example: Token capture | token lands on opponent | opponent not safe | token returns to base | screen-12.png. Entries remain user-reported, not independently verified.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(notes, { notes = it }, label = { Text("Personal notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("FINAL REPORT & GENERATION", style = MaterialTheme.typography.titleMedium)
                    if (report.isBlank()) {
                        Text(
                            if (isScanning) "Technical scan chal raha hai. Scan complete hone par final report aur ChatGPT dossier automatically generate honge."
                            else "Final report abhi generate nahi hui. Pehle upar 'Scan technical evidence' dabayein. Scan complete hote hi report, validation aur single-file ChatGPT dossier yahin available honge.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                            Text(if (isScanning) "Final report generation in progress..." else "Final report: scan required")
                        }
                    } else {
                        Text("Final report generated. Neeche export controls available hain.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (report.isNotBlank()) {
                Text("Final verification complete. Ek consolidated report mein readable findings aur complete structured evidence dono honge.", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = { onExport("dossier", chatGptDossier) },
                    enabled = chatGptDossier.isNotBlank() && !isScanning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Download ONE Complete Game Intelligence Report")
                }
                Text(dossierStatus, style = MaterialTheme.typography.bodySmall)
                Text("Single TXT file: final report, evidence ledger, APK/DEX/Unity findings, research gaps, source analysis, provenance, limitations and JSON appendix. Unknown or unavailable evidence is labelled; it is never invented.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = { showAdvancedExports = !showAdvancedExports },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showAdvancedExports) "Hide additional export options" else "Additional exports (optional)")
                }
                if (showAdvancedExports) {
                    OutlinedButton(onClick = { onExport("txt", report) }, modifier = Modifier.fillMaxWidth()) { Text("Readable report only (.txt)") }
                    OutlinedButton(onClick = { onExport("json", jsonReport) }, modifier = Modifier.fillMaxWidth()) { Text("Evidence data (.json)") }
                    OutlinedButton(onClick = { onExport("csv", csvReport) }, modifier = Modifier.fillMaxWidth()) { Text("Evidence summary (.csv)") }
                    OutlinedButton(onClick = { onExport("prompt", masterPrompt) }, modifier = Modifier.fillMaxWidth()) { Text("ChatGPT master prompt (.txt)") }
                    OutlinedButton(onClick = { onExport("research", deepResearchPrompt) }, modifier = Modifier.fillMaxWidth()) { Text("Deep research prompt (.txt)") }
                    OutlinedButton(onClick = { onExport("research_analysis", researchAnalysisReport) }, modifier = Modifier.fillMaxWidth()) { Text("Research gap analysis (.txt)") }
                    Button(onClick = {
                        val bundle = EvidenceBundleExporter.build(report, jsonReport, csvReport, masterPrompt, screenshotEvidence, deepResearchPrompt, sourceArchitectureReport, researchAnalysisReport, cleanRoomBrief, assetCollection?.report ?: "", chatGptDossier, additionalScreenshots = screenshotEvidenceList)
                        val audit = ResearchPackAudit.validate(bundle)
                        researchPackAuditReport = audit.report
                        if (audit.ready) onExportZip(bundle)
                    }, modifier = Modifier.fillMaxWidth()) { Text("Advanced: validate and export evidence ZIP") }
                    Text(researchPackAuditReport, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { onExport("research_pack_audit", researchPackAuditReport) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Export ZIP integrity audit (.txt)")
                    }
                }
            }
            TextButton(onClick = { selected = null }) { Text("Choose another app") }
        }
    }
}
