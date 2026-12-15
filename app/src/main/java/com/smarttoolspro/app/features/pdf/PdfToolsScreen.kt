package com.smarttoolspro.app.features.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun createWorkingPdfUri(context: Context): Uri {
    val file = File(context.cacheDir, "pdf_studio_${System.currentTimeMillis()}.pdf")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private suspend fun copyUriToUri(context: Context, source: Uri, dest: Uri) = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(source)?.use { input ->
        context.contentResolver.openOutputStream(dest)?.use { output ->
            input.copyTo(output)
        } ?: error("Cannot write destination file.")
    } ?: error("Cannot read source file.")
}

private suspend fun downloadUriToDownloads(
    context: Context,
    sourceUri: Uri,
    mimeType: String,
    fileName: String
): String? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mimeType)
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SmartToolsPro")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
    context.contentResolver.openInputStream(sourceUri)?.use { input ->
        resolver.openOutputStream(destUri)?.use { output ->
            input.copyTo(output)
        }
    }
    values.clear()
    values.put(MediaStore.Downloads.IS_PENDING, 0)
    resolver.update(destUri, values, null, null)
    "Downloads/SmartToolsPro/$fileName"
}

@Composable
fun PdfToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val pdfSubTools = remember {
        listOf(
            ToolItem("pdf_viewer", "PDF Viewer", "Read and inspect PDF files", ToolCategory.PDF, Icons.Rounded.Visibility),
            ToolItem("pdf_img_to_pdf", "Image to PDF", "Convert photos into a PDF", ToolCategory.PDF, Icons.Rounded.PhotoLibrary),
            ToolItem("pdf_text_to_pdf", "Text to PDF", "Create PDF from plain text", ToolCategory.PDF, Icons.Rounded.TextSnippet),
            ToolItem("pdf_merger", "PDF Merger", "Combine multiple PDFs", ToolCategory.PDF, Icons.Rounded.CallMerge),
            ToolItem("pdf_splitter", "PDF Splitter", "Split PDF by page ranges", ToolCategory.PDF, Icons.Rounded.CallSplit),
            ToolItem("pdf_compressor", "Compress PDF", "Reduce PDF file size", ToolCategory.PDF, Icons.Rounded.Compress),
            ToolItem("pdf_reorder", "Reorder Pages", "Rearrange PDF pages", ToolCategory.PDF, Icons.Rounded.SwapVert),
            ToolItem("pdf_rotate", "Rotate PDF", "Rotate PDF pages", ToolCategory.PDF, Icons.Rounded.RotateRight),
            ToolItem("pdf_lock", "Lock PDF", "Password protect PDF", ToolCategory.PDF, Icons.Rounded.Lock),
            ToolItem("pdf_unlock", "Unlock PDF", "Remove PDF password", ToolCategory.PDF, Icons.Rounded.LockOpen),
            ToolItem("pdf_extract", "Extract Pages", "Extract selected pages", ToolCategory.PDF, Icons.Rounded.ContentCut),
            ToolItem("pdf_to_images", "PDF to Images", "Export PDF pages as PNG", ToolCategory.PDF, Icons.Rounded.Collections),
            ToolItem("pdf_metadata", "Metadata", "View PDF info & properties", ToolCategory.PDF, Icons.Rounded.Info),
            ToolItem("pdf_signature", "Sign PDF", "Draw & stamp signature", ToolCategory.PDF, Icons.Rounded.Draw),
            ToolItem("pdf_watermark", "Watermark", "Add text watermark", ToolCategory.PDF, Icons.Rounded.BrandingWatermark)
        )
    }

    var selectedId by remember(tool.id) {
        mutableStateOf(if (pdfSubTools.any { it.id == tool.id }) tool.id else "pdf_viewer")
    }
    val activeTool = pdfSubTools.firstOrNull { it.id == selectedId } ?: pdfSubTools.first()

    // Shared PDF Workspace State across ALL 15 Tools
    var activePdfUri by remember { mutableStateOf<Uri?>(null) }
    var activePdfLabel by remember { mutableStateOf("No PDF loaded") }
    var activePageCount by remember { mutableIntStateOf(0) }
    var undoStack by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }
    var globalBannerMsg by remember { mutableStateOf<String?>(null) }
    var globalErrorMsg by remember { mutableStateOf<String?>(null) }

    suspend fun setActivePdf(newUri: Uri, label: String, recordUndo: Boolean = true) {
        val current = activePdfUri
        if (recordUndo && current != null && current != newUri) {
            undoStack = (undoStack + (current to activePdfLabel)).takeLast(8)
        }
        activePdfUri = newUri
        activePdfLabel = label
        activePageCount = runCatching { PdfEngine.getPageCount(context, newUri) }.getOrDefault(0)
    }

    val openGlobalPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                globalErrorMsg = null
                val name = StorageUtils.getFileName(context, uri)
                setActivePdf(uri, name, recordUndo = true)
                globalBannerMsg = "Loaded '$name' across all 15 PDF tools."
            }
        }
    }

    val saveAsPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
        val src = activePdfUri
        if (destUri != null && src != null) {
            scope.launch {
                runCatching { copyUriToUri(context, src, destUri) }
                    .onSuccess {
                        globalBannerMsg = "Saved PDF successfully."
                        onRecordHistory("Saved PDF ($activePdfLabel)", destUri.toString())
                    }
                    .onFailure { globalErrorMsg = it.message }
            }
        }
    }

    fun triggerDownloadActivePdf() {
        val src = activePdfUri ?: return
        scope.launch {
            globalErrorMsg = null
            val cleanBase = activePdfLabel.removeSuffix(".pdf").replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).ifBlank { "SmartPDF" }
            val fileName = "${cleanBase}_${System.currentTimeMillis()}.pdf"
            runCatching { downloadUriToDownloads(context, src, "application/pdf", fileName) }
                .onSuccess { savedPath ->
                    if (savedPath != null) {
                        globalBannerMsg = "Downloaded to $savedPath"
                        onRecordHistory("Downloaded PDF", savedPath)
                    } else {
                        saveAsPdfLauncher.launch(fileName)
                    }
                }
                .onFailure { globalErrorMsg = it.message }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. 15-Tool Switcher Strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(pdfSubTools, key = { it.id }) { subTool ->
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

        // 2. Persistent Shared PDF Control & Download Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.PictureAsPdf,
                    contentDescription = null,
                    tint = if (activePdfUri != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activePdfLabel,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activePdfUri != null) {
                        val sizeStr = runCatching { StorageUtils.formatFileSize(StorageUtils.getFileSize(context, activePdfUri!!)) }.getOrDefault("")
                        val pagesStr = if (activePageCount > 0) "$activePageCount page(s)" else "Locked / Ready"
                        Text(
                            text = listOf(pagesStr, sizeStr).filter { it.isNotBlank() }.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(if (activePdfUri == null) "Open PDF" else "Change")
                }
            }

            if (activePdfUri != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = { triggerDownloadActivePdf() },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Download", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { saveAsPdfLauncher.launch("SmartPDF_${System.currentTimeMillis()}.pdf") },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.SaveAs, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save As", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            activePdfUri?.let { StorageUtils.shareUri(context, it, "application/pdf") }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                    }

                    if (undoStack.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                val (prevUri, prevLabel) = undoStack.last()
                                undoStack = undoStack.dropLast(1)
                                scope.launch {
                                    setActivePdf(prevUri, prevLabel, recordUndo = false)
                                    globalBannerMsg = "Reverted to '$prevLabel'."
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.Undo, null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (!globalBannerMsg.isNullOrBlank()) {
                Text(
                    text = globalBannerMsg!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (!globalErrorMsg.isNullOrBlank()) {
                Text(
                    text = globalErrorMsg!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        HorizontalDivider()

        // 3. Active PDF Sub-Tool Screen (All connected to activePdfUri)
        Box(modifier = Modifier.fillMaxSize()) {
            when (activeTool.id) {
                "pdf_img_to_pdf" -> ImageToPdfScreen(
                    onPdfCreated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Created '$label' — now active across all PDF tools."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_text_to_pdf" -> TextToPdfScreen(
                    onPdfCreated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Created '$label' — now active across all PDF tools."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_viewer" -> PdfViewerScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) }
                )
                "pdf_merger" -> PdfMergerScreen(
                    activePdfUri = activePdfUri,
                    activePdfLabel = activePdfLabel,
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Merged PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_splitter" -> PdfSplitterScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Split PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_compressor" -> PdfCompressorScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Compressed PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_reorder" -> PdfReorderScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Reordered PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_rotate" -> PdfRotateScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Rotated PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_lock" -> PdfLockScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Locked PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_unlock" -> PdfUnlockScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Unlocked PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_extract" -> PdfExtractorScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Extracted PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_to_images" -> PdfToImagesScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onRecordHistory = onRecordHistory
                )
                "pdf_metadata" -> PdfMetadataScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Updated PDF metadata."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_signature" -> PdfSignatureScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Signed PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
                "pdf_watermark" -> PdfWatermarkScreen(
                    activePdfUri = activePdfUri,
                    onPickPdf = { openGlobalPdf.launch(arrayOf("application/pdf")) },
                    onPdfUpdated = { uri, label ->
                        scope.launch {
                            setActivePdf(uri, label)
                            globalBannerMsg = "Watermarked PDF is now active."
                        }
                    },
                    onDownloadPdf = { triggerDownloadActivePdf() },
                    onRecordHistory = onRecordHistory
                )
            }
        }
    }
}

@Composable
private fun NoActivePdfPrompt(
    toolTitle: String,
    onPickPdf: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Text("No Active PDF Selected", fontWeight = FontWeight.Bold)
            Text(
                "Open a PDF file once (or create one with Image to PDF / Text to PDF) — it stays active across $toolTitle and all 15 PDF tools.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = onPickPdf, modifier = Modifier.fillMaxWidth()) {
                Text("Select PDF File")
            }
        }
    }
}

@Composable
private fun StatusBanner(
    isLoading: Boolean,
    error: String?,
    successMessage: String?,
    outputUri: Uri?,
    outputMime: String = "application/pdf",
    onDownloadClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    if (isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
    }
    if (!error.isNullOrBlank()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(12.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
    }
    if (!successMessage.isNullOrBlank()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = successMessage,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                if (onDownloadClick != null) {
                    TextButton(onClick = onDownloadClick) {
                        Text("Download")
                    }
                }
                if (outputUri != null) {
                    TextButton(onClick = { StorageUtils.shareUri(context, outputUri, outputMime) }) {
                        Text("Share")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// 1. IMAGE TO PDF
@Composable
private fun ImageToPdfScreen(
    onPdfCreated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var fitToImage by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) {
        if (it.isNotEmpty()) {
            images = images + it
            error = null
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        Button(onClick = { pickImages.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.AddPhotoAlternate, null)
            Spacer(Modifier.width(8.dp))
            Text("Select Images (${images.size})")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = fitToImage, onCheckedChange = { fitToImage = it })
            Text("Match page size to each image (otherwise A4)")
        }
        images.forEachIndexed { index, uri ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}. ${StorageUtils.getFileName(context, uri)}", Modifier.weight(1f))
                    IconButton(onClick = { images = images.filterIndexed { i, _ -> i != index } }) {
                        Icon(Icons.Rounded.Close, "Remove")
                    }
                }
            }
        }
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.imagesToPdf(context, images, outUri, fitToImage)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        val label = "Images_${images.size}p.pdf"
                        onPdfCreated(outUri, label)
                        success = "Created PDF with ${images.size} page(s). Ready to view, edit or download."
                        onRecordHistory("Converted ${images.size} images to PDF", outUri.toString())
                    }.onFailure { error = it.message ?: "Failed to create PDF" }
                    loading = false
                }
            },
            enabled = images.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Create Active PDF (${images.size} pages)")
        }
        if (savedUri != null) {
            FilledTonalButton(onClick = onDownloadPdf, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.width(8.dp))
                Text("Download PDF to Downloads")
            }
        }
    }
}

