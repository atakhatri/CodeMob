package com.example.data.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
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

class WorkspaceFileManager(private val context: Context) {

    val internalRootDir: File = File(context.filesDir, "codemob_workspace")

    private var mountedTreeUri: Uri? = null
    private var mountedTreeName: String = "workspace"
    private val safDocIdCache = mutableMapOf<String, String>()
    private val externalFileUris = mutableMapOf<String, Uri>()

    val isDeviceFolderMounted: Boolean get() = mountedTreeUri != null
    val workspaceDisplayName: String get() = if (mountedTreeUri != null) mountedTreeName else "workspace"
    val workspaceKey: String get() = mountedTreeUri?.toString() ?: "internal"

    suspend fun ensureInternalInitialized(): Boolean = withContext(Dispatchers.IO) {
        val existed = internalRootDir.exists() && (internalRootDir.listFiles()?.isNotEmpty() == true)
        if (!internalRootDir.exists()) internalRootDir.mkdirs()
        if (!existed) {
            seedStarterWorkspace()
            true
        } else {
            false
        }
    }

    suspend fun restorePersistedDeviceFolder(uriString: String, savedName: String): Boolean = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) return@withContext false
        try {
            val uri = Uri.parse(uriString)
            val perms = context.contentResolver.persistedUriPermissions
            val hasPerm = perms.any { it.uri == uri && it.isReadPermission }
            if (!hasPerm) return@withContext false
            val rootDocId = DocumentsContract.getTreeDocumentId(uri)
            val testUri = DocumentsContract.buildDocumentUriUsingTree(uri, rootDocId)
            val name = queryDisplayName(testUri).ifBlank { savedName.ifBlank { "Device Folder" } }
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
                // Best effort; transient permission still works for current session
            }
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val name = queryDisplayName(rootDocUri).ifBlank {
                rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Device Folder" }
            }
            mountedTreeUri = treeUri
            mountedTreeName = name
            safDocIdCache.clear()
            safDocIdCache[""] = rootDocId
            name
        }
    }

    fun unmountDeviceFolder() {
        mountedTreeUri = null
        mountedTreeName = "workspace"
        safDocIdCache.clear()
    }

    suspend fun registerExternalFile(fileUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(fileUri, flags)
            } catch (_: SecurityException) {
                // Transient permission still valid
            }
            val name = queryDisplayName(fileUri).ifBlank { "device_file.txt" }
            val key = "device/$name"
            externalFileUris[key] = fileUri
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

    private fun seedStarterWorkspace() {
        writeInternalSync(
            "python/fibonacci.py",
            """
# CodeMob Python 3 Starter
import math

def fibonacci(n):
    seq = [0, 1]
    for i in range(2, n):
        seq.append(seq[i - 1] + seq[i - 2])
    return seq[:n]

name = input("Your name: ")
nums = fibonacci(8)
print(f"Hello {name or 'Coder'}! Fibonacci(8) = {nums}")
print(f"Sum = {sum(nums)}, Sqrt = {round(math.sqrt(sum(nums)), 3)}")
""".trimIndent() + "\n"
        )

        writeInternalSync(
            "javascript/app.js",
            """
// CodeMob JavaScript (ES6+) Starter
const tasks = [
    { title: "Open real device folders", done: true },
    { title: "Run C / C++ / C# code", done: true },
    { title: "Init live Git repo", done: false }
];

const summary = (items) => {
    const doneCount = items.filter((t) => t.done).length;
    return `${'$'}{doneCount}/${'$'}{items.length} completed`;
};

console.log("CodeMob JS Engine:", summary(tasks));
for (const t of tasks) {
    console.log(`${'$'}{t.done ? "[x]" : "[ ]"} ${'$'}{t.title}`);
}
""".trimIndent() + "\n"
        )

        writeInternalSync(
            "java/Main.java",
            """
// CodeMob Java Starter
public class Main {
    public static int factorial(int n) {
        if (n <= 1) return 1;
        return n * factorial(n - 1);
    }

    public static void main(String[] args) {
        System.out.println("CodeMob Java 21 Ready!");
        for (int i = 1; i <= 5; i++) {
            System.out.println(i + "! = " + factorial(i));
        }
    }
}
""".trimIndent() + "\n"
        )

        writeInternalSync(
            "c/main.c",
            """
#include <stdio.h>

int sumRange(int n) {
    int total = 0;
    for (int i = 1; i <= n; i++) {
        total += i;
    }
    return total;
}

int main() {
    printf("CodeMob C99 Ready!\n");
    printf("Sum 1..10 = %d\n", sumRange(10));
    return 0;
}
""".trimIndent() + "\n"
        )

        writeInternalSync(
            "cpp/main.cpp",
            """
#include <iostream>
using namespace std;

int square(int x) {
    return x * x;
}

int main() {
    cout << "CodeMob C++ Ready!" << endl;
    for (int i = 1; i <= 5; i++) {
        cout << i << "^2 = " << square(i) << endl;
    }
    return 0;
}
""".trimIndent() + "\n"
        )

        writeInternalSync(
            "csharp/Program.cs",
            """
using System;

class Program {
    static int DoubleValue(int x) {
        return x * 2;
    }

    static void Main(string[] args) {
        string ide = "CodeMob";
        Console.WriteLine($"Hello from {ide} C# Engine!");
        for (int i = 1; i <= 4; i++) {
            Console.WriteLine($"2 * {i} = {DoubleValue(i)}");
        }
    }
}
""".trimIndent() + "\n"
        )
    }

    // ---------------------------------------------------------
    // Internal File Path Safety
    // ---------------------------------------------------------
    private fun resolveInternalSafe(relativePath: String): File {
        val cleaned = relativePath.trim().trimStart('/')
        val target = File(internalRootDir, cleaned).canonicalFile
        val canonicalRoot = internalRootDir.canonicalFile
        require(target.path == canonicalRoot.path || target.path.startsWith(canonicalRoot.path + File.separator)) {
            "Invalid path outside workspace: $relativePath"
        }
        return target
    }

    private fun writeInternalSync(relativePath: String, content: String) {
        val file = resolveInternalSafe(relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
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
            // Permission or folder read failure returns empty list gracefully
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
    // Unified Public Workspace API (SAF + Internal + External)
    // ---------------------------------------------------------
    suspend fun listFlatTree(expandedDirs: Set<String>): List<WorkspaceNode> = withContext(Dispatchers.IO) {
        val result = mutableListOf<WorkspaceNode>()
        val treeUri = mountedTreeUri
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
        } else {
            fun walkInternal(dir: File, prefix: String, depth: Int) {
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
                        walkInternal(child, rel, depth + 1)
                    }
                }
            }
            if (internalRootDir.exists()) walkInternal(internalRootDir, "", 0)
        }

        // Append individually opened external device files at top level
        for (extKey in externalFileUris.keys.sorted()) {
            val fileName = extKey.substringAfterLast('/')
            result.add(
                WorkspaceNode(
                    name = "$fileName (Device)",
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
        } else {
            fun walkInternal(dir: File, prefix: String) {
                val children = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: return
                for (child in children) {
                    if (child.name == ".git" || child.name.startsWith(".codemob")) continue
                    val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    if (child.isDirectory) walkInternal(child, rel)
                    else files.add(rel)
                }
            }
            if (internalRootDir.exists()) walkInternal(internalRootDir, "")
        }
        files.sorted()
    }

    suspend fun listDirectory(relativeDir: String): List<WorkspaceNode> = withContext(Dispatchers.IO) {
        val treeUri = mountedTreeUri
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
        } else {
            val dir = if (relativeDir.isBlank()) internalRootDir else resolveInternalSafe(relativeDir)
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
        } else {
            val file = resolveInternalSafe(relativePath)
            if (file.exists() && file.isFile) file.readText() else ""
        }
    }

    suspend fun fileExists(relativePath: String): Boolean = withContext(Dispatchers.IO) {
        if (externalFileUris.containsKey(relativePath)) return@withContext true
        if (mountedTreeUri != null) {
            resolveSafDocId(relativePath) != null
        } else {
            resolveInternalSafe(relativePath).exists()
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
        } else {
            writeInternalSync(relativePath, content)
        }
    }

    suspend fun createFile(relativePath: String, initialContent: String = ""): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = relativePath.trim().trimStart('/')
            require(clean.isNotEmpty()) { "File name cannot be empty" }
            if (mountedTreeUri != null) {
                require(resolveSafDocId(clean) == null) { "File already exists: $clean" }
                writeFile(clean, initialContent)
                clean
            } else {
                val file = resolveInternalSafe(clean)
                require(!file.exists()) { "File already exists: $clean" }
                file.parentFile?.mkdirs()
                file.writeText(initialContent)
                clean
            }
        }
    }

    suspend fun createFolder(relativePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = relativePath.trim().trimStart('/')
            require(clean.isNotEmpty()) { "Folder name cannot be empty" }
            if (mountedTreeUri != null) {
                check(ensureSafDirectory(clean) != null) { "Could not create folder on device: $clean" }
                clean
            } else {
                val dir = resolveInternalSafe(clean)
                require(!dir.exists()) { "Folder already exists: $clean" }
                check(dir.mkdirs()) { "Could not create folder: $clean" }
                clean
            }
        }
    }

    suspend fun renameNode(oldRelativePath: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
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
                val source = resolveInternalSafe(oldRelativePath)
                require(source.exists()) { "Item not found" }
                val dest = resolveInternalSafe(newRel)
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
            val treeUri = mountedTreeUri
            if (treeUri != null) {
                val docId = resolveSafDocId(relativePath) ?: error("Item not found")
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                check(DocumentsContract.deleteDocument(context.contentResolver, docUri)) { "Could not delete $relativePath" }
                safDocIdCache.remove(relativePath)
            } else {
                val target = resolveInternalSafe(relativePath)
                require(target.exists()) { "Item not found" }
                check(target.deleteRecursively()) { "Could not delete $relativePath" }
            }
        }
    }

    suspend fun captureSnapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        val snapshot = linkedMapOf<String, String>()
        val files = listAllFiles()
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
        if (mountedTreeUri != null) {
            // Update/create files from snapshot without wiping unrelated device folders dangerously
            for ((rel, content) in snapshot) {
                writeFile(rel, content)
            }
        } else {
            internalRootDir.listFiles()?.forEach { child ->
                if (child.name != ".git" && !child.name.startsWith(".codemob")) {
                    child.deleteRecursively()
                }
            }
            for ((rel, content) in snapshot) {
                writeInternalSync(rel, content)
            }
        }
    }
}
