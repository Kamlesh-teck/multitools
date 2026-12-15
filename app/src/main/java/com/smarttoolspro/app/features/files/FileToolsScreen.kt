package com.smarttoolspro.app.features.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.smarttoolspro.app.core.data.ToolHistoryEntity
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.launch

@Composable
fun FileToolHost(
    tool: ToolItem,
    historyEntries: List<ToolHistoryEntity>,
    onRecordHistory: (String, String?) -> Unit
) {
    val fileSubTools = remember {
        listOf(
            ToolItem("file_manager", "File Manager", "Browse SAF folders & files", ToolCategory.FILES, Icons.Rounded.FolderOpen),
            ToolItem("file_folders", "Folders", "Create & organize folders", ToolCategory.FILES, Icons.Rounded.CreateNewFolder),
            ToolItem("file_search", "File Search", "Search inside chosen folder", ToolCategory.FILES, Icons.Rounded.Search),
            ToolItem("file_sorter", "File Sorter", "Sort by name, size or date", ToolCategory.FILES, Icons.Rounded.Sort),
            ToolItem("file_unzip", "ZIP Extractor", "Extract ZIP archives", ToolCategory.FILES, Icons.Rounded.FolderZip),
            ToolItem("file_zip", "ZIP Compressor", "Compress files into ZIP", ToolCategory.FILES, Icons.Rounded.Archive),
            ToolItem("file_renamer", "Batch Rename", "Batch rename files safely", ToolCategory.FILES, Icons.Rounded.DriveFileRenameOutline),
            ToolItem("file_duplicates", "Duplicates", "Find identical files by hash", ToolCategory.FILES, Icons.Rounded.FileCopy),
            ToolItem("file_storage", "Storage", "Inspect folder size breakdown", ToolCategory.FILES, Icons.Rounded.Storage),
            ToolItem("file_share", "File Share", "Share files via Android sheet", ToolCategory.FILES, Icons.Rounded.Share),
            ToolItem("file_props", "Properties", "Inspect MIME, size & SHA-256", ToolCategory.FILES, Icons.Rounded.Info),
            ToolItem("file_recent", "Recent Files", "Recently accessed items", ToolCategory.FILES, Icons.Rounded.History)
        )
    }

    var selectedId by remember(tool.id) {
        mutableStateOf(if (fileSubTools.any { it.id == tool.id }) tool.id else "file_manager")
    }
    val activeTool = fileSubTools.firstOrNull { it.id == selectedId } ?: fileSubTools.first()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(fileSubTools, key = { it.id }) { subTool ->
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
                "file_manager", "file_folders", "file_sorter" -> SafBrowserScreen(activeTool, onRecordHistory)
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

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) treeUri = uri }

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

    val pickZip = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { if (it != null) zipUri = it }
    val pickDest = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { if (it != null) destTreeUri = it }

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

        Button(
            onClick = { pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
            modifier = Modifier.fillMaxWidth()
        ) {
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

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { if (it.isNotEmpty()) files = files + it }
    val saveZip = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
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

        Button(
            onClick = { pickFiles.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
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
