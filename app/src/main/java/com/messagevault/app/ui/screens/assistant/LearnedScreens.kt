package com.messagevault.app.ui.screens.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.WhatsAppCopyParser
import com.messagevault.app.core.bd.BdBrain
import com.messagevault.app.core.bd.BdOrigin
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdResult
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdUnitSense
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.data.repo.BdLessonView
import com.messagevault.app.data.repo.FieldLessonView
import com.messagevault.app.data.repo.TrainingView
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.screens.bd.MessageEvents
import com.messagevault.app.ui.screens.bd.asHeadline
import com.messagevault.app.ui.screens.bd.kindLabel
import com.messagevault.app.ui.screens.bd.spellingLabel
import com.messagevault.app.ui.theme.LocalPanel
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LearnedViewModel(private val container: AppContainer) : ViewModel() {
    private val assistant = container.assistant
    val lessons: StateFlow<List<BdLessonView>> = container.bd.observeLessons().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val fields: StateFlow<List<FieldLessonView>> = assistant.observeFieldLessons().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val trainings: StateFlow<List<TrainingView>> = assistant.observeTrainings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val learning = MutableStateFlow(false)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private fun run(block: suspend () -> String?) {
        container.saveScope.launch {
            try {
                block()?.let { _events.emit(it) }
            } catch (e: Exception) {
                _events.emit("Gagal: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun learnNow() {
        if (learning.value) return
        learning.value = true
        run {
            try {
                val r = assistant.learn(force = true)
                when {
                    r == null -> "Belum ada jawaban atau pembetulan untuk dipelajari."
                    r.accepted -> "Selesai belajar. Kemampuan barunya langsung dipakai."
                    else -> r.note
                }
            } finally {
                learning.value = false
            }
        }
    }

    fun setNightly(on: Boolean) = run {
        container.settings.setAssistantLearning(on)
        if (on) "Pembetulan Anda langsung dipelajari." else "Asisten hanya belajar bila Anda menekan Belajar sekarang."
    }

    fun forget(lesson: BdLessonView) = run {
        val n = container.bd.forgetLesson(lesson.id)
        "Dilupakan." + if (n > 0) " $n pesan dinilai ulang." else ""
    }

    fun forget(field: FieldLessonView) = run {
        assistant.forgetField(field.id)
        if (field.component) {
            container.knowledge.retrain()
            "Dilupakan."
        } else if (field.phrase || field.reply) "Dilupakan." else "Dilupakan. Berlaku penuh sesudah belajar berikutnya."
    }

    fun forgetSpelling(entry: String) = run {
        container.bd.forgetSpelling(entry)
        "Dilupakan. Bila muncul lagi, asisten bertanya dulu."
    }

    fun revert() = run { if (assistant.revert()) "Kembali ke kemampuan sebelum belajar terakhir." else "Asisten masih memakai kemampuan bawaannya." }

    fun forgetAll() = run {
        settings.value?.let { s -> container.settings.setBdExtraUnitPrefixes((s.bdUnitPrefixes() - s.bdUnitSpellings().toSet()).joinToString(", ")) }
        assistant.forgetEverything()
        container.knowledge.retrain()
        "Semua pelajaran dihapus. Asisten kembali ke kemampuan bawaannya."
    }
}

/** Semua yang dipelajari asisten: terlihat, dan bisa dihapus satu per satu atau seluruhnya. */
@Composable
fun LearnedScreen(navigator: Navigator) {
    val vm = vaultViewModel { LearnedViewModel(it) }
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val fields by vm.fields.collectAsStateWithLifecycle()
    val trainings by vm.trainings.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val learning by vm.learning.collectAsStateWithLifecycle()
    val spellings = settings?.bdUnitSpellings().orEmpty()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    var allLessons by rememberSaveable { mutableStateOf(false) }
    var allFields by rememberSaveable { mutableStateOf(false) }
    val phrases = fields.filter { it.phrase }
    val replies = fields.filter { it.reply }
    val corrections = fields.filter { !it.phrase && !it.reply }
    var confirmForget by remember { mutableStateOf(false) }
    MessageEvents(vm.events, snackbar)

    VaultScaffold(title = "Yang sudah dipelajari", subtitle = "Semuanya tersimpan di HP ini", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("pelajaran"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item(key = "belajar") {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Belajar sendiri", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                                Text("Langsung sesudah Anda menjawab atau membetulkan laporan, dan sekali lagi sekitar pukul 02.30.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                            }
                            Switch(checked = settings?.assistantLearning == true, enabled = settings != null, onCheckedChange = { vm.setNightly(it) })
                        }
                        Spacer(Modifier.height(12.dp))
                        PanelButton(if (learning) "Sedang belajar…" else "Belajar sekarang", vm::learnNow, enabled = !learning, compact = true, modifier = Modifier.testTag("belajar_sekarang"))
                    }
                }
            }

            item(key = "pesan-judul") { SectionHeader("Laporan atau bukan · ${lessons.size}") }
            if (lessons.isEmpty()) note("pesan-kosong", "Belum ada. Setiap kali Anda menjawab \"Ini laporan?\" atau menghapus yang bukan laporan, pesannya menjadi contoh di sini.")
            items(if (allLessons) lessons else lessons.take(PREVIEW), key = { "p-${it.id}" }) { l ->
                Learned(l.text.replace('\n', ' '), (if (l.isReport) "Laporan" else "Bukan laporan") + " · ${Format.listDate(l.createdAt)}") { vm.forget(l) }
            }
            more("pesan-lagi", lessons.size, allLessons) { allLessons = !allLessons }

            item(key = "unit-judul") { SectionHeader("Tulisan unit · ${spellings.size}") }
            if (spellings.isEmpty()) note("unit-kosong", "Belum ada. Unit yang Anda pilih atau ganti di laporan diingat di sini, dan langsung dipakai untuk pesan lain yang menulisnya sama.")
            items(spellings, key = { "u-$it" }) { s ->
                val type = s.substringAfter('=').uppercase()
                val left = BdUnitSense.shown(s)
                val detail = when {
                    BdUnitSense.SENDER in s.substringBefore('=') -> "langsung diganti untuk pengirim yang sama; dari orang lain ditanyakan"
                    left != s.substringBefore('=') -> if ('/' in type) "nomor tanpa jenis unit; dilihat dari isi laporannya" else "nomor tanpa jenis unit"
                    BdUnitSense.squash(left) == BdUnitSense.squash(type) -> "unit yang Anda pastikan benar"
                    type.any(Char::isDigit) -> "tulisan yang Anda ganti"
                    '/' in type -> "jenisnya dilihat dari daftar unit"
                    else -> "misalnya \"${s.substringBefore('=')} 901\" dibaca $type-901"
                }
                Learned(spellingLabel(s), detail) { vm.forgetSpelling(s) }
            }

            item(key = "tanya-judul") { SectionHeader("Cara Anda bertanya · ${phrases.size}") }
            if (phrases.isEmpty()) note("tanya-kosong", "Belum ada. Bila asisten salah mengerti pertanyaan Anda dan Anda memilih maksudnya, cara bertanya itu diingat di sini.")
            items(phrases, key = { "t-${it.id}" }) { f -> Learned("“${f.text.replace('\n', ' ')}”", "artinya: ${f.value.replaceFirstChar { it.lowercase() }}") { vm.forget(f) } }

            item(key = "balas-judul") { SectionHeader("Balasan yang diajarkan · ${replies.size}") }
            if (replies.isEmpty()) note("balas-kosong", "Belum ada. Di obrolan tulis misalnya: kalau saya tulis \"oke gas\" jawab \"siap komandan\".")
            items(replies, key = { "b-${it.id}" }) { f -> Learned("“${f.text.replace('\n', ' ')}”", "dijawab: ${f.value.replace('\n', ' ')}") { vm.forget(f) } }

            item(key = "isian-judul") { SectionHeader("Isian yang dibetulkan · ${corrections.size}") }
            if (corrections.isEmpty()) note("isian-kosong", "Belum ada. Betulkan isian di lembar laporan, lalu asisten langsung belajar mengenalinya di pesan lain.")
            items(if (allFields) corrections else corrections.take(PREVIEW), key = { "i-${it.id}" }) { f ->
                Learned("${f.label}: ${f.value}", "dari “${f.text.replace('\n', ' ')}”") { vm.forget(f) }
            }
            more("isian-lagi", corrections.size, allFields) { allFields = !allFields }

            item(key = "riwayat-judul") { SectionHeader("Riwayat belajar") }
            if (trainings.isEmpty()) note("riwayat-kosong", "Belum pernah belajar. Dimulai begitu ada isian yang Anda betulkan, atau 5 jawaban laporan atau bukan.")
            items(trainings.take(14), key = { "r-${it.id}" }) { Training(it) }

            item(key = "hapus") {
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    PanelButton("Batalkan terakhir", vm::revert, kind = ButtonKind.OUTLINE, compact = true, enabled = trainings.any { it.active }, modifier = Modifier.weight(1f))
                    PanelButton("Lupakan semua", { confirmForget = true }, kind = ButtonKind.OUTLINE, compact = true, enabled = lessons.isNotEmpty() || fields.isNotEmpty() || trainings.isNotEmpty() || spellings.isNotEmpty(), modifier = Modifier.weight(1f))
                }
            }
        }
    }
    if (confirmForget) ConfirmDialog(
        title = "Lupakan semua pelajaran?",
        message = "Asisten kembali ke kemampuan bawaannya. Laporan yang sudah Anda tandai, betulkan, atau hapus tidak berubah.",
        confirmLabel = "Lupakan",
        destructive = true,
        onConfirm = {
            confirmForget = false
            vm.forgetAll()
        },
        onDismiss = { confirmForget = false }
    )
}

