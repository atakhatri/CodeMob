package com.example.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.workspace.WorkspaceNode
import com.example.engine.LanguageRegistry
import com.example.git.GitChangeType
import com.example.ui.IdeUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

@Composable
fun ExplorerPanel(
    state: IdeUiState,
    onOpenFile: (String) -> Unit,
    onToggleDir: (String) -> Unit,
    onCreateFileInFolder: (String) -> Unit,
    onCreateFolderInFolder: (String) -> Unit,
    onRenameNode: (String, String) -> Unit,
    onDeleteNode: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenDeviceFolder: () -> Unit,
    onOpenDeviceFile: () -> Unit,
    onCreateDeviceFile: () -> Unit,
    onCloseMountedFolder: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    var searchQuery by remember { mutableStateOf("") }
    var dialogMode by remember { mutableStateOf<String?>(null) } // "file", "folder", "rename"
    var dialogTargetPrefix by remember { mutableStateOf("") }
    var dialogInput by remember { mutableStateOf("") }

    val gitMap = remember(state.gitChanges, state.isGitInitialized) {
        if (state.isGitInitialized) state.gitChanges.associateBy { it.relativePath } else emptyMap()
    }

    val filteredNodes = remember(state.workspaceNodes, state.allFilePaths, searchQuery) {
        if (searchQuery.isBlank()) {
            state.workspaceNodes
        } else {
            val q = searchQuery.trim().lowercase()
            state.allFilePaths
                .filter { it.lowercase().contains(q) }
                .map { rel ->
                    WorkspaceNode(
                        name = rel.removePrefix("@device/"),
                        relativePath = rel,
                        isDirectory = false,
                        depth = 0,
                        extension = rel.substringAfterLast('.', "").lowercase()
                    )
                }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Panel Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "EXPLORER",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
            Row {
                IconButton(
                    onClick = {
                        if (state.isDeviceFolderMounted) {
                            dialogMode = "file"
                            dialogTargetPrefix = ""
                            dialogInput = ""
                        } else {
                            onCreateDeviceFile()
                        }
                    },
                    modifier = Modifier.size(36.dp).testTag("explorer_new_file_button")
                ) {
                    Icon(Icons.Default.NoteAdd, "New File", modifier = Modifier.size(18.dp))
                }
                if (state.isDeviceFolderMounted) {
                    IconButton(
                        onClick = {
                            dialogMode = "folder"
                            dialogTargetPrefix = ""
                            dialogInput = ""
                        },
                        modifier = Modifier.size(36.dp).testTag("explorer_new_folder_button")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, "New Folder", modifier = Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Refresh, "Refresh", modifier = Modifier.size(18.dp))
                }
            }
        }

        // Direct Device Storage Actions (Open Folder, Open File, New File on Device)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenDeviceFolder)
                    .testTag("explorer_open_device_folder")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Folder",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenDeviceFile)
                    .testTag("explorer_open_device_file")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.InsertDriveFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Open File",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onCreateDeviceFile)
                    .testTag("explorer_create_device_file")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        "New File",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }

        // Active Device Folder Banner
        if (state.isDeviceFolderMounted) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.isDownloadsCloneMounted) {
                            "Downloads/CodeMob/${state.workspaceName}"
                        } else {
                            "Device: ${state.workspaceName}"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Close",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onCloseMountedFolder)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("close_mounted_folder_button")
                    )
                }
            }
        }

        // Quick Search Input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Filter files...", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(16.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

        // Device File Tree
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            if (filteredNodes.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "No matching files."
                                state.isDeviceFolderMounted -> "This folder is empty. Tap + to create a file or folder."
                                else -> "No device folder open. Tap Folder, Open File, New File, or run 'git clone <url>' in Terminal."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(filteredNodes, key = { it.relativePath }) { node ->
                val isExpanded = node.relativePath in state.expandedDirs
                val isActive = node.relativePath == state.activeFilePath
                val gitStatus = gitMap[node.relativePath]
                var showMenu by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else Color.Transparent
                        )
                        .clickable {
                            if (node.isDirectory) onToggleDir(node.relativePath)
                            else onOpenFile(node.relativePath)
                        }
                        .padding(
                            start = (10 + node.depth * 14).dp,
                            end = 4.dp,
                            top = 7.dp,
                            bottom = 7.dp
                        )
                        .testTag("tree_node_${node.relativePath}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (node.isDirectory) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    } else {
                        Spacer(Modifier.width(18.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(LanguageRegistry.accentColorForExtension(node.extension)))
                        )
                        Spacer(Modifier.width(7.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = node.name,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (gitStatus != null) {
                        val badge = when (gitStatus.changeType) {
                            GitChangeType.MODIFIED -> "M"
                            GitChangeType.UNTRACKED, GitChangeType.ADDED -> "U"
                            GitChangeType.DELETED -> "D"
                        }
                        val badgeColor = when (gitStatus.changeType) {
                            GitChangeType.MODIFIED -> syntax.warningUnderline
                            GitChangeType.UNTRACKED, GitChangeType.ADDED -> syntax.terminalSuccess
                            GitChangeType.DELETED -> syntax.errorUnderline
                        }
                        Text(
                            text = badge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Options for ${node.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            if (node.isDirectory) {
                                DropdownMenuItem(
                                    text = { Text("New File Here") },
                                    leadingIcon = { Icon(Icons.Default.NoteAdd, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showMenu = false
                                        dialogMode = "file"
                                        dialogTargetPrefix = "${node.relativePath}/"
                                        dialogInput = ""
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("New Folder Here") },
                                    leadingIcon = { Icon(Icons.Default.CreateNewFolder, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showMenu = false
                                        dialogMode = "folder"
                                        dialogTargetPrefix = "${node.relativePath}/"
                                        dialogInput = ""
                                    }
                                )
                            }
                            val isExternalFile = node.relativePath.startsWith("@device/")
                            if (!isExternalFile) {
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showMenu = false
                                        dialogMode = "rename"
                                        dialogTargetPrefix = node.relativePath
                                        dialogInput = node.name
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (isExternalFile) "Remove from List" else "Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showMenu = false
                                    onDeleteNode(node.relativePath)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Create / Rename Dialog (inside mounted device folder)
    if (dialogMode != null) {
        val title = when (dialogMode) {
            "file" -> if (dialogTargetPrefix.isEmpty()) "New File" else "New File in $dialogTargetPrefix"
            "folder" -> if (dialogTargetPrefix.isEmpty()) "New Folder" else "New Folder in $dialogTargetPrefix"
            else -> "Rename Item"
        }
        val placeholder = when (dialogMode) {
            "file" -> "e.g., main.py, app.cpp, Main.java"
            "folder" -> "e.g., src or modules"
            else -> "New name"
        }
        AlertDialog(
            onDismissRequest = { dialogMode = null },
            title = { Text(title, style = MaterialTheme.typography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = dialogInput,
                    onValueChange = { dialogInput = it },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("explorer_dialog_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = dialogInput.trim()
                        if (trimmed.isNotEmpty()) {
                            when (dialogMode) {
                                "file" -> onCreateFileInFolder(dialogTargetPrefix + trimmed)
                                "folder" -> onCreateFolderInFolder(dialogTargetPrefix + trimmed)
                                "rename" -> onRenameNode(dialogTargetPrefix, trimmed)
                            }
                        }
                        dialogMode = null
                    },
                    modifier = Modifier.testTag("explorer_dialog_confirm")
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogMode = null }) { Text("Cancel") }
            }
        )
    }
}
