package com.messagevault.app.ui.screens.sheet

import com.messagevault.app.AppContainer
import com.messagevault.app.core.sheet.ArchiveLine
import com.messagevault.app.core.sheet.AskQuestion
import com.messagevault.app.core.sheet.AskedMessage
import com.messagevault.app.core.sheet.Proof
import com.messagevault.app.core.sheet.ReadyDay
import com.messagevault.app.core.sheet.ReadyRow
import com.messagevault.app.core.sheet.ReadyTalk
import com.messagevault.app.core.sheet.ReportDay
import com.messagevault.app.core.sheet.SearchResult
import com.messagevault.app.core.sheet.SheetProtocol
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.data.sheet.SheetChecker
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Bagian Pantauan, dibagi menurut pekerjaannya supaya cepat selesai. */
enum class WatchTab(val label: String) {
    /** Yang harus dibereskan di tanggal terbaru sheet dan sehari sebelumnya. */
    WORK("Kerjakan"),

    /** Baris RFU per tanggal dengan pesan grup yang mengatakannya. */
    READY("RFU"),

    /** Isi laporan UPDATE UNIT sebelum dikirim. */
    UPDATE("UPDATE UNIT"),

    /** Yang butuh jawaban pengguna. */
    DECIDE("Putuskan"),

    /** Semua laporan per tanggal, dan temuan yang lebih lama. */
    ALL("Semua")
}

/** Baris RFU satu tanggal. [here] = kabar Ready yang hanya ada di arsip HP ini, per baris. */
data class ReadyView(val wanted: String? = null, val day: ReadyDay? = null, val loading: Boolean = false, val error: String? = null, val here: Map<String, List<ArchiveLine>> = emptyMap())

data class ReportsView(val wanted: String? = null, val day: ReportDay? = null, val loading: Boolean = false, val error: String? = null)

/** Hasil pencarian. [here] = pesan di arsip HP ini yang tidak ada di website. */
data class SearchView(val query: String, val result: SearchResult? = null, val here: List<ArchiveLine> = emptyList(), val loading: Boolean = true, val error: String? = null)

/** Bagian Pantauan yang dimuat menurut tanggalnya, hanya selama dibuka: RFU, semua laporan, pencarian, dan pesan yang belum pasti. */
class WatchDays(private val container: AppContainer, private val scope: CoroutineScope, private val busy: MutableStateFlow<Set<String>>, private val say: suspend (SheetEvent) -> Unit) {
    private val checker: SheetChecker = container.sheet
    val ready = MutableStateFlow(ReadyView())
    val reports = MutableStateFlow(ReportsView())
    val search = MutableStateFlow<SearchView?>(null)

    /** Null = belum dimuat, atau websitenya belum bisa. */
    val asked = MutableStateFlow<List<AskedMessage>?>(null)
    private var searching: Job? = null

    /** Selama dikumpulkan, isi bagian yang terbuka mengikuti website. */
    suspend fun follow(tab: WatchTab) {
        while (true) {
            when (tab) {
                WatchTab.READY -> loadReady()
                WatchTab.ALL -> loadReports()
                WatchTab.DECIDE -> loadAsked()
                else -> return
            }
            delay(REFRESH_MS)
        }
    }

    fun pickReady(date: String) {
        ready.update { it.copy(wanted = date, loading = true, error = null) }
        scope.launch { loadReady() }
    }

    fun pickReports(date: String) {
        reports.update { it.copy(wanted = date, loading = true, error = null) }
        scope.launch { loadReports() }
    }

    private suspend fun loadReady() {
        val wanted = ready.value.wanted
        val r = checker.ready(wanted)
        val here = if (r is SheetReply.Ok) runCatching { evidence(r.value) }.getOrDefault(emptyMap()) else emptyMap()
        ready.update { v ->
            if (v.wanted != wanted) v else when (r) {
                is SheetReply.Ok -> v.copy(day = r.value, loading = false, error = null, here = here)
                is SheetReply.Failed -> v.copy(loading = false, error = checker.words(r))
            }
        }
    }

