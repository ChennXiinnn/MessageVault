package com.messagevault.app.ui.screens.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdLevel
import com.messagevault.app.core.chat.ChatAction
import com.messagevault.app.core.chat.ChatEntry
import com.messagevault.app.core.chat.ChatLine
import com.messagevault.app.core.chat.ChatReader
import com.messagevault.app.core.chat.ChatReply
import com.messagevault.app.core.chat.ChatSelf
import com.messagevault.app.data.repo.AssistantProgress
import com.messagevault.app.otak.OtakClient
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.bd.BdTab
import com.messagevault.app.ui.theme.LocalPanel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

class AssistantViewModel(private val container: AppContainer) : ViewModel() {
    private val chat = container.chat
    val entries: StateFlow<List<ChatEntry>?> = chat.entries
    val busy: StateFlow<Boolean> = chat.busy

    /** Jawaban yang sedang ditulis otaknya; kosong = masih berpikir, null = tidak sedang menulis. */
    val writing: StateFlow<String?> = chat.writing
    val otak: StateFlow<OtakClient.State?> = container.otak.state
    val brainInvited: StateFlow<Boolean> = container.shelf.invited
    val open: SharedFlow<ChatAction.Open> = chat.open

    /** Ditampung selama halamannya terlihat, jadi pertanyaan soal grup dan ketepatan juga langsung terjawab. */
    val around: StateFlow<Pair<ChatReader, ChatSelf>?> = chat.around
    val progress: StateFlow<AssistantProgress> = container.assistant.observeProgress().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantProgress())

    fun opened() = chat.prepare()
    fun send(text: String) = chat.send(text)
    fun stop() = chat.stopWriting()
    fun dismissBrain() = container.shelf.dismissInvitation()
}

private val dayLabel = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("id-ID"))

