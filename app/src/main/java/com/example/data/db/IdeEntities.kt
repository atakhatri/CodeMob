package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "editor_settings")
data class EditorSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val darkTheme: Boolean = true,
    val fontSizeSp: Int = 14,
    val tabSize: Int = 4,
    val autoIndent: Boolean = true,
    val showLineNumbers: Boolean = true,
    val wordWrap: Boolean = false,
    val liveDiagnostics: Boolean = true,
    val zenMode: Boolean = false,
    val quickKeysCsv: String = "TAB,(,),{,},[,],:,;,=,\"\",->,//,#",
    val gitUserName: String = "",
    val gitUserEmail: String = "",
    val gitAuthToken: String = "",
    val safTreeUri: String = "",
    val safTreeName: String = "",
    val githubReleaseUrl: String = "",
    val colorPalette: String = "blue",
    val aiModeEnabled: Boolean = false,
    val aiProvider: String = "gemini",
    val aiApiKey: String = "",
    val aiModel: String = "gemini-2.5-flash",
    val aiBaseUrl: String = ""
)

@Entity(tableName = "keyboard_shortcuts")
data class KeyboardShortcutEntity(
    @PrimaryKey val actionId: String,
    val label: String,
    val category: String,
    val modifier: String,
    val key: String,
    val isEnabled: Boolean = true
)

@Entity(tableName = "extension_packs")
data class ExtensionPackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val author: String,
    val category: String,
    val description: String,
    val fileExtensionsCsv: String,
    val runtimeEngineId: String,
    val keywordsCsv: String,
    val lineComment: String,
    val blockCommentStart: String,
    val blockCommentEnd: String,
    val snippetTemplate: String,
    val isInstalled: Boolean,
    val isBuiltIn: Boolean,
    val isCustom: Boolean = false,
    val sizeKb: Int = 120
)

@Entity(tableName = "git_repos")
data class GitRepoEntity(
    @PrimaryKey val workspaceKey: String,
    val initializedAt: Long = System.currentTimeMillis(),
    val currentBranch: String = "main"
)

@Entity(tableName = "git_remotes", primaryKeys = ["workspaceKey", "name"])
data class GitRemoteEntity(
    val workspaceKey: String,
    val name: String,
    val url: String
)

@Entity(tableName = "git_branches", primaryKeys = ["workspaceKey", "name"])
data class GitBranchEntity(
    val workspaceKey: String,
    val name: String,
    val headCommitId: String,
    val isCurrent: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "git_commits")
data class GitCommitEntity(
    @PrimaryKey val id: String,
    val workspaceKey: String,
    val shortHash: String,
    val branchName: String,
    val parentId: String?,
    val message: String,
    val author: String,
    val timestamp: Long,
    val snapshotJson: String,
    val changedSummary: String
)

@Entity(tableName = "git_staged", primaryKeys = ["workspaceKey", "relativePath"])
data class GitStagedEntity(
    val workspaceKey: String,
    val relativePath: String,
    val status: String, // "ADDED", "MODIFIED", "DELETED"
    val contentSnapshot: String
)
