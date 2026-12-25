package com.messagevault.app.ui.screens.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.bd.AskAnswer
import com.messagevault.app.core.bd.AskLine
import com.messagevault.app.core.bd.BdAsk
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdLevel
import com.messagevault.app.core.bd.BkAsk
import com.messagevault.app.data.repo.AssistantDay
import com.messagevault.app.data.repo.AssistantProgress
import com.messagevault.app.data.repo.AssistantRepository
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.TrainingView
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.tone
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

/** Satu gelembung percakapan: pertanyaan pengguna atau jawaban asisten. */
data class ChatEntry(val id: Int, val question: String? = null, val answer: AskAnswer? = null)

class AssistantViewModel(private val container: AppContainer) : ViewModel() {
    val actions = ReportActions(container)
    private val skipped = MutableStateFlow<Set<Long>>(emptySet())
    val chat = MutableStateFlow<List<ChatEntry>>(emptyList())
    val thinking = MutableStateFlow(false)

    val progress: StateFlow<AssistantProgress> = container.assistant.observeProgress().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantProgress())
    val lastTraining: StateFlow<TrainingView?> = container.assistant.observeTrainings(1).map { it.firstOrNull() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val knowledge: StateFlow<KnowledgeStore.State> = container.knowledge.state

    init {
        container.knowledge.prepare()
    }

    /** Latihan: pesan yang paling diragukan asisten, dari laporan maupun yang disaring; yang dilewati menyusul besok. */
    val questions: StateFlow<List<BdItem>> = combine(container.bd.observeBox(), container.bd.observeFiltered(), skipped) { box, filtered, skipped ->
        val since = System.currentTimeMillis() - PRACTICE_MS
        (box.groups.flatMap { it.check + it.pending } + filtered)
            .filter { it.doubt > 0 && it.sentAt >= since && it.id !in skipped && it.text.isNotBlank() }
            .distinctBy { it.text.lowercase().trim() }
            .sortedWith(compareByDescending<BdItem> { it.doubt }.thenByDescending { it.sentAt })
            .take(DAILY_PRACTICE)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun skip(item: BdItem) {
        skipped.value += item.id
    }

    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || thinking.value) return
        chat.value += ChatEntry(chat.value.size, question = q)
        thinking.value = true
        viewModelScope.launch {
            val answer = try {
                container.assistant.ask(q)
            } catch (e: Exception) {
                AskAnswer("Gagal membaca laporan: ${e.message ?: e.javaClass.simpleName}", understood = false)
            }
            chat.value += ChatEntry(chat.value.size, answer = answer)
            thinking.value = false
        }
    }

    companion object {
        const val DAILY_PRACTICE = 10
        private const val PRACTICE_MS = 3 * 86_400_000L
    }
}

/** Ketepatan, latihan (judul dan isinya), dan judul tanya jawab: bagian daftar sebelum obrolannya. */
private const val FIXED_ITEMS = 4

private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("id-ID"))
private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))

/** Asisten: seberapa tepat ia sekarang, latihan dari pesan yang ia ragukan, dan tanya jawab tentang unit dan shift. */
@Composable
fun AssistantScreen(navigator: Navigator) {
    val vm = vaultViewModel { AssistantViewModel(it) }
    val progress by vm.progress.collectAsStateWithLifecycle()
    val questions by vm.questions.collectAsStateWithLifecycle()
    val chat by vm.chat.collectAsStateWithLifecycle()
    val thinking by vm.thinking.collectAsStateWithLifecycle()
    val last by vm.lastTraining.collectAsStateWithLifecycle()
    val knowledge by vm.knowledge.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val list = rememberLazyListState()
    ReportEvents(vm.actions, snackbar)
    // Jawaban terbaru beserta pertanyaan lanjutannya selalu terlihat utuh di atas kolom tanya.
    LaunchedEffect(chat.size, thinking) {
        if (chat.isEmpty()) return@LaunchedEffect
        list.animateScrollToItem(FIXED_ITEMS + chat.size - 1)
        list.animateScrollBy(4_000f)
    }

    VaultScaffold(
        title = "Asisten",
        subtitle = last?.let { "Belajar terakhir ${Format.relative(it.at).lowercase()}" } ?: "Belajar tiap malam dari jawaban Anda",
        topLevel = true,
        snackbarHostState = snackbar,
        actions = { Menu(navigator) }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("asisten"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)
            ) {
                item(key = "ketepatan") {
                    ProgressCard(progress)
                    KnowledgeRow(knowledge) { navigator.open(Routes.KNOWLEDGE) }
                }
                val question = questions.firstOrNull()
                item(key = "latihan-judul") { SectionHeader(if (questions.isEmpty()) "Latihan hari ini" else "Latihan hari ini · ${questions.size} pesan") }
                item(key = "latihan") {
                    if (question == null) Text(
                        "Tidak ada pesan yang ia ragukan. Bila ada, ia bertanya di sini.",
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
                item(key = "tanya-judul") { SectionHeader("Tanya asisten") }
                if (chat.isEmpty()) item(key = "contoh") { Suggestions(if ((knowledge as? KnowledgeStore.State.Ready)?.components != null) BdAsk.EXAMPLES + BkAsk.EXAMPLE else BdAsk.EXAMPLES, vm::ask) }
                items(chat, key = { "obrolan-${it.id}" }) { entry ->
                    entry.question?.let { Bubble(it) }
                    entry.answer?.let { Answer(it, navigator, onAsk = vm::ask, last = entry === chat.last()) }
                }
                if (thinking) item(key = "berpikir") { Text("Membaca laporan…", style = MaterialTheme.typography.bodyMedium, color = LocalPanel.current.ink2, modifier = Modifier.padding(vertical = 8.dp)) }
            }
            AskField(vm::ask, enabled = !thinking)
        }
    }
}

