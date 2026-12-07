package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ai.ActiveCodeContext
import com.example.ai.AiAssistantClient
import com.example.ai.AiChatMessage
import com.example.ai.AiConfig
import com.example.ai.AiProvider
import com.example.data.db.CodeMobDatabase
import com.example.data.db.EditorSettingsEntity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

enum class SidebarSection { EXPLORER, GIT, REFERENCE, SETTINGS }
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
    val workspaceName: String = "Device",
    val isDeviceFolderMounted: Boolean = false,
    val isDownloadsCloneMounted: Boolean = false,
    val workspaceNodes: List<WorkspaceNode> = emptyList(),
    val allFilePaths: List<String> = emptyList(),
    val expandedDirs: Set<String> = emptySet(),
    val openTabs: List<OpenFileTab> = emptyList(),
    val activeFilePath: String? = null,
    val activeLanguage: LanguageProfile = LanguageRegistry.resolveLanguage(""),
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
    // Git (strictly live — uninitialized until git init or git clone)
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
    // AI Mode (user API key: smart accessory keys + dedicated chatbot)
    val isAiChatOpen: Boolean = false,
    val aiMessages: List<AiChatMessage> = emptyList(),
    val isAiChatLoading: Boolean = false,
    val aiChatError: String? = null,
    val aiIncludeActiveFile: Boolean = true,
    val aiSuggestedKeys: List<String> = emptyList(),
    val isAiSuggestingKeys: Boolean = false,
    // Snackbar status
    val statusMessage: String? = null
) {
    val activeTab: OpenFileTab? get() = openTabs.firstOrNull { it.relativePath == activeFilePath }
    val currentBranch: GitBranchEntity? get() = if (!isGitInitialized) null else branches.firstOrNull { it.isCurrent } ?: branches.firstOrNull()
    val errorCount: Int get() = diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warningCount: Int get() = diagnostics.count { it.severity == DiagnosticSeverity.WARNING }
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
    private var autoSaveJob: Job? = null
    private var aiSuggestJob: Job? = null
    private var aiChatJob: Job? = null
    private var executionJob: Job? = null
    private var pendingStdinDeferred: CompletableDeferred<String>? = null
    private var pendingStdinMaskEcho: Boolean = false
    private var terminalSeq = 1L
    private var aiMsgSeq = 1L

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
            }

            val settings = dao.getSettingsOnce() ?: EditorSettingsEntity()
            if (settings.safTreeUri.isNotBlank()) {
                val restored = workspace.restorePersistedDeviceFolder(settings.safTreeUri, settings.safTreeName)
                if (!restored) {
                    dao.upsertSettings(settings.copy(safTreeUri = "", safTreeName = ""))
                }
            }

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

            refreshWorkspaceAndGit()

            appendTerminalLines(
                listOf(
                    TerminalEntry(terminalSeq++, "CodeMob Terminal — Python | JS | Java | C | C++ | C# | Lua | SQL | Shell | Git", TerminalLineKind.INFO),
                    TerminalEntry(terminalSeq++, "Type 'git help' for full Git CLI & GitHub sync commands, or 'help' for shell commands.", TerminalLineKind.INFO)
                )
            )

            _uiState.update { it.copy(isReady = true) }

            val configuredUpdateUrl = BuildConfig.CODEMOB_UPDATE_URL.trim()
            if (configuredUpdateUrl.isNotEmpty() && configuredUpdateUrl != "MY_CODEMOB_UPDATE_URL") {
                checkForAppUpdate(silent = true)
            }
        }
    }

    fun refreshWorkspaceAndGit() {
        viewModelScope.launch {
            runCatching {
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
                        isDownloadsCloneMounted = workspace.isDownloadsCloneMounted,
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
    }

    /**
     * Immediately writes all modified open editor tabs to real device storage so Git CLI
     * commands (`git status`, `git add .`, `git commit`, `git push`, `git sync`) and the
     * Source Control Changes list always reflect live edits in real time.
     */
    private suspend fun flushDirtyTabsToDisk(): Boolean {
        val dirtyTabs = _uiState.value.openTabs.filter { it.isDirty }
        if (dirtyTabs.isEmpty()) return false
        for (tab in dirtyTabs) {
            runCatching { workspace.writeFile(tab.relativePath, tab.fieldValue.text) }
        }
        val flushedMap = dirtyTabs.associate { it.relativePath to it.fieldValue.text }
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { tab ->
                    val written = flushedMap[tab.relativePath]
                    if (written != null) tab.copy(savedContent = written) else tab
                }
            )
        }
        return true
    }

    // ---------------------------------------------------------
    // Direct Device Storage (SAF Folders, Opened Files, Newly Created Files)
    // ---------------------------------------------------------
    fun onDeviceFolderPicked(treeUri: Uri) {
        viewModelScope.launch {
            flushDirtyTabsToDisk()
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
                        listOf(TerminalEntry(terminalSeq++, "Mounted device folder: $folderName", TerminalLineKind.SUCCESS))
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
                    postStatus("Opened ${key.substringAfterLast('/')}")
                },
                onFailure = { postStatus("Could not open file: ${it.message}") }
            )
        }
    }

    fun onDeviceFileCreated(fileUri: Uri) {
        viewModelScope.launch {
            workspace.registerExternalFile(fileUri, initialContent = "").fold(
                onSuccess = { key ->
                    val ext = key.substringAfterLast('.', "").lowercase()
                    val template = LanguageRegistry.templateForExtension(ext)
                    if (template.isNotEmpty()) {
                        workspace.writeFile(key, template)
                    }
                    refreshWorkspaceAndGit()
                    openFile(key, closeSidebar = true)
                    postStatus("Created ${key.substringAfterLast('/')} on device")
                },
                onFailure = { postStatus("Could not create file: ${it.message}") }
            )
        }
    }

    fun closeMountedFolder() {
        viewModelScope.launch {
            flushDirtyTabsToDisk()
            workspace.closeMountedFolder()
            updateSettings { it.copy(safTreeUri = "", safTreeName = "") }
            _uiState.update { state ->
                val remainingDeviceTabs = state.openTabs.filter { it.relativePath.startsWith("@device/") }
                val nextActive = remainingDeviceTabs.lastOrNull()?.relativePath
                state.copy(
                    openTabs = remainingDeviceTabs,
                    activeFilePath = nextActive,
                    expandedDirs = emptySet(),
                    terminalCwd = ""
                )
            }
            refreshWorkspaceAndGit()
            postStatus("Closed folder")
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
            val content = runCatching { workspace.readFile(relativePath) }.getOrDefault("")
            val newTab = OpenFileTab(
                relativePath = relativePath,
                fieldValue = TextFieldValue(content, TextRange(0)),
                savedContent = content
            )
            _uiState.update { state ->
                val lang = LanguageRegistry.resolveLanguage(relativePath)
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
        val lang = LanguageRegistry.resolveLanguage(relativePath)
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
        viewModelScope.launch {
            flushDirtyTabsToDisk()
            _uiState.update { state ->
                val remaining = state.openTabs.filterNot { it.relativePath == relativePath }
                val nextActive = if (state.activeFilePath == relativePath) remaining.lastOrNull()?.relativePath else state.activeFilePath
                val nextTab = remaining.firstOrNull { it.relativePath == nextActive }
                val lang = LanguageRegistry.resolveLanguage(nextActive ?: "")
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
            val template = initialContent ?: LanguageRegistry.templateForExtension(ext)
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
            flushDirtyTabsToDisk()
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
                    postStatus("Deleted ${relativePath.removePrefix("@device/")}")
                },
                onFailure = { postStatus(it.message ?: "Delete failed") }
            )
        }
    }

    // ---------------------------------------------------------
    // Editor Operations (with real-time debounced auto-save for live Git tracking)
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
            scheduleRealTimeAutoSave()
            scheduleAiAccessoryKeySuggestions()
            if (_uiState.value.isFindBarOpen) updateFindQuery(_uiState.value.findQuery)
        }
    }

    private fun scheduleRealTimeAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(650)
            if (flushDirtyTabsToDisk() && _uiState.value.isGitInitialized) {
                refreshWorkspaceAndGit()
            }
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
        scheduleRealTimeAutoSave()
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
        scheduleRealTimeAutoSave()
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
    // Live Diagnostics & Non-Blocking Interactive Terminal Execution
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

    /**
     * Pure suspending terminal input prompt — NEVER blocks the Main UI thread!
     */
    private suspend fun promptTerminalInput(prompt: String, maskEcho: Boolean = false): String {
        if (prompt.isNotEmpty()) {
            appendTerminalLines(listOf(TerminalEntry(terminalSeq++, prompt, TerminalLineKind.STDOUT)))
        }
        val deferred = CompletableDeferred<String>()
        pendingStdinDeferred = deferred
        pendingStdinMaskEcho = maskEcho
        _uiState.update {
            it.copy(
                isTerminalOpen = true,
                activeBottomTab = BottomPanelTab.TERMINAL,
                isAwaitingStdin = true,
                stdinPromptLabel = prompt.trim().take(28)
            )
        }
        return try {
            deferred.await()
        } catch (_: Exception) {
            ""
        } finally {
            pendingStdinDeferred = null
            pendingStdinMaskEcho = false
            _uiState.update { it.copy(isAwaitingStdin = false, stdinPromptLabel = "") }
        }
    }

    /**
     * Interactive IO for synchronous language interpreters (always called from Dispatchers.IO).
     */
    private fun createInteractiveIO(): BufferedExecutionIO {
        return BufferedExecutionIO(
            stdoutSink = { line ->
                appendTerminalLines(listOf(TerminalEntry(terminalSeq++, line, TerminalLineKind.STDOUT)))
            },
            stderrSink = { line ->
                appendTerminalLines(listOf(TerminalEntry(terminalSeq++, line, TerminalLineKind.STDERR)))
            },
            interactiveReader = { prompt ->
                runBlocking { promptTerminalInput(prompt.orEmpty(), maskEcho = false) }
            }
        )
    }

    fun submitTerminalInput(rawInput: String) {
        val waiting = pendingStdinDeferred
        if (_uiState.value.isAwaitingStdin && waiting != null) {
            val display = if (pendingStdinMaskEcho && rawInput.isNotEmpty()) "> ••••••••" else "> $rawInput"
            appendTerminalLines(listOf(TerminalEntry(terminalSeq++, display, TerminalLineKind.STDIN_ECHO)))
            waiting.complete(rawInput)
        } else {
            runTerminalCommand(rawInput)
        }
    }

    fun stopRunningProcess() {
        pendingStdinDeferred?.cancel()
        pendingStdinDeferred = null
        pendingStdinMaskEcho = false
        executionJob?.cancel()
        executionJob = null
        _uiState.update { it.copy(isExecuting = false, isGitNetworkBusy = false, isAwaitingStdin = false, stdinPromptLabel = "") }
        appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "^C Process terminated by user", TerminalLineKind.STDERR)))
    }

    fun executeActiveFile() {
        val state = _uiState.value
        val tab = state.activeTab ?: return
        stopIfRunningSilently()

        executionJob = viewModelScope.launch {
            flushDirtyTabsToDisk()
            _uiState.update { s ->
                s.copy(
                    isExecuting = true,
                    isTerminalOpen = true,
                    activeBottomTab = BottomPanelTab.TERMINAL
                )
            }
            appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "▶ Running ${tab.fileName}", TerminalLineKind.COMMAND)))

            try {
                if (state.activeLanguage.runtimeEngineId == "shell") {
                    val outcome = terminalProcessor.runCommand(
                        rawInput = "sh ${tab.relativePath}",
                        cwd = state.terminalCwd,
                        gitAuthor = state.settings.gitUserName,
                        gitToken = state.settings.gitAuthToken,
                        onLiveOutput = { entry -> appendTerminalLines(listOf(entry.copy(id = terminalSeq++))) },
                        promptTerminalInput = ::promptTerminalInput,
                        interactiveIoFactory = ::createInteractiveIO
                    )
                    if (outcome.workspaceMutated || outcome.gitMutated) refreshWorkspaceAndGit()
                } else {
                    val io = createInteractiveIO()
                    val result = withContext(Dispatchers.IO) {
                        executionEngine.execute(
                            filePath = tab.relativePath,
                            code = tab.fieldValue.text,
                            io = io
                        )
                    }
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
            } catch (e: Exception) {
                appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "Execution error: ${e.message}", TerminalLineKind.STDERR)))
            } finally {
                _uiState.update { it.copy(isExecuting = false, isAwaitingStdin = false, stdinPromptLabel = "") }
                refreshWorkspaceAndGit()
            }
        }
    }

    private fun stopIfRunningSilently() {
        pendingStdinDeferred?.cancel()
        pendingStdinDeferred = null
        pendingStdinMaskEcho = false
        executionJob?.cancel()
        executionJob = null
    }

    fun toggleTerminal() { _uiState.update { it.copy(isTerminalOpen = !it.isTerminalOpen) } }
    fun toggleTerminalExpanded() { _uiState.update { it.copy(terminalExpanded = !it.terminalExpanded) } }
    fun selectBottomTab(tab: BottomPanelTab) { _uiState.update { it.copy(activeBottomTab = tab, isTerminalOpen = true) } }
    fun clearTerminal() { _uiState.update { it.copy(terminalEntries = emptyList()) } }

    fun runTerminalCommand(rawCommand: String) {
        if (rawCommand.isBlank()) return
        val isGitCmd = rawCommand.trim().startsWith("git", ignoreCase = true)
        executionJob = viewModelScope.launch {
            // Always flush live editor edits before running terminal / git commands!
            flushDirtyTabsToDisk()
            val state = _uiState.value
            _uiState.update {
                it.copy(
                    isExecuting = true,
                    isGitNetworkBusy = isGitCmd,
                    isTerminalOpen = true,
                    activeBottomTab = BottomPanelTab.TERMINAL
                )
            }
            try {
                val outcome = terminalProcessor.runCommand(
                    rawInput = rawCommand,
                    cwd = state.terminalCwd,
                    gitAuthor = state.settings.gitUserName,
                    gitToken = state.settings.gitAuthToken,
                    onLiveOutput = { entry -> appendTerminalLines(listOf(entry.copy(id = terminalSeq++))) },
                    promptTerminalInput = ::promptTerminalInput,
                    interactiveIoFactory = ::createInteractiveIO
                )
                if (outcome.clearRequested) {
                    _uiState.update { it.copy(terminalEntries = emptyList()) }
                } else {
                    _uiState.update { it.copy(terminalCwd = outcome.newWorkingDir) }
                }
                if (outcome.updatedGitAuthor != null) {
                    updateSettings { it.copy(gitUserName = outcome.updatedGitAuthor) }
                }
                if (outcome.updatedGitToken != null) {
                    updateSettings { it.copy(gitAuthToken = outcome.updatedGitToken) }
                }
                if (outcome.clearGitToken) {
                    updateSettings { it.copy(gitAuthToken = "") }
                }
                if (outcome.workspaceSwitched) {
                    updateSettings {
                        it.copy(
                            safTreeUri = workspace.persistedWorkspaceUri,
                            safTreeName = workspace.workspaceDisplayName
                        )
                    }
                    _uiState.update {
                        it.copy(
                            openTabs = emptyList(),
                            activeFilePath = null,
                            expandedDirs = emptySet(),
                            terminalCwd = ""
                        )
                    }
                    refreshWorkspaceAndGit()
                    postStatus("Cloned repository saved in Download/CodeMob/${workspace.workspaceDisplayName}")
                } else if (outcome.workspaceMutated || outcome.gitMutated) {
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                }
            } catch (e: Exception) {
                appendTerminalLines(listOf(TerminalEntry(terminalSeq++, "Terminal error: ${e.message}", TerminalLineKind.STDERR)))
            } finally {
                _uiState.update { it.copy(isExecuting = false, isGitNetworkBusy = false, isAwaitingStdin = false, stdinPromptLabel = "") }
            }
        }
    }

    private fun appendTerminalLines(entries: List<TerminalEntry>) {
        if (entries.isEmpty()) return
        _uiState.update { s -> s.copy(terminalEntries = (s.terminalEntries + entries).takeLast(400)) }
    }

    private suspend fun reloadOpenTabsFromDisk() {
        val refreshed = _uiState.value.openTabs.mapNotNull { tab ->
            if (workspace.fileExists(tab.relativePath)) {
                val disk = runCatching { workspace.readFile(tab.relativePath) }.getOrDefault(tab.savedContent)
                val safeCursor = tab.fieldValue.selection.start.coerceIn(0, disk.length)
                tab.copy(fieldValue = TextFieldValue(disk, TextRange(safeCursor)), savedContent = disk)
            } else null
        }
        val activeStillValid = refreshed.any { it.relativePath == _uiState.value.activeFilePath }
        val nextActive = if (activeStillValid) _uiState.value.activeFilePath else refreshed.firstOrNull()?.relativePath
        _uiState.update { it.copy(openTabs = refreshed, activeFilePath = nextActive) }
        scheduleDiagnostics(immediate = true)
    }

    // ---------------------------------------------------------
    // Sidebar, Settings & Hardware Shortcuts
    // ---------------------------------------------------------
    fun openSidebar(section: SidebarSection? = null) {
        _uiState.update { it.copy(isSidebarOpen = true, activeSidebarSection = section ?: it.activeSidebarSection) }
        if (section == SidebarSection.GIT || section == SidebarSection.EXPLORER) {
            viewModelScope.launch {
                flushDirtyTabsToDisk()
                refreshWorkspaceAndGit()
            }
        }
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
    // Working-Tree Diff & Revert (All other Git commands run in Terminal)
    // ---------------------------------------------------------
    fun discardFileChanges(path: String) {
        viewModelScope.launch {
            gitEngine.discardFileChanges(path).fold(
                onSuccess = {
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                    postStatus("Reverted ${path.substringAfterLast('/')}")
                },
                onFailure = { postStatus(it.message ?: "Revert failed") }
            )
        }
    }

    fun discardAllChanges() {
        viewModelScope.launch {
            gitEngine.discardAllChanges().fold(
                onSuccess = { count ->
                    reloadOpenTabsFromDisk()
                    refreshWorkspaceAndGit()
                    postStatus("Reverted $count file(s) to HEAD")
                },
                onFailure = { postStatus(it.message ?: "Revert failed") }
            )
        }
    }

    fun openFileDiff(relativePath: String) {
        viewModelScope.launch {
            flushDirtyTabsToDisk()
            runCatching { gitEngine.getFileDiff(relativePath) }.fold(
                onSuccess = { diff ->
                    _uiState.update { it.copy(activeDiffPath = relativePath, activeDiffLines = diff) }
                },
                onFailure = { postStatus("Could not load diff: ${it.message}") }
            )
        }
    }

    fun closeDiffViewer() {
        _uiState.update { it.copy(activeDiffPath = null, activeDiffLines = emptyList()) }
    }

    // ---------------------------------------------------------
    // Real-time GitHub Releases Update Checker (via CODEMOB_UPDATE_URL secret)
    // ---------------------------------------------------------
    fun checkForAppUpdate(silent: Boolean = false) {
        val url = BuildConfig.CODEMOB_UPDATE_URL.trim()
        if (url.isEmpty() || url == "MY_CODEMOB_UPDATE_URL") {
            if (!silent) postStatus("CODEMOB_UPDATE_URL is not configured in project Secrets")
            return
        }
        val installed = AppUpdateChecker.getInstalledVersion(getApplication())
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true, updateError = null) }
            AppUpdateChecker.checkForUpdate(url, installed.versionName).fold(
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
                        postStatus("CodeMob v${installed.versionName} (build ${installed.versionCode}) is up to date")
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
                expectedSizeBytes = release.apkSizeBytes,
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

    fun reportUpdateError(message: String) {
        _uiState.update { it.copy(updateError = message) }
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

    // ---------------------------------------------------------
    // User-Key AI Mode (Smart Accessory Keys + Chatbot Agent)
    // ---------------------------------------------------------
    private fun currentAiConfig(): AiConfig {
        val s = _uiState.value.settings
        val provider = AiProvider.fromId(s.aiProvider)
        return AiConfig(
            provider = provider,
            apiKey = s.aiApiKey.trim(),
            model = s.aiModel.trim().ifBlank { provider.defaultModel },
            baseUrl = s.aiBaseUrl.trim()
        )
    }

    fun openAiChat() {
        _uiState.update { it.copy(isAiChatOpen = true, isSidebarOpen = false, aiChatError = null) }
    }

    fun closeAiChat() {
        _uiState.update { it.copy(isAiChatOpen = false) }
    }

    fun toggleAiIncludeActiveFile() {
        _uiState.update { it.copy(aiIncludeActiveFile = !it.aiIncludeActiveFile) }
    }

    fun clearAiChat() {
        aiChatJob?.cancel()
        aiChatJob = null
        _uiState.update { it.copy(aiMessages = emptyList(), isAiChatLoading = false, aiChatError = null) }
    }

    fun stopAiChatGeneration() {
        aiChatJob?.cancel()
        aiChatJob = null
        _uiState.update { state ->
            val cleaned = if (state.aiMessages.lastOrNull()?.let { !it.isUser && it.content.isBlank() } == true) {
                state.aiMessages.dropLast(1)
            } else {
                state.aiMessages
            }
            state.copy(aiMessages = cleaned, isAiChatLoading = false)
        }
    }

    fun sendAiChatMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _uiState.value.isAiChatLoading) return
        val config = currentAiConfig()
        if (!config.isConfigured) {
            _uiState.update { it.copy(aiChatError = "Add your API key first to chat with CodeMob AI.") }
            return
        }

        val stateSnapshot = _uiState.value
        val activeContext = if (stateSnapshot.aiIncludeActiveFile && stateSnapshot.activeTab != null) {
            val tab = stateSnapshot.activeTab!!
            val diagSummary = stateSnapshot.diagnostics.take(8)
                .joinToString("\n") { "L${it.line}: [${it.severity}] ${it.message}" }
            ActiveCodeContext(
                fileName = tab.fileName,
                languageName = stateSnapshot.activeLanguage.displayName,
                code = tab.fieldValue.text,
                diagnosticsSummary = diagSummary
            )
        } else null

        val priorHistory = stateSnapshot.aiMessages.filter { it.content.isNotBlank() }
        val userMsg = AiChatMessage(id = aiMsgSeq++, isUser = true, content = prompt)
        val botId = aiMsgSeq++
        val streamingBotMsg = AiChatMessage(id = botId, isUser = false, content = "")

        _uiState.update {
            it.copy(
                aiMessages = it.aiMessages + userMsg + streamingBotMsg,
                isAiChatLoading = true,
                aiChatError = null
            )
        }

        aiChatJob?.cancel()
        aiChatJob = viewModelScope.launch {
            val streamedBuffer = StringBuilder()
            try {
                AiAssistantClient.streamChatMessage(
                    config = config,
                    history = priorHistory,
                    userPrompt = prompt,
                    activeCodeContext = activeContext,
                    onDelta = { delta ->
                        streamedBuffer.append(delta)
                        val liveText = streamedBuffer.toString()
                        _uiState.update { state ->
                            state.copy(
                                aiMessages = state.aiMessages.map { msg ->
                                    if (msg.id == botId) msg.copy(content = liveText) else msg
                                }
                            )
                        }
                    },
                    onModelFallback = { notice ->
                        postStatus(notice)
                    }
                ).fold(
                    onSuccess = { streamResult ->
                        _uiState.update { state ->
                            state.copy(
                                aiMessages = state.aiMessages.map { msg ->
                                    if (msg.id == botId) msg.copy(content = streamResult.fullText) else msg
                                },
                                isAiChatLoading = false,
                                aiChatError = null
                            )
                        }
                        if (streamResult.fallbackNotice != null) {
                            updateSettings { it.copy(aiModel = streamResult.usedModel) }
                            postStatus(streamResult.fallbackNotice)
                        }
                    },
                    onFailure = { err ->
                        _uiState.update { state ->
                            val updatedMsgs = if (streamedBuffer.isEmpty()) {
                                state.aiMessages.filterNot { it.id == botId }
                            } else {
                                state.aiMessages
                            }
                            state.copy(
                                aiMessages = updatedMsgs,
                                isAiChatLoading = false,
                                aiChatError = err.message ?: "AI request failed."
                            )
                        }
                    }
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                _uiState.update { state ->
                    val updatedMsgs = if (streamedBuffer.isEmpty()) {
                        state.aiMessages.filterNot { it.id == botId }
                    } else {
                        state.aiMessages
                    }
                    state.copy(aiMessages = updatedMsgs, isAiChatLoading = false)
                }
                throw ce
            } finally {
                aiChatJob = null
            }
        }
    }

    fun insertCodeSnippetFromAi(snippet: String) {
        val active = _uiState.value.activeTab
        if (active == null) {
            postStatus("Open a file first to insert AI code")
            return
        }
        val tf = active.fieldValue
        val start = tf.selection.min.coerceIn(0, tf.text.length)
        val end = tf.selection.max.coerceIn(start, tf.text.length)
        val updated = tf.text.substring(0, start) + snippet + tf.text.substring(end)
        onEditorValueChange(TextFieldValue(updated, TextRange(start + snippet.length)))
        postStatus("Inserted AI snippet into ${active.fileName}")
    }

    private fun scheduleAiAccessoryKeySuggestions() {
        val s = _uiState.value.settings
        if (!s.aiModeEnabled || s.aiApiKey.isBlank()) {
            if (_uiState.value.aiSuggestedKeys.isNotEmpty()) {
                _uiState.update { it.copy(aiSuggestedKeys = emptyList(), isAiSuggestingKeys = false) }
            }
            return
        }
        aiSuggestJob?.cancel()
        aiSuggestJob = viewModelScope.launch {
            delay(1400)
            fetchAiAccessoryKeysInternal()
        }
    }

    fun refreshAiAccessoryKeysNow() {
        val s = _uiState.value.settings
        if (!s.aiModeEnabled || s.aiApiKey.isBlank()) {
            postStatus("Enable AI Mode & enter your API key in Settings")
            return
        }
        aiSuggestJob?.cancel()
        aiSuggestJob = viewModelScope.launch {
            fetchAiAccessoryKeysInternal()
        }
    }

    private suspend fun fetchAiAccessoryKeysInternal() {
        val state = _uiState.value
        val tab = state.activeTab ?: return
        val config = currentAiConfig()
        if (!state.settings.aiModeEnabled || !config.isConfigured) return

        val text = tab.fieldValue.text
        val cursor = tab.fieldValue.selection.start.coerceIn(0, text.length)
        val windowStart = (cursor - 900).coerceAtLeast(0)
        val windowEnd = (cursor + 400).coerceAtMost(text.length)
        val codeWindow = text.substring(windowStart, windowEnd)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)) + 1
        val linePrefix = text.substring(lineStart, cursor)

        _uiState.update { it.copy(isAiSuggestingKeys = true) }
        AiAssistantClient.suggestAccessoryKeys(
            config = config,
            languageName = state.activeLanguage.displayName,
            codeAroundCursor = codeWindow,
            currentLinePrefix = linePrefix
        ).fold(
            onSuccess = { suggestions ->
                _uiState.update {
                    it.copy(
                        aiSuggestedKeys = suggestions,
                        isAiSuggestingKeys = false
                    )
                }
            },
            onFailure = {
                _uiState.update { it.copy(isAiSuggestingKeys = false) }
            }
        )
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
