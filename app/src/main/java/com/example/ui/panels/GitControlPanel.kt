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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.git.DiffLine
import com.example.git.DiffLineType
import com.example.git.GitChangeType
import com.example.git.GitFileStatus
import com.example.ui.IdeUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

/**
 * Minimal Source Control sidebar:
 * Displays ONLY working-tree Changes, diff inspection, and Revert actions.
 * All Git operations (init, add, commit, branch, checkout, pull, push, sync, clone)
 * are executed via commands in the Integrated Terminal (`git help`).
 */
@Composable
fun GitControlPanel(
    state: IdeUiState,
    onRevertFile: (String) -> Unit,
    onRevertAll: () -> Unit,
    onOpenDiff: (String) -> Unit
) {
    val syntax = LocalSyntaxColors.current
    var pendingRevertFile by remember { mutableStateOf<String?>(null) }
    var showRevertAllDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CHANGES",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
                if (state.isGitInitialized) {
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AccountTree,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = state.currentBranch?.name ?: "main",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (state.isGitInitialized && state.gitChanges.isNotEmpty()) {
                TextButton(
                    onClick = { showRevertAllDialog = true },
                    modifier = Modifier.testTag("git_revert_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = "Revert All Changes",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Revert All",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

        if (state.isGitNetworkBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!state.isDeviceFolderMounted) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.AccountTree,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(40.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "No Device Folder Open",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Open a folder on your device in Explorer or clone a GitHub repository in the terminal to track changes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                TerminalGitHintCard(
                    commands = listOf(
                        "git clone https://github.com/user/repo",
                        "git help"
                    )
                )
            }
        } else if (!state.isGitInitialized) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.AccountTree,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(40.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "No Git Repository",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Changes appear here once this folder is initialized in the terminal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                TerminalGitHintCard(
                    commands = listOf(
                        "git init",
                        "git clone https://github.com/user/repo",
                        "git help"
                    )
                )
            }
        } else if (state.gitChanges.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "No Pending Changes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Working tree is clean on '${state.currentBranch?.name ?: "main"}'. Edit and save files to see changes here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                TerminalGitHintCard(
                    commands = listOf(
                        "git status",
                        "git add .",
                        "git commit -m \"message\"",
                        "git sync",
                        "git help"
                    )
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                item {
                    Text(
                        text = "WORKING TREE (${state.gitChanges.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(
                    items = state.gitChanges,
                    key = { "${if (it.isStaged) "S" else "U"}:${it.relativePath}" }
                ) { item ->
                    GitChangeRevertRow(
                        item = item,
                        onOpenDiff = { onOpenDiff(item.relativePath) },
                        onRevert = { pendingRevertFile = item.relativePath }
                    )
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    TerminalGitHintCard(
                        commands = listOf(
                            "git add . && git commit -m \"msg\"",
                            "git push | git pull | git sync",
                            "git help"
                        )
                    )
                }
            }
        }
    }

    if (pendingRevertFile != null) {
        val target = pendingRevertFile!!
        AlertDialog(
            onDismissRequest = { pendingRevertFile = null },
            title = { Text("Revert Changes?") },
            text = {
                Text(
                    text = "Discard uncommitted changes to '$target'? Untracked files will be deleted and modified files restored to HEAD.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRevertFile(target)
                        pendingRevertFile = null
                    },
                    modifier = Modifier.testTag("confirm_revert_file_button")
                ) {
                    Text("Revert", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevertFile = null }) { Text("Cancel") }
            }
        )
    }

    if (showRevertAllDialog) {
        AlertDialog(
            onDismissRequest = { showRevertAllDialog = false },
            title = { Text("Revert All Changes?") },
            text = {
                Text(
                    text = "Discard all ${state.gitChanges.size} uncommitted change(s) and restore the working tree to HEAD?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRevertAll()
                        showRevertAllDialog = false
                    },
                    modifier = Modifier.testTag("confirm_revert_all_button")
                ) {
                    Text("Revert All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevertAllDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TerminalGitHintCard(commands: List<String>) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Git CLI in Terminal",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            commands.forEach { cmd ->
                Text(
                    text = "$ $cmd",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GitChangeRevertRow(
    item: GitFileStatus,
    onOpenDiff: () -> Unit,
    onRevert: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    val badgeColor = when (item.changeType) {
        GitChangeType.MODIFIED -> syntax.warningUnderline
        GitChangeType.ADDED, GitChangeType.UNTRACKED -> syntax.terminalSuccess
        GitChangeType.DELETED -> syntax.errorUnderline
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("git_change_row_${item.relativePath}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDiff)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.changeType.name.first().toString(),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = badgeColor
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.relativePath,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusDetail = buildString {
                    append("+${item.additions}  -${item.deletions}")
                    if (item.isStaged) append("  • staged")
                }
                Text(
                    text = statusDetail,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = if (item.isStaged) syntax.terminalSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onOpenDiff,
                modifier = Modifier.size(34.dp).testTag("git_diff_${item.relativePath}")
            ) {
                Icon(
                    imageVector = Icons.Default.Difference,
                    contentDescription = "View Diff",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onRevert,
                modifier = Modifier.size(34.dp).testTag("git_revert_${item.relativePath}")
            ) {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = "Revert ${item.relativePath}",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun UnifiedDiffModal(
    filePath: String,
    diffLines: List<DiffLine>,
    onClose: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize().testTag("unified_diff_modal")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("DIFF VIEWER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = filePath,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, "Close Diff")
                }
            }
            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(syntax.editorBg)
                    .padding(vertical = 6.dp)
            ) {
                items(diffLines) { line ->
                    val bg = when (line.type) {
                        DiffLineType.ADDED -> syntax.diffAddedBg
                        DiffLineType.REMOVED -> syntax.diffRemovedBg
                        DiffLineType.CONTEXT -> Color.Transparent
                    }
                    val fg = when (line.type) {
                        DiffLineType.ADDED -> syntax.diffAddedText
                        DiffLineType.REMOVED -> syntax.diffRemovedText
                        DiffLineType.CONTEXT -> syntax.plainText.copy(alpha = 0.78f)
                    }
                    val prefix = when (line.type) {
                        DiffLineType.ADDED -> "+"
                        DiffLineType.REMOVED -> "-"
                        DiffLineType.CONTEXT -> " "
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = (line.oldNum?.toString() ?: "").padStart(3),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = syntax.gutterText
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = (line.newNum?.toString() ?: "").padStart(3),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = syntax.gutterText
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "$prefix ${line.text}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            color = fg
                        )
                    }
                }
            }
        }
    }
}
