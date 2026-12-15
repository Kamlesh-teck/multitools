package com.smarttoolspro.app.features.scanner

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import com.smarttoolspro.app.features.image.ExportImageFormat
import com.smarttoolspro.app.features.image.ImageEngine
import com.smarttoolspro.app.features.image.ImageEngine.awaitTask
import com.smarttoolspro.app.features.image.PassportStandard
import kotlinx.coroutines.launch
import kotlin.math.hypot

private enum class DocFilterMode(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Enhanced"),
    BW("Black & White"),
    GRAYSCALE("Grayscale")
}

private data class ScannedPage(
    val id: Long,
    val rawBitmap: Bitmap,
    val processedBitmap: Bitmap,
    val corners: List<Pair<Float, Float>>,
    val filterMode: DocFilterMode = DocFilterMode.ORIGINAL,
    val isCropped: Boolean = false
)

private suspend fun buildProcessedPage(
    raw: Bitmap,
    corners: List<Pair<Float, Float>>,
    mode: DocFilterMode,
    applyPerspective: Boolean,
    id: Long = System.nanoTime()
): ScannedPage {
    val warped = if (applyPerspective) {
        ImageEngine.perspectiveWarp(raw, corners)
    } else {
        raw.copy(Bitmap.Config.ARGB_8888, false)
    }
    val filtered = when (mode) {
        DocFilterMode.ORIGINAL -> warped
        DocFilterMode.ENHANCED -> ImageEngine.applyDocumentEnhancement(warped)
        DocFilterMode.BW -> ImageEngine.applyBlackAndWhite(warped)
        DocFilterMode.GRAYSCALE -> ImageEngine.applyGrayscale(warped)
    }
    return ScannedPage(
        id = id,
        rawBitmap = raw,
        processedBitmap = filtered,
        corners = corners,
        filterMode = mode,
        isCropped = applyPerspective
    )
}

private suspend fun saveBitmapDirectToDownloads(
    context: Context,
    bitmap: Bitmap,
    format: ExportImageFormat,
    fileName: String
): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val mime = if (format == ExportImageFormat.PNG) "image/png" else "image/jpeg"
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mime)
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SmartToolsPro")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
    ImageEngine.saveBitmapToUri(context, bitmap, uri, format, 95)
    values.clear()
    values.put(MediaStore.Downloads.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    return "Downloads/SmartToolsPro/$fileName"
}

private suspend fun savePdfDirectToDownloads(
    context: Context,
    bitmaps: List<Bitmap>,
    fileName: String
): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SmartToolsPro")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
    ImageEngine.bitmapsToPdf(context, bitmaps, uri)
    values.clear()
    values.put(MediaStore.Downloads.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    return "Downloads/SmartToolsPro/$fileName"
}

