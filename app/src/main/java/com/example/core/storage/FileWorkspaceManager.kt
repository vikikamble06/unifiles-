package com.example.core.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.core.common.ArchiveEntryInfo
import com.example.core.common.DuplicateGroup
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.StorageStats
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class FileWorkspaceManager(private val context: Context) {

    val rootDir: File
        get() = File(context.filesDir, "UniFilesWorkspace").apply {
            if (!exists()) mkdirs()
            DEFAULT_FOLDERS.forEach { folder ->
                val sub = File(this, folder)
                if (!sub.exists()) sub.mkdirs()
            }
        }

    val trashDir: File
        get() = File(context.filesDir, "UniFilesTrash").apply {
            if (!exists()) mkdirs()
        }

    fun folderFile(relativePath: String): File {
        if (relativePath.isBlank()) return rootDir
        if (relativePath.startsWith("/")) {
            val external = File(relativePath)
            if (external.exists() && external.isDirectory) return external
        }
        val candidate = File(rootDir, relativePath)
        val canonicalRoot = rootDir.canonicalPath
        val canonicalTarget = candidate.canonicalPath
        require(canonicalTarget == canonicalRoot || canonicalTarget.startsWith(canonicalRoot + File.separator)) {
            "Invalid folder path."
        }
        if (!candidate.exists()) candidate.mkdirs()
        return candidate
    }

    fun resolveLocalFile(uriString: String): File? {
        val parsed = Uri.parse(uriString)
        return when {
            parsed.scheme == "file" -> parsed.path?.let { File(it) }?.takeIf { it.exists() }
            uriString.startsWith("/") -> File(uriString).takeIf { it.exists() }
            else -> null
        }
    }

    fun readBytes(uriString: String): Result<ByteArray> = runCatching {
        val local = resolveLocalFile(uriString)
        if (local != null) {
            return@runCatching local.readBytes()
        }
        val uri = Uri.parse(uriString)
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to open file stream for this URI.")
    }

    fun readTextPreview(uriString: String, maxChars: Int = 60_000): Result<String> = runCatching {
        val local = resolveLocalFile(uriString)
        val stream: InputStream? = if (local != null) FileInputStream(local) else context.contentResolver.openInputStream(Uri.parse(uriString))
        stream?.use { input ->
            val reader = input.bufferedReader(Charsets.UTF_8)
            val buffer = CharArray(4096)
            val sb = StringBuilder()
            while (sb.length < maxChars) {
                val read = reader.read(buffer, 0, minOf(buffer.size, maxChars - sb.length))
                if (read <= 0) break
                sb.append(buffer, 0, read)
            }
            sb.toString()
        } ?: error("Cannot read content stream.")
    }

    fun listLocalDirectory(dir: File, favoriteUris: Set<String> = emptySet()): List<FileItem> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val children = dir.listFiles() ?: return emptyList()
        return children.map { file ->
            val ext = if (file.isDirectory) "" else Formatters.extensionOf(file.name)
            val mime = if (file.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else Formatters.mimeTypeFor(file.name)
            val category = if (file.isDirectory) FileCategory.ALL else Formatters.categoryFor(ext, mime)
            val uriStr = Uri.fromFile(file).toString()
            val relPath = relativeDisplayPath(file)
            FileItem(
                uriString = uriStr,
                name = file.name,
                pathDisplay = relPath,
                isDirectory = file.isDirectory,
                sizeBytes = if (file.isDirectory) 0L else file.length(),
                modifiedAt = file.lastModified(),
                mimeType = mime,
                extension = ext,
                category = category,
                isFavorite = uriStr in favoriteUris,
                isExternalSaf = false,
                childCount = if (file.isDirectory) file.listFiles()?.size ?: 0 else 0,
                absolutePath = file.absolutePath
            )
        }
    }

    fun listAllWorkspaceFiles(favoriteUris: Set<String> = emptySet()): List<FileItem> {
        val result = mutableListOf<FileItem>()
        rootDir.walkTopDown().forEach { file ->
            if (file.isFile) {
                val ext = Formatters.extensionOf(file.name)
                val mime = Formatters.mimeTypeFor(file.name)
                val uriStr = Uri.fromFile(file).toString()
                result += FileItem(
                    uriString = uriStr,
                    name = file.name,
                    pathDisplay = relativeDisplayPath(file),
                    isDirectory = false,
                    sizeBytes = file.length(),
                    modifiedAt = file.lastModified(),
                    mimeType = mime,
                    extension = ext,
                    category = Formatters.categoryFor(ext, mime),
                    isFavorite = uriStr in favoriteUris,
                    isExternalSaf = false,
                    absolutePath = file.absolutePath
                )
            }
        }
        return result
    }

    fun listSafTreeChildren(treeUriString: String, documentId: String? = null, favoriteUris: Set<String> = emptySet()): Result<List<FileItem>> = runCatching {
        val treeUri = Uri.parse(treeUriString)
        val targetDocId = documentId ?: DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val items = mutableListOf<FileItem>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val childId = cursor.getString(idIdx) ?: continue
                val name = cursor.getString(nameIdx) ?: "Unnamed"
                val mime = cursor.getString(mimeIdx) ?: "application/octet-stream"
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                val ext = if (isDir) "" else Formatters.extensionOf(name)
                items += FileItem(
                    uriString = docUri,
                    name = name,
                    pathDisplay = "Device / $name",
                    isDirectory = isDir,
                    sizeBytes = size,
                    modifiedAt = mod,
                    mimeType = mime,
                    extension = ext,
                    category = if (isDir) FileCategory.ALL else Formatters.categoryFor(ext, mime),
                    isFavorite = docUri in favoriteUris,
                    isExternalSaf = true
                )
            }
        }
        items
    }

    fun getFileItemFromUri(uriString: String, favoriteUris: Set<String> = emptySet()): FileItem? {
        val local = resolveLocalFile(uriString)
        if (local != null) {
            val ext = if (local.isDirectory) "" else Formatters.extensionOf(local.name)
            val mime = if (local.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else Formatters.mimeTypeFor(local.name)
            return FileItem(
                uriString = Uri.fromFile(local).toString(),
                name = local.name,
                pathDisplay = relativeDisplayPath(local),
                isDirectory = local.isDirectory,
                sizeBytes = if (local.isDirectory) 0L else local.length(),
                modifiedAt = local.lastModified(),
                mimeType = mime,
                extension = ext,
                category = if (local.isDirectory) FileCategory.ALL else Formatters.categoryFor(ext, mime),
                isFavorite = uriString in favoriteUris,
                isExternalSaf = false,
                absolutePath = local.absolutePath
            )
        }
        return runCatching {
            val uri = Uri.parse(uriString)
            var displayName = uri.lastPathSegment ?: "Document"
            var size = 0L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) displayName = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
            val mime = context.contentResolver.getType(uri) ?: Formatters.mimeTypeFor(displayName)
            val ext = Formatters.extensionOf(displayName)
            FileItem(
                uriString = uriString,
                name = displayName,
                pathDisplay = "External / $displayName",
                isDirectory = false,
                sizeBytes = size,
                modifiedAt = System.currentTimeMillis(),
                mimeType = mime,
                extension = ext,
                category = Formatters.categoryFor(ext, mime),
                isFavorite = uriString in favoriteUris,
                isExternalSaf = true
            )
        }.getOrNull()
    }

    fun importUriIntoWorkspace(sourceUri: Uri, targetFolder: String = "Downloads"): Result<File> = runCatching {
        val dir = folderFile(targetFolder)
        var displayName = "imported_${System.currentTimeMillis()}"
        context.contentResolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (ni >= 0 && !c.isNull(ni)) displayName = Formatters.sanitizeFileName(c.getString(ni))
            }
        }
        val dest = uniqueFile(dir, displayName)
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: error("Failed to read selected file.")
        dest
    }

    fun createFolder(parentDir: File, folderName: String): Result<File> = runCatching {
        val clean = Formatters.sanitizeFileName(folderName)
        val dir = File(parentDir, clean)
        require(!dir.exists()) { "A folder named \"$clean\" already exists." }
        check(dir.mkdirs()) { "Unable to create folder." }
        dir
    }

    fun createUniqueFile(folderName: String, fileName: String): File {
        return uniqueFile(folderFile(folderName), Formatters.sanitizeFileName(fileName))
    }

    fun renameFile(uriString: String, newName: String): Result<File> = runCatching {
        val file = resolveLocalFile(uriString) ?: error("Only local workspace files can be renamed directly.")
        val clean = Formatters.sanitizeFileName(newName)
        val target = File(file.parentFile ?: rootDir, clean)
        require(!target.exists()) { "A file or folder named \"$clean\" already exists." }
        check(file.renameTo(target)) { "Failed to rename item." }
        target
    }

    fun deleteFile(uriString: String): Result<Unit> = runCatching {
        val file = resolveLocalFile(uriString)
        if (file != null) {
            val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
            check(ok) { "Unable to delete item." }
        } else {
            val deleted = DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uriString))
            check(deleted) { "External provider declined deletion." }
        }
    }

    fun copyFileToFolder(uriString: String, destFolder: File): Result<File> = runCatching {
        val source = resolveLocalFile(uriString) ?: error("Source file not accessible locally.")
        require(destFolder.isDirectory) { "Destination is not a valid folder." }
        val target = uniqueFile(destFolder, source.name)
        if (source.isDirectory) {
            source.copyRecursively(target, overwrite = false)
        } else {
            source.copyTo(target, overwrite = false)
        }
        target
    }

    fun moveFileToFolder(uriString: String, destFolder: File): Result<File> = runCatching {
        val source = resolveLocalFile(uriString) ?: error("Source file not accessible locally.")
        require(destFolder.isDirectory) { "Destination is not a valid folder." }
        val target = uniqueFile(destFolder, source.name)
        val renamed = source.renameTo(target)
        if (!renamed) {
            if (source.isDirectory) {
                source.copyRecursively(target, overwrite = false)
                source.deleteRecursively()
            } else {
                source.copyTo(target, overwrite = false)
                source.delete()
            }
        }
        target
    }

    fun compressToZip(uriStrings: List<String>, destFolder: File, archiveName: String): Result<File> = runCatching {
        require(uriStrings.isNotEmpty()) { "Select at least one file to compress." }
        val cleanName = Formatters.sanitizeFileName(archiveName).let {
            if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
        }
        val output = uniqueFile(destFolder, cleanName)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(output))).use { zos ->
            uriStrings.forEach { uriStr ->
                val local = resolveLocalFile(uriStr)
                if (local != null) {
                    if (local.isDirectory) {
                        addFolderToZip(local, local.name, zos)
                    } else {
                        addFileToZip(local, local.name, zos)
                    }
                } else {
                    val item = getFileItemFromUri(uriStr)
                    val bytes = readBytes(uriStr).getOrNull()
                    if (item != null && bytes != null) {
                        zos.putNextEntry(ZipEntry(Formatters.sanitizeFileName(item.name)))
                        zos.write(bytes)
                        zos.closeEntry()
                    }
                }
            }
        }
        output
    }

    private fun addFileToZip(file: File, entryName: String, zos: ZipOutputStream) {
        BufferedInputStream(FileInputStream(file)).use { bis ->
            zos.putNextEntry(ZipEntry(entryName))
            bis.copyTo(zos)
            zos.closeEntry()
        }
    }

    private fun addFolderToZip(dir: File, prefix: String, zos: ZipOutputStream) {
        val children = dir.listFiles().orEmpty()
        if (children.isEmpty()) {
            zos.putNextEntry(ZipEntry("$prefix/"))
            zos.closeEntry()
            return
        }
        children.forEach { child ->
            val path = "$prefix/${child.name}"
            if (child.isDirectory) addFolderToZip(child, path, zos) else addFileToZip(child, path, zos)
        }
    }

    fun inspectZip(uriString: String): Result<List<ArchiveEntryInfo>> = runCatching {
        val bytes = readBytes(uriString).getOrThrow()
        val entries = mutableListOf<ArchiveEntryInfo>()
        ZipInputStream(bytes.inputStream()).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null && count < 500) {
                entries += ArchiveEntryInfo(
                    name = entry.name,
                    sizeBytes = entry.size.coerceAtLeast(0L),
                    isDirectory = entry.isDirectory
                )
                zis.closeEntry()
                entry = zis.nextEntry
                count++
            }
        }
        entries
    }

    /**
     * Safely extracts a ZIP archive protecting strictly against ZIP Slip (path traversal).
     */
    fun extractZip(uriString: String, targetParent: File = folderFile("Archives")): Result<File> = runCatching {
        val info = getFileItemFromUri(uriString)
        val baseName = (info?.name ?: "Extracted").substringBeforeLast('.').ifBlank { "Extracted" }
        val extractDir = uniqueFile(targetParent, Formatters.sanitizeFileName(baseName)).apply { mkdirs() }
        val canonicalBase = extractDir.canonicalPath + File.separator

        val bytes = readBytes(uriString).getOrThrow()
        ZipInputStream(bytes.inputStream()).use { zis ->
            var entry = zis.nextEntry
            var totalExtracted = 0L
            while (entry != null) {
                val outFile = File(extractDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalBase) && canonicalOut != extractDir.canonicalPath) {
                    throw SecurityException("Blocked unsafe archive path: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        val buffer = ByteArray(8192)
                        var len: Int
                        while (zis.read(buffer).also { len = it } > 0) {
                            totalExtracted += len
                            if (totalExtracted > MAX_EXTRACT_BYTES) {
                                throw SecurityException("Archive exceeds safe extraction limit (200 MB).")
                            }
                            fos.write(buffer, 0, len)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        extractDir
    }

    fun computeStorageStats(favoriteUris: Set<String> = emptySet()): StorageStats {
        val statFs = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val deviceTotal = statFs?.totalBytes ?: 0L
        val deviceAvail = statFs?.availableBytes ?: 0L
        val deviceUsed = (deviceTotal - deviceAvail).coerceAtLeast(0L)

        val files = listAllWorkspaceFiles(favoriteUris)
        val categoryBytes = mutableMapOf<FileCategory, Long>()
        val categoryCounts = mutableMapOf<FileCategory, Int>()
        var workspaceTotal = 0L
        files.forEach { item ->
            workspaceTotal += item.sizeBytes
            categoryBytes[item.category] = (categoryBytes[item.category] ?: 0L) + item.sizeBytes
            categoryCounts[item.category] = (categoryCounts[item.category] ?: 0) + 1
        }
        return StorageStats(
            deviceTotalBytes = deviceTotal,
            deviceUsedBytes = deviceUsed,
            deviceAvailableBytes = deviceAvail,
            workspaceTotalBytes = workspaceTotal,
            categoryBytes = categoryBytes,
            categoryCounts = categoryCounts,
            totalFileCount = files.size
        )
    }

    fun moveToTrash(uriString: String): Result<File> = runCatching {
        val file = resolveLocalFile(uriString) ?: error("Only local files can be moved to Trash.")
        val target = uniqueFile(trashDir, file.name)
        val moved = file.renameTo(target)
        if (!moved) {
            if (file.isDirectory) {
                file.copyRecursively(target, overwrite = false)
                file.deleteRecursively()
            } else {
                file.copyTo(target, overwrite = false)
                file.delete()
            }
        }
        target
    }

    fun restoreFromTrash(trashedPath: String, originalPath: String): Result<File> = runCatching {
        val trashed = File(trashedPath)
        require(trashed.exists()) { "Trash item no longer exists." }
        val orig = File(originalPath)
        val parent = orig.parentFile?.apply { mkdirs() } ?: rootDir
        val target = uniqueFile(parent, orig.name)
        val moved = trashed.renameTo(target)
        if (!moved) {
            if (trashed.isDirectory) {
                trashed.copyRecursively(target, overwrite = false)
                trashed.deleteRecursively()
            } else {
                trashed.copyTo(target, overwrite = false)
                trashed.delete()
            }
        }
        target
    }

    fun findDuplicates(favoriteUris: Set<String> = emptySet(), extraFiles: List<FileItem> = emptyList()): List<DuplicateGroup> {
        val combined = (listAllWorkspaceFiles(favoriteUris) + extraFiles).distinctBy { it.uriString }
        val bySize = combined
            .filter { !it.isDirectory && it.sizeBytes > 0L && it.sizeBytes < 100L * 1024L * 1024L }
            .groupBy { it.sizeBytes }
            .filter { it.value.size > 1 }

        val byHash = mutableMapOf<String, MutableList<FileItem>>()
        bySize.values.flatten().take(200).forEach { item ->
            val hash = sha256Of(item.uriString) ?: return@forEach
            byHash.getOrPut(hash) { mutableListOf() }.add(item)
        }
        return byHash.entries
            .filter { it.value.size > 1 }
            .map { (hash, list) ->
                DuplicateGroup(
                    hashPrefix = hash.take(10),
                    fullHash = hash,
                    sizeBytes = list.first().sizeBytes,
                    files = list.sortedBy { it.modifiedAt }
                )
            }
            .sortedByDescending { it.wastedBytes }
    }

    fun findLargeFiles(
        minBytes: Long = 1024L * 1024L,
        favoriteUris: Set<String> = emptySet(),
        extraFiles: List<FileItem> = emptyList()
    ): List<FileItem> {
        return (listAllWorkspaceFiles(favoriteUris) + extraFiles)
            .distinctBy { it.uriString }
            .sortedByDescending { it.sizeBytes }
            .let { all ->
                val filtered = all.filter { it.sizeBytes >= minBytes }
                filtered.ifEmpty { all.take(25) }
            }
    }

    private fun sha256Of(uriString: String): String? = runCatching {
        val file = resolveLocalFile(uriString) ?: return@runCatching null
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(8192)
            var read: Int
            while (fis.read(buffer).also { read = it } > 0) {
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    fun relativeDisplayPath(file: File): String {
        val rootPath = rootDir.canonicalPath
        val filePath = file.canonicalPath
        return when {
            filePath == rootPath -> "UniFiles"
            filePath.startsWith(rootPath + File.separator) -> "UniFiles / " + filePath.removePrefix(rootPath + File.separator).replace(File.separator, " / ")
            else -> file.path
        }
    }

    fun uniqueFile(parent: File, desiredName: String): File {
        var candidate = File(parent, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parent, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    companion object {
        val DEFAULT_FOLDERS = listOf("Documents", "Spreadsheets", "Presentations", "PDFs", "Scans", "Downloads", "Archives")
        private const val MAX_EXTRACT_BYTES = 200L * 1024L * 1024L
    }
}
