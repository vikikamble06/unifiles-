package com.example.core.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import java.io.File

class DeviceStorageScanner(private val context: Context) {

    @Volatile
    private var cachedFiles: List<FileItem>? = null

    @Volatile
    private var lastScanTimeMs: Long = 0L

    fun invalidateCache() {
        cachedFiles = null
        lastScanTimeMs = 0L
    }

    fun scanDeviceStorage(
        favoriteUris: Set<String> = emptySet(),
        forceRefresh: Boolean = false
    ): List<FileItem> {
        val now = System.currentTimeMillis()
        val cached = cachedFiles
        if (!forceRefresh && cached != null && (now - lastScanTimeMs) < CACHE_TTL_MS) {
            return if (favoriteUris.isEmpty()) cached else cached.map { it.copy(isFavorite = it.uriString in favoriteUris) }
        }

        val hasFullAccess = StoragePermissionHandler.isStoragePermissionGranted(context)
        val hasMediaAccess = StoragePermissionHandler.hasPartialMediaAccess(context)

        if (!hasFullAccess && !hasMediaAccess) {
            return emptyList()
        }

        val results = mutableListOf<FileItem>()
        if (hasFullAccess) {
            val root = Environment.getExternalStorageDirectory()
            val rootPath = runCatching { root?.canonicalPath }.getOrNull().orEmpty()
            if (root != null && root.exists() && root.canRead()) {
                scanDirectoryRecursive(root, rootPath, results, favoriteUris, maxDepth = 8, maxItems = MAX_SCAN_ITEMS)
            }
            if (results.isEmpty()) {
                results.addAll(scanMediaStore(favoriteUris))
            }
        } else {
            // Graceful scoped-storage fallback: discover media files via MediaStore
            results.addAll(scanMediaStore(favoriteUris))
        }

        val deduped = results.distinctBy { it.uriString }
        cachedFiles = deduped
        lastScanTimeMs = now
        return deduped
    }

    fun listRootFolders(favoriteUris: Set<String> = emptySet()): List<FileItem> {
        if (!StoragePermissionHandler.isStoragePermissionGranted(context)) return emptyList()
        val root = Environment.getExternalStorageDirectory() ?: return emptyList()
        if (!root.exists() || !root.canRead()) return emptyList()
        val rootPath = runCatching { root.canonicalPath }.getOrNull().orEmpty()
        return root.listFiles()
            ?.filter { !it.name.startsWith(".") && it.canRead() }
            ?.map { file -> fileToItem(file, rootPath, favoriteUris) }
            .orEmpty()
    }

    private fun scanDirectoryRecursive(
        dir: File,
        rootPath: String,
        results: MutableList<FileItem>,
        favoriteUris: Set<String>,
        maxDepth: Int,
        maxItems: Int,
        currentDepth: Int = 0
    ) {
        if (currentDepth > maxDepth || results.size >= maxItems || !dir.isDirectory || !dir.canRead()) return
        val dirName = dir.name
        // Skip OS-restricted / hidden / thumbnail caches
        if (currentDepth > 0 && dirName.startsWith(".")) return
        if (currentDepth == 2 && dir.parentFile?.name.equals("Android", ignoreCase = true) &&
            (dirName.equals("data", ignoreCase = true) || dirName.equals("obb", ignoreCase = true))
        ) {
            return
        }
        if (dirName.equals(".thumbnails", ignoreCase = true) || dirName.equals("UniFilesTrash", ignoreCase = true)) return

        val children = dir.listFiles() ?: return
        for (file in children) {
            if (results.size >= maxItems) break
            val fileName = file.name
            if (fileName.startsWith(".")) continue
            if (file.isDirectory) {
                if (currentDepth < maxDepth) {
                    scanDirectoryRecursive(file, rootPath, results, favoriteUris, maxDepth, maxItems, currentDepth + 1)
                }
            } else if (file.isFile) {
                results.add(fileToItem(file, rootPath, favoriteUris))
            }
        }
    }

    private fun fileToItem(file: File, rootPath: String, favoriteUris: Set<String>): FileItem {
        val isDir = file.isDirectory
        val fileName = file.name
        val ext = if (isDir) "" else Formatters.extensionOf(fileName)
        val mime = if (isDir) "vnd.android.document/directory" else Formatters.mimeTypeFor(fileName)
        val cat = if (isDir) FileCategory.ALL else Formatters.categoryFor(ext, mime)
        val uriStr = Uri.fromFile(file).toString()
        val displayPath = fastRelativePath(file.path, rootPath)
        return FileItem(
            uriString = uriStr,
            name = fileName,
            pathDisplay = displayPath,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            modifiedAt = file.lastModified(),
            mimeType = mime,
            extension = ext,
            category = cat,
            isFavorite = uriStr in favoriteUris,
            isExternalSaf = false,
            childCount = if (isDir) runCatching { file.list()?.size ?: 0 }.getOrDefault(0) else 0,
            absolutePath = file.absolutePath
        )
    }

    fun scanMediaStore(favoriteUris: Set<String> = emptySet()): List<FileItem> {
        val results = mutableListOf<FileItem>()
        val rootPath = runCatching { Environment.getExternalStorageDirectory()?.canonicalPath }.getOrNull().orEmpty()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MIME_TYPE
        )

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val nameIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val dateIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)

                var count = 0
                while (cursor.moveToNext() && count < MAX_SCAN_ITEMS) {
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    if (path.isNullOrBlank()) continue
                    val file = File(path)
                    if (!file.exists() || file.isDirectory) continue

                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: file.name
                    if (name.startsWith(".")) continue
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else file.length()
                    val mod = (if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L) * 1000L
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: Formatters.mimeTypeFor(name)
                    val ext = Formatters.extensionOf(name)
                    val cat = Formatters.categoryFor(ext, mime)
                    val uriStr = Uri.fromFile(file).toString()

                    results.add(
                        FileItem(
                            uriString = uriStr,
                            name = name,
                            pathDisplay = fastRelativePath(file.path, rootPath),
                            isDirectory = false,
                            sizeBytes = if (size > 0L) size else file.length(),
                            modifiedAt = if (mod > 0L) mod else file.lastModified(),
                            mimeType = mime,
                            extension = ext,
                            category = cat,
                            isFavorite = uriStr in favoriteUris,
                            isExternalSaf = false,
                            absolutePath = file.absolutePath
                        )
                    )
                    count++
                }
            }
        }
        return results
    }

    private fun fastRelativePath(filePath: String, rootPath: String): String {
        return when {
            rootPath.isNotBlank() && filePath.startsWith(rootPath) -> {
                "Storage" + filePath.removePrefix(rootPath).replace(File.separator, " / ")
            }
            else -> filePath
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 12_000L
        private const val MAX_SCAN_ITEMS = 12_000
    }
}