@Composable
fun ScannerToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val scannerSubTools = remember {
        listOf(
            ToolItem("scan_hd", "HD Scan", "High-res camera scan", ToolCategory.SCANNER, Icons.Rounded.CameraAlt),
            ToolItem("scan_edge", "Auto Edge", "Detect document borders", ToolCategory.SCANNER, Icons.Rounded.CropFree),
            ToolItem("scan_manual_crop", "Manual Crop", "4-corner perspective crop", ToolCategory.SCANNER, Icons.Rounded.Crop),
            ToolItem("scan_auto_crop", "Auto Crop", "Automatic page framing", ToolCategory.SCANNER, Icons.Rounded.AutoFixHigh),
            ToolItem("scan_enhance", "Enhance", "Boost clarity & contrast", ToolCategory.SCANNER, Icons.Rounded.Tune),
            ToolItem("scan_bw", "B&W Filter", "Crisp B&W document look", ToolCategory.SCANNER, Icons.Rounded.Contrast),
            ToolItem("scan_grayscale", "Grayscale", "Clean grayscale output", ToolCategory.SCANNER, Icons.Rounded.FilterBAndW),
            ToolItem("scan_multipage", "Multi-page", "Scan & reorder multiple pages", ToolCategory.SCANNER, Icons.Rounded.FileCopy),
            ToolItem("scan_ocr", "OCR Text", "Extract text from image", ToolCategory.SCANNER, Icons.Rounded.TextFields),
            ToolItem("scan_qr", "QR Scanner", "Scan QR & barcodes", ToolCategory.SCANNER, Icons.Rounded.QrCodeScanner),
            ToolItem("scan_passport", "Passport Photo", "Standard passport sizing", ToolCategory.SCANNER, Icons.Rounded.Badge),
            ToolItem("scan_id_card", "ID Card", "Front & back on one page", ToolCategory.SCANNER, Icons.Rounded.CreditCard),
            ToolItem("scan_to_pdf", "Doc to PDF", "Export scans as PDF", ToolCategory.SCANNER, Icons.Rounded.PictureAsPdf)
        )
    }

    var selectedId by remember(tool.id) {
        mutableStateOf(if (scannerSubTools.any { it.id == tool.id }) tool.id else "scan_hd")
    }
    val activeTool = scannerSubTools.firstOrNull { it.id == selectedId } ?: scannerSubTools.first()

    // Shared Workspace State across ALL 13 Scanner Tools
    var pages by remember { mutableStateOf<List<ScannedPage>>(emptyList()) }
    var activePageIndex by remember { mutableIntStateOf(0) }
    var showCamera by remember { mutableStateOf(false) }
    var globalLoading by remember { mutableStateOf(false) }
    var globalError by remember { mutableStateOf<String?>(null) }
    var globalSuccess by remember { mutableStateOf<String?>(null) }

    val safeIndex = activePageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val activePage = pages.getOrNull(safeIndex)

    fun ingestUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            globalLoading = true
            globalError = null
            globalSuccess = null
            runCatching {
                val autoCrop = activeTool.id == "scan_auto_crop"
                val defaultMode = when (activeTool.id) {
                    "scan_enhance" -> DocFilterMode.ENHANCED
                    "scan_bw" -> DocFilterMode.BW
                    "scan_grayscale" -> DocFilterMode.GRAYSCALE
                    else -> DocFilterMode.ORIGINAL
                }
                val newPages = uris.map { uri ->
                    val raw = ImageEngine.loadBitmapWithExif(context, uri, 1800)
                    val corners = ImageEngine.detectDocumentCorners(raw)
                    buildProcessedPage(raw, corners, defaultMode, autoCrop)
                }
                val startIdx = pages.size
                pages = pages + newPages
                activePageIndex = startIdx
                globalSuccess = "Loaded ${newPages.size} page(s) into Scanner Studio."
            }.onFailure {
                globalError = it.message ?: "Failed to load image."
            }
            globalLoading = false
        }
    }

    fun updateActivePage(updated: ScannedPage) {
        if (safeIndex in pages.indices) {
            pages = pages.mapIndexed { i, p -> if (i == safeIndex) updated else p }
        }
    }

    fun addBitmapAsPage(bmp: Bitmap, label: String) {
        scope.launch {
            val corners = ImageEngine.detectDocumentCorners(bmp)
            val newPage = buildProcessedPage(bmp, corners, DocFilterMode.ORIGINAL, applyPerspective = false)
            pages = pages + newPage
            activePageIndex = pages.lastIndex
            globalSuccess = "$label added as Page ${pages.size}."
        }
    }

    val mlScannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val uris = scanResult?.pages?.map { it.imageUri }.orEmpty()
            ingestUris(uris)
        }
    }

    val pickGalleryMulti = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        ingestUris(uris)
    }

    val saveAsJpgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        val bmp = activePage?.processedBitmap
        if (uri != null && bmp != null) {
            scope.launch {
                globalLoading = true
                runCatching {
                    ImageEngine.saveBitmapToUri(context, bmp, uri, ExportImageFormat.JPEG, 95)
                }.onSuccess {
                    globalSuccess = "Saved JPG successfully."
                    onRecordHistory("Saved Scan JPG", uri.toString())
                }.onFailure { globalError = it.message }
                globalLoading = false
            }
        }
    }

    val saveAsPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val allBitmaps = pages.map { it.processedBitmap }
        if (uri != null && allBitmaps.isNotEmpty()) {
            scope.launch {
                globalLoading = true
                runCatching {
                    ImageEngine.bitmapsToPdf(context, allBitmaps, uri)
                }.onSuccess {
                    globalSuccess = "Saved ${allBitmaps.size}-page PDF successfully."
                    onRecordHistory("Saved ${allBitmaps.size}-page Scan PDF", uri.toString())
                }.onFailure { globalError = it.message }
                globalLoading = false
            }
        }
    }

    fun triggerDownloadJpg() {
        val bmp = activePage?.processedBitmap ?: return
        scope.launch {
            globalLoading = true
            globalError = null
            runCatching {
                val fileName = "Scan_Page${safeIndex + 1}_${System.currentTimeMillis()}.jpg"
                saveBitmapDirectToDownloads(context, bmp, ExportImageFormat.JPEG, fileName)
            }.onSuccess { savedPath ->
                if (savedPath != null) {
                    globalSuccess = "Downloaded to $savedPath"
                    onRecordHistory("Downloaded Scan JPG", savedPath)
                } else {
                    saveAsJpgLauncher.launch("Scan_Page${safeIndex + 1}_${System.currentTimeMillis()}.jpg")
                }
            }.onFailure { globalError = it.message }
            globalLoading = false
        }
    }

    fun triggerDownloadPdf() {
        val allBitmaps = pages.map { it.processedBitmap }
        if (allBitmaps.isEmpty()) return
        scope.launch {
            globalLoading = true
            globalError = null
            runCatching {
                val fileName = "SmartScan_${allBitmaps.size}Pages_${System.currentTimeMillis()}.pdf"
                savePdfDirectToDownloads(context, allBitmaps, fileName)
            }.onSuccess { savedPath ->
                if (savedPath != null) {
                    globalSuccess = "Downloaded PDF to $savedPath"
                    onRecordHistory("Downloaded ${allBitmaps.size}-page Scan PDF", savedPath)
                } else {
                    saveAsPdfLauncher.launch("SmartScan_${System.currentTimeMillis()}.pdf")
                }
            }.onFailure { globalError = it.message }
            globalLoading = false
        }
    }

    // Automatically apply filter/auto-crop when switching to those tool tabs with an active page
    LaunchedEffect(activeTool.id, safeIndex) {
        val page = activePage ?: return@LaunchedEffect
        when (activeTool.id) {
            "scan_auto_crop" -> if (!page.isCropped) {
                val detected = ImageEngine.detectDocumentCorners(page.rawBitmap)
                updateActivePage(buildProcessedPage(page.rawBitmap, detected, page.filterMode, applyPerspective = true, id = page.id))
            }
            "scan_enhance" -> if (page.filterMode != DocFilterMode.ENHANCED) {
                updateActivePage(buildProcessedPage(page.rawBitmap, page.corners, DocFilterMode.ENHANCED, page.isCropped, id = page.id))
            }
            "scan_bw" -> if (page.filterMode != DocFilterMode.BW) {
                updateActivePage(buildProcessedPage(page.rawBitmap, page.corners, DocFilterMode.BW, page.isCropped, id = page.id))
            }
            "scan_grayscale" -> if (page.filterMode != DocFilterMode.GRAYSCALE) {
                updateActivePage(buildProcessedPage(page.rawBitmap, page.corners, DocFilterMode.GRAYSCALE, page.isCropped, id = page.id))
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Sub-Tools Switcher Strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(scannerSubTools, key = { it.id }) { subTool ->
                FilterChip(
                    selected = subTool.id == activeTool.id,
                    onClick = { selectedId = subTool.id },
                    label = { Text(subTool.title) },
                    leadingIcon = {
                        Icon(
                            imageVector = subTool.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }
        HorizontalDivider()

        // 2. Persistent Scan Input & Quick Download Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = {
                        if (activity == null) return@Button
                        val opts = GmsDocumentScannerOptions.Builder()
                            .setGalleryImportAllowed(true)
                            .setPageLimit(25)
                            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                            .build()
                        scope.launch {
                            runCatching {
                                val sender = GmsDocumentScanning.getClient(opts).getStartScanIntent(activity).awaitTask()
                                mlScannerLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            }.onFailure {
                                showCamera = true
                                globalError = "Smart scanner unavailable; opened direct CameraX."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Scan", maxLines = 1)
                }

                OutlinedButton(
                    onClick = { showCamera = !showCamera },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (showCamera) "Close" else "Camera", maxLines = 1)
                }

                OutlinedButton(
                    onClick = { pickGalleryMulti.launch("image/*") },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Gallery", maxLines = 1)
                }
            }

            // Shared Pages Thumbnail Strip + Download/Save Bar
            if (pages.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(pages, key = { _, item -> item.id }) { idx, page ->
                        val isSelected = idx == safeIndex
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.clickable { activePageIndex = idx }
                        ) {
                            Row(
                                modifier = Modifier.padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    bitmap = page.processedBitmap.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    modifier = Modifier.size(34.dp, 44.dp),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "P${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }

                // Direct Download JPG / Download PDF / Share Strip
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = { triggerDownloadJpg() },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("JPG", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = { triggerDownloadPdf() },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF (${pages.size})", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val bmp = activePage?.processedBitmap ?: return@OutlinedButton
                            scope.launch {
                                val file = ImageEngine.saveBitmapToCacheFile(context, bmp, "scan_", ExportImageFormat.JPEG)
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                StorageUtils.shareUri(context, uri, "image/jpeg")
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share", maxLines = 1)
                    }
                }
            }
        }
        HorizontalDivider()

        // 3. Active Tool Workspace
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ScannerStatusCard(globalLoading, globalError, globalSuccess, activePage?.processedBitmap)

                if (showCamera) {
                    CameraPhotoCaptureCard(
                        onImageCaptured = { uri ->
                            showCamera = false
                            ingestUris(listOf(uri))
                        },
                        onError = { globalError = it }
                    )
                }

                when (activeTool.id) {
                    "scan_hd", "scan_edge", "scan_manual_crop", "scan_auto_crop", "scan_enhance", "scan_bw", "scan_grayscale" -> {
                        UnifiedSinglePageEditorSection(
                            tool = activeTool,
                            page = activePage,
                            pageNumber = safeIndex + 1,
                            totalPages = pages.size,
                            onUpdatePage = { updated -> updateActivePage(updated) },
                            onApplyFilterToAll = { mode ->
                                scope.launch {
                                    globalLoading = true
                                    pages = pages.map { p ->
                                        buildProcessedPage(p.rawBitmap, p.corners, mode, p.isCropped, id = p.id)
                                    }
                                    globalSuccess = "Applied ${mode.label} to all ${pages.size} page(s)."
                                    globalLoading = false
                                }
                            },
                            onDownloadJpg = { triggerDownloadJpg() },
                            onDownloadPdf = { triggerDownloadPdf() },
                            onSaveAsJpg = { saveAsJpgLauncher.launch("Scan_P${safeIndex + 1}_${System.currentTimeMillis()}.jpg") },
                            onSaveAsPdf = { saveAsPdfLauncher.launch("SmartScan_${System.currentTimeMillis()}.pdf") }
                        )
                    }

                    "scan_multipage", "scan_to_pdf" -> {
                        UnifiedMultiPageSection(
                            pages = pages,
                            activeIndex = safeIndex,
                            onSelectPage = { activePageIndex = it },
                            onMovePage = { from, to ->
                                if (from in pages.indices && to in pages.indices) {
                                    val mutable = pages.toMutableList()
                                    val item = mutable.removeAt(from)
                                    mutable.add(to, item)
                                    pages = mutable
                                    activePageIndex = to
                                }
                            },
                            onDeletePage = { idx ->
                                if (idx in pages.indices) {
                                    pages = pages.filterIndexed { i, _ -> i != idx }
                                    activePageIndex = activePageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                }
                            },
                            onApplyFilterToAll = { mode ->
                                scope.launch {
                                    globalLoading = true
                                    pages = pages.map { p ->
                                        buildProcessedPage(p.rawBitmap, p.corners, mode, p.isCropped, id = p.id)
                                    }
                                    globalSuccess = "Applied ${mode.label} to all pages."
                                    globalLoading = false
                                }
                            },
                            onDownloadPdf = { triggerDownloadPdf() },
                            onSaveAsPdf = { saveAsPdfLauncher.launch("SmartScan_${pages.size}Pages_${System.currentTimeMillis()}.pdf") }
                        )
                    }

                    "scan_ocr" -> {
                        OcrScannerScreen(
                            activeScanBitmap = activePage?.processedBitmap,
                            onRecordHistory = onRecordHistory
                        )
                    }

                    "scan_qr" -> {
                        QrScannerScreen(
                            activeScanBitmap = activePage?.processedBitmap,
                            onRecordHistory = onRecordHistory
                        )
                    }

                    "scan_passport" -> {
                        ScannerPassportScreen(
                            onRecordHistory = onRecordHistory,
                            initialBitmap = activePage?.processedBitmap,
                            onAddToWorkspace = { bmp -> addBitmapAsPage(bmp, "Passport Sheet") }
                        )
                    }

                    "scan_id_card" -> {
                        IdCardScannerScreen(
                            initialFrontBitmap = pages.getOrNull(0)?.processedBitmap,
                            initialBackBitmap = pages.getOrNull(1)?.processedBitmap,
                            onAddToWorkspace = { bmp -> addBitmapAsPage(bmp, "ID Card") },
                            onRecordHistory = onRecordHistory
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerStatusCard(
    loading: Boolean,
    error: String?,
    success: String?,
    shareBitmap: Bitmap? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (loading) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (!error.isNullOrBlank()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(error, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
        }
    }
    if (!success.isNullOrBlank()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(success, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.weight(1f))
                if (shareBitmap != null) {
                    TextButton(onClick = {
                        scope.launch {
                            val file = ImageEngine.saveBitmapToCacheFile(context, shareBitmap, "scan_", ExportImageFormat.PNG)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            StorageUtils.shareUri(context, uri, "image/png")
                        }
                    }) { Text("Share") }
                }
            }
        }
    }
}

// 1-7: Unified Single Page Crop, Edge, Enhance, B&W, Grayscale
@Composable
private fun UnifiedSinglePageEditorSection(
    tool: ToolItem,
    page: ScannedPage?,
    pageNumber: Int,
    totalPages: Int,
    onUpdatePage: (ScannedPage) -> Unit,
    onApplyFilterToAll: (DocFilterMode) -> Unit,
    onDownloadJpg: () -> Unit,
    onDownloadPdf: () -> Unit,
    onSaveAsJpg: () -> Unit,
    onSaveAsPdf: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var editingCorners by remember(tool.id) {
        mutableStateOf(tool.id == "scan_manual_crop" || tool.id == "scan_edge")
    }
    var draftCorners by remember(page?.id) {
        mutableStateOf(page?.corners ?: listOf(0.08f to 0.08f, 0.92f to 0.08f, 0.92f to 0.92f, 0.08f to 0.92f))
    }
    var activeCornerIndex by remember { mutableIntStateOf(-1) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var busy by remember { mutableStateOf(false) }

    if (page == null) {
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Text("No Document Loaded Yet", fontWeight = FontWeight.Bold)
                Text(
                    "Tap Scan, Camera, or Gallery above. Once loaded, your scan stays active across all 13 tools (Crop, Enhance, B&W, OCR, ID Card & PDF).",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        return
    }

    Text(
        "Editing Page $pageNumber of $totalPages • Mode: ${page.filterMode.label}${if (page.isCropped) " • Cropped" else ""}",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary
    )

    val displayBmp = if (editingCorners) page.rawBitmap else page.processedBitmap

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .onSizeChanged { boxSize = it }
    ) {
        Image(
            bitmap = displayBmp.asImageBitmap(),
            contentDescription = "Scan Preview",
            modifier = Modifier.fillMaxWidth(),
            contentScale = ContentScale.FillWidth
        )

        if (editingCorners) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(draftCorners, boxSize) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val w = boxSize.width.toFloat().coerceAtLeast(1f)
                                val h = boxSize.height.toFloat().coerceAtLeast(1f)
                                activeCornerIndex = draftCorners.indices.minByOrNull { idx ->
                                    hypot(draftCorners[idx].first * w - start.x, draftCorners[idx].second * h - start.y)
                                } ?: -1
                            },
                            onDrag = { change, _ ->
                                if (activeCornerIndex in 0..3) {
                                    val w = boxSize.width.toFloat().coerceAtLeast(1f)
                                    val h = boxSize.height.toFloat().coerceAtLeast(1f)
                                    val nx = (change.position.x / w).coerceIn(0f, 1f)
                                    val ny = (change.position.y / h).coerceIn(0f, 1f)
                                    draftCorners = draftCorners.mapIndexed { idx, p ->
                                        if (idx == activeCornerIndex) nx to ny else p
                                    }
                                }
                            },
                            onDragEnd = { activeCornerIndex = -1 }
                        )
                    }
            ) {
                val pts = draftCorners.map { Offset(it.first * size.width, it.second * size.height) }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                drawPath(path, Color(0xFF1E88E5), style = Stroke(width = 4f))
                pts.forEach { pt ->
                    drawCircle(Color(0xFF1E88E5), radius = 18f, center = pt)
                    drawCircle(Color.White, radius = 8f, center = pt)
                }
            }
        }
    }

    if (editingCorners) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        draftCorners = ImageEngine.detectDocumentCorners(page.rawBitmap)
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Auto Edges") }

            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        val updated = buildProcessedPage(page.rawBitmap, draftCorners, page.filterMode, applyPerspective = true, id = page.id)
                        onUpdatePage(updated)
                        editingCorners = false
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Apply Crop") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { editingCorners = true },
                modifier = Modifier.weight(1f)
            ) { Text("Adjust 4-Corner Crop") }

            if (page.isCropped) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            val reset = buildProcessedPage(page.rawBitmap, page.corners, page.filterMode, applyPerspective = false, id = page.id)
                            onUpdatePage(reset)
                            busy = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Reset Crop") }
            }
        }
    }

    // Filter Selector
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(DocFilterMode.entries) { mode ->
            FilterChip(
                selected = page.filterMode == mode,
                onClick = {
                    scope.launch {
                        busy = true
                        val updated = buildProcessedPage(page.rawBitmap, page.corners, mode, page.isCropped, id = page.id)
                        onUpdatePage(updated)
                        busy = false
                    }
                },
                label = { Text(mode.label) }
            )
        }
    }

    if (totalPages > 1) {
        OutlinedButton(
            onClick = { onApplyFilterToAll(page.filterMode) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Apply '${page.filterMode.label}' to All $totalPages Pages")
        }
    }

    // Explicit Download & Save Buttons
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onDownloadJpg, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Download JPG")
        }
        Button(onClick = onDownloadPdf, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Download PDF")
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onSaveAsJpg, modifier = Modifier.weight(1f)) {
            Text("Save As JPG...")
        }
        OutlinedButton(onClick = onSaveAsPdf, modifier = Modifier.weight(1f)) {
            Text("Save As PDF...")
        }
    }
}