// 2. TEXT TO PDF
@Composable
private fun TextToPdfScreen(
    onPdfCreated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var fontSize by remember { mutableFloatStateOf(12f) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openTxt = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { text = it }.onFailure { error = it.message }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        OutlinedButton(
            onClick = { openTxt.launch(arrayOf("text/plain", "text/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Load from .TXT File")
        }
        Text("Font Size: ${fontSize.toInt()} pt")
        Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 8f..24f)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp),
            label = { Text("Document Text") }
        )
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.textToPdf(context, text, outUri, fontSize)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfCreated(outUri, "TextDoc.pdf")
                        success = "Text converted to Active PDF."
                        onRecordHistory("Exported text to PDF", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = text.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Create Active PDF")
        }
        if (savedUri != null) {
            FilledTonalButton(onClick = onDownloadPdf, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.width(8.dp))
                Text("Download PDF to Downloads")
            }
        }
    }
}

// 3. PDF VIEWER
@Composable
private fun PdfViewerScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pageIndex by remember { mutableIntStateOf(0) }
    var totalPages by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadPage(uri: Uri, index: Int) {
        scope.launch {
            loading = true; error = null
            runCatching {
                PdfEngine.renderPdfPage(context, uri, index)
            }.onSuccess { (bmp, total) ->
                pageBitmap?.recycle()
                pageBitmap = bmp
                totalPages = total
                pageIndex = index.coerceIn(0, (total - 1).coerceAtLeast(0))
            }.onFailure { error = it.message }
            loading = false
        }
    }

    LaunchedEffect(activePdfUri) {
        if (activePdfUri != null) {
            loadPage(activePdfUri, 0)
        } else {
            pageBitmap = null
            totalPages = 0
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatusBanner(loading, error, null, null)
        if (activePdfUri == null) {
            NoActivePdfPrompt("PDF Viewer", onPickPdf)
            return@Column
        }
        if (totalPages > 0) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { loadPage(activePdfUri, pageIndex - 1) },
                    enabled = pageIndex > 0 && !loading
                ) { Text("Prev") }
                Text("Page ${pageIndex + 1} of $totalPages", fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { loadPage(activePdfUri, pageIndex + 1) },
                    enabled = pageIndex < totalPages - 1 && !loading
                ) { Text("Next") }
            }
        }
        pageBitmap?.let { bmp ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF Page",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
            }
        }
    }
}

