package com.smarttoolspro.app.features.image

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import com.smarttoolspro.app.features.scanner.ScannerPassportScreen
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ImageToolHost(
    tool: ToolItem,
    defaultQuality: Int,
    onRecordHistory: (String, String?) -> Unit
) {
    val imageSubTools = remember {
        listOf(
            ToolItem("img_editor", "Photo Editor", "Full photo editing suite", ToolCategory.IMAGE, Icons.Rounded.Edit),
            ToolItem("img_crop", "Crop", "Crop with aspect ratios", ToolCategory.IMAGE, Icons.Rounded.Crop),
            ToolItem("img_resize", "Resize", "Change width & height", ToolCategory.IMAGE, Icons.Rounded.PhotoSizeSelectLarge),
            ToolItem("img_compress", "Compress", "Shrink size with quality slider", ToolCategory.IMAGE, Icons.Rounded.Compress),
            ToolItem("img_rotate", "Rotate & Flip", "Rotate & flip images", ToolCategory.IMAGE, Icons.Rounded.Rotate90DegreesCw),
            ToolItem("img_filters", "Filters", "Color presets & tones", ToolCategory.IMAGE, Icons.Rounded.PhotoFilter),
            ToolItem("img_brightness", "Brightness", "Fine-tune lighting", ToolCategory.IMAGE, Icons.Rounded.Brightness6),
            ToolItem("img_bg_remove", "BG Remover", "On-device ML segmentation", ToolCategory.IMAGE, Icons.Rounded.AutoAwesome),
            ToolItem("img_passport", "Passport Photo", "Create printable ID photos", ToolCategory.IMAGE, Icons.Rounded.Portrait),
            ToolItem("img_collage", "Collage", "Combine photos in grids", ToolCategory.IMAGE, Icons.Rounded.GridView),
            ToolItem("img_add_text", "Add Text", "Overlay styled text", ToolCategory.IMAGE, Icons.Rounded.Title),
            ToolItem("img_convert", "Convert", "JPG, PNG, WEBP conversion", ToolCategory.IMAGE, Icons.Rounded.Transform),
            ToolItem("img_color_picker", "Color Picker", "Pick HEX & RGB from image", ToolCategory.IMAGE, Icons.Rounded.Colorize),
            ToolItem("img_watermark", "Watermark", "Protect images with text", ToolCategory.IMAGE, Icons.Rounded.BrandingWatermark)
        )
    }

    var selectedId by remember(tool.id) {
        mutableStateOf(if (imageSubTools.any { it.id == tool.id }) tool.id else "img_editor")
    }
    val activeTool = imageSubTools.firstOrNull { it.id == selectedId } ?: imageSubTools.first()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(imageSubTools, key = { it.id }) { subTool ->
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
                "img_passport" -> ScannerPassportScreen(onRecordHistory)
                "img_collage" -> PhotoCollageScreen(onRecordHistory)
                "img_color_picker" -> ColorPickerScreen()
                else -> SingleImageEditorScreen(activeTool, defaultQuality, onRecordHistory)
            }
        }
    }
}

