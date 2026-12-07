package com.example.ui.components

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.DiagnosticSeverity
import com.example.terminal.TerminalLineKind
import com.example.ui.BottomPanelTab
import com.example.ui.IdeUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

@Composable
fun IntegratedTerminalPanel(
    state: IdeUiState,
    onSelectTab: (BottomPanelTab) -> Unit,
    onSubmitInput: (String) -> Unit,
    onStopProcess: () -> Unit,
    onClearTerminal: () -> Unit,
    onJumpToLine: (Int) -> Unit,
    onToggleExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val syntax = LocalSyntaxColors.current
    val clipboardManager = LocalClipboardManager.current
    val panelHeight = if (state.terminalExpanded) 410.dp else 245.dp

    Surface(
        color = syntax.terminalBg,
        modifier = modifier
            .fillMaxWidth()
            .height(panelHeight)
            .testTag("integrated_terminal_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HorizontalDivider(
                thickness = 1.5.dp,
                color = if (state.isAwaitingStdin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            )

            // Terminal Header (Terminal & Problems tabs — no separate stdin tab!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BottomTabChip(
                        label = if (state.isAwaitingStdin) "Terminal • Input" else "Terminal",
                        selected = state.activeBottomTab == BottomPanelTab.TERMINAL,
                        isHighlight = state.isAwaitingStdin,
                        onClick = { onSelectTab(BottomPanelTab.TERMINAL) }
                    )
                    BottomTabChip(
                        label = "Problems (${state.diagnostics.size})",
                        selected = state.activeBottomTab == BottomPanelTab.PROBLEMS,
                        isAlert = state.errorCount > 0,
                        onClick = { onSelectTab(BottomPanelTab.PROBLEMS) }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.isExecuting) {
                        IconButton(
                            onClick = onStopProcess,
                            modifier = Modifier.size(34.dp).testTag("terminal_stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop Running Program",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (state.activeBottomTab == BottomPanelTab.TERMINAL) {
                        IconButton(
                            onClick = {
                                val allText = state.terminalEntries.joinToString("\n") { it.text }
                                if (allText.isNotEmpty()) {
                                    clipboardManager.setText(AnnotatedString(allText))
                                }
                            },
                            modifier = Modifier.size(34.dp).testTag("terminal_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Terminal Output",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onClearTerminal,
                            modifier = Modifier.size(34.dp).testTag("terminal_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear Terminal",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    IconButton(onClick = onToggleExpand, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (state.terminalExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            contentDescription = if (state.terminalExpanded) "Collapse Terminal" else "Expand Terminal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(34.dp).testTag("terminal_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Terminal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

            when (state.activeBottomTab) {
                BottomPanelTab.TERMINAL -> TerminalConsoleContent(
                    state = state,
                    onSubmitInput = onSubmitInput,
                    modifier = Modifier.weight(1f)
                )
                BottomPanelTab.PROBLEMS -> ProblemsListContent(
                    state = state,
                    onJumpToLine = onJumpToLine,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BottomTabChip(
    label: String,
    selected: Boolean,
    isAlert: Boolean = false,
    isHighlight: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    isHighlight -> MaterialTheme.colorScheme.secondaryContainer
                    selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    else -> MaterialTheme.colorScheme.surface
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected || isHighlight) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                isAlert -> MaterialTheme.colorScheme.error
                isHighlight -> MaterialTheme.colorScheme.onSecondaryContainer
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun TerminalConsoleContent(
    state: IdeUiState,
    onSubmitInput: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val syntax = LocalSyntaxColors.current
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.terminalEntries.size) {
        if (state.terminalEntries.isNotEmpty()) {
            listState.animateScrollToItem(state.terminalEntries.lastIndex)
        }
    }

    // Auto-focus input bar & raise keyboard whenever a running program or Git command awaits live stdin
    LaunchedEffect(state.isAwaitingStdin) {
        if (state.isAwaitingStdin) {
            runCatching {
                inputFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Wrap SelectionContainer in a direct weighted Box so Column properly constrains its height
        // and NEVER pushes the interactive input bar off-screen.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            SelectionContainer(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(state.terminalEntries, key = { it.id }) { item ->
                        val color = when (item.kind) {
                            TerminalLineKind.COMMAND -> syntax.terminalPrompt
                            TerminalLineKind.STDOUT -> syntax.terminalStdout
                            TerminalLineKind.STDERR -> syntax.terminalStderr
                            TerminalLineKind.SUCCESS -> syntax.terminalSuccess
                            TerminalLineKind.INFO -> syntax.terminalInfo
                            TerminalLineKind.STDIN_ECHO -> MaterialTheme.colorScheme.secondary
                        }
                        Text(
                            text = item.text,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = color,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Quick shell presets strip (hidden while program is waiting for live stdin input)
        if (!state.isAwaitingStdin) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val presets = if (state.isGitInitialized) {
                    listOf("git status", "git add .", "git sync", "git pull", "git push", "git help", "ls", "clear")
                } else {
                    listOf("git help", "git init", "ls", "help", "clear")
                }
                presets.forEach { preset ->
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.clickable { onSubmitInput(preset) }
                    ) {
                        Text(
                            text = preset,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

        // Real Interactive Prompt (switches seamlessly between shell prompt and live program stdin!)
        val barBg = if (state.isAwaitingStdin) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f)
        } else {
            MaterialTheme.colorScheme.surface
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(barBg)
                .then(
                    if (state.isAwaitingStdin) {
                        Modifier.border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                        )
                    } else {
                        Modifier
                    }
                )
                .clickable {
                    runCatching {
                        inputFocusRequester.requestFocus()
                        keyboardController?.show()
                    }
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val prompt = when {
                state.isAwaitingStdin -> "stdin > "
                state.terminalCwd.isEmpty() -> "${state.workspaceName} $ "
                else -> "${state.terminalCwd} $ "
            }
            Text(
                text = prompt,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (state.isAwaitingStdin) MaterialTheme.colorScheme.secondary else syntax.terminalPrompt
            )
            BasicTextField(
                value = inputText,
                onValueChange = { inputText = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(if (state.isAwaitingStdin) MaterialTheme.colorScheme.secondary else syntax.cursorColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (state.isAwaitingStdin || inputText.isNotBlank()) {
                            onSubmitInput(inputText)
                            inputText = ""
                        }
                    }
                ),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (state.isAwaitingStdin) "Type input & press Send..." else "Enter command (shell, git, python, gcc, g++)...",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = if (state.isAwaitingStdin) {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                }
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(inputFocusRequester)
                    .testTag("terminal_command_input")
            )
            IconButton(
                onClick = {
                    if (state.isAwaitingStdin || inputText.isNotBlank()) {
                        onSubmitInput(inputText)
                        inputText = ""
                    }
                },
                modifier = Modifier.size(36.dp).testTag("terminal_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = if (state.isAwaitingStdin) "Send Input" else "Run Command",
                    tint = if (state.isAwaitingStdin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ProblemsListContent(
    state: IdeUiState,
    onJumpToLine: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val syntax = LocalSyntaxColors.current
    if (state.diagnostics.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No syntax errors or warnings detected.",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                color = syntax.terminalSuccess
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(state.diagnostics) { diag ->
            val isError = diag.severity == DiagnosticSeverity.ERROR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onJumpToLine(diag.line) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isError) Icons.Default.Error else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (isError) syntax.errorUnderline else syntax.warningUnderline,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = diag.message,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${state.activeFilePath ?: ""} [Ln ${diag.line}, Col ${diag.column}]",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
