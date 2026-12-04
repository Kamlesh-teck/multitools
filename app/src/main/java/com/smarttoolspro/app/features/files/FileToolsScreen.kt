package com.smarttoolspro.app.features.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.smarttoolspro.app.core.data.ToolHistoryEntity
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FileToolHost(
    tool: ToolItem,
    historyEntries: List<ToolHistoryEntity>,
    onRecordHistory: (String, String?) -> Unit
) {
    when (tool.id) {
        "file_manager", "file_folders", "file_sorter" -> SafBrowserScreen(tool, onRecordHistory)
        "file_search" -> FileSearchScreen(onRecordHistory)
        "file_unzip" -> ZipExtractorScreen(onRecordHistory)
        "file_zip" -> ZipCompressorScreen(onRecordHistory)
        "file_renamer" -> BatchRenamerScreen(onRecordHistory)
        "file_duplicates" -> DuplicateFinderScreen(onRecordHistory)
        "file_storage" -> StorageAnalyzerScreen()
        "file_share" -> FileShareScreen(onRecordHistory)
        "file_props" -> FilePropertiesScreen()
        "file_recent" -> RecentFilesScreen(historyEntries)
    }
}

@Composable
private fun SafBrowserScreen(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    var treeUri by remember { mutableStateOf<Uri?>(null) }
    var sortOrder by remember { mutableStateOf(FileSortOrder.NAME_ASC) }
    var entries by remember { mutableStateOf<List<SafFileEntry>>(emptyList()) }
    var newFolderName by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun refresh(uri: Uri, order: FileSortOrder = sortOrder) {
        entries = FileEngine.listDirectory(context, uri, order)
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            treeUri = uri
            refresh(uri)
            onRecordHistory("Opened SAF folder (${tool.title})", uri.toString())
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        Button(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.FolderOpen, null)
            Spacer(Modifier.width(8.dp))
            Text(if (treeUri == null) "Authorize & Select Folder" else "Change Folder")
        }

        val currentTree = treeUri
        if (currentTree != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("New Folder Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val root = DocumentFile.fromTreeUri(context, currentTree)
                        val created = root?.createDirectory(newFolderName.trim())
                        if (created != null) {
                            statusMsg = "Created folder '${newFolderName.trim()}'"
                            newFolderName = ""
                            refresh(currentTree)
                        } else {
                            errorMsg = "Could not create folder."
                        }
                    },
                    enabled = newFolderName.isNotBlank()
                ) { Text("Create") }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(FileSortOrder.entries) { order ->
                    FilterChip(
                        selected = sortOrder == order,
                        onClick = {
                            sortOrder = order
                            refresh(currentTree, order)
                        },
                        label = { Text(order.label) }
                    )
                }
            }

            Text("Items (${entries.size}):", fontWeight = FontWeight.Bold)
            entries.forEach { item ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (item.isDirectory) "Folder" else StorageUtils.formatFileSize(item.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!item.isDirectory) {
                            IconButton(onClick = { StorageUtils.shareUri(context, item.uri, item.mimeType) }) {
                                Icon(Icons.Rounded.Share, "Share")
                            }
                        }
                        IconButton(onClick = {
                            val deleted = DocumentFile.fromSingleUri(context, item.uri)?.delete()
                                ?: DocumentFile.fromTreeUri(context, item.uri)?.delete()
                                ?: false
                            if (deleted) {
                                statusMsg = "Deleted ${item.name}"
                                refresh(currentTree)
                            } else {
                                errorMsg = "Unable to delete ${item.name}"
                            }
                        }) { Icon(Icons.Rounded.Delete, "Delete") }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileSearchScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var treeUri by remember { mutableStateOf<Uri?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SafFileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) treeUri = uri
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (treeUri == null) "1. Select Folder to Search" else "Folder Selected")
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search filename or extension (e.g. .pdf)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                val root = treeUri ?: return@Button
                scope.launch {
                    loading = true
                    val found = FileEngine.searchRecursive(context, root, query)
                    results = found
                    onRecordHistory("Searched '$query' (${found.size} matches)", null)
                    loading = false
                }
            },
            enabled = treeUri != null && query.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Search Folder") }

        results.forEach { item ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (item.isDirectory) "Folder" else StorageUtils.formatFileSize(item.sizeBytes),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (!item.isDirectory) {
                        IconButton(onClick = { StorageUtils.shareUri(context, item.uri, item.mimeType) }) {
                            Icon(Icons.Rounded.Share, "Share")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZipExtractorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zipUri by remember { mutableStateOf<Uri?>(null) }
    var destTreeUri by remember { mutableStateOf<Uri?>(null) }
    var loading by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) zipUri = it }
    val pickDest = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) destTreeUri = it }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        Button(onClick = { pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (zipUri == null) "1. Select ZIP Archive" else StorageUtils.getFileName(context, zipUri!!))
        }
        OutlinedButton(onClick = { pickDest.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (destTreeUri == null) "2. Select Extraction Folder" else "Destination Folder Ready")
        }
        Button(
            onClick = {
                val z = zipUri ?: return@Button
                val d = destTreeUri ?: return@Button
                scope.launch {
                    loading = true
                    errorMsg = null
                    statusMsg = null
                    runCatching { FileEngine.extractZipToDirectory(context, z, d) }
                        .onSuccess { count ->
                            statusMsg = "Extracted $count file(s) successfully."
                            onRecordHistory("Extracted $count files from ZIP", d.toString())
                        }
                        .onFailure { errorMsg = it.message ?: "ZIP extraction failed." }
                    loading = false
                }
            },
            enabled = zipUri != null && destTreeUri != null && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Extract All Files") }
    }
}