// 4. PDF MERGER
@Composable
private fun PdfMergerScreen(
    activePdfUri: Uri?,
    activePdfLabel: String,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<Uri>>(listOfNotNull(activePdfUri)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val pickPdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) files = files + it
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pickPdfs.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                Text("Add PDFs (${files.size})")
            }
            if (activePdfUri != null && !files.contains(activePdfUri)) {
                OutlinedButton(onClick = { files = listOf(activePdfUri) + files }) {
                    Text("+ Active PDF")
                }
            }
        }
        files.forEachIndexed { idx, uri ->
            val label = if (uri == activePdfUri) activePdfLabel else StorageUtils.getFileName(context, uri)
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${idx + 1}. $label", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(
                        enabled = idx > 0,
                        onClick = {
                            val list = files.toMutableList()
                            val item = list.removeAt(idx)
                            list.add(idx - 1, item)
                            files = list
                        }
                    ) { Icon(Icons.Rounded.KeyboardArrowUp, "Up") }
                    IconButton(
                        enabled = idx < files.lastIndex,
                        onClick = {
                            val list = files.toMutableList()
                            val item = list.removeAt(idx)
                            list.add(idx + 1, item)
                            files = list
                        }
                    ) { Icon(Icons.Rounded.KeyboardArrowDown, "Down") }
                    IconButton(onClick = { files = files.filterIndexed { i, _ -> i != idx } }) {
                        Icon(Icons.Rounded.Close, "Remove")
                    }
                }
            }
        }
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.mergePdfs(context, files, outUri)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Merged_${files.size}files.pdf")
                        success = "Merged ${files.size} PDFs into Active PDF."
                        onRecordHistory("Merged ${files.size} PDF files", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = files.size >= 2 && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Merge into Active PDF") }
    }
}

