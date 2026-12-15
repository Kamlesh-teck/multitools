package com.smarttoolspro.app.features.scanner

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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

@Composable
fun ScannerToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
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

    Column(modifier = Modifier.fillMaxSize()) {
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
        Box(modifier = Modifier.fillMaxSize()) {
            key(activeTool.id) {
                when (activeTool.id) {
                    "scan_hd" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.ORIGINAL, autoCropOnLoad = false, onRecordHistory = onRecordHistory)
                    "scan_edge" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.ORIGINAL, autoCropOnLoad = false, showManualCorners = true, onRecordHistory = onRecordHistory)
                    "scan_manual_crop" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.ORIGINAL, autoCropOnLoad = false, showManualCorners = true, onRecordHistory = onRecordHistory)
                    "scan_auto_crop" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.ORIGINAL, autoCropOnLoad = true, onRecordHistory = onRecordHistory)
                    "scan_enhance" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.ENHANCED, autoCropOnLoad = false, onRecordHistory = onRecordHistory)
                    "scan_bw" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.BW, autoCropOnLoad = false, onRecordHistory = onRecordHistory)
                    "scan_grayscale" -> SingleDocumentProcessorScreen(activeTool, initialFilter = DocFilterMode.GRAYSCALE, autoCropOnLoad = false, onRecordHistory = onRecordHistory)
                    "scan_multipage", "scan_to_pdf" -> MultiPageScannerScreen(activeTool, onRecordHistory)
                    "scan_ocr" -> OcrScannerScreen(onRecordHistory)
                    "scan_qr" -> QrScannerScreen(onRecordHistory)
                    "scan_passport" -> ScannerPassportScreen(onRecordHistory)
                    "scan_id_card" -> IdCardScannerScreen(onRecordHistory)
                }
            }
        }
    }
}

private enum class DocFilterMode(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Enhanced"),
    BW("Black & White"),
    GRAYSCALE("Grayscale")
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
        Spacer(Modifier.height(8.dp))
    }
    if (!error.isNullOrBlank()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(error, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
        }
        Spacer(Modifier.height(8.dp))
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
        Spacer(Modifier.height(8.dp))
    }
}

