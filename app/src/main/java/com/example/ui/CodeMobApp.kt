package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.ui.components.CodeEditorPane
import com.example.ui.components.CodeMobSplashScreen
import com.example.ui.components.EmptyEditorState
import com.example.ui.components.IdeHeaderBar
import com.example.ui.components.IntegratedTerminalPanel
import com.example.ui.components.OpenFileTabsStrip
import com.example.ui.panels.AiChatScreen
import com.example.ui.panels.ExplorerPanel
import com.example.ui.panels.GitControlPanel
import com.example.ui.panels.ReferencePanel
import com.example.ui.panels.SettingsShortcutsPanel
import com.example.ui.panels.UnifiedDiffModal
import com.example.ui.theme.CodeMobTheme
import com.example.ui.theme.EditorColorPalette
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.update.AppUpdateChecker

@Composable
fun CodeMobApp(viewModel: CodeMobViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Zero-permission Android Storage Access Framework (SAF) launchers for real device folders & files
    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) viewModel.onDeviceFolderPicked(uri)
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.onDeviceFilePicked(uri)
    }

    val createFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        if (uri != null) viewModel.onDeviceFileCreated(uri)
    }

    val installedVersion = remember(context) { AppUpdateChecker.getInstalledVersion(context) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val pendingApk = viewModel.uiState.value.downloadedUpdateFile
        if (pendingApk != null) {
            if (AppUpdateChecker.canRequestPackageInstalls(context)) {
                AppUpdateChecker.launchDirectInstall(context, pendingApk).fold(
                    onSuccess = { viewModel.dismissUpdateDialog() },
                    onFailure = { err ->
                        viewModel.reportUpdateError(err.message ?: "Unable to launch package installer.")
                    }
                )
            } else {
                viewModel.reportUpdateError("Enable 'Allow from this source' in Settings, then tap Install Now again.")
            }
        }
    }

    fun triggerDirectApkInstall(apkFile: java.io.File) {
        if (!AppUpdateChecker.canRequestPackageInstalls(context)) {
            viewModel.reportUpdateError("Allow CodeMob to install app updates in Android Settings, then return here.")
            runCatching {
                unknownSourcesLauncher.launch(AppUpdateChecker.buildUnknownSourcesSettingsIntent(context))
            }.onFailure { err ->
                viewModel.reportUpdateError(err.message ?: "Could not open Install Unknown Apps settings.")
            }
            return
        }
        AppUpdateChecker.launchDirectInstall(context, apkFile).fold(
            onSuccess = {
                viewModel.dismissUpdateDialog()
            },
            onFailure = { err ->
                viewModel.reportUpdateError(err.message ?: "Failed to open Android package installer.")
            }
        )
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    var showSplash by rememberSaveable { mutableStateOf(true) }

    // Back navigation handler for overlays, AI Chat & Zen Mode
    BackHandler(
        enabled = state.isAiChatOpen ||
            state.activeDiffPath != null ||
            state.isSidebarOpen ||
            state.settings.zenMode ||
            state.isTerminalOpen
    ) {
        when {
            state.isAiChatOpen -> viewModel.closeAiChat()
            state.activeDiffPath != null -> viewModel.closeDiffViewer()
            state.isSidebarOpen -> viewModel.closeSidebar()
            state.settings.zenMode -> viewModel.toggleZenMode()
            state.isTerminalOpen -> viewModel.toggleTerminal()
        }
    }

    CodeMobTheme(
        darkTheme = state.settings.darkTheme,
        palette = EditorColorPalette.fromId(state.settings.colorPalette)
    ) {
        val syntax = LocalSyntaxColors.current

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .imePadding()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && (keyEvent.isCtrlPressed || keyEvent.isAltPressed)) {
                        val mod = buildString {
                            if (keyEvent.isCtrlPressed) append("Ctrl")
                            if (keyEvent.isAltPressed) {
                                if (isNotEmpty()) append("+")
                                append("Alt")
                            }
                            if (keyEvent.isShiftPressed) {
                                if (isNotEmpty()) append("+")
                                append("Shift")
                            }
                        }
                        val ch = keyEvent.utf16CodePoint
                        val keyChar = if (ch > 0) ch.toChar().uppercaseChar().toString() else ""
                        val matched = state.shortcuts.firstOrNull {
                            it.isEnabled && it.modifier.equals(mod, ignoreCase = true) && it.key.equals(keyChar, ignoreCase = true)
                        }
                        if (matched != null) {
                            viewModel.triggerShortcutAction(matched.actionId)
                            return@onPreviewKeyEvent true
                        }
                    }
                    false
                }
        ) {
            val isExpandedScreen = maxWidth >= 780.dp

            Row(modifier = Modifier.fillMaxSize()) {
                // On tablets / foldables, dock the VS Code Activity Sidebar persistently unless in Zen Mode
                if (isExpandedScreen && !state.settings.zenMode) {
                    ActivitySidebarContainer(
                        state = state,
                        viewModel = viewModel,
                        isDocked = true,
                        onOpenDeviceFolder = { openFolderLauncher.launch(null) },
                        onOpenDeviceFile = { openFileLauncher.launch(arrayOf("*/*")) },
                        onCreateDeviceFile = { createFileLauncher.launch("main.py") },
                        modifier = Modifier
                            .width(340.dp)
                            .fillMaxHeight()
                            .statusBarsPadding()
                    )
                    VerticalDivider(thickness = 1.dp, color = syntax.hairline)
                }

                // Primary Coding Workspace Column
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (!state.settings.zenMode) {
                        IdeHeaderBar(
                            state = state,
                            onToggleSidebar = { viewModel.toggleSidebar() },
                            onBreadcrumbFolderClick = { viewModel.openSidebar(SidebarSection.EXPLORER) },
                            onQuickSwitchFile = { path -> viewModel.openFile(path) },
                            onJumpToSymbol = { line -> viewModel.jumpToLine(line) },
                            onRunFile = { viewModel.executeActiveFile() },
                            onStopProcess = { viewModel.stopRunningProcess() },
                            onToggleTerminal = { viewModel.toggleTerminal() },
                            onCheckSyntax = { viewModel.checkSyntaxNow() },
                            onFormatCode = { viewModel.formatActiveFile() },
                            onSaveFile = { viewModel.saveActiveFile() },
                            onToggleFind = { viewModel.toggleFindBar() },
                            onToggleZen = { viewModel.toggleZenMode() },
                            onToggleTheme = { viewModel.toggleDarkTheme() }
                        )

                        OpenFileTabsStrip(
                            tabs = state.openTabs,
                            activeFilePath = state.activeFilePath,
                            onSelectTab = { viewModel.activateTab(it) },
                            onCloseTab = { viewModel.closeTab(it) }
                        )
                    } else {
                        Spacer(modifier = Modifier.statusBarsPadding())
                    }

                    // Code Editor Surface or Empty State
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (state.activeTab != null) {
                            CodeEditorPane(
                                state = state,
                                onValueChange = viewModel::onEditorValueChange,
                                onInsertQuickToken = viewModel::insertQuickToken,
                                onUndo = viewModel::undo,
                                onRedo = viewModel::redo,
                                onToggleComment = viewModel::toggleCommentActiveLine,
                                onToggleTerminal = viewModel::toggleTerminal,
                                onOpenProblems = { viewModel.selectBottomTab(BottomPanelTab.PROBLEMS) },
                                onOpenGitBranchSwitcher = { viewModel.openSidebar(SidebarSection.GIT) },
                                onFindQueryChange = viewModel::updateFindQuery,
                                onFindNext = viewModel::nextFindMatch,
                                onCloseFind = viewModel::toggleFindBar,
                                onRefreshAiKeys = viewModel::refreshAiAccessoryKeysNow
                            )
                        } else {
                            EmptyEditorState(
                                onOpenDeviceFolder = { openFolderLauncher.launch(null) },
                                onOpenDeviceFile = { openFileLauncher.launch(arrayOf("*/*")) },
                                onCreateDeviceFile = { createFileLauncher.launch("main.py") }
                            )
                        }

                        // Floating Zen Mode Controls
                        if (state.settings.zenMode) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                                    modifier = Modifier.clickable { viewModel.executeActiveFile() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Run", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .clickable { viewModel.toggleZenMode() }
                                        .testTag("exit_zen_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.FullscreenExit, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Exit Zen", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    // Integrated Bottom Terminal Panel (live interactive stdin — no separate input tab)
                    AnimatedVisibility(
                        visible = state.isTerminalOpen,
                        enter = slideInVertically { it },
                        exit = slideOutVertically { it }
                    ) {
                        IntegratedTerminalPanel(
                            state = state,
                            onSelectTab = viewModel::selectBottomTab,
                            onSubmitInput = viewModel::submitTerminalInput,
                            onStopProcess = viewModel::stopRunningProcess,
                            onClearTerminal = viewModel::clearTerminal,
                            onJumpToLine = { line -> viewModel.jumpToLine(line) },
                            onToggleExpand = viewModel::toggleTerminalExpanded,
                            onClose = viewModel::toggleTerminal
                        )
                    }
                }
            }

            // Compact Mobile Slide-Over Activity Sidebar Drawer
            if (!isExpandedScreen) {
                AnimatedVisibility(
                    visible = state.isSidebarOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { viewModel.closeSidebar() }
                    )
                }

                AnimatedVisibility(
                    visible = state.isSidebarOpen,
                    enter = slideInHorizontally { -it },
                    exit = slideOutHorizontally { -it }
                ) {
                    ActivitySidebarContainer(
                        state = state,
                        viewModel = viewModel,
                        isDocked = false,
                        onOpenDeviceFolder = { openFolderLauncher.launch(null) },
                        onOpenDeviceFile = { openFileLauncher.launch(arrayOf("*/*")) },
                        onCreateDeviceFile = { createFileLauncher.launch("main.py") },
                        modifier = Modifier
                            .fillMaxWidth(0.90f)
                            .fillMaxHeight()
                            .statusBarsPadding()
                    )
                }
            }

            // Unified Git Diff Modal
            if (state.activeDiffPath != null) {
                Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                    UnifiedDiffModal(
                        filePath = state.activeDiffPath!!,
                        diffLines = state.activeDiffLines,
                        onClose = viewModel::closeDiffViewer
                    )
                }
            }

            // Background GitHub Releases Update Popup
            val update = state.availableUpdate
            if (update != null) {
                AlertDialog(
                    onDismissRequest = { if (!state.isDownloadingUpdate) viewModel.dismissUpdateDialog() },
                    icon = { Icon(Icons.Default.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary) },
                    title = {
                        Text(
                            text = "CodeMob Update Available",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = update.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "v${installedVersion.versionName} → ${update.tagName}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 150.dp)
                            ) {
                                Text(
                                    text = update.notes.ifBlank { "A newer CodeMob release is available on GitHub." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(10.dp)
                                )
                            }

                            if (update.apkFileName != null) {
                                val sizeMb = String.format("%.1f MB", update.apkSizeBytes / (1024.0 * 1024.0))
                                Text(
                                    text = "Release APK: ${update.apkFileName} ($sizeMb)",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (state.isDownloadingUpdate) {
                                LinearProgressIndicator(
                                    progress = { state.updateDownloadProgress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "Downloading release package... ${(state.updateDownloadProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            if (state.downloadedUpdateFile != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "APK verified & ready! Tap Install Now to launch the Android installer directly.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            val errText = state.updateError
                            if (errText != null) {
                                Text(
                                    text = errText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    },
                    confirmButton = {
                        val downloadedApk = state.downloadedUpdateFile
                        if (downloadedApk != null) {
                            Button(
                                onClick = { triggerDirectApkInstall(downloadedApk) },
                                modifier = Modifier.testTag("update_direct_install_button")
                            ) {
                                Text("Install Now")
                            }
                        } else if (update.apkDownloadUrl == null) {
                            Button(
                                onClick = {
                                    if (AppUpdateChecker.isAllowedHttpsUrl(update.htmlUrl)) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.htmlUrl)))
                                        }
                                    }
                                    viewModel.dismissUpdateDialog()
                                },
                                modifier = Modifier.testTag("update_open_release_button")
                            ) {
                                Text("Open Release")
                            }
                        } else {
                            Button(
                                onClick = viewModel::downloadLatestRelease,
                                enabled = !state.isDownloadingUpdate,
                                modifier = Modifier.testTag("update_proceed_button")
                            ) {
                                Text(if (state.isDownloadingUpdate) "Downloading..." else "Update Now")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = viewModel::dismissUpdateDialog,
                            enabled = !state.isDownloadingUpdate
                        ) {
                            Text("Later")
                        }
                    }
                )
            }

            // Dedicated Full-Screen AI Agent Chatbot Page
            AnimatedVisibility(
                visible = state.isAiChatOpen,
                enter = slideInVertically { it / 6 } + fadeIn(),
                exit = slideOutVertically { it / 6 } + fadeOut()
            ) {
                AiChatScreen(
                    state = state,
                    onClose = viewModel::closeAiChat,
                    onSendPrompt = viewModel::sendAiChatMessage,
                    onStopGeneration = viewModel::stopAiChatGeneration,
                    onToggleIncludeFile = viewModel::toggleAiIncludeActiveFile,
                    onClearChat = viewModel::clearAiChat,
                    onInsertCodeSnippet = viewModel::insertCodeSnippetFromAi,
                    onUpdateSettings = viewModel::updateSettings
                )
            }

            // Snackbar feedback host
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (state.isTerminalOpen) 250.dp else 56.dp, start = 16.dp, end = 16.dp)
            )

            // Living Animated Splash Screen Overlay on cold launch
            if (showSplash) {
                CodeMobSplashScreen(
                    onFinished = { showSplash = false }
                )
            }
        }
    }
}

