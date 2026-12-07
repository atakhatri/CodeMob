package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.DiagnosticSeverity
import com.example.engine.SyntaxHighlightTransformation
import com.example.ui.IdeUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

@Composable
fun CodeEditorPane(
    state: IdeUiState,
    onValueChange: (TextFieldValue) -> Unit,
    onInsertQuickToken: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleComment: () -> Unit,
    onToggleTerminal: () -> Unit,
    onOpenProblems: () -> Unit,
    onOpenGitBranchSwitcher: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Int) -> Unit,
    onCloseFind: () -> Unit,
    onRefreshAiKeys: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTab = state.activeTab ?: return
    val syntax = LocalSyntaxColors.current
    val fontSize = state.settings.fontSizeSp.sp
    val lineHeight = (state.settings.fontSizeSp * 1.5f).sp
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    val linesCount = remember(activeTab.fieldValue.text) {
        activeTab.fieldValue.text.count { it == '\n' } + 1
    }
    val diagByLine = remember(state.diagnostics) {
        state.diagnostics.groupBy { it.line }
    }
    val visualTransformation = remember(state.activeLanguage, syntax, state.diagnostics) {
        SyntaxHighlightTransformation(state.activeLanguage, syntax, state.diagnostics)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(syntax.editorBg)
    ) {
        AnimatedVisibility(visible = state.isFindBarOpen) {
            FindInFileBar(
                query = state.findQuery,
                matchCount = state.findMatches.size,
                currentIndex = state.currentMatchIndex,
                onQueryChange = onFindQueryChange,
                onPrev = { onFindNext(-1) },
                onNext = { onFindNext(1) },
                onClose = onCloseFind
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(verticalScroll)
        ) {
            if (state.settings.showLineNumbers) {
                Column(
                    modifier = Modifier
                        .background(syntax.gutterBg)
                        .padding(vertical = 12.dp, horizontal = 6.dp)
                        .widthIn(min = 38.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    for (lineNum in 1..linesCount) {
                        val lineDiags = diagByLine[lineNum]
                        val isCurrentLine = lineNum == state.cursorLine
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier
                                .height((state.settings.fontSizeSp * 1.5f).dp)
                                .clickable(enabled = !lineDiags.isNullOrEmpty()) { onOpenProblems() }
                        ) {
                            if (!lineDiags.isNullOrEmpty()) {
                                val hasError = lineDiags.any { it.severity == DiagnosticSeverity.ERROR }
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (hasError) syntax.errorUnderline else syntax.warningUnderline)
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = lineNum.toString(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = (state.settings.fontSizeSp - 2).coerceAtLeast(10).sp,
                                lineHeight = lineHeight,
                                color = if (isCurrentLine) MaterialTheme.colorScheme.primary else syntax.gutterText,
                                fontWeight = if (isCurrentLine) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(syntax.hairline)
                )
            }

            val fieldModifier = if (state.settings.wordWrap) {
                Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            } else {
                Modifier
                    .weight(1f)
                    .horizontalScroll(horizontalScroll)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .widthIn(min = 720.dp)
            }

            BasicTextField(
                value = activeTab.fieldValue,
                onValueChange = onValueChange,
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    color = syntax.plainText
                ),
                cursorBrush = SolidColor(syntax.cursorColor),
                visualTransformation = visualTransformation,
                modifier = fieldModifier.testTag("code_editor_input")
            )
        }

        // Inline Diagnostic Banner for active line
        val activeLineDiag = diagByLine[state.cursorLine]?.firstOrNull()
        if (activeLineDiag != null) {
            val isErr = activeLineDiag.severity == DiagnosticSeverity.ERROR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isErr) MaterialTheme.colorScheme.errorContainer else Color(0x33F59E0B))
                    .clickable(onClick = onOpenProblems)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isErr) Icons.Default.Error else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (isErr) MaterialTheme.colorScheme.error else syntax.warningUnderline,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "L${activeLineDiag.line}: ${activeLineDiag.message}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }

        // Footer Status Ribbon (Git Branch + Problems + Terminal Toggle beside them, directly above Accessory Keys)
        if (!state.settings.zenMode) {
            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Git Branch / No Git Indicator
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenGitBranchSwitcher)
                            .padding(horizontal = 5.dp, vertical = 3.dp)
                            .testTag("status_git_branch"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountTree,
                            contentDescription = "Git Status",
                            tint = if (state.isGitInitialized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (state.isGitInitialized) (state.currentBranch?.name ?: "main") else "No Git",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (state.isGitInitialized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.isGitInitialized && state.gitChanges.isNotEmpty()) {
                            Text(
                                text = "*${state.gitChanges.size}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Problems / Diagnostics Indicator
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenProblems)
                            .padding(horizontal = 5.dp, vertical = 3.dp)
                            .testTag("status_diagnostics_pill"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasErr = state.errorCount > 0
                        Icon(
                            imageVector = if (hasErr) Icons.Default.Error else Icons.Default.CheckCircle,
                            contentDescription = "Problems Indicator",
                            tint = if (hasErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (hasErr) "${state.errorCount} err" else if (state.warningCount > 0) "${state.warningCount} warn" else "OK",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (hasErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Terminal Toggle Pill right beside Git & Problems status
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (state.isTerminalOpen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable(onClick = onToggleTerminal)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                            .testTag("terminal_toggle_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = "Toggle Integrated Terminal",
                            tint = if (state.isTerminalOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Term",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = if (state.isTerminalOpen) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (state.isTerminalOpen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${state.cursorLine}:${state.cursorColumn}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = state.activeLanguage.displayName,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(state.activeLanguage.accentHex)
                    )
                }
            }
        }

        // Customizable Mobile Quick-Insert Productivity Bar (with AI Mode smart suggestions)
        HorizontalDivider(thickness = 1.dp, color = syntax.hairline)
        QuickProductivityBar(
            quickKeysCsv = state.settings.quickKeysCsv,
            aiModeActive = state.settings.aiModeEnabled && state.settings.aiApiKey.isNotBlank(),
            aiSuggestedKeys = state.aiSuggestedKeys,
            isAiSuggesting = state.isAiSuggestingKeys,
            canUndo = activeTab.undoStack.isNotEmpty(),
            canRedo = activeTab.redoStack.isNotEmpty(),
            onInsertToken = onInsertQuickToken,
            onRefreshAiKeys = onRefreshAiKeys,
            onUndo = onUndo,
            onRedo = onRedo,
            onToggleComment = onToggleComment
        )
    }
}

@Composable
private fun QuickProductivityBar(
    quickKeysCsv: String,
    aiModeActive: Boolean,
    aiSuggestedKeys: List<String>,
    isAiSuggesting: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onInsertToken: (String) -> Unit,
    onRefreshAiKeys: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleComment: () -> Unit
) {
    val keys = remember(quickKeysCsv) {
        quickKeysCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickIconKey(
            icon = Icons.AutoMirrored.Filled.Undo,
            contentDescription = "Undo",
            enabled = canUndo,
            onClick = onUndo
        )
        QuickIconKey(
            icon = Icons.AutoMirrored.Filled.Redo,
            contentDescription = "Redo",
            enabled = canRedo,
            onClick = onRedo
        )
        QuickTextKey(label = "CMT", onClick = onToggleComment, isAction = true)

        if (aiModeActive) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .clickable(onClick = onRefreshAiKeys)
                    .testTag("ai_suggest_keys_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isAiSuggesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 1.8.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Refresh AI Key Suggestions",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "AI",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            aiSuggestedKeys.forEach { token ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .clickable { onInsertToken(token) }
                        .testTag("ai_quick_key_$token")
                ) {
                    Text(
                        text = token,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        keys.forEach { token ->
            QuickTextKey(label = token, onClick = { onInsertToken(token) })
        }
    }
}

@Composable
private fun QuickTextKey(
    label: String,
    onClick: () -> Unit,
    isAction: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isAction) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("quick_key_$label")
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (isAction) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun QuickIconKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier
                .padding(horizontal = 9.dp, vertical = 6.dp)
                .size(16.dp)
        )
    }
}

@Composable
private fun FindInFileBar(
    query: String,
    matchCount: Int,
    currentIndex: Int,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val syntax = LocalSyntaxColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(syntax.cursorColor),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    if (query.isEmpty()) {
                        Text(
                            "Find in active file...",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier.weight(1f).testTag("find_query_input")
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (matchCount == 0) "0/0" else "${currentIndex + 1}/$matchCount",
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        IconButton(onClick = onPrev, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.KeyboardArrowUp, "Previous match", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onNext, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.KeyboardArrowDown, "Next match", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Close, "Close find bar", modifier = Modifier.size(16.dp))
        }
    }
}
