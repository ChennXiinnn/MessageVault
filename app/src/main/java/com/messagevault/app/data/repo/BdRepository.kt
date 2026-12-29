package com.messagevault.app.data.repo

import androidx.room.withTransaction
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.Fingerprints
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.SourceType
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.WhatsAppCopyParser
import com.messagevault.app.core.bd.BdBrain
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdCopy
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdFeatures
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdLearner
import com.messagevault.app.core.bd.BdLesson
import com.messagevault.app.core.bd.BdLessonBook
import com.messagevault.app.core.bd.BdLikeness
import com.messagevault.app.core.bd.BdMerge
import com.messagevault.app.core.bd.BdMove
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdPlaces
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdReply
import com.messagevault.app.core.bd.BdReplyLink
import com.messagevault.app.core.bd.BdResult
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdSkill
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdUnit
import com.messagevault.app.core.bd.BdUnitGuess
import com.messagevault.app.core.bd.BdUnitNotes
import com.messagevault.app.core.bd.BdUnitSense
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.send.InboxProtocol
import com.messagevault.app.core.send.SendItem
import com.messagevault.app.core.send.SentMark
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.ArchivedMessageEntity
import com.messagevault.app.data.db.BdFieldLessonEntity
import com.messagevault.app.data.db.BdGroupEntity
import com.messagevault.app.data.db.BdItemEntity
import com.messagevault.app.data.db.BdItemRow
import com.messagevault.app.data.db.BdLessonEntity
import com.messagevault.app.data.db.BdMergedRow
import com.messagevault.app.data.db.BdRuleEntity
import com.messagevault.app.data.db.ConversationEntity
import com.messagevault.app.data.db.GroupTitleRow
import com.messagevault.app.data.db.ReportsStamp
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.security.CryptoManager.Field
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject

// =====================================================================
// Model siap tampil (sudah didekripsi, hanya di memori)
// =====================================================================

data class BdGroupChoice(
    val conversationId: Long,
    val title: String,
    val sourcePackage: String,
    val lastMessageAt: Long,
    val selected: Boolean
)

data class BdItem(
    val id: Long,
    val conversationId: Long,
    val messageId: Long?,
    val group: String,
    val sender: String,
    /** Teks pesan (versi terbaru) apa adanya. */
    val text: String,
    val sentAt: Long,
    val shiftDate: LocalDate,
    val shift: BdShift,
    val verdict: BdVerdict,
    /** LAPORAN / BUKAN / HAPUS / null — keputusan pengguna selalu menang. */
    val userVerdict: String?,
    val status: BdStatus,
    val job: BdJob,
    val units: List<BdUnit>,
    val start: String?,
    val finish: String?,
    val rule: Int,
    val reasons: List<String>,
    val flags: List<String>,
    val notes: List<String>,
    val edited: Boolean,
    val previousText: String?,
    val fromImport: Boolean,
    val textFromImport: Boolean,
    val isMedia: Boolean,
    /** Pesan aslinya ditarik pengirim (bukti kuat dari WhatsApp). */
    val revoked: Boolean,
    /** Hilang dari notifikasi; bukan bukti penarikan, hanya catatan. */
    val possiblyRevoked: Boolean,
    val keepRevoked: Boolean,
    val copiedAt: Long?,
    /** Grup lain tempat pesan yang sama juga dikirim (9.5), dengan jamnya. */
    val alsoIn: List<Pair<String, Long>>,
    /** Pesan yang sama dikirim ulang di grup yang sama. */
    val resentTimes: List<Long>,
    /** Foto berjudul (6.5) yang digabung ke laporan ini. */
    val absorbedPhotos: Int,
    val suggestedUnit: String?,
    val suggestedAt: Long?,
    /** Asal saran unit: SUGGEST_TEXT, SUGGEST_NUMBER, SUGGEST_HISTORY, atau SUGGEST_LIST. */
    val suggestedFrom: String?,
    val chosenUnit: String?,
    /** Maksud pesan menurut AI dan keyakinannya (50–99); null untuk laporan lama atau yang tidak dinilai AI. */
    val intent: BdIntent?,
    val confidence: Int?,
    val copyPreview: BdCopy.Adjusted,
    val decryptFailed: Boolean,
    /** Lembar laporan per unit, hasil bacaan asisten; isian yang dibetulkan pengguna sudah termasuk. */
    val sheets: List<BdSheet> = emptyList(),
    /** Jenis atau statusnya diubah pengguna. */
    val kindChanged: Boolean = false,
    /** Unitnya tertulis tetapi belum pasti yang mana; pilihannya ditanyakan ke pengguna. */
    val unitAsk: BdUnitGuess? = null,
    /** Pengguna memilih melanjutkan tanpa unit. */
    val unitSkipped: Boolean = false,
    /** Laporan yang dibalas pesan ini ("Ready per jam sekarang"); unitnya diambil dari sana. */
    val reply: BdReplyLink? = null,
    /** Laporan lain yang mungkin dibalas, yang paling cocok dulu. */
    val replyOptions: List<BdReplyLink> = emptyList(),
    /** Catatan kirimannya ke alat Base Control; null = tidak pernah dikirim. */
    val sent: SentMark? = null
) {
    /** Sudah ada di alat Base Control, jadi tidak perlu disalin. */
    val delivered: Boolean get() = sent?.delivered == true

    /** Selesai: disalin dari sini, atau sudah disalin ke sheet di alat Base Control. */
    val closed: Boolean get() = copiedAt != null || delivered && sent?.taken == true

    /** Masih perlu disalin pengguna. */
    val toCopy: Boolean get() = readyToCopy && copiedAt == null && !delivered

    /** Kalimat pendek untuk kartu: masalah atau pekerjaannya. */
    val headline: String?
        get() = sheets.mapNotNull { it.headline }.distinct().takeIf { it.isNotEmpty() }?.joinToString(" · ")

    /** Seberapa perlu ditanyakan ke pengguna: 100 = benar-benar ragu, 0 = yakin. */
    val doubt: Int
        get() = when {
            closed || decryptFailed -> 0
            asksUnit -> 100
            userVerdict != null -> 0
            verdict == BdVerdict.CEK -> 100
            confidence == null || rule == 0 -> 0
            confidence < 85 -> 100 - confidence
            else -> 0
        }

    /** Satu catatan per unit, untuk cerita unit, rekap, dan tanya jawab. */
    fun records(): List<BdRecord> {
        // Laporan yang ditarik pengirimnya dan belum dipastikan juga tidak dihitung sebagai laporan.
        val check = effective != BdVerdict.LAPORAN || revokedUnconfirmed
        if (sheets.isEmpty()) return listOf(BdRecord(id, null, status, job, sentAt, shiftDate, shift, start, finish, sender = sender, group = group, text = text, check = check, copied = copiedAt != null || delivered, sent = delivered && copiedAt == null))
        return sheets.map { s ->
            BdRecord(
                id, s.value(BdPart.UNIT), s.status, s.job, sentAt, shiftDate, shift, s.value(BdPart.MULAI), s.value(BdPart.SELESAI), s.value(BdPart.PROBLEM)?.replace('\n', ' '),
                s.value(BdPart.TINDAKAN)?.replace('\n', ' '), s.value(BdPart.TUNGGU), s.value(BdPart.LOKASI), s.value(BdPart.MEKANIK), s.value(BdPart.HM), sender, group, text, check, s.missing, copiedAt != null || delivered, delivered && copiedAt == null
            )
        }
    }

    val effective: BdVerdict
        get() = when (userVerdict) {
            USER_LAPORAN -> BdVerdict.LAPORAN
            USER_BUKAN, USER_HAPUS -> BdVerdict.OBROLAN
            else -> verdict
        }

    /** Dihapus pengguna dari Laporan BD (bukan laporan, atau laporannya salah). */
    val deletedByUser: Boolean get() = userVerdict == USER_BUKAN || userVerdict == USER_HAPUS

    /** Tab tempat laporan ini tampil; pesan berisi beberapa unit bisa tampil di beberapa tab. */
    val categories: Set<BdCategory> get() = BdCategory.of(effectiveUnits, job, status)

    /** Ditarik dan pengguna belum memutuskan tetap disalin. */
    val revokedUnconfirmed: Boolean get() = revoked && !keepRevoked

    /** Pilihan untuk pertanyaan "Unitnya yang mana?": yang disebut di pesan lain grup ini lebih dulu, lalu menurut daftar unit. */
    val unitOptions: List<String>
        get() = if (unitAsk == null) emptyList() else (listOfNotNull(suggestedUnit?.takeIf { suggestedFrom != SUGGEST_HISTORY && unitAsk.doubt == null }) + unitAsk.options).distinct().take(4)

    /** Unit yang tulisannya di pesan berbeda dengan kodenya, dengan huruf besar kecil aslinya ("Exa 950"). */
    val rewritten: List<String>
        get() = if (units.isEmpty()) listOfNotNull(unitAsk?.written?.takeIf { chosenUnit != null && it.isNotBlank() })
        else BdReader.readings(units).map { (raw, _) -> text.indexOf(raw, ignoreCase = true).let { if (it < 0) raw else text.substring(it, it + raw.length) } }

    /** Sudah pasti laporan, tinggal unitnya yang ditanyakan ("Merah 950" itu unit apa?). */
    val asksUnit: Boolean get() = unitOpen && effective == BdVerdict.LAPORAN

    /** Pertanyaan tentang unitnya belum dijawab. */
    val unitOpen: Boolean get() = unitAsk != null && units.size <= 1 && chosenUnit == null && !unitSkipped

    /** Tampil di bagian "Perlu cek". */
    val needsCheck: Boolean
        get() = !closed &&
            (decryptFailed || effective == BdVerdict.CEK || (effective == BdVerdict.LAPORAN && revokedUnconfirmed) || asksUnit)

    /** Ikut "Salin semua". Yang unitnya masih ditanyakan menunggu jawabannya dulu. */
    val readyToCopy: Boolean get() = effective == BdVerdict.LAPORAN && !revokedUnconfirmed && !decryptFailed && !asksUnit

    /** Pesannya tidak menulis unit; unitnya diambil dari laporan yang dibalas atau dipilih pengguna dari sana. */
    val fromReply: Boolean get() = units.isEmpty() && reply != null

    /** Unit yang dipakai untuk "BD terbuka": unit tertulis, unit yang dipilih pengguna, atau unit dari laporan yang dibalas. */
    val effectiveUnits: List<BdUnit>
        get() = units.ifEmpty {
            (chosenUnit ?: reply?.unit)?.let { listOf(BdUnit(it, it, status, start, finish, job)) } ?: emptyList()
        }

    companion object {
        const val USER_LAPORAN = "LAPORAN"

        /** Bukan laporan: AI belajar dari pesan ini. */
        const val USER_BUKAN = "BUKAN"

        /** Memang laporan, tetapi salah: hanya disingkirkan, AI tidak belajar apa-apa. */
        const val USER_HAPUS = "HAPUS"

        const val SUGGEST_TEXT = "TEKS"
        const val SUGGEST_NUMBER = "NOMOR"
        const val SUGGEST_HISTORY = "RIWAYAT"
        const val SUGGEST_LIST = "DAFTAR"
        const val SUGGEST_REPLY = "BALASAN"
    }
}

data class BdShiftGroup(
    val date: LocalDate,
    val shift: BdShift,
    val check: List<BdItem>,
    val pending: List<BdItem>,
    val copied: List<BdItem>
)

data class BdRuleView(
    val id: Long,
    val sender: String,
    val shape: String,
    val example: String,
    /** LAPORAN = selalu laporan; BUKAN = abaikan. */
    val action: String,
    /** SUGGESTED / ACTIVE */
    val state: String,
    val corrections: Int
)

/** Unit yang dipilih pengguna untuk satu laporan, tulisan yang diingat karenanya ("exka=ex"), dan keadaan sebelumnya untuk dibatalkan. */
data class UnitChoice(
    val code: String, val lesson: String?, val itemId: Long, val previousUnit: String?, val previousVerdict: String?, val previousWords: String,
    /** Yang diingat, atau kenapa tidak diingat: "nomor 904 berarti DT-904". */
    val said: String? = null,
    /** Laporan lain yang unitnya ikut dibetulkan. */
    val similar: Int = 0,
    /** Kode sebelumnya, bila yang diganti salah satu dari beberapa unit di pesannya. */
    val from: String? = null,
    /** Daftar tulisan unit berubah: ada yang baru diingat, atau yang keliru dilupakan. */
    val reread: Boolean = false
) {
    /** Kalimat untuk pengguna sesudah unitnya disimpan. */
    val message: String
        get() = "Unitnya $code." + (if (said == null) "" else if (lesson != null) " Diingat: $said." else " ${said.replaceFirstChar { it.uppercase() }}.") + if (similar > 0) " $similar laporan lain ikut dibetulkan." else ""
}

/** Satu koreksi pengguna yang dipakai AI untuk menilai pesan serupa. */
data class BdLessonView(val id: Long, val isReport: Boolean, val text: String, val createdAt: Long)

/** Yang perlu dikembalikan bila pengguna menekan "Urungkan". */
data class BdUndo(
    /** id laporan → keputusan sebelum dihapus. */
    val previous: Map<Long, String?>,
    /** Pesan serupa yang ikut keluar dari daftar karena AI belajar dari penghapusan ini. */
    val alsoHidden: Int
)

/** Satu contoh yang diajarkan lewat obrolan, dan yang perlu dikembalikan bila dibatalkan. */
class BdTaught internal constructor(
    val text: String,
    /** Pesan lain yang ikut pindah karena pelajaran ini. */
    val similar: Int,
    internal val verdicts: Map<Long, String?>,
    internal val before: BdLessonEntity?
)

/** Satu grup di halaman Pembaca: dibaca atau tidak, dan berapa pesannya dalam 24 jam terakhir. */
data class ReaderGroup(
    val conversationId: Long,
    val title: String,
    val selected: Boolean,
    val read: Int,
    val hidden: Int,
    /** Berapa orang yang pesannya masuk. Bila hanya satu dua orang di grup yang ramai, grupnya mungkin masih Sorotan. */
    val senders: Int,
    val lastAt: Long,
    /** Dipilih lewat namanya atau Ekspor chat, dan notifikasinya belum pernah masuk. */
    val waiting: Boolean = false,
    /** Percakapan lain dengan nama yang sama (dari Ekspor chat), ikut dilepas bersama grup ini. */
    val twins: List<Long> = emptyList()
)

data class BdBox(
    val groups: List<BdShiftGroup> = emptyList(),
    val pendingCount: Int = 0,
    val checkCount: Int = 0,
    /** Laporan yang belum disalin per tab (pesan berisi beberapa unit dihitung di tiap tabnya). */
    val counts: Map<BdCategory, Int> = emptyMap(),
    val selectedGroups: Int = 0,
    /** Unit yang belum ada RFU-nya menurut laporan dua shift terakhir (9.6), yang paling lama berhenti dulu. */
    val openUnits: List<BdEpisode> = emptyList(),
    val suggestions: List<BdRuleView> = emptyList(),
    val loaded: Boolean = false
)