private const val PREVIEW = 5

private fun LazyListScope.note(key: String, text: String) = item(key = key) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 2.dp))
}

private fun LazyListScope.more(key: String, count: Int, open: Boolean, onClick: () -> Unit) {
    if (count > PREVIEW) item(key = key) { PanelButton(if (open) "Ringkas" else "Lihat semua ($count)", onClick, kind = ButtonKind.QUIET, compact = true) }
}

@Composable
private fun Learned(title: String, detail: String, onForget: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.padding(start = 15.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, color = panel.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onForget) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Lupakan", tint = panel.ink3, modifier = Modifier.size(21.dp)) }
        }
    }
}

/** Rapor satu kali belajar: apa yang membaik, dan apakah hasilnya dipakai. */
@Composable
private fun Training(t: TrainingView) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(bottom = 8.dp)) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
            Row {
                Text(Format.dateTime(t.at), style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.weight(1f))
                Text(if (t.active) "dipakai sekarang" else if (t.accepted) "diganti" else "tidak dipakai", style = MaterialTheme.typography.bodySmall, color = if (t.active) panel.rfu.text else panel.ink2)
            }
            if (t.own > 0) Text("Laporan atau bukan: ${t.ownBefore} menjadi ${t.ownAfter} benar dari ${t.own} contoh Anda", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (t.fields > 0) Text("Isian: ${t.fieldsBefore} menjadi ${t.fieldsAfter} benar dari ${t.fields} contoh Anda", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (t.exam > 0) Text("Ujian bawaan: ${t.examBefore} menjadi ${t.examAfter} benar dari ${t.exam} soal", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (!t.accepted && t.note.isNotBlank()) Text(t.note, style = MaterialTheme.typography.bodySmall, color = panel.check.text)
        }
    }
}