@Composable
private fun SingleImageEditorScreen(
    tool: ToolItem,
    defaultQuality: Int,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var undoStack by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    val currentBitmap = undoStack.lastOrNull()

    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    // Tool-specific controls
    var cropLeft by remember { mutableFloatStateOf(0.1f) }
    var cropTop by remember { mutableFloatStateOf(0.1f) }
    var cropRight by remember { mutableFloatStateOf(0.9f) }
    var cropBottom by remember { mutableFloatStateOf(0.9f) }

    var resizeW by remember { mutableStateOf("1080") }
    var resizeH by remember { mutableStateOf("1080") }
    var lockAspect by remember { mutableStateOf(true) }

    var exportFormat by remember { mutableStateOf(ExportImageFormat.JPEG) }
    var quality by remember { mutableIntStateOf(defaultQuality) }
    var estimatedBytes by remember { mutableIntStateOf(0) }

    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }

    var overlayText by remember { mutableStateOf("Smart Tools Pro") }
    var textSizeSp by remember { mutableFloatStateOf(28f) }
    var textColor by remember { mutableIntStateOf(AndroidColor.WHITE) }
    var textPill by remember { mutableStateOf(true) }
    var textX by remember { mutableFloatStateOf(0.5f) }
    var textY by remember { mutableFloatStateOf(0.85f) }

    var watermarkText by remember { mutableStateOf("© Smart Tools Pro") }
    var watermarkOpacity by remember { mutableFloatStateOf(0.45f) }
    var watermarkTiled by remember { mutableStateOf(false) }

    var bgFillColor by remember { mutableStateOf<Int?>(null) }

    fun pushBitmap(newBmp: Bitmap) {
        redoStack.forEach { it.recycle() }
        redoStack = emptyList()
        val next = undoStack + newBmp
        if (next.size > 6) {
            next.first().recycle()
            undoStack = next.drop(1)
        } else {
            undoStack = next
        }
        resizeW = newBmp.width.toString()
        resizeH = newBmp.height.toString()
    }

    LaunchedEffect(currentBitmap, exportFormat, quality) {
        val bmp = currentBitmap ?: return@LaunchedEffect
        estimatedBytes = ImageEngine.estimateCompressedBytes(bmp, exportFormat, quality)
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    ImageEngine.loadBitmapWithExif(context, uri, 2048)
                }.onSuccess { bmp ->
                    undoStack.forEach { it.recycle() }
                    redoStack.forEach { it.recycle() }
                    undoStack = listOf(bmp)
                    redoStack = emptyList()
                    resizeW = bmp.width.toString()
                    resizeH = bmp.height.toString()
                }.onFailure { error = it.message ?: "Failed to load image." }
                loading = false
            }
        }
    }

    val saveImage = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(exportFormat.mimeType)
    ) { uri ->
        val bmp = currentBitmap
        if (uri != null && bmp != null) {
            scope.launch {
                loading = true; error = null; success = null
                runCatching {
                    ImageEngine.saveBitmapToUri(context, bmp, uri, exportFormat, quality)
                }.onSuccess {
                    success = "Saved ${exportFormat.extension.uppercase()} image."
                    onRecordHistory("Edited image (${tool.title})", uri.toString())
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
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!error.isNullOrBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(error!!, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
            }
        }
        if (!success.isNullOrBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Text(success!!, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(12.dp))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { pickImage.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PhotoLibrary, null)
                Spacer(Modifier.width(6.dp))
                Text(if (currentBitmap == null) "Select Image" else "Change")
            }
            IconButton(
                enabled = undoStack.size > 1 && !loading,
                onClick = {
                    val last = undoStack.last()
                    undoStack = undoStack.dropLast(1)
                    redoStack = redoStack + last
                }
            ) { Icon(Icons.Rounded.Undo, "Undo") }
            IconButton(
                enabled = redoStack.isNotEmpty() && !loading,
                onClick = {
                    val restored = redoStack.last()
                    redoStack = redoStack.dropLast(1)
                    undoStack = undoStack + restored
                }
            ) { Icon(Icons.Rounded.Redo, "Redo") }
        }

        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = "Preview",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Fit
            )
            Text(
                "Dimensions: ${currentBitmap.width} × ${currentBitmap.height} px • Est. output: ${StorageUtils.formatFileSize(estimatedBytes.toLong())}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Tool-specific panels
            when (tool.id) {
                "img_crop" -> {
                    Text("Left: ${(cropLeft * 100).toInt()}% • Right: ${(cropRight * 100).toInt()}%")
                    Slider(value = cropLeft, onValueChange = { cropLeft = it.coerceAtMost(cropRight - 0.1f) }, valueRange = 0f..0.85f)
                    Slider(value = cropRight, onValueChange = { cropRight = it.coerceAtLeast(cropLeft + 0.1f) }, valueRange = 0.15f..1f)
                    Text("Top: ${(cropTop * 100).toInt()}% • Bottom: ${(cropBottom * 100).toInt()}%")
                    Slider(value = cropTop, onValueChange = { cropTop = it.coerceAtMost(cropBottom - 0.1f) }, valueRange = 0f..0.85f)
                    Slider(value = cropBottom, onValueChange = { cropBottom = it.coerceAtLeast(cropTop + 0.1f) }, valueRange = 0.15f..1f)
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true
                                runCatching { ImageEngine.cropNormalized(currentBitmap, cropLeft, cropTop, cropRight, cropBottom) }
                                    .onSuccess { pushBitmap(it) }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Apply Crop") }
                }

                "img_resize" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = resizeW,
                            onValueChange = { v ->
                                resizeW = v
                                val nw = v.toIntOrNull()
                                if (lockAspect && nw != null && currentBitmap.width > 0) {
                                    resizeH = ((nw.toFloat() / currentBitmap.width) * currentBitmap.height).toInt().toString()
                                }
                            },
                            label = { Text("Width (px)") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = resizeH,
                            onValueChange = { resizeH = it },
                            label = { Text("Height (px)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = lockAspect, onCheckedChange = { lockAspect = it })
                        Text("Lock aspect ratio")
                    }
                    Button(
                        onClick = {
                            val w = resizeW.toIntOrNull() ?: currentBitmap.width
                            val h = resizeH.toIntOrNull() ?: currentBitmap.height
                            scope.launch {
                                loading = true
                                runCatching { ImageEngine.resizeBitmap(currentBitmap, w, h) }.onSuccess { pushBitmap(it) }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Resize Image") }
                }

                "img_rotate" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch { pushBitmap(ImageEngine.rotateOrFlip(currentBitmap, degrees = -90f)) }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("-90°") }
                        OutlinedButton(
                            onClick = {
                                scope.launch { pushBitmap(ImageEngine.rotateOrFlip(currentBitmap, degrees = 90f)) }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("+90°") }
                        OutlinedButton(
                            onClick = {
                                scope.launch { pushBitmap(ImageEngine.rotateOrFlip(currentBitmap, flipHorizontal = true)) }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Flip H") }
                        OutlinedButton(
                            onClick = {
                                scope.launch { pushBitmap(ImageEngine.rotateOrFlip(currentBitmap, flipVertical = true)) }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Flip V") }
                    }
                }

                "img_filters" -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ImageFilterPreset.entries) { preset ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    scope.launch {
                                        loading = true
                                        runCatching { ImageEngine.applyPresetFilter(currentBitmap, preset) }
                                            .onSuccess { pushBitmap(it) }
                                        loading = false
                                    }
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }

                "img_brightness" -> {
                    Text("Brightness: ${brightness.toInt()}")
                    Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -100f..100f)
                    Text("Contrast: ${String.format(Locale.US, "%.2f", contrast)}x")
                    Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..2.0f)
                    Text("Saturation: ${String.format(Locale.US, "%.2f", saturation)}x")
                    Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2.0f)
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true
                                runCatching {
                                    ImageEngine.adjustBrightnessContrastSaturation(currentBitmap, brightness, contrast, saturation)
                                }.onSuccess { pushBitmap(it) }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Apply Adjustments") }
                }

                "img_bg_remove" -> {
                    LaunchedEffect(Unit) { exportFormat = ExportImageFormat.PNG }
                    Text(
                        "Uses on-device ML Kit Subject Segmentation (requires Play Services model on first run).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = bgFillColor == null, onClick = { bgFillColor = null }, label = { Text("Transparent PNG") })
                        FilterChip(selected = bgFillColor == AndroidColor.WHITE, onClick = { bgFillColor = AndroidColor.WHITE }, label = { Text("White") })
                        FilterChip(selected = bgFillColor == AndroidColor.rgb(30, 136, 229), onClick = { bgFillColor = AndroidColor.rgb(30, 136, 229) }, label = { Text("Blue") })
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true; error = null
                                runCatching {
                                    val fg = ImageEngine.removeBackground(currentBitmap)
                                    val fill = bgFillColor
                                    if (fill != null) {
                                        val flat = Bitmap.createBitmap(fg.width, fg.height, Bitmap.Config.ARGB_8888)
                                        android.graphics.Canvas(flat).apply {
                                            drawColor(fill)
                                            drawBitmap(fg, 0f, 0f, null)
                                        }
                                        fg.recycle()
                                        flat
                                    } else fg
                                }.onSuccess {
                                    pushBitmap(it)
                                    success = "Background removed successfully."
                                }.onFailure { error = it.message ?: "Segmentation failed." }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Remove Background Now") }
                }

                "img_add_text" -> {
                    OutlinedTextField(value = overlayText, onValueChange = { overlayText = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
                    Text("Size: ${textSizeSp.toInt()} • Y Position: ${(textY * 100).toInt()}%")
                    Slider(value = textSizeSp, onValueChange = { textSizeSp = it }, valueRange = 14f..72f)
                    Slider(value = textY, onValueChange = { textY = it }, valueRange = 0.1f..0.95f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = textPill, onCheckedChange = { textPill = it })
                        Text("Dark pill background")
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true
                                runCatching {
                                    ImageEngine.addTextOverlay(currentBitmap, overlayText, textSizeSp, textColor, textPill, textX, textY)
                                }.onSuccess { pushBitmap(it) }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Stamp Text onto Image") }
                }

                "img_watermark" -> {
                    OutlinedTextField(value = watermarkText, onValueChange = { watermarkText = it }, label = { Text("Watermark") }, modifier = Modifier.fillMaxWidth())
                    Text("Opacity: ${(watermarkOpacity * 100).toInt()}%")
                    Slider(value = watermarkOpacity, onValueChange = { watermarkOpacity = it }, valueRange = 0.1f..0.95f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = watermarkTiled, onCheckedChange = { watermarkTiled = it })
                        Text("Repeat diagonal tiled watermark")
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true
                                runCatching {
                                    ImageEngine.addImageWatermark(currentBitmap, watermarkText, watermarkOpacity, 28f, watermarkTiled)
                                }.onSuccess { pushBitmap(it) }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Apply Watermark") }
                }

                "img_editor" -> {
                    // Full Photo Editor quick-action bar
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { scope.launch { pushBitmap(ImageEngine.rotateOrFlip(currentBitmap, 90f)) } }, modifier = Modifier.weight(1f)) { Text("Rotate 90°") }
                        OutlinedButton(onClick = { scope.launch { pushBitmap(ImageEngine.applyPresetFilter(currentBitmap, ImageFilterPreset.VIVID)) } }, modifier = Modifier.weight(1f)) { Text("Vivid") }
                        OutlinedButton(onClick = { scope.launch { pushBitmap(ImageEngine.applyPresetFilter(currentBitmap, ImageFilterPreset.NOIR)) } }, modifier = Modifier.weight(1f)) { Text("B&W") }
                    }
                }
            }

            // Format & Quality Export Controls (for all single-image tools including Compression & Format Converter)
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportImageFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = exportFormat == fmt,
                        onClick = { exportFormat = fmt },
                        label = { Text(fmt.label) }
                    )
                }
            }
            if (exportFormat != ExportImageFormat.PNG) {
                Text("Export Quality: $quality%")
                Slider(value = quality.toFloat(), onValueChange = { quality = it.toInt() }, valueRange = 10f..100f)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { saveImage.launch("edited_${System.currentTimeMillis()}.${exportFormat.extension}") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Save, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val file = ImageEngine.saveBitmapToCacheFile(context, currentBitmap, "share_", exportFormat, quality)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            StorageUtils.shareUri(context, uri, exportFormat.mimeType)
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Share, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

// 10. PHOTO COLLAGE MAKER
@Composable
private fun PhotoCollageScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var collageBmp by remember { mutableStateOf<Bitmap?>(null) }
    var gap by remember { mutableFloatStateOf(16f) }
    var bgColor by remember { mutableIntStateOf(AndroidColor.WHITE) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                loading = true; error = null
                runCatching {
                    val bitmaps = uris.take(6).map { ImageEngine.loadBitmapWithExif(context, it, 1000) }
                    try {
                        ImageEngine.buildCollage(bitmaps, gap.toInt(), bgColor)
                    } finally {
                        bitmaps.forEach { it.recycle() }
                    }
                }.onSuccess {
                    collageBmp?.recycle()
                    collageBmp = it
                }.onFailure { error = it.message }
                loading = false
            }
        }
    }

    val saveCollage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        val bmp = collageBmp
        if (uri != null && bmp != null) {
            scope.launch {
                ImageEngine.saveBitmapToUri(context, bmp, uri, ExportImageFormat.JPEG, 92)
                success = "Collage saved."
                onRecordHistory("Created Photo Collage", uri.toString())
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
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!error.isNullOrBlank()) Text(error!!, color = MaterialTheme.colorScheme.error)
        if (!success.isNullOrBlank()) Text(success!!, color = MaterialTheme.colorScheme.primary)
        Button(onClick = { pickImages.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("Pick 2 to 6 Photos for Grid Collage")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = bgColor == AndroidColor.WHITE, onClick = { bgColor = AndroidColor.WHITE }, label = { Text("White Border") })
            FilterChip(selected = bgColor == AndroidColor.BLACK, onClick = { bgColor = AndroidColor.BLACK }, label = { Text("Black Border") })
        }
        collageBmp?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Collage",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentScale = ContentScale.Fit
            )
            Button(
                onClick = { saveCollage.launch("collage_${System.currentTimeMillis()}.jpg") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Collage") }
        }
    }
}

// 13. COLOR PICKER
@Composable
private fun ColorPickerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pickedPixel by remember { mutableIntStateOf(AndroidColor.rgb(26, 115, 232)) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var copiedMsg by remember { mutableStateOf<String?>(null) }

    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { ImageEngine.loadBitmapWithExif(context, uri, 1600) }
                    .onSuccess { bitmap?.recycle(); bitmap = it }
            }
        }
    }

    val r = AndroidColor.red(pickedPixel)
    val g = AndroidColor.green(pickedPixel)
    val b = AndroidColor.blue(pickedPixel)
    val hex = String.format(Locale.US, "#%02X%02X%02X", r, g, b)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(onClick = { pickImg.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("Select Image to Sample Color")
        }
        bitmap?.let { bmp ->
            Text("Tap anywhere on the image below to inspect pixel color:")
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Color Sample",
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { boxSize = it }
                    .pointerInput(bmp, boxSize) {
                        detectTapGestures { offset ->
                            val px = ((offset.x / boxSize.width.coerceAtLeast(1)) * bmp.width)
                                .toInt()
                                .coerceIn(0, bmp.width - 1)
                            val py = ((offset.y / boxSize.height.coerceAtLeast(1)) * bmp.height)
                                .toInt()
                                .coerceIn(0, bmp.height - 1)
                            pickedPixel = bmp.getPixel(px, py)
                        }
                    },
                contentScale = ContentScale.FillWidth
            )
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(48.dp)
                        .background(Color(pickedPixel), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(hex, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("RGB($r, $g, $b)", style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("HEX Color", hex))
                    copiedMsg = "Copied $hex"
                }) { Text("Copy HEX") }
            }
        }
        if (copiedMsg != null) Text(copiedMsg!!, color = MaterialTheme.colorScheme.primary)
    }
}