private fun dayOf(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

/** Asisten: satu halaman penuh untuk mengobrol. Jawabannya dari laporan di HP ini; pesan grup bisa ditempel langsung di sini. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(navigator: Navigator) {
    val vm = vaultViewModel { AssistantViewModel(it) }
    val entries by vm.entries.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val writing by vm.writing.collectAsStateWithLifecycle()
    val otak by vm.otak.collectAsStateWithLifecycle()
    val invited by vm.brainInvited.collectAsStateWithLifecycle()
    val around by vm.around.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val typing = WindowInsets.isImeVisible
    val shown = entries.orEmpty()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.opened() }
    // Yang meminta membuka halaman pekerjaan di belakang layar; berpindah halaman hanya boleh di utas tampilan.
    LaunchedEffect(vm) {
        vm.open.collect {
            withContext(Dispatchers.Main.immediate) {
                when {
                    it.page == ChatAction.Page.SHEET && it.unit != null -> navigator.open(Routes.sheet(it.unit))
                    it.page == ChatAction.Page.REPORTS -> navigator.reports(BdTab.SEMUA.name)
                    else -> navigator.go(routeOf(it.page))
                }
            }
        }
    }
    FollowChat(list, shown, busy, typing, writing?.length ?: 0)

    val reader = around?.first
    VaultScaffold(
        title = "Asisten",
        subtitle = when {
            reader == null -> "Menjawab dari laporan di HP ini"
            reader.problem != null -> reader.problem
            else -> "Membaca ${reader.groups.count { it.selected }} grup, ${reader.read24h} pesan dalam 24 jam"
        },
        topLevel = true,
        actions = { Menu(navigator, vm::send) }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            // Saat mengetik, ruangnya untuk obrolan.
            AnimatedVisibility(!typing) {
                Column {
                    Growth(progress) { navigator.open(Routes.PROGRESS) }
                    if (otak == OtakClient.State.Absent && invited) NoBrain({ navigator.open(Routes.OTAK) }, vm::dismissBrain)
                }
            }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("asisten"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
            ) {
                itemsIndexed(shown, key = { _, e -> e.id }) { i, e ->
                    val day = dayOf(e.at)
                    Column {
                        if (i > 0 && dayOf(shown[i - 1].at) != day || i == 0 && day != LocalDate.now()) DayLabel(day)
                        e.question?.let { Question(it) }
                        e.reply?.let { Reply(it, latest = i == shown.lastIndex && !busy, onAsk = vm::send, onOpen = navigator::report) }
                    }
                }
                if (busy) item(key = "berpikir") {
                    val text = writing
                    if (text.isNullOrBlank()) Thinking(otak.takeIf { text != null }) else Writing(text)
                }
            }
            Composer(vm::send, enabled = !busy, onStop = if (writing != null) vm::stop else null)
        }
    }
}

private fun routeOf(page: ChatAction.Page): String = when (page) {
    ChatAction.Page.REPORTS -> Routes.REPORTS
    ChatAction.Page.READER -> Routes.READER
    ChatAction.Page.HIDDEN -> Routes.READER_HIDDEN
    ChatAction.Page.LEARNED -> Routes.LEARNED
    ChatAction.Page.PROGRESS -> Routes.PROGRESS
    ChatAction.Page.KNOWLEDGE -> Routes.KNOWLEDGE
    ChatAction.Page.SHARE -> Routes.SHARE_APP
    ChatAction.Page.REPORT_SETTINGS -> Routes.BD_SETTINGS
    ChatAction.Page.UNITS -> Routes.UNITS
    ChatAction.Page.SHEET -> Routes.SHEET
    ChatAction.Page.SHEET_BOOK -> Routes.SHEET_BOOK
    ChatAction.Page.MESSAGES -> Routes.MESSAGES
}

/**
 * Menggulirkan obrolannya: saat dibuka langsung di bagian terbaru; sesudah bertanya, pertanyaannya di atas supaya jawaban yang panjang terbaca dari
 * awal; saat papan ketik muncul, yang terakhir tetap terlihat.
 */
@Composable
private fun FollowChat(list: LazyListState, entries: List<ChatEntry>, busy: Boolean, typing: Boolean, written: Int) {
    var seen by remember { mutableIntStateOf(-1) }
    // Tulisan yang bertambah panjang diikuti ke bawah, tetapi pertanyaannya tidak sampai terdorong keluar layar.
    LaunchedEffect(written) {
        if (written == 0) return@LaunchedEffect
        val info = list.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return@LaunchedEffect
        val hidden = last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
        val room = info.visibleItemsInfo.firstOrNull { it.index == entries.indexOfLast { e -> e.question != null } }?.offset ?: 0
        if (hidden > 0 && room > 0) list.animateScrollBy(minOf(hidden, room).toFloat())
    }
    LaunchedEffect(entries.size, busy) {
        if (entries.isEmpty()) return@LaunchedEffect
        val question = entries.indexOfLast { it.question != null }
        val first = seen < 0
        seen = entries.size
        if (first) {
            list.scrollToItem(entries.lastIndex)
            list.scrollBy(FAR)
        } else if (entries.last().question != null || question < 0) list.animateScrollBy(FAR)
        else list.animateScrollToItem(question)
    }
    // Baris ketepatan atau papan ketik yang muncul mengurangi tinggi daftarnya: isinya ikut naik, jadi baris terakhir tidak tertutup.
    LaunchedEffect(list) {
        var height = 0
        snapshotFlow { list.layoutInfo.viewportSize.height }.collect { h ->
            if (h in 1 until height) try {
                // Tingginya berubah di tengah pengukuran, dan saat itu daftarnya belum boleh digulir: ditunggu sampai bingkai berikutnya.
                withFrameNanos { }
                list.scrollBy((height - h).toFloat())
            } catch (e: CancellationException) {
                // Guliran lain (jari pengguna atau jawaban baru) menggantikannya; hanya diteruskan bila halamannya memang ditutup.
                currentCoroutineContext().ensureActive()
            }
            if (h > 0) height = h
        }
    }
    LaunchedEffect(typing) {
        if (typing && entries.isNotEmpty()) {
            // Tinggi daftarnya masih berubah selama papan ketiknya naik.
            repeat(6) {
                list.scrollBy(FAR)
                delay(50)
            }
        }
    }
}

private const val FAR = 100_000f

@Composable
private fun Menu(navigator: Navigator, onAsk: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    @Composable
    fun entry(label: String, action: () -> Unit) = DropdownMenuItem(text = { Text(label) }, onClick = {
        open = false
        action()
    })
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu_asisten")) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menu asisten") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entry("Perkembangan") { navigator.open(Routes.PROGRESS) }
            entry("Yang sudah dipelajari") { navigator.open(Routes.LEARNED) }
            entry("Pengetahuan Base Control") { navigator.open(Routes.KNOWLEDGE) }
            entry("Otak asisten") { navigator.open(Routes.OTAK) }
            entry("Posisi dan HM unit") { navigator.open(Routes.UNITS) }
            entry("Coba baca pesan") { navigator.open(Routes.TRY_READ) }
            entry("Bagikan aplikasi") { navigator.open(Routes.SHARE_APP) }
            entry("Hapus obrolan") { onAsk("Hapus obrolan ini") }
        }
    }
}