// 8 & 13: Multi-page Manager & Document to PDF
@Composable
private fun UnifiedMultiPageSection(
    pages: List<ScannedPage>,
    activeIndex: Int,
    onSelectPage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onApplyFilterToAll: (DocFilterMode) -> Unit,
    onDownloadPdf: () -> Unit,
    onSaveAsPdf: () -> Unit
) {
    if (pages.isEmpty()) {
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.FileCopy, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Text("No Pages in Document", fontWeight = FontWeight.Bold)
                Text("Use Scan, Camera, or Gallery above to add one or multiple pages.", style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }

    Text("Batch Filter for All ${pages.size} Pages", style = MaterialTheme.typography.labelLarge)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(DocFilterMode.entries) { mode ->
            FilterChip(
                selected = false,
                onClick = { onApplyFilterToAll(mode) },
                label = { Text("All: ${mode.label}") }
            )
        }
    }

    pages.forEachIndexed { idx, page ->
        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectPage(idx) }
        ) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    bitmap = page.processedBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp, 72.dp),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Page ${idx + 1}" + if (idx == activeIndex) " (Active)" else "",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${page.filterMode.label}${if (page.isCropped) " • Cropped" else ""}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (idx > 0) {
                    IconButton(onClick = { onMovePage(idx, idx - 1) }) {
                        Icon(Icons.Rounded.ArrowUpward, "Move Up")
                    }
                }
                if (idx < pages.lastIndex) {
                    IconButton(onClick = { onMovePage(idx, idx + 1) }) {
                        Icon(Icons.Rounded.ArrowDownward, "Move Down")
                    }
                }
                IconButton(onClick = { onDeletePage(idx) }) {
                    Icon(Icons.Rounded.Delete, "Remove")
                }
            }
        }
    }

    Button(
        onClick = onDownloadPdf,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Download, null)
        Spacer(Modifier.width(8.dp))
        Text("Download ${pages.size}-Page PDF to Downloads")
    }

    OutlinedButton(
        onClick = onSaveAsPdf,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Save As PDF (Choose Folder)...")
    }
}

