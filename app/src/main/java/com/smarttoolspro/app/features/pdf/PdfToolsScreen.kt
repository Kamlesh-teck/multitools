package com.smarttoolspro.app.features.pdf

import android.graphics.Bitmap
import android.net.Uri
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.launch

@Composable
fun PdfToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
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

    Column(modifier = Modifier.fillMaxSize()) {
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
        Box(modifier = Modifier.fillMaxSize()) {
            when (activeTool.id) {
                "pdf_img_to_pdf" -> ImageToPdfScreen(onRecordHistory)
                "pdf_text_to_pdf" -> TextToPdfScreen(onRecordHistory)
                "pdf_viewer" -> PdfViewerScreen()
                "pdf_merger" -> PdfMergerScreen(onRecordHistory)
                "pdf_splitter" -> PdfSplitterScreen(onRecordHistory)
                "pdf_compressor" -> PdfCompressorScreen(onRecordHistory)
                "pdf_reorder" -> PdfReorderScreen(onRecordHistory)
                "pdf_rotate" -> PdfRotateScreen(onRecordHistory)
                "pdf_lock" -> PdfLockScreen(onRecordHistory)
                "pdf_unlock" -> PdfUnlockScreen(onRecordHistory)
                "pdf_extract" -> PdfExtractorScreen(onRecordHistory)
                "pdf_to_images" -> PdfToImagesScreen(onRecordHistory)
                "pdf_metadata" -> PdfMetadataScreen(onRecordHistory)
                "pdf_signature" -> PdfSignatureScreen(onRecordHistory)
                "pdf_watermark" -> PdfWatermarkScreen(onRecordHistory)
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
    outputMime: String = "application/pdf"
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
private fun ImageToPdfScreen(onRecordHistory: (String, String?) -> Unit) {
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
    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.imagesToPdf(context, images, uri, fitToImage)
                }.onSuccess {
                    savedUri = uri
                    success = "Created PDF with ${images.size} page(s)."
                    onRecordHistory("Converted ${images.size} images to PDF", uri.toString())
                }.onFailure { error = it.message ?: "Failed to create PDF" }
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
        StatusBanner(loading, error, success, savedUri)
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
            onClick = { createPdf.launch("images_${System.currentTimeMillis()}.pdf") },
            enabled = images.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Convert & Save PDF")
        }
    }
}

// 2. TEXT TO PDF
@Composable
private fun TextToPdfScreen(onRecordHistory: (String, String?) -> Unit) {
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
    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.textToPdf(context, text, uri, fontSize)
                }.onSuccess {
                    savedUri = uri
                    success = "Text exported to PDF successfully."
                    onRecordHistory("Exported text to PDF", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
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
            onClick = { createPdf.launch("document_${System.currentTimeMillis()}.pdf") },
            enabled = text.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save as PDF")
        }
    }
}