data class BdCopyBatch(val text: String, val ids: List<Long>, val count: Int, val adjusted: Int)

data class BdReconcileResult(
    val checked: Int,
    val alreadyThere: Int,
    val addedReports: Int,
    val addedOther: Int,
    val completedTexts: Int,
    val windowHours: Int
)

data class BdReminderCounts(val pending: Int, val check: Int, val openUnits: Int)

/**
 * Penyaring laporan BD, sepenuhnya di HP. Yang mengirim laporannya ke alat Base Control (bila disambungkan pengguna) adalah ReportSender.
 *
 * Hanya pesan dari grup yang DIPILIH pengguna yang disaring (satu per satu, atau lewat "Semua grup");
 * chat pribadi tidak pernah dibaca oleh kelas ini. Maksud pesan dinilai AI kecil di HP (BdBrain), dan AI belajar
 * dari koreksi pengguna lewat tabel bd_lessons.
 * Isi, nama, unit, alasan, dan tanda disimpan terenkripsi (CryptoManager, AES-GCM) di tabel bd_items.
 * Teks asli di arsip tidak pernah diubah; penyesuaian salinan dihitung saat ditampilkan dan selalu terlihat.
 */
class BdRepository(
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    private val settings: SettingsRepository,
    private val skills: SkillStore = SkillStore(db, crypto),
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }
) {
    /** Pengetahuan Base Control yang dimasukkan pengguna (daftar unit), untuk memastikan kode unit; null bila belum ada. */
    var knowledge: suspend () -> BdKnowledge? = { null }

    /** Laporan yang sudah sampai di alat Base Control, per nomor laporan; kosong selama pengirimannya tidak dipakai. */
    var deliveries: StateFlow<Map<Long, SentMark>> = MutableStateFlow(emptyMap())

    /** Catatan posisi dan HM unit dari semua pesan grup yang dibaca, laporan atau bukan; null = tidak dicatat. */
    var unitBook: UnitBookStore? = null

    /** Dipanggil sesudah pengguna membetulkan sesuatu yang bisa dipelajari, supaya asisten belajar saat itu juga. */
    var onCorrected: () -> Unit = {}

    /** Dipanggil begitu pesan grup yang baru masuk dinilai laporan (bukan dari impor atau pengisian awal), untuk kabar "laporan baru". */
    var onNewReports: suspend (List<Long>) -> Unit = {}

    private val dao = db.bdDao()
    private val assistant = db.assistantDao()
    private val sheetCache = ConcurrentHashMap<Long, Triple<Long, Long, List<BdSheet>>>()
    private val conversations = db.conversationDao()
    private val mutex = Mutex()
    private val payloadCache = ConcurrentHashMap<Long, Pair<Long, BdPayload>>()

    private val zone: ZoneId get() = zoneProvider()

    // =====================================================================
    // Grup terpilih
    // =====================================================================

    fun observeGroupChoices(): Flow<List<BdGroupChoice>> = dao.observeGroupChoices().map { rows ->
        crypto.ensureReady()
        rows.filter { it.sourcePackage != MonitoredApps.SIMULATION || it.selected }.map {
            BdGroupChoice(
                conversationId = it.id,
                title = crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) ?: ArchiveRepository.UNREADABLE,
                sourcePackage = it.sourcePackage,
                lastMessageAt = it.lastMessageAt,
                selected = it.selected
            )
        }
    }.flowOn(Dispatchers.Default)

    fun observeGroupCount(): Flow<Int> = dao.observeGroupCount()

    /** Semua grup yang dikenali beserta jumlah pesannya dalam 24 jam terakhir, untuk halaman Pembaca. */
    fun observeReaderGroups(now: Long = System.currentTimeMillis()): Flow<List<ReaderGroup>> = assistant.observeReaderGroups(now - DAY_MS, MonitoredApps.SIMULATION).map { rows ->
        crypto.ensureReady()
        val all = rows.map { it to (titleOf(it.titleEncrypted) ?: ArchiveRepository.UNREADABLE) }
        val (live, offline) = all.partition { (row, _) -> MonitoredApps.isLive(row.sourcePackage) }
        // Grup yang sama bisa tercatat dua kali: dari notifikasinya, dan dari Ekspor chat atau nama yang ditulis lebih dulu.
        val used = HashSet<Long>()
        val shown = live.map { (row, title) ->
            val twins = TextTools.sameTitle(title, offline) { it.second }.map { it.first.id }
            used += twins
            ReaderGroup(row.id, title, row.selected, row.read, row.hidden, row.senders, row.lastAt ?: 0, twins = twins)
        } + offline.filter { it.first.id !in used }.map { (row, title) -> ReaderGroup(row.id, title, row.selected, row.read, row.hidden, row.senders, row.lastAt ?: 0, waiting = true) }
        shown.sortedWith(compareByDescending<ReaderGroup> { it.selected }.thenByDescending { it.lastAt })
    }.flowOn(Dispatchers.Default)

    suspend fun isGroupSelected(conversationId: Long): Boolean = withContext(Dispatchers.IO) { dao.isGroupSelected(conversationId) }

    /**
     * Memilih/melepas grup. Saat dipilih, pesan terakhir grup itu ikut disaring (lihat [fillLocked]).
     * Saat dilepas, seluruh isi Kotak dari grup itu dihapus (arsip pesannya tetap utuh).
     * Hanya percakapan grup yang bisa dipilih.
     */
    suspend fun setGroupSelected(conversationId: Long, selected: Boolean, now: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            crypto.ensureReady()
            mutex.withLock {
                val conversation = conversations.getById(conversationId) ?: return@withLock 0
                if (selected) {
                    require(conversation.isGroup) { "Hanya grup yang bisa dipilih untuk Penyaring BD." }
                    dao.putGroup(BdGroupEntity(conversationId, now))
                    fillLocked(conversationId, now, prefs())
                } else {
                    db.withTransaction {
                        dao.deleteForConversation(conversationId)
                        // Barisnya disimpan sebagai "dilepas", supaya "Semua grup" tidak memasukkannya lagi. Grup yang baru ditulis namanya
                        // dan belum punya pesan cukup dihapus.
                        if (!MonitoredApps.isLive(conversation.sourcePackage) && dao.messageCount(conversationId) == 0) conversations.deleteById(conversationId)
                        else dao.putGroup(BdGroupEntity(conversationId, now, excluded = true))
                    }
                    unitBook?.forgetGroup(conversationId)
                    0
                }
            }.also { if (selected && unitBook != null) noteOld(conversationId, now - NOTES_MS, prefs()) }
        }

    /**
     * "Semua grup": seluruh grup yang ada dipilih sekaligus dan grup baru ikut otomatis. Chat pribadi tidak pernah ikut.
     * Saat dimatikan, grup yang sudah terpilih tetap disaring; hanya grup baru yang tidak lagi ikut otomatis.
     */
    suspend fun setAllGroups(enabled: Boolean, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        settings.setBdAllGroups(enabled)
        if (!enabled) return@withContext 0
        crypto.ensureReady()
        val ids = dao.unselectedGroupIds(MonitoredApps.SIMULATION)
        for (id in ids) mutex.withLock {
            dao.putGroup(BdGroupEntity(id, now))
            fillLocked(id, now, prefs())
        }
        if (ids.isNotEmpty() && unitBook != null) prefs().let { p -> for (id in ids) noteOld(id, now - NOTES_MS, p) }
        ids.size
    }

    private enum class Choice { NO, YES, JUST_NOW }

    /**
     * Grup baru ikut dibaca bila "Semua grup" menyala, atau bila namanya sama dengan grup yang sudah dipilih: grup yang dipilih lewat namanya
     * atau lewat Ekspor chat baru punya percakapan notifikasi saat pesan pertamanya masuk. Grup yang pernah dilepas pengguna tetap tidak disaring.
     */
    private suspend fun selectedOrAuto(conversationId: Long, now: Long): Choice {
        val row = dao.group(conversationId)
        if (row != null) return if (row.excluded) Choice.NO else Choice.YES
        val conversation = conversations.getById(conversationId) ?: return Choice.NO
        if (!conversation.isGroup || conversation.sourcePackage == MonitoredApps.SIMULATION) return Choice.NO
        if (!settings.current().bdAllGroups) {
            val chosen = dao.chosenTitles()
            if (chosen.isEmpty() || !isChosenName(conversation.titleEncrypted, chosen)) return Choice.NO
        }
        dao.putGroup(BdGroupEntity(conversationId, now))
        return Choice.JUST_NOW
    }

    private fun titleOf(encrypted: ByteArray): String? = crypto.decryptOrNull(encrypted, Field.CONVERSATION_TITLE)

    private fun isChosenName(title: ByteArray, chosen: List<GroupTitleRow>): Boolean {
        crypto.ensureReady()
        return TextTools.sameTitle(titleOf(title), chosen) { titleOf(it.titleEncrypted).orEmpty() }.isNotEmpty()
    }

    /**
     * Memilih grup lewat namanya, sebelum ada notifikasinya. Grup itu langsung dibaca begitu pesan pertamanya masuk; bila sudah dikenal dari
     * notifikasi, grup itulah yang dipilih.
     */
    suspend fun addGroupByName(name: String, now: Long = System.currentTimeMillis()): Boolean = withContext(Dispatchers.IO) {
        val title = TextTools.cleanLabel(name)
        require(title.isNotBlank()) { "Tulis dulu nama grupnya." }
        crypto.ensureReady()
        val known = dao.groupTitles().filter { it.sourcePackage != MonitoredApps.SIMULATION }
        val same = TextTools.sameTitle(title, known) { titleOf(it.titleEncrypted).orEmpty() }
        val live = same.filter { MonitoredApps.isLive(it.sourcePackage) }
        for (g in live.ifEmpty { same.take(1) }) setGroupSelected(g.id, true, now)
        if (same.isEmpty()) {
            val source = Fingerprints.importConversation(title)
            val id = conversations.insert(
                ConversationEntity(
                    conversationKey = crypto.fingerprint(source), keySourceEncrypted = crypto.encrypt(source, Field.CONVERSATION_KEY_SOURCE),
                    titleEncrypted = crypto.encrypt(title, Field.CONVERSATION_TITLE), isGroup = true, sourcePackage = MonitoredApps.IMPORT,
                    origin = SourceType.IMPORT.name, createdAt = now, lastMessageAt = 0
                )
            )
            if (id > 0) dao.putGroup(BdGroupEntity(id, now))
        }
        live.isNotEmpty()
    }

    /** Menyambungkan grup yang sudah dipilih (lewat nama atau Ekspor chat) dengan percakapan notifikasinya, lalu menyaring 24 jam terakhirnya. */
    suspend fun linkChosenGroups(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val chosen = dao.chosenTitles()
        if (chosen.isEmpty()) return@withContext 0
        val found = dao.undecidedLiveGroups().filter { isChosenName(it.titleEncrypted, chosen) }
        for (g in found) setGroupSelected(g.id, true, now)
        found.size
    }

    // =====================================================================
    // Menyaring pesan baru
    // =====================================================================

    /** Dipanggil setelah notifikasi diarsipkan. Grup yang tidak dipilih langsung dilewati tanpa membaca isinya. */
    suspend fun onMessagesCaptured(conversationId: Long, messageIds: List<Long>, now: Long = System.currentTimeMillis(), announce: Boolean = true): Int =
        withContext(Dispatchers.IO) {
            if (messageIds.isEmpty()) return@withContext 0
            val choice = selectedOrAuto(conversationId, now)
            if (choice == Choice.NO) return@withContext 0
            crypto.ensureReady()
            val reports = ArrayList<Long>()
            val made = mutex.withLock {
                val prefs = prefs()
                val title = groupTitle(conversationId)
                var made = 0
                for (m in dao.messages(messageIds)) {
                    if (m.conversationId != conversationId) continue
                    val src = sourceOf(m) ?: continue
                    val item = processLocked(src, title, prefs, now, fromImport = false) ?: continue
                    made++
                    if (item.verdict == BdVerdict.LAPORAN.name && item.mergedInto == null) reports += item.id
                }
                // Baru dikenali sebagai grup pilihan: pesan yang lebih dulu masuk hari ini ikut disaring. Laporan yang datang bersamaan dengan pesan
                // pertama grup itu bisa sudah ikut di sini, dan tetap harus dikabarkan.
                if (choice == Choice.JUST_NOW) {
                    made += fillLocked(conversationId, now, prefs)
                    dao.itemsInRange(conversationId, now - JUST_NOW_MS, now + JUST_NOW_MS).filter { it.verdict == BdVerdict.LAPORAN.name && it.mergedInto == null && it.id !in reports }.mapTo(reports) { it.id }
                }
                made
            }
            if (announce && reports.isNotEmpty()) onNewReports(reports)
            made
        }

    /** Menyaring ulang pesan notifikasi grup terpilih sejak [from] yang belum pernah disaring. */
    suspend fun backfill(conversationId: Long, from: Long, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        if (!dao.isGroupSelected(conversationId)) return@withContext 0
        crypto.ensureReady()
        mutex.withLock { backfillLocked(conversationId, from, now, prefs()) }
    }

    /**
     * Isi awal grup yang baru dipilih: notifikasi 24 jam terakhir. Bila riwayat Ekspor chat-nya sudah diimpor sebelum grupnya
     * dipilih, pesan impor dan notifikasi 48 jam terakhir dipilah bersama, supaya laporannya tidak tertinggal.
     */
    private suspend fun fillLocked(conversationId: Long, now: Long, prefs: Prefs): Int {
        if (importedSince(conversationId, now - IMPORT_WINDOW_MS).isEmpty()) return backfillLocked(conversationId, now - BACKFILL_MS, now, prefs)
        val captured = backfillLocked(conversationId, now - IMPORT_WINDOW_MS - MATCH_TOLERANCE_MS, now, prefs)
        val imported = reconcileLocked(conversationId, now, prefs)
        return captured + imported.addedReports + imported.addedOther
    }

    private suspend fun backfillLocked(conversationId: Long, from: Long, now: Long, prefs: Prefs): Int {
        val title = groupTitle(conversationId)
        var made = 0
        for (m in dao.messagesSince(conversationId, from)) {
            if (m.sourceType != SourceType.NOTIFICATION.name) continue
            val src = sourceOf(m) ?: continue
            if (processLocked(src, title, prefs, now, fromImport = false) != null) made++
        }
        return made
    }

    /**
     * "Cek kelengkapan" (9.5): pesan hasil impor Ekspor chat (48 jam terakhir) dibandingkan dengan isi Kotak.
     * Pesan yang belum pernah tertangkap notifikasi ditambahkan dengan tanda "dari impor"; teks yang terpotong
     * di notifikasi dilengkapi dari ekspor bila lebih panjang. Null bila grupnya tidak dipilih.
     */
    suspend fun reconcileImport(conversationId: Long, now: Long = System.currentTimeMillis(), windowMs: Long = IMPORT_WINDOW_MS): BdReconcileResult? =
        withContext(Dispatchers.IO) {
            if (selectedOrAuto(conversationId, now) == Choice.NO) return@withContext null
            crypto.ensureReady()
            mutex.withLock { reconcileLocked(conversationId, now, prefs(), windowMs) }
        }

    /** Pesan impor grup ini sejak [from], dari impor mana pun: berkas yang diimpor ulang tidak menambah baris baru di arsip. */
    private suspend fun importedSince(conversationId: Long, from: Long): List<ArchivedMessageEntity> =
        dao.messagesSince(conversationId, from).filter { it.importedChatId != null }

    private suspend fun reconcileLocked(conversationId: Long, now: Long, prefs: Prefs, windowMs: Long = IMPORT_WINDOW_MS): BdReconcileResult {
        val from = now - windowMs
        val pasted = senderKeyOf(WhatsAppCopyParser.UNKNOWN_SENDER)
        // Pastikan semua pesan notifikasi di rentang ini sudah disaring dulu.
        backfillLocked(conversationId, from - MATCH_TOLERANCE_MS, now, prefs)
        val title = groupTitle(conversationId)
        val existing = dao.itemsInRange(conversationId, from - 2 * MATCH_TOLERANCE_MS, now + MATCH_TOLERANCE_MS)
            .map { it to payloadOf(it) }
            .toMutableList()
        var checked = 0
        var already = 0
        var addedReports = 0
        var addedOther = 0
        var completed = 0
        for (m in importedSince(conversationId, from)) {
            val src = sourceOf(m) ?: continue
            checked++
            if (dao.itemForMessage(m.id) != null) {
                already++
                continue
            }
            val key = BdFilter.matchKey(src.text)
            val senderKey = senderKeyOf(src.sender)
            val match = existing.firstOrNull { (item, payload) ->
                // Satu pesan yang ditempel tanpa nama dan jam: dicocokkan dari isinya saja.
                (senderKey == pasted && key.isNotEmpty() && BdFilter.matchKey(payload.text) == key && m.originalTimestamp - item.messageTime in 0..DAY_MS) ||
                    item.senderKey == senderKey && kotlin.math.abs(item.messageTime - m.originalTimestamp) <= MATCH_TOLERANCE_MS &&
                    (sameOrPrefix(BdFilter.matchKey(payload.text), key) ||
                        // Ekspor "tanpa media" membuang keterangan foto: cocokkan dengan media dari notifikasi.
                        (key.isEmpty() && src.isMedia && payload.isMedia))
            }
            if (match != null) {
                already++
                val (item, payload) = match
                val oldKey = BdFilter.matchKey(payload.text)
                if (key.length > oldKey.length && !src.text.isNullOrBlank()) {
                    completeFromImport(item, payload, src, prefs, now)
                    completed++
                }
                continue
            }
            val made = processLocked(src, title, prefs, now, fromImport = true) ?: continue
            existing += made to payloadOf(made)
            when {
                made.mergedInto != null -> already++
                made.verdict == BdVerdict.OBROLAN.name -> addedOther++
                else -> addedReports++
            }
        }
        // Laporan BD yang baru masuk dari ekspor bisa jadi yang dibalas pesan sesudahnya.
        if (addedReports + completed > 0) relinkLocked(conversationId, from, now)
        return BdReconcileResult(checked, already, addedReports, addedOther, completed, (windowMs / 3_600_000L).toInt())
    }

    private fun sameOrPrefix(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return a == b
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return short.length >= 20 && long.startsWith(short)
    }

    private suspend fun completeFromImport(item: BdItemEntity, payload: BdPayload, src: Source, prefs: Prefs, now: Long) {
        val judged = judgeReply(item.conversationId, item.id, src.text, item.messageTime, src.isMedia, item.senderKey, payload.sender, prefs)
        noteUnits(src, judged, payload.group, item.messageTime, item.rootMessageId ?: src.entity.id, prefs)
        val flags = (judged.result.flags + "teks lengkap dari impor (notifikasi terpotong)" +
            listOfNotNull("teks dilengkapi sesudah disalin — salin lagi".takeIf { item.copiedAt != null })).distinct()
        val updated = payload.updatedBy(judged, suggestFor(judged, item.conversationId, item.senderKey, item.messageTime))
            .copy(text = src.text.orEmpty(), flags = flags, textFromImport = true, previousText = payload.text)
        updateItem(
            item.updatedBy(judged).copy(
                payloadEncrypted = encryptPayload(updated), textHash = textHashOf(src.text), copiedAt = null, updatedAt = now
            )
        )
    }

    private class Prefs(val words: List<String>, val prefixes: List<String>, val lessons: BdLessonBook, val skill: BdSkill?, val knowledge: BdKnowledge?, val places: BdPlaces? = null)

    private suspend fun prefs(): Prefs {
        val s: AppSettings = settings.current()
        val prefixes = s.bdUnitPrefixes()
        val known = knowledge()
        val book = unitBook ?: return Prefs(s.bdProblemWords(), prefixes, lessonBook(prefixes), skills.current().skill, known)
        // HM dan posisi terbaru dari grup ikut dipakai untuk memastikan unit yang hanya ditulis nomornya.
        return Prefs(s.bdProblemWords(), prefixes, lessonBook(prefixes), skills.current().skill, book.improve(known), book.places(known))
    }

    @Volatile
    private var lessonCache: Pair<List<String>, BdLessonBook>? = null

    private suspend fun lessonBook(prefixes: List<String>): BdLessonBook {
        lessonCache?.let { (forPrefixes, book) -> if (forPrefixes == prefixes) return book }
        val book = BdLessonBook(
            dao.lessons().mapNotNull { e ->
                crypto.decryptOrNull(e.textEncrypted, Field.BD_LESSON)?.let { BdLesson(e.id, e.isReport, it, e.createdAt, prefixes, BdIntent.fromName(e.intent)) }
            }
        )
        lessonCache = prefixes to book
        return book
    }

    private class Source(val entity: ArchivedMessageEntity, val sender: String, val text: String?, val isMedia: Boolean)

    private fun sourceOf(m: ArchivedMessageEntity): Source? {
        val type = MessageType.fromName(m.messageType)
        if (type.isUnreadable || type == MessageType.DELETED_PLACEHOLDER || type == MessageType.SYSTEM) return null
        val sender = crypto.decryptOrNull(m.senderNameEncrypted, Field.SENDER_NAME) ?: return null
        val body = crypto.decryptOrNull(m.messageBodyEncrypted, Field.MESSAGE_BODY)
        if (m.messageBodyEncrypted != null && body == null) return null
        val raw = BdFilter.stripMediaPlaceholder(body)
        val text = if (type.isMedia || type == MessageType.MEDIA_OMITTED) BdFilter.mediaCaption(raw) else raw
        return Source(m, sender, text, type.isMedia)
    }

    private fun classify(text: String?, sentAt: Long, isMedia: Boolean, prefs: Prefs, senderKey: String? = null): BdResult = BdFilter.classify(
        BdInput(
            text, sentAt, zone, isMedia = isMedia, extraProblemWords = prefs.words, extraUnitPrefixes = prefs.prefixes, sender = senderKey?.let(::senderTag), lessons = prefs.lessons, skill = prefs.skill,
            knowledge = prefs.knowledge
        )
    )

    /** Tanda pendek pengirim di tulisan unit yang diingat ([BdUnitSense.SENDER]); namanya tidak bisa dibaca dari sini. */
    private fun senderTag(senderKey: String): String = senderKey.lowercase().filter(Char::isLetterOrDigit).take(8)

    /** Hasil penyaring (aturan + AI) sesudah aturan hasil belajar yang disetujui pengguna diterapkan. */
    private class Judged(
        val result: BdResult, val verdict: BdVerdict, val reasons: List<String>, val rule: Int,
        /** Laporan yang dibalas pesan ini, dan kemungkinan lainnya. */
        val reply: BdReplyLink? = null, val options: List<BdReplyLink> = emptyList()
    )

    /** Menilai satu pesan; alasan aturan pengguna selalu ditulis. */
    private suspend fun judge(text: String?, sentAt: Long, isMedia: Boolean, senderKey: String, sender: String, prefs: Prefs): Judged {
        val result = classify(text, sentAt, isMedia, prefs, senderKey)
        val shapeHash = shapeHashOf(BdFilter.shape(text, prefs.prefixes))
        val rule = dao.activeRule(senderKey, shapeHash) ?: return Judged(result, result.verdict, result.reasons, result.rule)
        val ignored = rule.action == BdItem.USER_BUKAN
        val why = if (ignored) "aturan Anda: pesan seperti ini dari $sender diabaikan" else "aturan Anda: pesan seperti ini dari $sender selalu laporan"
        return Judged(result, if (ignored) BdVerdict.OBROLAN else BdVerdict.LAPORAN, listOf(why) + result.reasons.map { "penyaring: $it" }, 0)
    }

    /**
     * [judge], ditambah laporan yang dibalas bila pesannya kabar status tanpa kode unit ("Ready per jam sekarang"). [itemId] = laporan pesan ini
     * sendiri bila sudah tersimpan.
     */
    private suspend fun judgeReply(conversationId: Long, itemId: Long?, text: String?, sentAt: Long, isMedia: Boolean, senderKey: String, sender: String, prefs: Prefs): Judged {
        val judged = judge(text, sentAt, isMedia, senderKey, sender, prefs)
        // Aturan pengguna "abaikan" selalu menang.
        if (judged.rule == 0 && judged.verdict == BdVerdict.OBROLAN) return judged
        openNews(judged, conversationId, itemId, sentAt, senderKey)?.let { return it }
        val news = BdReply.newsOf(text, judged.result, sentAt, zone, prefs.prefixes) ?: return judged
        val out = BdReply.outcome(judged.result, news, BdReply.find(news, sender, sentAt, reportsBefore(conversationId, sentAt, senderKey, itemId)), ::clock) ?: return judged
        if (judged.rule == 0) return Judged(out.result, judged.verdict, judged.reasons + out.result.reasons.take(1), 0, out.link, out.options)
        return Judged(out.result, out.result.verdict, out.result.reasons, out.result.rule, out.link, out.options)
    }

    /** "DT 901 lanjut produksi", "DT 901 sudah tiba": laporan bila unitnya memang sedang BD atau menuju workshop, dan info biasa bila tidak. */
    private suspend fun openNews(judged: Judged, conversationId: Long, itemId: Long?, sentAt: Long, senderKey: String): Judged? {
        val r = judged.result
        if (judged.verdict == BdVerdict.LAPORAN && !(r.move == BdMove.BACK && r.status == BdStatus.RUNNING) || r.lessonUsed || r.taught != null) return null
        if (r.move?.needsOpen != true && !(judged.verdict == BdVerdict.CEK && r.status == BdStatus.CONTINUE)) return null
        val unit = r.units.map { it.code }.distinct().singleOrNull() ?: return null
        val out = BdReply.afterOpen(r, judged.verdict, BdReply.openCase(unit, sentAt, reportsBefore(conversationId, sentAt, senderKey, itemId)), ::clock) ?: return null
        return Judged(out, out.verdict, out.reasons, out.rule)
    }

    /** Semua laporan sebelum [at], untuk mencari yang dibalas. Isinya baru dibaca bila laporannya masih terbuka. */
    private suspend fun reportsBefore(conversationId: Long, at: Long, senderKey: String, except: Long?): List<BdReply.Report> {
        val from = at - BdReply.WINDOW_MS
        // Laporan yang sama di grup ini bisa digabung ke laporan grup lain.
        val alsoHere = dao.mergedInto(conversationId, from, at).toSet()
        val reading = reading()
        return dao.reportsBetween(from, at).filter { it.id != except }.mapNotNull { e ->
            val p = payloadOf(e)
            if (p.decryptFailed) return@mapNotNull null
            val shape = shapeOf(e, p)
            // Kabar lain yang unitnya sendiri belum terjawab tidak bisa menjadi petunjuk.
            if (shape.shown.isEmpty() && p.rule == BdReply.RULE) return@mapNotNull null
            BdReply.Report(
                e.id, shape.shown.map { it.code to it.status }.ifEmpty { listOf(null to shape.status) }, e.messageTime, p.sender, same = e.senderKey == senderKey, here = e.conversationId == conversationId || e.id in alsoHere,
                check = e.userVerdict == null && e.verdict == BdVerdict.CEK.name
            ) {
                val sheets = sheetsOf(e, p, shape, shiftDateOf(e), reading)
                fun all(vararg parts: BdPart) = sheets.flatMap { sh -> parts.mapNotNull { sh.value(it) } }.distinct()
                BdReply.Content(
                    all(BdPart.PROBLEM, BdPart.TINDAKAN, BdPart.TUNGGU, BdPart.TEMUAN).joinToString("\n").ifBlank { p.text.take(300) },
                    all(BdPart.OPERATOR, BdPart.PENGAWAS, BdPart.MEKANIK)
                )
            }
        }
    }

    private class Suggestion(val unit: String, val at: Long?, val from: String)

    /**
     * Laporan tanpa kode unit yang bisa dibaca alat: kode ditawarkan, tidak pernah diisi otomatis. Sumbernya berurutan:
     * tulisannya sendiri ("DT.901"), nomor yang sama di grup ini 7 hari terakhir ("920 ban bocor" → DT-920 bila hanya ada
     * satu unit bernomor itu), daftar unit yang dimasukkan pengguna, lalu unit terakhir dari pengirim yang sama (12 jam).
     */
    private suspend fun suggestFor(judged: Judged, conversationId: Long, senderKey: String, t: Long): Suggestion? {
        val result = judged.result
        if (judged.verdict == BdVerdict.OBROLAN || result.units.isNotEmpty() || judged.reply != null) return null
        // Kabar yang belum pasti ("Ready pak") tetapi laporan yang dibalas jelas: unitnya ditawarkan.
        judged.options.firstOrNull()?.takeIf { result.unitAsk == null }?.let { l -> return l.unit?.let { Suggestion(it, l.at, BdItem.SUGGEST_REPLY) } }
        // Hanya nomornya yang ditulis: riwayat grup ini lebih kuat daripada urutan di daftar unit.
        result.looseUnit?.takeIf { result.numberOnly == null }?.let { return Suggestion(it, null, BdItem.SUGGEST_TEXT) }
        result.numberOnly?.let { number ->
            val hits = dao.itemsInRange(conversationId, t - NUMBER_WINDOW_MS, t)
                .flatMap { item -> payloadOf(item).units.filter { it.code.substringAfterLast('-') == number }.map { it.code to item.messageTime } }
            if (hits.map { it.first }.distinct().size == 1) return Suggestion(hits.first().first, hits.maxOf { it.second }, BdItem.SUGGEST_NUMBER)
            // Belum pernah disebut di grup ini: daftar unit, bila hanya ada satu yang bernomor itu.
            return if (hits.isEmpty()) number.toIntOrNull()?.let { knowledge()?.unitsNumbered(it)?.singleOrNull() }?.let { Suggestion(it, null, BdItem.SUGGEST_LIST) } else null
        }
        for (cand in dao.senderItems(conversationId, senderKey, t - SUGGEST_WINDOW_MS, t, -1)) {
            val unit = payloadOf(cand).units.firstOrNull() ?: continue
            return Suggestion(unit.code, cand.messageTime, BdItem.SUGGEST_HISTORY)
        }
        return null
    }

    /** Hasil penilaian baru di atas isi lama (teks, pengirim, dan catatannya dipertahankan). */
    private fun BdPayload.updatedBy(judged: Judged, suggestion: Suggestion?): BdPayload {
        val r = judged.result
        return copy(
            units = r.units, start = r.start, finish = r.finish, reasons = judged.reasons, flags = r.flags, rule = judged.rule,
            writtenDate = r.writtenDate?.toString(), detailFollows = r.detailFollows, titleUnit = r.titleUnit, titleKind = r.titleKind,
            intent = r.intent?.name, confidence = r.confidence,
            suggestedUnit = suggestion?.unit, suggestedAt = suggestion?.at, suggestedFrom = suggestion?.from, unitAsk = r.unitAsk,
            reply = judged.reply, replyOptions = judged.options
        )
    }

    /**
     * Laporan berteks sama untuk digabung (9.5). Kalimat pendek tanpa kode unit ("Ready per jam sekarang") ditulis banyak orang untuk unit yang
     * berbeda, jadi hanya digabung bila pengirimnya sama dan laporan yang dibalas juga sama.
     */
    private suspend fun twinOf(text: String?, at: Long, senderKey: String, judged: Judged, except: Long = -1): Long? {
        val key = BdFilter.matchKey(text)
        if (key.isEmpty()) return null
        val window = BdMerge.windowFor(key)
        val unit = judged.reply?.unit
        return dao.sameTextItems(textHashOf(text), at - window, at + window).firstOrNull { e ->
            if (e.id == except) return@firstOrNull false
            if (judged.result.units.isNotEmpty()) return@firstOrNull true
            val other = payloadOf(e).let { it.chosenUnit ?: it.reply?.unit }
            (key.length >= BdMerge.LONG_TEXT_KEY || e.senderKey == senderKey) && (unit == null || other == null || unit == other)
        }?.id
    }

    private fun BdItemEntity.updatedBy(judged: Judged): BdItemEntity {
        val r = judged.result
        return copy(
            verdict = judged.verdict.name, status = r.status.name, job = r.job.name, shiftDate = r.shiftDate.toString(), shift = r.shift.name
        )
    }

    /** Menyaring satu pesan; null bila sudah pernah disaring atau hanya memperbarui laporan lama (pesan diedit). */
    private suspend fun processLocked(src: Source, groupTitle: String, prefs: Prefs, now: Long, fromImport: Boolean): BdItemEntity? {
        val m = src.entity
        if (dao.itemForMessage(m.id) != null) return null
        val conversationId = m.conversationId
        val t = m.originalTimestamp

        // Versi suntingan: perbarui laporan dari pesan pertamanya.
        val rootId = m.revisionOfId
        if (rootId != null) {
            val existing = dao.itemForMessage(rootId)
            if (existing != null) {
                applyEdit(existing, src, prefs, now)
                return null
            }
        }

        val senderKey = senderKeyOf(src.sender)
        val decided = judgeReply(conversationId, null, src.text, t, src.isMedia, senderKey, src.sender, prefs)
        val result = decided.result
        noteUnits(src, decided, groupTitle, t, rootId ?: m.id, prefs)
        val key = BdFilter.matchKey(src.text)
        val notes = ArrayList<String>()
        val flags = ArrayList(result.flags)
        if (fromImport) flags += "dari impor (tidak tertangkap notifikasi)"

        var mergedInto: Long? = null
        var absorbed: List<BdItemEntity> = emptyList()
        if (decided.verdict != BdVerdict.OBROLAN && key.isNotEmpty()) {
            mergedInto = twinOf(src.text, t, senderKey, decided)
            if (mergedInto == null && result.detailFollows) {
                mergedInto = dao.senderItems(conversationId, senderKey, t, t + BdMerge.FOLLOW_UP_WINDOW_MS, -1)
                    .firstOrNull { cand -> payloadOf(cand).let { !it.detailFollows && it.titleUnit == result.titleUnit && it.titleKind == result.titleKind } }
                    ?.id
            }
            if (mergedInto == null && !result.detailFollows && result.titleUnit != null) {
                absorbed = dao.senderItems(conversationId, senderKey, t - BdMerge.FOLLOW_UP_WINDOW_MS, t, -1).filter { cand ->
                    cand.copiedAt == null && payloadOf(cand).let { it.detailFollows && it.titleUnit == result.titleUnit && it.titleKind == result.titleKind }
                }
                for (photo in absorbed) {
                    notes += "foto berjudul sama (${clock(photo.messageTime)}) digabung — yang disalin hanya teks lengkap ini"
                }
            }
        }

        val suggestion = suggestFor(decided, conversationId, senderKey, t)

        val payload = BdPayload(
            text = src.text.orEmpty(),
            sender = src.sender,
            group = groupTitle,
            units = result.units,
            start = result.start,
            finish = result.finish,
            reasons = decided.reasons,
            flags = flags.distinct(),
            notes = notes,
            rule = decided.rule,
            writtenDate = result.writtenDate?.toString(),
            detailFollows = result.detailFollows,
            titleUnit = result.titleUnit,
            titleKind = result.titleKind,
            isMedia = src.isMedia,
            suggestedUnit = suggestion?.unit,
            suggestedAt = suggestion?.at,
            suggestedFrom = suggestion?.from,
            fromImport = fromImport,
            intent = result.intent?.name,
            confidence = result.confidence,
            unitAsk = result.unitAsk,
            reply = decided.reply,
            replyOptions = decided.options
        )
        val entity = BdItemEntity(
            conversationId = conversationId,
            messageId = m.id,
            rootMessageId = m.revisionOfId ?: m.id,
            senderKey = senderKey,
            messageTime = t,
            shiftDate = result.shiftDate.toString(),
            shift = result.shift.name,
            verdict = decided.verdict.name,
            userVerdict = null,
            status = result.status.name,
            job = result.job.name,
            payloadEncrypted = encryptPayload(payload),
            textHash = textHashOf(src.text),
            source = if (fromImport) SourceType.IMPORT.name else SourceType.NOTIFICATION.name,
            edited = m.revisionOfId != null || m.isEdited,
            mergedInto = mergedInto,
            createdAt = now,
            updatedAt = now
        )
        val id = dao.insertItem(entity)
        for (photo in absorbed) dao.setMergedInto(photo.id, id, now)
        return entity.copy(id = id)
    }

    // =====================================================================
    // Posisi dan HM unit
    // =====================================================================

    /** Posisi dan HM yang disebut di pesan ini dicatat, laporan atau bukan. Yang bukan laporan tetap tidak masuk ke Cek laporan. */
    private suspend fun noteUnits(src: Source, judged: Judged, group: String, at: Long, rootId: Long, prefs: Prefs) {
        val store = unitBook ?: return
        val conversation = conversations.getById(src.entity.conversationId) ?: return
        if (conversation.sourcePackage == MonitoredApps.SIMULATION) return
        val text = src.text.orEmpty()
        val r = judged.result
        val book = store.current()
        val sheets = if (judged.verdict == BdVerdict.OBROLAN) emptyList() else BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift, prefs.skill, prefs.prefixes)
        val notes = if (text.none(Char::isDigit)) emptyList() else BdUnitNotes.read(text, prefs.prefixes, prefs.knowledge, prefs.places, sheets, book::lastHm)
        // Pesan biasa tidak menyentuh catatannya; suntingan yang tidak lagi menyebut unit menghapus catatan lamanya.
        if (notes.isNotEmpty() || src.entity.revisionOfId != null) store.record(notes, at, src.sender, group, conversation.id, rootId)
    }

    /**
     * Mengisi catatan posisi dan HM dari arsip pesan: 30 hari terakhir saat pertama kali, sesudah itu hanya yang belum sempat tercatat sebelum
     * aplikasinya dihentikan Android.
     */
    suspend fun fillUnitBook(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val store = unitBook ?: return@withContext 0
        crypto.ensureReady()
        val until = store.current().until
        val from = if (until == 0L) now - NOTES_MS else until - MATCH_TOLERANCE_MS
        val prefs = prefs()
        val n = dao.chosenTitles().filter { it.sourcePackage != MonitoredApps.SIMULATION }.sumOf { noteOld(it.id, from, prefs) }
        if (until == 0L || n > 0) store.flush()
        n
    }

    private suspend fun noteOld(conversationId: Long, from: Long, prefs: Prefs): Int = withContext(Dispatchers.Default) {
        val store = unitBook ?: return@withContext 0
        val title = groupTitle(conversationId)
        // Yang sudah tercatat dibaca lebih teliti saat pesannya masuk, jadi tidak diganti.
        val known = store.current().messages
        var n = 0
        for (m in dao.messagesSince(conversationId, from)) {
            if ((m.revisionOfId ?: m.id) in known) continue
            val src = sourceOf(m) ?: continue
            val text = src.text ?: continue
            if (text.none(Char::isDigit)) continue
            val notes = BdUnitNotes.read(text, prefs.prefixes, prefs.knowledge, prefs.places, lastHm = store.current()::lastHm)
            if (notes.isEmpty()) continue
            store.record(notes, m.originalTimestamp, src.sender, title, conversationId, m.revisionOfId ?: m.id)
            n++
            yield()
        }
        n
    }

    /** Pesan diedit (9.5): laporan memakai versi terbaru, ditandai "diedit"; versi lama tetap terlihat. */
    private suspend fun applyEdit(existing: BdItemEntity, src: Source, prefs: Prefs, now: Long) {
        val old = payloadOf(existing)
        val newText = src.text.orEmpty()
        if (BdFilter.matchKey(newText) == BdFilter.matchKey(old.text)) {
            updateItem(existing.copy(messageId = src.entity.id, edited = true, updatedAt = now))
            return
        }
        val judged = judgeReply(existing.conversationId, existing.id, newText, existing.messageTime, src.isMedia, existing.senderKey, old.sender, prefs)
        noteUnits(src, judged, old.group, existing.messageTime, existing.rootMessageId ?: src.entity.id, prefs)
        val flags = (judged.result.flags + listOfNotNull(
            "dari impor (tidak tertangkap notifikasi)".takeIf { old.fromImport },
            "diedit sesudah disalin — salin lagi versi baru".takeIf { existing.copiedAt != null }
        )).distinct()
        val updated = old.updatedBy(judged, suggestFor(judged, existing.conversationId, existing.senderKey, existing.messageTime))
            .copy(text = newText, flags = flags, previousText = old.text, isMedia = src.isMedia)
        // Laporan yang tadinya dihapus pengguna, lalu isinya diperbaiki pengirim, dinilai lagi dari awal.
        val keepVerdict = existing.userVerdict.takeUnless { it == BdItem.USER_HAPUS || it == BdItem.USER_BUKAN }
        updateItem(
            existing.updatedBy(judged).copy(
                messageId = src.entity.id, userVerdict = keepVerdict,
                payloadEncrypted = encryptPayload(updated), textHash = textHashOf(newText),
                edited = true, copiedAt = null, updatedAt = now
            )
        )
        relinkLocked(existing, now)
    }

    /** Menyaring ulang laporan yang belum diputuskan & belum disalin (setelah kata/awalan/aturan berubah). */
    suspend fun reclassifyRecent(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            resolveUnitsLocked(now)
            rejudgeLocked(now, RECLASSIFY_MS).size
        }
    }

    /** Laporan yang sudah dipastikan pengguna tetapi unitnya masih ditanyakan: unitnya dibaca lagi dengan yang baru dipelajari. */
    private suspend fun resolveUnitsLocked(now: Long) {
        val prefs = prefs()
        for (item in dao.confirmedUncopied(now - CHAT_KEEP_MS)) {
            val old = payloadOf(item)
            // Balasan tanpa tulisan unit tidak punya ejaan yang bisa dibaca ulang.
            if (old.decryptFailed || old.unitAsk == null || old.chosenUnit != null || old.unitAsk.typed.isBlank()) continue
            val r = classify(old.text, item.messageTime, old.isMedia, prefs, item.senderKey)
            if (r.units != old.units || r.unitAsk != old.unitAsk) updateItem(item.copy(payloadEncrypted = encryptPayload(old.copy(units = r.units, unitAsk = r.unitAsk, reasons = r.reasons)), updatedAt = now))
        }
    }

    /**
     * Sesudah aplikasi diperbarui dengan AI yang lebih baru, laporan 3 hari terakhir yang belum diputuskan dan belum
     * disalin dinilai ulang sekali. Yang berubah tetap terlihat (di Laporan BD atau di Disaring) beserta alasannya.
     */
    suspend fun upgradeEngine(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        if (settings.current().bdEngineVersion >= BdBrain.VERSION) return@withContext 0
        crypto.ensureReady()
        val changed = mutex.withLock {
            resolveUnitsLocked(now)
            rejudgeLocked(now, CHAT_KEEP_MS).size
        }
        settings.setBdEngineVersion(BdBrain.VERSION)
        changed
    }

    private class Rejudged(val id: Long, before: String, after: String) {
        /** Pindah antara Laporan, Perlu cek, dan Disaring; selain itu hanya unit atau statusnya yang terbaca lain. */
        val moved = before != after
    }

    /** Bila [like] diisi (setelah satu koreksi), hanya pesan yang mirip atau yang ada di [ids] yang dinilai ulang, supaya cepat. */
    private suspend fun rejudgeLocked(now: Long, window: Long, like: BdLesson? = null, ids: Set<Long> = emptySet(), only: Set<Long>? = null): List<Rejudged> {
        val prefs = prefs()
        val likeBag = like?.let { BdLikeness.bag(BdFeatures.prepare(it.text, prefs.prefixes)) }
        val changed = ArrayList<Rejudged>()
        for (item in dao.reclassifiable(now - window)) {
            if (only != null && item.id !in only) continue
            val old = payloadOf(item)
            if (old.decryptFailed) continue
            if (likeBag != null && item.id !in ids &&
                BdLikeness.similarity(BdLikeness.bag(BdFeatures.prepare(old.text, prefs.prefixes)), likeBag) < BdLikeness.SIMILAR
            ) continue
            val judged = judgeReply(item.conversationId, item.id, old.text, item.messageTime, old.isMedia, item.senderKey, old.sender, prefs)
            val keep = old.flags.filter { it.startsWith("dari impor") || it.startsWith("teks lengkap") }
            val updated = old.updatedBy(judged, suggestFor(judged, item.conversationId, item.senderKey, item.messageTime))
                .let { it.copy(flags = (it.flags + keep).distinct()) }
            val r = judged.result
            if (updated == old && judged.verdict.name == item.verdict && r.status.name == item.status && r.job.name == item.job) continue
            // Pesan yang tadinya disaring lalu masuk sebagai laporan: gabungkan dengan laporan berteks sama bila sudah ada.
            val twin = if (item.verdict != BdVerdict.OBROLAN.name || judged.verdict == BdVerdict.OBROLAN) null
            else twinOf(old.text, item.messageTime, item.senderKey, judged, except = item.id)
            updateItem(item.updatedBy(judged).copy(payloadEncrypted = encryptPayload(updated), mergedInto = twin ?: item.mergedInto, updatedAt = now))
            // Pindah tempat, atau unit dan statusnya terbaca lain: keduanya disebutkan ke pengguna.
            if (judged.verdict.name != item.verdict || judged.verdict != BdVerdict.OBROLAN && (r.units.map { it.code to it.status } != old.units.map { it.code to it.status } || r.status.name != item.status)) changed += Rejudged(item.id, item.verdict, judged.verdict.name)
        }
        return changed
    }

    /**
     * Unit, isi, atau keputusan laporan [report] berubah: balasan sesudahnya dicari lagi pasangannya. Yang sudah diputuskan pengguna atau sudah
     * disalin tidak disentuh.
     */
    private suspend fun relinkLocked(report: BdItemEntity, now: Long): List<Rejudged> =
        (listOf(report.conversationId) + dao.childConversations(report.id)).distinct().flatMap { relinkLocked(it, report.messageTime, now) }

    private suspend fun relinkLocked(conversationId: Long, from: Long, now: Long): List<Rejudged> {
        val replies = dao.reclassifiable(from).filter { it.conversationId == conversationId && it.messageTime <= from + BdReply.WINDOW_MS }.filter { e ->
            val p = payloadOf(e)
            !p.decryptFailed && p.units.isEmpty() && (p.replyOptions.isNotEmpty() || p.rule == BdReply.RULE || BdFilter.hasStatusWord(p.text))
        }
        return if (replies.isEmpty()) emptyList() else rejudgeLocked(now, now - from, only = replies.map { it.id }.toSet())
    }

    /** "Coba baca": hasil penyaring beserta lembar laporannya, dengan kemampuan asisten yang sedang dipakai; tidak disimpan. */
    suspend fun tryRead(text: String, now: Long = System.currentTimeMillis()): Pair<BdResult, List<BdSheet>> = withContext(Dispatchers.Default) { reader(now)(text) }

    /** Pembaca untuk menilai beberapa teks tanpa menyimpannya; aturan, AI, dan pelajarannya disiapkan sekali. */
    suspend fun reader(now: Long = System.currentTimeMillis()): (String) -> Pair<BdResult, List<BdSheet>> {
        crypto.ensureReady()
        val prefs = prefs()
        val how = reading()
        return { text ->
            val r = classify(text, now, isMedia = false, prefs = prefs)
            r to if (r.verdict == BdVerdict.OBROLAN) emptyList() else BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift, how.skill.skill, how.prefixes)
        }
    }

    /** "Coba AI": menilai satu teks dengan aturan, AI, dan pelajaran yang sama seperti pesan sungguhan; tidak disimpan. */
    suspend fun tryText(text: String, now: Long = System.currentTimeMillis()): BdResult = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        classify(text, now, isMedia = false, prefs = prefs())
    }

    // =====================================================================
    // Keputusan pengguna & aturan hasil belajar (9.9)
    // =====================================================================

    /**
     * "Ini laporan" (LAPORAN), "Bukan laporan" (BUKAN), "Laporannya salah" (HAPUS), atau null (kembalikan ke hasil penyaring).
     * LAPORAN dan BUKAN menjadi pelajaran bagi AI, dan pesan serupa yang belum diputuskan langsung dinilai ulang.
     * Setelah 3 koreksi serupa dari pengirim yang sama, aturan per pengirim DITAWARKAN (tidak langsung berlaku).
     * Hasil: jumlah pesan serupa yang ikut berubah.
     */
    suspend fun setUserVerdict(itemId: Long, verdict: String?, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        require(verdict == null || verdict in USER_VERDICTS)
        crypto.ensureReady()
        mutex.withLock { setVerdictLocked(itemId, verdict, now).size }.also { onCorrected() }
    }

    /**
     * Jawaban "Latihan": laporan atau bukan, dan jenisnya bila dipilih. Berbeda dengan koreksi biasa, jawaban yang membenarkan
     * dugaan asisten pun disimpan sebagai pelajaran, karena pertanyaannya memang tentang pesan yang meragukan.
     */
    suspend fun answer(itemId: Long, report: Boolean, kind: BdIntent? = null, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val item = dao.item(itemId) ?: return@withLock 0
            val payload = payloadOf(item)
            if (payload.decryptFailed) return@withLock 0
            val changed = setVerdictLocked(itemId, if (report) BdItem.USER_LAPORAN else BdItem.USER_BUKAN, now)
            putLesson(payload.text, report, kind.takeIf { report && payload.units.size <= 1 }, now)
            if (report && kind != null) setKindLocked(itemId, null, kind, now)
            changed.size
        }.also { onCorrected() }
    }

    /** Membatalkan jawaban "Latihan" terakhir: keputusan, jenis, dan pelajarannya dikembalikan. */
    suspend fun undoAnswer(itemId: Long, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            setVerdictLocked(itemId, null, now)
            val item = dao.item(itemId) ?: return@withLock
            val payload = payloadOf(item)
            if (payload.decryptFailed) return@withLock
            dao.deleteLessonByText(textHashOf(payload.text))
            lessonCache = null
            if (payload.kinds.isNotEmpty() || payload.unitSkipped) updateItem(item.copy(payloadEncrypted = encryptPayload(payload.copy(kinds = emptyMap(), unitSkipped = false)), updatedAt = now))
        }
    }

    /**
     * Belajar dari contoh pesan yang ditulis pengguna di obrolan, walaupun pesannya tidak ada di HP. Pesan berteks sama ikut diputuskan,
     * dan pesan serupa yang belum diputuskan langsung dinilai ulang.
     */
    suspend fun teach(text: String, report: Boolean, now: Long = System.currentTimeMillis()): BdTaught = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val hash = textHashOf(text)
            val before = dao.lessonOf(hash)
            val same = dao.itemsByText(hash).filter { it.copiedAt == null }
            val moved = HashSet<Long>()
            for (item in same) {
                if (isReport(item) != report) moved += item.id
                moved += setVerdictLocked(item.id, if (report) BdItem.USER_LAPORAN else BdItem.USER_BUKAN, now)
            }
            putLesson(text, report, null, now)
            moved += rejudgeLocked(now, RECLASSIFY_MS, like = BdLesson(0, report, text.take(LESSON_CHARS), now)).filter { it.moved }.map { it.id }
            BdTaught(text, dao.items(moved.toList()).count { isReport(it) == report }, same.associate { it.id to it.userVerdict }, before)
        }.also { onCorrected() }
    }

    /** Membatalkan [teach]: pelajaran, keputusan, dan pesan serupa kembali seperti sebelumnya. */
    suspend fun undo(taught: BdTaught, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            for ((id, verdict) in taught.verdicts) setVerdictLocked(id, verdict, now)
            dao.deleteLessonByText(textHashOf(taught.text))
            taught.before?.let { dao.putLesson(it.copy(id = 0)) }
            lessonCache = null
            rejudgeLocked(now, RECLASSIFY_MS, like = BdLesson(0, false, taught.text.take(LESSON_CHARS), now), ids = taught.verdicts.keys)
        }
    }

    /** Pesan berteks ini di grup itu dipastikan laporan oleh pengguna, jadi masuk Laporan apa pun penilaian penyaringnya. */
    suspend fun confirmReport(conversationId: Long, text: String, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            for (item in dao.itemsByText(textHashOf(text))) if (item.conversationId == conversationId && !(item.verdict == BdVerdict.LAPORAN.name && item.userVerdict == null)) setVerdictLocked(item.id, BdItem.USER_LAPORAN, now)
        }
    }

    private fun isReport(item: BdItemEntity): Boolean = when (item.userVerdict) {
        BdItem.USER_LAPORAN -> true
        BdItem.USER_BUKAN, BdItem.USER_HAPUS -> false
        else -> item.verdict == BdVerdict.LAPORAN.name
    }

    /**
     * Mengganti jenis/status satu unit di laporan ini ("sebenarnya RFU"). Teks aslinya tidak berubah. Laporan yang praktis sama dan belum diputuskan
     * langsung mengikutinya, juga yang masuk berikutnya. Hasil: jumlah laporan lain yang ikut berubah.
     */
    suspend fun setKind(itemId: Long, unit: String?, kind: BdIntent, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        require(kind.isReport)
        crypto.ensureReady()
        val changed = mutex.withLock {
            val item = dao.item(itemId) ?: return@withLock 0
            val payload = payloadOf(item)
            if (payload.decryptFailed) return@withLock 0
            setKindLocked(itemId, unit, kind, now)
            if (payload.units.size > 1) {
                relinkLocked(item, now)
                return@withLock 0
            }
            putLesson(payload.text, true, kind, now)
            val similar = rejudgeLocked(now, RECLASSIFY_MS, like = BdLesson(0, true, payload.text.take(LESSON_CHARS), now)).map { it.id }.filter { it != itemId }
            relinkLocked(item, now)
            similar.distinct().size
        }
        onCorrected()
        changed
    }

    /** Keadaan satu laporan sebelum jenis atau isiannya diganti, untuk dibatalkan. */
    class BdBefore internal constructor(internal val itemId: Long, internal val payload: BdPayload, internal val lesson: BdLessonEntity?, internal val fields: List<BdFieldLessonEntity>) {
        /** Pesannya berisi beberapa unit, jadi yang diubah hanya unit yang disebut. */
        val several: Boolean get() = payload.units.size > 1
    }

    suspend fun before(itemId: Long): BdBefore? = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        val payload = payloadOf(dao.item(itemId) ?: return@withContext null)
        if (payload.decryptFailed) return@withContext null
        val hash = textHashOf(payload.text)
        BdBefore(itemId, payload, dao.lessonOf(hash), assistant.fieldLessons().filter { it.textHash == hash })
    }

    /** Membatalkan [setKind] dan [editField]: isi laporannya, pelajarannya, dan laporan serupa yang ikut berubah. */
    suspend fun undo(before: BdBefore, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val item = dao.item(before.itemId) ?: return@withLock
            val payload = payloadOf(item)
            val hash = textHashOf(before.payload.text)
            val kindChanged = payload.kinds != before.payload.kinds
            updateItem(item.copy(payloadEncrypted = encryptPayload(payload.copy(kinds = before.payload.kinds, edits = before.payload.edits)), updatedAt = now))
            for (f in assistant.fieldLessons()) if (f.textHash == hash && before.fields.none { it.part == f.part }) assistant.deleteFieldLesson(f.id)
            for (f in before.fields) assistant.putFieldLesson(f.copy(id = 0))
            if (kindChanged) {
                dao.deleteLessonByText(hash)
                before.lesson?.let { dao.putLesson(it.copy(id = 0)) }
                lessonCache = null
                rejudgeLocked(now, RECLASSIFY_MS, like = BdLesson(0, true, before.payload.text.take(LESSON_CHARS), now))
                dao.item(before.itemId)?.let { relinkLocked(it, now) }
            }
        }
        onCorrected()
    }

    private suspend fun setKindLocked(itemId: Long, unit: String?, kind: BdIntent, now: Long) {
        val item = dao.item(itemId) ?: return
        val payload = payloadOf(item)
        updateItem(item.copy(payloadEncrypted = encryptPayload(payload.copy(kinds = payload.kinds + (unit.orEmpty() to kind.name))), updatedAt = now))
    }

    private suspend fun putLesson(text: String, report: Boolean, intent: BdIntent?, now: Long) {
        if (BdFilter.matchKey(text).isEmpty()) return
        val short = text.take(LESSON_CHARS)
        dao.putLesson(BdLessonEntity(textHash = textHashOf(text), isReport = report, textEncrypted = crypto.encrypt(short, Field.BD_LESSON), createdAt = now, intent = intent?.name))
        dao.trimLessons(MAX_LESSONS)
        lessonCache = null
    }

    /**
     * Membetulkan satu isian. Nilainya langsung dipakai di laporan ini; bila nilainya kutipan dari pesannya, asisten juga
     * belajar mengenali isian serupa. [value] null = kembali ke bacaan asisten. Hasil: true bila bisa dipelajari.
     */
    suspend fun editField(itemId: Long, unit: String?, part: BdPart, value: String?, now: Long = System.currentTimeMillis()): Boolean = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val item = dao.item(itemId) ?: return@withLock false
            val payload = payloadOf(item)
            if (payload.decryptFailed) return@withLock false
            val key = unit.orEmpty()
            val clean = value?.trim()?.take(300)
            val own = payload.edits[key].orEmpty().toMutableMap()
            if (clean == null) own.remove(part.name) else own[part.name] = clean
            updateItem(item.copy(payloadEncrypted = encryptPayload(payload.copy(edits = payload.edits + (key to own))), updatedAt = now))
            val hash = textHashOf(payload.text)
            val teachable = clean != null && BdLearner.canTeach(payload.text, part, clean)
            if (teachable) {
                assistant.putFieldLesson(
                    BdFieldLessonEntity(
                        textHash = hash, part = part.name, valueEncrypted = crypto.encrypt(clean!!, Field.BD_LESSON),
                        textEncrypted = crypto.encrypt(payload.text.take(LESSON_CHARS), Field.BD_LESSON), createdAt = now
                    )
                )
            } else assistant.deleteFieldLesson(hash, part.name)
            teachable
        }.also { if (it) onCorrected() }
    }

    /** Isi laporan yang belum selesai, seperti dibaca sekarang; dibandingkan sebelum dan sesudah belajar untuk mengetahui yang ikut berubah. */
    suspend fun readings(now: Long = System.currentTimeMillis()): Map<Long, List<Any?>> = loadBox(now).filter { !it.closed }.associate { i -> i.id to i.sheets.flatMap { s -> listOf(s.unit?.code, s.status, s.job) + s.entries.map { it.part to it.value } } }

    /** Hasil: id pesan lain yang ikut berubah. */
    private suspend fun setVerdictLocked(itemId: Long, verdict: String?, now: Long): List<Long> {
        val item = dao.item(itemId) ?: return emptyList()
        if (item.userVerdict == verdict) return emptyList()
        val payload = payloadOf(item)
        dao.setUserVerdict(itemId, verdict, now)
        if (payload.decryptFailed) return emptyList()
        return (learnFrom(item, payload, verdict, now) + relinkLocked(item, now)).filter { it.moved }.map { it.id }.filter { it != itemId }.distinct()
    }

    private suspend fun learnFrom(item: BdItemEntity, payload: BdPayload, verdict: String?, now: Long): List<Rejudged> {
        // Koreksi lama ditarik dulu, supaya hitungan dan pelajarannya tidak tertinggal.
        val undone = isCorrection(item.verdict, item.userVerdict)
        if (undone) countCorrection(item, payload, item.userVerdict!!, -1, now)
        val corrected = isCorrection(item.verdict, verdict)
        if (corrected) countCorrection(item, payload, verdict!!, +1, now)
        if (!undone && !corrected) return emptyList()

        val hash = textHashOf(payload.text)
        val lesson = BdLesson(0, verdict == BdItem.USER_LAPORAN, payload.text.take(LESSON_CHARS), now)
        if (corrected) {
            dao.putLesson(BdLessonEntity(textHash = hash, isReport = lesson.isReport, textEncrypted = crypto.encrypt(lesson.text, Field.BD_LESSON), createdAt = now))
            dao.trimLessons(MAX_LESSONS)
        } else {
            dao.deleteLessonByText(hash)
        }
        lessonCache = null
        return rejudgeLocked(now, RECLASSIFY_MS, like = lesson)
    }

    private fun isCorrection(engine: String, user: String?): Boolean =
        (user == BdItem.USER_LAPORAN && engine != BdVerdict.LAPORAN.name) || (user == BdItem.USER_BUKAN && engine != BdVerdict.OBROLAN.name)

    /** Hitungan untuk tawaran aturan per pengirim (9.9). */
    private suspend fun countCorrection(item: BdItemEntity, payload: BdPayload, action: String, delta: Int, now: Long) {
        val shape = BdFilter.shape(payload.text, prefs().prefixes)
        if (shape.isBlank()) return
        val shapeHash = shapeHashOf(shape)
        val existing = dao.rule(item.senderKey, shapeHash, action)
        if (existing == null) {
            if (delta <= 0) return
            dao.insertRule(
                BdRuleEntity(
                    senderKey = item.senderKey, shapeHash = shapeHash, action = action, state = RULE_COUNTING, corrections = 1,
                    senderEncrypted = crypto.encrypt(payload.sender, Field.BD_RULE),
                    shapeEncrypted = crypto.encrypt(shape, Field.BD_RULE),
                    exampleEncrypted = crypto.encrypt(payload.text.take(300), Field.BD_RULE),
                    createdAt = now, updatedAt = now
                )
            )
            return
        }
        val count = (existing.corrections + delta).coerceAtLeast(0)
        val state = when {
            existing.state == RULE_COUNTING && count >= RULE_THRESHOLD -> RULE_SUGGESTED
            existing.state == RULE_SUGGESTED && count < RULE_THRESHOLD -> RULE_COUNTING
            else -> existing.state
        }
        dao.updateRule(
            existing.copy(
                corrections = count, state = state,
                exampleEncrypted = if (delta > 0) crypto.encrypt(payload.text.take(300), Field.BD_RULE) else existing.exampleEncrypted, updatedAt = now
            )
        )
    }

    /** Menghapus laporan dari Laporan BD ([wrongReport] = laporannya salah; selain itu "bukan laporan" dan AI belajar). */
    suspend fun delete(itemIds: Collection<Long>, wrongReport: Boolean, now: Long = System.currentTimeMillis()): BdUndo = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val previous = LinkedHashMap<Long, String?>()
            for (id in itemIds) dao.item(id)?.let { previous[id] = it.userVerdict }
            val hidden = HashSet<Long>()
            for (id in previous.keys) hidden += setVerdictLocked(id, if (wrongReport) BdItem.USER_HAPUS else BdItem.USER_BUKAN, now)
            BdUndo(previous, (hidden - previous.keys).size)
        }.also { if (!wrongReport) onCorrected() }
    }

    /** "Urungkan": keputusan sebelumnya dan pelajaran AI dikembalikan. */
    suspend fun undo(undo: BdUndo, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            for ((id, verdict) in undo.previous) setVerdictLocked(id, verdict, now)
            // Saat menghapus beberapa pesan serupa, yang belakangan sudah ikut disaring lebih dulu; nilai ulang semuanya.
            rejudgeLocked(now, RECLASSIFY_MS, like = BdLesson(0, false, "", now), ids = undo.previous.keys)
        }
    }

    // ------------------------------------------------------------------ pelajaran AI

    fun observeLessons(): Flow<List<BdLessonView>> = dao.observeLessons().map { rows ->
        crypto.ensureReady()
        rows.map { BdLessonView(it.id, it.isReport, crypto.decryptOrNull(it.textEncrypted, Field.BD_LESSON) ?: ArchiveRepository.UNREADABLE, it.createdAt) }
    }.flowOn(Dispatchers.Default)

    /** Melupakan satu pelajaran, atau semuanya bila [id] null; pesan yang belum diputuskan dinilai ulang. */
    suspend fun forgetLesson(id: Long?, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            if (id == null) dao.deleteAllLessons() else dao.deleteLesson(id)
            lessonCache = null
            rejudgeLocked(now, RECLASSIFY_MS).size
        }
    }

    suspend fun acceptRule(ruleId: Long, now: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) { dao.setRuleState(ruleId, RULE_ACTIVE, now) }
        reclassifyRecent(now)
    }

    suspend fun dismissRule(ruleId: Long, now: Long = System.currentTimeMillis()): Unit =
        withContext(Dispatchers.IO) { dao.setRuleState(ruleId, RULE_DISMISSED, now) }

    suspend fun deleteRule(ruleId: Long, now: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) { dao.deleteRule(ruleId) }
        reclassifyRecent(now)
    }

    fun observeRules(): Flow<List<BdRuleView>> = dao.observeRules().map { rows ->
        crypto.ensureReady()
        rows.map { it.toView() }
    }.flowOn(Dispatchers.Default)

    private fun BdRuleEntity.toView() = BdRuleView(
        id = id,
        sender = crypto.decryptOrNull(senderEncrypted, Field.BD_RULE) ?: ArchiveRepository.UNREADABLE,
        shape = crypto.decryptOrNull(shapeEncrypted, Field.BD_RULE).orEmpty(),
        example = crypto.decryptOrNull(exampleEncrypted, Field.BD_RULE).orEmpty(),
        action = action,
        state = state,
        corrections = corrections
    )

    suspend fun setKeepRevoked(itemId: Long, keep: Boolean, now: Long = System.currentTimeMillis()): Unit =
        withContext(Dispatchers.IO) { dao.setKeepRevoked(itemId, keep, now) }

    /** Memakai unit saran dan sekaligus menandai sebagai laporan. */
    suspend fun chooseSuggestedUnit(itemId: Long, now: Long = System.currentTimeMillis()): UnitChoice? {
        val unit = withContext(Dispatchers.IO) {
            crypto.ensureReady()
            dao.item(itemId)?.let { payloadOf(it).suggestedUnit }
        }
        return unit?.let { chooseUnit(itemId, it, now) }
    }

    /**
     * Kode unit yang dipilih atau diketik pengguna: untuk pesan yang unitnya tidak tertulis, belum pasti, atau salah dibaca. Pesan aslinya tidak
     * berubah; yang berubah hanya laporannya dan teks salinannya. Tulisannya langsung diingat ([BdUnitSense.lesson]), jadi pesan lain dengan
     * tulisan yang sama, yang sudah maupun yang akan masuk, ikut terbaca. [of] = unit yang diganti, bila pesannya berisi beberapa unit. Null bila
     * yang diketik bukan kode unit.
     */
    suspend fun chooseUnit(itemId: Long, typed: String, now: Long = System.currentTimeMillis(), of: String? = null): UnitChoice? = withContext(Dispatchers.IO) {
        val prefixes = settings.current().bdUnitPrefixes()
        // Yang diketik di sini selalu berarti seperti tertulis: tulisan yang dulu diganti tidak ikut dipakai.
        val code = BdFilter.unitCodeOf(typed, prefixes.filter { '=' !in it })
            ?: typed.trim().lowercase().let { t -> BdUnitSense.find(t, prefixes, knowledge(), label = t).firstOrNull { it.sure }?.code } ?: return@withContext null
        crypto.ensureReady()
        val item = mutex.withLock {
            val item = dao.item(itemId) ?: return@withContext null
            val payload = payloadOf(item)
            if (payload.decryptFailed) return@withContext null
            val next = if (payload.units.size <= 1) payload.copy(chosenUnit = code, unitSkipped = false) else payload.renaming(of ?: return@withContext null, code) ?: return@withContext null
            updateItem(item.copy(payloadEncrypted = encryptPayload(next), updatedAt = now))
            item
        }
        val before = payloadOf(item)
        val target = if (before.units.size <= 1) before.units.singleOrNull() else before.units.firstOrNull { (before.renamed[it.code] ?: it.code) == of }
        // Nomor lanjutan ("DT 901, 905") meminjam jenis unit di depannya, jadi tulisannya sendiri tidak berarti apa-apa.
        val guess = before.unitAsk?.takeIf { before.units.size <= 1 } ?: target?.raw?.takeIf { before.units.size <= 1 || it.any(Char::isLetter) }?.let { raw ->
            val at = before.text.indexOf(raw, ignoreCase = true)
            BdUnitSense.guessOf(raw)?.let { g -> if (at < 0) g else g.copy(written = before.text.substring(at, at + raw.length)) }
        }
        val listed = knowledge()?.units?.isNotEmpty() == true
        val lesson = guess?.let { BdUnitSense.lesson(it, code, realUnits(item, before.text), senderTag(item.senderKey).takeIf { !listed }) }
        // Unitnya ternyata memang seperti yang tertulis: yang dulu diingat untuk tulisan itu dilupakan.
        val wrong = if (lesson?.asWritten == true) BdUnitSense.mistaken(prefixes, guess.typed, code) else emptyList()
        val entries = (lesson?.entry?.let { BdUnitSense.learned(prefixes, it) } ?: (prefixes - wrong.toSet())).takeIf { it != prefixes }
        val said = if (wrong.isEmpty()) lesson?.said else "\"${guess!!.written.trim()}\" tidak lagi dibaca ${wrong.first().substringAfter('=').trim().uppercase()}"
        val shown = if (entries == null) emptyMap() else unitsShown(now)
        if (entries != null) settings.setBdExtraUnitPrefixes(entries.joinToString(", "))
        setUserVerdict(itemId, BdItem.USER_LAPORAN, now)
        if (entries != null) reclassifyRecent(now)
        mutex.withLock { dao.item(itemId)?.let { relinkLocked(it, now) } }
        val similar = if (entries == null) 0 else unitsShown(now).count { (id, units) -> id != itemId && shown[id].let { it != null && it != units } }
        onCorrected()
        UnitChoice(code, entries?.firstOrNull { it !in prefixes }, itemId, before.chosenUnit, item.userVerdict, prefixes.joinToString(", "), said, similar, of.takeIf { before.units.size > 1 }, entries != null)
    }

    private suspend fun unitsShown(now: Long): Map<Long, List<String>> = loadBox(now).associate { i -> i.id to i.effectiveUnits.map { it.code } }

    /**
     * Kode unit yang memang ada, jadi tulisannya tidak boleh selalu diganti: yang di daftar unit, dan yang dilaporkan orang lain. Laporan pengirim
     * yang sama tidak dihitung, karena salah tulisnya biasanya berulang.
     */
    private suspend fun realUnits(item: BdItemEntity, text: String): Set<String> {
        val out = HashSet<String>()
        val known = knowledge()?.units?.values.orEmpty()
        known.mapTo(out) { BdUnitSense.shortCode(it.code) }
        // Ada daftarnya: yang di luar daftar kemungkinan besar memang salah tulis.
        if (known.isNotEmpty()) return out
        val key = BdFilter.matchKey(text)
        for (other in loadHistory()) if (other.effective == BdVerdict.LAPORAN && senderKeyOf(other.sender) != item.senderKey && BdFilter.matchKey(other.text) != key) other.effectiveUnits.mapTo(out) { it.code }
        return out
    }

    /** Membatalkan [chooseUnit], termasuk tulisan yang diingat karenanya. */
    suspend fun undo(choice: UnitChoice, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val item = dao.item(choice.itemId) ?: return@withLock
            val payload = payloadOf(item)
            val back = if (choice.from == null) payload.copy(chosenUnit = choice.previousUnit) else payload.renaming(choice.code, choice.from) ?: return@withLock
            updateItem(item.copy(payloadEncrypted = encryptPayload(back), updatedAt = now))
        }
        setUserVerdict(choice.itemId, choice.previousVerdict, now)
        if (choice.reread) {
            settings.setBdExtraUnitPrefixes(choice.previousWords)
            reclassifyRecent(now)
        }
        mutex.withLock { dao.item(choice.itemId)?.let { relinkLocked(it, now) } }
    }

    /** Melupakan satu ejaan jenis unit yang diajarkan ("exka=ex"). */
    suspend fun forgetSpelling(entry: String, now: Long = System.currentTimeMillis()): Int {
        settings.setBdExtraUnitPrefixes((settings.current().bdUnitPrefixes() - entry).joinToString(", "))
        return reclassifyRecent(now)
    }

    /** Hasil mengajarkan satu ejaan: isian sebelumnya untuk dibatalkan, ejaan yang diingat, dan jumlah laporan yang unitnya jadi terbaca. */
    class Spelled(val before: String, val entry: String, val reread: Int)

    /** Ejaan jenis unit yang diajarkan tanpa laporan tertentu: "exka=ex". */
    suspend fun learnSpelling(entry: String, now: Long = System.currentTimeMillis()): Spelled {
        val s = settings.current()
        val old = s.bdUnitPrefixes()
        val entries = BdUnitSense.learned(old, entry)
        val waiting = loadBox(now).count { it.unitOpen }
        settings.setBdExtraUnitPrefixes(entries.joinToString(", "))
        reclassifyRecent(now)
        return Spelled(s.bdExtraUnitPrefixes, entries.first { it.substringBefore('=') == entry.substringBefore('=') }, (waiting - loadBox(now).count { it.unitOpen }).coerceAtLeast(0))
    }

    suspend fun restoreSpellings(before: String, now: Long = System.currentTimeMillis()) {
        settings.setBdExtraUnitPrefixes(before)
        reclassifyRecent(now)
    }

    /** Laporannya dipakai tanpa kode unit; pertanyaannya tidak diulang. */
    suspend fun skipUnit(itemId: Long, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        mutex.withLock {
            val item = dao.item(itemId) ?: return@withLock
            updateItem(item.copy(payloadEncrypted = encryptPayload(payloadOf(item).copy(unitSkipped = true)), updatedAt = now))
        }
    }

    /** Memisahkan pesan yang digabung ke laporan ini (bila ternyata kejadian berbeda). */
    suspend fun unmerge(itemId: Long, now: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) { mutex.withLock { dao.unmergeChildren(itemId, now) } }

    // =====================================================================
    // Salin
    // =====================================================================

    /** Teks salinan untuk [ids] (atau semua yang siap bila null), urut waktu kirim (7.1 & 9.7). */
    suspend fun buildCopy(ids: Collection<Long>? = null, now: Long = System.currentTimeMillis()): BdCopyBatch = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        val items = loadBox(now).filter { item ->
            if (ids == null) item.toCopy else item.id in ids && item.readyToCopy
        }.sortedBy { it.sentAt }
        val text = BdCopy.join(items.map { BdCopy.Block(it.sentAt, it.sender, it.copyPreview.text) }, zone)
        BdCopyBatch(text, items.map { it.id }, items.size, items.count { it.copyPreview.adjustments.isNotEmpty() })
    }

    suspend fun markCopied(ids: List<Long>, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) dao.setCopied(ids, now, now)
    }

    suspend fun unmarkCopied(ids: List<Long>, now: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) dao.setCopied(ids, null, now)
    }

    // =====================================================================
    // Tampilan
    // =====================================================================

    fun observeBox(now: Long = System.currentTimeMillis()): Flow<BdBox> = combine(
        dao.observeBox(now - BOX_COPIED_WINDOW_MS),
        dao.observeMerged(now - MERGED_WINDOW_MS),
        dao.observeRules(),
        dao.observeGroupCount(),
        combine(skills.changes, deliveries) { _, _ -> }
    ) { rows, merged, rules, groups, _ ->
        crypto.ensureReady()
        val items = toItems(shown(rows, System.currentTimeMillis()), merged, reading())
        buildBox(items, rules.filter { it.state == RULE_SUGGESTED }.map { it.toView() }, groups, System.currentTimeMillis())
    }.flowOn(Dispatchers.Default)

    fun observeFiltered(now: Long = System.currentTimeMillis()): Flow<List<BdItem>> = combine(
        dao.observeFiltered(now - CHAT_KEEP_MS, FILTERED_LIMIT),
        dao.observeMerged(now - MERGED_WINDOW_MS)
    ) { rows, merged ->
        crypto.ensureReady()
        toItems(rows, merged, null)
    }.flowOn(Dispatchers.Default)

    /** Satu laporan (atau pesan yang disaring) untuk lembar laporannya; null bila sudah dibersihkan. */
    fun observeItem(id: Long, now: Long = System.currentTimeMillis()): Flow<BdItem?> = combine(
        dao.observeItem(id), dao.observeMerged(now - MERGED_WINDOW_MS), combine(skills.changes, deliveries) { _, _ -> }
    ) { row, merged, _ ->
        crypto.ensureReady()
        row?.let { toItems(listOf(it), merged, reading()).first() }
    }.flowOn(Dispatchers.Default)

    /** Isi Kotak saat ini (untuk salin & pengingat). */
    suspend fun loadBox(now: Long = System.currentTimeMillis()): List<BdItem> = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        toItems(shown(dao.box(now - BOX_COPIED_WINDOW_MS), now), dao.merged(now - MERGED_WINDOW_MS), reading())
    }

    /** Yang sudah sampai di alat Base Control tidak menumpuk di daftar: sesudah dua hari hanya ada di riwayat, seperti yang sudah disalin. */
    private fun shown(rows: List<BdItemRow>, now: Long): List<BdItemRow> {
        val sent = deliveries.value
        if (sent.isEmpty()) return rows
        return rows.filterNot { r -> r.item.messageTime < now - BOX_COPIED_WINDOW_MS && sent[r.item.id]?.let { it.delivered && it.messageAt == r.item.messageTime } == true }
    }

    /** Semua laporan yang masih tersimpan, termasuk yang sudah lama disalin (untuk cerita unit, rekap, dan tanya jawab). */
    suspend fun loadHistory(): List<BdItem> = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        toItems(dao.box(0), emptyList(), reading())
    }

    /** Pesan yang disaring dalam tiga hari terakhir, yang terbaru dulu. */
    suspend fun loadFiltered(now: Long = System.currentTimeMillis()): List<BdItem> = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        toItems(dao.filtered(now - CHAT_KEEP_MS, FILTERED_LIMIT), emptyList(), null)
    }

    /** Berubah setiap kali isi laporan berubah; sama berarti bacaan yang lama masih berlaku. */
    suspend fun stamp(): ReportsStamp = withContext(Dispatchers.IO) { assistant.reportsStamp() }

    /** Berdenyut setiap kali laporan, grup yang dipilih, atau pesan aslinya berubah (dibetulkan, dihapus, ditarik pengirimnya). */
    fun changes(): Flow<Unit> = db.invalidationTracker.createFlow("bd_items", "bd_groups", "archived_messages").map { }

    // =====================================================================
    // Kirim ke alat Base Control
    // =====================================================================

    /** Bacaan terakhir tiap laporan untuk dikirim, beserta isi barisnya saat itu; dibaca ulang hanya bila barisnya berubah. */
    private val sendCache = ConcurrentHashMap<Long, Pair<List<Any?>, SendItem?>>()

    /**
     * Laporan untuk dikirim: semua laporan sejak [from], ditambah nasib laporan [followed] yang sudah pernah dikirim (dibetulkan, dihapus, ditarik).
     * Hanya laporan dari grup yang dipilih; obrolan dan pesan simulasi tidak pernah keluar dari sini.
     */
    suspend fun sendItems(from: Long, followed: List<Long>): List<SendItem> = withContext(Dispatchers.Default) {
        crypto.ensureReady()
        val fresh = dao.sendable(from, MonitoredApps.SIMULATION)
        val seen = fresh.mapTo(HashSet()) { it.item.id }
        val rows = fresh + followed.filter { it !in seen }.chunked(500).flatMap { dao.rows(it) }
        if (sendCache.size > 5_000) sendCache.clear()
        rows.mapNotNull { row ->
            val version = listOf(row.item.copy(payloadEncrypted = NO_BYTES), row.item.payloadEncrypted.contentHashCode(), row.messageDeletedStatus, row.rootDeletedStatus, row.groupTitleEncrypted?.contentHashCode())
            sendCache[row.item.id]?.takeIf { it.first == version }?.let { return@mapNotNull it.second }
            sendItem(row).also { sendCache[row.item.id] = version to it }
        }
    }

    private fun sendItem(row: BdItemRow): SendItem? {
        val item = toItem(row, emptyList(), null)
        val text = item.copyPreview.text.trim('\n', ' ')
        if (item.decryptFailed || text.isBlank()) return null
        return SendItem(
            itemId = item.id, messageAt = item.sentAt, group = item.group, sender = BdCopy.cleanName(item.sender), text = text, original = item.text.trim('\n', ' ').take(InboxProtocol.MAX_TEXT),
            status = item.status, units = item.effectiveUnits.map { it.code }.distinct(), reasons = item.reasons,
            state = when {
                row.item.mergedInto != null -> SendItem.State.MERGED
                item.effective == BdVerdict.OBROLAN || item.revokedUnconfirmed -> SendItem.State.DROPPED
                item.effective == BdVerdict.CEK || item.asksUnit -> SendItem.State.CHECK
                else -> SendItem.State.READY
            },
            copied = item.copiedAt != null
        )
    }

    /** Yang dibutuhkan untuk membaca lembar laporan: kemampuan terbaru dan awalan unit tambahan. */
    private class Reading(val skill: SkillStore.Loaded, val prefixes: List<String>)

    private suspend fun reading() = Reading(skills.current(), settings.current().bdUnitPrefixes())

    suspend fun reminderCounts(now: Long = System.currentTimeMillis()): BdReminderCounts {
        val items = loadBox(now)
        return BdReminderCounts(
            pending = items.count { it.toCopy },
            check = items.count { it.needsCheck },
            openUnits = openUnits(items, now).size
        )
    }

    private fun toItems(rows: List<BdItemRow>, merged: List<BdMergedRow>, reading: Reading?): List<BdItem> {
        val children = merged.groupBy { it.mergedInto }
        return rows.map { row -> toItem(row, children[row.item.id].orEmpty(), reading) }
    }

    /** Jenis yang dipilih pengguna → status dan pekerjaan unitnya. */
    private fun applyKind(kind: String?, status: BdStatus, job: BdJob): Pair<BdStatus, BdJob> = BdIntent.fromName(kind)?.applyTo(status, job) ?: (status to job)

    /** Status, jenis, dan unit satu laporan sesudah pilihan pengguna dan laporan yang dibalas diterapkan. */
    private class Shape(
        val status: BdStatus, val job: BdJob,
        /** Unit yang tertulis di pesannya. */
        val units: List<BdUnit>,
        /** Unit laporannya, termasuk yang dipilih pengguna atau diambil dari laporan yang dibalas. */
        val shown: List<BdUnit>
    )

    private fun shapeOf(e: BdItemEntity, p: BdPayload): Shape {
        val (status, job) = applyKind(p.kinds[""] ?: p.units.singleOrNull()?.let { p.kinds[it.code] }, BdStatus.fromName(e.status) ?: BdStatus.BELUM_TERTULIS, BdJob.fromName(e.job))
        val named = if (p.renamed.isEmpty()) p.units else p.units.map { u -> p.renamed[u.code]?.let { u.copy(code = it) } ?: u }
        val units = (if (p.kinds.isEmpty()) named else named.map { u -> applyKind(p.kinds[u.code] ?: p.kinds[""], u.status, u.job).let { (s, j) -> u.copy(status = s, job = j) } })
            // Unit yang salah dibaca lalu diganti pengguna.
            .let { list -> if (p.chosenUnit != null && list.size == 1) list.map { it.copy(code = p.chosenUnit) } else list }
        return Shape(status, job, units, units.ifEmpty { (p.chosenUnit ?: p.reply?.unit)?.let { listOf(BdUnit(it, it, status, p.start, p.finish, job)) }.orEmpty() })
    }

    private fun shiftDateOf(e: BdItemEntity): LocalDate = runCatching { LocalDate.parse(e.shiftDate) }.getOrElse { Instant.ofEpochMilli(e.messageTime).atZone(zone).toLocalDate() }

    private fun sheetsOf(e: BdItemEntity, p: BdPayload, shape: Shape, shiftDate: LocalDate, reading: Reading): List<BdSheet> {
        sheetCache[e.id]?.let { (updated, skill, sheets) -> if (updated == e.updatedAt && skill == reading.skill.id) return sheets }
        fun editsFor(code: String?) = (p.edits[""].orEmpty() + (code?.let { p.edits[it] }).orEmpty()).mapNotNull { (k, v) -> BdPart.fromName(k)?.let { it to v } }.toMap()
        val sheets = BdReader.read(p.text, shape.shown, shape.job, shape.status, shiftDate, BdShift.fromName(e.shift), reading.skill.skill, reading.prefixes)
            .map { s -> if (p.edits.isEmpty()) s else BdReader.withEdits(s, editsFor(s.unit?.code)) }
        if (sheetCache.size > 20_000) sheetCache.clear()
        sheetCache[e.id] = Triple(e.updatedAt, reading.skill.id, sheets)
        return sheets
    }

    private fun toItem(row: BdItemRow, children: List<BdMergedRow>, reading: Reading?): BdItem {
        val e = row.item
        val p = payloadOf(e)
        val shape = shapeOf(e, p)
        val shiftDate = shiftDateOf(e)
        // Pengguna memilih laporan lain: kutipannya ikut berganti; unit yang diketik sendiri tidak punya kutipan.
        val reply = if (p.chosenUnit == null) p.reply else p.replyOptions.firstOrNull { it.unit == p.chosenUnit } ?: p.reply?.takeIf { it.unit == p.chosenUnit || it.unit == null }
        val groupTitle = crypto.decryptOrNull(row.groupTitleEncrypted, Field.CONVERSATION_TITLE) ?: p.group
        val revoked = row.messageDeletedStatus == DeletedStatus.REVOKED_DETECTED.name ||
            row.rootDeletedStatus == DeletedStatus.REVOKED_DETECTED.name
        val possibly = !revoked && (row.messageDeletedStatus == DeletedStatus.POSSIBLY_REVOKED.name ||
            row.rootDeletedStatus == DeletedStatus.POSSIBLY_REVOKED.name)
        // Anak gabungan: teks sama (grup lain / dikirim ulang) atau foto berjudul (teks berbeda).
        // Salinan dari impor untuk pesan yang sama (selisih <= 2 menit) bukan "dikirim ulang".
        val sameText = children.filter { it.textHash == e.textHash }
            .filterNot { it.source == SourceType.IMPORT.name && kotlin.math.abs(it.messageTime - e.messageTime) <= MATCH_TOLERANCE_MS }
        val otherGroups = sameText.filter { it.conversationId != e.conversationId }
            .map { (crypto.decryptOrNull(it.groupTitleEncrypted, Field.CONVERSATION_TITLE) ?: ArchiveRepository.UNREADABLE) to it.messageTime }
        val resent = sameText.filter { it.conversationId == e.conversationId }.map { it.messageTime }
        val photos = children.count { it.textHash != e.textHash }
        val userVerdict = e.userVerdict
        val copy = if (p.decryptFailed) BdCopy.Adjusted("", emptyList())
        else (p.chosenUnit ?: p.reply?.unit?.takeIf { p.units.isEmpty() })?.takeIf { it != p.units.singleOrNull()?.code }.let { code ->
            BdCopy.adjust(
                p.text, code, typed = p.unitAsk?.typed ?: p.units.singleOrNull()?.raw,
                readings = if (code != null && p.units.size == 1) emptyList() else BdReader.readings(p.units).filter { (_, c) -> c !in p.renamed } + p.units.mapNotNull { u -> p.renamed[u.code]?.let { u.raw to it } },
                clock = clock(e.messageTime), source = if (p.chosenUnit == null) "dari laporan yang dibalas" else "pilihan Anda"
            )
        }
        return BdItem(
            id = e.id,
            conversationId = e.conversationId,
            messageId = e.messageId,
            group = groupTitle,
            sender = p.sender,
            text = p.text,
            sentAt = e.messageTime,
            shiftDate = shiftDate,
            shift = BdShift.fromName(e.shift),
            verdict = BdVerdict.entries.firstOrNull { it.name == e.verdict } ?: BdVerdict.CEK,
            userVerdict = userVerdict,
            status = shape.status,
            job = shape.job,
            units = shape.units,
            start = p.start,
            finish = p.finish,
            rule = p.rule,
            reasons = p.reasons,
            flags = p.flags,
            notes = p.notes,
            edited = e.edited,
            previousText = p.previousText,
            fromImport = p.fromImport,
            textFromImport = p.textFromImport,
            isMedia = p.isMedia,
            revoked = revoked,
            possiblyRevoked = possibly,
            keepRevoked = e.keepRevoked,
            copiedAt = e.copiedAt,
            alsoIn = otherGroups,
            resentTimes = resent,
            absorbedPhotos = photos,
            suggestedUnit = p.suggestedUnit,
            suggestedAt = p.suggestedAt,
            suggestedFrom = p.suggestedFrom,
            chosenUnit = p.chosenUnit,
            intent = BdIntent.fromName(p.intent),
            confidence = p.confidence,
            copyPreview = copy,
            decryptFailed = p.decryptFailed,
            sheets = if (reading == null || p.decryptFailed) emptyList() else sheetsOf(e, p, shape, shiftDate, reading),
            kindChanged = p.kinds.isNotEmpty(),
            unitAsk = p.unitAsk,
            unitSkipped = p.unitSkipped,
            reply = reply,
            replyOptions = p.replyOptions,
            // Nomor laporan bisa dipakai ulang sesudah arsip dipulihkan: jam pesannya harus sama.
            sent = deliveries.value[e.id]?.takeIf { it.messageAt == e.messageTime }
        )
    }

    private fun buildBox(items: List<BdItem>, suggestions: List<BdRuleView>, groups: Int, now: Long): BdBox {
        val byShift = items.groupBy { it.shiftDate to it.shift }
        val shiftGroups = byShift.entries
            .sortedByDescending { (k, _) -> k.first.toEpochDay() * 2 + if (k.second == BdShift.NIGHT) 1 else 0 }
            .map { (k, list) ->
                BdShiftGroup(
                    date = k.first,
                    shift = k.second,
                    check = list.filter { it.needsCheck },
                    pending = list.filter { !it.closed && it.readyToCopy },
                    copied = list.filter { it.closed }
                )
            }
            .filter { it.check.isNotEmpty() || it.pending.isNotEmpty() || it.copied.isNotEmpty() }
        val pending = items.filter { it.toCopy }
        return BdBox(
            groups = shiftGroups,
            pendingCount = pending.size,
            counts = BdCategory.entries.associateWith { c -> pending.count { c in it.categories } },
            checkCount = items.count { it.needsCheck },
            selectedGroups = groups,
            openUnits = openUnits(items, now),
            suggestions = suggestions,
            loaded = true
        )
    }

    /** Unit dengan laporan BD/CONTINUE tanpa RFU sesudahnya, dalam shift berjalan dan shift sebelumnya (9.6). */
    fun openUnits(items: List<BdItem>, now: Long): List<BdEpisode> = BdStory.openNow(items.flatMap { it.records() }, now, zone)

    // =====================================================================
    // Pembersihan
    // =====================================================================

    /**
     * Obrolan disimpan 3 hari (layar "Disaring"), laporan yang sudah disalin N hari (bawaan 14),
     * laporan yang tidak pernah disalin 30 hari (atau selama yang disalin, bila itu lebih lama). Baris gabungan ikut terhapus
     * bersama laporan utamanya.
     */
    suspend fun prune(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val copiedDays = settings.current().bdCopiedRetentionDays.coerceIn(1, 365)
        // Bila laporan yang sudah disalin disimpan lebih lama, yang belum disalin tidak lebih dulu hilang.
        val uncopiedMs = maxOf(UNCOPIED_KEEP_MS, copiedDays * DAY_MS)
        mutex.withLock {
            db.withTransaction {
                var n = dao.deleteChatChildrenBefore(now - CHAT_KEEP_MS)
                n += dao.deleteChatBefore(now - CHAT_KEEP_MS)
                n += dao.deleteCopiedChildrenBefore(now - copiedDays * DAY_MS)
                n += dao.deleteCopiedBefore(now - copiedDays * DAY_MS)
                n += dao.deleteOldChildrenBefore(now - uncopiedMs)
                n += dao.deleteOldBefore(now - uncopiedMs)
                unitBook?.trim(now - NOTES_KEEP_MS)
                n
            }
        }.also { if (payloadCache.size > 20_000) payloadCache.clear() }
    }

    // =====================================================================
    // Sandi & sidik jari
    // =====================================================================

    private fun senderKeyOf(sender: String): String = crypto.fingerprint("bd-sender|" + TextTools.normalizeKey(sender))

    private fun textHashOf(text: String?): String = textHash(crypto, text)

    /** Dipanggil sesudah cadangan dipulihkan: pelajaran di memori dibaca ulang dari database. */
    fun reloadLessons() {
        lessonCache = null
    }

    private fun shapeHashOf(shape: String): String = crypto.fingerprint("bd-shape|$shape")

    private fun clock(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).let { "%02d.%02d".format(it.hour, it.minute) }

    private suspend fun groupTitle(conversationId: Long): String =
        conversations.getById(conversationId)?.let { crypto.decryptOrNull(it.titleEncrypted, Field.CONVERSATION_TITLE) }
            ?: ArchiveRepository.UNREADABLE

    /** Semua perubahan isi laporan lewat sini agar salinan dekripsi di memori ikut diperbarui. */
    private suspend fun updateItem(entity: BdItemEntity) {
        payloadCache.remove(entity.id)
        dao.updateItem(entity)
    }

    private fun encryptPayload(payload: BdPayload): ByteArray = crypto.encrypt(BdPayloadCodec.encode(payload), Field.BD_PAYLOAD)

    private fun payloadOf(entity: BdItemEntity): BdPayload {
        payloadCache[entity.id]?.let { (stamp, p) -> if (stamp == entity.updatedAt) return p }
        val json = crypto.decryptOrNull(entity.payloadEncrypted, Field.BD_PAYLOAD)
        val payload = json?.let { runCatching { BdPayloadCodec.decode(it, BdJob.fromName(entity.job)) }.getOrNull() } ?: BdPayload.unreadable()
        if (entity.id != 0L && !payload.decryptFailed) payloadCache[entity.id] = entity.updatedAt to payload
        return payload
    }

    companion object {
        /** Pengenal "pesan yang sama" (huruf dan angkanya saja), dipakai juga saat memulihkan cadangan. */
        internal fun textHash(crypto: CryptoManager, text: String?): String = crypto.fingerprint("bd-text|" + BdFilter.matchKey(text))

        private val NO_BYTES = ByteArray(0)

        const val DAY_MS = 86_400_000L
        const val BACKFILL_MS = DAY_MS
        const val JUST_NOW_MS = 60_000L
        const val IMPORT_WINDOW_MS = 2 * DAY_MS
        const val MATCH_TOLERANCE_MS = 2 * 60_000L
        const val SUGGEST_WINDOW_MS = 12 * 60 * 60_000L
        const val NUMBER_WINDOW_MS = 7 * DAY_MS
        const val RECLASSIFY_MS = 2 * DAY_MS

        /** Sejauh ini posisi dan HM lama dibaca dari arsip saat catatannya baru dibuat atau grupnya baru dipilih. */
        const val NOTES_MS = 30 * DAY_MS
        const val NOTES_KEEP_MS = 60 * DAY_MS
        const val BOX_COPIED_WINDOW_MS = 2 * DAY_MS
        const val MERGED_WINDOW_MS = 32 * DAY_MS
        const val CHAT_KEEP_MS = 3 * DAY_MS
        const val UNCOPIED_KEEP_MS = 30 * DAY_MS
        const val FILTERED_LIMIT = 400
        const val MAX_LESSONS = 300
        const val LESSON_CHARS = 600
        private val USER_VERDICTS = setOf(BdItem.USER_LAPORAN, BdItem.USER_BUKAN, BdItem.USER_HAPUS)
        const val RULE_THRESHOLD = 3
        const val RULE_COUNTING = "COUNTING"
        const val RULE_SUGGESTED = "SUGGESTED"
        const val RULE_ACTIVE = "ACTIVE"
        const val RULE_DISMISSED = "DISMISSED"
    }
}

