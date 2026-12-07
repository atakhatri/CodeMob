package com.example.data.workspace

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class WorkspaceNode(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val depth: Int,
    val sizeBytes: Long = 0L,
    val extension: String = ""
)

/**
 * Direct device storage workspace manager (no hidden internal sandbox workspace).
 * Users work directly with:
 * - Real device folders opened via Android Storage Access Framework (OpenDocumentTree)
 * - Real device files opened or newly created via SAF (OpenDocument / CreateDocument)
 * - Cloned GitHub repositories saved persistently under device Download/CodeMob/<repo>/
 */
class WorkspaceFileManager(private val context: Context) {

    private var mountedTreeUri: Uri? = null
    private var mountedTreeName: String = ""
    private var mountedLocalDir: File? = null
    private var mountedLocalRepoName: String? = null

    private val safDocIdCache = mutableMapOf<String, String>()
    private val externalFileUris = linkedMapOf<String, Uri>()

    val hasMountedDirectory: Boolean get() = mountedTreeUri != null || mountedLocalDir != null
    val isDeviceFolderMounted: Boolean get() = hasMountedDirectory
    val isDownloadsCloneMounted: Boolean get() = mountedLocalDir != null

    val workspaceDisplayName: String
        get() = when {
            mountedTreeUri != null -> mountedTreeName.ifBlank { "Device Folder" }
            mountedLocalRepoName != null -> mountedLocalRepoName!!
            else -> "Device"
        }

    val workspaceKey: String
        get() = when {
            mountedTreeUri != null -> mountedTreeUri.toString()
            mountedLocalDir != null -> "local:${mountedLocalDir!!.absolutePath}"
            else -> ""
        }

    val persistedWorkspaceUri: String
        get() = when {
            mountedTreeUri != null -> mountedTreeUri.toString()
            mountedLocalDir != null -> "local:${mountedLocalDir!!.absolutePath}"
            else -> ""
        }

