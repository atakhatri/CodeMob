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
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.LanguageRegistry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors

private data class CommandRefItem(
    val command: String,
    val category: String,
    val description: String,
    val quickRunCommand: String? = null
)

private val shellCommandsRef = listOf(
    CommandRefItem("ls [dir]", "Navigation", "List files and folders in the current device folder.", "ls"),
    CommandRefItem("cd <dir | .. | ~>", "Navigation", "Change working directory inside the mounted device folder."),
    CommandRefItem("pwd", "Navigation", "Print the current working directory path.", "pwd"),
    CommandRefItem("cat <file>", "Files", "Print the full contents of a file in the terminal."),
    CommandRefItem("touch <file>", "Files", "Create a new empty file in the mounted device folder."),
    CommandRefItem("mkdir <dir>", "Files", "Create a new subfolder inside the mounted device folder."),
    CommandRefItem("rm <path>", "Files", "Delete a file or directory from the mounted device folder."),
    CommandRefItem("python <file.py>", "Runners", "Execute a Python 3 script with interactive terminal input."),
    CommandRefItem("node <file.js>", "Runners", "Execute a JavaScript ES6+ script."),
    CommandRefItem("java <Main.java>", "Runners", "Run a Java source file with System.out and Scanner."),
    CommandRefItem("gcc <file.c> / g++ <file.cpp>", "Runners", "Run C99 or C++17 source files with stdin/stdout."),
    CommandRefItem("dotnet <Program.cs>", "Runners", "Run a C# file with Console.WriteLine / ReadLine."),
    CommandRefItem("lua <file.lua> / sql <file.sql>", "Runners", "Execute Lua 5.4 scripts or in-memory SQLite queries."),
    CommandRefItem("sh <script.sh>", "Runners", "Run a shell script containing file, runner, and Git commands."),
    CommandRefItem("echo <text> | date | clear | help", "Utilities", "Print text, show system time, clear console, or print command help.", "help")
)

private val gitCommandsRef = listOf(
    CommandRefItem("git help [cmd]", "Guide", "Show complete Git CLI reference or details for a specific command.", "git help"),
    CommandRefItem("git init [-b main]", "Setup", "Initialize live Git tracking in the currently open device folder."),
    CommandRefItem("git clone https://github.com/u/r", "Setup", "Clone a GitHub repo directly to device Download/CodeMob/<repo>/ and open it."),
    CommandRefItem("git status", "Changes", "List staged, modified, deleted, and untracked files in real time.", "git status"),
    CommandRefItem("git add .  |  git add <file>", "Changes", "Stage all changes or a specific file for commit."),
    CommandRefItem("git commit -m \"msg\"", "Changes", "Commit staged snapshot (or use 'git commit -am \"msg\"' to stage & commit)."),
    CommandRefItem("git diff [file]", "Changes", "Inspect line-by-line working tree differences in the terminal."),
    CommandRefItem("git reset [file]", "Changes", "Unstage all staged files or a specific file."),
    CommandRefItem("git restore <file | .>", "Changes", "Discard uncommitted edits and restore files to HEAD."),
    CommandRefItem("git log", "History", "Display recent commit history with short hashes and branches.", "git log"),
    CommandRefItem("git branch [name | -d name]", "Branches", "List all branches, create a branch, or delete an inactive branch.", "git branch"),
    CommandRefItem("git checkout [-b] <branch>", "Branches", "Switch branches or create and switch to a new branch."),
    CommandRefItem("git merge <branch>", "Branches", "Merge commits from another branch into the active branch."),
    CommandRefItem("git remote -v | add origin <url>", "GitHub", "Inspect connected GitHub remotes or attach a repository URL.", "git remote -v"),
    CommandRefItem("git fetch [origin]", "GitHub", "Fetch remote branch metadata from GitHub."),
    CommandRefItem("git pull [origin] [branch]", "GitHub", "Pull and merge remote GitHub updates without overwriting unpushed commits."),
    CommandRefItem("git push [-u] [origin] [branch]", "GitHub", "Push committed changes live to GitHub and update the remote branch ref."),
    CommandRefItem("git sync [origin] [branch]", "GitHub", "Two-way real-time sync: merges remote updates if any and pushes local commits live."),
    CommandRefItem("git config user.name \"Name\"", "Config", "Set commit author name (use --unset credential.token to clear saved push token).")
)

@Composable
fun ReferencePanel(
    onRunQuickCommand: (String) -> Unit
) {
    val syntax = LocalSyntaxColors.current
    var selectedTab by remember { mutableStateOf(0) } // 0=Languages, 1=Shell, 2=Git
    var search by remember { mutableStateOf("") }

    val q = search.trim().lowercase()
    val languages = remember(q) {
        LanguageRegistry.builtInLanguages.filter { lang ->
            q.isEmpty() ||
                lang.name.lowercase().contains(q) ||
                lang.summary.lowercase().contains(q) ||
                lang.extensions.any { it.contains(q) } ||
                lang.cliCommand.lowercase().contains(q)
        }
    }
    val shellItems = remember(q) {
        shellCommandsRef.filter {
            q.isEmpty() || it.command.lowercase().contains(q) || it.description.lowercase().contains(q) || it.category.lowercase().contains(q)
        }
    }
    val gitItems = remember(q) {
        gitCommandsRef.filter {
            q.isEmpty() || it.command.lowercase().contains(q) || it.description.lowercase().contains(q) || it.category.lowercase().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = "SUPPORTED & REFERENCE",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "All ${LanguageRegistry.builtInLanguages.size} languages, shell & Git CLI built in",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Filter search
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Filter languages, shell, git commands...", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(16.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        )

        // Category Tabs: Languages | Shell | Git
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val tabs = listOf(
                Triple(0, "Languages", Icons.Default.Code),
                Triple(1, "Shell", Icons.Default.Terminal),
                Triple(2, "Git CLI", Icons.Default.AccountTree)
            )
            tabs.forEach { (idx, label, icon) ->
                val active = selectedTab == idx
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedTab = idx }
                        .testTag("ref_tab_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = syntax.hairline)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    items(languages, key = { it.id }) { lang ->
                        val accent = Color(LanguageRegistry.accentColorForExtension(lang.extensions.firstOrNull().orEmpty()))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().testTag("ref_lang_${lang.id}")
                        ) {
                            Column(modifier = Modifier.padding(11.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(accent)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "${lang.name} (${lang.version})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (lang.isRunnable) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                    ) {
                                        Text(
                                            text = if (lang.isRunnable) "Built-in Runner" else "Syntax + Outline",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (lang.isRunnable) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = lang.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(7.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Text(
                                            text = lang.extensions.joinToString(" ") { ".$it" },
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = lang.cliCommand,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    items(shellItems, key = { it.command }) { item ->
                        CommandRefCard(item = item, onRunQuickCommand = onRunQuickCommand)
                    }
                }

                else -> {
                    items(gitItems, key = { it.command }) { item ->
                        CommandRefCard(item = item, onRunQuickCommand = onRunQuickCommand)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandRefCard(
    item: CommandRefItem,
    onRunQuickCommand: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.command,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                if (item.quickRunCommand != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { onRunQuickCommand(item.quickRunCommand) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Run ${item.quickRunCommand}",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "Run",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = item.category,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