// 1-7: HD Scanner, Edge Detection, Manual Crop, Auto Crop, Enhancement, B&W, Grayscale
@Composable
private fun SingleDocumentProcessorScreen(
    tool: ToolItem,
    initialFilter: DocFilterMode,
    autoCropOnLoad: Boolean,
    showManualCorners: Boolean = false,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var showCamera by remember { mutableStateOf(false) }
    var rawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var filterMode by remember { mutableStateOf(initialFilter) }
    var corners by remember {
        mutableStateOf(listOf(0.08f to 0.08f, 0.92f to 0.08f, 0.92f to 0.92f, 0.08f to 0.92f))
    }
    var activeCornerIndex by remember { mutableIntStateOf(-1) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var editingCorners by remember { mutableStateOf(showManualCorners) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    suspend fun reprocess(base: Bitmap, mode: DocFilterMode, applyPerspective: Boolean) {
        val warped = if (applyPerspective) ImageEngine.perspectiveWarp(base, corners) else base.copy(Bitmap.Config.ARGB_8888, false)
        val filtered = when (mode) {
            DocFilterMode.ORIGINAL -> warped
            DocFilterMode.ENHANCED -> ImageEngine.applyDocumentEnhancement(warped).also { warped.recycle() }
            DocFilterMode.BW -> ImageEngine.applyBlackAndWhite(warped).also { warped.recycle() }
            DocFilterMode.GRAYSCALE -> ImageEngine.applyGrayscale(warped).also { warped.recycle() }
        }
        processedBitmap?.recycle()
        processedBitmap = filtered
    }

    fun ingestUri(uri: Uri) {
        scope.launch {
            loading = true; error = null; success = null
            runCatching {
                val bmp = ImageEngine.loadBitmapWithExif(context, uri, 2000)
                val detected = ImageEngine.detectDocumentCorners(bmp)
                rawBitmap?.recycle()
                rawBitmap = bmp
                corners = detected
                reprocess(bmp, filterMode, applyPerspective = autoCropOnLoad)
                if (autoCropOnLoad) editingCorners = false
            }.onFailure { error = it.message ?: "Failed to load scan." }
            loading = false
        }
    }

    val mlScannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val firstUri = scanResult?.pages?.firstOrNull()?.imageUri
            if (firstUri != null) ingestUri(firstUri)
        }
    }

    val pickGallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) ingestUri(uri)
    }

    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val bmp = processedBitmap
        if (uri != null && bmp != null) {
            scope.launch {
                loading = true
                runCatching {
                    ImageEngine.saveBitmapToUri(context, bmp, uri, ExportImageFormat.PNG, 95)
                }.onSuccess {
                    success = "Saved scan as PNG."
                    onRecordHistory("Saved ${tool.title} PNG", uri.toString())
                }.onFailure { error = it.message }
                loading = false
            }
        }
    }

    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val bmp = processedBitmap
        if (uri != null && bmp != null) {
            scope.launch {
                loading = true
                runCatching {
                    ImageEngine.bitmapsToPdf(context, listOf(bmp), uri)
                }.onSuccess {
                    success = "Exported scan as PDF."
                    onRecordHistory("Exported ${tool.title} PDF", uri.toString())
                }.onFailure { error = it.message }
                loading = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScannerStatusCard(loading, error, success, processedBitmap)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (activity == null) return@Button
                    val opts = GmsDocumentScannerOptions.Builder()
                        .setGalleryImportAllowed(true)
                        .setPageLimit(1)
                        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                        .build()
                    scope.launch {
                        runCatching {
                            val sender = GmsDocumentScanning.getClient(opts).getStartScanIntent(activity).awaitTask()
                            mlScannerLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        }.onFailure {
                            showCamera = true
                            error = "Smart scanner unavailable on this device; opened direct CameraX mode."
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.DocumentScanner, null)
                Spacer(Modifier.width(6.dp))
                Text("Smart Scan")
            }

            OutlinedButton(
                onClick = { showCamera = !showCamera },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.CameraAlt, null)
                Spacer(Modifier.width(6.dp))
                Text(if (showCamera) "Hide Cam" else "CameraX")
            }
        }

        OutlinedButton(
            onClick = { pickGallery.launch("image/*") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.PhotoLibrary, null)
            Spacer(Modifier.width(8.dp))
            Text("Import from Gallery")
        }

        if (showCamera) {
            CameraPhotoCaptureCard(
                onImageCaptured = { uri ->
                    showCamera = false
                    ingestUri(uri)
                },
                onError = { error = it }
            )
        }

        val displayBmp = if (editingCorners) rawBitmap else processedBitmap
        if (displayBmp != null) {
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
                            .pointerInput(corners, boxSize) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val w = boxSize.width.toFloat().coerceAtLeast(1f)
                                        val h = boxSize.height.toFloat().coerceAtLeast(1f)
                                        activeCornerIndex = corners.indices.minByOrNull { idx ->
                                            hypot(corners[idx].first * w - start.x, corners[idx].second * h - start.y)
                                        } ?: -1
                                    },
                                    onDrag = { change, _ ->
                                        if (activeCornerIndex in 0..3) {
                                            val w = boxSize.width.toFloat().coerceAtLeast(1f)
                                            val h = boxSize.height.toFloat().coerceAtLeast(1f)
                                            val nx = (change.position.x / w).coerceIn(0f, 1f)
                                            val ny = (change.position.y / h).coerceIn(0f, 1f)
                                            corners = corners.mapIndexed { idx, p ->
                                                if (idx == activeCornerIndex) nx to ny else p
                                            }
                                        }
                                    },
                                    onDragEnd = { activeCornerIndex = -1 }
                                )
                            }
                    ) {
                        val pts = corners.map { Offset(it.first * size.width, it.second * size.height) }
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
                            rawBitmap?.let { bmp ->
                                scope.launch { corners = ImageEngine.detectDocumentCorners(bmp) }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Auto Detect Edges") }

                    Button(
                        onClick = {
                            rawBitmap?.let { bmp ->
                                scope.launch {
                                    loading = true
                                    reprocess(bmp, filterMode, applyPerspective = true)
                                    editingCorners = false
                                    loading = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Apply Crop") }
                }
            } else {
                OutlinedButton(
                    onClick = { editingCorners = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Adjust 4-Corner Crop") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DocFilterMode.entries.forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = {
                            filterMode = mode
                            rawBitmap?.let { bmp ->
                                scope.launch {
                                    loading = true
                                    reprocess(bmp, mode, applyPerspective = !editingCorners && autoCropOnLoad)
                                    loading = false
                                }
                            }
                        },
                        label = { Text(mode.label) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { savePng.launch("scan_${System.currentTimeMillis()}.png") },
                    modifier = Modifier.weight(1f)
                ) { Text("Save PNG") }
                Button(
                    onClick = { savePdf.launch("scan_${System.currentTimeMillis()}.pdf") },
                    modifier = Modifier.weight(1f)
                ) { Text("Save PDF") }
            }
        }
    }
}

// 8 & 13: Multi-page Scanner & Document to PDF
@Composable
private fun MultiPageScannerScreen(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var showCamera by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    val mlMultiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val uris = scanResult?.pages?.map { it.imageUri }.orEmpty()
            if (uris.isNotEmpty()) {
                scope.launch {
                    loading = true
                    runCatching {
                        val loaded = uris.map { ImageEngine.loadBitmapWithExif(context, it, 1800) }
                        pages = pages + loaded
                    }.onFailure { error = it.message }
                    loading = false
                }
            }
        }
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                loading = true
                runCatching {
                    val loaded = uris.map { ImageEngine.loadBitmapWithExif(context, it, 1800) }
                    pages = pages + loaded
                }.onFailure { error = it.message }
                loading = false
            }
        }
    }

    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pages.isNotEmpty()) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    ImageEngine.bitmapsToPdf(context, pages, uri)
                }.onSuccess {
                    success = "Exported ${pages.size}-page document to PDF."
                    onRecordHistory("Created ${pages.size}-page scan PDF (${tool.title})", uri.toString())
                }.onFailure { error = it.message }
                loading = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScannerStatusCard(loading, error, success)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            mlMultiLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        }.onFailure { showCamera = true }
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Batch Scan") }

            OutlinedButton(
                onClick = { pickImages.launch("image/*") },
                modifier = Modifier.weight(1f)
            ) { Text("Add Images") }
        }

        if (showCamera) {
            CameraPhotoCaptureCard(
                onImageCaptured = { uri ->
                    showCamera = false
                    scope.launch {
                        runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1800) }
                            .onSuccess { pages = pages + it }
                    }
                },
                onError = { error = it }
            )
        }

        pages.forEachIndexed { idx, bmp ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(56.dp, 72.dp),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Page ${idx + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        pages = pages.filterIndexed { i, b ->
                            if (i == idx) { b.recycle(); false } else true
                        }
                    }) { Icon(Icons.Rounded.Delete, "Remove") }
                }
            }
        }

        Button(
            onClick = { savePdf.launch("multipage_scan_${System.currentTimeMillis()}.pdf") },
            enabled = pages.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Export ${pages.size} Page(s) to PDF") }
    }
}

