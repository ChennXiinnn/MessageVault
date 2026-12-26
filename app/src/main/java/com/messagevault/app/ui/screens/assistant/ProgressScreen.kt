package com.messagevault.app.ui.screens.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.bd.BdLevel
import com.messagevault.app.data.repo.AssistantDay
import com.messagevault.app.data.repo.AssistantProgress
import com.messagevault.app.data.repo.AssistantRepository
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.TrainingView
import com.messagevault.app.otak.OtakClient
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.bd.QuestionCard
import com.messagevault.app.ui.screens.bd.ReportActions
import com.messagevault.app.ui.screens.bd.ReportEvents
import com.messagevault.app.ui.theme.LocalPanel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProgressViewModel(container: AppContainer) : ViewModel() {
    val actions = ReportActions(container)
    private val skipped = MutableStateFlow<Set<Long>>(emptySet())
    val progress: StateFlow<AssistantProgress> = container.assistant.observeProgress().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantProgress())
    val lastTraining: StateFlow<TrainingView?> = container.assistant.observeTrainings(1).map { it.firstOrNull() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val knowledge: StateFlow<KnowledgeStore.State> = container.knowledge.state
    val otak: StateFlow<OtakClient.State?> = container.otak.state
    val otakEnabled: StateFlow<Boolean?> = container.settings.settings.map { it.otakEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        container.knowledge.prepare(advice = false)
        viewModelScope.launch { container.otak.check() }
    }

    /** Latihan: pesan yang paling diragukan asisten, dari laporan maupun yang disaring; yang dilewati menyusul besok. */
    val questions: StateFlow<List<BdItem>> = combine(container.bd.observeBox(), container.bd.observeFiltered(), skipped) { box, filtered, skipped ->
        container.assistant.doubtful(box.groups.flatMap { it.check + it.pending } + filtered, skipped)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun skip(item: BdItem) {
        skipped.value += item.id
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("id-ID"))
private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))

/** Perkembangan asisten: seberapa tepat ia sekarang, latihan dari pesan yang ia ragukan, dan bekal pengetahuannya. */
@Composable
fun ProgressScreen(navigator: Navigator) {
    val vm = vaultViewModel { ProgressViewModel(it) }
    val progress by vm.progress.collectAsStateWithLifecycle()
    val questions by vm.questions.collectAsStateWithLifecycle()
    val last by vm.lastTraining.collectAsStateWithLifecycle()
    val knowledge by vm.knowledge.collectAsStateWithLifecycle()
    val otak by vm.otak.collectAsStateWithLifecycle()
    val otakEnabled by vm.otakEnabled.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    ReportEvents(vm.actions, snackbar)
    VaultScaffold(
        title = "Perkembangan asisten",
        subtitle = last?.let { "Belajar terakhir ${Format.relative(it.at).lowercase()}" } ?: "Belajar dari jawaban dan pembetulan Anda",
        onBack = navigator::back,
        snackbarHostState = snackbar
    ) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("perkembangan"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item(key = "ketepatan") { ProgressCard(progress) }
            val question = questions.firstOrNull()
            item(key = "latihan-judul") { SectionHeader(if (questions.isEmpty()) "Latihan hari ini" else "Latihan hari ini · ${questions.size} pesan") }
            item(key = "latihan") {
                if (question == null) Text(
                    "Tidak ada pesan yang ia ragukan. Bila ada, ia bertanya di sini atau di obrolan.",
                    style = MaterialTheme.typography.bodyMedium, color = LocalPanel.current.ink2, modifier = Modifier.padding(horizontal = 2.dp)
                ) else QuestionCard(
                    question,
                    onYes = { vm.actions.answer(question, true) },
                    onNo = { vm.actions.answer(question, false) },
                    onUseUnit = { vm.actions.useSuggestedUnit(question) },
                    onUnit = { vm.actions.chooseUnit(question.id, it) },
                    onNoUnit = { vm.actions.withoutUnit(question) },
                    onSkip = { vm.skip(question) },
                    onOpen = { navigator.report(question.id) },
                    modifier = Modifier.testTag("latihan")
                )
            }
            item(key = "bekal-judul") { SectionHeader("Bekalnya") }
            item(key = "bekal") {
                val taught = progress.lessons + progress.fieldLessons + progress.phrases + progress.replies
                LinkRow("Yang sudah dipelajari", if (taught == 0) "Belum ada pelajaran dari Anda" else "${Format.number(taught)} pelajaran dari Anda", "baris_pelajaran") { navigator.open(Routes.LEARNED) }
                KnowledgeRow(knowledge) { navigator.open(Routes.KNOWLEDGE) }
                if (otak != null && otak != OtakClient.State.Absent) LinkRow("Otak bawaan", otak.note(otakEnabled), "baris_otak") { navigator.open(Routes.OTAK) }
                LinkRow("Bagikan aplikasi", "Kirim aplikasinya beserta yang sudah dipelajari", "baris_bagikan") { navigator.open(Routes.SHARE_APP) }
            }
        }
    }
}