// 5. PDF SPLITTER
@Composable
private fun PdfSplitterScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var totalPages by remember { mutableIntStateOf(0) }
    var rangeSpec by remember { mutableStateOf("1-2") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var savedMime by remember { mutableStateOf("application/pdf") }

    LaunchedEffect(activePdfUri) {
        if (activePdfUri != null) {
            runCatching { PdfEngine.getPageCount(context, activePdfUri) }
                .onSuccess { totalPages = it; rangeSpec = "1-$it" }
                .onFailure { error = it.message }
        }
    }

    val saveAllZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null && activePdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.splitAllPagesToZip(context, activePdfUri, uri)
                }.onSuccess { count ->
                    savedUri = uri; savedMime = "application/zip"
                    success = "Split all $count pages into ZIP."
                    onRecordHistory("Split all $count PDF pages into ZIP", uri.toString())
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
        StatusBanner(loading, error, success, savedUri, savedMime, onDownloadClick = if (savedMime == "application/pdf") onDownloadPdf else null)
        if (activePdfUri == null) {
            NoActivePdfPrompt("PDF Splitter", onPickPdf)
            return@Column
        }
        Text("Total Pages in Active PDF: $totalPages", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = rangeSpec,
            onValueChange = { rangeSpec = it },
            label = { Text("Page Range (e.g. 1-3, 5)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        val count = PdfEngine.extractPagesToPdf(context, activePdfUri, rangeSpec, outUri)
                        outUri to count
                    }.onSuccess { (outUri, count) ->
                        savedUri = outUri; savedMime = "application/pdf"
                        onPdfUpdated(outUri, "Split_${count}p.pdf")
                        success = "Split $count page(s) into Active PDF."
                        onRecordHistory("Split $count pages from PDF", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Split Range & Set as Active PDF") }
        OutlinedButton(
            onClick = { saveAllZip.launch("split_pages_${System.currentTimeMillis()}.zip") },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Export Every Page as Separate PDFs (ZIP)") }
    }
}

// 6. PDF COMPRESSOR
@Composable
private fun PdfCompressorScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var quality by remember { mutableFloatStateOf(0.55f) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Compress PDF", onPickPdf)
            return@Column
        }
        Text("Compression Quality: ${(quality * 100).toInt()}% (lower = smaller file)")
        Slider(value = quality, onValueChange = { quality = it }, valueRange = 0.25f..0.90f)
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    val before = StorageUtils.getFileSize(context, activePdfUri)
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.compressPdf(context, activePdfUri, outUri, quality)
                        outUri
                    }.onSuccess { outUri ->
                        val after = StorageUtils.getFileSize(context, outUri)
                        savedUri = outUri
                        onPdfUpdated(outUri, "Compressed.pdf")
                        success = "Compressed: ${StorageUtils.formatFileSize(before)} → ${StorageUtils.formatFileSize(after)}"
                        onRecordHistory("Compressed PDF (${StorageUtils.formatFileSize(after)})", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Compress Active PDF") }
    }
}

// 7. PDF PAGE REORDER
@Composable
private fun PdfReorderScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pageOrder by remember { mutableStateOf<List<Int>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(activePdfUri) {
        if (activePdfUri != null) {
            runCatching { PdfEngine.getPageCount(context, activePdfUri) }
                .onSuccess { pageOrder = (0 until it).toList() }
                .onFailure { error = it.message }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Reorder Pages", onPickPdf)
            return@Column
        }
        pageOrder.forEachIndexed { pos, originalIdx ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Position ${pos + 1}: Original Page ${originalIdx + 1}", Modifier.weight(1f))
                    IconButton(
                        enabled = pos > 0,
                        onClick = {
                            val list = pageOrder.toMutableList()
                            val p = list.removeAt(pos)
                            list.add(pos - 1, p)
                            pageOrder = list
                        }
                    ) { Icon(Icons.Rounded.KeyboardArrowUp, "Move Up") }
                    IconButton(
                        enabled = pos < pageOrder.lastIndex,
                        onClick = {
                            val list = pageOrder.toMutableList()
                            val p = list.removeAt(pos)
                            list.add(pos + 1, p)
                            pageOrder = list
                        }
                    ) { Icon(Icons.Rounded.KeyboardArrowDown, "Move Down") }
                    IconButton(
                        enabled = pageOrder.size > 1,
                        onClick = { pageOrder = pageOrder.filterIndexed { i, _ -> i != pos } }
                    ) { Icon(Icons.Rounded.DeleteOutline, "Remove") }
                }
            }
        }
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.reorderPdfPages(context, activePdfUri, pageOrder, outUri)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Reordered_${pageOrder.size}p.pdf")
                        success = "Applied new page order (${pageOrder.size} pages)."
                        onRecordHistory("Reordered PDF pages", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = pageOrder.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Apply Page Order") }
    }
}

// 8. PDF ROTATE
@Composable
private fun PdfRotateScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var degrees by remember { mutableIntStateOf(90) }
    var pageRange by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Rotate PDF", onPickPdf)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(90, 180, 270).forEach { deg ->
                FilterChip(selected = degrees == deg, onClick = { degrees = deg }, label = { Text("$deg°") })
            }
        }
        OutlinedTextField(
            value = pageRange,
            onValueChange = { pageRange = it },
            label = { Text("Pages (leave blank for ALL pages)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.rotatePdf(context, activePdfUri, degrees, pageRange.ifBlank { null }, outUri)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Rotated_${degrees}deg.pdf")
                        success = "Rotated active PDF by $degrees°."
                        onRecordHistory("Rotated PDF by $degrees°", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Rotate Active PDF ($degrees°)") }
    }
}

// 9. PDF LOCK
@Composable
private fun PdfLockScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var userPass by remember { mutableStateOf("") }
    var ownerPass by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Lock PDF", onPickPdf)
            return@Column
        }
        OutlinedTextField(
            value = userPass,
            onValueChange = { userPass = it },
            label = { Text("Open Password (required)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = ownerPass,
            onValueChange = { ownerPass = it },
            label = { Text("Owner Password (optional)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.lockPdf(context, activePdfUri, userPass, ownerPass, outUri)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Locked.pdf")
                        success = "Encrypted active PDF with password."
                        onRecordHistory("Password protected PDF", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = userPass.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Encrypt Active PDF") }
    }
}

// 10. PDF UNLOCK
@Composable
private fun PdfUnlockScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Unlock PDF", onPickPdf)
            return@Column
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Current PDF Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.unlockPdf(context, activePdfUri, password, outUri)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Unlocked.pdf")
                        success = "Password removed — PDF is now unlocked & active."
                        onRecordHistory("Unlocked PDF", outUri.toString())
                    }.onFailure { error = it.message ?: "Incorrect password or invalid PDF" }
                    loading = false
                }
            },
            enabled = password.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Unlock Active PDF") }
    }
}

