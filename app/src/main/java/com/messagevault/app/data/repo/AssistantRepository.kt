package com.messagevault.app.data.repo

import com.messagevault.app.core.MessageClassifier
import com.messagevault.app.core.bd.BdExample
import com.messagevault.app.core.bd.BdFieldExample
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdLearner
import com.messagevault.app.core.bd.BdLevel
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdSkill
import com.messagevault.app.core.bd.BdTraining
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.chat.ChatIntent
import com.messagevault.app.core.chat.ChatPhrases
import com.messagevault.app.core.chat.ChatTaught
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.BdDailyEntity
import com.messagevault.app.data.db.BdDecisionRow
import com.messagevault.app.data.db.BdFieldLessonEntity
import com.messagevault.app.data.db.BdTrainingEntity
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Ketepatan asisten dari keputusan yang benar-benar diperiksa pengguna; tidak ada angka perkiraan. */
data class AssistantProgress(
    val checked: Int = 0,
    val right: Int = 0,
    /** Pesan grup yang dibaca dan yang menjadi laporan, 14 hari terakhir. */
    val read: Int = 0,
    val reports: Int = 0,
    /** Per hari, urut lama → baru: (hari, diperiksa, benar). */
    val days: List<AssistantDay> = emptyList(),
    val lessons: Int = 0,
    val fieldLessons: Int = 0,
    /** Cara bertanya di obrolan yang sudah diingat. */
    val phrases: Int = 0,
    /** Balasan yang diajarkan di obrolan. */
    val replies: Int = 0,
    val loaded: Boolean = false
) {
    val level: BdLevel get() = BdLevel.of(checked, right)
    val percent: Int? get() = BdLevel.percent(checked, right)
    val next: Pair<BdLevel, String>? get() = BdLevel.next(checked, right)
}

data class AssistantDay(val day: LocalDate, val read: Int, val reports: Int, val checked: Int, val right: Int)

/** Satu isian yang dipelajari ("CE3" = lokasi), termasuk komponen dan nama yang dipilih pengguna. */
data class FieldLessonView(
    val id: Long, val label: String, val value: String, val text: String, val createdAt: Long,
    /** Berasal dari pengetahuan Base Control (komponen atau nama), bukan isian laporan. */
    val component: Boolean = false,
    /** Cara bertanya di obrolan: [text] = kalimat pengguna, [value] = maksud yang ia pilih. */
    val phrase: Boolean = false,
    /** Balasan yang diajarkan: [text] = kalimat pengguna, [value] = jawabannya. */
    val reply: Boolean = false
)

data class TrainingView(
    val id: Long, val at: Long, val accepted: Boolean, val active: Boolean, val own: Int, val ownBefore: Int, val ownAfter: Int,
    val exam: Int, val examBefore: Int, val examAfter: Int, val fields: Int, val fieldsBefore: Int, val fieldsAfter: Int, val note: String
)

/**
 * Asisten yang belajar di HP: melatih [BdSkill] dari jawaban pengguna, menghitung ketepatannya, dan mengingat cara pengguna bertanya.
 * Semuanya offline; tidak ada isi pesan yang keluar dari HP. Obrolannya sendiri ada di [AssistantChat].
 */
