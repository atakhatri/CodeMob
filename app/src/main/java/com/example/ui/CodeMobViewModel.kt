package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.db.CodeMobDatabase
import com.example.data.db.EditorSettingsEntity
import com.example.data.db.ExtensionPackEntity
import com.example.data.db.GitBranchEntity
import com.example.data.db.GitCommitEntity
import com.example.data.db.GitRemoteEntity
import com.example.data.db.KeyboardShortcutEntity
import com.example.data.workspace.WorkspaceFileManager
import com.example.data.workspace.WorkspaceNode
import com.example.engine.BufferedExecutionIO
import com.example.engine.CodeDiagnostic
import com.example.engine.CodeExecutionEngine
import com.example.engine.DiagnosticSeverity
import com.example.engine.DiagnosticsEngine
import com.example.engine.DocumentSymbol
import com.example.engine.LanguageProfile
import com.example.engine.LanguageRegistry
import com.example.git.DiffLine
import com.example.git.GitControlEngine
import com.example.git.GitFileStatus
import com.example.terminal.TerminalCommandProcessor
import com.example.terminal.TerminalEntry
import com.example.terminal.TerminalLineKind
import com.example.update.AppUpdateChecker
import com.example.update.ReleaseUpdateInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File

enum class SidebarSection { EXPLORER, GIT, EXTENSIONS, SETTINGS }
enum class BottomPanelTab { TERMINAL, PROBLEMS }

data class OpenFileTab(
    val relativePath: String,
    val fieldValue: TextFieldValue,
    val savedContent: String,
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList()
) {
    val fileName: String get() = relativePath.substringAfterLast('/')
    val isDirty: Boolean get() = fieldValue.text != savedContent
}

data class IdeUiState(
    val isReady: Boolean = false,
    val settings: EditorSettingsEntity = EditorSettingsEntity(),
    val shortcuts: List<KeyboardShortcutEntity> = emptyList(),
    val extensions: List<ExtensionPackEntity> = emptyList(),
    val workspaceName: String = "workspace",
    val isDeviceFolderMounted: Boolean = false,
    val workspaceNodes: List<WorkspaceNode> = emptyList(),
    val allFilePaths: List<String> = emptyList(),
    val expandedDirs: Set<String> = setOf("python", "javascript", "java", "c", "cpp", "csharp"),
    val openTabs: List<OpenFileTab> = emptyList(),
    val activeFilePath: String? = null,
    val activeLanguage: LanguageProfile = LanguageRegistry.resolveLanguage("main.py", emptyList()),
    val diagnostics: List<CodeDiagnostic> = emptyList(),
    val documentSymbols: List<DocumentSymbol> = emptyList(),
    val activeSymbol: DocumentSymbol? = null,
    val cursorLine: Int = 1,
    val cursorColumn: Int = 1,
    // Sidebar
    val isSidebarOpen: Boolean = false,
    val activeSidebarSection: SidebarSection = SidebarSection.EXPLORER,
    // Terminal & live execution
    val isTerminalOpen: Boolean = false,
    val terminalExpanded: Boolean = false,
    val activeBottomTab: BottomPanelTab = BottomPanelTab.TERMINAL,
    val terminalEntries: List<TerminalEntry> = emptyList(),
    val terminalCwd: String = "",
    val isExecuting: Boolean = false,
    val isAwaitingStdin: Boolean = false,
    val stdinPromptLabel: String = "",
    // Git (strictly live — uninitialized until git init)
    val isGitInitialized: Boolean = false,
    val branches: List<GitBranchEntity> = emptyList(),
    val commits: List<GitCommitEntity> = emptyList(),
    val remotes: List<GitRemoteEntity> = emptyList(),
    val gitChanges: List<GitFileStatus> = emptyList(),
    val isGitNetworkBusy: Boolean = false,
    val activeDiffPath: String? = null,
    val activeDiffLines: List<DiffLine> = emptyList(),
    // Find bar
    val isFindBarOpen: Boolean = false,
    val findQuery: String = "",
    val findMatches: List<Int> = emptyList(),
    val currentMatchIndex: Int = 0,
    // Background GitHub Releases update checker
    val availableUpdate: ReleaseUpdateInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val downloadedUpdateFile: File? = null,
    val updateError: String? = null,
    // Snackbar status
    val statusMessage: String? = null
) {
    val activeTab: OpenFileTab? get() = openTabs.firstOrNull { it.relativePath == activeFilePath }
    val currentBranch: GitBranchEntity? get() = if (!isGitInitialized) null else branches.firstOrNull { it.isCurrent } ?: branches.firstOrNull()
    val errorCount: Int get() = diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warningCount: Int get() = diagnostics.count { it.severity == DiagnosticSeverity.WARNING }
    val installedExtensions: List<ExtensionPackEntity> get() = extensions.filter { it.isInstalled }
}

class CodeMobViewModel(application: Application) : AndroidViewModel(application) {

    private val db = CodeMobDatabase.getInstance(application)
    private val dao = db.ideDao()
    private val workspace = WorkspaceFileManager(application)
    private val gitEngine = GitControlEngine(dao, workspace)
    private val executionEngine = CodeExecutionEngine()
    private val terminalProcessor = TerminalCommandProcessor(workspace, gitEngine, executionEngine)

    private val _uiState = MutableStateFlow(IdeUiState())
    val uiState: StateFlow<IdeUiState> = _uiState.asStateFlow()

    private var diagnosticsJob: Job? = null
    private var executionJob: Job? = null
    private var pendingStdinDeferred: CompletableDeferred<String>? = null
    private var terminalSeq = 1L

    init {
        bootstrap()
    }