@Composable
private fun LinkRow(title: String, note: String, tag: String, onOpen: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(bottom = 10.dp).testTag(tag), onClick = onOpen) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
        }
    }
}

/** Pengetahuan Base Control yang dipakai, atau ajakan memasukkannya. */
@Composable
private fun KnowledgeRow(state: KnowledgeStore.State, onOpen: () -> Unit) {
    val note = when (state) {
        KnowledgeStore.State.Loading -> return
        is KnowledgeStore.State.Ready -> state.knowledge.let { k -> "${Format.number(k.units.size)} unit, ${Format.number(k.people.size)} orang, ${Format.number(k.cases.size)} kasus dari log" }
        KnowledgeStore.State.Empty -> "Belum dimasukkan. Dengan ini asisten mengenali unit dan nama, serta menyarankan komponen."
        KnowledgeStore.State.Unreadable -> "Tidak bisa dibuka lagi. Masukkan ulang berkasnya."
    }
    LinkRow("Pengetahuan Base Control", note, "baris_pengetahuan", onOpen)
}

/** Ketepatan yang benar-benar diukur, naik turunnya dua minggu terakhir, dan tingkatnya. */
@Composable
private fun ProgressCard(progress: AssistantProgress) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("ketepatan")) {
        Column(Modifier.padding(15.dp)) {
            val percent = progress.percent
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (percent != null) {
                    Text("$percent%", style = MaterialTheme.typography.displayMedium, color = panel.ink)
                    Spacer(Modifier.width(15.dp))
                }
                Text(
                    if (percent == null) "Ketepatannya dihitung setelah Anda menyalin, menghapus, atau menjawab beberapa laporan."
                    else "tepat, dari ${progress.checked} laporan yang Anda periksa dalam 14 hari",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.weight(1f)
                )
            }
            if (percent != null) DayBars(progress.days)
            Spacer(Modifier.height(16.dp))
            Levels(progress)
        }
    }
}

/** Ketepatan per hari. Hari tanpa pemeriksaan dibiarkan kosong, tidak diisi angka perkiraan. Ketuk satu batang untuk angkanya. */
@Composable
private fun DayBars(days: List<AssistantDay>) {
    val panel = LocalPanel.current
    val today = LocalDate.now()
    val span = (AssistantRepository.WINDOW_DAYS - 1 downTo 0L).map { today.minusDays(it) }
    val byDay = days.associateBy { it.day }
    var picked by remember { mutableIntStateOf(-1) }
    Column(Modifier.padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(62.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
            span.forEachIndexed { i, day ->
                val d = byDay[day]?.takeIf { it.checked > 0 }
                val share = d?.let { it.right.toFloat() / it.checked } ?: 0f
                val note = if (d == null) "${dayFormat.format(day)}: tidak ada yang diperiksa" else "${dayFormat.format(day)}: ${d.right} dari ${d.checked} tepat"
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { picked = if (picked == i) -1 else i }.semantics { contentDescription = note },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (d == null) Box(Modifier.fillMaxWidth().height(2.dp).background(panel.line))
                    else Box(
                        Modifier.fillMaxWidth().height((60 * share).coerceAtLeast(3f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (picked == i || (picked < 0 && day == today)) panel.accent else panel.ink3.copy(alpha = 0.55f))
                    )
                }
            }
        }
        val d = span.getOrNull(picked)
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
            if (d == null) {
                Text(shortDay.format(span.first()), style = MaterialTheme.typography.labelSmall, color = panel.ink3, modifier = Modifier.weight(1f))
                Text("hari ini", style = MaterialTheme.typography.labelSmall, color = panel.ink3)
            } else {
                val v = byDay[d]?.takeIf { it.checked > 0 }
                Text(if (v == null) "${dayFormat.format(d)}: tidak ada yang diperiksa" else "${dayFormat.format(d)}: ${v.right} dari ${v.checked} tepat", style = MaterialTheme.typography.labelMedium, color = panel.ink)
            }
        }
    }
}

internal fun BdLevel.short(): String = when (this) {
    BdLevel.BARU -> "Baru"
    BdLevel.BELAJAR -> "Belajar"
    BdLevel.TERAMPIL -> "Terampil"
    BdLevel.MAHIR -> "Mahir"
    BdLevel.AHLI -> "Ahli"
}

@Composable
private fun Levels(progress: AssistantProgress) {
    val panel = LocalPanel.current
    val level = progress.level
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Tingkat asisten: ${level.label}" }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (l in BdLevel.entries) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(2.dp)).background(if (l <= level) panel.accent else panel.groove))
                Text(
                    l.short(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (l == level) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (l == level) panel.ink else if (l < level) panel.ink2 else panel.ink3, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
    val next = progress.next
    Text(
        if (next == null) "Tingkat tertinggi: ketepatannya bertahan 98% dari sedikitnya 150 laporan." else "Menuju ${next.first.short()}: ${next.second}.",
        style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 9.dp)
    )
}
