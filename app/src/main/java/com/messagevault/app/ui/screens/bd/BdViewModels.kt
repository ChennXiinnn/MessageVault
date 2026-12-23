package com.messagevault.app.ui.screens.bd

import android.content.ClipData
import android.content.ClipboardManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import com.messagevault.app.AppContainer
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdResult
import com.messagevault.app.data.repo.BdBox
import com.messagevault.app.data.repo.BdGroupChoice
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdLessonView
import com.messagevault.app.data.repo.BdRuleView
import com.messagevault.app.data.repo.BdUndo
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.WorkScheduler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Tab di Kotak Laporan BD. Laporan masuk ke tabnya sendiri; yang belum pasti hanya ada di "Perlu cek" (dan "Semua"). */
enum class BdTab(val label: String, val category: BdCategory?) {
    SEMUA("Semua", null),
    BD("BD", BdCategory.BD),
    CONTINUE("Continue", BdCategory.CONTINUE),
    RFU("RFU", BdCategory.RFU),
    SERVICE("Service", BdCategory.SERVICE),
    GREASING("Greasing", BdCategory.GREASING),
    RUNNING("Running", BdCategory.RUNNING),
    CEK("Perlu cek", null);

    /** Apakah laporan yang sudah pasti ini tampil di tab. */
    fun shows(item: BdItem): Boolean = when (this) {
        SEMUA -> true
        CEK -> false
        else -> category in item.categories
    }

    fun count(box: BdBox): Int = when (this) {
        SEMUA -> box.pendingCount + box.checkCount
        CEK -> box.checkCount
        else -> box.counts[category] ?: 0
    }
}

/** Jenis pesan di layar "Disaring". */
enum class BdFilteredKind(val label: String) {
    SEMUA("Semua"),
    INFO("Info operasional"),
    HSE("Keselamatan"),
    TUGAS("Permintaan & tanya"),
    OBROLAN("Obrolan"),
    DIHAPUS("Anda hapus");

    fun shows(item: BdItem): Boolean = when (this) {
        SEMUA -> true
        DIHAPUS -> item.deletedByUser
        else -> of(item) == this
    }

    companion object {
        fun of(item: BdItem): BdFilteredKind = when {
            item.deletedByUser -> DIHAPUS
            item.intent == BdIntent.INFO -> INFO
            item.intent == BdIntent.HSE -> HSE
            // Pertanyaan pendek (aturan 7.3) tetap pertanyaan, apa pun dugaan AI tentang isinya.
            item.intent == BdIntent.TUGAS || item.rule == 4 -> TUGAS
            else -> OBROLAN
        }
    }
}

sealed interface BdEvent {
    data class Copied(val count: Int, val ids: List<Long>, val adjusted: Int) : BdEvent
    data class Deleted(val count: Int, val undo: BdUndo) : BdEvent
    data class Message(val text: String) : BdEvent
}

/** Kotak Laporan BD: daftar, pilihan, salin, dan keputusan pengguna. */
class BdBoxViewModel(private val container: AppContainer) : ViewModel() {
    private val bd = container.bd