    private fun bootstrap() {
        viewModelScope.launch {
            if (dao.getSettingsOnce() == null) {
                dao.upsertSettings(EditorSettingsEntity())
            }
            if (dao.countShortcuts() == 0) {
                dao.upsertShortcuts(LanguageRegistry.defaultShortcuts())
            } else {
                dao.deleteShortcut("open_docs")
            }

            // Ensure core built-in extensions (including C, C++, C#) exist
            val existingExtsCount = dao.countExtensions()
            if (existingExtsCount == 0) {
                dao.upsertExtensions(LanguageRegistry.defaultExtensions())
            } else {
                // Upsert built-in C/C++/C# packs if upgrading from v1
                val builtIns = LanguageRegistry.defaultExtensions().filter { it.isBuiltIn }
                dao.upsertExtensions(builtIns)
            }

            workspace.ensureInternalInitialized()
            val settings = dao.getSettingsOnce() ?: EditorSettingsEntity()
            if (settings.safTreeUri.isNotBlank()) {
                workspace.restorePersistedDeviceFolder(settings.safTreeUri, settings.safTreeName)
            }

            // Observe settings, shortcuts, extensions
            launch {
                dao.observeSettings().collect { s ->
                    if (s != null) _uiState.update { it.copy(settings = s) }
                }
            }
            launch {
                dao.observeShortcuts().collect { list ->
                    _uiState.update { it.copy(shortcuts = list) }
                }
            }
            launch {
                dao.observeExtensions().collect { list ->
                    _uiState.update { state ->
                        val activePath = state.activeFilePath ?: "python/fibonacci.py"
                        val lang = LanguageRegistry.resolveLanguage(activePath, list.filter { it.isInstalled })
                        state.copy(extensions = list, activeLanguage = lang)
                    }
                    scheduleDiagnostics()
                }
            }

            refreshWorkspaceAndGit()
            val starterPath = _uiState.value.allFilePaths.firstOrNull { it.endsWith("fibonacci.py") }
                ?: _uiState.value.allFilePaths.firstOrNull()
            if (starterPath != null) {
                openFile(starterPath)
            }

            appendTerminalLines(
                listOf(
                    TerminalEntry(terminalSeq++, "CodeMob Integrated Terminal — Python | JS | Java | C | C++ | C# | Git", TerminalLineKind.INFO),
                    TerminalEntry(terminalSeq++, "Type 'help' for commands, or 'git init' to start source control in this workspace.", TerminalLineKind.INFO)
                )
            )

            _uiState.update { it.copy(isReady = true) }

            // Real-time background update check on every app startup
            if (settings.githubReleaseUrl.isNotBlank()) {
                checkForAppUpdate(silent = true)
            }
        }
    }

    fun refreshWorkspaceAndGit() {
        viewModelScope.launch {
            val expanded = _uiState.value.expandedDirs
            val nodes = workspace.listFlatTree(expanded)
            val allFiles = workspace.listAllFiles()
            val gitInit = gitEngine.isInitialized()
            val branches = if (gitInit) gitEngine.getBranches() else emptyList()
            val commits = if (gitInit) gitEngine.getCommits() else emptyList()
            val remotes = if (gitInit) gitEngine.getRemotes() else emptyList()
            val gitStatus = if (gitInit) gitEngine.computeWorkingTreeStatus() else emptyList()

            _uiState.update {
                it.copy(
                    workspaceName = workspace.workspaceDisplayName,
                    isDeviceFolderMounted = workspace.isDeviceFolderMounted,
                    workspaceNodes = nodes,
                    allFilePaths = allFiles,
                    isGitInitialized = gitInit,
                    branches = branches,
                    commits = commits,
                    remotes = remotes,
                    gitChanges = gitStatus
                )
            }
        }
    }

    // ---------------------------------------------------------
    // Real Device Files & Folders (SAF)
    // ---------------------------------------------------------
    fun onDeviceFolderPicked(treeUri: Uri) {
        viewModelScope.launch {
            workspace.mountDeviceFolder(treeUri).fold(
                onSuccess = { folderName ->
                    updateSettings { it.copy(safTreeUri = treeUri.toString(), safTreeName = folderName) }
                    _uiState.update {
                        it.copy(
                            openTabs = emptyList(),
                            activeFilePath = null,
                            expandedDirs = emptySet(),
                            terminalCwd = ""
                        )
                    }
                    refreshWorkspaceAndGit()
                    postStatus("Opened device folder: $folderName")
                    appendTerminalLines(
                        listOf(TerminalEntry(terminalSeq++, "Mounted real device folder: $folderName", TerminalLineKind.SUCCESS))
                    )
                },
                onFailure = { postStatus("Could not open folder: ${it.message}") }
            )
        }
    }

    fun onDeviceFilePicked(fileUri: Uri) {
        viewModelScope.launch {
            workspace.registerExternalFile(fileUri).fold(
                onSuccess = { key ->
                    refreshWorkspaceAndGit()
                    openFile(key, closeSidebar = true)
                    postStatus("Opened device file: ${key.substringAfterLast('/')}")
                },
                onFailure = { postStatus("Could not open file: ${it.message}") }
            )
        }
    }

    fun switchToInternalWorkspace() {
        viewModelScope.launch {
            workspace.unmountDeviceFolder()
            updateSettings { it.copy(safTreeUri = "", safTreeName = "") }
            _uiState.update {
                it.copy(
                    openTabs = emptyList(),
                    activeFilePath = null,
                    expandedDirs = setOf("python", "javascript", "java", "c", "cpp", "csharp"),
                    terminalCwd = ""
                )
            }
            refreshWorkspaceAndGit()
            postStatus("Switched to internal workspace")
        }
    }