// 11. PDF PAGE EXTRACTOR
@Composable
private fun PdfExtractorScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var totalPages by remember { mutableIntStateOf(0) }
    var pagesSpec by remember { mutableStateOf("1") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(activePdfUri) {
        if (activePdfUri != null) {
            runCatching { PdfEngine.getPageCount(context, activePdfUri) }
                .onSuccess { totalPages = it }
                .onFailure { error = it.message }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Extract Pages", onPickPdf)
            return@Column
        }
        Text("Total Pages: $totalPages", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = pagesSpec,
            onValueChange = { pagesSpec = it },
            label = { Text("Pages to Extract (e.g. 1, 3, 5-7)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        val count = PdfEngine.extractPagesToPdf(context, activePdfUri, pagesSpec, outUri)
                        outUri to count
                    }.onSuccess { (outUri, count) ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Extracted_${count}p.pdf")
                        success = "Extracted $count page(s) into Active PDF."
                        onRecordHistory("Extracted $count PDF page(s)", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = pagesSpec.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Extract Pages to Active PDF") }
    }
}

// 12. PDF TO IMAGES
@Composable
private fun PdfToImagesScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null && activePdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.pdfToImagesZip(context, activePdfUri, uri)
                }.onSuccess { count ->
                    savedUri = uri
                    success = "Exported $count PNG image(s) inside ZIP."
                    onRecordHistory("Converted $count PDF pages to PNG", uri.toString())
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
        StatusBanner(loading, error, success, savedUri, "application/zip")
        if (activePdfUri == null) {
            NoActivePdfPrompt("PDF to Images", onPickPdf)
            return@Column
        }
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val tempZip = File(context.cacheDir, "pdf_pngs_${System.currentTimeMillis()}.zip")
                        val tempUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempZip)
                        val count = PdfEngine.pdfToImagesZip(context, activePdfUri, tempUri)
                        val zipName = "PDF_Images_${count}p_${System.currentTimeMillis()}.zip"
                        val dlPath = downloadUriToDownloads(context, tempUri, "application/zip", zipName)
                        Triple(tempUri, count, dlPath)
                    }.onSuccess { (tempUri, count, dlPath) ->
                        savedUri = tempUri
                        if (dlPath != null) {
                            success = "Downloaded $count PNG images to $dlPath"
                            onRecordHistory("Downloaded $count PDF pages as PNG ZIP", dlPath)
                        } else {
                            saveZip.launch("pdf_images_${System.currentTimeMillis()}.zip")
                        }
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Download, null)
            Spacer(Modifier.width(8.dp))
            Text("Download All Pages as PNG (ZIP)")
        }
        OutlinedButton(
            onClick = { saveZip.launch("pdf_images_${System.currentTimeMillis()}.zip") },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save ZIP As...") }
    }
}