// =====================================================================
// Coba baca pesan
// =====================================================================

/** Satu pesan yang dicoba; [title] = pengirim, jam, dan isinya, bila teksnya disalin dari WhatsApp. */
data class TriedMessage(val title: String?, val result: BdResult, val sheets: List<BdSheet>)

class TryReadViewModel(private val container: AppContainer) : ViewModel() {
    val results = MutableStateFlow<List<TriedMessage>>(emptyList())

    suspend fun read(text: String) {
        val now = System.currentTimeMillis()
        // Pesan yang disalin dari WhatsApp membawa jam dan nama pengirimnya. Itu bukan bagian dari laporannya, dan tiap pesan dibaca sendiri.
        val copied = withContext(Dispatchers.Default) { WhatsAppCopyParser.parse(text, now, ZoneId.systemDefault()) }?.messages.orEmpty()
            .filter { it.sender != WhatsAppCopyParser.UNKNOWN_SENDER }
        results.value = when {
            text.isBlank() -> emptyList()
            copied.isEmpty() -> listOf(tried(null, text, now))
            else -> copied.take(MAX_TRIED).map { tried("${it.sender}, ${Format.time(it.timestamp)}: ${it.body.lineSequence().first()}", it.body, it.timestamp) }
        }
    }

    private suspend fun tried(title: String?, text: String, at: Long): TriedMessage = container.bd.tryRead(text, at).let { (result, sheets) -> TriedMessage(title, result, sheets) }