@Composable
private fun ActivitySidebarContainer(
    state: IdeUiState,
    viewModel: CodeMobViewModel,
    isDocked: Boolean,
    onOpenDeviceFolder: () -> Unit,
    onOpenDeviceFile: () -> Unit,
    onCreateDeviceFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val syntax = LocalSyntaxColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier.testTag("activity_sidebar")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // CodeMob Brand Title Header moved into Sidebar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "CodeMob",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("sidebar_brand_title")
                        )
                        Text(
                            text = "Mobile IDE • v${BuildConfig.VERSION_NAME}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isDocked) {
                    IconButton(
                        onClick = viewModel::closeSidebar,
                        modifier = Modifier.size(36.dp).testTag("close_sidebar_button")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close Sidebar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // VS Code-style Vertical Activity Rail (Docs removed)
                Column(
                    modifier = Modifier
                        .width(54.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActivityRailIcon(
                        icon = Icons.Default.Folder,
                        label = "Explorer",
                        selected = state.activeSidebarSection == SidebarSection.EXPLORER,
                        tag = "rail_explorer",
                        onClick = { viewModel.openSidebar(SidebarSection.EXPLORER) }
                    )
                    ActivityRailIcon(
                        icon = Icons.Default.AccountTree,
                        label = "Git",
                        selected = state.activeSidebarSection == SidebarSection.GIT,
                        badgeCount = if (state.isGitInitialized) state.gitChanges.size else 0,
                        tag = "rail_git",
                        onClick = { viewModel.openSidebar(SidebarSection.GIT) }
                    )
                    ActivityRailIcon(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        label = "Supported Languages & Commands",
                        selected = state.activeSidebarSection == SidebarSection.REFERENCE,
                        tag = "rail_reference",
                        onClick = { viewModel.openSidebar(SidebarSection.REFERENCE) }
                    )
                    ActivityRailIcon(
                        icon = Icons.Default.AutoAwesome,
                        label = "AI Agent Chatbot",
                        selected = state.isAiChatOpen,
                        tag = "rail_ai_chat",
                        onClick = { viewModel.openAiChat() }
                    )
                    Spacer(Modifier.weight(1f))
                    ActivityRailIcon(
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        selected = state.activeSidebarSection == SidebarSection.SETTINGS,
                        tag = "rail_settings",
                        onClick = { viewModel.openSidebar(SidebarSection.SETTINGS) }
                    )
                }

                VerticalDivider(thickness = 1.dp, color = syntax.hairline)

                // Active Sidebar Panel Content
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.activeSidebarSection) {
                        SidebarSection.EXPLORER -> ExplorerPanel(
                            state = state,
                            onOpenFile = { path -> viewModel.openFile(path, closeSidebar = !isDocked) },
                            onToggleDir = viewModel::toggleDirectory,
                            onCreateFileInFolder = { path -> viewModel.createNewFile(path) },
                            onCreateFolderInFolder = viewModel::createNewFolder,
                            onRenameNode = viewModel::renameNode,
                            onDeleteNode = viewModel::deleteNode,
                            onRefresh = viewModel::refreshWorkspaceAndGit,
                            onOpenDeviceFolder = onOpenDeviceFolder,
                            onOpenDeviceFile = onOpenDeviceFile,
                            onCreateDeviceFile = onCreateDeviceFile,
                            onCloseMountedFolder = viewModel::closeMountedFolder
                        )
                        SidebarSection.GIT -> GitControlPanel(
                            state = state,
                            onRevertFile = viewModel::discardFileChanges,
                            onRevertAll = viewModel::discardAllChanges,
                            onOpenDiff = viewModel::openFileDiff
                        )
                        SidebarSection.REFERENCE -> ReferencePanel(
                            onRunQuickCommand = { cmd ->
                                if (!isDocked) viewModel.closeSidebar()
                                viewModel.runTerminalCommand(cmd)
                            }
                        )
                        SidebarSection.SETTINGS -> SettingsShortcutsPanel(
                            state = state,
                            onUpdateSettings = viewModel::updateSettings,
                            onCheckForUpdate = { viewModel.checkForAppUpdate(silent = false) },
                            onOpenAiChat = viewModel::openAiChat
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRailIcon(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    tag: String,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}