// 13. PDF METADATA VIEWER & EDITOR
@Composable
private fun PdfMetadataScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var meta by remember { mutableStateOf<PdfMetadataInfo?>(null) }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(activePdfUri) {
        if (activePdfUri != null) {
            loading = true; error = null
            runCatching { PdfEngine.readMetadata(context, activePdfUri) }
                .onSuccess {
                    meta = it
                    title = it.title
                    author = it.author
                    subject = it.subject
                    keywords = it.keywords
                }
                .onFailure { error = it.message }
            loading = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("PDF Metadata", onPickPdf)
            return@Column
        }
        meta?.let { m ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("File: ${m.fileName}", fontWeight = FontWeight.Bold)
                    Text("Size: ${m.fileSize} • Pages: ${m.pageCount} • PDF v${m.version}")
                    Text("Creator: ${m.creator.ifBlank { "-" }} • Producer: ${m.producer.ifBlank { "-" }}")
                }
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = keywords, onValueChange = { keywords = it }, label = { Text("Keywords") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    scope.launch {
                        loading = true; error = null; success = null
                        runCatching {
                            val outUri = createWorkingPdfUri(context)
                            PdfEngine.updateMetadata(context, activePdfUri, title, author, subject, keywords, outUri)
                            outUri
                        }.onSuccess { outUri ->
                            savedUri = outUri
                            onPdfUpdated(outUri, title.ifBlank { "UpdatedMeta" } + ".pdf")
                            success = "Updated metadata on Active PDF."
                            onRecordHistory("Edited PDF metadata", outUri.toString())
                        }.onFailure { error = it.message }
                        loading = false
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Apply Metadata to Active PDF") }
        }
    }
}