/** Isi terenkripsi satu laporan (JSON). */
data class BdPayload(
    val text: String,
    val sender: String,
    val group: String,
    val units: List<BdUnit>,
    val start: String?,
    val finish: String?,
    val reasons: List<String>,
    val flags: List<String>,
    val notes: List<String>,
    val rule: Int,
    val writtenDate: String?,
    val detailFollows: Boolean,
    val titleUnit: String?,
    val titleKind: String?,
    val isMedia: Boolean,
    val suggestedUnit: String? = null,
    val suggestedAt: Long? = null,
    val chosenUnit: String? = null,
    val fromImport: Boolean = false,
    val textFromImport: Boolean = false,
    val previousText: String? = null,
    val decryptFailed: Boolean = false,
    val suggestedFrom: String? = null,
    /** Nama BdIntent dan keyakinan AI. */
    val intent: String? = null,
    val confidence: Int? = null,
    /** Jenis pilihan pengguna: kode unit ("" = seluruh pesan) → nama BdIntent. */
    val kinds: Map<String, String> = emptyMap(),
    /** Isian yang dibetulkan pengguna: kode unit ("" = seluruh pesan) → nama BdPart → nilai. */
    val edits: Map<String, Map<String, String>> = emptyMap(),
    val unitAsk: BdUnitGuess? = null,
    val unitSkipped: Boolean = false,
    /** Laporan yang dibalas pesan ini, dan kemungkinan lainnya. */
    val reply: BdReplyLink? = null,
    val replyOptions: List<BdReplyLink> = emptyList(),
    /** Pesan berisi beberapa unit: kode menurut tulisannya → kode yang dipilih pengguna. */
    val renamed: Map<String, String> = emptyMap()
) {
    /** Unit yang tampil sebagai [from] diganti menjadi [to]; null bila tidak ada, atau [to] sudah dipakai unit lain di pesan ini. */
    internal fun renaming(from: String, to: String): BdPayload? {
        val unit = units.firstOrNull { (renamed[it.code] ?: it.code) == from } ?: return null
        if (units.any { it !== unit && (renamed[it.code] ?: it.code) == to }) return null
        // Isian dan jenis yang sudah dibetulkan ikut pindah ke kode barunya.
        fun <T> Map<String, T>.moved() = mapKeys { (k, _) -> if (k == from) to else k }
        return copy(renamed = if (to == unit.code) renamed - unit.code else renamed + (unit.code to to), edits = edits.moved(), kinds = kinds.moved())
    }

    companion object {
        fun unreadable() = BdPayload(
            text = "", sender = ArchiveRepository.UNREADABLE, group = "", units = emptyList(), start = null, finish = null,
            reasons = listOf("isi laporan tidak dapat dibuka"), flags = emptyList(), notes = emptyList(), rule = -1,
            writtenDate = null, detailFollows = false, titleUnit = null, titleKind = null, isMedia = false, decryptFailed = true
        )
    }
}