// 9. OCR TEXT RECOGNITION (Connected to Active Scan)
@Composable
private fun OcrScannerScreen(
    activeScanBitmap: Bitmap? = null,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var extractedText by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    fun runOcrOnBitmap(bmp: Bitmap) {
        scope.launch {
            loading = true; error = null; success = null
            runCatching {
                ImageEngine.recognizeText(bmp)
            }.onSuccess { text ->
                extractedText = text
                success = if (text.isBlank()) "No readable text found." else "Extracted ${text.length} characters from active scan."
                if (text.isNotBlank()) onRecordHistory("OCR extracted ${text.length} chars", null)
            }.onFailure { error = it.message ?: "OCR failed." }
            loading = false
        }
    }

    LaunchedEffect(activeScanBitmap) {
        if (activeScanBitmap != null) {
            runOcrOnBitmap(activeScanBitmap)
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 2000) }
                    .onSuccess { bmp -> runOcrOnBitmap(bmp) }
                    .onFailure { error = it.message }
            }
        }
    }

    val saveTxtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && extractedText.isNotBlank()) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(extractedText.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess { success = "Saved OCR text as .TXT file." }
                    .onFailure { error = it.message }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScannerStatusCard(loading, error, success)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (activeScanBitmap != null) {
                Button(onClick = { runOcrOnBitmap(activeScanBitmap) }, modifier = Modifier.weight(1f)) {
                    Text("Re-run on Active Scan")
                }
            }
            OutlinedButton(onClick = { pickImage.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text("Pick Other Image")
            }
        }
        OutlinedTextField(
            value = extractedText,
            onValueChange = { extractedText = it },
            label = { Text("Recognized Text") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp)
        )
        if (extractedText.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("OCR Text", extractedText))
                        success = "Copied OCR text to clipboard."
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Text")
                }
                OutlinedButton(
                    onClick = { saveTxtLauncher.launch("ocr_text_${System.currentTimeMillis()}.txt") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save .TXT")
                }
            }
        }
    }
}