class AssistantRepository(
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val settings: SettingsRepository,
    private val bd: BdRepository,
    private val skills: SkillStore,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }
) {
    private val dao = db.assistantDao()
    private val bdDao = db.bdDao()
    private val training = Mutex()
    private val zone: ZoneId get() = zoneProvider()

    // =====================================================================
    // Belajar
    // =====================================================================

    private val corrected = Channel<Unit>(Channel.CONFLATED)
    private val _news = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Kabar sesudah pembetulan yang baru saja dibuat selesai dipelajari, untuk ditampilkan di layar yang sedang terbuka. */
    val news: SharedFlow<String> = _news.asSharedFlow()

    /** Ada yang baru dibetulkan: dipelajari beberapa detik lagi, sekali untuk semua pembetulan yang berturut-turut. */
    fun learnSoon() {
        corrected.trySend(Unit)
    }

    /** Dijalankan sekali selama aplikasinya hidup. */
    suspend fun learnFromCorrections() {
        for (x in corrected) {
            do delay(SETTLE_MS) while (corrected.tryReceive().isSuccess)
            try {
                if (!settings.current().assistantLearning) continue
                val before = bd.readings()
                if (learn()?.accepted != true) continue
                val after = bd.readings()
                val changed = after.count { (id, now) -> before[id].let { it != null && it != now } }
                _news.emit("Pembetulan Anda sudah dipelajari." + if (changed > 0) " $changed laporan lain dibaca ulang dan ikut berubah." else "")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Dicoba lagi pada pembetulan berikutnya, atau malam nanti.
            }
        }
    }

    /**
     * Belajar dari semua jawaban pengguna. [force] false = hanya bila ada jawaban baru sejak belajar terakhir (dipakai tiap malam).
     * Null bila tidak ada yang perlu dipelajari.
     */
    suspend fun learn(force: Boolean = false, now: Long = System.currentTimeMillis()): BdTraining? = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        training.withLock {
            val newest = dao.newestLesson() ?: return@withLock null
            val last = dao.lastTraining()
            if (!force && last != null && last.createdAt >= newest) return@withLock null
            val examples = bdDao.lessons().mapNotNull { e ->
                crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON)?.let { BdExample(it, e.isReport, BdIntent.fromName(e.intent), e.createdAt) }
            }
            val fields = dao.fieldLessons().mapNotNull { e ->
                val part = BdPart.fromName(e.part) ?: return@mapNotNull null
                val text = crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON) ?: return@mapNotNull null
                val value = crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON) ?: return@mapNotNull null
                BdFieldExample(text, part, value, e.createdAt)
            }
            val result = BdLearner.train(examples, fields, settings.current().bdUnitPrefixes(), seed = now)
            // Terlalu sedikit contoh: tidak ada yang dicatat, supaya riwayatnya hanya berisi belajar yang sungguhan.
            if (!result.accepted && result.own < BdLearner.MIN_EXAMPLES && result.fields == 0) return@withLock result
            val id = dao.insertTraining(
                BdTrainingEntity(
                    createdAt = now, accepted = result.accepted, active = false, own = result.own, ownBefore = result.ownBefore, ownAfter = result.ownAfter,
                    exam = result.exam, examBefore = result.examBefore, examAfter = result.examAfter, fields = result.fields, fieldsBefore = result.fieldsBefore,
                    fieldsAfter = result.fieldsAfter, note = result.note,
                    skillEncrypted = result.skill?.let { crypto.encryptBytes(it.encode(), Field.BD_SKILL) }
                )
            )
            if (result.accepted) activate(id, now)
            dao.trimSkills(KEEP_SKILLS)
            dao.trimTrainings(KEEP_TRAININGS)
            result
        }
    }

    private suspend fun activate(id: Long, now: Long) {
        dao.setActiveTraining(id)
        skills.invalidate()
        // Laporan yang belum diputuskan langsung dinilai dengan kemampuan barunya.
        bd.reclassifyRecent(now)
    }

    /** Kembali ke kemampuan sebelum belajar terakhir; bila tidak ada, ke kemampuan bawaan. */
    suspend fun revert(now: Long = System.currentTimeMillis()): Boolean = withContext(Dispatchers.IO) {
        training.withLock {
            val active = dao.activeTraining() ?: return@withLock false
            activate(dao.trainingBefore(active.id)?.id ?: 0, now)
            true
        }
    }

    /** Menghapus semua yang dipelajari: jawaban, isian, dan hasil latihannya. Laporan tidak ikut terhapus. */
    suspend fun forgetEverything(now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        training.withLock {
            bdDao.deleteAllLessons()
            dao.deleteAllFieldLessons()
            dao.deleteAllTrainings()
            skills.invalidate()
            reloadPhrases()
        }
        bd.forgetLesson(null, now)
    }

    fun observeTrainings(limit: Int = 30): Flow<List<TrainingView>> = dao.observeTrainings(limit).map { rows ->
        rows.map { TrainingView(it.id, it.createdAt, it.accepted, it.active, it.own, it.ownBefore, it.ownAfter, it.exam, it.examBefore, it.examAfter, it.fields, it.fieldsBefore, it.fieldsAfter, it.note) }
    }

    fun observeFieldLessons(): Flow<List<FieldLessonView>> = dao.observeFieldLessons().map { rows ->
        crypto.ensureReady()
        rows.mapNotNull { e ->
            if (e.part == REPLY) return@mapNotNull FieldLessonView(
                e.id, "Balasan", crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON) ?: ArchiveRepository.UNREADABLE, crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON) ?: ArchiveRepository.UNREADABLE, e.createdAt, reply = true
            )
            val component = e.part.startsWith(KnowledgeStore.PREFIX)
            if (e.part == PHRASE) {
                val intent = ChatIntent.fromName(crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON)) ?: return@mapNotNull null
                return@mapNotNull FieldLessonView(e.id, "Cara bertanya", intent.ask ?: intent.name, crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON) ?: ArchiveRepository.UNREADABLE, e.createdAt, phrase = true)
            }
            val label = when {
                e.part == KnowledgeStore.NAME -> "Nama"
                component -> KnowledgeStore.partOf(e.part)?.label
                else -> BdPart.fromName(e.part)?.label
            } ?: return@mapNotNull null
            FieldLessonView(
                e.id, label, crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON) ?: ArchiveRepository.UNREADABLE,
                crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON).orEmpty().split(KnowledgeStore.SEPARATOR).firstOrNull { it.isNotBlank() }.orEmpty(), e.createdAt, component
            )
        }
    }.flowOn(Dispatchers.Default)

    suspend fun forgetField(id: Long): Unit = withContext(Dispatchers.IO) {
        dao.deleteFieldLesson(id)
        reloadPhrases()
    }

    // =====================================================================
    // Cara bertanya di obrolan
    // =====================================================================

    @Volatile
    private var phraseCache: ChatPhrases? = null

    /** Kalimat yang maksudnya pernah dipilihkan pengguna di obrolan. */
    suspend fun phrases(): ChatPhrases = phraseCache ?: withContext(Dispatchers.IO) {
        ChatPhrases(
            dao.fieldLessons().filter { it.part == PHRASE }.mapNotNull { e ->
                val intent = ChatIntent.fromName(crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON)) ?: return@mapNotNull null
                crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON)?.let { it to intent }
            }
        )
    }.also { phraseCache = it }

    suspend fun keepPhrase(text: String, intent: ChatIntent, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        dao.putFieldLesson(
            BdFieldLessonEntity(
                textHash = BdRepository.textHash(crypto, text), part = PHRASE, valueEncrypted = crypto.encrypt(intent.name, Field.BD_LESSON),
                textEncrypted = crypto.encrypt(text.take(BdRepository.LESSON_CHARS), Field.BD_LESSON), createdAt = now
            )
        )
        phraseCache = null
    }

    @Volatile
    private var replyCache: ChatTaught? = null

    /** Balasan yang diajarkan pengguna di obrolan. */
    suspend fun replies(): ChatTaught = replyCache ?: withContext(Dispatchers.IO) {
        ChatTaught(
            dao.fieldLessons().filter { it.part == REPLY }.mapNotNull { e ->
                val text = crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON) ?: return@mapNotNull null
                crypto.decryptOrNull(e.valueEncrypted, Field.BD_LESSON)?.let { text to it }
            }
        )
    }.also { replyCache = it }

    /** Mengingat balasan untuk satu kalimat; balasan lamanya, bila ada, diganti dan dikembalikan sebagai hasil. */
    suspend fun keepReply(question: String, answer: String, now: Long = System.currentTimeMillis()): String? = withContext(Dispatchers.IO) {
        val hash = BdRepository.textHash(crypto, question)
        val before = dao.fieldLessons().firstOrNull { it.part == REPLY && it.textHash == hash }?.let { crypto.decryptOrNull(it.valueEncrypted, Field.BD_LESSON) }
        dao.putFieldLesson(
            BdFieldLessonEntity(
                textHash = hash, part = REPLY, valueEncrypted = crypto.encrypt(answer.take(BdRepository.LESSON_CHARS), Field.BD_LESSON),
                textEncrypted = crypto.encrypt(question.take(BdRepository.LESSON_CHARS), Field.BD_LESSON), createdAt = now
            )
        )
        replyCache = null
        before
    }

    suspend fun forgetReply(question: String): Unit = withContext(Dispatchers.IO) {
        dao.deleteFieldLesson(BdRepository.textHash(crypto, question), REPLY)
        replyCache = null
    }

    /** Pelajaran di basis data diganti dari luar (cadangan atau aplikasi yang dibagikan): dibaca ulang. */
    fun reloadPhrases() {
        phraseCache = null
        replyCache = null
    }

    // =====================================================================
    // Latihan
    // =====================================================================

    /** Pesan yang paling diragukan asisten dalam tiga hari terakhir, dari laporan maupun yang disaring; pesan berisi sama cukup sekali. */
    fun doubtful(items: List<BdItem>, skipped: Set<Long>, now: Long = System.currentTimeMillis()): List<BdItem> =
        items.filter { it.doubt > 0 && it.sentAt >= now - PRACTICE_MS && it.id !in skipped && it.text.isNotBlank() }
            .distinctBy { it.text.lowercase().trim() }
            .sortedWith(compareByDescending<BdItem> { it.doubt }.thenByDescending { it.sentAt })
            .take(DAILY_PRACTICE)

    // =====================================================================
    // Ketepatan
    // =====================================================================

    fun observeProgress(now: Long = System.currentTimeMillis()): Flow<AssistantProgress> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val live = today.minusDays(LIVE_DAYS - 1)
        return combine(
            dao.observeDaily(today.minusDays(WINDOW_DAYS - 1).toString()),
            dao.observeDecisions(live.atStartOfDay(zone).toInstant().toEpochMilli()),
            bdDao.observeLessons(),
            dao.observeFieldLessons()
        ) { daily, decisions, lessons, fields ->
            val frozen = daily.mapNotNull { d -> runCatching { LocalDate.parse(d.day) }.getOrNull()?.takeIf { it < live }?.let { AssistantDay(it, d.read, d.reports, d.checked, d.right) } }
            val fresh = count(decisions)
            val days = (frozen + fresh).sortedBy { it.day }
            AssistantProgress(
                checked = days.sumOf { it.checked }, right = days.sumOf { it.right }, read = days.sumOf { it.read }, reports = days.sumOf { it.reports },
                days = days, lessons = lessons.size, fieldLessons = fields.count { it.part != PHRASE && it.part != REPLY }, phrases = fields.count { it.part == PHRASE }, replies = fields.count { it.part == REPLY }, loaded = true
            )
        }.flowOn(Dispatchers.Default)
    }

    private fun count(rows: List<BdDecisionRow>): List<AssistantDay> = rows.groupBy { Instant.ofEpochMilli(it.messageTime).atZone(zone).toLocalDate() }.map { (day, list) ->
        AssistantDay(
            day, list.size,
            list.count { it.userVerdict == BdItem.USER_LAPORAN || (it.userVerdict == null && it.verdict == BdVerdict.LAPORAN.name) },
            list.count { decided(it) != null }, list.count { decided(it) == true }
        )
    }

    /**
     * Apakah keputusan asisten terbukti benar? Laporan yang disalin = benar; dihapus sebagai "bukan laporan" atau diambil dari
     * Disaring = salah. "Perlu cek" tidak dihitung, karena asisten memang bertanya. Null = belum diperiksa pengguna.
     */
    private fun decided(r: BdDecisionRow): Boolean? = when (r.verdict) {
        BdVerdict.LAPORAN.name -> when {
            r.userVerdict == BdItem.USER_BUKAN -> false
            r.userVerdict != null || r.copiedAt != null -> true
            else -> null
        }
        BdVerdict.OBROLAN.name -> when (r.userVerdict) {
            BdItem.USER_LAPORAN -> false
            BdItem.USER_BUKAN -> true
            else -> null
        }
        else -> null
    }

    /** Menyimpan hitungan hari-hari yang laporannya sebentar lagi dibersihkan. Dipanggil tiap malam. */
    suspend fun freezeDaily(now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val rows = count(dao.decisions(today.minusDays(LIVE_DAYS - 1).atStartOfDay(zone).toInstant().toEpochMilli()))
        dao.putDaily(rows.map { BdDailyEntity(it.day.toString(), it.read, it.reports, it.checked, it.right) })
        dao.trimDaily(today.minusDays(120).toString())
    }

    // =====================================================================
    // Perbaikan data dari versi lama
    // =====================================================================

    /**
     * Sebelum versi 2.0, kalimat pengganti dari Android ("Sensitive notification content hidden") tersimpan sebagai pesan biasa.
     * Pesan itu ditandai ulang, supaya penyebab laporan yang tidak terbaca langsung kelihatan. Hasil: jumlah yang ditandai.
     */
    suspend fun markOldHidden(systemText: String?, since: Long): Int = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        var after = 0L
        var marked = 0
        while (true) {
            val rows = dao.textMessages(since, after, PAGE)
            if (rows.isEmpty()) break
            after = rows.last().id
            val ids = rows.filter { MessageClassifier.isHiddenBySystem(crypto.decryptOrNull(it.messageBodyEncrypted, Field.MESSAGE_BODY), systemText) }.map { it.id }
            if (ids.isNotEmpty()) {
                dao.markRedacted(ids)
                dao.deleteItemsOfMessages(ids)
                marked += ids.size
            }
            if (rows.size < PAGE) break
        }
        marked
    }

    companion object {
        /** Nama isian di tabel pelajaran untuk cara bertanya di obrolan. */
        const val PHRASE = "CHAT"

        /** Balasan yang diajarkan pengguna di obrolan. */
        const val REPLY = "CHAT_REPLY"
        const val DAILY_PRACTICE = 10
        private const val PRACTICE_MS = 3 * 86_400_000L
        const val WINDOW_DAYS = 14L

        /** Pesan yang disaring disimpan 3 hari (lihat BdRepository.prune), jadi hanya hari ini dan dua hari sebelumnya yang lengkap. */
        private const val LIVE_DAYS = 3L
        private const val KEEP_SKILLS = 4

        /** Jeda sesudah pembetulan terakhir, supaya beberapa isian yang dibetulkan berturut-turut dipelajari sekaligus. */
        private const val SETTLE_MS = 3_000L
        private const val KEEP_TRAININGS = 60
        private const val PAGE = 400
    }
}
