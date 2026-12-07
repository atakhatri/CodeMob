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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GitControlPanel(
    state: IdeUiState,
    onInitRepo: () -> Unit,
    onStageFile: (String) -> Unit,
    onUnstageFile: (String) -> Unit,
    onStageAll: () -> Unit,
    onDiscardFile: (String) -> Unit,
    onCommit: (String) -> Unit,
    onCreateBranch: (String) -> Unit,
    onCheckoutBranch: (String) -> Unit,
    onMergeBranch: (String) -> Unit,
    onDeleteBranch: (String) -> Unit,
    onAddRemote: (String, String) -> Unit,
    onRemoveRemote: (String) -> Unit,
    onPull: (String) -> Unit,
    onPush: (String) -> Unit,
    onCloneRepo: (String) -> Unit,
    onUpdateGitToken: (String) -> Unit,
    onOpenDiff: (String) -> Unit
) {
    val syntax = LocalSyntaxColors.current
    var commitMessage by remember { mutableStateOf("") }
    var showNewBranchDialog by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }
    var showAddRemoteDialog by remember { mutableStateOf(false) }
    var remoteNameInput by remember { mutableStateOf("origin") }
    var remoteUrlInput by remember { mutableStateOf("") }
    var showCloneDialog by remember { mutableStateOf(false) }
    var cloneUrlInput by remember { mutableStateOf("") }
    var activeSubTab by remember { mutableStateOf(0) } // 0=Changes, 1=Branches, 2=Remotes, 3=Log
    var tokenDraft by remember(state.settings.gitAuthToken) { mutableStateOf(state.settings.gitAuthToken) }
    var showToken by remember { mutableStateOf(false) }

    val staged = remember(state.gitChanges) { state.gitChanges.filter { it.isStaged } }
    val unstaged = remember(state.gitChanges) { state.gitChanges.filter { !it.isStaged } }

    Column(modifier = Modifier.fillMaxSize()) {
        // Uninitialized state — No Git source control until `git init` or `git clone`
        if (!state.isGitInitialized) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SOURCE CONTROL",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
            }
            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

            if (state.isGitNetworkBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.AccountTree,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "No Git Repository",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "This workspace (${state.workspaceName}) is not tracked by Git yet. Initialize a live repository or run `git init` and `git add .` in the terminal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onInitRepo,
                    enabled = !state.isGitNetworkBusy,
                    modifier = Modifier.fillMaxWidth().testTag("git_init_button")
                ) {
                    Icon(Icons.Default.AccountTree, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Initialize Repository (git init)")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showCloneDialog = true },
                    enabled = !state.isGitNetworkBusy,
                    modifier = Modifier.fillMaxWidth().testTag("git_clone_button")
                ) {
                    Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clone from GitHub")
                }
            }
        } else {
            // Initialized Live Git Repository UI
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "SOURCE CONTROL",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountTree, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = state.currentBranch?.name ?: "main",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showNewBranchDialog = true },
                    modifier = Modifier.testTag("git_new_branch_button")
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Branch", fontSize = 12.sp)
                }
            }

            if (state.isGitNetworkBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Sub-tabs: Changes | Branches | Remotes | Log
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    "Changes (${state.gitChanges.size})",
                    "Branch (${state.branches.size})",
                    "Remote (${state.remotes.size})",
                    "Log (${state.commits.size})"
                ).forEachIndexed { idx, label ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (activeSubTab == idx) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { activeSubTab = idx }
                            .testTag("git_subtab_$idx")
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.sp,
                            fontWeight = if (activeSubTab == idx) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (activeSubTab == idx) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

            when (activeSubTab) {
                0 -> {
                    // Commit composer + Staged / Unstaged Changes
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        OutlinedTextField(
                            value = commitMessage,
                            onValueChange = { commitMessage = it },
                            placeholder = { Text("Commit message...", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("git_commit_message_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (commitMessage.isNotBlank() && staged.isNotEmpty()) {
                                        onCommit(commitMessage)
                                        commitMessage = ""
                                    }
                                },
                                enabled = commitMessage.isNotBlank() && staged.isNotEmpty(),
                                modifier = Modifier.weight(1f).testTag("git_commit_button")
                            ) {
                                Icon(Icons.Default.Commit, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Commit (${staged.size})", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onStageAll,
                                enabled = unstaged.isNotEmpty(),
                                modifier = Modifier.testTag("git_stage_all_button")
                            ) {
                                Text("git add .", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                            }
                        }

                        if (staged.isEmpty() && unstaged.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Stage files (`git add .` or +) before committing.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        if (state.gitChanges.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Working tree clean on '${state.currentBranch?.name ?: "main"}'.\nEdit and save files to track changes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (staged.isNotEmpty()) {
                                    item {
                                        Text(
                                            "STAGED CHANGES (${staged.size})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = syntax.terminalSuccess,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    items(staged, key = { "s_${it.relativePath}" }) { item ->
                                        GitChangeRow(
                                            item = item,
                                            onToggleStage = { onUnstageFile(item.relativePath) },
                                            onOpenDiff = { onOpenDiff(item.relativePath) },
                                            onDiscard = null
                                        )
                                    }
                                }
                                if (unstaged.isNotEmpty()) {
                                    item {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "UNSTAGED / UNTRACKED (${unstaged.size})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = syntax.warningUnderline,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    items(unstaged, key = { "u_${it.relativePath}" }) { item ->
                                        GitChangeRow(
                                            item = item,
                                            onToggleStage = { onStageFile(item.relativePath) },
                                            onOpenDiff = { onOpenDiff(item.relativePath) },
                                            onDiscard = { onDiscardFile(item.relativePath) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Branches switcher & merge manager
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.branches, key = { "${it.workspaceKey}:${it.name}" }) { branch ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (branch.isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !branch.isCurrent) { onCheckoutBranch(branch.name) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (branch.isCurrent) Icons.Default.Check else Icons.Default.AccountTree,
                                        contentDescription = null,
                                        tint = if (branch.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = branch.name,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val headShort = branch.headCommitId.take(7).ifBlank { "unborn" }
                                        Text(
                                            text = if (branch.isCurrent) "Active HEAD • $headShort" else "Tap to checkout • $headShort",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!branch.isCurrent) {
                                        IconButton(
                                            onClick = { onMergeBranch(branch.name) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.CallMerge,
                                                contentDescription = "Merge ${branch.name}",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        if (branch.name != "main") {
                                            IconButton(
                                                onClick = { onDeleteBranch(branch.name) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Delete ${branch.name}",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    // Remotes: Add Remote, GitHub PAT, Pull, Push
                    val defaultRemote = state.remotes.firstOrNull { it.name == "origin" }?.name
                        ?: state.remotes.firstOrNull()?.name ?: "origin"

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onPull(defaultRemote) },
                                    enabled = state.remotes.isNotEmpty() && !state.isGitNetworkBusy,
                                    modifier = Modifier.weight(1f).testTag("git_pull_button")
                                ) {
                                    Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Pull", fontSize = 12.sp)
                                }
                                Button(
                                    onClick = { onPush(defaultRemote) },
                                    enabled = state.remotes.isNotEmpty() && !state.isGitNetworkBusy,
                                    modifier = Modifier.weight(1f).testTag("git_push_button")
                                ) {
                                    Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Push", fontSize = 12.sp)
                                }
                            }
                        }

                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        "GitHub Personal Access Token (for Push / Private Pull)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = tokenDraft,
                                        onValueChange = {
                                            tokenDraft = it
                                            onUpdateGitToken(it)
                                        },
                                        placeholder = { Text("ghp_...", fontSize = 12.sp) },
                                        singleLine = true,
                                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showToken = !showToken }) {
                                                Icon(
                                                    if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                    contentDescription = "Toggle token visibility",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("git_pat_input")
                                    )
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "CONFIGURED REMOTES",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(
                                    onClick = {
                                        remoteNameInput = if (state.remotes.none { it.name == "origin" }) "origin" else ""
                                        remoteUrlInput = ""
                                        showAddRemoteDialog = true
                                    },
                                    modifier = Modifier.testTag("git_add_remote_button")
                                ) {
                                    Icon(Icons.Default.Add, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Remote", fontSize = 11.sp)
                                }
                            }
                        }

                        if (state.remotes.isEmpty()) {
                            item {
                                Text(
                                    "No remotes linked. Add a GitHub repository URL (https://github.com/owner/repo) or run `git remote add origin <url>`.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(state.remotes, key = { "${it.workspaceKey}:${it.name}" }) { remote ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Link, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = remote.name,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = remote.url,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { onRemoveRemote(remote.name) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Remove ${remote.name}",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    // Commit History Log
                    val fmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
                    if (state.commits.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No commits yet.\nStage files with `git add .` and create your first commit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.commits, key = { it.id }) { commit ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Surface(
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Text(
                                                        text = commit.shortHash,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = commit.branchName,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                            Text(
                                                text = fmt.format(Date(commit.timestamp)),
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = commit.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "${commit.author} • ${commit.changedSummary}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewBranchDialog) {
        AlertDialog(
            onDismissRequest = { showNewBranchDialog = false },
            title = { Text("Create & Switch Branch") },
            text = {
                OutlinedTextField(
                    value = newBranchName,
                    onValueChange = { newBranchName = it },
                    placeholder = { Text("e.g., feature/parser") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_branch_name_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newBranchName.isNotBlank()) {
                            onCreateBranch(newBranchName)
                            newBranchName = ""
                        }
                        showNewBranchDialog = false
                    },
                    modifier = Modifier.testTag("confirm_new_branch_button")
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewBranchDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddRemoteDialog) {
        AlertDialog(
            onDismissRequest = { showAddRemoteDialog = false },
            title = { Text("Add GitHub Remote") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = remoteNameInput,
                        onValueChange = { remoteNameInput = it },
                        label = { Text("Remote Name") },
                        placeholder = { Text("origin") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = remoteUrlInput,
                        onValueChange = { remoteUrlInput = it },
                        label = { Text("GitHub HTTPS URL") },
                        placeholder = { Text("https://github.com/owner/repo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("git_remote_url_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (remoteNameInput.isNotBlank() && remoteUrlInput.isNotBlank()) {
                            onAddRemote(remoteNameInput.trim(), remoteUrlInput.trim())
                        }
                        showAddRemoteDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRemoteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCloneDialog) {
        AlertDialog(
            onDismissRequest = { showCloneDialog = false },
            title = { Text("Clone GitHub Repository") },
            text = {
                OutlinedTextField(
                    value = cloneUrlInput,
                    onValueChange = { cloneUrlInput = it },
                    label = { Text("Repository HTTPS URL") },
                    placeholder = { Text("https://github.com/owner/repo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("git_clone_url_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (cloneUrlInput.isNotBlank()) {
                            onCloneRepo(cloneUrlInput.trim())
                            cloneUrlInput = ""
                        }
                        showCloneDialog = false
                    }
                ) { Text("Clone") }
            },
            dismissButton = {
                TextButton(onClick = { showCloneDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun GitChangeRow(
    item: GitFileStatus,
    onToggleStage: () -> Unit,
    onOpenDiff: () -> Unit,
    onDiscard: (() -> Unit)?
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
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDiff)
                .padding(horizontal = 10.dp, vertical = 7.dp),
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
                Text(
                    text = "+${item.additions}  -${item.deletions}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenDiff, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Difference, "View Diff", modifier = Modifier.size(16.dp))
            }
            if (onDiscard != null) {
                IconButton(onClick = onDiscard, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Restore, "Discard", modifier = Modifier.size(16.dp))
                }
            }
            IconButton(onClick = onToggleStage, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = if (item.isStaged) Icons.Default.Remove else Icons.Default.Add,
                    contentDescription = if (item.isStaged) "Unstage" else "Stage",
                    tint = MaterialTheme.colorScheme.primary,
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
                        DiffLineType.CONTEXT -> androidx.compose.ui.graphics.Color.Transparent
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