    /**
     * Baris RFU yang pesannya tidak ada di website, atau yang jamnya berbeda, dicarikan di arsip HP ini: "918 sudah jalan ya pak" terbaca sebagai obrolan,
     * jadi tidak pernah dikirim. Dibaca di sini saja.
     */
    private suspend fun evidence(day: ReadyDay): Map<String, List<ArchiveLine>> {
        val zone = ZoneId.systemDefault()
        val rows = day.rows.filter { !it.routine && (it.proof == Proof.NONE || it.proof == Proof.OFF) }.ifEmpty { return emptyMap() }
        val lines = container.chats.lines(ReadyTalk.window(day.date, zone) ?: return emptyMap()).filter { ReadyTalk.says(it.text) }
        return rows.associate { r -> r.id to ReadyTalk.proof(r, day.date, lines, zone).filter { l -> r.quotes.none { q -> kotlin.math.abs(q.at - l.at) < 60_000 && q.text.take(40) == l.text.take(40) } } }.filterValues { it.isNotEmpty() }
    }

    private suspend fun loadReports() {
        val wanted = reports.value.wanted
        // Tanggal terbaru di sheet lebih berguna daripada tanggal shift sekarang, yang lewat tengah malam bisa berbeda.
        val r = checker.reports(wanted ?: checker.latest(fresh = false)?.newest)
        reports.update { v ->
            if (v.wanted != wanted) v else when (r) {
                is SheetReply.Ok -> v.copy(day = r.value, loading = false, error = null)
                is SheetReply.Failed -> v.copy(loading = false, error = checker.words(r))
            }
        }
    }

    private suspend fun loadAsked() {
        val r = checker.asked()
        if (r is SheetReply.Ok) asked.value = r.value
    }

    /** Kosong = pencariannya ditutup. */
    fun find(query: String) {
        searching?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            search.value = null
            return
        }
        search.update { it?.copy(query = q, loading = true) ?: SearchView(q) }
        searching = scope.launch {
            delay(TYPING_MS)
            val r = checker.search(q)
            val units = (r as? SheetReply.Ok)?.value?.units.orEmpty()
            // Tanpa sinyal atau dengan website lama, arsip di HP ini tetap bisa dicari.
            val here = runCatching { ReadyTalk.onlyHere(container.chats.search(q, units), (r as? SheetReply.Ok)?.value?.found.orEmpty()) }.getOrDefault(emptyList())
            search.value = SearchView(q, (r as? SheetReply.Ok)?.value, here, false, (r as? SheetReply.Failed)?.let(checker::words))
        }
    }

    // ------------------------------------------------------------------ keputusan

    private fun run(id: String, block: suspend () -> Unit) {
        if (id in busy.value) return
        busy.update { it + id }
        container.saveScope.launch {
            try {
                block()
            } catch (e: Exception) {
                say(SheetEvent("Gagal: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                busy.update { it - id }
            }
        }
    }

    fun decide(row: ReadyRow, value: Int) = run(row.id) {
        val r = checker.decideReady(row, value)
        if (r.ok) ready.update { v -> v.copy(day = v.day?.let { d -> d.copy(rows = d.rows.map { if (it.id == row.id) it.copy(decided = value) else it }) }) }
        say(SheetEvent(r.text))
    }

    /** Pesan yang ternyata cuma obrolan: laporan yang dibuat darinya ikut dikeluarkan. */
    fun notReport(messageId: String) = run(messageId) {
        val r = checker.drop(messageId)
        if (r.ok) loadReady()
        say(SheetEvent(r.text + if (r.ok) " Bisa dimasukkan lagi dari Semua." else ""))
    }

    fun again(id: String, version: Long) = run(id) {
        val r = checker.again(id, version)
        if (r.ok) loadReports()
        say(SheetEvent(r.text))
    }

    fun reply(m: AskedMessage, q: AskQuestion, answer: Map<*, *>) = run(m.id) { settle(m, checker.reply(m, q, answer)) }

    fun replyUnit(m: AskedMessage, q: AskQuestion, unit: String) = reply(m, q, SheetProtocol.unitAnswer(unitCode(unit)))

    fun drop(m: AskedMessage) = run(m.id) { settle(m, checker.drop(m)) }

    private suspend fun settle(m: AskedMessage, r: SheetChecker.Replied) {
        if (r.ok) asked.update { l -> l?.mapNotNull { if (it.id == m.id) r.next else it } }
        if (r.next == null) say(SheetEvent(r.text))
        if (r.stale) loadAsked()
    }

    private companion object {
        const val REFRESH_MS = 60_000L
        const val TYPING_MS = 350L
    }
}
