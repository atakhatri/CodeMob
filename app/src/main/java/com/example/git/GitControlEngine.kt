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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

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

class GitControlEngine(
    private val dao: IdeDao,
    private val workspace: WorkspaceFileManager
) {
    private val wsKey: String get() = workspace.workspaceKey

    suspend fun isInitialized(): Boolean = dao.getRepoOnce(wsKey) != null

    suspend fun getRepo(): GitRepoEntity? = dao.getRepoOnce(wsKey)

    suspend fun getBranches(): List<GitBranchEntity> = dao.getBranchesOnce(wsKey)

    suspend fun getCommits(): List<GitCommitEntity> = dao.getAllCommitsOnce(wsKey)

    suspend fun getRemotes(): List<GitRemoteEntity> = dao.getRemotesOnce(wsKey)

    suspend fun initRepository(defaultBranch: String = "main"): Result<String> = runCatching {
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
        val current = dao.getCurrentBranchOnce(wsKey) ?: return emptyMap()
        if (current.headCommitId.isBlank()) return emptyMap()
        val commit = dao.getCommitById(current.headCommitId) ?: return emptyMap()
        return decodeSnapshot(commit.snapshotJson)
    }

    suspend fun computeWorkingTreeStatus(): List<GitFileStatus> {
        if (!isInitialized()) return emptyList()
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
        return result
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
            stageFile(item.relativePath)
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

    suspend fun commit(message: String, author: String): Result<GitCommitEntity> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val cleanMsg = message.trim()
        require(cleanMsg.isNotEmpty()) { "Commit message cannot be empty" }
        val branch = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
        val staged = dao.getStagedFilesOnce(wsKey)
        require(staged.isNotEmpty()) { "Nothing staged to commit. Run 'git add .' or stage files first." }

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
            author = author.ifBlank { "Developer" },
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
            author = author.ifBlank { "Developer" },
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
    // Remotes & Real GitHub HTTPS Push / Pull / Fetch / Clone
    // ---------------------------------------------------------
    suspend fun addRemote(name: String, url: String): Result<GitRemoteEntity> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        require(cleanName.isNotEmpty()) { "Remote name cannot be empty" }
        parseGitHubRepo(cleanUrl) // validates https://github.com/owner/repo
        val entity = GitRemoteEntity(wsKey, cleanName, cleanUrl)
        dao.upsertRemote(entity)
        entity
    }

    suspend fun removeRemote(name: String): Result<Unit> = runCatching {
        require(isInitialized()) { "Not a git repository. Run 'git init' first." }
        dao.deleteRemote(wsKey, name.trim())
    }

    suspend fun fetchRemote(remoteName: String, token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            val remote = dao.getRemoteByName(wsKey, remoteName) ?: error("No such remote '$remoteName'")
            val (owner, repo) = parseGitHubRepo(remote.url)
            val branchesJson = githubRequest("GET", "https://api.github.com/repos/$owner/$repo/branches", token)
            val arr = JSONArray(branchesJson)
            val names = (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }
            "Fetched $remoteName ($owner/$repo): branches [${names.joinToString(", ")}]"
        }
    }

    suspend fun pullFromRemote(
        remoteName: String,
        branchOverride: String?,
        token: String,
        author: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            val remote = dao.getRemoteByName(wsKey, remoteName) ?: error("No such remote '$remoteName'. Add one via 'git remote add origin https://github.com/user/repo'")
            val (owner, repo) = parseGitHubRepo(remote.url)
            val currentBranch = dao.getCurrentBranchOnce(wsKey)?.name ?: "main"
            val branch = branchOverride?.takeIf { it.isNotBlank() } ?: currentBranch

            val refJson = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/ref/heads/$branch", token))
            val remoteCommitSha = refJson.getJSONObject("object").getString("sha")
            val commitObj = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/commits/$remoteCommitSha", token))
            val treeSha = commitObj.getJSONObject("tree").getString("sha")
            val treeObj = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/trees/$treeSha?recursive=1", token))
            val entries = treeObj.getJSONArray("tree")

            val pulledSnapshot = linkedMapOf<String, String>()
            var pulledFiles = 0
            for (i in 0 until entries.length()) {
                val item = entries.getJSONObject(i)
                if (item.optString("type") != "blob") continue
                val path = item.getString("path")
                val size = item.optLong("size", 0L)
                if (size > 200_000 || path.startsWith(".git/")) continue
                val blobSha = item.getString("sha")
                val blobJson = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/blobs/$blobSha", token))
                val contentB64 = blobJson.optString("content", "").replace("\n", "")
                val decoded = String(Base64.decode(contentB64, Base64.DEFAULT), Charsets.UTF_8)
                pulledSnapshot[path] = decoded
                workspace.writeFile(path, decoded)
                pulledFiles++
                if (pulledFiles >= 60) break
            }

            val commitMsg = commitObj.optString("message", "Pull from $remoteName/$branch").lines().first()
            val commitEntity = GitCommitEntity(
                id = remoteCommitSha,
                workspaceKey = wsKey,
                shortHash = remoteCommitSha.take(7),
                branchName = currentBranch,
                parentId = dao.getCurrentBranchOnce(wsKey)?.headCommitId?.ifBlank { null },
                message = commitMsg,
                author = author.ifBlank { owner },
                timestamp = System.currentTimeMillis(),
                snapshotJson = encodeSnapshot(pulledSnapshot),
                changedSummary = "Pulled $pulledFiles file(s) from $owner/$repo@$branch"
            )
            dao.insertCommit(commitEntity)
            dao.updateBranchHead(wsKey, currentBranch, remoteCommitSha)
            dao.clearStagedFiles(wsKey)
            "Pulled $pulledFiles file(s) from $owner/$repo ($branch @ ${remoteCommitSha.take(7)})"
        }
    }

    suspend fun pushToRemote(
        remoteName: String,
        branchOverride: String?,
        token: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInitialized()) { "Not a git repository. Run 'git init' first." }
            require(token.isNotBlank()) { "GitHub Personal Access Token required to push. Set it in Source Control -> Remote or Settings." }
            val remote = dao.getRemoteByName(wsKey, remoteName) ?: error("No such remote '$remoteName'")
            val (owner, repo) = parseGitHubRepo(remote.url)
            val current = dao.getCurrentBranchOnce(wsKey) ?: error("No active branch")
            require(current.headCommitId.isNotBlank()) { "No local commits yet. Stage & commit before pushing." }
            val localCommit = dao.getCommitById(current.headCommitId) ?: error("Local HEAD commit not found")
            val branch = branchOverride?.takeIf { it.isNotBlank() } ?: current.name
            val snapshot = decodeSnapshot(localCommit.snapshotJson)
            require(snapshot.isNotEmpty()) { "Nothing in commit snapshot to push." }

            // 1. Check remote branch ref (if exists) to get parent commit SHA
            val parentSha: String? = try {
                val refJson = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo/git/ref/heads/$branch", token))
                refJson.getJSONObject("object").getString("sha")
            } catch (_: Exception) {
                null
            }

            // 2. Create tree entries from snapshot
            val treeArray = JSONArray()
            for ((path, content) in snapshot) {
                val entry = JSONObject().apply {
                    put("path", path)
                    put("mode", "100644")
                    put("type", "blob")
                    put("content", content)
                }
                treeArray.put(entry)
            }
            val treePayload = JSONObject().put("tree", treeArray)
            val treeResp = JSONObject(
                githubRequest("POST", "https://api.github.com/repos/$owner/$repo/git/trees", token, treePayload.toString())
            )
            val newTreeSha = treeResp.getString("sha")

            // 3. Create remote commit
            val commitPayload = JSONObject().apply {
                put("message", localCommit.message)
                put("tree", newTreeSha)
                if (parentSha != null) put("parents", JSONArray().put(parentSha))
            }
            val commitResp = JSONObject(
                githubRequest("POST", "https://api.github.com/repos/$owner/$repo/git/commits", token, commitPayload.toString())
            )
            val newCommitSha = commitResp.getString("sha")

            // 4. Update or create branch ref on GitHub
            if (parentSha != null) {
                val patchBody = JSONObject().put("sha", newCommitSha).put("force", true).toString()
                githubRequest("PATCH", "https://api.github.com/repos/$owner/$repo/git/refs/heads/$branch", token, patchBody)
            } else {
                val createRefBody = JSONObject().put("ref", "refs/heads/$branch").put("sha", newCommitSha).toString()
                githubRequest("POST", "https://api.github.com/repos/$owner/$repo/git/refs", token, createRefBody)
            }
            "Pushed ${snapshot.size} file(s) to $owner/$repo ($branch -> ${newCommitSha.take(7)})"
        }
    }

    suspend fun cloneRepository(repoUrl: String, token: String, author: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (owner, repo) = parseGitHubRepo(repoUrl)
            val repoInfo = JSONObject(githubRequest("GET", "https://api.github.com/repos/$owner/$repo", token))
            val defaultBranch = repoInfo.optString("default_branch", "main")
            initRepository(defaultBranch).getOrThrow()
            addRemote("origin", repoUrl).getOrThrow()
            pullFromRemote("origin", defaultBranch, token, author).getOrThrow()
        }
    }

    fun parseGitHubRepo(rawUrl: String): Pair<String, String> {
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
        return owner to repo
    }

    private fun githubRequest(method: String, apiUrl: String, token: String, body: String? = null): String {
        val uri = URI(apiUrl)
        require(uri.scheme == "https" && uri.host == "api.github.com") { "Blocked non-GitHub API request" }
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") setRequestProperty("X-HTTP-Method-Override", "PATCH")
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CodeMob-Android-IDE")
            if (token.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${token.trim()}")
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                outputStream.bufferedWriter().use { it.write(body) }
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try { JSONObject(text).optString("message", "HTTP $code") } catch (_: Exception) { "HTTP $code" }
                error("GitHub API error ($code): $msg")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    // ---------------------------------------------------------
    // Diff Helpers
    // ---------------------------------------------------------
    suspend fun getFileDiff(relativePath: String): List<DiffLine> {
        val head = getHeadSnapshot()
        val oldText = head[relativePath] ?: ""
        val newText = if (workspace.fileExists(relativePath)) workspace.readFile(relativePath) else ""
        return buildUnifiedDiff(oldText, newText)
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
