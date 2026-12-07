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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FullscreenExit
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
import androidx.compose.runtime.remember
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
import com.example.ui.components.EmptyEditorState
import com.example.ui.components.IdeHeaderBar
import com.example.ui.components.IntegratedTerminalPanel
import com.example.ui.components.OpenFileTabsStrip
import com.example.ui.panels.ExplorerPanel
import com.example.ui.panels.ExtensionsPanel
import com.example.ui.panels.GitControlPanel
import com.example.ui.panels.SettingsShortcutsPanel
import com.example.ui.panels.UnifiedDiffModal
import com.example.ui.theme.CodeMobTheme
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

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Back navigation handler for overlays & Zen Mode
    BackHandler(
        enabled = state.activeDiffPath != null ||
            state.isSidebarOpen ||
            state.settings.zenMode ||
            state.isTerminalOpen
    ) {
        when {
            state.activeDiffPath != null -> viewModel.closeDiffViewer()
            state.isSidebarOpen -> viewModel.closeSidebar()
            state.settings.zenMode -> viewModel.toggleZenMode()
            state.isTerminalOpen -> viewModel.toggleTerminal()
        }
    }

    CodeMobTheme(darkTheme = state.settings.darkTheme) {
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
                                onCloseFind = viewModel::toggleFindBar
                            )
                        } else {
                            EmptyEditorState(
                                onOpenDeviceFolder = { openFolderLauncher.launch(null) },
                                onOpenDeviceFile = { openFileLauncher.launch(arrayOf("*/*")) },
                                onOpenExplorer = { viewModel.openSidebar(SidebarSection.EXPLORER) }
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
                                        text = "v${BuildConfig.VERSION_NAME} → ${update.tagName}",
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
                                        text = "Release verified! Tap Install Now to open the verified GitHub APK package.",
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
                        if (state.downloadedUpdateFile != null || update.apkDownloadUrl == null) {
                            Button(
                                onClick = {
                                    val targetUrl = update.apkDownloadUrl ?: update.htmlUrl
                                    if (AppUpdateChecker.isAllowedHttpsUrl(targetUrl)) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                        }
                                    }
                                    viewModel.dismissUpdateDialog()
                                },
                                modifier = Modifier.testTag("update_direct_install_button")
                            ) {
                                Text(if (update.apkDownloadUrl != null) "Install Now" else "Open Release")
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

            // Snackbar feedback host
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (state.isTerminalOpen) 250.dp else 56.dp, start = 16.dp, end = 16.dp)
            )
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
                        icon = Icons.Default.Extension,
                        label = "Extensions",
                        selected = state.activeSidebarSection == SidebarSection.EXTENSIONS,
                        tag = "rail_extensions",
                        onClick = { viewModel.openSidebar(SidebarSection.EXTENSIONS) }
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
                            onCreateFile = { path -> viewModel.createNewFile(path) },
                            onCreateFolder = viewModel::createNewFolder,
                            onRenameNode = viewModel::renameNode,
                            onDeleteNode = viewModel::deleteNode,
                            onRefresh = viewModel::refreshWorkspaceAndGit,
                            onOpenDeviceFolder = onOpenDeviceFolder,
                            onOpenDeviceFile = onOpenDeviceFile,
                            onSwitchToInternalWorkspace = viewModel::switchToInternalWorkspace
                        )
                        SidebarSection.GIT -> GitControlPanel(
                            state = state,
                            onInitRepo = viewModel::initGitRepository,
                            onStageFile = viewModel::stageFile,
                            onUnstageFile = viewModel::unstageFile,
                            onStageAll = viewModel::stageAllFiles,
                            onDiscardFile = viewModel::discardFileChanges,
                            onCommit = viewModel::commitChanges,
                            onCreateBranch = { name -> viewModel.createBranch(name, switchNow = true) },
                            onCheckoutBranch = viewModel::checkoutBranch,
                            onMergeBranch = viewModel::mergeBranch,
                            onDeleteBranch = viewModel::deleteBranch,
                            onAddRemote = viewModel::addGitRemote,
                            onRemoveRemote = viewModel::removeGitRemote,
                            onPull = viewModel::gitPull,
                            onPush = viewModel::gitPush,
                            onCloneRepo = viewModel::gitClone,
                            onUpdateGitToken = { token -> viewModel.updateSettings { it.copy(gitAuthToken = token) } },
                            onOpenDiff = viewModel::openFileDiff
                        )
                        SidebarSection.EXTENSIONS -> ExtensionsPanel(
                            state = state,
                            onToggleInstall = viewModel::setExtensionInstalled,
                            onCreateSampleFile = { ext ->
                                viewModel.createSampleForExtension(ext)
                                if (!isDocked) viewModel.closeSidebar()
                            },
                            onCreateCustomPack = viewModel::createCustomLanguagePack,
                            onDeleteCustomPack = viewModel::deleteCustomExtension
                        )
                        SidebarSection.SETTINGS -> SettingsShortcutsPanel(
                            state = state,
                            onUpdateSettings = viewModel::updateSettings,
                            onUpdateShortcut = viewModel::updateShortcut,
                            onResetShortcuts = viewModel::resetDefaultShortcuts,
                            onTriggerShortcut = { action ->
                                if (!isDocked) viewModel.closeSidebar()
                                viewModel.triggerShortcutAction(action)
                            },
                            onCheckForUpdate = { viewModel.checkForAppUpdate(silent = false) }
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
