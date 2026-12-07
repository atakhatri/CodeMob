package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.DocumentSymbol
import com.example.engine.LanguageRegistry
import com.example.ui.IdeUiState
import com.example.ui.OpenFileTab
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

@Composable
fun IdeHeaderBar(
    state: IdeUiState,
    onToggleSidebar: () -> Unit,
    onBreadcrumbFolderClick: () -> Unit,
    onQuickSwitchFile: (String) -> Unit,
    onJumpToSymbol: (Int) -> Unit,
    onRunFile: () -> Unit,
    onStopProcess: () -> Unit,
    onToggleTerminal: () -> Unit,
    onCheckSyntax: () -> Unit,
    onFormatCode: () -> Unit,
    onSaveFile: () -> Unit,
    onToggleFind: () -> Unit,
    onToggleZen: () -> Unit,
    onToggleTheme: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showFileSwitcher by remember { mutableStateOf(false) }
    var showSymbolPicker by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Sidebar drawer button
                Box {
                    IconButton(
                        onClick = onToggleSidebar,
                        modifier = Modifier.testTag("sidebar_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Toggle Sidebar",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (state.isGitInitialized && state.gitChanges.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }

                // Dynamic Breadcrumb Navigation Bar (workspace folder -> subdirs -> file -> symbol)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BreadcrumbSegment(
                        text = state.workspaceName,
                        isAccent = false,
                        onClick = onBreadcrumbFolderClick
                    )

                    val activePath = state.activeFilePath
                    if (!activePath.isNullOrBlank()) {
                        val segments = activePath.removePrefix("@device/").split('/')
                        segments.forEachIndexed { idx, seg ->
                            val isFile = idx == segments.lastIndex
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(14.dp)
                            )
                            if (isFile) {
                                Box {
                                    BreadcrumbSegment(
                                        text = seg,
                                        isAccent = true,
                                        dotColor = Color(state.activeLanguage.accentHex),
                                        onClick = { showFileSwitcher = true }
                                    )
                                    DropdownMenu(
                                        expanded = showFileSwitcher,
                                        onDismissRequest = { showFileSwitcher = false }
                                    ) {
                                        state.allFilePaths.forEach { filePath ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = filePath.removePrefix("@device/"),
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 12.sp
                                                    )
                                                },
                                                onClick = {
                                                    showFileSwitcher = false
                                                    onQuickSwitchFile(filePath)
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                BreadcrumbSegment(
                                    text = seg,
                                    isAccent = false,
                                    onClick = onBreadcrumbFolderClick
                                )
                            }
                        }

                        if (state.documentSymbols.isNotEmpty()) {
                            val currentSym: DocumentSymbol = state.activeSymbol ?: state.documentSymbols.first()
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(14.dp)
                            )
                            Box {
                                BreadcrumbSegment(
                                    text = "${currentSym.kind} ${currentSym.name}",
                                    isAccent = false,
                                    textColor = syntax.function,
                                    onClick = { showSymbolPicker = true }
                                )
                                DropdownMenu(
                                    expanded = showSymbolPicker,
                                    onDismissRequest = { showSymbolPicker = false }
                                ) {
                                    state.documentSymbols.forEach { sym ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = sym.kind,
                                                        color = syntax.keyword,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 11.sp
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = sym.name,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 12.sp
                                                    )
                                                    Spacer(Modifier.width(12.dp))
                                                    Text(
                                                        text = "L${sym.lineNumber}",
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            },
                                            onClick = {
                                                showSymbolPicker = false
                                                onJumpToSymbol(sym.lineNumber)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Terminal Toggle Button:
                // - When no file is open: occupies the Run button's slot
                // - When a file is opened: shifts left as the Run/Stop button appears in its place
                IconButton(
                    onClick = onToggleTerminal,
                    modifier = Modifier.testTag("header_terminal_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = if (state.isTerminalOpen) "Hide Terminal" else "Open Terminal",
                        tint = if (state.isTerminalOpen) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }

                // Run / Stop Primary Action (visible only when a file is open)
                AnimatedVisibility(
                    visible = state.activeTab != null,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    if (state.isExecuting) {
                        IconButton(
                            onClick = onStopProcess,
                            modifier = Modifier.testTag("stop_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop Running Program",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onRunFile,
                            modifier = Modifier.testTag("run_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Run Active File",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                // Overflow Actions Menu
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("header_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Run and Editor Menu",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Run Active File") },
                            leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.secondary) },
                            onClick = { showOverflowMenu = false; onRunFile() }
                        )
                        DropdownMenuItem(
                            text = { Text("Check Syntax & Diagnostics") },
                            leadingIcon = { Icon(Icons.Default.BugReport, null) },
                            onClick = { showOverflowMenu = false; onCheckSyntax() }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Save File") },
                            leadingIcon = { Icon(Icons.Default.Save, null) },
                            onClick = { showOverflowMenu = false; onSaveFile() }
                        )
                        DropdownMenuItem(
                            text = { Text("Format Document") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.FormatAlignLeft, null) },
                            onClick = { showOverflowMenu = false; onFormatCode() }
                        )
                        DropdownMenuItem(
                            text = { Text("Find in File") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            onClick = { showOverflowMenu = false; onToggleFind() }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Distraction-Free Zen Mode") },
                            leadingIcon = { Icon(Icons.Default.Fullscreen, null) },
                            onClick = { showOverflowMenu = false; onToggleZen() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (state.settings.darkTheme) "Switch to Light Theme" else "Switch to Dark Theme") },
                            leadingIcon = {
                                Icon(
                                    if (state.settings.darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                    null
                                )
                            },
                            onClick = { showOverflowMenu = false; onToggleTheme() }
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)
        }
    }
}

@Composable
private fun BreadcrumbSegment(
    text: String,
    isAccent: Boolean,
    dotColor: Color? = null,
    textColor: Color? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 12.sp,
            fontWeight = if (isAccent) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor ?: if (isAccent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun OpenFileTabsStrip(
    tabs: List<OpenFileTab>,
    activeFilePath: String?,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit
) {
    if (tabs.isEmpty()) return
    val syntax = LocalSyntaxColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val selected = tab.relativePath == activeFilePath
            val ext = tab.fileName.substringAfterLast('.', "")
            val accent = Color(LanguageRegistry.accentColorForExtension(ext))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.surfaceVariant
                        else Color.Transparent
                    )
                    .clickable { onSelectTab(tab.relativePath) }
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    .testTag("tab_${tab.fileName}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.fileName,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (tab.isDirty) {
                    Spacer(Modifier.width(5.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .clickable { onCloseTab(tab.relativePath) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close ${tab.fileName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
    HorizontalDivider(thickness = 1.dp, color = syntax.hairline)
}

@Composable
fun EmptyEditorState(
    onOpenDeviceFolder: () -> Unit,
    onOpenDeviceFile: () -> Unit,
    onCreateDeviceFile: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Code,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Ready to Code",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Open a folder or file on your device, create a new device file, or clone a GitHub repository in the terminal.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .clickable(onClick = onOpenDeviceFolder)
                    .testTag("empty_open_device_folder")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.FolderOpen, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Folder", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onOpenDeviceFile)
                    .testTag("empty_open_device_file")
            ) {
                Text(
                    "Open File",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onCreateDeviceFile)
                    .testTag("empty_create_device_file")
            ) {
                Text(
                    "New File",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