object BdPayloadCodec {
    fun encode(p: BdPayload): String = JSONObject().apply {
        put("v", 1)
        put("text", p.text)
        put("sender", p.sender)
        put("group", p.group)
        put("units", JSONArray().apply {
            p.units.forEach { u ->
                put(JSONObject().apply {
                    put("code", u.code)
                    put("raw", u.raw)
                    put("status", u.status.name)
                    putOpt("start", u.start)
                    putOpt("finish", u.finish)
                    put("job", u.job.name)
                })
            }
        })
        putOpt("start", p.start)
        putOpt("finish", p.finish)
        put("reasons", JSONArray(p.reasons))
        put("flags", JSONArray(p.flags))
        put("notes", JSONArray(p.notes))
        put("rule", p.rule)
        putOpt("writtenDate", p.writtenDate)
        put("detailFollows", p.detailFollows)
        putOpt("titleUnit", p.titleUnit)
        putOpt("titleKind", p.titleKind)
        put("isMedia", p.isMedia)
        putOpt("suggestedUnit", p.suggestedUnit)
        putOpt("suggestedAt", p.suggestedAt)
        putOpt("chosenUnit", p.chosenUnit)
        put("fromImport", p.fromImport)
        put("textFromImport", p.textFromImport)
        putOpt("previousText", p.previousText)
        putOpt("suggestedFrom", p.suggestedFrom)
        putOpt("intent", p.intent)
        putOpt("confidence", p.confidence)
        p.unitAsk?.let { g ->
            put("unitAsk", JSONObject().put("typed", g.typed).put("written", g.written).put("word", g.word).put("number", g.number).put("options", JSONArray(g.options)).put("why", JSONArray(g.why)).putOpt("doubt", g.doubt))
        }
        if (p.unitSkipped) put("unitSkipped", true)
        p.reply?.let { put("reply", linkJson(it)) }
        if (p.replyOptions.isNotEmpty()) put("replyOptions", JSONArray(p.replyOptions.map(::linkJson)))
        if (p.kinds.isNotEmpty()) put("kinds", JSONObject(p.kinds))
        if (p.renamed.isNotEmpty()) put("renamed", JSONObject(p.renamed))
        if (p.edits.isNotEmpty()) put("edits", JSONObject().apply { p.edits.forEach { (unit, parts) -> put(unit, JSONObject(parts)) } })
    }.toString()