// 3. PDF VIEWER
@Composable
private fun PdfViewerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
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
                pageIndex = index.coerceIn(0, total - 1)
            }.onFailure { error = it.message }
            loading = false
        }
    }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            loadPage(uri, 0)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatusBanner(loading, error, null, null)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Open PDF File" else StorageUtils.getFileName(context, pdfUri!!))
        }
        if (totalPages > 0 && pdfUri != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { loadPage(pdfUri!!, pageIndex - 1) },
                    enabled = pageIndex > 0 && !loading
                ) { Text("Prev") }
                Text("Page ${pageIndex + 1} of $totalPages", fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { loadPage(pdfUri!!, pageIndex + 1) },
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
private fun PdfMergerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val pickPdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) files = files + it
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.mergePdfs(context, files, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "Merged ${files.size} PDFs successfully."
                    onRecordHistory("Merged ${files.size} PDF files", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { pickPdfs.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Add PDF Files (${files.size})")
        }
        files.forEachIndexed { idx, uri ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${idx + 1}. ${StorageUtils.getFileName(context, uri)}", Modifier.weight(1f))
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
            onClick = { savePdf.launch("merged_${System.currentTimeMillis()}.pdf") },
            enabled = files.size >= 2 && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Merge & Save PDF") }
    }
}

// 5. PDF SPLITTER
@Composable
private fun PdfSplitterScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var totalPages by remember { mutableIntStateOf(0) }
    var rangeSpec by remember { mutableStateOf("1-2") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var savedMime by remember { mutableStateOf("application/pdf") }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            scope.launch {
                runCatching { PdfEngine.getPageCount(context, uri) }
                    .onSuccess { totalPages = it; rangeSpec = "1-$it" }
                    .onFailure { error = it.message }
            }
        }
    }
    val saveRangePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.extractPagesToPdf(context, pdfUri!!, rangeSpec, uri)
                }.onSuccess { count ->
                    savedUri = uri; savedMime = "application/pdf"
                    success = "Saved $count page(s) to new PDF."
                    onRecordHistory("Split $count pages from PDF", uri.toString())
                }.onFailure { error = it.message }
                loading = false
            }
        }
    }
    val saveAllZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.splitAllPagesToZip(context, pdfUri!!, uri)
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
        StatusBanner(loading, error, success, savedUri, savedMime)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else "${StorageUtils.getFileName(context, pdfUri!!)} ($totalPages pages)")
        }
        OutlinedTextField(
            value = rangeSpec,
            onValueChange = { rangeSpec = it },
            label = { Text("Page Range (e.g. 1-3, 5)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { saveRangePdf.launch("split_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Split Range to PDF") }
        OutlinedButton(
            onClick = { saveAllZip.launch("split_pages_${System.currentTimeMillis()}.zip") },
            enabled = pdfUri != null && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Split Every Page into Separate PDFs (ZIP)") }
    }
}

// 6. PDF COMPRESSOR
@Composable
private fun PdfCompressorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var quality by remember { mutableFloatStateOf(0.55f) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pdfUri = uri
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                val before = StorageUtils.getFileSize(context, pdfUri!!)
                runCatching {
                    PdfEngine.compressPdf(context, pdfUri!!, uri, quality)
                }.onSuccess {
                    val after = StorageUtils.getFileSize(context, uri)
                    savedUri = uri
                    success = "Compressed: ${StorageUtils.formatFileSize(before)} → ${StorageUtils.formatFileSize(after)}"
                    onRecordHistory("Compressed PDF (${StorageUtils.formatFileSize(after)})", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (pdfUri == null) "Select PDF"
                else "${StorageUtils.getFileName(context, pdfUri!!)} (${StorageUtils.formatFileSize(StorageUtils.getFileSize(context, pdfUri!!))})"
            )
        }
        Text("Compression Quality: ${(quality * 100).toInt()}% (lower = smaller file)")
        Slider(value = quality, onValueChange = { quality = it }, valueRange = 0.25f..0.90f)
        Button(
            onClick = { savePdf.launch("compressed_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Compress & Save PDF") }
    }
}

// 7. PDF PAGE REORDER
@Composable
private fun PdfReorderScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var pageOrder by remember { mutableStateOf<List<Int>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            scope.launch {
                runCatching { PdfEngine.getPageCount(context, uri) }
                    .onSuccess { pageOrder = (0 until it).toList() }
                    .onFailure { error = it.message }
            }
        }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.reorderPdfPages(context, pdfUri!!, pageOrder, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "Saved reordered PDF (${pageOrder.size} pages)."
                    onRecordHistory("Reordered PDF pages", uri.toString())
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else StorageUtils.getFileName(context, pdfUri!!))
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
            onClick = { savePdf.launch("reordered_${System.currentTimeMillis()}.pdf") },
            enabled = pageOrder.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save Reordered PDF") }
    }
}

// 8. PDF ROTATE
@Composable
private fun PdfRotateScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var degrees by remember { mutableIntStateOf(90) }
    var pageRange by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) pdfUri = it }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.rotatePdf(context, pdfUri!!, degrees, pageRange.ifBlank { null }, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "Rotated PDF by $degrees°."
                    onRecordHistory("Rotated PDF by $degrees°", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else StorageUtils.getFileName(context, pdfUri!!))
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
            onClick = { savePdf.launch("rotated_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Rotate & Save PDF") }
    }
}

// 9. PDF LOCK
@Composable
private fun PdfLockScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var userPass by remember { mutableStateOf("") }
    var ownerPass by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) pdfUri = it }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.lockPdf(context, pdfUri!!, userPass, ownerPass, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "PDF encrypted with password protection."
                    onRecordHistory("Password protected PDF", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else StorageUtils.getFileName(context, pdfUri!!))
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
            onClick = { savePdf.launch("locked_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && userPass.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Encrypt & Save PDF") }
    }
}

