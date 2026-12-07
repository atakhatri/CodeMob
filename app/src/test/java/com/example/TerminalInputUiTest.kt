package com.example

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.terminal.TerminalEntry
import com.example.terminal.TerminalLineKind
import com.example.ui.BottomPanelTab
import com.example.ui.IdeUiState
import com.example.ui.components.IntegratedTerminalPanel
import com.example.ui.theme.CodeMobTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TerminalInputUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun terminalInputBarIsVisibleAndSubmitsLiveStdin() {
        val submitted = mutableListOf<String>()
        val uiState = IdeUiState(
            isTerminalOpen = true,
            isExecuting = true,
            isAwaitingStdin = true,
            activeBottomTab = BottomPanelTab.TERMINAL,
            terminalEntries = listOf(
                TerminalEntry(1L, "▶ Running main.py", TerminalLineKind.COMMAND),
                TerminalEntry(2L, "Name: ", TerminalLineKind.STDOUT)
            )
        )

        composeRule.setContent {
            CodeMobTheme(darkTheme = true) {
                IntegratedTerminalPanel(
                    state = uiState,
                    onSelectTab = {},
                    onSubmitInput = { submitted.add(it) },
                    onStopProcess = {},
                    onClearTerminal = {},
                    onJumpToLine = {},
                    onToggleExpand = {},
                    onClose = {}
                )
            }
        }

        val inputNode = composeRule.onNodeWithTag("terminal_command_input")
        val sendNode = composeRule.onNodeWithTag("terminal_send_button")

        inputNode.assertIsDisplayed()
        inputNode.assertHeightIsAtLeast(16.dp)
        sendNode.assertIsDisplayed()

        inputNode.performTextInput("Ata")
        sendNode.performClick()

        assertEquals(listOf("Ata"), submitted)
    }
}
