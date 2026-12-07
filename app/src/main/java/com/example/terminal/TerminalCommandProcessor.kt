package com.example.terminal

import com.example.data.workspace.WorkspaceFileManager
import com.example.engine.BufferedExecutionIO
import com.example.engine.CodeExecutionEngine
import com.example.git.DiffLineType
import com.example.git.GitAuthRequiredException
import com.example.git.GitControlEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TerminalLineKind { COMMAND, STDOUT, STDERR, SUCCESS, INFO, STDIN_ECHO }

data class TerminalEntry(
    val id: Long,
    val text: String,
    val kind: TerminalLineKind
)

data class TerminalCommandOutcome(
    val newWorkingDir: String,
    val clearRequested: Boolean = false,
    val workspaceMutated: Boolean = false,
    val gitMutated: Boolean = false,
    val workspaceSwitched: Boolean = false,
    val updatedGitAuthor: String? = null,
    val updatedGitToken: String? = null,
    val clearGitToken: Boolean = false
)

class TerminalCommandProcessor(
    private val workspace: WorkspaceFileManager,
    private val gitEngine: GitControlEngine,
    private val executionEngine: CodeExecutionEngine
) {
    private var seq = 500L
    private fun nextEntry(text: String, kind: TerminalLineKind) = TerminalEntry(seq++, text, kind)

    suspend fun runCommand(
        rawInput: String,
        cwd: String,
        gitAuthor: String,
        gitToken: String,
        onLiveOutput: (TerminalEntry) -> Unit,
        promptTerminalInput: suspend (prompt: String, maskEcho: Boolean) -> String,
        interactiveIoFactory: () -> BufferedExecutionIO
    ): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return@withContext TerminalCommandOutcome(cwd)

        fun emit(text: String, kind: TerminalLineKind) {
            onLiveOutput(nextEntry(text, kind))
        }

        val wsName = workspace.workspaceDisplayName
        val promptPrefix = if (cwd.isEmpty()) "~/$wsName $" else "~/$wsName/$cwd $"
        emit("$promptPrefix $trimmed", TerminalLineKind.COMMAND)

        val tokens = splitArgs(trimmed)
        val cmd = tokens.firstOrNull()?.lowercase() ?: return@withContext TerminalCommandOutcome(cwd)
        val args = tokens.drop(1)

        var nextCwd = cwd
        var mutatedFs = false
        var mutatedGit = false
        var switchedWorkspace = false
        var newAuthor: String? = null
        var newToken: String? = null
        var clearToken = false

        when (cmd) {
            "clear", "cls" -> return@withContext TerminalCommandOutcome(cwd, clearRequested = true)

            "help" -> {
                emit("CodeMob Terminal — Available Commands:", TerminalLineKind.INFO)
                emit("  Files:    ls [dir], cd <dir>, pwd, cat <file>, touch <file>, mkdir <dir>, rm <path>", TerminalLineKind.STDOUT)
                emit("  Runners:  python, node, java, gcc/crun, g++/cpp, csharp/dotnet, lua, sql, sh <file>", TerminalLineKind.STDOUT)
                emit("  Git:      Type 'git help' for full Git command instructions & real-time GitHub sync.", TerminalLineKind.STDOUT)
            }

            "pwd" -> emit(if (cwd.isEmpty()) "/$wsName" else "/$wsName/$cwd", TerminalLineKind.STDOUT)

            "uname" -> emit("CodeMob IDE (Android Native Shell)", TerminalLineKind.STDOUT)

            "date" -> {
                val fmt = SimpleDateFormat("EEE MMM dd HH:mm:ss z yyyy", Locale.getDefault())
                emit(fmt.format(Date()), TerminalLineKind.STDOUT)
            }

            "echo" -> emit(args.joinToString(" "), TerminalLineKind.STDOUT)

            "ls", "dir" -> {
                val target = resolveRel(cwd, args.firstOrNull() ?: "")
                val items = workspace.listDirectory(target)
                if (items.isEmpty()) {
                    val hint = if (!workspace.hasMountedDirectory) {
                        "(no device folder open — open a folder in Explorer or run 'git clone <url>')"
                    } else "(empty directory)"
                    emit(hint, TerminalLineKind.INFO)
                } else {
                    val formatted = items.joinToString("   ") { node ->
                        if (node.isDirectory) "${node.name}/" else node.name
                    }
                    emit(formatted, TerminalLineKind.STDOUT)
                }
            }

            "cd" -> {
                val dest = args.firstOrNull() ?: ""
                if (dest.isEmpty() || dest == "~" || dest == "/") {
                    nextCwd = ""
                } else if (dest == "..") {
                    nextCwd = cwd.substringBeforeLast('/', "")
                } else {
                    val candidate = resolveRel(cwd, dest)
                    if (workspace.fileExists(candidate)) nextCwd = candidate
                    else emit("cd: no such directory: $dest", TerminalLineKind.STDERR)
                }
            }

            "cat", "type" -> {
                val fileArg = args.firstOrNull()
                if (fileArg == null) {
                    emit("usage: cat <file>", TerminalLineKind.STDERR)
                } else {
                    val path = resolveRel(cwd, fileArg)
                    if (workspace.fileExists(path)) {
                        workspace.readFile(path).lines().forEach { emit(it, TerminalLineKind.STDOUT) }
                    } else {
                        emit("cat: $fileArg: No such file", TerminalLineKind.STDERR)
                    }
                }
            }

            "touch" -> {
                val fileArg = args.firstOrNull()
                if (fileArg == null) emit("usage: touch <filename>", TerminalLineKind.STDERR)
                else {
                    val path = resolveRel(cwd, fileArg)
                    workspace.createFile(path, "").fold(
                        onSuccess = { mutatedFs = true; emit("Created $it", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("touch: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "mkdir" -> {
                val dirArg = args.firstOrNull()
                if (dirArg == null) emit("usage: mkdir <folder>", TerminalLineKind.STDERR)
                else {
                    val path = resolveRel(cwd, dirArg)
                    workspace.createFolder(path).fold(
                        onSuccess = { mutatedFs = true; emit("Created directory $it/", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("mkdir: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "rm" -> {
                val targetArg = args.firstOrNull()
                if (targetArg == null) emit("usage: rm <path>", TerminalLineKind.STDERR)
                else {
                    val path = resolveRel(cwd, targetArg)
                    workspace.deleteNode(path).fold(
                        onSuccess = { mutatedFs = true; emit("Removed $path", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("rm: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "python", "python3", "node", "js", "java", "gcc", "clang", "crun", "g++", "cpp", "csharp", "dotnet", "lua", "sql" -> {
                val fileArg = args.lastOrNull { !it.startsWith("-") }
                if (fileArg == null) {
                    emit("usage: $cmd <file>", TerminalLineKind.STDERR)
                } else {
                    val path = resolveRel(cwd, fileArg)
                    if (!workspace.fileExists(path)) {
                        emit("$cmd: file not found '$path'", TerminalLineKind.STDERR)
                    } else {
                        val code = workspace.readFile(path)
                        val io = interactiveIoFactory()
                        val res = executionEngine.execute(path, code, io)
                        val statusKind = if (res.exitCode == 0) TerminalLineKind.SUCCESS else TerminalLineKind.STDERR
                        emit("[${res.engineName}] Exited with code ${res.exitCode} in ${res.durationMs}ms", statusKind)
                    }
                }
            }

            "sh", "bash" -> {
                val fileArg = args.firstOrNull()
                if (fileArg == null) {
                    emit("usage: sh <script.sh>", TerminalLineKind.STDERR)
                } else {
                    val path = resolveRel(cwd, fileArg)
                    if (!workspace.fileExists(path)) {
                        emit("sh: script not found '$path'", TerminalLineKind.STDERR)
                    } else {
                        val lines = workspace.readFile(path).lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }
                        var curDir = nextCwd
                        for (line in lines) {
                            val sub = runCommand(
                                rawInput = line,
                                cwd = curDir,
                                gitAuthor = gitAuthor,
                                gitToken = gitToken,
                                onLiveOutput = onLiveOutput,
                                promptTerminalInput = promptTerminalInput,
                                interactiveIoFactory = interactiveIoFactory
                            )
                            curDir = sub.newWorkingDir
                            if (sub.workspaceMutated) mutatedFs = true
                            if (sub.gitMutated) mutatedGit = true
                        }
                        nextCwd = curDir
                    }
                }
            }

            "git" -> {
                val gitRes = handleGitCommand(
                    args = args,
                    cwd = cwd,
                    author = gitAuthor,
                    token = gitToken,
                    emit = ::emit,
                    promptTerminalInput = promptTerminalInput
                )
                if (gitRes.mutated) { mutatedGit = true; mutatedFs = true }
                if (gitRes.workspaceSwitched) { switchedWorkspace = true; nextCwd = "" }
                newAuthor = gitRes.updatedAuthor
                newToken = gitRes.updatedToken
                clearToken = gitRes.clearToken
            }

            else -> emit("codemob-sh: command not found: $cmd (type 'help' or 'git help')", TerminalLineKind.STDERR)
        }

        TerminalCommandOutcome(
            newWorkingDir = nextCwd,
            workspaceMutated = mutatedFs,
            gitMutated = mutatedGit,
            workspaceSwitched = switchedWorkspace,
            updatedGitAuthor = newAuthor,
            updatedGitToken = newToken,
            clearGitToken = clearToken
        )
    }

    private data class GitCmdResult(
        val mutated: Boolean = false,
        val workspaceSwitched: Boolean = false,
        val updatedAuthor: String? = null,
        val updatedToken: String? = null,
        val clearToken: Boolean = false
    )

    private fun emitGitHelp(topic: String?, emit: (String, TerminalLineKind) -> Unit) {
        when (topic?.lowercase()) {
            "init" -> {
                emit("git init [-b <branch>]", TerminalLineKind.INFO)
                emit("  Initializes a live Git repository in the currently open device folder.", TerminalLineKind.STDOUT)
            }
            "clone" -> {
                emit("git clone <https://github.com/owner/repo>", TerminalLineKind.INFO)
                emit("  Clones a GitHub repo directly into device Download/CodeMob/<repo>/ and opens it.", TerminalLineKind.STDOUT)
                emit("  Works on public repos with zero authentication.", TerminalLineKind.STDOUT)
            }
            "add" -> {
                emit("git add <file | .>", TerminalLineKind.INFO)
                emit("  Stages one file or all modified/new/deleted files (git add .) for commit.", TerminalLineKind.STDOUT)
            }
            "commit" -> {
                emit("git commit -m \"<message>\"  |  git commit -am \"<message>\"", TerminalLineKind.INFO)
                emit("  Saves a new commit snapshot of staged files (-am stages all changes first).", TerminalLineKind.STDOUT)
            }
            "push", "pull", "sync" -> {
                emit("git pull [origin] [branch]  |  git push [-u] [origin] [branch]  |  git sync", TerminalLineKind.INFO)
                emit("  pull: Fetches and merges latest files from GitHub without wiping unpushed local work.", TerminalLineKind.STDOUT)
                emit("  push: Uploads your committed snapshot live to GitHub and updates the branch ref.", TerminalLineKind.STDOUT)
                emit("  sync: Smart two-way sync — merges remote updates if any, then pushes local commits live to GitHub.", TerminalLineKind.STDOUT)
            }
            else -> {
                emit("CodeMob Git CLI — Complete Command Reference:", TerminalLineKind.INFO)
                emit("  Start & Clone:", TerminalLineKind.SUCCESS)
                emit("    git init [-b main]                 Initialize Git tracking in current device folder", TerminalLineKind.STDOUT)
                emit("    git clone https://github.com/u/r   Clone repo into device Download/CodeMob/<r>/", TerminalLineKind.STDOUT)
                emit("  Track & Commit:", TerminalLineKind.SUCCESS)
                emit("    git status                         Show staged, modified & untracked files", TerminalLineKind.STDOUT)
                emit("    git add .  |  git add <file>       Stage all or specific files", TerminalLineKind.STDOUT)
                emit("    git commit -m \"message\"            Commit staged changes (or -am to stage & commit)", TerminalLineKind.STDOUT)
                emit("    git diff [file]                    Show line-by-line working tree diff", TerminalLineKind.STDOUT)
                emit("    git reset [file]                   Unstage files", TerminalLineKind.STDOUT)
                emit("    git restore <file | .>             Revert uncommitted file changes", TerminalLineKind.STDOUT)
                emit("    git log                            View commit history", TerminalLineKind.STDOUT)
                emit("  Branching & Merging:", TerminalLineKind.SUCCESS)
                emit("    git branch [name | -d name]        List, create, or delete branches", TerminalLineKind.STDOUT)
                emit("    git checkout [-b] <branch>         Switch to or create & switch branch", TerminalLineKind.STDOUT)
                emit("    git merge <branch>                 Merge another branch into current branch", TerminalLineKind.STDOUT)
                emit("  GitHub Sync & Remotes:", TerminalLineKind.SUCCESS)
                emit("    git remote -v                      List connected remotes", TerminalLineKind.STDOUT)
                emit("    git remote add origin <url>        Connect a GitHub repository URL", TerminalLineKind.STDOUT)
                emit("    git fetch [origin]                 Fetch remote branch info from GitHub", TerminalLineKind.STDOUT)
                emit("    git pull [origin] [branch]         Pull latest files from GitHub", TerminalLineKind.STDOUT)
                emit("    git push [-u] [origin] [branch]    Push committed changes live to GitHub", TerminalLineKind.STDOUT)
                emit("    git sync [origin] [branch]         Two-way sync local commits & remote updates", TerminalLineKind.STDOUT)
                emit("    git config user.name \"Your Name\"   Set commit author name", TerminalLineKind.STDOUT)
                emit("    git config --unset credential.token Clear saved GitHub push credential", TerminalLineKind.STDOUT)
                emit("  Tip: Run 'git help <command>' for details on a specific command.", TerminalLineKind.INFO)
            }
        }
    }

    private suspend fun handleGitCommand(
        args: List<String>,
        cwd: String,
        author: String,
        token: String,
        emit: (String, TerminalLineKind) -> Unit,
        promptTerminalInput: suspend (prompt: String, maskEcho: Boolean) -> String
    ): GitCmdResult {
        val sub = args.firstOrNull()?.lowercase()
        val rest = args.drop(1)

        if (sub == null || sub == "help" || sub == "--help" || sub == "-h") {
            emitGitHelp(rest.firstOrNull(), emit)
            return GitCmdResult()
        }

        if (sub == "init") {
            val branch = if (rest.size >= 2 && rest[0] == "-b") rest[1] else "main"
            var ok = false
            gitEngine.initRepository(branch).fold(
                onSuccess = { ok = true; emit(it, TerminalLineKind.SUCCESS) },
                onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
            )
            return GitCmdResult(mutated = ok)
        }

        if (sub == "clone") {
            val url = rest.firstOrNull()
            if (url == null) {
                emit("usage: git clone https://github.com/<owner>/<repo>", TerminalLineKind.STDERR)
                return GitCmdResult()
            }
            var capturedToken: String? = null
            var switched = false
            gitEngine.cloneRepository(url, token, author) { progress ->
                emit(progress, TerminalLineKind.INFO)
            }.fold(
                onSuccess = { (msg, embeddedTok) ->
                    switched = true
                    capturedToken = embeddedTok
                    msg.lines().forEach { emit(it, TerminalLineKind.SUCCESS) }
                },
                onFailure = { err ->
                    if (err is GitAuthRequiredException) {
                        val entered = promptTerminalInput("Private repo requires a GitHub token. Paste token (or press Enter to cancel): ", true).trim()
                        if (entered.isNotEmpty()) {
                            gitEngine.cloneRepository(url, entered, author) { p -> emit(p, TerminalLineKind.INFO) }.fold(
                                onSuccess = { (msg, _) ->
                                    switched = true
                                    capturedToken = entered
                                    msg.lines().forEach { emit(it, TerminalLineKind.SUCCESS) }
                                },
                                onFailure = { retryErr -> emit("fatal: ${retryErr.message}", TerminalLineKind.STDERR) }
                            )
                        } else {
                            emit("Clone cancelled.", TerminalLineKind.INFO)
                        }
                    } else {
                        emit("fatal: ${err.message}", TerminalLineKind.STDERR)
                    }
                }
            )
            return GitCmdResult(mutated = switched, workspaceSwitched = switched, updatedToken = capturedToken)
        }

        if (sub == "config") {
            if (rest.firstOrNull() == "--unset" && rest.getOrNull(1) in setOf("token", "credential.token")) {
                emit("Cleared saved GitHub credential.", TerminalLineKind.SUCCESS)
                return GitCmdResult(clearToken = true)
            }
            val key = rest.getOrNull(0)
            val value = rest.drop(1).joinToString(" ")
            return when {
                key == "user.name" && value.isNotBlank() -> {
                    emit("Updated git user.name = $value", TerminalLineKind.SUCCESS)
                    GitCmdResult(updatedAuthor = value)
                }
                (key == "token" || key == "credential.token") && value.isNotBlank() -> {
                    emit("Saved GitHub credentials for push/sync.", TerminalLineKind.SUCCESS)
                    GitCmdResult(updatedToken = value)
                }
                else -> {
                    emit("usage: git config user.name \"Your Name\" | git config --unset credential.token", TerminalLineKind.INFO)
                    GitCmdResult()
                }
            }
        }

        if (!gitEngine.isInitialized()) {
            emit("fatal: not a git repository (or no device folder open).", TerminalLineKind.STDERR)
            emit("Hint: open a device folder and run 'git init', or run 'git clone <url>' — type 'git help' for all commands.", TerminalLineKind.INFO)
            return GitCmdResult()
        }

        var mutated = false
        var updatedTok: String? = null
        when (sub) {
            "status" -> {
                val repo = gitEngine.getRepo()
                val branchName = repo?.currentBranch ?: "main"
                val changes = gitEngine.computeWorkingTreeStatus()
                emit("On branch $branchName", TerminalLineKind.INFO)
                if (changes.isEmpty()) {
                    emit("nothing to commit, working tree clean", TerminalLineKind.SUCCESS)
                } else {
                    val staged = changes.filter { it.isStaged }
                    val unstaged = changes.filter { !it.isStaged }
                    if (staged.isNotEmpty()) {
                        emit("Changes to be committed:", TerminalLineKind.SUCCESS)
                        staged.forEach { emit("  ${it.changeType.name.lowercase()}: ${it.relativePath}", TerminalLineKind.SUCCESS) }
                    }
                    if (unstaged.isNotEmpty()) {
                        emit("Untracked / Unstaged changes (use 'git add .'):", TerminalLineKind.STDERR)
                        unstaged.forEach { emit("  ${it.changeType.name.lowercase()}: ${it.relativePath}", TerminalLineKind.STDOUT) }
                    }
                }
            }

            "add" -> {
                val target = rest.firstOrNull()
                if (target == null) {
                    emit("Nothing specified. Try 'git add .' or 'git add <file>'", TerminalLineKind.STDERR)
                } else if (target == "." || target == "-A" || target == "--all") {
                    gitEngine.stageAll().fold(
                        onSuccess = { mutated = true; emit("Staged $it file(s).", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                    )
                } else {
                    val path = resolveRel(cwd, target)
                    gitEngine.stageFile(path).fold(
                        onSuccess = { mutated = true; emit("Staged $path", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "reset" -> {
                val target = rest.firstOrNull()
                if (target == null) {
                    gitEngine.resetStaged().fold(
                        onSuccess = { mutated = true; emit("Unstaged $it file(s).", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                } else {
                    gitEngine.unstageFile(resolveRel(cwd, target))
                    mutated = true
                    emit("Unstaged $target", TerminalLineKind.SUCCESS)
                }
            }

            "restore" -> {
                val target = rest.firstOrNull()
                if (target == null) emit("usage: git restore <file | .>", TerminalLineKind.STDERR)
                else if (target == ".") {
                    gitEngine.discardAllChanges().fold(
                        onSuccess = { mutated = true; emit("Reverted $it file(s).", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                } else {
                    gitEngine.discardFileChanges(resolveRel(cwd, target)).fold(
                        onSuccess = { mutated = true; emit("Restored $target", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "commit" -> {
                val stageFirst = rest.any { it == "-am" || it == "-a" }
                val mIdx = rest.indexOfFirst { it == "-m" || it == "-am" }
                val msg = if (mIdx >= 0 && mIdx + 1 < rest.size) rest.subList(mIdx + 1, rest.size).joinToString(" ") else ""
                if (msg.isBlank()) {
                    emit("usage: git commit -m \"commit message\"  (or git commit -am \"message\")", TerminalLineKind.STDERR)
                } else {
                    if (stageFirst) {
                        gitEngine.stageAll()
                    }
                    gitEngine.commit(msg, author).fold(
                        onSuccess = {
                            mutated = true
                            emit("[${it.branchName} ${it.shortHash}] ${it.message}", TerminalLineKind.SUCCESS)
                            emit(" ${it.changedSummary}", TerminalLineKind.INFO)
                        },
                        onFailure = { emit("error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "branch" -> {
                if (rest.isEmpty()) {
                    val branches = gitEngine.getBranches()
                    for (b in branches) {
                        val prefix = if (b.isCurrent) "* " else "  "
                        val hash = b.headCommitId.take(7).ifEmpty { "unborn" }
                        emit("$prefix${b.name} ($hash)", if (b.isCurrent) TerminalLineKind.SUCCESS else TerminalLineKind.STDOUT)
                    }
                } else if ((rest[0] == "-d" || rest[0] == "-D") && rest.size >= 2) {
                    gitEngine.deleteBranch(rest[1]).fold(
                        onSuccess = { mutated = true; emit("Deleted branch '${rest[1]}'", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                } else {
                    gitEngine.createBranch(rest[0], switchImmediately = false).fold(
                        onSuccess = { mutated = true; emit("Created branch '${it.name}'", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "checkout", "switch" -> {
                if (rest.size >= 2 && (rest[0] == "-b" || rest[0] == "-c")) {
                    gitEngine.createBranch(rest[1], switchImmediately = true).fold(
                        onSuccess = { mutated = true; emit("Switched to a new branch '${it.name}'", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                    )
                } else if (rest.isNotEmpty()) {
                    gitEngine.checkoutBranch(rest[0]).fold(
                        onSuccess = { mutated = true; emit("Switched to branch '$it'", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                } else {
                    emit("usage: git checkout [-b] <branch>", TerminalLineKind.STDERR)
                }
            }

            "merge" -> {
                val src = rest.firstOrNull()
                if (src == null) emit("usage: git merge <branch>", TerminalLineKind.STDERR)
                else {
                    gitEngine.mergeBranch(src, author).fold(
                        onSuccess = { mutated = true; emit("Merge commit [${it.shortHash}] ${it.message}", TerminalLineKind.SUCCESS) },
                        onFailure = { emit("merge error: ${it.message}", TerminalLineKind.STDERR) }
                    )
                }
            }

            "remote" -> {
                val rSub = rest.firstOrNull()
                when {
                    rSub == null || rSub == "-v" -> {
                        val remotes = gitEngine.getRemotes()
                        if (remotes.isEmpty()) emit("(no remotes configured — use 'git remote add origin https://github.com/owner/repo')", TerminalLineKind.INFO)
                        else remotes.forEach { emit("${it.name}\t${it.url}", TerminalLineKind.STDOUT) }
                    }
                    rSub == "add" && rest.size >= 3 -> {
                        gitEngine.addRemote(rest[1], rest[2]).fold(
                            onSuccess = { (remote, embeddedTok) ->
                                mutated = true
                                updatedTok = embeddedTok
                                emit("Added remote '${remote.name}' -> ${remote.url}", TerminalLineKind.SUCCESS)
                            },
                            onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                        )
                    }
                    (rSub == "remove" || rSub == "rm") && rest.size >= 2 -> {
                        gitEngine.removeRemote(rest[1]).fold(
                            onSuccess = { mutated = true; emit("Removed remote '${rest[1]}'", TerminalLineKind.SUCCESS) },
                            onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                        )
                    }
                    else -> emit("usage: git remote [-v | add <name> <url> | remove <name>]", TerminalLineKind.STDERR)
                }
            }

            "fetch" -> {
                val rName = rest.firstOrNull() ?: "origin"
                gitEngine.fetchRemote(rName, token).fold(
                    onSuccess = { emit(it, TerminalLineKind.SUCCESS) },
                    onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                )
            }

            "pull" -> {
                val rName = rest.getOrNull(0) ?: "origin"
                val br = rest.getOrNull(1)
                gitEngine.pullFromRemote(rName, br, token, author) { progress ->
                    emit(progress, TerminalLineKind.INFO)
                }.fold(
                    onSuccess = { mutated = true; it.lines().forEach { l -> emit(l, TerminalLineKind.SUCCESS) } },
                    onFailure = { emit("fatal: ${it.message}", TerminalLineKind.STDERR) }
                )
            }

            "push" -> {
                val cleanArgs = rest.filterNot { it == "-u" || it == "--set-upstream" || it == "-f" || it == "--force" }
                val rName = cleanArgs.getOrNull(0) ?: "origin"
                val br = cleanArgs.getOrNull(1)
                val (ok, tok) = runWithInlineAuth(
                    existingToken = token,
                    emit = emit,
                    promptTerminalInput = promptTerminalInput
                ) { activeToken ->
                    gitEngine.pushToRemote(rName, br, activeToken) { progress ->
                        emit(progress, TerminalLineKind.INFO)
                    }
                }
                if (ok) mutated = true
                if (tok != null) updatedTok = tok
            }

            "sync" -> {
                val rName = rest.getOrNull(0) ?: "origin"
                val br = rest.getOrNull(1)
                val (ok, tok) = runWithInlineAuth(
                    existingToken = token,
                    emit = emit,
                    promptTerminalInput = promptTerminalInput
                ) { activeToken ->
                    gitEngine.syncWithRemote(rName, br, activeToken, author) { progress ->
                        emit(progress, TerminalLineKind.INFO)
                    }
                }
                if (ok) mutated = true
                if (tok != null) updatedTok = tok
            }

            "log" -> {
                val commits = gitEngine.getCommits().take(15)
                if (commits.isEmpty()) {
                    emit("Your current branch does not have any commits yet.", TerminalLineKind.INFO)
                } else {
                    val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.getDefault())
                    for (c in commits) {
                        emit("${c.shortHash} (${c.branchName}) ${c.message} — ${c.author}, ${fmt.format(Date(c.timestamp))}", TerminalLineKind.STDOUT)
                    }
                }
            }

            "diff" -> {
                val file = rest.firstOrNull()?.let { resolveRel(cwd, it) }
                val targets = if (file != null) listOf(file) else gitEngine.computeWorkingTreeStatus().map { it.relativePath }.distinct()
                if (targets.isEmpty()) {
                    emit("No working tree differences.", TerminalLineKind.INFO)
                } else {
                    for (t in targets) {
                        emit("--- a/$t", TerminalLineKind.INFO)
                        emit("+++ b/$t", TerminalLineKind.INFO)
                        gitEngine.getFileDiff(t).filter { it.type != DiffLineType.CONTEXT }.take(40).forEach { d ->
                            val prefix = if (d.type == DiffLineType.ADDED) "+" else "-"
                            val kind = if (d.type == DiffLineType.ADDED) TerminalLineKind.SUCCESS else TerminalLineKind.STDERR
                            emit("$prefix ${d.text}", kind)
                        }
                    }
                }
            }

            else -> emit("git: '$sub' is not a recognized git command. Type 'git help' for full instructions.", TerminalLineKind.STDERR)
        }
        return GitCmdResult(mutated = mutated, updatedToken = updatedTok)
    }

    private suspend fun runWithInlineAuth(
        existingToken: String,
        emit: (String, TerminalLineKind) -> Unit,
        promptTerminalInput: suspend (prompt: String, maskEcho: Boolean) -> String,
        operation: suspend (String) -> Result<String>
    ): Pair<Boolean, String?> {
        val firstAttempt = operation(existingToken)
        firstAttempt.fold(
            onSuccess = { msg ->
                msg.lines().forEach { emit(it, TerminalLineKind.SUCCESS) }
                return true to null
            },
            onFailure = { err ->
                if (err is GitAuthRequiredException) {
                    emit(err.message ?: "GitHub requires authentication to push.", TerminalLineKind.INFO)
                    val entered = promptTerminalInput(
                        "Paste GitHub write token (github.com/settings/tokens, repo/Contents access) or press Enter to cancel:",
                        true
                    ).trim()
                    if (entered.isEmpty()) {
                        emit("Operation cancelled.", TerminalLineKind.INFO)
                        return false to null
                    }
                    operation(entered).fold(
                        onSuccess = { msg ->
                            msg.lines().forEach { emit(it, TerminalLineKind.SUCCESS) }
                            return true to entered
                        },
                        onFailure = { retryErr ->
                            emit("fatal: ${retryErr.message}", TerminalLineKind.STDERR)
                            return false to null
                        }
                    )
                } else {
                    emit("fatal: ${err.message}", TerminalLineKind.STDERR)
                    return false to null
                }
            }
        )
    }

    private fun resolveRel(cwd: String, arg: String): String {
        val clean = arg.trim().trimStart('/')
        if (clean.isEmpty()) return cwd
        if (cwd.isEmpty()) return clean
        return "$cwd/$clean"
    }

    private fun splitArgs(input: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuote: Char? = null
        for (ch in input) {
            when {
                inQuote != null -> if (ch == inQuote) inQuote = null else cur.append(ch)
                ch == '"' || ch == '\'' -> inQuote = ch
                ch.isWhitespace() -> if (cur.isNotEmpty()) { result.add(cur.toString()); cur.clear() }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }
}
