package com.example.terminal

import com.example.data.db.ExtensionPackEntity
import com.example.data.workspace.WorkspaceFileManager
import com.example.engine.BufferedExecutionIO
import com.example.engine.CodeExecutionEngine
import com.example.git.DiffLineType
import com.example.git.GitControlEngine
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
    val entries: List<TerminalEntry>,
    val newWorkingDir: String,
    val clearRequested: Boolean = false,
    val workspaceMutated: Boolean = false,
    val gitMutated: Boolean = false,
    val updatedGitAuthor: String? = null,
    val updatedGitToken: String? = null
)

class TerminalCommandProcessor(
    private val workspace: WorkspaceFileManager,
    private val gitEngine: GitControlEngine,
    private val executionEngine: CodeExecutionEngine
) {
    private var seq = 500L
    private fun entry(text: String, kind: TerminalLineKind) = TerminalEntry(seq++, text, kind)

    suspend fun runCommand(
        rawInput: String,
        cwd: String,
        installedExtensions: List<ExtensionPackEntity>,
        allExtensions: List<ExtensionPackEntity>,
        gitAuthor: String,
        gitToken: String,
        interactiveIoFactory: () -> BufferedExecutionIO
    ): TerminalCommandOutcome {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return TerminalCommandOutcome(emptyList(), cwd)

        val wsName = workspace.workspaceDisplayName
        val promptPrefix = if (cwd.isEmpty()) "~/$wsName $" else "~/$wsName/$cwd $"
        val out = mutableListOf(entry("$promptPrefix $trimmed", TerminalLineKind.COMMAND))
        val tokens = splitArgs(trimmed)
        val cmd = tokens.firstOrNull()?.lowercase() ?: return TerminalCommandOutcome(out, cwd)
        val args = tokens.drop(1)

        var nextCwd = cwd
        var mutatedFs = false
        var mutatedGit = false
        var newAuthor: String? = null
        var newToken: String? = null

        when (cmd) {
            "clear", "cls" -> return TerminalCommandOutcome(emptyList(), cwd, clearRequested = true)

            "help" -> {
                out.add(entry("CodeMob Terminal — Available Commands:", TerminalLineKind.INFO))
                out.add(entry("  Files:    ls [dir], cd <dir>, pwd, cat <file>, touch <file>, mkdir <dir>, rm <path>", TerminalLineKind.STDOUT))
                out.add(entry("  Runners:  python, node, java, gcc/crun, g++/cpp, csharp/dotnet, lua, sql, sh <file>", TerminalLineKind.STDOUT))
                out.add(entry("  Git:      git init | status | add <. | file> | reset | restore <file> | commit -m \"msg\"", TerminalLineKind.STDOUT))
                out.add(entry("            git branch [-d] [name] | checkout [-b] <br> | merge <br> | log | diff", TerminalLineKind.STDOUT))
                out.add(entry("            git remote [-v | add <name> <url> | remove <name>] | fetch | pull | push | clone <url>", TerminalLineKind.STDOUT))
                out.add(entry("            git config user.name \"Name\" | git config token <PAT>", TerminalLineKind.STDOUT))
            }

            "pwd" -> out.add(entry(if (cwd.isEmpty()) "/$wsName" else "/$wsName/$cwd", TerminalLineKind.STDOUT))

            "uname" -> out.add(entry("CodeMob IDE (Android Native Shell)", TerminalLineKind.STDOUT))

            "date" -> {
                val fmt = SimpleDateFormat("EEE MMM dd HH:mm:ss z yyyy", Locale.getDefault())
                out.add(entry(fmt.format(Date()), TerminalLineKind.STDOUT))
            }

            "echo" -> out.add(entry(args.joinToString(" "), TerminalLineKind.STDOUT))

            "ls", "dir" -> {
                val target = resolveRel(cwd, args.firstOrNull() ?: "")
                val items = workspace.listDirectory(target)
                if (items.isEmpty()) {
                    out.add(entry("(empty directory)", TerminalLineKind.INFO))
                } else {
                    val formatted = items.joinToString("   ") { node ->
                        if (node.isDirectory) "${node.name}/" else node.name
                    }
                    out.add(entry(formatted, TerminalLineKind.STDOUT))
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
                    else out.add(entry("cd: no such directory: $dest", TerminalLineKind.STDERR))
                }
            }

            "cat", "type" -> {
                val fileArg = args.firstOrNull()
                if (fileArg == null) {
                    out.add(entry("usage: cat <file>", TerminalLineKind.STDERR))
                } else {
                    val path = resolveRel(cwd, fileArg)
                    if (workspace.fileExists(path)) {
                        workspace.readFile(path).lines().forEach { out.add(entry(it, TerminalLineKind.STDOUT)) }
                    } else {
                        out.add(entry("cat: $fileArg: No such file", TerminalLineKind.STDERR))
                    }
                }
            }

            "touch" -> {
                val fileArg = args.firstOrNull()
                if (fileArg == null) out.add(entry("usage: touch <filename>", TerminalLineKind.STDERR))
                else {
                    val path = resolveRel(cwd, fileArg)
                    workspace.createFile(path, "").fold(
                        onSuccess = { mutatedFs = true; out.add(entry("Created $it", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("touch: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "mkdir" -> {
                val dirArg = args.firstOrNull()
                if (dirArg == null) out.add(entry("usage: mkdir <folder>", TerminalLineKind.STDERR))
                else {
                    val path = resolveRel(cwd, dirArg)
                    workspace.createFolder(path).fold(
                        onSuccess = { mutatedFs = true; out.add(entry("Created directory $it/", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("mkdir: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "rm" -> {
                val targetArg = args.firstOrNull()
                if (targetArg == null) out.add(entry("usage: rm <path>", TerminalLineKind.STDERR))
                else {
                    val path = resolveRel(cwd, targetArg)
                    workspace.deleteNode(path).fold(
                        onSuccess = { mutatedFs = true; out.add(entry("Removed $path", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("rm: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "python", "python3", "node", "js", "java", "gcc", "clang", "crun", "g++", "cpp", "csharp", "dotnet", "lua", "sql" -> {
                val fileArg = args.lastOrNull { !it.startsWith("-") }
                if (fileArg == null) {
                    out.add(entry("usage: $cmd <file>", TerminalLineKind.STDERR))
                } else {
                    val path = resolveRel(cwd, fileArg)
                    if (!workspace.fileExists(path)) {
                        out.add(entry("$cmd: file not found '$path'", TerminalLineKind.STDERR))
                    } else {
                        val code = workspace.readFile(path)
                        val io = interactiveIoFactory()
                        val res = executionEngine.execute(path, code, io, installedExtensions, allExtensions)
                        val statusKind = if (res.exitCode == 0) TerminalLineKind.SUCCESS else TerminalLineKind.STDERR
                        out.add(entry("[${res.engineName}] Exited with code ${res.exitCode} in ${res.durationMs}ms", statusKind))
                    }
                }
            }

            "sh", "bash" -> {
                val fileArg = args.firstOrNull()
                if (fileArg == null) {
                    out.add(entry("usage: sh <script.sh>", TerminalLineKind.STDERR))
                } else {
                    val path = resolveRel(cwd, fileArg)
                    if (!workspace.fileExists(path)) {
                        out.add(entry("sh: script not found '$path'", TerminalLineKind.STDERR))
                    } else {
                        val lines = workspace.readFile(path).lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }
                        var curDir = nextCwd
                        for (line in lines) {
                            val sub = runCommand(line, curDir, installedExtensions, allExtensions, gitAuthor, gitToken, interactiveIoFactory)
                            out.addAll(sub.entries.drop(1))
                            curDir = sub.newWorkingDir
                            if (sub.workspaceMutated) mutatedFs = true
                            if (sub.gitMutated) mutatedGit = true
                        }
                        nextCwd = curDir
                    }
                }
            }

            "git" -> {
                val gitRes = handleGitCommand(args, cwd, gitAuthor, gitToken)
                out.addAll(gitRes.entries)
                if (gitRes.mutated) { mutatedGit = true; mutatedFs = true }
                newAuthor = gitRes.updatedAuthor
                newToken = gitRes.updatedToken
            }

            else -> out.add(entry("codemob-sh: command not found: $cmd (type 'help' for commands)", TerminalLineKind.STDERR))
        }

        return TerminalCommandOutcome(
            entries = out,
            newWorkingDir = nextCwd,
            workspaceMutated = mutatedFs,
            gitMutated = mutatedGit,
            updatedGitAuthor = newAuthor,
            updatedGitToken = newToken
        )
    }

    private data class GitCmdResult(
        val entries: List<TerminalEntry>,
        val mutated: Boolean = false,
        val updatedAuthor: String? = null,
        val updatedToken: String? = null
    )

    private suspend fun handleGitCommand(args: List<String>, cwd: String, author: String, token: String): GitCmdResult {
        val out = mutableListOf<TerminalEntry>()
        val sub = args.firstOrNull()?.lowercase()
        val rest = args.drop(1)

        if (sub == null) {
            out.add(entry("usage: git <init|status|add|commit|branch|checkout|merge|log|diff|remote|fetch|pull|push|clone|config>", TerminalLineKind.INFO))
            return GitCmdResult(out)
        }

        if (sub == "init") {
            val branch = if (rest.size >= 2 && rest[0] == "-b") rest[1] else "main"
            gitEngine.initRepository(branch).fold(
                onSuccess = { out.add(entry(it, TerminalLineKind.SUCCESS)) },
                onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
            )
            return GitCmdResult(out, mutated = true)
        }

        if (sub == "clone") {
            val url = rest.firstOrNull()
            if (url == null) {
                out.add(entry("usage: git clone https://github.com/<owner>/<repo>", TerminalLineKind.STDERR))
                return GitCmdResult(out)
            }
            gitEngine.cloneRepository(url, token, author).fold(
                onSuccess = { out.add(entry(it, TerminalLineKind.SUCCESS)) },
                onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
            )
            return GitCmdResult(out, mutated = true)
        }

        if (sub == "config") {
            val key = rest.getOrNull(0)
            val value = rest.drop(1).joinToString(" ")
            return when {
                key == "user.name" && value.isNotBlank() -> {
                    out.add(entry("Updated git user.name = $value", TerminalLineKind.SUCCESS))
                    GitCmdResult(out, updatedAuthor = value)
                }
                key == "token" && value.isNotBlank() -> {
                    out.add(entry("Saved GitHub Personal Access Token for push/pull", TerminalLineKind.SUCCESS))
                    GitCmdResult(out, updatedToken = value)
                }
                else -> {
                    out.add(entry("usage: git config user.name \"Your Name\" | git config token <github_pat>", TerminalLineKind.INFO))
                    GitCmdResult(out)
                }
            }
        }

        // All remaining git commands require an initialized repository
        if (!gitEngine.isInitialized()) {
            out.add(entry("fatal: not a git repository (or any of the parent directories): .git", TerminalLineKind.STDERR))
            out.add(entry("Hint: run 'git init' followed by 'git add .' to start live tracking.", TerminalLineKind.INFO))
            return GitCmdResult(out)
        }

        var mutated = false
        when (sub) {
            "status" -> {
                val repo = gitEngine.getRepo()
                val branchName = repo?.currentBranch ?: "main"
                val changes = gitEngine.computeWorkingTreeStatus()
                out.add(entry("On branch $branchName", TerminalLineKind.INFO))
                if (changes.isEmpty()) {
                    out.add(entry("nothing to commit, working tree clean", TerminalLineKind.SUCCESS))
                } else {
                    val staged = changes.filter { it.isStaged }
                    val unstaged = changes.filter { !it.isStaged }
                    if (staged.isNotEmpty()) {
                        out.add(entry("Changes to be committed:", TerminalLineKind.SUCCESS))
                        staged.forEach { out.add(entry("  ${it.changeType.name.lowercase()}: ${it.relativePath}", TerminalLineKind.SUCCESS)) }
                    }
                    if (unstaged.isNotEmpty()) {
                        out.add(entry("Untracked / Unstaged changes (use 'git add .'):", TerminalLineKind.STDERR))
                        unstaged.forEach { out.add(entry("  ${it.changeType.name.lowercase()}: ${it.relativePath}", TerminalLineKind.STDOUT)) }
                    }
                }
            }

            "add" -> {
                val target = rest.firstOrNull()
                if (target == null) {
                    out.add(entry("Nothing specified. Try 'git add .' or 'git add <file>'", TerminalLineKind.STDERR))
                } else if (target == "." || target == "-A" || target == "--all") {
                    gitEngine.stageAll().fold(
                        onSuccess = { mutated = true; out.add(entry("Staged $it file(s).", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                } else {
                    val path = resolveRel(cwd, target)
                    gitEngine.stageFile(path).fold(
                        onSuccess = { mutated = true; out.add(entry("Staged $path", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "reset" -> {
                val target = rest.firstOrNull()
                if (target == null) {
                    gitEngine.resetStaged().fold(
                        onSuccess = { mutated = true; out.add(entry("Unstaged $it file(s).", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("error: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                } else {
                    gitEngine.unstageFile(resolveRel(cwd, target))
                    mutated = true
                    out.add(entry("Unstaged $target", TerminalLineKind.SUCCESS))
                }
            }

            "restore" -> {
                val target = rest.firstOrNull()
                if (target == null) out.add(entry("usage: git restore <file>", TerminalLineKind.STDERR))
                else {
                    gitEngine.discardFileChanges(resolveRel(cwd, target)).fold(
                        onSuccess = { mutated = true; out.add(entry("Restored $target", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("error: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "commit" -> {
                val mIdx = rest.indexOf("-m")
                val msg = if (mIdx >= 0 && mIdx + 1 < rest.size) rest.subList(mIdx + 1, rest.size).joinToString(" ") else ""
                if (msg.isBlank()) {
                    out.add(entry("usage: git commit -m \"commit message\"", TerminalLineKind.STDERR))
                } else {
                    gitEngine.commit(msg, author).fold(
                        onSuccess = {
                            mutated = true
                            out.add(entry("[${it.branchName} ${it.shortHash}] ${it.message}", TerminalLineKind.SUCCESS))
                            out.add(entry(" ${it.changedSummary}", TerminalLineKind.INFO))
                        },
                        onFailure = { out.add(entry("error: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "branch" -> {
                if (rest.isEmpty()) {
                    val branches = gitEngine.getBranches()
                    for (b in branches) {
                        val prefix = if (b.isCurrent) "* " else "  "
                        val hash = b.headCommitId.take(7).ifEmpty { "unborn" }
                        out.add(entry("$prefix${b.name} ($hash)", if (b.isCurrent) TerminalLineKind.SUCCESS else TerminalLineKind.STDOUT))
                    }
                } else if ((rest[0] == "-d" || rest[0] == "-D") && rest.size >= 2) {
                    gitEngine.deleteBranch(rest[1]).fold(
                        onSuccess = { mutated = true; out.add(entry("Deleted branch '${rest[1]}'", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("error: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                } else {
                    gitEngine.createBranch(rest[0], switchImmediately = false).fold(
                        onSuccess = { mutated = true; out.add(entry("Created branch '${it.name}'", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "checkout", "switch" -> {
                if (rest.size >= 2 && (rest[0] == "-b" || rest[0] == "-c")) {
                    gitEngine.createBranch(rest[1], switchImmediately = true).fold(
                        onSuccess = { mutated = true; out.add(entry("Switched to a new branch '${it.name}'", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                } else if (rest.isNotEmpty()) {
                    gitEngine.checkoutBranch(rest[0]).fold(
                        onSuccess = { mutated = true; out.add(entry("Switched to branch '$it'", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("error: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                } else {
                    out.add(entry("usage: git checkout [-b] <branch>", TerminalLineKind.STDERR))
                }
            }

            "merge" -> {
                val src = rest.firstOrNull()
                if (src == null) out.add(entry("usage: git merge <branch>", TerminalLineKind.STDERR))
                else {
                    gitEngine.mergeBranch(src, author).fold(
                        onSuccess = { mutated = true; out.add(entry("Merge commit [${it.shortHash}] ${it.message}", TerminalLineKind.SUCCESS)) },
                        onFailure = { out.add(entry("merge error: ${it.message}", TerminalLineKind.STDERR)) }
                    )
                }
            }

            "remote" -> {
                val rSub = rest.firstOrNull()
                when {
                    rSub == null || rSub == "-v" -> {
                        val remotes = gitEngine.getRemotes()
                        if (remotes.isEmpty()) out.add(entry("(no remotes configured — use 'git remote add origin https://github.com/user/repo')", TerminalLineKind.INFO))
                        else remotes.forEach { out.add(entry("${it.name}\t${it.url}", TerminalLineKind.STDOUT)) }
                    }
                    rSub == "add" && rest.size >= 3 -> {
                        gitEngine.addRemote(rest[1], rest[2]).fold(
                            onSuccess = { mutated = true; out.add(entry("Added remote '${it.name}' -> ${it.url}", TerminalLineKind.SUCCESS)) },
                            onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                        )
                    }
                    (rSub == "remove" || rSub == "rm") && rest.size >= 2 -> {
                        gitEngine.removeRemote(rest[1]).fold(
                            onSuccess = { mutated = true; out.add(entry("Removed remote '${rest[1]}'", TerminalLineKind.SUCCESS)) },
                            onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                        )
                    }
                    else -> out.add(entry("usage: git remote [-v | add <name> <url> | remove <name>]", TerminalLineKind.STDERR))
                }
            }

            "fetch" -> {
                val rName = rest.firstOrNull() ?: "origin"
                gitEngine.fetchRemote(rName, token).fold(
                    onSuccess = { out.add(entry(it, TerminalLineKind.SUCCESS)) },
                    onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                )
            }

            "pull" -> {
                val rName = rest.getOrNull(0) ?: "origin"
                val br = rest.getOrNull(1)
                gitEngine.pullFromRemote(rName, br, token, author).fold(
                    onSuccess = { mutated = true; out.add(entry(it, TerminalLineKind.SUCCESS)) },
                    onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                )
            }

            "push" -> {
                val cleanArgs = rest.filterNot { it == "-u" || it == "--set-upstream" }
                val rName = cleanArgs.getOrNull(0) ?: "origin"
                val br = cleanArgs.getOrNull(1)
                gitEngine.pushToRemote(rName, br, token).fold(
                    onSuccess = { mutated = true; out.add(entry(it, TerminalLineKind.SUCCESS)) },
                    onFailure = { out.add(entry("fatal: ${it.message}", TerminalLineKind.STDERR)) }
                )
            }

            "log" -> {
                val commits = gitEngine.getCommits().take(15)
                if (commits.isEmpty()) {
                    out.add(entry("Your current branch does not have any commits yet.", TerminalLineKind.INFO))
                } else {
                    val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.getDefault())
                    for (c in commits) {
                        out.add(entry("${c.shortHash} (${c.branchName}) ${c.message} — ${c.author}, ${fmt.format(Date(c.timestamp))}", TerminalLineKind.STDOUT))
                    }
                }
            }

            "diff" -> {
                val file = rest.firstOrNull()?.let { resolveRel(cwd, it) }
                val targets = if (file != null) listOf(file) else gitEngine.computeWorkingTreeStatus().map { it.relativePath }.distinct()
                if (targets.isEmpty()) {
                    out.add(entry("No working tree differences.", TerminalLineKind.INFO))
                } else {
                    for (t in targets) {
                        out.add(entry("--- a/$t", TerminalLineKind.INFO))
                        out.add(entry("+++ b/$t", TerminalLineKind.INFO))
                        gitEngine.getFileDiff(t).filter { it.type != DiffLineType.CONTEXT }.take(40).forEach { d ->
                            val prefix = if (d.type == DiffLineType.ADDED) "+" else "-"
                            val kind = if (d.type == DiffLineType.ADDED) TerminalLineKind.SUCCESS else TerminalLineKind.STDERR
                            out.add(entry("$prefix ${d.text}", kind))
                        }
                    }
                }
            }

            else -> out.add(entry("git: '$sub' is not a recognized git command. Try 'help'.", TerminalLineKind.STDERR))
        }
        return GitCmdResult(out, mutated = mutated)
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
