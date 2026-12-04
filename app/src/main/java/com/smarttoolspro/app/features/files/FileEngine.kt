package com.smarttoolspro.app.features.files

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class SafFileEntry(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val mimeType: String
)

enum class FileSortOrder(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Largest First"),
    SIZE_ASC("Smallest First"),
    DATE_DESC("Newest First"),
    DATE_ASC("Oldest First")
}

data class FilePropertiesInfo(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val formattedSize: String,
    val lastModified: Long,
    val md5: String,
    val sha256: String,
    val uriString: String
)

data class StorageBreakdown(
    val totalFiles: Int,
    val totalFolders: Int,
    val totalBytes: Long,
    val categorySizes: Map<String, Long>,
    val largestFiles: List<SafFileEntry>
)

object FileEngine {

    fun listDirectory(context: Context, treeUri: Uri, sortOrder: FileSortOrder = FileSortOrder.NAME_ASC): List<SafFileEntry> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val entries = root.listFiles().map { doc ->
            SafFileEntry(
                uri = doc.uri,
                name = doc.name ?: "Unnamed",
                isDirectory = doc.isDirectory,
                sizeBytes = if (doc.isDirectory) 0L else doc.length(),
                lastModified = doc.lastModified(),
                mimeType = doc.type ?: if (doc.isDirectory) "vnd.android.document/directory" else "application/octet-stream"
            )
        }
        return sortEntries(entries, sortOrder)
    }

    fun sortEntries(entries: List<SafFileEntry>, sortOrder: FileSortOrder): List<SafFileEntry> {
        val comparator = when (sortOrder) {
            FileSortOrder.NAME_ASC -> compareBy<SafFileEntry> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.getDefault()) }
            FileSortOrder.NAME_DESC -> compareBy<SafFileEntry> { !it.isDirectory }.thenByDescending { it.name.lowercase(Locale.getDefault()) }
            FileSortOrder.SIZE_DESC -> compareBy<SafFileEntry> { !it.isDirectory }.thenByDescending { it.sizeBytes }
            FileSortOrder.SIZE_ASC -> compareBy<SafFileEntry> { !it.isDirectory }.thenBy { it.sizeBytes }
            FileSortOrder.DATE_DESC -> compareBy<SafFileEntry> { !it.isDirectory }.thenByDescending { it.lastModified }
            FileSortOrder.DATE_ASC -> compareBy<SafFileEntry> { !it.isDirectory }.thenBy { it.lastModified }
        }
        return entries.sortedWith(comparator)
    }

    suspend fun searchRecursive(
        context: Context,
        treeUri: Uri,
        query: String,
        maxResults: Int = 200
    ): List<SafFileEntry> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) return@withContext emptyList()
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val matches = mutableListOf<SafFileEntry>()

        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 8 || matches.size >= maxResults) return
            for (child in dir.listFiles()) {
                if (matches.size >= maxResults) break
                val name = child.name ?: continue
                if (name.lowercase(Locale.getDefault()).contains(q)) {
                    matches.add(
                        SafFileEntry(
                            uri = child.uri,
                            name = name,
                            isDirectory = child.isDirectory,
                            sizeBytes = if (child.isDirectory) 0L else child.length(),
                            lastModified = child.lastModified(),
                            mimeType = child.type ?: "application/octet-stream"
                        )
                    )
                }
                if (child.isDirectory) walk(child, depth + 1)
            }
        }
        walk(root, 0)
        matches
    }

    suspend fun compressFilesToZip(
        context: Context,
        fileUris: List<Uri>,
        outputZipUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        if (fileUris.isEmpty()) throw IllegalArgumentException("Select at least one file to compress.")
        val usedNames = mutableSetOf<String>()
        var count = 0
        context.contentResolver.openOutputStream(outputZipUri)?.use { rawOut ->
            ZipOutputStream(rawOut).use { zipOut ->
                val buffer = ByteArray(8192)
                for (uri in fileUris) {
                    var entryName = StorageUtils.getFileName(context, uri)
                    if (!usedNames.add(entryName)) {
                        entryName = "${count}_$entryName"
                        usedNames.add(entryName)
                    }
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        zipOut.putNextEntry(ZipEntry(entryName))
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            zipOut.write(buffer, 0, read)
                        }
                        zipOut.closeEntry()
                        count++
                    }
                }
            }
        } ?: throw IllegalStateException("Cannot write ZIP archive.")
        count
    }

    suspend fun extractZipToDirectory(
        context: Context,
        zipUri: Uri,
        destTreeUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        val destRoot = DocumentFile.fromTreeUri(context, destTreeUri)
            ?: throw IllegalStateException("Invalid destination folder.")
        var extractedCount = 0
        val buffer = ByteArray(8192)

        context.contentResolver.openInputStream(zipUri)?.use { rawIn ->
            ZipInputStream(rawIn).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                while (entry != null) {
                    val rawPath = entry.name.replace('\\', '/')
                    // Prevent Zip Slip path traversal
                    if (rawPath.contains("..") || rawPath.startsWith("/")) {
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                        continue
                    }
                    val segments = rawPath.split("/").filter { it.isNotBlank() }
                    if (segments.isEmpty()) {
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                        continue
                    }

                    var currentDir = destRoot
                    val dirSegments = if (entry.isDirectory) segments else segments.dropLast(1)
                    for (folderName in dirSegments) {
                        currentDir = currentDir.findFile(folderName)?.takeIf { it.isDirectory }
                            ?: currentDir.createDirectory(folderName)
                            ?: throw IllegalStateException("Failed to create folder: $folderName")
                    }

                    if (!entry.isDirectory) {
                        val fileName = segments.last()
                        currentDir.findFile(fileName)?.delete()
                        val outFile = currentDir.createFile("application/octet-stream", fileName)
                            ?: throw IllegalStateException("Failed to create file: $fileName")
                        context.contentResolver.openOutputStream(outFile.uri)?.use { out ->
                            var read: Int
                            while (zipIn.read(buffer).also { read = it } != -1) {
                                out.write(buffer, 0, read)
                            }
                        }
                        extractedCount++
                    }
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                }
            }
        } ?: throw IllegalStateException("Cannot read selected ZIP file.")
        extractedCount
    }

    suspend fun computeFileHashes(context: Context, uri: Uri): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val md5 = MessageDigest.getInstance("MD5")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            context.contentResolver.openInputStream(uri)?.use { input ->
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    md5.update(buffer, 0, read)
                    sha256.update(buffer, 0, read)
                }
            } ?: throw IllegalStateException("Cannot read file stream.")

            fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
            md5.digest().toHex() to sha256.digest().toHex()
        }

    suspend fun inspectProperties(context: Context, uri: Uri): FilePropertiesInfo =
        withContext(Dispatchers.IO) {
            val doc = DocumentFile.fromSingleUri(context, uri)
            val name = doc?.name ?: StorageUtils.getFileName(context, uri)
            val size = doc?.length()?.takeIf { it >= 0 } ?: StorageUtils.getFileSize(context, uri)
            val mime = doc?.type ?: context.contentResolver.getType(uri) ?: "application/octet-stream"
            val modified = doc?.lastModified() ?: 0L
            val (md5, sha256) = computeFileHashes(context, uri)
            FilePropertiesInfo(
                name = name,
                mimeType = mime,
                sizeBytes = size,
                formattedSize = StorageUtils.formatFileSize(size),
                lastModified = modified,
                md5 = md5,
                sha256 = sha256,
                uriString = uri.toString()
            )
        }

    suspend fun findDuplicates(context: Context, treeUri: Uri): Map<String, List<SafFileEntry>> =
        withContext(Dispatchers.IO) {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyMap()
            val allFiles = mutableListOf<SafFileEntry>()

            fun walk(dir: DocumentFile, depth: Int) {
                if (depth > 6) return
                for (child in dir.listFiles()) {
                    if (child.isDirectory) {
                        walk(child, depth + 1)
                    } else {
                        val size = child.length()
                        if (size > 0L) {
                            allFiles.add(
                                SafFileEntry(
                                    uri = child.uri,
                                    name = child.name ?: "Unnamed",
                                    isDirectory = false,
                                    sizeBytes = size,
                                    lastModified = child.lastModified(),
                                    mimeType = child.type ?: "application/octet-stream"
                                )
                            )
                        }
                    }
                }
            }
            walk(root, 0)

            // Group by size first so we only hash potential matches
            val sameSizeGroups = allFiles.groupBy { it.sizeBytes }.filter { it.value.size > 1 }
            val duplicates = mutableMapOf<String, MutableList<SafFileEntry>>()
            for ((_, candidates) in sameSizeGroups) {
                for (file in candidates) {
                    val (_, sha256) = runCatching { computeFileHashes(context, file.uri) }.getOrNull() ?: continue
                    duplicates.getOrPut(sha256) { mutableListOf() }.add(file)
                }
            }
            duplicates.filter { it.value.size > 1 }
        }

    suspend fun analyzeStorage(context: Context, treeUri: Uri): StorageBreakdown =
        withContext(Dispatchers.IO) {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalStateException("Cannot access folder.")
            var filesCount = 0
            var foldersCount = 0
            var totalBytes = 0L
            val categories = linkedMapOf(
                "Images" to 0L,
                "Videos" to 0L,
                "Audio" to 0L,
                "Documents" to 0L,
                "Archives" to 0L,
                "Other" to 0L
            )
            val allFiles = mutableListOf<SafFileEntry>()

            fun walk(dir: DocumentFile, depth: Int) {
                if (depth > 8) return
                for (child in dir.listFiles()) {
                    if (child.isDirectory) {
                        foldersCount++
                        walk(child, depth + 1)
                    } else {
                        filesCount++
                        val size = child.length().coerceAtLeast(0L)
                        totalBytes += size
                        val name = child.name.orEmpty().lowercase(Locale.US)
                        val mime = child.type.orEmpty().lowercase(Locale.US)
                        val bucket = when {
                            mime.startsWith("image/") || name.endsWith(".jpg") || name.endsWith(".png") || name.endsWith(".webp") -> "Images"
                            mime.startsWith("video/") || name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm") -> "Videos"
                            mime.startsWith("audio/") || name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".m4a") -> "Audio"
                            mime.contains("pdf") || mime.startsWith("text/") || name.endsWith(".pdf") || name.endsWith(".doc") || name.endsWith(".docx") || name.endsWith(".txt") -> "Documents"
                            name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") -> "Archives"
                            else -> "Other"
                        }
                        categories[bucket] = (categories[bucket] ?: 0L) + size
                        allFiles.add(
                            SafFileEntry(
                                uri = child.uri,
                                name = child.name ?: "Unnamed",
                                isDirectory = false,
                                sizeBytes = size,
                                lastModified = child.lastModified(),
                                mimeType = mime
                            )
                        )
                    }
                }
            }
            walk(root, 0)
            StorageBreakdown(
                totalFiles = filesCount,
                totalFolders = foldersCount,
                totalBytes = totalBytes,
                categorySizes = categories,
                largestFiles = allFiles.sortedByDescending { it.sizeBytes }.take(10)
            )
        }
}