// 14. PDF SIGNATURE
@Composable
private fun PdfSignatureScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var totalPages by remember { mutableIntStateOf(1) }
    var targetPage by remember { mutableStateOf("1") }
    var position by remember { mutableStateOf(SignaturePosition.BOTTOM_RIGHT) }
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(600, 300)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(activePdfUri) {
        if (activePdfUri != null) {
            runCatching { PdfEngine.getPageCount(context, activePdfUri) }.onSuccess { totalPages = it }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("Sign PDF", onPickPdf)
            return@Column
        }
        Text("Draw Signature Below:", fontWeight = FontWeight.SemiBold)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(Color.White, RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset -> currentStroke = listOf(offset) },
                        onDrag = { change, _ -> currentStroke = currentStroke + change.position },
                        onDragEnd = {
                            if (currentStroke.isNotEmpty()) strokes = strokes + listOf(currentStroke)
                            currentStroke = emptyList()
                        }
                    )
                }
        ) {
            val all = strokes + listOf(currentStroke)
            for (s in all) {
                if (s.size < 2) continue
                val path = Path().apply {
                    moveTo(s[0].x, s[0].y)
                    for (i in 1 until s.size) lineTo(s[i].x, s[i].y)
                }
                drawPath(path, Color(0xFF0F2D82), style = Stroke(width = 6f))
            }
        }
        OutlinedButton(onClick = { strokes = emptyList(); currentStroke = emptyList() }) {
            Text("Clear Signature")
        }
        OutlinedTextField(
            value = targetPage,
            onValueChange = { targetPage = it },
            label = { Text("Page Number (1-$totalPages)") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SignaturePosition.entries.forEach { pos ->
                FilterChip(selected = position == pos, onClick = { position = pos }, label = { Text(pos.label) })
            }
        }
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        val rawStrokes = strokes.map { s -> s.map { it.x to it.y } }
                        val bmp = PdfEngine.strokesToSignatureBitmap(rawStrokes, canvasSize.width, canvasSize.height)
                        try {
                            val pageNum = targetPage.toIntOrNull() ?: 1
                            PdfEngine.stampSignature(context, activePdfUri, bmp, pageNum, position, outUri)
                        } finally {
                            bmp.recycle()
                        }
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Signed.pdf")
                        success = "Signature stamped onto Active PDF."
                        onRecordHistory("Added signature to PDF", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = strokes.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Stamp Signature on Active PDF") }
    }
}

