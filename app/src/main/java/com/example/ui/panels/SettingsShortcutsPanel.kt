package com.example.ui.panels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.db.EditorSettingsEntity
import com.example.data.db.KeyboardShortcutEntity
import com.example.ui.IdeUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

@Composable
fun SettingsShortcutsPanel(
    state: IdeUiState,
    onUpdateSettings: ((EditorSettingsEntity) -> EditorSettingsEntity) -> Unit,
    onUpdateShortcut: (String, String, String) -> Unit,
    onResetShortcuts: () -> Unit,
    onTriggerShortcut: (String) -> Unit,
    onCheckForUpdate: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    val settings = state.settings
    var editingShortcut by remember { mutableStateOf<KeyboardShortcutEntity?>(null) }
    var quickKeysDraft by remember(settings.quickKeysCsv) { mutableStateOf(settings.quickKeysCsv) }
    var gitAuthorDraft by remember(settings.gitUserName) { mutableStateOf(settings.gitUserName) }
    var gitTokenDraft by remember(settings.gitAuthToken) { mutableStateOf(settings.gitAuthToken) }
    var showToken by remember { mutableStateOf(false) }
    var releaseUrlDraft by remember(settings.githubReleaseUrl) { mutableStateOf(settings.githubReleaseUrl) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "SETTINGS & SHORTCUTS",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
        }
        HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // App Updates (GitHub Releases)
            item {
                Text(
                    "APP UPDATES (GITHUB RELEASES)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Installed Version", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "CodeMob checks your GitHub Releases URL automatically in the background on every launch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = releaseUrlDraft,
                            onValueChange = {
                                releaseUrlDraft = it
                                onUpdateSettings { s -> s.copy(githubReleaseUrl = it.trim()) }
                            },
                            label = { Text("GitHub Releases URL", fontSize = 11.sp) },
                            placeholder = { Text("https://github.com/owner/repo/releases", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("setting_github_release_url")
                        )
                        Button(
                            onClick = onCheckForUpdate,
                            enabled = !state.isCheckingUpdate,
                            modifier = Modifier.fillMaxWidth().testTag("check_updates_button")
                        ) {
                            if (state.isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Checking GitHub Releases...", fontSize = 12.sp)
                            } else {
                                Icon(Icons.Default.SystemUpdate, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check for Updates", fontSize = 12.sp)
                            }
                        }
                        if (state.updateError != null) {
                            Text(
                                text = state.updateError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "APPEARANCE & EDITOR",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                SettingToggleRow(
                    title = "Dark Mode",
                    subtitle = "Obsidian low-glare theme for deep coding",
                    checked = settings.darkTheme,
                    tag = "setting_dark_mode",
                    onCheckedChange = { v -> onUpdateSettings { it.copy(darkTheme = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Real-time Error Diagnostics",
                    subtitle = "Live syntax & bracket checking as you type",
                    checked = settings.liveDiagnostics,
                    tag = "setting_diagnostics",
                    onCheckedChange = { v -> onUpdateSettings { it.copy(liveDiagnostics = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Show Line Numbers",
                    subtitle = "Display synced line gutter with error markers",
                    checked = settings.showLineNumbers,
                    tag = "setting_line_numbers",
                    onCheckedChange = { v -> onUpdateSettings { it.copy(showLineNumbers = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Smart Auto-Indent",
                    subtitle = "Indent automatically after '{' and ':'",
                    checked = settings.autoIndent,
                    tag = "setting_auto_indent",
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autoIndent = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Word Wrap",
                    subtitle = "Wrap long lines within viewport width",
                    checked = settings.wordWrap,
                    tag = "setting_word_wrap",
                    onCheckedChange = { v -> onUpdateSettings { it.copy(wordWrap = v) } }
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Editor Font Size", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${settings.fontSizeSp} sp",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = settings.fontSizeSp.toFloat(),
                            onValueChange = { v -> onUpdateSettings { it.copy(fontSizeSp = v.toInt()) } },
                            valueRange = 11f..22f,
                            steps = 10
                        )

                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Tab Size", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(2, 4).forEach { sz ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (settings.tabSize == sz) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.clickable { onUpdateSettings { it.copy(tabSize = sz) } }
                                    ) {
                                        Text(
                                            "$sz spaces",
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "MOBILE QUICK-INSERT BAR & GIT IDENTITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quickKeysDraft,
                            onValueChange = {
                                quickKeysDraft = it
                                onUpdateSettings { s -> s.copy(quickKeysCsv = it) }
                            },
                            label = { Text("Quick Accessory Keys (comma-separated)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = gitAuthorDraft,
                            onValueChange = {
                                gitAuthorDraft = it
                                onUpdateSettings { s -> s.copy(gitUserName = it) }
                            },
                            label = { Text("Git Commit Author", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = gitTokenDraft,
                            onValueChange = {
                                gitTokenDraft = it
                                onUpdateSettings { s -> s.copy(gitAuthToken = it) }
                            },
                            label = { Text("GitHub Personal Access Token (optional)", fontSize = 11.sp) },
                            placeholder = { Text("ghp_...", fontSize = 11.sp) },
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
                            modifier = Modifier.fillMaxWidth().testTag("setting_git_token")
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "CUSTOMIZABLE KEYBOARD SHORTCUTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onResetShortcuts) {
                        Text("Reset", fontSize = 11.sp)
                    }
                }
                Text(
                    "Tap any shortcut to customize keybinding, or use Go to trigger it immediately.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            items(state.shortcuts, key = { it.actionId }) { shortcut ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingShortcut = shortcut }
                        .testTag("shortcut_row_${shortcut.actionId}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = shortcut.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = shortcut.category,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.clickable { editingShortcut = shortcut }
                        ) {
                            Text(
                                text = "${shortcut.modifier}+${shortcut.key}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(onClick = { onTriggerShortcut(shortcut.actionId) }) {
                            Text("Go", fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }

    if (editingShortcut != null) {
        val target = editingShortcut!!
        var selectedMod by remember(target) { mutableStateOf(target.modifier) }
        var keyInput by remember(target) { mutableStateOf(target.key) }

        AlertDialog(
            onDismissRequest = { editingShortcut = null },
            title = { Text("Customize Shortcut") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target.label, style = MaterialTheme.typography.titleSmall)
                    Text("Modifier:", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Ctrl", "Ctrl+Shift", "Alt").forEach { mod ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (selectedMod == mod) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { selectedMod = mod }
                            ) {
                                Text(mod, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { if (it.length <= 2) keyInput = it.uppercase() },
                        label = { Text("Key (e.g., R, S, K, /, `)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (keyInput.isNotBlank()) {
                        onUpdateShortcut(target.actionId, selectedMod, keyInput.trim())
                    }
                    editingShortcut = null
                }) { Text("Save Binding") }
            },
            dismissButton = {
                TextButton(onClick = { editingShortcut = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(tag)
            )
        }
    }
}