    private companion object {
        const val MAX_TRIED = 20
    }
}

/** Menilai satu teks persis seperti pesan sungguhan, tanpa menyimpannya. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TryReadScreen(navigator: Navigator) {
    val vm = vaultViewModel { TryReadViewModel(it) }
    val results by vm.results.collectAsStateWithLifecycle()
    val panel = LocalPanel.current
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(text) {
        delay(250)
        vm.read(text)
    }
    VaultScaffold(title = "Coba baca pesan", subtitle = "Teksnya tidak disimpan", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, placeholder = { Text("Ketik atau tempel pesan, misalnya DT 901 BD rem blong di km 12") },
                    minLines = 3, maxLines = 8, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().testTag("coba_teks")
                )
                if (!BdBrain.available) Text("Model asisten tidak terbaca di HP ini; yang dipakai hanya aturan tertulisnya.", style = MaterialTheme.typography.bodySmall, color = panel.check.text, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(14.dp))
            }
            items(results) { (title, r, sheets) ->
                PanelCard(Modifier.padding(bottom = 10.dp).testTag("coba_hasil")) {
                    Column(Modifier.padding(15.dp)) {
                        if (title != null) Text(
                            title, style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Text(
                            when (r.verdict) {
                                BdVerdict.LAPORAN -> "Masuk ke Cek laporan"
                                BdVerdict.CEK -> "Ditanyakan dulu di Perlu cek"
                                BdVerdict.OBROLAN -> "Disaring, bukan laporan"
                            },
                            style = MaterialTheme.typography.titleMedium, color = panel.ink
                        )
                        if (r.verdict != BdVerdict.OBROLAN) for (s in sheets) {
                            HorizontalDivider(color = panel.line, modifier = Modifier.padding(vertical = 12.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                UnitPlate(s.value(BdPart.UNIT) ?: "UNIT ?")
                                StatusChip(panel.tone(s.job, s.status), kindLabel(s.job, s.status))
                            }
                            for (e in s.entries) if (e.part != BdPart.UNIT && e.part != BdPart.STATUS && e.part != BdPart.TANGGAL && e.part != BdPart.SHIFT) Row(Modifier.padding(top = 7.dp)) {
                                Text(e.part.label, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.width(92.dp))
                                Text(e.value + if (e.origin == BdOrigin.AI && !e.sure) " (perlu cek)" else "", style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        for (reason in r.reasons) Text(reason.asHeadline(), style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                        for (flag in r.flags) Text(flag, style = MaterialTheme.typography.bodySmall, color = panel.check.text)
                    }
                }
            }
        }
    }
}