    val box: StateFlow<BdBox> = bd.observeBox().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BdBox())
    val tab = MutableStateFlow(BdTab.SEMUA)
    val selectionMode = MutableStateFlow(false)
    val selected = MutableStateFlow<Set<Long>>(emptySet())
    val expandedCopied = MutableStateFlow<Set<String>>(emptySet())

    private val _events = MutableSharedFlow<BdEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BdEvent> = _events.asSharedFlow()

    fun selectTab(value: BdTab) {
        tab.value = value
        selectionMode.value = false
        selected.value = emptySet()
    }

    fun toggleSelectionMode() {
        selectionMode.value = !selectionMode.value
        if (!selectionMode.value) selected.value = emptySet()
    }

    fun toggle(id: Long) {
        selected.value = if (id in selected.value) selected.value - id else selected.value + id
    }

    fun toggleCopied(key: String) {
        expandedCopied.value = if (key in expandedCopied.value) expandedCopied.value - key else expandedCopied.value + key
    }

    /** Menyalin semua laporan yang belum disalin di tab yang sedang dibuka. */
    fun copyAll() {
        val current = tab.value
        copy(if (current == BdTab.SEMUA) null else box.value.groups.flatMap { it.pending }.filter { current.shows(it) }.map { it.id }.toSet())
    }
    fun copySelected() = copy(selected.value)
    fun copyOne(id: Long) = copy(setOf(id))

    private fun copy(ids: Set<Long>?) {
        viewModelScope.launch {
            try {
                val batch = bd.buildCopy(ids)
                if (batch.count == 0) {
                    _events.emit(BdEvent.Message("Tidak ada laporan yang siap disalin."))
                    return@launch
                }
                val clipboard = container.app.getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("Laporan BD", batch.text))
                bd.markCopied(batch.ids)
                selected.value = emptySet()
                selectionMode.value = false
                _events.emit(BdEvent.Copied(batch.count, batch.ids, batch.adjusted))
            } catch (e: Exception) {
                _events.emit(BdEvent.Message("Gagal menyalin: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    fun undoCopy(ids: List<Long>) {
        viewModelScope.launch { bd.unmarkCopied(ids) }
    }

    fun setVerdict(item: BdItem, verdict: String?) {
        viewModelScope.launch {
            try {
                bd.setUserVerdict(item.id, verdict)
            } catch (e: Exception) {
                _events.emit(BdEvent.Message("Gagal menyimpan pilihan: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    /** [wrongReport] = laporannya salah (hanya dihapus); selain itu "bukan laporan" dan AI belajar dari pesan ini. */
    fun delete(ids: Set<Long>, wrongReport: Boolean) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                val undo = bd.delete(ids, wrongReport)
                selected.value = emptySet()
                selectionMode.value = false
                _events.emit(BdEvent.Deleted(undo.previous.size, undo))
            } catch (e: Exception) {
                _events.emit(BdEvent.Message("Gagal menghapus: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    fun undoDelete(undo: BdUndo) {
        viewModelScope.launch { bd.undo(undo) }
    }

    fun chooseSuggestedUnit(item: BdItem) {
        viewModelScope.launch { bd.chooseSuggestedUnit(item.id) }
    }

    fun keepRevoked(item: BdItem) {
        viewModelScope.launch { bd.setKeepRevoked(item.id, true) }
    }

    fun unmerge(item: BdItem) {
        viewModelScope.launch {
            val n = bd.unmerge(item.id)
            _events.emit(BdEvent.Message(if (n > 0) "$n pesan dipisah menjadi laporan sendiri." else "Tidak ada pesan gabungan."))
        }
    }

    fun acceptRule(rule: BdRuleView) {
        viewModelScope.launch {
            bd.acceptRule(rule.id)
            _events.emit(BdEvent.Message("Aturan dibuat. Bisa dihapus kapan saja di Pengaturan Penyaring BD."))
        }
    }

    fun dismissRule(rule: BdRuleView) {
        viewModelScope.launch { bd.dismissRule(rule.id) }
    }
}

/** Layar "Disaring": pesan yang bukan laporan dari grup terpilih (3 hari terakhir), termasuk yang dihapus pengguna. */
class BdFilteredViewModel(container: AppContainer) : ViewModel() {
    private val bd = container.bd
    val items: StateFlow<List<BdItem>?> = bd.observeFiltered().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val kind = MutableStateFlow(BdFilteredKind.SEMUA)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun markReport(item: BdItem) {
        viewModelScope.launch {
            val similar = bd.setUserVerdict(item.id, BdItem.USER_LAPORAN)
            _events.emit("Masuk ke Laporan BD." + if (similar > 0) " $similar pesan serupa ikut dinilai ulang." else "")
        }
    }

    fun restore(item: BdItem) {
        viewModelScope.launch {
            bd.setUserVerdict(item.id, null)
            _events.emit("Dikembalikan ke Laporan BD.")
        }
    }
}

/** Pengaturan Penyaring BD. */
class BdSettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val bd = container.bd
    val groups: StateFlow<List<BdGroupChoice>?> = bd.observeGroupChoices().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val rules: StateFlow<List<BdRuleView>> = bd.observeRules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val lessons: StateFlow<List<BdLessonView>> = bd.observeLessons().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val busy = MutableStateFlow(false)
    val tryResult = MutableStateFlow<BdResult?>(null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun setGroup(group: BdGroupChoice, selected: Boolean) {
        viewModelScope.launch {
            busy.value = true
            try {
                val n = bd.setGroupSelected(group.conversationId, selected)
                _events.emit(
                    if (selected) "\"${group.title}\" dipilih. Pesan 24 jam terakhir disaring ($n pesan)."
                    else "\"${group.title}\" dilepas. Isi Kotak dari grup ini dihapus; arsip pesannya tetap ada."
                )
            } catch (e: Exception) {
                _events.emit(e.message ?: "Gagal mengubah pilihan grup.")
            } finally {
                busy.value = false
            }
        }
    }

    /** "Semua grup": semua grup yang ada dan grup baru disaring; chat pribadi tidak pernah ikut. */
    fun setAllGroups(enabled: Boolean) {
        viewModelScope.launch {
            busy.value = true
            try {
                val n = bd.setAllGroups(enabled)
                _events.emit(
                    when {
                        !enabled -> "Grup baru tidak lagi disaring otomatis. Grup yang sudah terpilih tetap disaring."
                        n > 0 -> "Semua grup disaring ($n grup ditambahkan). Grup baru ikut otomatis."
                        else -> "Semua grup disaring. Grup baru ikut otomatis."
                    }
                )
            } catch (e: Exception) {
                _events.emit(e.message ?: "Gagal mengubah pilihan grup.")
            } finally {
                busy.value = false
            }
        }
    }

    fun tryText(text: String) {
        viewModelScope.launch { tryResult.value = if (text.isBlank()) null else bd.tryText(text) }
    }

    fun clearTry() {
        tryResult.value = null
    }

    fun forgetLesson(lesson: BdLessonView?) {
        viewModelScope.launch {
            val n = bd.forgetLesson(lesson?.id)
            _events.emit((if (lesson == null) "Semua pelajaran dilupakan." else "Pelajaran dilupakan.") + if (n > 0) " $n pesan dinilai ulang." else "")
        }
    }

    fun saveWords(words: String, prefixes: String) {
        viewModelScope.launch {
            container.settings.setBdExtraProblemWords(words)
            container.settings.setBdExtraUnitPrefixes(prefixes)
            val n = bd.reclassifyRecent()
            _events.emit("Disimpan. $n laporan 48 jam terakhir disaring ulang.")
        }
    }

    fun deleteRule(rule: BdRuleView) {
        viewModelScope.launch {
            bd.deleteRule(rule.id)
            _events.emit("Aturan dihapus.")
        }
    }

    fun acceptRule(rule: BdRuleView) {
        viewModelScope.launch { bd.acceptRule(rule.id) }
    }

    fun setReminders(enabled: Boolean, permissionGranted: Boolean = true) {
        viewModelScope.launch {
            container.settings.setBdReminders(enabled)
            if (enabled) WorkScheduler.scheduleBdReminder(container.app, ExistingWorkPolicy.REPLACE)
            else WorkScheduler.cancelBdReminder(container.app)
            _events.emit(
                when {
                    !enabled -> "Pengingat dimatikan."
                    !permissionGranted -> "Pengingat aktif, tetapi izin notifikasi ditolak. Izinkan notifikasi MessageVault di Pengaturan Android agar pengingat muncul."
                    else -> "Pengingat aktif: 06.30 & 18.30."
                }
            )
        }
    }

    fun setCopiedRetention(days: Int) {
        viewModelScope.launch { container.settings.setBdCopiedRetentionDays(days) }
    }
}
