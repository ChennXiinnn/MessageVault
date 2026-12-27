package com.messagevault.app.data.send

import android.content.Context
import android.os.PowerManager
import com.messagevault.app.core.send.InboxProtocol
import com.messagevault.app.core.send.InboxReply
import com.messagevault.app.core.send.Outgoing
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.core.send.SendPlan
import com.messagevault.app.core.send.SendRetry
import com.messagevault.app.core.send.SendStep
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.send.SentMark
import com.messagevault.app.core.send.ServerAddress
import com.messagevault.app.core.send.SignInReply
import com.messagevault.app.core.sheet.SheetPulse
import com.messagevault.app.data.net.BaseControlClient
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.settings.DiagnosticsRepository
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keadaan kiriman ke Base Control untuk ditampilkan. */
data class SendState(
    /** False selama berkasnya belum dibuka. */
    val loaded: Boolean = false,
    /** Null = belum tersambung. */
    val link: SendLink? = null,
    val sending: Boolean = false,
    /** Laporan yang belum sampai. */
    val waiting: Int = 0
)

/**
 * Mengirim laporan ke kotak masuk alat Base Control, begitu laporannya masuk. Mati sampai pengguna mengisi alamat servernya, masuk, dan
 * menyetujuinya. Hanya laporan dari grup yang dipilih yang dikirim; obrolan, chat pribadi, dan arsip tidak pernah.
 *
 * Yang gagal dikirim menunggu, tidak hilang: apa yang perlu dikirim selalu dihitung ulang dari laporannya sendiri ([SendPlan]), jadi tidak ada antrean
 * yang bisa rusak. Kiriman ulang aman karena pengenalnya tetap.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReportSender(
    private val context: Context,
    private val bd: BdRepository,
    private val store: SendStore,
    private val client: BaseControlClient,
    private val diagnostics: DiagnosticsRepository,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis
) {
    /** Ada laporan yang baru saja sampai di alat Base Control. */
    var onDelivered: suspend () -> Unit = {}

    /** Berhenti sampai pengguna masuk lagi; dipanggil sekali tiap kali terjadi. */
    var onStopped: suspend (SendTrouble) -> Unit = {}

    /** Gagal sementara: dicoba lagi begitu ada internet. */
    var retryLater: () -> Unit = {}

    /** Jumlah temuan Cek sheet, yang ikut di setiap jawaban bila sambungannya boleh membukanya. */
    var onSheet: (SheetPulse) -> Unit = {}

    private val mutex = Mutex()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val sending = MutableStateFlow(false)
    private var lastCheckAt = 0L
    private var lastBeatAt = 0L

    /** Berapa kali laporannya berubah sejak aplikasi berjalan. */
    private val changes = AtomicInteger()
    private val awake by lazy { context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MessageVault:kirim").apply { setReferenceCounted(false) } }

    /** Dihitung hanya selama ada halaman yang menampilkannya; tetap benar saat dijeda atau perlu masuk lagi. */
    private val waiting: Flow<Int> = store.link.map { it?.copy(expiresAt = 0, trouble = null, detail = null, lastOkAt = 0) }.distinctUntilChanged().flatMapLatest { link ->
        if (link == null) flowOf(0) else combine(bd.changes(), store.marks) { _, marks -> plan(link, marks).count { it.out is Outgoing.Report } }
    }

    val state: Flow<SendState> = combine(store.loaded, store.link, sending, waiting) { loaded, link, busy, n -> SendState(loaded, link, busy, if (link == null) 0 else n) }.distinctUntilChanged()

    private suspend fun plan(link: SendLink, marks: Map<Long, SentMark>): List<SendStep> {
        val at = now()
        return SendPlan.of(bd.sendItems(SendPlan.from(link, at), SendPlan.followed(marks, at)), marks, link, at)
    }

    /** Berkasnya dibuka, dan sambungan dari versi lama disesuaikan sekali. */
    private suspend fun ready() {
        store.load()
        store.link.value?.takeIf { it.allSince == 0L }?.let { old -> store.update(old) { it.upgraded(now()) } }
    }

    /** Dipanggil sekali saat aplikasi dimulai. Selama belum tersambung, tidak ada yang berjalan. */
    fun start() {
        scope.launch {
            ready()
            store.link.map { it?.takeIf(SendLink::active)?.let { l -> listOf(l.address, l.token, l.includeCheck) } }.distinctUntilChanged()
                .flatMapLatest { key -> if (key == null) emptyFlow() else bd.changes() }
                .collect {
                    stayAwake()
                    wake.trySend(Unit)
                }
        }
        scope.launch {
            for (x in wake) {
                val upTo = changes.get()
                // Pesan yang datang berdekatan dikirim sekali jalan, dan laporan yang sedang digabung sempat selesai dulu.
                delay(SETTLE_MS)
                try {
                    // Tidak ada laporan baru pun servernya dihubungi sesekali, supaya di website terlihat HP ini masih mengirim.
                    val beat = now() - maxOf(lastCheckAt, lastBeatAt) >= BEAT_MS
                    if (beat) lastBeatAt = now()
                    send(check = beat)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    diagnostics.recordError(now(), "Kirim ke Base Control gagal: ${e.javaClass.simpleName}")
                }
                letSleep(upTo)
            }
        }
    }

    /** Layar mati: prosesornya dijaga menyala dari laporannya masuk sampai kirimannya selesai, paling lama satu menit. */
    private fun stayAwake() = synchronized(changes) {
        changes.incrementAndGet()
        runCatching { awake.acquire(AWAKE_MS) }
    }

    private fun letSleep(upTo: Int) = synchronized(changes) {
        if (changes.get() == upTo) runCatching { if (awake.isHeld) awake.release() }
    }

    /** Aplikasinya dibuka: mengambil kabar mana yang sudah disalin ke sheet, dan mencoba lagi bila tadi gagal. */
    fun onOpened() {
        scope.launch {
            store.load()
            if (store.link.value?.active == true && now() - lastCheckAt >= CHECK_GAP_MS) runCatching { send(check = true) }
        }
    }

    /**
     * Mengirim semua yang perlu dikirim, lalu memberi tahu masalahnya bila ada. [check] = tetap menghubungi server walaupun tidak ada yang baru.
     */
    suspend fun send(check: Boolean = false): SendTrouble? = mutex.withLock {
        ready()
        val link = store.link.value ?: return@withLock null
        if (!link.active) return@withLock link.trouble
        if (link.expired(now())) return@withLock fail(link, SendTrouble.EXPIRED, null)
        try {
            pass(link, check)
        } finally {
            sending.value = false
        }
    }

    private suspend fun pass(first: SendLink, check: Boolean): SendTrouble? {
        var asked = !check
        var alone = false
        var accepted = false
        var delivered = false
        var trouble: SendTrouble? = null
        // Satu laporan yang ditolak tidak boleh menahan yang lain: dicoba satu per satu, dan yang bermasalah dilewati.
        val rejected = LinkedHashMap<Long, SentMark>()
        var rounds = 0
        while (rounds++ < MAX_ROUNDS) {
            val link = store.link.value?.takeIf { it.active && it.token == first.token } ?: break
            val plan = plan(link, store.marks.value).filter { it.mark.itemId !in rejected }
            if (plan.isEmpty() && asked) break
            val steps = plan.take(if (alone) 1 else InboxProtocol.MAX_BATCH)
            sending.value = true
            val reply = client.send(link.address, link.token, steps.map { it.out })
            if (reply is InboxReply.Ok) {
                asked = true
                accepted = accepted || steps.isNotEmpty()
                lastCheckAt = now()
                val before = store.marks.value
                val after = SendPlan.applied(before, steps, reply, now())
                store.putMarks(link, after)
                // Kartunya sudah disalin ke sheet dari komputer: sama saja dengan disalin dari HP ini.
                after.values.filter { it.taken && before[it.itemId]?.taken != true }.map { it.itemId }.takeIf { it.isNotEmpty() }?.let { bd.markCopied(it, now()) }
                store.update(link) { it.copy(trouble = null, detail = null, lastOkAt = now(), expiresAt = reply.expiresAt ?: it.expiresAt) }
                delivered = delivered || steps.any { it.out is Outgoing.Report }
                reply.sheet?.let(onSheet)
                continue
            }
            val failed = reply as InboxReply.Failed
            if (failed.trouble != SendTrouble.REJECTED || steps.isEmpty()) {
                trouble = fail(link, failed.trouble, failed.detail)
                break
            }
            if (steps.size > 1) alone = true
            else steps.single().mark.let { rejected[it.itemId] = it.copy(refused = failed.detail ?: "ditolak server") }
            if (!accepted && rejected.size >= MAX_REJECTED) break
        }
        if (rejected.isNotEmpty()) {
            // Yang lain diterima, jadi memang laporannya yang bermasalah. Bila tidak ada yang diterima, servernya yang berbeda.
            if (accepted) store.putMarks(first, store.marks.value + rejected)
            else if (trouble == null) trouble = fail(first, SendTrouble.REJECTED, rejected.values.first().refused)
        }
        if (rounds > MAX_ROUNDS) wake.trySend(Unit)
        if (delivered) onDelivered()
        return trouble
    }

    private suspend fun fail(link: SendLink, trouble: SendTrouble, detail: String?): SendTrouble {
        val known = store.link.value?.trouble == trouble
        store.update(link) { it.copy(trouble = trouble, detail = detail) }
        if (!known && trouble != SendTrouble.OFFLINE) diagnostics.recordError(now(), "Kirim ke Base Control: ${trouble.title}")
        when (trouble.retry) {
            SendRetry.SOON -> retryLater()
            SendRetry.SIGN_IN -> if (!known) onStopped(trouble)
            SendRetry.LATER -> Unit
        }
        return trouble
    }

    /**
     * Menyambungkan HP ini ke [address] dengan akun [id]. Password hanya dipakai di sini. Mengembalikan alasannya bila gagal, atau null bila tersambung.
     */
    suspend fun connect(address: String, id: String, password: String): String? {
        val base = when (val r = ServerAddress.parse(address)) {
            is ServerAddress.Result.Bad -> return r.why
            is ServerAddress.Result.Ok -> r.base
        }
        if (id.isBlank() || password.isEmpty()) return "Isi ID dan password dulu."
        val zone = ZoneId.systemDefault()
        return when (val reply = client.signIn(base, id, password, store.device()) { Instant.ofEpochMilli(it).atZone(zone).let { t -> "%02d.%02d".format(t.hour, t.minute) } }) {
            is SignInReply.Refused -> {
                reply.session?.let { client.signOut(base, it) }
                reply.message
            }
            is SignInReply.Ok -> {
                mutex.withLock {
                    val at = now()
                    val old = store.link.value?.takeIf { it.address == base }
                    val since = SendPlan.firstSince(at, zone)
                    store.connect(
                        SendLink(base, reply.token, reply.expiresAt, id.trim(), reply.name, old?.connectedAt ?: at, maxOf(since, old?.since ?: 0L), includeCheck = old?.includeCheck != false, sheet = reply.sheet, sheetAsked = true, allSince = old?.allSince?.takeIf { it > 0 } ?: at)
                    )
                }
                send(check = true)
                null
            }
        }
    }

    suspend fun pause(paused: Boolean) = edit { it.copy(paused = paused) }
    suspend fun includeCheck(on: Boolean) = edit { it.copy(includeCheck = on) }

    private suspend fun edit(change: (SendLink) -> SendLink) {
        store.link.value?.let { store.update(it, change) }
    }

    /** Berhenti mengirim. Yang sudah sampai tetap ada di alat Base Control. */
    suspend fun disconnect() {
        val old = store.link.value ?: return
        store.disconnect()
        client.signOut(old.address, old.token)
    }

    /** Hapus seluruh arsip: catatan kirimannya ikut hilang. */
    suspend fun clear() {
        store.load()
        val old = store.link.value
        store.clear()
        if (old != null) scope.launch { client.signOut(old.address, old.token) }
    }

    private companion object {
        const val SETTLE_MS = 700L
        const val CHECK_GAP_MS = 30_000L

        /** Paling sering sekali dalam waktu ini menghubungi server hanya untuk memberi tahu HP ini masih jalan. */
        const val BEAT_MS = 10 * 60_000L
        const val AWAKE_MS = 60_000L

        /** Pengaman: 50 laporan sekali jalan, jadi ini jauh lebih banyak daripada dua hari laporan. */
        const val MAX_ROUNDS = 60

        /** Sesudah sekian laporan berturut-turut ditolak tanpa satu pun yang diterima, tidak dicoba lagi dulu. */
        const val MAX_REJECTED = 3
    }
}