// 10. QR CODE SCANNER (Connected to Active Scan + Live Camera)
@Composable
private fun QrScannerScreen(
    activeScanBitmap: Bitmap? = null,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scannedValue by remember { mutableStateOf("") }
    var liveCamera by remember { mutableStateOf(activeScanBitmap == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeScanBitmap) {
        if (activeScanBitmap != null) {
            runCatching { ImageEngine.scanBarcodesFromBitmap(activeScanBitmap) }
                .onSuccess { codes ->
                    if (codes.isNotEmpty()) {
                        scannedValue = codes.joinToString("\n")
                        success = "Detected QR/Barcode from active scan."
                        onRecordHistory("Scanned QR/Barcode from active scan", null)
                    }
                }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bmp = ImageEngine.loadBitmapWithExif(context, uri, 1600)
                    ImageEngine.scanBarcodesFromBitmap(bmp)
                }.onSuccess { codes ->
                    if (codes.isEmpty()) {
                        error = "No QR or barcode found in image."
                    } else {
                        scannedValue = codes.joinToString("\n")
                        onRecordHistory("Scanned QR/Barcode from image", null)
                    }
                }.onFailure { error = it.message }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScannerStatusCard(false, error, success)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { liveCamera = !liveCamera }, modifier = Modifier.weight(1f)) {
                Text(if (liveCamera) "Pause Live Camera" else "Start Live Camera")
            }
            OutlinedButton(onClick = { pickImage.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text("Scan Other Image")
            }
        }
        if (liveCamera) {
            LiveQrCameraBox(
                onCodeDetected = { value ->
                    if (scannedValue != value) {
                        scannedValue = value
                        onRecordHistory("Scanned QR code", null)
                    }
                },
                onError = { error = it }
            )
        }
        OutlinedTextField(
            value = scannedValue,
            onValueChange = { scannedValue = it },
            label = { Text("Scanned QR / Barcode Content") },
            modifier = Modifier.fillMaxWidth()
        )
        if (scannedValue.isNotBlank()) {
            Button(
                onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("QR Result", scannedValue))
                    success = "Copied scanned result to clipboard."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Copy Result") }
        }
    }
}