    private fun linkJson(l: BdReplyLink) = JSONObject().put("item", l.itemId).putOpt("unit", l.unit).put("sender", l.sender).put("at", l.at).put("quote", l.quote).put("why", l.why)

    private fun linkOf(o: JSONObject) = BdReplyLink(o.getLong("item"), o.optString("unit").ifEmpty { null }, o.optString("sender"), o.optLong("at"), o.optString("quote"), o.optString("why"))

    /** [fallbackJob]: laporan dari versi 1.2.0 belum menyimpan jenis pekerjaan per unit; dipakai jenis laporannya. */
    fun decode(json: String, fallbackJob: BdJob = BdJob.BREAKDOWN): BdPayload {
        val o = JSONObject(json)
        fun str(name: String): String? = if (o.has(name) && !o.isNull(name)) o.getString(name) else null
        fun list(name: String): List<String> {
            val a = o.optJSONArray(name) ?: return emptyList()
            return (0 until a.length()).map { a.getString(it) }
        }
        val unitsArray = o.optJSONArray("units") ?: JSONArray()
        val units = (0 until unitsArray.length()).map { i ->
            val u = unitsArray.getJSONObject(i)
            BdUnit(
                code = u.getString("code"),
                raw = u.optString("raw", u.getString("code")),
                status = BdStatus.fromName(u.optString("status")) ?: BdStatus.BELUM_TERTULIS,
                start = if (u.has("start") && !u.isNull("start")) u.getString("start") else null,
                finish = if (u.has("finish") && !u.isNull("finish")) u.getString("finish") else null,
                job = if (u.has("job")) BdJob.fromName(u.getString("job")) else fallbackJob
            )
        }
        return BdPayload(
            text = o.optString("text"),
            sender = o.optString("sender"),
            group = o.optString("group"),
            units = units,
            start = str("start"),
            finish = str("finish"),
            reasons = list("reasons"),
            flags = list("flags"),
            notes = list("notes"),
            rule = o.optInt("rule", -1),
            writtenDate = str("writtenDate"),
            detailFollows = o.optBoolean("detailFollows"),
            titleUnit = str("titleUnit"),
            titleKind = str("titleKind"),
            isMedia = o.optBoolean("isMedia"),
            suggestedUnit = str("suggestedUnit"),
            suggestedAt = if (o.has("suggestedAt") && !o.isNull("suggestedAt")) o.getLong("suggestedAt") else null,
            chosenUnit = str("chosenUnit"),
            fromImport = o.optBoolean("fromImport"),
            textFromImport = o.optBoolean("textFromImport"),
            previousText = str("previousText"),
            suggestedFrom = str("suggestedFrom"),
            intent = str("intent"),
            confidence = if (o.has("confidence") && !o.isNull("confidence")) o.getInt("confidence") else null,
            kinds = o.optJSONObject("kinds")?.strings().orEmpty(),
            renamed = o.optJSONObject("renamed")?.strings().orEmpty(),
            edits = o.optJSONObject("edits")?.let { e -> e.keys().asSequence().associateWith { e.getJSONObject(it).strings() } }.orEmpty(),
            unitAsk = o.optJSONObject("unitAsk")?.let { g ->
                fun strings(name: String) = g.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                BdUnitGuess(g.getString("typed"), g.optString("word"), g.optInt("number"), false, strings("options"), strings("why"), g.optString("written", g.getString("typed")), g.optString("doubt").ifEmpty { null })
            },
            unitSkipped = o.optBoolean("unitSkipped", false),
            reply = o.optJSONObject("reply")?.let(::linkOf),
            replyOptions = o.optJSONArray("replyOptions")?.let { a -> (0 until a.length()).map { linkOf(a.getJSONObject(it)) } }.orEmpty()
        )
    }

    private fun JSONObject.strings(): Map<String, String> = keys().asSequence().associateWith { getString(it) }
}
