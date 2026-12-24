package com.messagevault.app.data.db

import android.content.Context
import androidx.room.AutoMigration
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
        BackupHistoryEntity::class,
        StatusPostEntity::class,
        StatusViewerEntity::class,
        MediaTreeEntity::class,
        MediaFileEntity::class,
        ActivityEventEntity::class,
        BdGroupEntity::class,
        BdItemEntity::class,
        BdRuleEntity::class,
        BdLessonEntity::class,
        BdFieldLessonEntity::class,
        BdDailyEntity::class,
        BdTrainingEntity::class
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
    // v1 -> v2: kolom is_view_once + tabel Status, Media, aktivitas.
    // v2 -> v3: tabel Penyaring BD (bd_groups, bd_items, bd_rules) — hanya tabel baru, data lama tidak disentuh.
    // v3 -> v4: kolom bd_groups.excluded (bawaan 0) + tabel bd_lessons — hanya penambahan.
    // v4 -> v5: kolom bd_lessons.intent + tabel bd_field_lessons, bd_daily, bd_trainings — hanya penambahan.
    // Dibangkitkan Room dari app/schemas/.../N.json; diuji di AnalyticsInstrumentedTest & BdInstrumentedTest.
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5)
    ]
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun contactDao(): ContactDao
    abstract fun messageDao(): MessageDao
    abstract fun importedChatDao(): ImportedChatDao
    abstract fun appSettingDao(): AppSettingDao
    abstract fun backupHistoryDao(): BackupHistoryDao
    abstract fun statusDao(): StatusDao
    abstract fun mediaDao(): MediaDao
    abstract fun activityDao(): ActivityDao
    abstract fun bdDao(): BdDao
    abstract fun assistantDao(): AssistantDao

    companion object {
        const val VERSION = 5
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