// 9. OCR TEXT RECOGNITION
@Composable
private fun OcrScannerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var extractedText by remember { mutableStateOf("") }
    var showCamera by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    fun runOcr(uri: Uri) {
        scope.launch {
            loading = true; error = null; success = null
            runCatching {
                val bmp = ImageEngine.loadBitmapWithExif(context, uri, 2000)
                try {
                    ImageEngine.recognizeText(bmp)
                } finally {
                    bmp.recycle()
                }
            }.onSuccess { text ->
                extractedText = text
                success = if (text.isBlank()) "No readable text found." else "Extracted ${text.length} characters."
                if (text.isNotBlank()) onRecordHistory("OCR extracted ${text.length} chars", null)
            }.onFailure { error = it.message ?: "OCR failed." }
            loading = false
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runOcr(uri)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScannerStatusCard(loading, error, success)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pickImage.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text("Pick Image")
            }
            OutlinedButton(onClick = { showCamera = !showCamera }, modifier = Modifier.weight(1f)) {
                Text(if (showCamera) "Hide Cam" else "Camera")
            }
        }
        if (showCamera) {
            CameraPhotoCaptureCard(
                onImageCaptured = { uri -> showCamera = false; runOcr(uri) },
                onError = { error = it }
            )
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
            Button(
                onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("OCR Text", extractedText))
                    success = "Copied OCR text to clipboard."
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.ContentCopy, null)
                Spacer(Modifier.width(8.dp))
                Text("Copy All Text")
            }
        }
    }
}

// 10. QR CODE SCANNER
@Composable
private fun QrScannerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scannedValue by remember { mutableStateOf("") }
    var liveCamera by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bmp = ImageEngine.loadBitmapWithExif(context, uri, 1600)
                    try {
                        ImageEngine.scanBarcodesFromBitmap(bmp)
                    } finally {
                        bmp.recycle()
                    }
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

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScannerStatusCard(false, error, success)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { liveCamera = !liveCamera }, modifier = Modifier.weight(1f)) {
                Text(if (liveCamera) "Pause Live Camera" else "Start Live Camera")
            }
            OutlinedButton(onClick = { pickImage.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text("Scan from Image")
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

// 11. PASSPORT PHOTO MAKER (SCANNER)
@Composable
fun ScannerPassportScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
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
            resultBmp?.recycle()
            resultBmp = it
        }.onFailure { error = it.message }
        loading = false
    }

    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1800) }
                    .onSuccess {
                        sourceBmp?.recycle()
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

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScannerStatusCard(loading, error, success, resultBmp)
        Button(onClick = { pickImg.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("Select Portrait Photo")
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
            Button(
                onClick = { saveImg.launch("passport_${System.currentTimeMillis()}.jpg") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Passport Photo") }
        }
    }
}

// 12. ID CARD SCANNER (FRONT + BACK ON ONE PAGE)
@Composable
private fun IdCardScannerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var frontBmp by remember { mutableStateOf<Bitmap?>(null) }
    var backBmp by remember { mutableStateOf<Bitmap?>(null) }
    var combinedBmp by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    suspend fun combineIfReady() {
        val f = frontBmp ?: return
        val b = backBmp ?: return
        val out = ImageEngine.combineIdCardFrontBack(f, b)
        combinedBmp?.recycle()
        combinedBmp = out
    }

    val pickFront = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1600) }
                    .onSuccess { frontBmp?.recycle(); frontBmp = it; combineIfReady() }
                    .onFailure { error = it.message }
            }
        }
    }
    val pickBack = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1600) }
                    .onSuccess { backBmp?.recycle(); backBmp = it; combineIfReady() }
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

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
            Button(
                onClick = { savePdf.launch("id_card_${System.currentTimeMillis()}.pdf") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save ID Card PDF") }
        }
    }
}