    /**
     * Mounts a dedicated persistent folder under the device's Downloads storage for a cloned repository
     * and mirrors written files into public Download/CodeMob/<repoName>/ via zero-permission MediaStore.Downloads.
     */
    suspend fun mountClonedRepoInDownloads(repoName: String): String = withContext(Dispatchers.IO) {
        val safeRepo = repoName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "repo" }
        val baseDownloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val targetDir = File(File(baseDownloads, "CodeMob"), safeRepo).apply { mkdirs() }
        mountedTreeUri = null
        mountedTreeName = safeRepo
        mountedLocalDir = targetDir
        mountedLocalRepoName = safeRepo
        safDocIdCache.clear()
        "Download/CodeMob/$safeRepo"
    }

    suspend fun restorePersistedDeviceFolder(uriString: String, savedName: String): Boolean = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) return@withContext false
        if (uriString.startsWith("local:")) {
            val dir = File(uriString.removePrefix("local:"))
            if (dir.exists() && dir.isDirectory) {
                mountedTreeUri = null
                mountedLocalDir = dir
                mountedLocalRepoName = savedName.ifBlank { dir.name }
                mountedTreeName = mountedLocalRepoName!!
                safDocIdCache.clear()
                return@withContext true
            }
            return@withContext false
        }
        try {
            val uri = Uri.parse(uriString)
            val perms = context.contentResolver.persistedUriPermissions
            val hasPerm = perms.any { it.uri == uri && it.isReadPermission }
            if (!hasPerm) return@withContext false
            val rootDocId = DocumentsContract.getTreeDocumentId(uri)
            val testUri = DocumentsContract.buildDocumentUriUsingTree(uri, rootDocId)
            val name = queryDisplayName(testUri).ifBlank { savedName.ifBlank { "Device Folder" } }
            mountedLocalDir = null
            mountedLocalRepoName = null
            mountedTreeUri = uri
            mountedTreeName = name
            safDocIdCache.clear()
            safDocIdCache[""] = rootDocId
            true
        } catch (_: Exception) {
            mountedTreeUri = null
            false
        }
    }

    suspend fun mountDeviceFolder(treeUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: SecurityException) {
                // Transient permission still valid for active session
            }
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val name = queryDisplayName(rootDocUri).ifBlank {
                rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Device Folder" }
            }
            mountedLocalDir = null
            mountedLocalRepoName = null
            mountedTreeUri = treeUri
            mountedTreeName = name
            safDocIdCache.clear()
            safDocIdCache[""] = rootDocId
            name
        }
    }

    fun closeMountedFolder() {
        mountedTreeUri = null
        mountedTreeName = ""
        mountedLocalDir = null
        mountedLocalRepoName = null
        safDocIdCache.clear()
    }

    suspend fun registerExternalFile(fileUri: Uri, initialContent: String? = null): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(fileUri, flags)
            } catch (_: SecurityException) {
                // Transient permission still valid
            }
            val name = queryDisplayName(fileUri).ifBlank { "untitled.txt" }
            val key = "@device/$name"
            externalFileUris[key] = fileUri
            if (initialContent != null) {
                context.contentResolver.openOutputStream(fileUri, "wt")?.bufferedWriter()?.use { it.write(initialContent) }
            }
            key
        }
    }

    fun isExternalSingleFile(relativePath: String): Boolean = externalFileUris.containsKey(relativePath)

    private fun queryDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) ?: "" else ""
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    // ---------------------------------------------------------
    // Public Downloads Mirror (Zero-permission MediaStore.Downloads on API 29+)
    // ---------------------------------------------------------
    private fun mirrorToPublicDownloads(repoName: String, relativePath: String, content: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cleanRel = relativePath.trim().trimStart('/')
        if (cleanRel.isEmpty()) return
        val subDir = cleanRel.substringBeforeLast('/', "")
        val fileName = cleanRel.substringAfterLast('/')
        val relMediaPath = buildString {
            append(Environment.DIRECTORY_DOWNLOADS)
            append("/CodeMob/")
            append(repoName)
            if (subDir.isNotEmpty()) {
                append("/")
                append(subDir)
            }
            append("/")
        }
        try {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?"
            val selectionArgs = arrayOf(relMediaPath, fileName)
            var existingUri: Uri? = null
            resolver.query(collection, arrayOf(MediaStore.Downloads._ID), selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    existingUri = Uri.withAppendedPath(collection, id.toString())
                }
            }
            val targetUri = existingUri ?: run {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, relMediaPath)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                resolver.insert(collection, values)
            } ?: return

            resolver.openOutputStream(targetUri, "wt")?.bufferedWriter()?.use { it.write(content) }
            if (existingUri == null) {
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(targetUri, done, null, null)
            }
        } catch (_: Exception) {
            // App-specific Downloads directory remains authoritative if MediaStore write is restricted
        }
    }

    private fun deleteFromPublicDownloads(repoName: String, relativePath: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cleanRel = relativePath.trim().trimStart('/')
        if (cleanRel.isEmpty()) return
        val subDir = cleanRel.substringBeforeLast('/', "")
        val fileName = cleanRel.substringAfterLast('/')
        val relMediaPath = buildString {
            append(Environment.DIRECTORY_DOWNLOADS)
            append("/CodeMob/")
            append(repoName)
            if (subDir.isNotEmpty()) {
                append("/")
                append(subDir)
            }
            append("/")
        }
        try {
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?"
            context.contentResolver.delete(collection, selection, arrayOf(relMediaPath, fileName))
        } catch (_: Exception) {
            // Best-effort cleanup
        }
    }

    // ---------------------------------------------------------
    // Mounted Cloned Repo Path Safety
    // ---------------------------------------------------------
    private fun resolveLocalSafe(relativePath: String): File {
        val root = mountedLocalDir ?: error("No device folder is open.")
        val cleaned = relativePath.trim().trimStart('/')
        val target = File(root, cleaned).canonicalFile
        val canonicalRoot = root.canonicalFile
        require(target.path == canonicalRoot.path || target.path.startsWith(canonicalRoot.path + File.separator)) {
            "Invalid path outside folder: $relativePath"
        }
        return target
    }

    private fun writeLocalSync(relativePath: String, content: String) {
        val file = resolveLocalSafe(relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
        mountedLocalRepoName?.let { repo ->
            mirrorToPublicDownloads(repo, relativePath, content)
        }
    }

    // ---------------------------------------------------------
    // SAF Tree Traversal Helpers
    // ---------------------------------------------------------
    private data class SafEntry(
        val docId: String,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long
    ) {
        val isDirectory: Boolean get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    private fun listSafChildren(treeUri: Uri, parentDocId: String): List<SafEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val result = mutableListOf<SafEntry>()
        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    val size = if (!cursor.isNull(3)) cursor.getLong(3) else 0L
                    result.add(SafEntry(docId, name, mime, size))
                }
            }
        } catch (_: Exception) {
            // Permission or read error returns empty gracefully
        }
        return result.sortedWith(compareByDescending<SafEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun resolveSafDocId(relativePath: String): String? {
        val treeUri = mountedTreeUri ?: return null
        val clean = relativePath.trim().trim('/')
        if (clean.isEmpty()) return DocumentsContract.getTreeDocumentId(treeUri)
        safDocIdCache[clean]?.let { return it }

        var curDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var acc = ""
        for (segment in clean.split('/')) {
            acc = if (acc.isEmpty()) segment else "$acc/$segment"
            val cached = safDocIdCache[acc]
            if (cached != null) {
                curDocId = cached
                continue
            }
            val match = listSafChildren(treeUri, curDocId).firstOrNull { it.name == segment } ?: return null
            curDocId = match.docId
            safDocIdCache[acc] = curDocId
        }
        return curDocId
    }

    private fun ensureSafDirectory(relativeDir: String): String? {
        val treeUri = mountedTreeUri ?: return null
        val clean = relativeDir.trim().trim('/')
        if (clean.isEmpty()) return DocumentsContract.getTreeDocumentId(treeUri)
        var curDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var acc = ""
        for (segment in clean.split('/')) {
            acc = if (acc.isEmpty()) segment else "$acc/$segment"
            val existing = safDocIdCache[acc] ?: listSafChildren(treeUri, curDocId).firstOrNull { it.name == segment && it.isDirectory }?.docId
            if (existing != null) {
                curDocId = existing
                safDocIdCache[acc] = existing
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, curDocId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    segment
                ) ?: return null
                val newId = DocumentsContract.getDocumentId(createdUri)
                safDocIdCache[acc] = newId
                curDocId = newId
            }
        }
        return curDocId
    }

    // ---------------------------------------------------------
    // Unified Device Storage API (SAF Folder + Downloads Clone + Individual Device Files)
    // ---------------------------------------------------------
    suspend fun listFlatTree(expandedDirs: Set<String>): List<WorkspaceNode> = withContext(Dispatchers.IO) {
        val result = mutableListOf<WorkspaceNode>()
        val treeUri = mountedTreeUri
        val localRoot = mountedLocalDir
        if (treeUri != null) {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            safDocIdCache[""] = rootDocId
            fun walkSaf(parentDocId: String, prefix: String, depth: Int) {
                val children = listSafChildren(treeUri, parentDocId)
                for (child in children) {
                    if (child.name == ".git" || child.name.startsWith(".codemob")) continue
                    val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    safDocIdCache[rel] = child.docId
                    result.add(
                        WorkspaceNode(
                            name = child.name,
                            relativePath = rel,
                            isDirectory = child.isDirectory,
                            depth = depth,
                            sizeBytes = child.sizeBytes,
                            extension = if (child.isDirectory) "" else child.name.substringAfterLast('.', "").lowercase()
                        )
                    )
                    if (child.isDirectory && rel in expandedDirs) {
                        walkSaf(child.docId, rel, depth + 1)
                    }
                }
            }
            walkSaf(rootDocId, "", 0)
        } else if (localRoot != null && localRoot.exists()) {
            fun walkLocal(dir: File, prefix: String, depth: Int) {
                val children = dir.listFiles()?.sortedWith(
                    compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
                ) ?: return
                for (child in children) {
                    if (child.name == ".git" || child.name.startsWith(".codemob")) continue
                    val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    result.add(
                        WorkspaceNode(
                            name = child.name,
                            relativePath = rel,
                            isDirectory = child.isDirectory,
                            depth = depth,
                            sizeBytes = if (child.isFile) child.length() else 0L,
                            extension = if (child.isFile) child.extension.lowercase() else ""
                        )
                    )
                    if (child.isDirectory && rel in expandedDirs) {
                        walkLocal(child, rel, depth + 1)
                    }
                }
            }
            walkLocal(localRoot, "", 0)
        }

        for (extKey in externalFileUris.keys.sorted()) {
            val fileName = extKey.substringAfterLast('/')
            result.add(
                WorkspaceNode(
                    name = fileName,
                    relativePath = extKey,
                    isDirectory = false,
                    depth = 0,
                    extension = fileName.substringAfterLast('.', "").lowercase()
                )
            )
        }
        result
    }

    suspend fun listAllFiles(): List<String> = withContext(Dispatchers.IO) {
        val files = mutableListOf<String>()
        val treeUri = mountedTreeUri
        val localRoot = mountedLocalDir
        if (treeUri != null) {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            fun walkSaf(parentDocId: String, prefix: String, depth: Int) {
                if (depth > 8) return
                for (child in listSafChildren(treeUri, parentDocId)) {
                    if (child.name == ".git" || child.name.startsWith(".codemob") || child.name == "node_modules" || child.name == "build") continue
                    val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    safDocIdCache[rel] = child.docId
                    if (child.isDirectory) walkSaf(child.docId, rel, depth + 1)
                    else files.add(rel)
                }
            }
            walkSaf(rootDocId, "", 0)
        } else if (localRoot != null && localRoot.exists()) {
            fun walkLocal(dir: File, prefix: String) {
                val children = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: return
                for (child in children) {
                    if (child.name == ".git" || child.name.startsWith(".codemob")) continue
                    val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    if (child.isDirectory) walkLocal(child, rel)
                    else files.add(rel)
                }
            }
            walkLocal(localRoot, "")
        }
        files.addAll(externalFileUris.keys)
        files.distinct().sorted()
    }

    suspend fun listDirectory(relativeDir: String): List<WorkspaceNode> = withContext(Dispatchers.IO) {
        val treeUri = mountedTreeUri
        val localRoot = mountedLocalDir
        if (treeUri != null) {
            val docId = resolveSafDocId(relativeDir) ?: return@withContext emptyList()
            listSafChildren(treeUri, docId)
                .filter { it.name != ".git" && !it.name.startsWith(".codemob") }
                .map { child ->
                    val rel = if (relativeDir.isBlank()) child.name else "${relativeDir.trimEnd('/')}/${child.name}"
                    WorkspaceNode(
                        name = child.name,
                        relativePath = rel,
                        isDirectory = child.isDirectory,
                        depth = 0,
                        sizeBytes = child.sizeBytes,
                        extension = if (child.isDirectory) "" else child.name.substringAfterLast('.', "").lowercase()
                    )
                }
        } else if (localRoot != null) {
            val dir = if (relativeDir.isBlank()) localRoot else resolveLocalSafe(relativeDir)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
            dir.listFiles()
                ?.filter { it.name != ".git" && !it.name.startsWith(".codemob") }
                ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                ?.map { child ->
                    val rel = if (relativeDir.isBlank()) child.name else "${relativeDir.trimEnd('/')}/${child.name}"
                    WorkspaceNode(
                        name = child.name,
                        relativePath = rel,
                        isDirectory = child.isDirectory,
                        depth = 0,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        extension = if (child.isFile) child.extension.lowercase() else ""
                    )
                } ?: emptyList()
        } else {
            externalFileUris.keys.sorted().map { extKey ->
                val name = extKey.substringAfterLast('/')
                WorkspaceNode(name, extKey, isDirectory = false, depth = 0, extension = name.substringAfterLast('.', "").lowercase())
            }
        }
    }

    suspend fun readFile(relativePath: String): String = withContext(Dispatchers.IO) {
        externalFileUris[relativePath]?.let { extUri ->
            return@withContext context.contentResolver.openInputStream(extUri)?.bufferedReader()?.use { it.readText() } ?: ""
        }
        val treeUri = mountedTreeUri
        if (treeUri != null) {
            val docId = resolveSafDocId(relativePath) ?: return@withContext ""
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.openInputStream(docUri)?.bufferedReader()?.use { it.readText() } ?: ""
        } else if (mountedLocalDir != null) {
            val file = resolveLocalSafe(relativePath)
            if (file.exists() && file.isFile) file.readText() else ""
        } else {
            ""
        }
    }

    suspend fun fileExists(relativePath: String): Boolean = withContext(Dispatchers.IO) {
        if (externalFileUris.containsKey(relativePath)) return@withContext true
        when {
            mountedTreeUri != null -> resolveSafDocId(relativePath) != null
            mountedLocalDir != null -> resolveLocalSafe(relativePath).exists()
            else -> false
        }
    }

    suspend fun writeFile(relativePath: String, content: String) = withContext(Dispatchers.IO) {
        externalFileUris[relativePath]?.let { extUri ->
            context.contentResolver.openOutputStream(extUri, "wt")?.bufferedWriter()?.use { it.write(content) }
            return@withContext
        }
        val treeUri = mountedTreeUri
        if (treeUri != null) {
            val existingId = resolveSafDocId(relativePath)
            val targetUri = if (existingId != null) {
                DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId)
            } else {
                val parentRel = relativePath.substringBeforeLast('/', "")
                val name = relativePath.substringAfterLast('/')
                val parentDocId = ensureSafDirectory(parentRel) ?: return@withContext
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val created = DocumentsContract.createDocument(context.contentResolver, parentUri, "text/plain", name)
                    ?: return@withContext
                safDocIdCache[relativePath.trim('/')] = DocumentsContract.getDocumentId(created)
                created
            }
            context.contentResolver.openOutputStream(targetUri, "wt")?.bufferedWriter()?.use { it.write(content) }
        } else if (mountedLocalDir != null) {
            writeLocalSync(relativePath, content)
        }
    }

    suspend fun createFile(relativePath: String, initialContent: String = ""): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasMountedDirectory) { "No device folder open. Open a folder first or tap 'New File' to create one on device." }
            val clean = relativePath.trim().trimStart('/')
            require(clean.isNotEmpty()) { "File name cannot be empty" }
            if (mountedTreeUri != null) {
                require(resolveSafDocId(clean) == null) { "File already exists: $clean" }
                writeFile(clean, initialContent)
                clean
            } else {
                val file = resolveLocalSafe(clean)
                require(!file.exists()) { "File already exists: $clean" }
                writeLocalSync(clean, initialContent)
                clean
            }
        }
    }

    suspend fun createFolder(relativePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasMountedDirectory) { "No device folder open. Open a device folder first." }
            val clean = relativePath.trim().trimStart('/')
            require(clean.isNotEmpty()) { "Folder name cannot be empty" }
            if (mountedTreeUri != null) {
                check(ensureSafDirectory(clean) != null) { "Could not create folder on device: $clean" }
                clean
            } else {
                val dir = resolveLocalSafe(clean)
                require(!dir.exists()) { "Folder already exists: $clean" }
                check(dir.mkdirs()) { "Could not create folder: $clean" }
                clean
            }
        }
    }

    suspend fun renameNode(oldRelativePath: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasMountedDirectory) { "No device folder open." }
            val cleanNew = newName.trim().replace("/", "")
            require(cleanNew.isNotEmpty()) { "Name cannot be empty" }
            val parentRel = oldRelativePath.substringBeforeLast('/', "")
            val newRel = if (parentRel.isEmpty()) cleanNew else "$parentRel/$cleanNew"
            val treeUri = mountedTreeUri
            if (treeUri != null) {
                val docId = resolveSafDocId(oldRelativePath) ?: error("Item not found")
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val renamedUri = DocumentsContract.renameDocument(context.contentResolver, docUri, cleanNew)
                    ?: error("Device rename failed")
                safDocIdCache.remove(oldRelativePath)
                safDocIdCache[newRel] = DocumentsContract.getDocumentId(renamedUri)
                newRel
            } else {
                val source = resolveLocalSafe(oldRelativePath)
                require(source.exists()) { "Item not found" }
                val dest = resolveLocalSafe(newRel)
                require(!dest.exists()) { "Item '$cleanNew' already exists" }
                check(source.renameTo(dest)) { "Rename failed" }
                newRel
            }
        }
    }

    suspend fun deleteNode(relativePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (externalFileUris.containsKey(relativePath)) {
                externalFileUris.remove(relativePath)
                return@runCatching
            }
            require(hasMountedDirectory) { "No device folder open." }
            val treeUri = mountedTreeUri
            if (treeUri != null) {
                val docId = resolveSafDocId(relativePath) ?: error("Item not found")
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                check(DocumentsContract.deleteDocument(context.contentResolver, docUri)) { "Could not delete $relativePath" }
                safDocIdCache.remove(relativePath)
            } else {
                val target = resolveLocalSafe(relativePath)
                require(target.exists()) { "Item not found" }
                check(target.deleteRecursively()) { "Could not delete $relativePath" }
                mountedLocalRepoName?.let { deleteFromPublicDownloads(it, relativePath) }
            }
        }
    }

    suspend fun captureSnapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        if (!hasMountedDirectory) return@withContext emptyMap()
        val snapshot = linkedMapOf<String, String>()
        val files = listAllFiles().filterNot { it.startsWith("@device/") }
        for (rel in files) {
            try {
                val content = readFile(rel)
                if (content.length <= 250_000) {
                    snapshot[rel] = content
                }
            } catch (_: Exception) {
                // Skip unreadable binary files
            }
        }
        snapshot
    }

    suspend fun restoreSnapshot(snapshot: Map<String, String>) = withContext(Dispatchers.IO) {
        if (!hasMountedDirectory) return@withContext
        if (mountedTreeUri != null) {
            for ((rel, content) in snapshot) {
                writeFile(rel, content)
            }
        } else {
            val root = mountedLocalDir ?: return@withContext
            root.listFiles()?.forEach { child ->
                if (child.name != ".git" && !child.name.startsWith(".codemob")) {
                    child.deleteRecursively()
                }
            }
            for ((rel, content) in snapshot) {
                writeLocalSync(rel, content)
            }
        }
    }
}
