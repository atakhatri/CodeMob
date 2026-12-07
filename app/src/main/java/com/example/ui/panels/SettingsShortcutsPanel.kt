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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.db.EditorSettingsEntity
import com.example.ui.IdeUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.update.AppUpdateChecker

@Composable
fun SettingsShortcutsPanel(
    state: IdeUiState,
    onUpdateSettings: ((EditorSettingsEntity) -> EditorSettingsEntity) -> Unit,
    onCheckForUpdate: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    val context = LocalContext.current
    val settings = state.settings
    var quickKeysDraft by remember(settings.quickKeysCsv) { mutableStateOf(settings.quickKeysCsv) }
    val installedVersion = remember(context) { AppUpdateChecker.getInstalledVersion(context) }
    val hasConfiguredUpdateUrl = remember {
        val raw = BuildConfig.CODEMOB_UPDATE_URL.trim()
        raw.isNotEmpty() && raw != "MY_CODEMOB_UPDATE_URL"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "SETTINGS",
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
            // App Updates (uses CODEMOB_UPDATE_URL from project Secrets)
            item {
                Text(
                    "APP UPDATES",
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
                                text = "v${installedVersion.versionName} (build ${installedVersion.versionCode})",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = if (hasConfiguredUpdateUrl) {
                                "CodeMob automatically checks for new releases in the background on every launch."
                            } else {
                                "Release feed not configured. Set CODEMOB_UPDATE_URL in project Secrets to enable background update checks."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                Text("Checking Releases...", fontSize = 12.sp)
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
                    "MOBILE QUICK-INSERT BAR",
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
                    Column(modifier = Modifier.padding(12.dp)) {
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
                    }
                }
            }
        }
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