// 15. PDF WATERMARK
@Composable
private fun PdfWatermarkScreen(
    activePdfUri: Uri?,
    onPickPdf: () -> Unit,
    onPdfUpdated: (Uri, String) -> Unit,
    onDownloadPdf: () -> Unit,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("CONFIDENTIAL") }
    var opacity by remember { mutableFloatStateOf(0.25f) }
    var fontSize by remember { mutableFloatStateOf(44f) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusBanner(loading, error, success, savedUri, onDownloadClick = onDownloadPdf)
        if (activePdfUri == null) {
            NoActivePdfPrompt("PDF Watermark", onPickPdf)
            return@Column
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Watermark Text") },
            modifier = Modifier.fillMaxWidth()
        )
        Text("Opacity: ${(opacity * 100).toInt()}%")
        Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.08f..0.80f)
        Text("Font Size: ${fontSize.toInt()} pt")
        Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 20f..80f)
        Button(
            onClick = {
                scope.launch {
                    loading = true; error = null; success = null
                    runCatching {
                        val outUri = createWorkingPdfUri(context)
                        PdfEngine.addWatermark(context, activePdfUri, text, fontSize, opacity, 45.0, outUri)
                        outUri
                    }.onSuccess { outUri ->
                        savedUri = outUri
                        onPdfUpdated(outUri, "Watermarked.pdf")
                        success = "Watermark applied to Active PDF."
                        onRecordHistory("Added PDF watermark: $text", outUri.toString())
                    }.onFailure { error = it.message }
                    loading = false
                }
            },
            enabled = text.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Apply Watermark to Active PDF") }
    }
}