/** Otaknya belum dipasang: tanpa itu obrolan bebas dijawab seadanya. Bisa ditutup. */
@Composable
private fun NoBrain(onOpen: () -> Unit, onClose: () -> Unit) {
    val panel = LocalPanel.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(panel.raised).clickable(onClick = onOpen).padding(start = 13.dp).testTag("ajakan_otak"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text("Otak asisten belum dipasang", style = MaterialTheme.typography.titleSmall, color = panel.ink)
            Text("Perlu sekali saja, supaya bisa mengobrol bebas dan menulis. Soal laporan tetap dijawab.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Tutup ajakan", tint = panel.ink3) }
    }
}

/** Satu baris ketepatan di atas obrolan; rinciannya di halaman Perkembangan. */
@Composable
private fun Growth(progress: AssistantProgress, onOpen: () -> Unit) {
    if (!progress.loaded) return
    val panel = LocalPanel.current
    val percent = progress.percent
    val level = progress.level
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 9.dp).testTag("baris_ketepatan"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.semantics { contentDescription = "Tingkat asisten: ${level.label}" }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (l in BdLevel.entries) Box(Modifier.size(width = 13.dp, height = 6.dp).clip(RoundedCornerShape(2.dp)).background(if (l <= level) panel.accent else panel.groove))
        }
        Text(
            if (percent == null) "${level.short()}, belajar dari laporan yang Anda salin atau hapus" else "${level.short()}, $percent% tepat dari ${progress.checked} laporan",
            style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 11.dp)
        )
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3, modifier = Modifier.size(20.dp))
    }
    HorizontalDivider(color = panel.line)
}

@Composable
private fun DayLabel(day: LocalDate) {
    val today = LocalDate.now()
    Text(
        when (day) {
            today -> "Hari ini"
            today.minusDays(1) -> "Kemarin"
            else -> dayLabel.format(day)
        },
        style = MaterialTheme.typography.labelMedium, color = LocalPanel.current.ink3, modifier = Modifier.padding(top = 12.dp, bottom = 10.dp)
    )
}

@Composable
private fun Question(text: String) {
    val panel = LocalPanel.current
    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp, start = 44.dp), contentAlignment = Alignment.CenterEnd) {
        SelectionContainer {
            Text(
                text, style = MaterialTheme.typography.bodyLarge, color = panel.ink,
                modifier = Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(18.dp, 18.dp, 5.dp, 18.dp)).background(panel.groove).padding(horizontal = 15.dp, vertical = 10.dp)
            )
        }
    }
}

/** Jawaban ditulis langsung di halamannya tanpa gelembung, supaya kalimat dan daftarnya lega dibaca. */
@Composable
private fun Reply(reply: ChatReply, latest: Boolean, onAsk: (String) -> Unit, onOpen: (Long) -> Unit) {
    val panel = LocalPanel.current
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("jawaban")) {
        if (reply.text.isNotBlank()) SelectionContainer { Text(reply.text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp), color = panel.ink) }
        if (reply.lines.isNotEmpty()) Column(Modifier.padding(top = 8.dp)) {
            reply.lines.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider(color = panel.line)
                ReplyLine(line, onOpen)
            }
        }
        reply.after?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 9.dp)) }
        if (latest && reply.chips.isNotEmpty()) {
            Spacer(Modifier.height(13.dp))
            Suggestions(reply.chips, onAsk)
        }
    }
}