// 11. PASSPORT PHOTO MAKER (Connected to Active Scan + ImageToolsScreen Compatible)
@Composable
fun ScannerPassportScreen(
    onRecordHistory: (String, String?) -> Unit,
    initialBitmap: Bitmap? = null,
    onAddToWorkspace: ((Bitmap) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceBmp by remember(initialBitmap) { mutableStateOf(initialBitmap) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var standard by remember { mutableStateOf(PassportStandard.INDIA_EU) }
    var printableSheet by remember { mutableStateOf(true) }
    var bgColorChoice by remember { mutableStateOf<Int?>(AndroidColor.WHITE) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    suspend fun rebuild() {
        val src = sourceBmp ?: return
        loading = true
        runCatching {
            ImageEngine.createPassportPhoto(src, standard, bgColorChoice, printableSheet)
        }.onSuccess {
            resultBmp = it
        }.onFailure { error = it.message }
        loading = false
    }

    LaunchedEffect(sourceBmp) {
        if (sourceBmp != null) rebuild()
    }

    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1800) }
                    .onSuccess {
                        sourceBmp = it
                        rebuild()
                    }
                    .onFailure { error = it.message }
            }
        }
    }

    val saveImg = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        val bmp = resultBmp
        if (uri != null && bmp != null) {
            scope.launch {
                ImageEngine.saveBitmapToUri(context, bmp, uri, ExportImageFormat.JPEG, 95)
                success = "Passport photo saved."
                onRecordHistory("Created ${standard.label} passport photo", uri.toString())
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScannerStatusCard(loading, error, success, resultBmp)
        Button(onClick = { pickImg.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (sourceBmp == null) "Select Portrait Photo" else "Change Portrait Photo")
        }
        PassportStandard.entries.forEach { st ->
            FilterChip(
                selected = standard == st,
                onClick = { standard = st; scope.launch { rebuild() } },
                label = { Text(st.label) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = bgColorChoice == AndroidColor.WHITE,
                onClick = { bgColorChoice = AndroidColor.WHITE; scope.launch { rebuild() } },
                label = { Text("White BG") }
            )
            FilterChip(
                selected = bgColorChoice == AndroidColor.rgb(217, 232, 245),
                onClick = { bgColorChoice = AndroidColor.rgb(217, 232, 245); scope.launch { rebuild() } },
                label = { Text("Light Blue BG") }
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = printableSheet,
                onCheckedChange = { printableSheet = it; scope.launch { rebuild() } }
            )
            Text("Generate 8-photo 4×6\" printable sheet")
        }
        resultBmp?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Passport Preview",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                contentScale = ContentScale.Fit
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            val fileName = "Passport_${System.currentTimeMillis()}.jpg"
                            val path = saveBitmapDirectToDownloads(context, bmp, ExportImageFormat.JPEG, fileName)
                            if (path != null) {
                                success = "Downloaded to $path"
                                onRecordHistory("Downloaded Passport Photo", path)
                            } else {
                                saveImg.launch(fileName)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Download JPG")
                }
                if (onAddToWorkspace != null) {
                    OutlinedButton(
                        onClick = { onAddToWorkspace(bmp) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Add to Pages") }
                }
            }
        }
    }
}

// 12. ID CARD SCANNER (FRONT + BACK ON ONE PAGE - Connected to Shared Pages)
@Composable
private fun IdCardScannerScreen(
    initialFrontBitmap: Bitmap? = null,
    initialBackBitmap: Bitmap? = null,
    onAddToWorkspace: ((Bitmap) -> Unit)? = null,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var frontBmp by remember(initialFrontBitmap) { mutableStateOf(initialFrontBitmap) }
    var backBmp by remember(initialBackBitmap) { mutableStateOf(initialBackBitmap) }
    var combinedBmp by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(frontBmp, backBmp) {
        val f = frontBmp
        val b = backBmp
        if (f != null && b != null) {
            combinedBmp = ImageEngine.combineIdCardFrontBack(f, b)
        }
    }

    val pickFront = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1600) }
                    .onSuccess { frontBmp = it }
                    .onFailure { error = it.message }
            }
        }
    }
    val pickBack = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1600) }
                    .onSuccess { backBmp = it }
                    .onFailure { error = it.message }
            }
        }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val bmp = combinedBmp
        if (uri != null && bmp != null) {
            scope.launch {
                loading = true
                ImageEngine.bitmapsToPdf(context, listOf(bmp), uri)
                success = "ID Card Front & Back saved as A4 PDF."
                onRecordHistory("Scanned ID Card (Front + Back)", uri.toString())
                loading = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScannerStatusCard(loading, error, success, combinedBmp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pickFront.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text(if (frontBmp == null) "Select Front" else "Front Ready ✓")
            }
            Button(onClick = { pickBack.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text(if (backBmp == null) "Select Back" else "Back Ready ✓")
            }
        }
        combinedBmp?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Combined ID",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentScale = ContentScale.Fit
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            loading = true
                            val fileName = "ID_Card_${System.currentTimeMillis()}.pdf"
                            val path = savePdfDirectToDownloads(context, listOf(bmp), fileName)
                            if (path != null) {
                                success = "Downloaded ID Card PDF to $path"
                                onRecordHistory("Downloaded ID Card PDF", path)
                            } else {
                                savePdf.launch(fileName)
                            }
                            loading = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Download PDF")
                }
                if (onAddToWorkspace != null) {
                    OutlinedButton(
                        onClick = { onAddToWorkspace(bmp) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Add to Pages") }
                }
            }
        }
    }
}
