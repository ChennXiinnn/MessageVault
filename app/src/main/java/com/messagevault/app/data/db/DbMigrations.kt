package com.messagevault.app.data.db

import android.content.Context
import android.util.Log
import androidx.room.migration.Migration
import java.io.File
import java.io.RandomAccessFile

/**
 * Daftar migrasi database.
 *
 * Riwayat versi:
 *  - v1 (MessageVault 1.0.0): skema awal.
 *  - v2 (1.1.0): kolom archived_messages.is_view_once + tabel status_posts, status_viewers, media_trees,
 *    media_files, activity_events. Memakai AutoMigration(1, 2) yang dibangkitkan Room (lihat AppDatabase).
 *  - v3 (1.2.0): tabel Penyaring BD bd_groups, bd_items, bd_rules. AutoMigration(2, 3), hanya tabel baru.
 *  - v4 (1.3.0): kolom bd_groups.excluded (bawaan 0) dan tabel bd_lessons. AutoMigration(3, 4), hanya penambahan.
 *
 * Aturan untuk perubahan berikutnya:
 *  1. Naikkan AppDatabase.VERSION (mis. ke 2) dan ubah entity.
 *  2. Build proyek → Room menulis app/schemas/.../2.json (skema 1.json sudah ada dari build sebelumnya).
 *  3. Tambahkan objek Migration di bawah, mis.:
 *
 *     val MIGRATION_1_2 = object : Migration(1, 2) {
 *         override fun migrate(db: SupportSQLiteDatabase) {
 *             db.execSQL("ALTER TABLE archived_messages ADD COLUMN note_encrypted BLOB")
 *         }
 *     }
 *
 *  4. Daftarkan di ALL, lalu uji dengan MigrationTestHelper (androidx.room:room-testing).
 *  5. Jangan pernah memakai fallbackToDestructiveMigration() — arsip pengguna tidak boleh hilang.
 *
 * Selain itu, DatabaseSafety menyalin file database sebelum migrasi dijalankan.
 */
object DbMigrations {
    val ALL: Array<Migration> = arrayOf()
}

object DatabaseSafety {
    private const val TAG = "DatabaseSafety"
    private const val MAX_BACKUPS = 3

    /**
     * Jika database di perangkat memakai versi lebih lama dari [targetVersion], salin file
     * database (+ WAL/SHM) ke files/db-backups/ sebelum Room menjalankan migrasi.
     * Versi dibaca langsung dari header SQLite (offset 60, "user_version") tanpa membuka database.
     */
    fun backupBeforeUpgrade(context: Context, name: String, targetVersion: Int) {
        try {
            val dbFile = context.getDatabasePath(name)
            if (!dbFile.exists() || dbFile.length() < 100) return
            val currentVersion = RandomAccessFile(dbFile, "r").use { raf ->
                raf.seek(60)
                raf.readInt()
            }
            if (currentVersion !in 1 until targetVersion) return
            val dir = File(context.filesDir, "db-backups").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            listOf("", "-wal", "-shm").forEach { suffix ->
                val source = File(dbFile.path + suffix)
                if (source.exists()) {
                    source.copyTo(File(dir, "$name-v$currentVersion-$stamp$suffix"), overwrite = true)
                }
            }
            dir.listFiles()
                ?.filter { it.name.startsWith("$name-v") && !it.name.endsWith("-wal") && !it.name.endsWith("-shm") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(MAX_BACKUPS)
                ?.forEach { old ->
                    old.delete()
                    File(old.path + "-wal").delete()
                    File(old.path + "-shm").delete()
                }
        } catch (e: Exception) {
            Log.w(TAG, "Salinan pra-migrasi gagal: ${e.javaClass.simpleName}")
        }
    }
}