@Composable
private fun ReplyLine(line: ChatLine, onOpen: (Long) -> Unit) {
    val panel = LocalPanel.current
    val id = line.itemId
    Row(
        Modifier.fillMaxWidth().then(if (id != null) Modifier.clickable { onOpen(id) } else Modifier).defaultMinSize(minHeight = 44.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (line.plate) {
            UnitPlate(line.title.uppercase(Locale.ROOT), fontSize = 15.sp)
            Spacer(Modifier.width(10.dp))
            line.status?.let {
                Lamp(panel.tone(BdJob.BREAKDOWN, it).lamp, size = 8.dp)
                Spacer(Modifier.width(9.dp))
            }
            Text(line.detail, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.weight(1f))
        } else Column(Modifier.weight(1f)) {
            Text(line.title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
            Text(line.detail, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(texts: List<String>, onAsk: (String) -> Unit) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(12.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("saran")) {
        for (t in texts) Box(
            Modifier.clip(shape).border(1.dp, panel.line, shape).background(panel.card).clickable { onAsk(t) }.defaultMinSize(minHeight = 44.dp).padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) { Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink) }
    }
}

/** Tiga titik yang berkedip bergantian. Jawaban yang cepat tidak sempat memunculkannya. */
@Composable
private fun Thinking(otak: OtakClient.State? = null) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(180)
        late = true
    }
    val panel = LocalPanel.current
    val pulse = rememberInfiniteTransition(label = "berpikir")
    Row(Modifier.height(34.dp).semantics { contentDescription = "Asisten sedang membaca laporan" }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (late) for (i in 0..2) {
            val alpha by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(tween(460, easing = LinearEasing), RepeatMode.Reverse, StartOffset(i * 150)), label = "titik$i")
            Box(Modifier.size(8.dp).graphicsLayer { this.alpha = alpha }.clip(CircleShape).background(panel.accent))
        }
        val note = when (otak) {
            OtakClient.State.Waking -> "Menyiapkan otaknya, sekali di awal"
            is OtakClient.State.Preparing -> "Otaknya disiapkan di HP ini, sekali saja: ${(otak.part * 100).toInt()}%"
            else -> null
        }
        if (late && note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Jawaban yang masih ditulis; kalimatnya bertambah satu per satu. */
@Composable
private fun Writing(text: String) {
    val panel = LocalPanel.current
    val pulse = rememberInfiniteTransition(label = "menulis")
    val alpha by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "kursor")
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("sedang_menulis")) {
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp), color = panel.ink)
        Box(Modifier.padding(top = 9.dp).size(8.dp).graphicsLayer { this.alpha = alpha }.clip(CircleShape).background(panel.accent))
    }
}

/** Kolom tulis. Boleh beberapa baris, karena pesan grup sering ditempel di sini. */
@Composable
private fun Composer(onSend: (String) -> Unit, enabled: Boolean, onStop: (() -> Unit)? = null) {
    val panel = LocalPanel.current
    var text by rememberSaveable { mutableStateOf("") }
    val ready = enabled && text.isNotBlank()
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(24.dp)
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = panel.ink),
            cursorBrush = SolidColor(panel.accent),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.weight(1f).testTag("tanya"),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().clip(shape).background(panel.raised).border(1.dp, panel.line, shape).defaultMinSize(minHeight = 48.dp).padding(horizontal = 17.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text("Tulis atau tempel pesan grup", style = MaterialTheme.typography.bodyLarge, color = panel.ink3, maxLines = 1)
                    inner()
                }
            }
        )
        if (onStop != null) Box(
            Modifier.size(48.dp).clip(CircleShape).background(panel.accent).clickable(onClickLabel = "Berhenti", onClick = onStop).testTag("berhenti_menulis"), contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Stop, contentDescription = "Berhenti", tint = panel.onAccent, modifier = Modifier.size(24.dp)) }
        else Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (ready) panel.accent else panel.groove).clickable(enabled = ready, onClickLabel = "Kirim") {
                onSend(text)
                text = ""
            }.testTag("tanya_kirim"),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Kirim", tint = if (ready) panel.onAccent else panel.ink3, modifier = Modifier.size(24.dp)) }
    }
}