@Composable
private fun ZipCompressorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) files = files + it
    }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null && files.isNotEmpty()) {
            scope.launch {
                loading = true
                errorMsg = null
                statusMsg = null
                runCatching { FileEngine.compressFilesToZip(context, files, uri) }
                    .onSuccess { count ->
                        statusMsg = "Compressed $count file(s) into ZIP."
                        onRecordHistory("Created ZIP with $count files", uri.toString())
                    }
                    .onFailure { errorMsg = it.message }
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
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        Button(onClick = { pickFiles.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Add Files to Archive (${files.size})")
        }
        files.forEachIndexed { idx, uri ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(StorageUtils.getFileName(context, uri), Modifier.weight(1f))
                    IconButton(onClick = { files = files.filterIndexed { i, _ -> i != idx } }) {
                        Icon(Icons.Rounded.Close, "Remove")
                    }
                }
            }
        }
        Button(
            onClick = { saveZip.launch("archive_${System.currentTimeMillis()}.zip") },
            enabled = files.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Create & Save ZIP") }
    }
}

@Composable
private fun BatchRenamerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    var treeUri by remember { mutableStateOf<Uri?>(null) }
    var prefix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) treeUri = it }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)
        Button(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (treeUri == null) "Select Authorized Folder" else "Folder Selected")
        }
        OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Add Prefix (optional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find in Filename (optional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace With") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                val rootUri = treeUri ?: return@Button
                val root = DocumentFile.fromTreeUri(context, rootUri) ?: return@Button
                var renamed = 0
                for (doc in root.listFiles()) {
                    if (doc.isDirectory) continue
                    val oldName = doc.name ?: continue
                    var updated = oldName
                    if (findText.isNotEmpty()) updated = updated.replace(findText, replaceText)
                    if (prefix.isNotEmpty()) updated = "$prefix$updated"
                    if (updated != oldName && doc.renameTo(updated)) renamed++
                }
                statusMsg = "Renamed $renamed file(s)."
                onRecordHistory("Batch renamed $renamed files", rootUri.toString())
            },
            enabled = treeUri != null && (prefix.isNotEmpty() || findText.isNotEmpty()),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Batch Rename Files") }
    }
}

