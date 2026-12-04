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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun BatchRenamerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val initialUri: Uri? = null
    val initialMsg: String? = null
    var treeUri by remember { mutableStateOf(initialUri) }
    var prefix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf(initialMsg) }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { if (it != null) treeUri = it }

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
        OutlinedTextField(
            value = prefix,
            onValueChange = { prefix = it },
            label = { Text("Add Prefix (optional)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = findText,
            onValueChange = { findText = it },
            label = { Text("Find in Filename (optional)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = replaceText,
            onValueChange = { replaceText = it },
            label = { Text("Replace With") },
            modifier = Modifier.fillMaxWidth()
        )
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
internal fun DuplicateFinderScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val emptyDuplicates: Map<String, List<SafFileEntry>> = emptyMap()
    var duplicates by remember { mutableStateOf(emptyDuplicates) }
    var loading by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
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
internal fun StorageAnalyzerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialBreakdown: StorageBreakdown? = null
    var breakdown by remember { mutableStateOf(initialBreakdown) }
    var loading by remember { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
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
internal fun FileShareScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val initialUri: Uri? = null
    var selectedUri by remember { mutableStateOf(initialUri) }
    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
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
        Button(
            onClick = { pickFile.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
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
internal fun FilePropertiesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialInfo: FilePropertiesInfo? = null
    var info by remember { mutableStateOf(initialInfo) }
    var loading by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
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
        Button(
            onClick = { pickFile.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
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
internal fun RecentFilesScreen(historyEntries: List<ToolHistoryEntity>) {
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