// 10. PDF UNLOCK
@Composable
private fun PdfUnlockScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) pdfUri = it }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.unlockPdf(context, pdfUri!!, password, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "PDF password removed successfully."
                    onRecordHistory("Unlocked PDF", uri.toString())
                }.onFailure { error = it.message ?: "Incorrect password or invalid PDF" }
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select Encrypted PDF" else StorageUtils.getFileName(context, pdfUri!!))
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Current PDF Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { savePdf.launch("unlocked_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && password.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Unlock & Save PDF") }
    }
}

// 11. PDF PAGE EXTRACTOR
@Composable
private fun PdfExtractorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var totalPages by remember { mutableIntStateOf(0) }
    var pagesSpec by remember { mutableStateOf("1") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            scope.launch {
                runCatching { PdfEngine.getPageCount(context, uri) }
                    .onSuccess { totalPages = it }
                    .onFailure { error = it.message }
            }
        }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.extractPagesToPdf(context, pdfUri!!, pagesSpec, uri)
                }.onSuccess { count ->
                    savedUri = uri
                    success = "Extracted $count page(s)."
                    onRecordHistory("Extracted $count PDF page(s)", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else "${StorageUtils.getFileName(context, pdfUri!!)} ($totalPages pages)")
        }
        OutlinedTextField(
            value = pagesSpec,
            onValueChange = { pagesSpec = it },
            label = { Text("Pages to Extract (e.g. 1, 3, 5-7)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { savePdf.launch("extracted_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && pagesSpec.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Extract & Save PDF") }
    }
}

// 12. PDF TO IMAGES
@Composable
private fun PdfToImagesScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) pdfUri = it }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.pdfToImagesZip(context, pdfUri!!, uri)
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
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else StorageUtils.getFileName(context, pdfUri!!))
        }
        Button(
            onClick = { saveZip.launch("pdf_images_${System.currentTimeMillis()}.zip") },
            enabled = pdfUri != null && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Convert All Pages to PNG (ZIP)") }
    }
}

// 13. PDF METADATA VIEWER & EDITOR
@Composable
private fun PdfMetadataScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var meta by remember { mutableStateOf<PdfMetadataInfo?>(null) }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            scope.launch {
                loading = true; error = null
                runCatching { PdfEngine.readMetadata(context, uri) }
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
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.updateMetadata(context, pdfUri!!, title, author, subject, keywords, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "Updated PDF metadata saved."
                    onRecordHistory("Edited PDF metadata", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Select PDF")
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
                onClick = { savePdf.launch("metadata_${System.currentTimeMillis()}.pdf") },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Updated Metadata") }
        }
    }
}

// 14. PDF SIGNATURE
@Composable
private fun PdfSignatureScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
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

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            scope.launch {
                runCatching { PdfEngine.getPageCount(context, uri) }.onSuccess { totalPages = it }
            }
        }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    val rawStrokes = strokes.map { s -> s.map { it.x to it.y } }
                    val bmp = PdfEngine.strokesToSignatureBitmap(rawStrokes, canvasSize.width, canvasSize.height)
                    try {
                        val pageNum = targetPage.toIntOrNull() ?: 1
                        PdfEngine.stampSignature(context, pdfUri!!, bmp, pageNum, position, uri)
                    } finally {
                        bmp.recycle()
                    }
                }.onSuccess {
                    savedUri = uri
                    success = "Signed PDF saved."
                    onRecordHistory("Added signature to PDF", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else "${StorageUtils.getFileName(context, pdfUri!!)} ($totalPages pages)")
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
            onClick = { savePdf.launch("signed_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && strokes.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Stamp Signature & Save") }
    }
}

// 15. PDF WATERMARK
@Composable
private fun PdfWatermarkScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var text by remember { mutableStateOf("CONFIDENTIAL") }
    var opacity by remember { mutableFloatStateOf(0.25f) }
    var fontSize by remember { mutableFloatStateOf(44f) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) pdfUri = it }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfUri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    PdfEngine.addWatermark(context, pdfUri!!, text, fontSize, opacity, 45.0, uri)
                }.onSuccess {
                    savedUri = uri
                    success = "Watermark applied to all pages."
                    onRecordHistory("Added PDF watermark: $text", uri.toString())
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
        StatusBanner(loading, error, success, savedUri)
        Button(onClick = { openPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pdfUri == null) "Select PDF" else StorageUtils.getFileName(context, pdfUri!!))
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
            onClick = { savePdf.launch("watermarked_${System.currentTimeMillis()}.pdf") },
            enabled = pdfUri != null && text.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Apply Watermark & Save") }
    }
}
