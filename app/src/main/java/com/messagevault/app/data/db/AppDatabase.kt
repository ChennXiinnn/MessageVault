package com.messagevault.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationEntity::class,
        ContactEntity::class,
        ImportedChatEntity::class,
        ArchivedMessageEntity::class,
        AppSettingEntity::class,
        BackupHistoryEntity::class
    ],
    version = AppDatabase.VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun contactDao(): ContactDao
    abstract fun messageDao(): MessageDao
    abstract fun importedChatDao(): ImportedChatDao
    abstract fun appSettingDao(): AppSettingDao
    abstract fun backupHistoryDao(): BackupHistoryDao

    companion object {
        const val VERSION = 1
        const val NAME = "messagevault.db"

        fun build(context: Context): AppDatabase {
            val appContext = context.applicationContext
            // Salin file database sebelum migrasi versi apa pun dijalankan.
            DatabaseSafety.backupBeforeUpgrade(appContext, NAME, VERSION)
            return Room.databaseBuilder(appContext, AppDatabase::class.java, NAME)
                .addMigrations(*DbMigrations.ALL)
                // Sengaja TIDAK memakai fallbackToDestructiveMigration(): lebih baik aplikasi
                // berhenti dengan pesan error daripada diam-diam menghapus arsip pengguna.
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }
    }
}
