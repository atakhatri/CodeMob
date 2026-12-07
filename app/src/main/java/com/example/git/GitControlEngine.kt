package com.example.git

import android.util.Base64
import com.example.data.db.GitBranchEntity
import com.example.data.db.GitCommitEntity
import com.example.data.db.GitRemoteEntity
import com.example.data.db.GitRepoEntity
import com.example.data.db.GitStagedEntity
import com.example.data.db.IdeDao
import com.example.data.workspace.WorkspaceFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class GitChangeType { MODIFIED, UNTRACKED, DELETED, ADDED }

data class GitFileStatus(
    val relativePath: String,
    val changeType: GitChangeType,
    val isStaged: Boolean,
    val additions: Int,
    val deletions: Int
)

enum class DiffLineType { CONTEXT, ADDED, REMOVED }

data class DiffLine(
    val type: DiffLineType,
    val oldNum: Int?,
    val newNum: Int?,
    val text: String
)

class GitAuthRequiredException(message: String) : IllegalStateException(message)

class GitControlEngine(
    private val dao: IdeDao,
    private val workspace: WorkspaceFileManager
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val wsKey: String get() = workspace.workspaceKey

    private fun requireActiveFolder() {
        require(workspace.hasMountedDirectory) {
            "No device folder is open. Open a device folder in Explorer or run 'git clone <url>' first."
        }
    }

    suspend fun isInitialized(): Boolean {
        if (!workspace.hasMountedDirectory) return false
        return dao.getRepoOnce(wsKey) != null
    }

    suspend fun getRepo(): GitRepoEntity? = if (!workspace.hasMountedDirectory) null else dao.getRepoOnce(wsKey)

    suspend fun getBranches(): List<GitBranchEntity> = if (!workspace.hasMountedDirectory) emptyList() else dao.getBranchesOnce(wsKey)

    suspend fun getCommits(): List<GitCommitEntity> = if (!workspace.hasMountedDirectory) emptyList() else dao.getAllCommitsOnce(wsKey)

    suspend fun getRemotes(): List<GitRemoteEntity> = if (!workspace.hasMountedDirectory) emptyList() else dao.getRemotesOnce(wsKey)

    suspend fun initRepository(defaultBranch: String = "main"): Result<String> = runCatching {
        requireActiveFolder()
        val existing = dao.getRepoOnce(wsKey)
        if (existing != null) {
            return@runCatching "Reinitialized existing Git repository on branch '${existing.currentBranch}'"
        }
        val cleanBranch = defaultBranch.trim().ifEmpty { "main" }
        dao.upsertRepo(GitRepoEntity(workspaceKey = wsKey, currentBranch = cleanBranch))
        dao.upsertBranch(
            GitBranchEntity(
                workspaceKey = wsKey,
                name = cleanBranch,
                headCommitId = "",
                isCurrent = true
            )
        )
        "Initialized empty Git repository in ${workspace.workspaceDisplayName}/.git/ (branch '$cleanBranch')"
    }

    suspend fun getHeadSnapshot(): Map<String, String> {
        if (!workspace.hasMountedDirectory) return emptyMap()
        val current = dao.getCurrentBranchOnce(wsKey) ?: return emptyMap()
        if (current.headCommitId.isBlank()) return emptyMap()
        val commit = dao.getCommitById(current.headCommitId) ?: return emptyMap()
        return decodeSnapshot(commit.snapshotJson)
    }

    suspend fun computeWorkingTreeStatus(): List<GitFileStatus> = withContext(Dispatchers.IO) {
        if (!isInitialized()) return@withContext emptyList()
        val head = getHeadSnapshot()
        val working = workspace.captureSnapshot()
        val stagedMap = dao.getStagedFilesOnce(wsKey).associateBy { it.relativePath }
        val allPaths = (head.keys + working.keys + stagedMap.keys).sorted()

        val result = mutableListOf<GitFileStatus>()
        for (path in allPaths) {
            val headContent = head[path]
            val workContent = working[path]
            val staged = stagedMap[path]

            if (staged != null) {
                val baseText = headContent ?: ""
                val newText = if (staged.status == "DELETED") "" else staged.contentSnapshot
                val (adds, dels) = countDiffStats(baseText, newText)
                val type = when (staged.status) {
                    "ADDED" -> GitChangeType.ADDED
                    "DELETED" -> GitChangeType.DELETED
                    else -> GitChangeType.MODIFIED
                }
                result.add(GitFileStatus(path, type, isStaged = true, additions = adds, deletions = dels))
            }

            val compareBase = if (staged != null) {
                if (staged.status == "DELETED") null else staged.contentSnapshot
            } else {
                headContent
            }

            if (compareBase != workContent) {
                val (adds, dels) = countDiffStats(compareBase ?: "", workContent ?: "")
                val changeType = when {
                    compareBase == null && workContent != null -> GitChangeType.UNTRACKED
                    compareBase != null && workContent == null -> GitChangeType.DELETED
                    else -> GitChangeType.MODIFIED
                }
                result.add(GitFileStatus(path, changeType, isStaged = false, additions = adds, deletions = dels))
            }
        }
        result
    }

    suspend fun stageFile(relativePath: String): Result<Unit> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val head = getHeadSnapshot()
        val exists = workspace.fileExists(relativePath)
        require(exists || head.containsKey(relativePath)) { "pathspec '$relativePath' did not match any files" }
        val content = if (exists) workspace.readFile(relativePath) else ""
        val status = when {
            !exists -> "DELETED"
            !head.containsKey(relativePath) -> "ADDED"
            else -> "MODIFIED"
        }
        dao.stageFile(GitStagedEntity(wsKey, relativePath, status, content))
    }

    suspend fun unstageFile(relativePath: String) {
        if (!workspace.hasMountedDirectory) return
        dao.unstageFile(wsKey, relativePath)
    }

    suspend fun resetStaged(): Result<Int> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val count = dao.getStagedFilesOnce(wsKey).size
        dao.clearStagedFiles(wsKey)
        count
    }

    suspend fun stageAll(): Result<Int> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val unstaged = computeWorkingTreeStatus().filter { !it.isStaged }
        for (item in unstaged) {
            stageFile(item.relativePath).getOrThrow()
        }
        unstaged.size
    }

    suspend fun discardFileChanges(relativePath: String): Result<Unit> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val head = getHeadSnapshot()
        dao.unstageFile(wsKey, relativePath)
        val headContent = head[relativePath]
        if (headContent != null) {
            workspace.writeFile(relativePath, headContent)
        } else {
            workspace.deleteNode(relativePath)
        }
    }

    suspend fun discardAllChanges(): Result<Int> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val paths = computeWorkingTreeStatus().map { it.relativePath }.distinct()
        for (path in paths) {
            discardFileChanges(path)
        }
        paths.size
    }

    suspend fun commit(message: String, author: String): Result<GitCommitEntity> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val cleanMsg = message.trim()
        require(cleanMsg.isNotEmpty()) { "Commit message cannot be empty" }
        val branch = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
        val staged = dao.getStagedFilesOnce(wsKey)
        require(staged.isNotEmpty()) { "Nothing staged to commit. Run 'git add .' first." }

        val nextSnapshot = getHeadSnapshot().toMutableMap()
        var added = 0
        var modified = 0
        var deleted = 0
        for (entry in staged) {
            when (entry.status) {
                "DELETED" -> { nextSnapshot.remove(entry.relativePath); deleted++ }
                "ADDED" -> { nextSnapshot[entry.relativePath] = entry.contentSnapshot; added++ }
                else -> { nextSnapshot[entry.relativePath] = entry.contentSnapshot; modified++ }
            }
        }

        val timestamp = System.currentTimeMillis()
        val json = encodeSnapshot(nextSnapshot)
        val hash = sha1("${branch.headCommitId}:$cleanMsg:$timestamp:$json")
        val summaryParts = buildList {
            if (added > 0) add("+$added added")
            if (modified > 0) add("~$modified modified")
            if (deleted > 0) add("-$deleted deleted")
        }
        val commit = GitCommitEntity(
            id = hash,
            workspaceKey = wsKey,
            shortHash = hash.take(7),
            branchName = branch.name,
            parentId = branch.headCommitId.ifBlank { null },
            message = cleanMsg,
            author = author.ifBlank { "user" },
            timestamp = timestamp,
            snapshotJson = json,
            changedSummary = summaryParts.joinToString(", ").ifEmpty { "Snapshot saved" }
        )
        dao.insertCommit(commit)
        dao.updateBranchHead(wsKey, branch.name, hash)
        dao.clearStagedFiles(wsKey)
        commit
    }

    suspend fun createBranch(name: String, switchImmediately: Boolean = true): Result<GitBranchEntity> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val clean = name.trim().replace(" ", "-")
        require(clean.isNotEmpty()) { "Branch name cannot be empty" }
        require(Regex("^[A-Za-z0-9._/-]+$").matches(clean)) { "Invalid branch name '$clean'" }
        require(dao.getBranchByName(wsKey, clean) == null) { "Branch '$clean' already exists" }
        val current = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
        if (switchImmediately) {
            dao.clearCurrentBranchFlag(wsKey)
            dao.updateRepoCurrentBranch(wsKey, clean)
        }
        val branch = GitBranchEntity(
            workspaceKey = wsKey,
            name = clean,
            headCommitId = current.headCommitId,
            isCurrent = switchImmediately,
            createdAt = System.currentTimeMillis()
        )
        dao.upsertBranch(branch)
        branch
    }

    suspend fun checkoutBranch(name: String): Result<String> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val target = dao.getBranchByName(wsKey, name) ?: error("Branch '$name' does not exist")
        dao.clearStagedFiles(wsKey)
        dao.clearCurrentBranchFlag(wsKey)
        dao.markCurrentBranch(wsKey, target.name)
        dao.updateRepoCurrentBranch(wsKey, target.name)
        if (target.headCommitId.isNotBlank()) {
            val commit = dao.getCommitById(target.headCommitId)
            if (commit != null) {
                workspace.restoreSnapshot(decodeSnapshot(commit.snapshotJson))
            }
        }
        target.name
    }

    suspend fun mergeBranch(sourceBranchName: String, author: String): Result<GitCommitEntity> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val current = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
        require(current.name != sourceBranchName) { "Cannot merge a branch into itself" }
        val source = dao.getBranchByName(wsKey, sourceBranchName) ?: error("Branch '$sourceBranchName' not found")
        val sourceCommit = dao.getCommitById(source.headCommitId) ?: error("Source branch has no commits yet")
        val currentSnap = getHeadSnapshot().toMutableMap()
        val sourceSnap = decodeSnapshot(sourceCommit.snapshotJson)

        var mergedCount = 0
        for ((path, content) in sourceSnap) {
            if (currentSnap[path] != content) {
                currentSnap[path] = content
                mergedCount++
            }
        }
        workspace.restoreSnapshot(currentSnap)
        val timestamp = System.currentTimeMillis()
        val json = encodeSnapshot(currentSnap)
        val msg = "Merge branch '$sourceBranchName' into ${current.name}"
        val hash = sha1("merge:${current.headCommitId}:${source.headCommitId}:$timestamp")
        val commit = GitCommitEntity(
            id = hash,
            workspaceKey = wsKey,
            shortHash = hash.take(7),
            branchName = current.name,
            parentId = current.headCommitId.ifBlank { null },
            message = msg,
            author = author.ifBlank { "user" },
            timestamp = timestamp,
            snapshotJson = json,
            changedSummary = "$mergedCount file(s) merged from $sourceBranchName"
        )
        dao.insertCommit(commit)
        dao.updateBranchHead(wsKey, current.name, hash)
        dao.clearStagedFiles(wsKey)
        commit
    }

    suspend fun deleteBranch(name: String): Result<Unit> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val target = dao.getBranchByName(wsKey, name) ?: error("Branch '$name' not found")
        require(!target.isCurrent) { "Cannot delete the currently checked-out branch" }
        dao.deleteBranch(wsKey, name)
    }

    // ---------------------------------------------------------
    // Remotes & Real GitHub HTTPS Push / Pull / Fetch / Clone / Sync (via OkHttp)
    // ---------------------------------------------------------
    data class ParsedGitHubUrl(
        val owner: String,
        val repo: String,
        val cleanUrl: String,
        val embeddedToken: String?
    )

    private data class RemoteHeadState(
        val commitSha: String,
        val treeSha: String,
        val commitMessage: String,
        val blobPaths: Set<String>
    )

    suspend fun addRemote(name: String, url: String): Result<Pair<GitRemoteEntity, String?>> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Remote name cannot be empty" }
        val parsed = parseGitHubRepo(url)
        val entity = GitRemoteEntity(wsKey, cleanName, parsed.cleanUrl)
        dao.upsertRemote(entity)
        entity to parsed.embeddedToken
    }

    suspend fun removeRemote(name: String): Result<Unit> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        dao.deleteRemote(wsKey, name.trim())
    }

    suspend fun fetchRemote(remoteName: String, token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            val remote = dao.getRemoteByName(wsKey, remoteName) ?: error("No such remote '$remoteName'")
            val parsed = parseGitHubRepo(remote.url)
            val branchesJson = githubRequest("GET", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/branches", token)
            val arr = JSONArray(branchesJson)
            val names = (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }
            "Fetched $remoteName (${parsed.owner}/${parsed.repo}): branches [${names.joinToString(", ")}]"
        }
    }

    private fun fetchRemoteHeadState(owner: String, repo: String, branch: String, token: String): RemoteHeadState? {
        val refResp = try {
            githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/ref/heads/$branch", token)
        } catch (e: GitApiHttpException) {
            if (e.code == 404 || e.code == 409) return null
            throw e
        }
        val refJson = JSONObject(refResp)
        val commitSha = refJson.getJSONObject("object").getString("sha")
        val commitObj = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/commits/$commitSha", token))
        val treeSha = commitObj.getJSONObject("tree").getString("sha")
        val treeObj = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/trees/$treeSha?recursive=1", token))
        val entries = treeObj.optJSONArray("tree") ?: JSONArray()
        val paths = linkedSetOf<String>()
        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            if (item.optString("type") == "blob") {
                val p = item.optString("path", "")
                if (p.isNotEmpty() && !p.startsWith(".git/")) paths.add(p)
            }
        }
        val msg = commitObj.optString("message", "Remote commit").lines().firstOrNull().orEmpty()
        return RemoteHeadState(commitSha, treeSha, msg, paths)
    }

    private fun downloadRemoteTextSnapshot(
        owner: String,
        repo: String,
        treeSha: String,
        token: String,
        onProgress: ((String) -> Unit)? = null
    ): Map<String, String> {
        val treeObj = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/trees/$treeSha?recursive=1", token))
        val entries = treeObj.optJSONArray("tree") ?: JSONArray()
        val snapshot = linkedMapOf<String, String>()
        var fetched = 0
        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            if (item.optString("type") != "blob") continue
            val path = item.getString("path")
            val size = item.optLong("size", 0L)
            if (size > 250_000 || path.startsWith(".git/") || isLikelyBinaryPath(path)) continue
            val blobSha = item.getString("sha")
            val blobJson = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/blobs/$blobSha", token))
            val encoding = blobJson.optString("encoding", "base64")
            val decoded = if (encoding == "base64") {
                val contentB64 = blobJson.optString("content", "").replace("\n", "")
                String(Base64.decode(contentB64, Base64.DEFAULT), Charsets.UTF_8)
            } else {
                blobJson.optString("content", "")
            }
            snapshot[path] = decoded
            fetched++
            if (fetched == 1 || fetched % 15 == 0) {
                onProgress?.invoke("Downloaded $fetched file(s) from $owner/$repo...")
            }
            if (fetched >= 120) break
        }
        return snapshot
    }

    suspend fun pullFromRemote(
        remoteName: String,
        branchOverride: String?,
        token: String,
        author: String,
        onProgress: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            val remote = dao.getRemoteByName(wsKey, remoteName)
                ?: error("No such remote '$remoteName'. Add one via 'git remote add origin https://github.com/owner/repo'")
            val parsed = parseGitHubRepo(remote.url)
            val currentBranchEntity = dao.getCurrentBranchOnce(wsKey)
            val currentBranch = currentBranchEntity?.name ?: "main"
            val branch = branchOverride?.takeIf { it.isNotBlank() } ?: currentBranch

            onProgress?.invoke("Fetching $remoteName/$branch from github.com/${parsed.owner}/${parsed.repo}...")
            val remoteHead = fetchRemoteHeadState(parsed.owner, parsed.repo, branch, token)
                ?: error("Remote branch '$branch' does not exist on ${parsed.owner}/${parsed.repo}.")

            if (currentBranchEntity?.headCommitId == remoteHead.commitSha) {
                return@runCatching "Already up to date with ${parsed.owner}/${parsed.repo}@$branch (${remoteHead.commitSha.take(7)})."
            }

            val remoteSnapshot = downloadRemoteTextSnapshot(parsed.owner, parsed.repo, remoteHead.treeSha, token, onProgress)
            val localSnapshot = getHeadSnapshot()

            // If we already have local commits that differ from remote, merge cleanly so local edits aren't silently wiped
            val localHeadId = currentBranchEntity?.headCommitId.orEmpty()
            val hasUnpushedLocalCommits = localHeadId.isNotBlank() && dao.getCommitById(remoteHead.commitSha) == null && localSnapshot.isNotEmpty()
            val mergedSnapshot = linkedMapOf<String, String>()
            if (hasUnpushedLocalCommits) {
                // Keep all remote files, then overlay any local files added or changed since our last synced base
                mergedSnapshot.putAll(remoteSnapshot)
                val baseSnapshot = findLastSyncedRemoteSnapshot(currentBranch) ?: emptyMap()
                for ((path, localContent) in localSnapshot) {
                    val baseContent = baseSnapshot[path]
                    if (localContent != baseContent) {
                        mergedSnapshot[path] = localContent
                    }
                }
                for (basePath in baseSnapshot.keys) {
                    if (basePath !in localSnapshot) {
                        mergedSnapshot.remove(basePath)
                    }
                }
            } else {
                mergedSnapshot.putAll(remoteSnapshot)
            }

            // Write merged files to device storage
            for ((path, content) in mergedSnapshot) {
                workspace.writeFile(path, content)
            }
            // Remove files that existed in previous HEAD and were deleted on remote (when fast-forwarding)
            if (!hasUnpushedLocalCommits) {
                for (oldPath in localSnapshot.keys) {
                    if (oldPath !in mergedSnapshot) {
                        workspace.deleteNode(oldPath)
                    }
                }
            }

            val newCommitId = if (hasUnpushedLocalCommits) {
                sha1("pull-merge:$localHeadId:${remoteHead.commitSha}:${System.currentTimeMillis()}")
            } else {
                remoteHead.commitSha
            }
            val commitEntity = GitCommitEntity(
                id = newCommitId,
                workspaceKey = wsKey,
                shortHash = newCommitId.take(7),
                branchName = currentBranch,
                parentId = localHeadId.ifBlank { null },
                message = if (hasUnpushedLocalCommits) "Merge $remoteName/$branch into $currentBranch" else remoteHead.commitMessage.ifBlank { "Pull from $remoteName/$branch" },
                author = author.ifBlank { parsed.owner },
                timestamp = System.currentTimeMillis(),
                snapshotJson = encodeSnapshot(mergedSnapshot),
                changedSummary = "Pulled ${remoteSnapshot.size} file(s) from ${parsed.owner}/${parsed.repo}@$branch"
            )
            dao.insertCommit(commitEntity)
            dao.updateBranchHead(wsKey, currentBranch, newCommitId)
            dao.clearStagedFiles(wsKey)
            if (hasUnpushedLocalCommits) {
                "Merged remote $branch (${remoteHead.commitSha.take(7)}) with local commits -> ${newCommitId.take(7)}"
            } else {
                "Pulled ${remoteSnapshot.size} file(s) from ${parsed.owner}/${parsed.repo} ($branch @ ${remoteHead.commitSha.take(7)})"
            }
        }
    }

    suspend fun pushToRemote(
        remoteName: String,
        branchOverride: String?,
        token: String,
        onProgress: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            val remote = dao.getRemoteByName(wsKey, remoteName)
                ?: error("No such remote '$remoteName'. Add one via 'git remote add origin https://github.com/owner/repo'")
            val parsed = parseGitHubRepo(remote.url)
            val effectiveToken = token.trim().ifBlank { parsed.embeddedToken.orEmpty() }
            if (effectiveToken.isBlank()) {
                throw GitAuthRequiredException("GitHub requires authentication to push to ${parsed.owner}/${parsed.repo}.")
            }

            val current = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
            require(current.headCommitId.isNotBlank()) { "No local commits yet. Run 'git add .' and 'git commit -m \"msg\"' before pushing." }
            val localCommit = dao.getCommitById(current.headCommitId) ?: error("Local HEAD commit not found")
            val branch = branchOverride?.takeIf { it.isNotBlank() } ?: current.name
            val snapshot = decodeSnapshot(localCommit.snapshotJson)
            require(snapshot.isNotEmpty()) { "Nothing in commit snapshot to push." }

            onProgress?.invoke("Connecting to github.com/${parsed.owner}/${parsed.repo} ($branch)...")
            var remoteHead = fetchRemoteHeadState(parsed.owner, parsed.repo, branch, effectiveToken)

            if (remoteHead != null && remoteHead.commitSha == localCommit.id) {
                return@runCatching "Everything up-to-date on ${parsed.owner}/${parsed.repo} ($branch @ ${remoteHead.commitSha.take(7)})."
            }

            // If repository is brand-new / completely empty (no refs at all), GitHub's Git Trees API rejects with 409
            // until at least one commit exists — bootstrap cleanly via Contents API first.
            if (remoteHead == null) {
                val repoInfo = JSONObject(githubRequest("GET", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}", effectiveToken))
                val defaultBranch = repoInfo.optString("default_branch", branch).ifBlank { branch }
                val existingDefault = fetchRemoteHeadState(parsed.owner, parsed.repo, defaultBranch, effectiveToken)
                if (existingDefault == null) {
                    onProgress?.invoke("Initializing empty GitHub repository...")
                    val firstEntry = snapshot.entries.first()
                    val encodedPath = firstEntry.key.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                    val b64 = Base64.encodeToString(firstEntry.value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    val initBody = JSONObject().apply {
                        put("message", localCommit.message)
                        put("content", b64)
                        put("branch", branch)
                    }.toString()
                    githubRequest("PUT", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/contents/$encodedPath", effectiveToken, initBody)
                    remoteHead = fetchRemoteHeadState(parsed.owner, parsed.repo, branch, effectiveToken)
                } else {
                    remoteHead = existingDefault
                }
            }

            onProgress?.invoke("Uploading ${snapshot.size} file(s) to GitHub...")
            val treeArray = JSONArray()
            for ((path, content) in snapshot) {
                treeArray.put(
                    JSONObject().apply {
                        put("path", path)
                        put("mode", "100644")
                        put("type", "blob")
                        put("content", content)
                    }
                )
            }

            // Explicitly delete tracked text files removed locally when updating an existing remote tree
            val deletedPaths = if (remoteHead != null) {
                remoteHead.blobPaths.filter { remotePath ->
                    remotePath !in snapshot && !isLikelyBinaryPath(remotePath)
                }
            } else emptyList()
            for (delPath in deletedPaths) {
                treeArray.put(
                    JSONObject().apply {
                        put("path", delPath)
                        put("mode", "100644")
                        put("type", "blob")
                        put("sha", JSONObject.NULL)
                    }
                )
            }

            val treePayload = JSONObject().apply {
                if (remoteHead != null) put("base_tree", remoteHead.treeSha)
                put("tree", treeArray)
            }
            val treeResp = JSONObject(
                githubRequest("POST", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/git/trees", effectiveToken, treePayload.toString())
            )
            val newTreeSha = treeResp.getString("sha")

            val commitPayload = JSONObject().apply {
                put("message", localCommit.message)
                put("tree", newTreeSha)
                if (remoteHead != null) {
                    put("parents", JSONArray().put(remoteHead.commitSha))
                }
            }
            val commitResp = JSONObject(
                githubRequest("POST", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/git/commits", effectiveToken, commitPayload.toString())
            )
            val newCommitSha = commitResp.getString("sha")

            onProgress?.invoke("Updating refs/heads/$branch on GitHub...")
            val branchExistsOnRemote = fetchRemoteHeadState(parsed.owner, parsed.repo, branch, effectiveToken) != null
            if (branchExistsOnRemote) {
                val patchBody = JSONObject().put("sha", newCommitSha).put("force", true).toString()
                githubRequest("PATCH", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/git/refs/heads/$branch", effectiveToken, patchBody)
            } else {
                val createRefBody = JSONObject().put("ref", "refs/heads/$branch").put("sha", newCommitSha).toString()
                githubRequest("POST", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/git/refs", effectiveToken, createRefBody)
            }

            // Record the real GitHub commit SHA locally so local HEAD == GitHub HEAD in real time
            val syncedCommit = localCommit.copy(
                id = newCommitSha,
                shortHash = newCommitSha.take(7),
                parentId = remoteHead?.commitSha,
                changedSummary = "Synced to ${parsed.owner}/${parsed.repo}@$branch (${snapshot.size} files)"
            )
            dao.insertCommit(syncedCommit)
            dao.updateBranchHead(wsKey, current.name, newCommitSha)

            "Pushed ${snapshot.size} file(s) to ${parsed.owner}/${parsed.repo} ($branch -> ${newCommitSha.take(7)})\nLive commit: https://github.com/${parsed.owner}/${parsed.repo}/commit/$newCommitSha"
        }
    }

    /**
     * Real two-way GitHub sync:
     * - Never overwrites unpushed local commits with old remote files!
     * - If local has unpushed commits: merges any newer remote changes if remote moved ahead, then pushes live to GitHub.
     * - If local has no unpushed commits: pulls latest remote commits from GitHub.
     */
    suspend fun syncWithRemote(
        remoteName: String,
        branchOverride: String?,
        token: String,
        author: String,
        onProgress: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            val remote = dao.getRemoteByName(wsKey, remoteName)
                ?: error("No such remote '$remoteName'. Add one via 'git remote add origin https://github.com/owner/repo'")
            val parsed = parseGitHubRepo(remote.url)
            val current = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
            val branch = branchOverride?.takeIf { it.isNotBlank() } ?: current.name
            val localHeadId = current.headCommitId

            val uncommitted = computeWorkingTreeStatus()
            val pendingNote = if (uncommitted.isNotEmpty()) {
                "\nNote: ${uncommitted.size} uncommitted change(s) remain in working tree. Run 'git add .' and 'git commit -m \"msg\"' to include them."
            } else ""

            onProgress?.invoke("Checking sync status with github.com/${parsed.owner}/${parsed.repo} ($branch)...")
            val remoteHead = fetchRemoteHeadState(parsed.owner, parsed.repo, branch, token)

            if (remoteHead == null) {
                // Remote branch doesn't exist yet -> push local commits
                val pushMsg = pushToRemote(remoteName, branch, token, onProgress).getOrThrow()
                return@runCatching pushMsg + pendingNote
            }

            if (localHeadId == remoteHead.commitSha) {
                return@runCatching "Already in sync with ${parsed.owner}/${parsed.repo}@$branch (${remoteHead.commitSha.take(7)}).$pendingNote"
            }

            val remoteAlreadyInLocalHistory = dao.getCommitById(remoteHead.commitSha) != null
            val hasLocalCommit = localHeadId.isNotBlank() && dao.getCommitById(localHeadId) != null

            when {
                !hasLocalCommit -> {
                    // Fresh local repo with no commits -> pull from GitHub
                    val pullMsg = pullFromRemote(remoteName, branch, token, author, onProgress).getOrThrow()
                    pullMsg + pendingNote
                }
                remoteAlreadyInLocalHistory -> {
                    // Local is cleanly ahead of GitHub -> push straight to GitHub!
                    val pushMsg = pushToRemote(remoteName, branch, token, onProgress).getOrThrow()
                    pushMsg + pendingNote
                }
                else -> {
                    // Both remote and local diverged -> pull/merge remote changes without losing local edits, then push!
                    val pullMsg = pullFromRemote(remoteName, branch, token, author, onProgress).getOrThrow()
                    val pushMsg = pushToRemote(remoteName, branch, token, onProgress).getOrThrow()
                    "$pullMsg\n$pushMsg$pendingNote"
                }
            }
        }
    }

    suspend fun cloneRepository(
        repoUrl: String,
        token: String,
        author: String,
        onProgress: ((String) -> Unit)? = null
    ): Result<Pair<String, String?>> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = parseGitHubRepo(repoUrl)
            val effectiveToken = token.trim().ifBlank { parsed.embeddedToken.orEmpty() }
            onProgress?.invoke("Inspecting github.com/${parsed.owner}/${parsed.repo}...")
            val repoInfo = JSONObject(githubRequest("GET", "https://api.github.com/repos/${parsed.owner}/${parsed.repo}", effectiveToken))
            val defaultBranch = repoInfo.optString("default_branch", "main")

            val savedLocation = workspace.mountClonedRepoInDownloads(parsed.repo)
            initRepository(defaultBranch).getOrThrow()
            addRemote("origin", parsed.cleanUrl).getOrThrow()

            val remoteHead = fetchRemoteHeadState(parsed.owner, parsed.repo, defaultBranch, effectiveToken)
            val msg = if (remoteHead != null) {
                pullFromRemote("origin", defaultBranch, effectiveToken, author, onProgress).getOrThrow()
            } else {
                "Cloned empty repository ${parsed.owner}/${parsed.repo} (branch '$defaultBranch')"
            }
            "$msg\nSaved to device $savedLocation" to parsed.embeddedToken
        }
    }

    private suspend fun findLastSyncedRemoteSnapshot(branch: String): Map<String, String>? {
        val commits = dao.getCommitsForBranchOnce(wsKey, branch)
        val lastRemote = commits.firstOrNull {
            it.changedSummary.startsWith("Pulled ") || it.changedSummary.startsWith("Synced to ")
        } ?: return null
        return decodeSnapshot(lastRemote.snapshotJson)
    }

    private fun isLikelyBinaryPath(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in setOf(
            "png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "pdf",
            "zip", "tar", "gz", "jar", "apk", "aab", "so", "dll", "exe",
            "class", "dex", "ttf", "otf", "woff", "woff2", "mp3", "mp4", "wav", "keystore", "jks"
        )
    }

    fun parseGitHubRepo(rawUrl: String): ParsedGitHubUrl {
        val trimmed = rawUrl.trim().removeSuffix("/")
        val uri = URI(trimmed)
        require(uri.scheme.equals("https", ignoreCase = true)) { "Only secure HTTPS GitHub URLs are supported." }
        require(uri.host.equals("github.com", ignoreCase = true)) { "Remote host must be github.com (e.g., https://github.com/owner/repo)." }
        val parts = uri.path.trim('/').split('/').filter { it.isNotEmpty() }
        require(parts.size >= 2) { "Expected GitHub URL format: https://github.com/<owner>/<repo>" }
        val owner = parts[0]
        val repo = parts[1].removeSuffix(".git")
        require(Regex("^[A-Za-z0-9._-]+$").matches(owner) && Regex("^[A-Za-z0-9._-]+$").matches(repo)) {
            "Invalid GitHub repository owner or name."
        }
        val embeddedToken = uri.userInfo?.let { info ->
            if (':' in info) info.substringAfter(':').takeIf { it.isNotBlank() } else info.takeIf { it.isNotBlank() }
        }
        return ParsedGitHubUrl(
            owner = owner,
            repo = repo,
            cleanUrl = "https://github.com/$owner/$repo",
            embeddedToken = embeddedToken
        )
    }

    private class GitApiHttpException(val code: Int, message: String) : IllegalStateException(message)

    private fun githubRequest(method: String, apiUrl: String, token: String, body: String? = null): String {
        val uri = URI(apiUrl)
        require(uri.scheme == "https" && uri.host == "api.github.com") { "Blocked non-GitHub API request" }

        val reqBody = when {
            body != null -> body.toRequestBody(jsonMediaType)
            method in setOf("POST", "PUT", "PATCH") -> "{}".toRequestBody(jsonMediaType)
            else -> null
        }

        val reqBuilder = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "CodeMob-Android-IDE")

        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${token.trim()}")
        }

        when (method.uppercase()) {
            "GET" -> reqBuilder.get()
            "POST" -> reqBuilder.post(reqBody!!)
            "PUT" -> reqBuilder.put(reqBody!!)
            "PATCH" -> reqBuilder.patch(reqBody!!)
            "DELETE" -> if (reqBody != null) reqBuilder.delete(reqBody) else reqBuilder.delete()
            else -> reqBuilder.method(method.uppercase(), reqBody)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = try {
                    JSONObject(text).optString("message", "HTTP ${resp.code}")
                } catch (_: Exception) {
                    "HTTP ${resp.code}"
                }
                if (resp.code == 401 || (resp.code == 403 && method.uppercase() != "GET")) {
                    throw GitAuthRequiredException("GitHub authentication failed (${resp.code}): $msg. Ensure your token has repo/Contents write permission.")
                }
                throw GitApiHttpException(resp.code, "GitHub API error (${resp.code}): $msg")
            }
            return text
        }
    }

    // ---------------------------------------------------------
    // Diff Helpers
    // ---------------------------------------------------------
    suspend fun getFileDiff(relativePath: String): List<DiffLine> = withContext(Dispatchers.IO) {
        val head = getHeadSnapshot()
        val oldText = head[relativePath] ?: ""
        val newText = if (workspace.fileExists(relativePath)) workspace.readFile(relativePath) else ""
        buildUnifiedDiff(oldText, newText)
    }

    fun buildUnifiedDiff(oldText: String, newText: String): List<DiffLine> {
        val a = if (oldText.isEmpty()) emptyList() else oldText.lines()
        val b = if (newText.isEmpty()) emptyList() else newText.lines()
        val m = a.size
        val n = b.size

        if (m * n > 200_000) {
            val out = mutableListOf<DiffLine>()
            val maxLen = maxOf(m, n)
            for (i in 0 until maxLen) {
                val l = a.getOrNull(i)
                val r = b.getOrNull(i)
                if (l == r && l != null) out.add(DiffLine(DiffLineType.CONTEXT, i + 1, i + 1, l))
                else {
                    if (l != null) out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, l))
                    if (r != null) out.add(DiffLine(DiffLineType.ADDED, null, i + 1, r))
                }
            }
            return out
        }

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                a[i] == b[j] -> { out.add(DiffLine(DiffLineType.CONTEXT, i + 1, j + 1, a[i])); i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> { out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, a[i])); i++ }
                else -> { out.add(DiffLine(DiffLineType.ADDED, null, j + 1, b[j])); j++ }
            }
        }
        while (i < m) { out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, a[i])); i++ }
        while (j < n) { out.add(DiffLine(DiffLineType.ADDED, null, j + 1, b[j])); j++ }
        return out
    }

    private fun countDiffStats(oldText: String, newText: String): Pair<Int, Int> {
        val lines = buildUnifiedDiff(oldText, newText)
        return lines.count { it.type == DiffLineType.ADDED } to lines.count { it.type == DiffLineType.REMOVED }
    }

    private fun encodeSnapshot(map: Map<String, String>): String {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        return obj.toString()
    }

    fun decodeSnapshot(json: String): Map<String, String> {
        if (json.isBlank()) return emptyMap()
        val obj = JSONObject(json)
        val map = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.optString(k, "")
        }
        return map
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