    // ---------------------------------------------------------
    // File & Tab Management
    // ---------------------------------------------------------
    fun openFile(relativePath: String, closeSidebar: Boolean = true) {
        viewModelScope.launch {
            val existing = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath }
            if (existing != null) {
                activateTab(relativePath, closeSidebar)
                return@launch
            }
            val content = workspace.readFile(relativePath)
            val newTab = OpenFileTab(
                relativePath = relativePath,
                fieldValue = TextFieldValue(content, TextRange(0)),
                savedContent = content
            )
            _uiState.update { state ->
                val lang = LanguageRegistry.resolveLanguage(relativePath, state.installedExtensions)
                val symbols = LanguageRegistry.extractSymbols(content, lang.runtimeEngineId)
                state.copy(
                    openTabs = state.openTabs + newTab,
                    activeFilePath = relativePath,
                    activeLanguage = lang,
                    documentSymbols = symbols,
                    activeSymbol = symbols.firstOrNull(),
                    cursorLine = 1,
                    cursorColumn = 1,
                    isSidebarOpen = if (closeSidebar) false else state.isSidebarOpen
                )
            }
            scheduleDiagnostics(immediate = true)
        }
    }

    fun activateTab(relativePath: String, closeSidebar: Boolean = false) {
        val tab = _uiState.value.openTabs.firstOrNull { it.relativePath == relativePath } ?: return
        val lang = LanguageRegistry.resolveLanguage(relativePath, _uiState.value.installedExtensions)
        val symbols = LanguageRegistry.extractSymbols(tab.fieldValue.text, lang.runtimeEngineId)
        val (line, col) = computeLineCol(tab.fieldValue.text, tab.fieldValue.selection.start)
        _uiState.update {
            it.copy(
                activeFilePath = relativePath,
                activeLanguage = lang,
                documentSymbols = symbols,
                activeSymbol = findEnclosingSymbol(symbols, line),
                cursorLine = line,
                cursorColumn = col,
                isSidebarOpen = if (closeSidebar) false else it.isSidebarOpen
            )
        }
        scheduleDiagnostics(immediate = true)
    }

    fun closeTab(relativePath: String) {
        _uiState.update { state ->
            val remaining = state.openTabs.filterNot { it.relativePath == relativePath }
            val nextActive = if (state.activeFilePath == relativePath) remaining.lastOrNull()?.relativePath else state.activeFilePath
            val nextTab = remaining.firstOrNull { it.relativePath == nextActive }
            val lang = LanguageRegistry.resolveLanguage(nextActive ?: "", state.installedExtensions)
            val symbols = nextTab?.let { LanguageRegistry.extractSymbols(it.fieldValue.text, lang.runtimeEngineId) } ?: emptyList()
            state.copy(
                openTabs = remaining,
                activeFilePath = nextActive,
                activeLanguage = lang,
                documentSymbols = symbols,
                activeSymbol = symbols.firstOrNull(),
                diagnostics = if (nextTab == null) emptyList() else state.diagnostics
            )
        }
        scheduleDiagnostics(immediate = true)
    }

    fun toggleDirectory(relativePath: String) {
        _uiState.update { state ->
            val next = if (relativePath in state.expandedDirs) state.expandedDirs - relativePath else state.expandedDirs + relativePath
            state.copy(expandedDirs = next)
        }
        refreshWorkspaceAndGit()
    }

    fun createNewFile(relativePath: String, initialContent: String? = null) {
        viewModelScope.launch {
            val ext = relativePath.substringAfterLast('.', "").lowercase()
            val template = initialContent ?: _uiState.value.extensions
                .firstOrNull { pack ->
                    pack.fileExtensionsCsv.split(',').map { it.trim().lowercase() }.contains(ext)
                }?.snippetTemplate ?: ""

            workspace.createFile(relativePath, template).fold(
                onSuccess = { created ->
                    val parent = created.substringBeforeLast('/', "")
                    if (parent.isNotEmpty()) {
                        val dirs = mutableSetOf<String>()
                        var acc = ""
                        for (part in parent.split('/')) {
                            acc = if (acc.isEmpty()) part else "$acc/$part"
                            dirs.add(acc)
                        }
                        _uiState.update { it.copy(expandedDirs = it.expandedDirs + dirs) }
                    }
                    refreshWorkspaceAndGit()
                    openFile(created)
                    postStatus("Created $created")
                },
                onFailure = { postStatus(it.message ?: "Failed to create file") }
            )
        }
    }

    fun createNewFolder(relativePath: String) {
        viewModelScope.launch {
            workspace.createFolder(relativePath).fold(
                onSuccess = { created ->
                    _uiState.update { it.copy(expandedDirs = it.expandedDirs + created) }
                    refreshWorkspaceAndGit()
                    postStatus("Created folder $created/")
                },
                onFailure = { postStatus(it.message ?: "Failed to create folder") }
            )
        }
    }

    fun renameNode(oldPath: String, newName: String) {
        viewModelScope.launch {
            workspace.renameNode(oldPath, newName).fold(
                onSuccess = { newPath ->
                    _uiState.update { state ->
                        val updatedTabs = state.openTabs.map { tab ->
                            if (tab.relativePath == oldPath) tab.copy(relativePath = newPath) else tab
                        }
                        val nextActive = if (state.activeFilePath == oldPath) newPath else state.activeFilePath
                        state.copy(openTabs = updatedTabs, activeFilePath = nextActive)
                    }
                    refreshWorkspaceAndGit()
                    postStatus("Renamed to ${newPath.substringAfterLast('/')}")
                },
                onFailure = { postStatus(it.message ?: "Rename failed") }
            )
        }
    }

    fun deleteNode(relativePath: String) {
        viewModelScope.launch {
            workspace.deleteNode(relativePath).fold(
                onSuccess = {
                    val toClose = _uiState.value.openTabs
                        .filter { it.relativePath == relativePath || it.relativePath.startsWith("$relativePath/") }
                        .map { it.relativePath }
                    toClose.forEach { closeTab(it) }
                    refreshWorkspaceAndGit()
                    postStatus("Deleted $relativePath")
                },
                onFailure = { postStatus(it.message ?: "Delete failed") }
            )
        }
    }

    // ---------------------------------------------------------
    // Editor Operations
    // ---------------------------------------------------------
    fun onEditorValueChange(incoming: TextFieldValue) {
        val state = _uiState.value
        val active = state.activeTab ?: return
        val oldText = active.fieldValue.text
        var finalValue = incoming

        if (state.settings.autoIndent && incoming.text.length == oldText.length + 1) {
            val cursor = incoming.selection.start
            if (cursor > 0 && incoming.text[cursor - 1] == '\n') {
                val prevLineStart = incoming.text.lastIndexOf('\n', (cursor - 2).coerceAtLeast(0)) + 1
                val prevLine = incoming.text.substring(prevLineStart, cursor - 1)
                val baseIndent = prevLine.takeWhile { it == ' ' || it == '\t' }
                val trimmedPrev = prevLine.trimEnd()
                val extraIndent = if (trimmedPrev.endsWith("{") || trimmedPrev.endsWith(":")) {
                    " ".repeat(state.settings.tabSize)
                } else ""
                val indentStr = baseIndent + extraIndent
                if (indentStr.isNotEmpty()) {
                    val newText = incoming.text.substring(0, cursor) + indentStr + incoming.text.substring(cursor)
                    finalValue = TextFieldValue(newText, TextRange(cursor + indentStr.length))
                }
            }
        }

        val textChanged = finalValue.text != oldText
        val newUndo = if (textChanged) (active.undoStack + oldText).takeLast(60) else active.undoStack
        val newRedo = if (textChanged) emptyList() else active.redoStack
        val (line, col) = computeLineCol(finalValue.text, finalValue.selection.start)
        val symbols = if (textChanged) {
            LanguageRegistry.extractSymbols(finalValue.text, state.activeLanguage.runtimeEngineId)
        } else state.documentSymbols

        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { tab ->
                    if (tab.relativePath == active.relativePath) {
                        tab.copy(fieldValue = finalValue, undoStack = newUndo, redoStack = newRedo)
                    } else tab
                },
                cursorLine = line,
                cursorColumn = col,
                documentSymbols = symbols,
                activeSymbol = findEnclosingSymbol(symbols, line)
            )
        }
        if (textChanged) {
            scheduleDiagnostics()
            if (_uiState.value.isFindBarOpen) updateFindQuery(_uiState.value.findQuery)
        }
    }

    fun saveActiveFile() {
        val tab = _uiState.value.activeTab ?: return
        viewModelScope.launch {
            workspace.writeFile(tab.relativePath, tab.fieldValue.text)
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.map {
                        if (it.relativePath == tab.relativePath) it.copy(savedContent = tab.fieldValue.text) else it
                    }
                )
            }
            refreshWorkspaceAndGit()
            postStatus("Saved ${tab.fileName}")
        }
    }

    fun undo() {
        val active = _uiState.value.activeTab ?: return
        if (active.undoStack.isEmpty()) return
        val prev = active.undoStack.last()
        val cur = active.fieldValue.text
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { tab ->
                    if (tab.relativePath == active.relativePath) {
                        tab.copy(
                            fieldValue = TextFieldValue(prev, TextRange(prev.length)),
                            undoStack = tab.undoStack.dropLast(1),
                            redoStack = (tab.redoStack + cur).takeLast(60)
                        )
                    } else tab
                }
            )
        }
        scheduleDiagnostics(immediate = true)
    }

    fun redo() {
        val active = _uiState.value.activeTab ?: return
        if (active.redoStack.isEmpty()) return
        val next = active.redoStack.last()
        val cur = active.fieldValue.text
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { tab ->
                    if (tab.relativePath == active.relativePath) {
                        tab.copy(
                            fieldValue = TextFieldValue(next, TextRange(next.length)),
                            undoStack = (tab.undoStack + cur).takeLast(60),
                            redoStack = tab.redoStack.dropLast(1)
                        )
                    } else tab
                }
            )
        }
        scheduleDiagnostics(immediate = true)
    }

    fun insertQuickToken(token: String) {
        val active = _uiState.value.activeTab ?: return
        val tfv = active.fieldValue
        val start = tfv.selection.start.coerceIn(0, tfv.text.length)
        val end = tfv.selection.end.coerceIn(start, tfv.text.length)
        val insert = if (token == "TAB") " ".repeat(_uiState.value.settings.tabSize) else token
        val newText = tfv.text.substring(0, start) + insert + tfv.text.substring(end)
        val cursorOffset = when (token) {
            "\"\"", "()", "{}", "[]" -> start + 1
            else -> start + insert.length
        }
        onEditorValueChange(TextFieldValue(newText, TextRange(cursorOffset)))
    }

    fun toggleCommentActiveLine() {
        val active = _uiState.value.activeTab ?: return
        val commentPrefix = _uiState.value.activeLanguage.lineComment.ifEmpty { "//" }
        val text = active.fieldValue.text
        val lineIdx = (_uiState.value.cursorLine - 1).coerceAtLeast(0)
        val lines = text.split('\n').toMutableList()
        if (lineIdx !in lines.indices) return
        val line = lines[lineIdx]
        val trimmed = line.trimStart()
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        lines[lineIdx] = if (trimmed.startsWith("$commentPrefix ")) {
            indent + trimmed.removePrefix("$commentPrefix ")
        } else if (trimmed.startsWith(commentPrefix)) {
            indent + trimmed.removePrefix(commentPrefix)
        } else {
            "$indent$commentPrefix $trimmed"
        }
        val updated = lines.joinToString("\n")
        onEditorValueChange(TextFieldValue(updated, TextRange(active.fieldValue.selection.start.coerceAtMost(updated.length))))
    }

    fun formatActiveFile() {
        val active = _uiState.value.activeTab ?: return
        val tabSpaces = " ".repeat(_uiState.value.settings.tabSize)
        val lang = _uiState.value.activeLanguage.runtimeEngineId
        val formatted = if (lang == "json") {
            try { org.json.JSONObject(active.fieldValue.text).toString(2) + "\n" }
            catch (_: Exception) {
                try { org.json.JSONArray(active.fieldValue.text).toString(2) + "\n" }
                catch (_: Exception) { active.fieldValue.text }
            }
        } else if (lang == "python") {
            active.fieldValue.text.lines().joinToString("\n") { it.replace("\t", tabSpaces).trimEnd() }.trimEnd() + "\n"
        } else {
            var depth = 0
            val out = mutableListOf<String>()
            for (raw in active.fieldValue.text.lines()) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) { out.add(""); continue }
                if (trimmed.startsWith("}") || trimmed.startsWith("]") || trimmed.startsWith(")")) {
                    depth = (depth - 1).coerceAtLeast(0)
                }
                out.add(tabSpaces.repeat(depth) + trimmed)
                val delta = trimmed.count { it == '{' } - trimmed.count { it == '}' }
                if (delta > 0) depth += delta
                else if (delta < 0 && !trimmed.startsWith("}")) depth = (depth + delta).coerceAtLeast(0)
            }
            out.joinToString("\n").trimEnd() + "\n"
        }
        onEditorValueChange(TextFieldValue(formatted, TextRange(formatted.length)))
        postStatus("Formatted ${active.fileName}")
    }

    fun jumpToLine(lineNumber: Int) {
        val active = _uiState.value.activeTab ?: return
        val text = active.fieldValue.text
        var currentLine = 1
        var offset = 0
        for (i in text.indices) {
            if (currentLine == lineNumber) { offset = i; break }
            if (text[i] == '\n') currentLine++
        }
        val (_, col) = computeLineCol(text, offset)
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { tab ->
                    if (tab.relativePath == active.relativePath) tab.copy(fieldValue = tab.fieldValue.copy(selection = TextRange(offset)))
                    else tab
                },
                cursorLine = lineNumber,
                cursorColumn = col,
                activeSymbol = findEnclosingSymbol(s.documentSymbols, lineNumber)
            )
        }
    }

    fun toggleFindBar() {
        _uiState.update { it.copy(isFindBarOpen = !it.isFindBarOpen, findQuery = "", findMatches = emptyList()) }
    }

    fun updateFindQuery(query: String) {
        val text = _uiState.value.activeTab?.fieldValue?.text ?: ""
        val matches = if (query.isEmpty()) emptyList() else {
            val out = mutableListOf<Int>()
            var idx = text.indexOf(query, 0, ignoreCase = true)
            while (idx >= 0) {
                out.add(idx)
                idx = text.indexOf(query, idx + query.length, ignoreCase = true)
            }
            out
        }
        _uiState.update { it.copy(findQuery = query, findMatches = matches, currentMatchIndex = 0) }
        if (matches.isNotEmpty()) selectOffsetRange(matches.first(), query.length)
    }

    fun nextFindMatch(delta: Int) {
        val state = _uiState.value
        if (state.findMatches.isEmpty()) return
        val next = (state.currentMatchIndex + delta + state.findMatches.size) % state.findMatches.size
        _uiState.update { it.copy(currentMatchIndex = next) }
        selectOffsetRange(state.findMatches[next], state.findQuery.length)
    }

    private fun selectOffsetRange(start: Int, len: Int) {
        val active = _uiState.value.activeTab ?: return
        val safeEnd = (start + len).coerceAtMost(active.fieldValue.text.length)
        val (line, col) = computeLineCol(active.fieldValue.text, start)
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { tab ->
                    if (tab.relativePath == active.relativePath) tab.copy(fieldValue = tab.fieldValue.copy(selection = TextRange(start, safeEnd)))
                    else tab
                },
                cursorLine = line,
                cursorColumn = col
            )
        }
    }

    // ---------------------------------------------------------
    // Live Diagnostics & Interactive In-Terminal Execution
    // ---------------------------------------------------------
    private fun scheduleDiagnostics(immediate: Boolean = false) {
        diagnosticsJob?.cancel()
        if (!_uiState.value.settings.liveDiagnostics) {
            _uiState.update { it.copy(diagnostics = emptyList()) }
            return
        }
        diagnosticsJob = viewModelScope.launch {
            if (!immediate) delay(240)
            val tab = _uiState.value.activeTab ?: return@launch
            val results = DiagnosticsEngine.analyze(tab.fieldValue.text, _uiState.value.activeLanguage)
            _uiState.update { it.copy(diagnostics = results) }
        }
    }

    fun checkSyntaxNow() {
        val tab = _uiState.value.activeTab ?: return
        val results = DiagnosticsEngine.analyze(tab.fieldValue.text, _uiState.value.activeLanguage)
        _uiState.update { it.copy(diagnostics = results, isTerminalOpen = true, activeBottomTab = BottomPanelTab.PROBLEMS) }
        postStatus(if (results.isEmpty()) "No syntax issues in ${tab.fileName}" else "${results.size} issue(s) found")
    }

    private fun createInteractiveIO(): BufferedExecutionIO {
        return BufferedExecutionIO(
            stdoutSink = { line ->
                appendTerminalLines(listOf(TerminalEntry(terminalSeq++, line, TerminalLineKind.STDOUT)))
            },
            stderrSink = { line ->
                appendTerminalLines(listOf(TerminalEntry(terminalSeq++, line, TerminalLineKind.STDERR)))
            },
            interactiveReader = { prompt ->
                if (!prompt.isNullOrEmpty()) {
                    appendTerminalLines(listOf(TerminalEntry(terminalSeq++, prompt, TerminalLineKind.STDOUT)))
                }
                val deferred = CompletableDeferred<String>()
                pendingStdinDeferred = deferred
                _uiState.update {
                    it.copy(
                        isTerminalOpen = true,
                        activeBottomTab = BottomPanelTab.TERMINAL,
                        isAwaitingStdin = true,
                        stdinPromptLabel = prompt?.trim()?.take(28).orEmpty()
                    )
                }
                val response = try {
                    runBlocking { deferred.await() }
                } catch (_: Exception) {
                    ""
                } finally {
                    pendingStdinDeferred = null
                    _uiState.update { it.copy(isAwaitingStdin = false, stdinPromptLabel = "") }
                }
                response
            }
        )
    }

    fun submitTerminalInput(rawInput: String) {
        val waiting = pendingStdinDeferred
        if (_uiState.value.isAwaitingStdin && waiting != null) {
            appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "> $rawInput", TerminalLineKind.STDIN_ECHO)))
            waiting.complete(rawInput)
        } else {
            runTerminalCommand(rawInput)
        }
    }

    fun stopRunningProcess() {
        pendingStdinDeferred?.cancel()
        pendingStdinDeferred = null
        executionJob?.cancel()
        executionJob = null
        _uiState.update { it.copy(isExecuting = false, isAwaitingStdin = false, stdinPromptLabel = "") }
        appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "^C Process terminated by user", TerminalLineKind.STDERR)))
    }

    fun executeActiveFile() {
        val state = _uiState.value
        val tab = state.activeTab ?: return
        stopIfRunningSilently()

        executionJob = viewModelScope.launch {
            workspace.writeFile(tab.relativePath, tab.fieldValue.text)
            _uiState.update { s ->
                s.copy(
                    isExecuting = true,
                    isTerminalOpen = true,
                    activeBottomTab = BottomPanelTab.TERMINAL,
                    openTabs = s.openTabs.map {
                        if (it.relativePath == tab.relativePath) it.copy(savedContent = tab.fieldValue.text) else it
                    }
                )
            }
            appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "▶ Running ${tab.relativePath}", TerminalLineKind.COMMAND)))

            try {
                if (state.activeLanguage.runtimeEngineId == "shell") {
                    val outcome = terminalProcessor.runCommand(
                        rawInput = "sh ${tab.relativePath}",
                        cwd = state.terminalCwd,
                        installedExtensions = state.installedExtensions,
                        allExtensions = state.extensions,
                        gitAuthor = state.settings.gitUserName,
                        gitToken = state.settings.gitAuthToken,
                        interactiveIoFactory = ::createInteractiveIO
                    )
                    appendTerminalLines(outcome.entries.drop(1))
                    if (outcome.workspaceMutated || outcome.gitMutated) refreshWorkspaceAndGit()
                } else {
                    val io = createInteractiveIO()
                    val result = executionEngine.execute(
                        filePath = tab.relativePath,
                        code = tab.fieldValue.text,
                        io = io,
                        installedExtensions = state.installedExtensions,
                        allExtensions = state.extensions
                    )
                    val kind = if (result.exitCode == 0) TerminalLineKind.SUCCESS else TerminalLineKind.STDERR
                    appendTerminalLines(
                        listOf(
                            TerminalEntry(
                                terminalSeq++,
                                "[${result.engineName}] Exited with code ${result.exitCode} in ${result.durationMs}ms",
                                kind
                            )
                        )
                    )
                }
            } finally {
                _uiState.update { it.copy(isExecuting = false, isAwaitingStdin = false, stdinPromptLabel = "") }
                refreshWorkspaceAndGit()
            }
        }
    }

    private fun stopIfRunningSilently() {
        pendingStdinDeferred?.cancel()
        pendingStdinDeferred = null
        executionJob?.cancel()
        executionJob = null
    }

    fun toggleTerminal() { _uiState.update { it.copy(isTerminalOpen = !it.isTerminalOpen) } }
    fun toggleTerminalExpanded() { _uiState.update { it.copy(terminalExpanded = !it.terminalExpanded) } }
    fun selectBottomTab(tab: BottomPanelTab) { _uiState.update { it.copy(activeBottomTab = tab, isTerminalOpen = true) } }
    fun clearTerminal() { _uiState.update { it.copy(terminalEntries = emptyList()) } }

    fun runTerminalCommand(rawCommand: String) {
        val state = _uiState.value
        executionJob = viewModelScope.launch {
            _uiState.update { it.copy(isExecuting = true) }
            try {
                val outcome = terminalProcessor.runCommand(
                    rawInput = rawCommand,
                    cwd = state.terminalCwd,
                    installedExtensions = state.installedExtensions,
                    allExtensions = state.extensions,
                    gitAuthor = state.settings.gitUserName,
                    gitToken = state.settings.gitAuthToken,
                    interactiveIoFactory = ::createInteractiveIO
                )
                if (outcome.clearRequested) {
                    _uiState.update { it.copy(terminalEntries = emptyList()) }
                } else {
                    appendTerminalLines(outcome.entries)
                    _uiState.update { it.copy(terminalCwd = outcome.newWorkingDir) }
                }
                if (outcome.updatedGitAuthor != null) {
                    updateSettings { it.copy(gitUserName = outcome.updatedGitAuthor) }
                }
                if (outcome.updatedGitToken != null) {
                    updateSettings { it.copy(gitAuthToken = outcome.updatedGitToken) }
                }
                if (outcome.workspaceMutated || outcome.gitMutated) {
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                }
            } finally {
                _uiState.update { it.copy(isExecuting = false, isAwaitingStdin = false) }
            }
        }
    }

    private fun appendTerminalLines(entries: List<TerminalEntry>) {
        if (entries.isEmpty()) return
        _uiState.update { s -> s.copy(terminalEntries = (s.terminalEntries + entries).takeLast(350)) }
    }

    private suspend fun reloadOpenTabsFromDisk() {
        val refreshed = _uiState.value.openTabs.mapNotNull { tab ->
            if (workspace.fileExists(tab.relativePath)) {
                val disk = workspace.readFile(tab.relativePath)
                tab.copy(fieldValue = TextFieldValue(disk, TextRange(0)), savedContent = disk)
            } else null
        }
        val activeStillValid = refreshed.any { it.relativePath == _uiState.value.activeFilePath }
        val nextActive = if (activeStillValid) _uiState.value.activeFilePath else refreshed.firstOrNull()?.relativePath
        _uiState.update { it.copy(openTabs = refreshed, activeFilePath = nextActive) }
        scheduleDiagnostics(immediate = true)
    }

    // ---------------------------------------------------------
    // Sidebar, Settings & Shortcuts
    // ---------------------------------------------------------
    fun openSidebar(section: SidebarSection? = null) {
        _uiState.update { it.copy(isSidebarOpen = true, activeSidebarSection = section ?: it.activeSidebarSection) }
        if (section == SidebarSection.GIT) refreshWorkspaceAndGit()
    }

    fun closeSidebar() { _uiState.update { it.copy(isSidebarOpen = false) } }
    fun toggleSidebar() { _uiState.update { it.copy(isSidebarOpen = !it.isSidebarOpen) } }
    fun toggleDarkTheme() { updateSettings { it.copy(darkTheme = !it.darkTheme) } }

    fun toggleZenMode() {
        val nextZen = !_uiState.value.settings.zenMode
        updateSettings { it.copy(zenMode = nextZen) }
        if (nextZen) {
            _uiState.update { it.copy(isSidebarOpen = false, isTerminalOpen = false) }
            postStatus("Zen Mode enabled")
        }
    }

    fun updateSettings(transform: (EditorSettingsEntity) -> EditorSettingsEntity) {
        val updated = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = updated) }
        viewModelScope.launch {
            dao.upsertSettings(updated)
            scheduleDiagnostics(immediate = true)
        }
    }

    fun updateShortcut(actionId: String, modifier: String, key: String) {
        val current = _uiState.value.shortcuts.firstOrNull { it.actionId == actionId } ?: return
        val updated = current.copy(modifier = modifier, key = key.uppercase())
        viewModelScope.launch {
            dao.upsertShortcut(updated)
            postStatus("Shortcut updated to $modifier+${updated.key}")
        }
    }

    fun resetDefaultShortcuts() {
        viewModelScope.launch {
            dao.upsertShortcuts(LanguageRegistry.defaultShortcuts())
            postStatus("Shortcuts restored to defaults")
        }
    }

    fun triggerShortcutAction(actionId: String) {
        when (actionId) {
            "run_file" -> executeActiveFile()
            "check_errors" -> checkSyntaxNow()
            "save_file" -> saveActiveFile()
            "toggle_terminal" -> toggleTerminal()
            "toggle_sidebar" -> toggleSidebar()
            "toggle_zen" -> toggleZenMode()
            "format_code" -> formatActiveFile()
            "toggle_comment" -> toggleCommentActiveLine()
            "find_in_file" -> toggleFindBar()
            "undo" -> undo()
            "redo" -> redo()
            "open_git" -> openSidebar(SidebarSection.GIT)
        }
    }

    // ---------------------------------------------------------
    // Live Git Source Control (Explicit git init -> add -> commit -> push/pull)
    // ---------------------------------------------------------
    fun initGitRepository() {
        viewModelScope.launch {
            gitEngine.initRepository().fold(
                onSuccess = { msg ->
                    refreshWorkspaceAndGit()
                    postStatus(msg)
                    appendTerminalLines(listOf(TerminalEntry(terminalSeq++, msg, TerminalLineKind.SUCCESS)))
                },
                onFailure = { postStatus(it.message ?: "git init failed") }
            )
        }
    }

    fun stageFile(path: String) {
        viewModelScope.launch {
            gitEngine.stageFile(path).onFailure { postStatus(it.message ?: "Stage failed") }
            refreshWorkspaceAndGit()
        }
    }

    fun unstageFile(path: String) {
        viewModelScope.launch {
            gitEngine.unstageFile(path)
            refreshWorkspaceAndGit()
        }
    }

    fun stageAllFiles() {
        viewModelScope.launch {
            gitEngine.stageAll().fold(
                onSuccess = { postStatus("Staged $it file(s)") },
                onFailure = { postStatus(it.message ?: "Stage all failed") }
            )
            refreshWorkspaceAndGit()
        }
    }

    fun discardFileChanges(path: String) {
        viewModelScope.launch {
            gitEngine.discardFileChanges(path)
            reloadOpenTabsFromDisk()
            refreshWorkspaceAndGit()
            postStatus("Restored ${path.substringAfterLast('/')}")
        }
    }

    fun commitChanges(message: String) {
        viewModelScope.launch {
            gitEngine.commit(message, _uiState.value.settings.gitUserName).fold(
                onSuccess = { commit ->
                    refreshWorkspaceAndGit()
                    postStatus("Committed ${commit.shortHash}: ${commit.message}")
                },
                onFailure = { postStatus(it.message ?: "Commit failed") }
            )
        }
    }

    fun createBranch(name: String, switchNow: Boolean = true) {
        viewModelScope.launch {
            gitEngine.createBranch(name, switchNow).fold(
                onSuccess = { refreshWorkspaceAndGit(); postStatus("Created branch '${it.name}'") },
                onFailure = { postStatus(it.message ?: "Branch creation failed") }
            )
        }
    }

    fun checkoutBranch(name: String) {
        viewModelScope.launch {
            gitEngine.checkoutBranch(name).fold(
                onSuccess = { switched ->
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                    postStatus("Switched to branch '$switched'")
                },
                onFailure = { postStatus(it.message ?: "Checkout failed") }
            )
        }
    }

    fun mergeBranch(sourceBranch: String) {
        viewModelScope.launch {
            gitEngine.mergeBranch(sourceBranch, _uiState.value.settings.gitUserName).fold(
                onSuccess = { commit ->
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                    postStatus("Merged '$sourceBranch' (${commit.shortHash})")
                },
                onFailure = { postStatus(it.message ?: "Merge failed") }
            )
        }
    }

    fun deleteBranch(name: String) {
        viewModelScope.launch {
            gitEngine.deleteBranch(name).fold(
                onSuccess = { refreshWorkspaceAndGit(); postStatus("Deleted branch '$name'") },
                onFailure = { postStatus(it.message ?: "Cannot delete branch") }
            )
        }
    }

    fun addGitRemote(name: String, url: String) {
        viewModelScope.launch {
            gitEngine.addRemote(name, url).fold(
                onSuccess = { refreshWorkspaceAndGit(); postStatus("Added remote '${it.name}'") },
                onFailure = { postStatus(it.message ?: "Invalid remote URL") }
            )
        }
    }

    fun removeGitRemote(name: String) {
        viewModelScope.launch {
            gitEngine.removeRemote(name)
            refreshWorkspaceAndGit()
            postStatus("Removed remote '$name'")
        }
    }

    fun gitPull(remoteName: String = "origin") {
        viewModelScope.launch {
            _uiState.update { it.copy(isGitNetworkBusy = true) }
            val s = _uiState.value.settings
            gitEngine.pullFromRemote(remoteName, null, s.gitAuthToken, s.gitUserName).fold(
                onSuccess = { msg ->
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                    postStatus(msg)
                    appendTerminalLines(listOf(TerminalEntry(terminalSeq++, msg, TerminalLineKind.SUCCESS)))
                },
                onFailure = { postStatus(it.message ?: "git pull failed") }
            )
            _uiState.update { it.copy(isGitNetworkBusy = false) }
        }
    }

    fun gitPush(remoteName: String = "origin") {
        viewModelScope.launch {
            _uiState.update { it.copy(isGitNetworkBusy = true) }
            val s = _uiState.value.settings
            gitEngine.pushToRemote(remoteName, null, s.gitAuthToken).fold(
                onSuccess = { msg ->
                    refreshWorkspaceAndGit()
                    postStatus(msg)
                    appendTerminalLines(listOf(TerminalEntry(terminalSeq++, msg, TerminalLineKind.SUCCESS)))
                },
                onFailure = { postStatus(it.message ?: "git push failed") }
            )
            _uiState.update { it.copy(isGitNetworkBusy = false) }
        }
    }

    fun gitClone(repoUrl: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isGitNetworkBusy = true) }
            val s = _uiState.value.settings
            gitEngine.cloneRepository(repoUrl, s.gitAuthToken, s.gitUserName).fold(
                onSuccess = { msg ->
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                    postStatus(msg)
                    appendTerminalLines(listOf(TerminalEntry(terminalSeq++, msg, TerminalLineKind.SUCCESS)))
                },
                onFailure = { postStatus(it.message ?: "git clone failed") }
            )
            _uiState.update { it.copy(isGitNetworkBusy = false) }
        }
    }

    fun openFileDiff(relativePath: String) {
        viewModelScope.launch {
            val diff = gitEngine.getFileDiff(relativePath)
            _uiState.update { it.copy(activeDiffPath = relativePath, activeDiffLines = diff) }
        }
    }

    fun closeDiffViewer() {
        _uiState.update { it.copy(activeDiffPath = null, activeDiffLines = emptyList()) }
    }

    // ---------------------------------------------------------
    // Extensions
    // ---------------------------------------------------------
    fun setExtensionInstalled(ext: ExtensionPackEntity, install: Boolean) {
        if (ext.isBuiltIn && !install) {
            postStatus("${ext.name} is a core built-in runtime")
            return
        }
        viewModelScope.launch {
            dao.setExtensionInstalled(ext.id, install)
            postStatus(if (install) "Installed ${ext.name} v${ext.version}" else "Removed ${ext.name}")
        }
    }

    fun createSampleForExtension(ext: ExtensionPackEntity) {
        val firstExt = ext.fileExtensionsCsv.split(',').firstOrNull()?.trim()?.ifEmpty { "txt" } ?: "txt"
        createNewFile("$firstExt/demo_${System.currentTimeMillis() % 1000}.$firstExt", ext.snippetTemplate)
    }

    fun createCustomLanguagePack(
        name: String,
        extension: String,
        keywordsCsv: String,
        lineComment: String,
        runtimeEngineId: String,
        template: String
    ) {
        val cleanName = name.trim()
        val cleanExt = extension.trim().trimStart('.').lowercase()
        if (cleanName.isEmpty() || cleanExt.isEmpty()) {
            postStatus("Provide a language name and file extension")
            return
        }
        val entity = ExtensionPackEntity(
            id = "custom_${cleanExt}_${System.currentTimeMillis() % 10000}",
            name = cleanName,
            version = "1.0.0",
            author = _uiState.value.settings.gitUserName,
            category = "Custom",
            description = "Custom language definition for .$cleanExt files.",
            fileExtensionsCsv = cleanExt,
            runtimeEngineId = runtimeEngineId,
            keywordsCsv = keywordsCsv,
            lineComment = lineComment.ifBlank { "//" },
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = template.ifBlank { "$lineComment $cleanName file\n" },
            isInstalled = true,
            isBuiltIn = false,
            isCustom = true,
            sizeKb = 16
        )
        viewModelScope.launch {
            dao.upsertExtension(entity)
            postStatus("Created custom language pack '$cleanName'")
        }
    }

    fun deleteCustomExtension(ext: ExtensionPackEntity) {
        if (!ext.isCustom) return
        viewModelScope.launch {
            dao.deleteCustomExtension(ext.id)
            postStatus("Removed custom pack '${ext.name}'")
        }
    }

    // ---------------------------------------------------------
    // Real-time GitHub Releases Update Checker
    // ---------------------------------------------------------
    fun checkForAppUpdate(silent: Boolean = false) {
        val url = _uiState.value.settings.githubReleaseUrl.trim()
        if (url.isEmpty()) {
            if (!silent) postStatus("Set your GitHub Releases URL in Settings first")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true, updateError = null) }
            AppUpdateChecker.checkForUpdate(url, BuildConfig.VERSION_NAME).fold(
                onSuccess = { release ->
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = release,
                            downloadedUpdateFile = null,
                            updateDownloadProgress = 0f
                        )
                    }
                    if (release == null && !silent) {
                        postStatus("CodeMob v${BuildConfig.VERSION_NAME} is up to date")
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isCheckingUpdate = false, updateError = err.message) }
                    if (!silent) postStatus(err.message ?: "Update check failed")
                }
            )
        }
    }

    fun downloadLatestRelease() {
        val release = _uiState.value.availableUpdate ?: return
        val apkUrl = release.apkDownloadUrl ?: return
        val apkName = release.apkFileName ?: "CodeMob-${release.tagName}.apk"
        viewModelScope.launch {
            _uiState.update { it.copy(isDownloadingUpdate = true, updateDownloadProgress = 0f, updateError = null) }
            AppUpdateChecker.downloadReleaseAssetToCache(
                context = getApplication(),
                downloadUrl = apkUrl,
                fileName = apkName,
                onProgress = { pct ->
                    _uiState.update { it.copy(updateDownloadProgress = pct) }
                }
            ).fold(
                onSuccess = { file ->
                    _uiState.update { it.copy(isDownloadingUpdate = false, downloadedUpdateFile = file) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isDownloadingUpdate = false, updateError = err.message) }
                }
            )
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update {
            it.copy(
                availableUpdate = null,
                isDownloadingUpdate = false,
                updateDownloadProgress = 0f,
                downloadedUpdateFile = null,
                updateError = null
            )
        }
    }

    fun clearStatusMessage() { _uiState.update { it.copy(statusMessage = null) } }
    private fun postStatus(msg: String) { _uiState.update { it.copy(statusMessage = msg) } }

    private fun computeLineCol(text: String, offset: Int): Pair<Int, Int> {
        val safe = offset.coerceIn(0, text.length)
        var line = 1
        var lastNl = -1
        for (i in 0 until safe) {
            if (text[i] == '\n') { line++; lastNl = i }
        }
        return line to (safe - lastNl)
    }

    private fun findEnclosingSymbol(symbols: List<DocumentSymbol>, line: Int): DocumentSymbol? {
        return symbols.lastOrNull { it.lineNumber <= line } ?: symbols.firstOrNull()
    }
}