@Composable
private fun Menu(navigator: Navigator) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu_asisten")) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menu asisten") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Yang sudah dipelajari") }, onClick = {
                open = false
                navigator.open(Routes.LEARNED)
            })
            DropdownMenuItem(text = { Text("Pengetahuan Base Control") }, onClick = {
                open = false
                navigator.open(Routes.KNOWLEDGE)
            })
            DropdownMenuItem(text = { Text("Coba baca pesan") }, onClick = {
                open = false
                navigator.open(Routes.TRY_READ)
            })
        }
    }
}

/** Satu baris di bawah ketepatan: pengetahuan Base Control yang dipakai, atau ajakan memasukkannya. */
@Composable
private fun KnowledgeRow(state: KnowledgeStore.State, onOpen: () -> Unit) {
    val panel = LocalPanel.current
    val note = when (state) {
        KnowledgeStore.State.Loading -> return
        is KnowledgeStore.State.Ready -> state.knowledge.let { k -> "${Format.number(k.units.size)} unit, ${Format.number(k.people.size)} orang, ${Format.number(k.cases.size)} kasus dari log" }
        KnowledgeStore.State.Empty -> "Belum dimasukkan. Dengan ini asisten mengenali unit dan nama, serta menyarankan komponen."
        KnowledgeStore.State.Unreadable -> "Tidak bisa dibuka lagi. Masukkan ulang berkasnya."
    }
    PanelCard(Modifier.padding(top = 10.dp).testTag("baris_pengetahuan"), onClick = onOpen) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pengetahuan Base Control", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
        }
    }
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

private fun BdLevel.short(): String = when (this) {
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

@Composable
private fun Bubble(text: String) {
    val panel = LocalPanel.current
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), contentAlignment = Alignment.CenterEnd) {
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = panel.ink,
            modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)).background(panel.groove).padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun Answer(answer: AskAnswer, navigator: Navigator, onAsk: (String) -> Unit, last: Boolean) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp)
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Column(Modifier.fillMaxWidth(0.96f).clip(shape).background(panel.card).border(1.dp, panel.line, shape).padding(horizontal = 14.dp, vertical = 11.dp).testTag("jawaban")) {
            Text(answer.text, style = MaterialTheme.typography.bodyLarge, color = panel.ink)
            if (answer.lines.isNotEmpty()) Spacer(Modifier.height(6.dp))
            for (line in answer.lines) AnswerLine(line) { id -> navigator.report(id) }
        }
        if (last && answer.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Suggestions(answer.suggestions, onAsk)
        }
    }
}

@Composable
private fun AnswerLine(line: AskLine, onOpen: (Long) -> Unit) {
    val panel = LocalPanel.current
    val id = line.itemId
    Row(
        Modifier.fillMaxWidth().then(if (id != null) Modifier.clickable { onOpen(id) } else Modifier).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UnitPlate(line.title.uppercase(Locale.ROOT), fontSize = 15.sp)
        Spacer(Modifier.width(10.dp))
        line.status?.let {
            Lamp(panel.tone(BdJob.BREAKDOWN, it).lamp, size = 8.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(line.detail, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(texts: List<String>, onAsk: (String) -> Unit) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(10.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in texts) Box(
            Modifier.clip(shape).border(1.dp, panel.line, shape).clickable { onAsk(t) }.defaultMinSize(minHeight = 42.dp).padding(horizontal = 13.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) { Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink) }
    }
}

@Composable
private fun AskField(onAsk: (String) -> Unit, enabled: Boolean) {
    val panel = LocalPanel.current
    var text by rememberSaveable { mutableStateOf("") }
    val send = {
        if (text.isNotBlank() && enabled) {
            onAsk(text)
            text = ""
        }
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp).clip(shape).background(panel.raised).border(1.dp, panel.line, shape).padding(start = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = panel.ink),
            cursorBrush = SolidColor(panel.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            modifier = Modifier.weight(1f).padding(vertical = 15.dp).testTag("tanya"),
            decorationBox = { inner ->
                if (text.isEmpty()) Text("Tanya tentang unit atau shift", style = MaterialTheme.typography.bodyLarge, color = panel.ink3)
                inner()
            }
        )
        IconButton(onClick = send, enabled = enabled && text.isNotBlank(), modifier = Modifier.testTag("tanya_kirim")) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Tanyakan", tint = if (text.isBlank()) panel.ink3 else panel.accentText, modifier = Modifier.size(23.dp))
        }
    }
}
