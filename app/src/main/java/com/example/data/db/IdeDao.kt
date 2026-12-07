package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IdeDao {
    // Settings
    @Query("SELECT * FROM editor_settings WHERE id = 1")
    fun observeSettings(): Flow<EditorSettingsEntity?>

    @Query("SELECT * FROM editor_settings WHERE id = 1")
    suspend fun getSettingsOnce(): EditorSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: EditorSettingsEntity)

    // Shortcuts
    @Query("SELECT * FROM keyboard_shortcuts ORDER BY category, label")
    fun observeShortcuts(): Flow<List<KeyboardShortcutEntity>>

    @Query("SELECT COUNT(*) FROM keyboard_shortcuts")
    suspend fun countShortcuts(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShortcuts(shortcuts: List<KeyboardShortcutEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShortcut(shortcut: KeyboardShortcutEntity)

    @Query("DELETE FROM keyboard_shortcuts WHERE actionId = :actionId")
    suspend fun deleteShortcut(actionId: String)

    // Extensions
    @Query("SELECT * FROM extension_packs ORDER BY isBuiltIn DESC, isInstalled DESC, name ASC")
    fun observeExtensions(): Flow<List<ExtensionPackEntity>>

    @Query("SELECT COUNT(*) FROM extension_packs")
    suspend fun countExtensions(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtensions(extensions: List<ExtensionPackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtension(extension: ExtensionPackEntity)

    @Query("UPDATE extension_packs SET isInstalled = :installed WHERE id = :id")
    suspend fun setExtensionInstalled(id: String, installed: Boolean)

    @Query("DELETE FROM extension_packs WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomExtension(id: String)

    // Git Repos (explicit git init per workspace)
    @Query("SELECT * FROM git_repos WHERE workspaceKey = :workspaceKey LIMIT 1")
    fun observeRepo(workspaceKey: String): Flow<GitRepoEntity?>

    @Query("SELECT * FROM git_repos WHERE workspaceKey = :workspaceKey LIMIT 1")
    suspend fun getRepoOnce(workspaceKey: String): GitRepoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRepo(repo: GitRepoEntity)

    @Query("UPDATE git_repos SET currentBranch = :branch WHERE workspaceKey = :workspaceKey")
    suspend fun updateRepoCurrentBranch(workspaceKey: String, branch: String)

    // Git Remotes
    @Query("SELECT * FROM git_remotes WHERE workspaceKey = :workspaceKey ORDER BY name ASC")
    suspend fun getRemotesOnce(workspaceKey: String): List<GitRemoteEntity>

    @Query("SELECT * FROM git_remotes WHERE workspaceKey = :workspaceKey AND name = :name LIMIT 1")
    suspend fun getRemoteByName(workspaceKey: String, name: String): GitRemoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRemote(remote: GitRemoteEntity)

    @Query("DELETE FROM git_remotes WHERE workspaceKey = :workspaceKey AND name = :name")
    suspend fun deleteRemote(workspaceKey: String, name: String)

    // Git Branches
    @Query("SELECT * FROM git_branches WHERE workspaceKey = :workspaceKey ORDER BY isCurrent DESC, name ASC")
    suspend fun getBranchesOnce(workspaceKey: String): List<GitBranchEntity>

    @Query("SELECT * FROM git_branches WHERE workspaceKey = :workspaceKey AND isCurrent = 1 LIMIT 1")
    suspend fun getCurrentBranchOnce(workspaceKey: String): GitBranchEntity?

    @Query("SELECT * FROM git_branches WHERE workspaceKey = :workspaceKey AND name = :name LIMIT 1")
    suspend fun getBranchByName(workspaceKey: String, name: String): GitBranchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBranch(branch: GitBranchEntity)

    @Query("UPDATE git_branches SET isCurrent = 0 WHERE workspaceKey = :workspaceKey")
    suspend fun clearCurrentBranchFlag(workspaceKey: String)

    @Query("UPDATE git_branches SET isCurrent = 1 WHERE workspaceKey = :workspaceKey AND name = :name")
    suspend fun markCurrentBranch(workspaceKey: String, name: String)

    @Query("UPDATE git_branches SET headCommitId = :commitId WHERE workspaceKey = :workspaceKey AND name = :name")
    suspend fun updateBranchHead(workspaceKey: String, name: String, commitId: String)

    @Query("DELETE FROM git_branches WHERE workspaceKey = :workspaceKey AND name = :name")
    suspend fun deleteBranch(workspaceKey: String, name: String)

    // Git Commits
    @Query("SELECT * FROM git_commits WHERE workspaceKey = :workspaceKey ORDER BY timestamp DESC")
    suspend fun getAllCommitsOnce(workspaceKey: String): List<GitCommitEntity>

    @Query("SELECT * FROM git_commits WHERE workspaceKey = :workspaceKey AND branchName = :branchName ORDER BY timestamp DESC")
    suspend fun getCommitsForBranchOnce(workspaceKey: String, branchName: String): List<GitCommitEntity>

    @Query("SELECT * FROM git_commits WHERE id = :id LIMIT 1")
    suspend fun getCommitById(id: String): GitCommitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommit(commit: GitCommitEntity)

    // Git Staged
    @Query("SELECT * FROM git_staged WHERE workspaceKey = :workspaceKey ORDER BY relativePath ASC")
    suspend fun getStagedFilesOnce(workspaceKey: String): List<GitStagedEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun stageFile(staged: GitStagedEntity)

    @Query("DELETE FROM git_staged WHERE workspaceKey = :workspaceKey AND relativePath = :path")
    suspend fun unstageFile(workspaceKey: String, path: String)

    @Query("DELETE FROM git_staged WHERE workspaceKey = :workspaceKey")
    suspend fun clearStagedFiles(workspaceKey: String)
}
