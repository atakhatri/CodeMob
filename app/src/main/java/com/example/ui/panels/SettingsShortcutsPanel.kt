package com.example.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ai.AiProvider
import com.example.data.db.EditorSettingsEntity
import com.example.ui.IdeUiState
import com.example.ui.theme.EditorColorPalette
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.update.AppUpdateChecker

@Composable
fun SettingsShortcutsPanel(
    state: IdeUiState,
    onUpdateSettings: ((EditorSettingsEntity) -> EditorSettingsEntity) -> Unit,
    onCheckForUpdate: () -> Unit,
    onOpenAiChat: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    val context = LocalContext.current
    val settings = state.settings
    val activePalette = EditorColorPalette.fromId(settings.colorPalette)
    val activeProvider = AiProvider.fromId(settings.aiProvider)

    var quickKeysDraft by remember(settings.quickKeysCsv) { mutableStateOf(settings.quickKeysCsv) }
    var apiKeyDraft by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }
    var modelDraft by remember(settings.aiModel) { mutableStateOf(settings.aiModel.ifBlank { activeProvider.defaultModel }) }
    var baseUrlDraft by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }
    var revealApiKey by remember { mutableStateOf(false) }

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
            // 1. APP UPDATES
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

            // 2. COLOR PALETTES (Vibrant Green, Cobalt Blue, Monochrome B/W)
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "COLOR PALETTE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorColorPalette.entries.forEach { pal ->
                        val selected = pal == activePalette
                        val swatchBg = if (settings.darkTheme) pal.previewDarkBg else pal.previewLightBg
                        val swatchAccent = if (settings.darkTheme) pal.previewDarkAccent else pal.previewLightAccent
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (selected) 1.5.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(colorPalette = pal.id) }
                                }
                                .testTag("palette_option_${pal.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(swatchBg)
                                        .border(1.5.dp, swatchAccent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(swatchAccent)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pal.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = pal.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Active Palette",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. AI MODE & USER API KEY
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "AI MODE & AGENT (YOUR API KEY)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                SettingToggleRow(
                    title = "AI Mode (Smart Accessory Keys)",
                    subtitle = "Suggests context-aware coding keys in the quick bar using your API key",
                    checked = settings.aiModeEnabled,
                    tag = "setting_ai_mode",
                    onCheckedChange = { v -> onUpdateSettings { it.copy(aiModeEnabled = v) } }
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AiProvider.entries.forEach { p ->
                                val active = p == activeProvider
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            modelDraft = p.defaultModel
                                            onUpdateSettings {
                                                it.copy(aiProvider = p.id, aiModel = p.defaultModel)
                                            }
                                        }
                                        .testTag("ai_provider_${p.id}")
                                ) {
                                    Text(
                                        text = p.displayName,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = { Text("API Key (stored locally)", fontSize = 11.sp) },
                            placeholder = { Text(activeProvider.keyHint, fontSize = 11.sp) },
                            singleLine = true,
                            visualTransformation = if (revealApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { revealApiKey = !revealApiKey }) {
                                    Icon(
                                        imageVector = if (revealApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Toggle API Key Visibility",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("setting_ai_api_key")
                        )

                        OutlinedTextField(
                            value = modelDraft,
                            onValueChange = { modelDraft = it },
                            label = { Text("Model", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeProvider.presetModels.forEach { preset ->
                                val picked = modelDraft.trim().equals(preset, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (picked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.clickable {
                                        modelDraft = preset
                                        onUpdateSettings { it.copy(aiModel = preset) }
                                    }
                                ) {
                                    Text(
                                        text = preset,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (picked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        if (activeProvider == AiProvider.OPENAI) {
                            OutlinedTextField(
                                value = baseUrlDraft,
                                onValueChange = { baseUrlDraft = it },
                                label = { Text("Custom HTTPS Base URL (optional)", fontSize = 11.sp) },
                                placeholder = { Text("https://api.openai.com/v1", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onUpdateSettings {
                                        it.copy(
                                            aiApiKey = apiKeyDraft.trim(),
                                            aiModel = modelDraft.trim().ifBlank { activeProvider.defaultModel },
                                            aiBaseUrl = baseUrlDraft.trim()
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_ai_settings_button")
                            ) {
                                Text("Save AI Key", fontSize = 12.sp)
                            }
                            if (settings.aiApiKey.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        apiKeyDraft = ""
                                        onUpdateSettings { it.copy(aiApiKey = "", aiModeEnabled = false) }
                                    }
                                ) {
                                    Text("Clear", fontSize = 12.sp)
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onOpenAiChat,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_ai_chat_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open AI Agent Chatbot", fontSize = 12.sp)
                        }
                    }
                }
            }

            // 4. APPEARANCE & EDITOR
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
                    subtitle = "Low-glare dark theme calibrated for all 3 color palettes",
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

            // Creator Signature Footer
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = syntax.hairline,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Made by Ata",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings_made_by_ata")
                    )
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
