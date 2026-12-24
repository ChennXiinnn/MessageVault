package com.messagevault.app.data.repo

import com.messagevault.app.core.bd.BdSkill
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.security.CryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Kemampuan asisten yang sedang dipakai (hasil belajar terakhir yang lulus ujian), disimpan terenkripsi di basis data. */
class SkillStore(private val db: AppDatabase, private val crypto: CryptoManager) {
    /** [id] 0 = kemampuan bawaan aplikasi. */
    class Loaded(val id: Long, val skill: BdSkill?)

    private val mutex = Mutex()

    @Volatile
    private var cache: Loaded? = null

    private val _changes = MutableStateFlow(0)

    /** Naik setiap kemampuannya berganti, supaya layar menghitung ulang bacaannya. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    suspend fun current(): Loaded = cache ?: mutex.withLock {
        cache ?: withContext(Dispatchers.IO) {
            val row = db.assistantDao().activeTraining()
            val skill = row?.skillEncrypted?.let { blob ->
                try {
                    BdSkill.decode(crypto.decryptBytes(blob, CryptoManager.Field.BD_SKILL))
                } catch (_: Exception) {
                    // Kunci berganti atau berkas rusak: kembali ke kemampuan bawaan, jangan sampai penyaring berhenti.
                    null
                }
            }
            Loaded(if (skill == null) 0 else row.id, skill)
        }.also { cache = it }
    }

    fun invalidate() {
        cache = null
        _changes.value++
    }
}
