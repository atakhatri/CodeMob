package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        EditorSettingsEntity::class,
        KeyboardShortcutEntity::class,
        ExtensionPackEntity::class,
        GitRepoEntity::class,
        GitRemoteEntity::class,
        GitBranchEntity::class,
        GitCommitEntity::class,
        GitStagedEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class CodeMobDatabase : RoomDatabase() {
    abstract fun ideDao(): IdeDao

    companion object {
        @Volatile
        private var INSTANCE: CodeMobDatabase? = null

        fun getInstance(context: Context): CodeMobDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CodeMobDatabase::class.java,
                    "codemob_ide.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
