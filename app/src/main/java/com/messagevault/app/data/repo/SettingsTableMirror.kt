package com.messagevault.app.data.repo

import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.AppSettingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Menjaga tabel `app_settings` selalu berisi salinan pengaturan portabel yang sedang berlaku.
 *
 * Sumber utama pengaturan tetap DataStore, karena cepat dan langsung mengalir ke UI. Tabel ini adalah cerminnya
 * di database, ikut diekspor ke file backup, dan dibaca kembali saat restore.
 * Isinya hanya pengaturan tampilan & perilaku arsip (lihat PortableSettings), bukan data sensitif.
 */
class SettingsTableMirror(private val db: AppDatabase) {

    /** Menulis hanya baris yang berubah. Kunci lain di tabel (mis. dari versi lebih baru) dibiarkan. */
    suspend fun sync(values: Map<String, String>, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val dao = db.appSettingDao()
        val current = dao.getAll().associate { it.key to it.value }
        for ((key, value) in values) {
            if (current[key] != value) dao.upsert(AppSettingEntity(key, value, now))
        }
    }
}