@Composable
private fun DuplicateFinderScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var duplicates by remember { mutableStateOf>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true
                val found = FileEngine.findDuplicates(context, uri)
                duplicates = found
                scanned = true
                onRecordHistory("Scanned folder for duplicates (${found.size} sets)", uri.toString())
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
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text("Select Folder to Scan for Duplicates")
        }
        if (scanned && duplicates.isEmpty() && !loading) {
            Text("No identical duplicate files found in this folder.")
        }
        duplicates.entries.forEach { mapEntry ->
            val hash = mapEntry.key
            val group = mapEntry.value
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Duplicate Set (${group.size} copies - ${StorageUtils.formatFileSize(group.first().sizeBytes)})",
                        fontWeight = FontWeight.Bold
                    )
                    Text("SHA-256: ${hash.take(16)}...", style = MaterialTheme.typography.labelSmall)
                    group.forEach { fileItem ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fileItem.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            IconButton(onClick = {
                                if (DocumentFile.fromSingleUri(context, fileItem.uri)?.delete() == true) {
                                    duplicates = duplicates.mapValues { pair ->
                                        pair.value.filterNot { it.uri == fileItem.uri }
                                    }.filter { it.value.size > 1 }
                                }
                            }) { Icon(Icons.Rounded.Delete, "Delete Duplicate") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageAnalyzerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var breakdown by remember { mutableStateOf<StorageBreakdown?>(null) }
    var loading by remember { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true
                runCatching { FileEngine.analyzeStorage(context, uri) }.onSuccess { breakdown = it }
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
        Button(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text("Select Folder to Analyze Storage")
        }
        val b = breakdown
        if (b != null) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Total: ${StorageUtils.formatFileSize(b.totalBytes)} (${b.totalFiles} files, ${b.totalFolders} folders)",
                        fontWeight = FontWeight.Bold
                    )
                    b.categorySizes.entries.forEach { catEntry ->
                        val cat = catEntry.key
                        val bytes = catEntry.value
                        val ratio = if (b.totalBytes > 0L) (bytes.toFloat() / b.totalBytes).coerceIn(0f, 1f) else 0f
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cat)
                                Text("${StorageUtils.formatFileSize(bytes)} (${(ratio * 100).toInt()}%)")
                            }
                            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            if (b.largestFiles.isNotEmpty()) {
                Text("Largest Files:", fontWeight = FontWeight.Bold)
                b.largestFiles.forEach { f ->
                    Text("- ${f.name} (${StorageUtils.formatFileSize(f.sizeBytes)})", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun FileShareScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            StorageUtils.shareUri(context, uri, mime)
            onRecordHistory("Shared ${StorageUtils.getFileName(context, uri)}", uri.toString())
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(onClick = { pickFile.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Share, null)
            Spacer(Modifier.width(8.dp))
            Text("Pick Any File to Share")
        }
        selectedUri?.let {
            Text("Last shared: ${StorageUtils.getFileName(context, it)}")
        }
    }
}

@Composable
private fun FilePropertiesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<FilePropertiesInfo?>(null) }
    var loading by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true
                runCatching { FileEngine.inspectProperties(context, uri) }.onSuccess { info = it }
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
        Button(onClick = { pickFile.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Select File to Inspect")
        }
        val p = info
        if (p != null) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${p.name}", fontWeight = FontWeight.Bold)
                    Text("MIME Type: ${p.mimeType}")
                    Text("Size: ${p.formattedSize} (${p.sizeBytes} bytes)")
                    if (p.lastModified > 0L) {
                        Text("Modified: ${dateFmt.format(Date(p.lastModified))}")
                    }
                    HorizontalDivider()
                    Text("MD5:", fontWeight = FontWeight.SemiBold)
                    Text(p.md5, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Text("SHA-256:", fontWeight = FontWeight.SemiBold)
                    Text(p.sha256, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun RecentFilesScreen(historyEntries: List<ToolHistoryEntity>) {
    val context = LocalContext.current
    val fileHistory = remember(historyEntries) {
        historyEntries.filter { !it.outputUri.isNullOrBlank() }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Recently Created & Processed Files", fontWeight = FontWeight.Bold)
        if (fileHistory.isEmpty()) {
            Text("No processed files recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            fileHistory.forEach { entry ->
                val uri = remember(entry.outputUri) { runCatching { Uri.parse(entry.outputUri) }.getOrNull() }
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.details, fontWeight = FontWeight.SemiBold)
                            Text(entry.title, style = MaterialTheme.typography.bodySmall)
                        }
                        if (uri != null) {
                            IconButton(onClick = {
                                val mime = context.contentResolver.getType(uri) ?: "*/*"
                                runCatching { StorageUtils.shareUri(context, uri, mime) }
                            }) { Icon(Icons.Rounded.Share, "Share") }
                        }
                    }
                }
            }
        }
    }
}
