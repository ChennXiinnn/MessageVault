package com.messagevault.app.ui.screens.bd

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdEntry
import com.messagevault.app.core.bd.BdEpisode
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdOrigin
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdReplyLink
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdStory
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.bd.BkAdvice
import com.messagevault.app.core.bd.BkName
import com.messagevault.app.core.bd.BkPart
import com.messagevault.app.core.sheet.SheetDate
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.tone
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.sheet.openLink
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.PlateNumber

/** Isian yang sedang dibetulkan. */
private data class Editing(val unit: String?, val part: BdPart, val entry: BdEntry?)

/** Lembar satu laporan: susunan yang sama dengan alat Base Control, pesan aslinya, dan cerita unitnya. */
@Composable
fun ReportSheetScreen(itemId: Long, navigator: Navigator) {
    val vm = vaultViewModel(key = "lembar-$itemId") { ReportSheetViewModel(it, itemId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val check by vm.sheet.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    var editing by remember { mutableStateOf<Editing?>(null) }
    var choosingKind by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<BkPart?>(null) }
    var naming by remember { mutableStateOf<BkName?>(null) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    ReportEvents(vm.actions, snackbar)

    val ready = state as? ReportSheetViewModel.State.Ready
    val item = ready?.item
    VaultScaffold(
        title = "Lembar laporan",
        subtitle = item?.let { "${it.sender} · ${Format.dateTime(it.sentAt)}" },
        onBack = navigator::back,
        snackbarHostState = snackbar,
        actions = { if (item != null) SheetMenu(item, vm, navigator) { deleting = true } }
    ) { padding ->
        if (item == null) {
            if (state == ReportSheetViewModel.State.Gone) {
                Text("Laporan ini sudah dibersihkan dari HP.", style = MaterialTheme.typography.bodyLarge, color = panel.ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(padding).fillMaxWidth().padding(40.dp))
            }
            return@VaultScaffold
        }
        val sheets = item.sheets
        val sheet = sheets.getOrNull(index.coerceIn(0, (sheets.size - 1).coerceAtLeast(0)))
        val unit = sheet?.unit?.code
        val known = ready.known?.getOrNull(sheets.indexOf(sheet))
        val history = ready.episodes.filter { it.unit == unit }
        val episode = history.firstOrNull { e -> e.events.any { it.itemId == item.id } }
        Box(Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().testTag("lembar"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp)) {
                if (sheets.size > 1) item(key = "unit") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sheets.forEachIndexed { i, s -> FilterPill(s.value(BdPart.UNIT) ?: "Unit ${i + 1}", null, i == index, { index = i }) }
                    }
                }
                if (sheet != null) {
                    item(key = "kepala") { Head(sheet, onKind = { choosingKind = true }) }
                    if (item.unitOpen && item.effective != BdVerdict.OBROLAN) item(key = "tanya-unit") {
                        UnitQuestion(item, onUnit = { vm.actions.chooseUnit(item.id, it) }, onNoUnit = { vm.actions.withoutUnit(item) })
                    }
                    item.reply?.takeIf { item.units.isEmpty() && !item.unitOpen }?.let { link ->
                        item(key = "balasan") { ReplyCard(item, link, onOpen = { navigator.report(link.itemId) }, onUnit = { vm.actions.chooseUnit(item.id, it) }) }
                    }
                    item(key = "isian") {
                        FieldsCard(
                            item, sheet, episode, known, unit?.let { ready.hm[it] },
                            onEdit = { part, entry -> if (part == BdPart.STATUS) choosingKind = true else editing = Editing(unit, part, entry) },
                            onName = { naming = it }
                        )
                    }
                }
                val states = item.sent?.let { check?.about(it.sendId) }.orEmpty().filter { unit == null || sheets.size == 1 || it.unit == unit }
                if (states.isNotEmpty()) item(key = "pantauan") {
                    PanelCard(Modifier.padding(top = 11.dp).testTag("lembar_pantauan")) {
                        Column(Modifier.padding(start = 15.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)) {
                            for (s in states) Row(verticalAlignment = Alignment.CenterVertically) {
                                val tone = panel.of(s.tone)
                                Lamp(tone.lamp, size = 9.dp)
                                Text((if (states.size > 1) "${s.unit}: " else "") + s.text, style = MaterialTheme.typography.bodyMedium, color = tone.text, modifier = Modifier.weight(1f).padding(start = 9.dp))
                                // Yang sudah beres tidak punya apa-apa yang perlu dilihat: dibuka barisnya di Google Sheet.
                                val row = check?.link(s.unit, s.row, SheetDate.text(item.shiftDate))
                                if (check?.concerns(s.unit) == true) PanelButton("Buka ${s.unit}", { navigator.open(Routes.sheet(s.unit)) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("pantau_${s.unit}"))
                                else if (row != null) PanelButton("Buka baris ${s.row}", { openLink(context, container, row) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("baris_${s.unit}"))
                            }
                        }
                    }
                }
                if (sheet != null && known != null && (known.advice != null || known.preparing)) {
                    item(key = "saran-judul") { SectionHeader("Saran untuk Base Control") }
                    item(key = "saran") {
                        AdviceCard(known, onChoose = { choosing = it }, onCopy = { vm.copyAdvice(known, sheet) }, onSwap = { vm.chooseComponent(sheet, known.problem, BkPart.MAJOR, it) })
                    }
                }
                item(key = "asli-judul") { SectionHeader("Pesan asli") }
                item(key = "asli") { Original(item, sheet) { vm.openGroup(context, item) } }
                if (episode != null) {
                    item(key = "cerita-judul") { SectionHeader("Cerita unit") }
                    item(key = "cerita") { Story(item, episode, history, ready.now) { id -> if (id != item.id) navigator.report(id) } }
                }
                item(key = "alasan-judul") { SectionHeader(if (item.effective == BdVerdict.OBROLAN) "Kenapa disaring" else "Kenapa masuk Laporan") }
                item(key = "alasan") { Reasons(item) }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(panel.background).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (item.effective == BdVerdict.LAPORAN) {
                    PanelButton(if (item.copiedAt == null) "Salin asli" else "Salin lagi", { vm.actions.copy(setOf(item.id)) }, icon = Icons.Outlined.ContentCopy, modifier = Modifier.weight(1f).testTag("lembar_salin"))
                    PanelButton("Bukan laporan", { vm.actions.delete(setOf(item.id), wrongReport = false) }, kind = ButtonKind.OUTLINE, modifier = Modifier.weight(1f).testTag("lembar_bukan"))
                } else {
                    PanelButton("Ini laporan", { vm.actions.answer(item, true) }, modifier = Modifier.weight(1f).testTag("lembar_ini"))
                    if (item.effective == BdVerdict.CEK) PanelButton("Bukan laporan", { vm.actions.answer(item, false) }, kind = ButtonKind.OUTLINE, modifier = Modifier.weight(1f).testTag("lembar_bukan"))
                }
            }
        }

        editing?.takeIf { it.part == BdPart.UNIT }?.let { e ->
            val of = e.unit?.takeIf { item.units.size > 1 }
            UnitSheet(item, of, onSave = { value ->
                vm.actions.chooseUnit(item.id, value, of)
                editing = null
            }, onDismiss = { editing = null })
        }
        editing?.takeIf { it.part != BdPart.UNIT }?.let { e ->
            EditSheet(
                e, item.text,
                onSave = { value ->
                    vm.edit(e.unit, e.part, value)
                    editing = null
                },
                onRestore = {
                    vm.edit(e.unit, e.part, null)
                    editing = null
                },
                onDismiss = { editing = null }
            )
        }
        val base = vm.knowledge
        choosing?.let { part ->
            if (sheet != null && known?.advice != null && base != null) PickSheet(
                part.label, picksFor(part, known.advice, base), when (part) {
                    BkPart.MAJOR -> known.advice.major
                    BkPart.SUB -> known.advice.sub
                    BkPart.REASON -> known.advice.reason
                    BkPart.CODE -> known.advice.code?.code
                },
                onPick = {
                    vm.chooseComponent(sheet, known.problem, part, it)
                    choosing = null
                },
                onDismiss = { choosing = null }
            )
        }
        naming?.let { n ->
            PickSheet(
                "Siapa \"${n.typed}\"?", n.options.map { Pick(it.name, note = "${it.job} · ${it.place}") }, n.person?.name,
                onPick = {
                    vm.chooseName(n.typed, it)
                    naming = null
                },
                onDismiss = { naming = null }
            )
        }
        if (choosingKind && sheet != null) KindSheet(sheet, onPick = { vm.setKind(unit.takeIf { sheets.size > 1 }, it); choosingKind = false }, onDismiss = { choosingKind = false })
        if (deleting) DeleteDialog(listOf(item), onDelete = { wrong -> vm.actions.delete(setOf(item.id), wrong); deleting = false }, onDismiss = { deleting = false })
    }
}

@Composable
private fun SheetMenu(item: BdItem, vm: ReportSheetViewModel, navigator: Navigator, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu_lembar")) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menu laporan ini") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(action: () -> Unit): () -> Unit = {
                open = false
                action()
            }
            if (item.sheets.isNotEmpty()) DropdownMenuItem(text = { Text("Salin susunan rapi") }, onClick = pick { vm.copyTidy(item) })
            item.messageId?.let { id -> DropdownMenuItem(text = { Text("Buka di arsip pesan") }, onClick = pick { navigator.conversation(item.conversationId, id) }) }
            if (item.alsoIn.isNotEmpty() || item.resentTimes.isNotEmpty() || item.absorbedPhotos > 0) DropdownMenuItem(text = { Text("Pisahkan pesan gabungan") }, onClick = pick { vm.actions.unmerge(item) })
            if (item.userVerdict != null) DropdownMenuItem(text = { Text("Kembalikan ke bacaan asisten") }, onClick = pick { vm.actions.restore(item) })
            if (item.effective != BdVerdict.OBROLAN) DropdownMenuItem(text = { Text("Hapus laporan") }, onClick = pick(onDelete))
        }
    }
}

/** "Unitnya yang mana?" untuk laporan yang unitnya salah ketik dan belum dikenal. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnitQuestion(item: BdItem, onUnit: (String) -> Unit, onNoUnit: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(bottom = 14.dp).testTag("tanya_unit"), highlighted = true) {
        Column(Modifier.padding(15.dp)) {
            Text("Unitnya yang mana?", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(item.unitAsk?.note.orEmpty().asHeadline() + "." + if (item.unitAsk?.typed.isNullOrBlank()) "" else " Jawaban Anda langsung diingat.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp))
            Spacer(Modifier.height(12.dp))
            if (item.units.isEmpty() && item.replyOptions.any { it.unit != null }) {
                ReplyChoices(item.replyOptions, onUnit)
                Spacer(Modifier.height(9.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                UnitChoices(item, onUnit)
                if (item.units.isEmpty()) PanelButton("Tanpa unit", onNoUnit, kind = ButtonKind.OUTLINE, compact = true)
            }
        }
    }
}

/** Laporan yang dibalas pesan ini: dari sanalah unitnya diambil. Bila keliru, bisa diganti di sini. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyCard(item: BdItem, link: BdReplyLink, onOpen: () -> Unit, onUnit: (String) -> Unit) {
    val panel = LocalPanel.current
    var changing by remember(item.id, link.itemId) { mutableStateOf(false) }
    PanelCard(Modifier.padding(bottom = 14.dp).testTag("balasan")) {
        Column(Modifier.padding(15.dp)) {
            Text("Laporan yang dibalas", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            ReplyQuote(link, Modifier.padding(top = 9.dp), onClick = onOpen)
            Text(
                if (item.chosenUnit != null) "Unitnya Anda pilih dari laporan ini." else "Pesannya tidak menulis unit, jadi unitnya diambil dari laporan ini: ${link.why}.",
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 9.dp)
            )
            Spacer(Modifier.height(12.dp))
            if (!changing) PanelButton("Bukan laporan ini", { changing = true }, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("bukan_laporan_ini"))
            else {
                val others = item.replyOptions.filter { it.itemId != link.itemId && it.unit != null }
                if (others.isNotEmpty()) {
                    ReplyChoices(others, onUnit)
                    Spacer(Modifier.height(9.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) { UnitChoices(item, onUnit) }
            }
        }
    }
}

@Composable
private fun Head(sheet: BdSheet, onKind: () -> Unit) {
    val panel = LocalPanel.current
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UnitPlate(sheet.value(BdPart.UNIT) ?: "UNIT ?", fontSize = 36.sp)
            Spacer(Modifier.width(14.dp))
            StatusChip(panel.tone(sheet.job, sheet.status), kindLabel(sheet.job, sheet.status), Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClickLabel = "Ganti jenis", onClick = onKind))
        }
        sheet.headline?.let { Text(it.asHeadline(), style = MaterialTheme.typography.titleLarge, color = panel.ink, modifier = Modifier.padding(top = 12.dp)) }
    }
}

/** Isian yang selalu ditampilkan walaupun kosong, sesuai statusnya; sisanya hanya bila ada. */
private fun rowsOf(sheet: BdSheet): List<BdPart> {
    val done = sheet.status == BdStatus.RFU || sheet.job.isScheduled
    val always = buildSet {
        addAll(listOf(BdPart.TANGGAL, BdPart.SHIFT, BdPart.UNIT, BdPart.HM, BdPart.MULAI, BdPart.LOKASI))
        if (!sheet.job.isScheduled) add(BdPart.PROBLEM)
        if (done) addAll(listOf(BdPart.SELESAI, BdPart.TINDAKAN, BdPart.MEKANIK))
        if (sheet.status == BdStatus.CONTINUE) addAll(listOf(BdPart.TINDAKAN, BdPart.TUNGGU, BdPart.MEKANIK))
        if (sheet.status == BdStatus.BD) add(BdPart.OPERATOR)
        add(BdPart.STATUS)
    }
    return BdPart.entries.filter { it in always || sheet[it] != null }
}

private fun colorOf(part: BdPart, sheet: BdSheet, panel: PanelColors): Color = when (part) {
    BdPart.UNIT -> panel.ink
    BdPart.STATUS -> panel.tone(sheet.job, sheet.status).lamp
    BdPart.MULAI, BdPart.SELESAI -> panel.accent
    BdPart.LOKASI -> panel.running.lamp
    BdPart.PROBLEM -> panel.bd.lamp
    BdPart.TINDAKAN -> panel.greasing.lamp
    BdPart.MEKANIK, BdPart.OPERATOR, BdPart.PENGAWAS -> panel.service.lamp
    BdPart.TUNGGU -> panel.continued.lamp
    else -> panel.ink3
}

@Composable
private fun FieldsCard(
    item: BdItem, sheet: BdSheet, episode: BdEpisode?, known: SheetKnowledge?, hmProblem: String?, onEdit: (BdPart, BdEntry?) -> Unit, onName: (BkName) -> Unit
) {
    val panel = LocalPanel.current
    PanelCard {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 5.dp)) {
            val rows = rowsOf(sheet)
            rows.forEachIndexed { i, part ->
                val entry = sheet[part]
                // Jam mulai dan problem RFU biasanya sudah ditulis di laporan BD-nya; ditampilkan sebagai keterangan, bukan isian baru.
                val from: Pair<String, BdRecord>? = if (entry != null || episode == null) null else when (part) {
                    BdPart.MULAI -> episode.events.first().takeIf { it.itemId != item.id }?.let { Format.time(episode.startedAt) to it }
                    BdPart.PROBLEM -> episode.events.firstOrNull { it.problem != null && it.itemId != item.id }?.let { it.problem.orEmpty().asHeadline() to it }
                    else -> null
                }
                // BD yang jamnya tidak ditulis: jam pesannya dikirim di grup. Unit yang masih jalan belum BD.
                val sent = part == BdPart.MULAI && entry == null && from == null && (sheet.status == BdStatus.BD || sheet.status == BdStatus.CONTINUE)
                val onClick: (() -> Unit)? = when (part) {
                    BdPart.TANGGAL, BdPart.SHIFT -> null
                    else -> ({ onEdit(part, entry) })
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (onClick != null) Modifier.clickable(onClickLabel = "Betulkan ${part.label}", onClick = onClick) else Modifier)
                        .testTag("isian_${part.name}")
                        .drawBehind { if (i > 0) drawLine(panel.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Row(Modifier.width(104.dp).padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        val color = if (entry?.range != null) colorOf(part, sheet, panel) else Color.Transparent
                        Box(Modifier.width(3.dp).height(15.dp).clip(RoundedCornerShape(2.dp)).background(color))
                        Spacer(Modifier.width(8.dp))
                        Text(part.label, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    }
                    Column(Modifier.weight(1f)) {
                        when {
                            entry != null -> Text(entry.value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = panel.ink)
                            from != null || sent -> Text(from?.first ?: Format.time(item.sentAt), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = panel.ink)
                            part == BdPart.MULAI && sheet.status == BdStatus.RUNNING -> Text("belum BD", style = MaterialTheme.typography.bodyLarge, color = panel.ink3)
                            else -> Text("belum tertulis", style = MaterialTheme.typography.bodyLarge, color = panel.ink3)
                        }
                        val note = when {
                            from != null -> "dari laporan ${kindLabel(from.second.job, from.second.status)} ${Format.time(from.second.sentAt)}"
                            sent -> "jam pesannya dikirim, karena jam BD-nya tidak ditulis"
                            entry == null -> null
                            !entry.sure -> "dibaca asisten, perlu cek"
                            entry.note != null -> entry.note
                            entry.origin == BdOrigin.AI -> "dibaca asisten"
                            entry.origin == BdOrigin.ANDA -> "Anda isi"
                            entry.origin == BdOrigin.HITUNG && part != BdPart.TANGGAL && part != BdPart.SHIFT -> "dihitung"
                            else -> null
                        }
                        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = if (entry?.sure == false) panel.check.text else panel.ink3)
                        // Dibanding pesan grup sebelumnya, atau dengan yang terakhir di log Base Control.
                        if (part == BdPart.HM) (hmProblem ?: known?.unit?.takeIf { it.known }?.note)?.let { Text(it.asHeadline(), style = MaterialTheme.typography.bodySmall, color = panel.check.text) }
                        if (known != null) when (part) {
                            BdPart.UNIT -> known.unit?.takeIf { !it.known }?.note?.let { n ->
                                val near = known.unit.options.takeIf { it.isNotEmpty() }?.joinToString(" atau ")
                                Text(n.asHeadline() + if (near != null) ", mungkin $near" else "", style = MaterialTheme.typography.bodySmall, color = panel.check.text)
                            }
                            BdPart.LOKASI -> known.place?.let { Text("di Base Control: $it", style = MaterialTheme.typography.bodySmall, color = panel.ink3) }
                            BdPart.MEKANIK -> if (known.names.isNotEmpty()) NameLines(known.names, onName)
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
    Text(
        "Ketuk isian yang salah untuk membetulkannya. Asisten langsung mempelajarinya; teks yang disalin tetap pesan aslinya, kecuali kode unitnya.",
        style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp)
    )
}

/** Pesan apa adanya, dengan garis warna di bawah bagian yang dibaca menjadi isian. */
@Composable
private fun Original(item: BdItem, sheet: BdSheet?, onOpenGroup: () -> Unit) {
    val panel = LocalPanel.current
    var layout by remember(item.text) { mutableStateOf<TextLayoutResult?>(null) }
    val marks = sheet?.entries.orEmpty().mapNotNull { e -> e.range?.let { it to colorOf(e.part, sheet!!, panel) } }
    PanelCard {
        Column(Modifier.padding(15.dp)) {
            SelectionContainer {
                Text(
                    item.text.ifBlank { "Media tanpa keterangan" },
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp),
                    color = panel.ink,
                    onTextLayout = { layout = it },
                    modifier = Modifier.drawBehind {
                        val l = layout ?: return@drawBehind
                        val length = l.layoutInput.text.length
                        for ((range, color) in marks) {
                            val from = range.first.coerceIn(0, length)
                            val to = (range.last + 1).coerceIn(from, length)
                            if (from == to) continue
                            for (line in l.getLineForOffset(from)..l.getLineForOffset(to - 1)) {
                                val a = maxOf(from, l.getLineStart(line))
                                val b = minOf(to, l.getLineEnd(line, visibleEnd = true))
                                if (a >= b) continue
                                val x1 = l.getHorizontalPosition(a, usePrimaryDirection = true)
                                val x2 = if (b >= l.getLineEnd(line, visibleEnd = true)) l.getLineRight(line) else l.getHorizontalPosition(b, usePrimaryDirection = true)
                                drawRoundRect(color, topLeft = Offset(minOf(x1, x2), l.getLineBottom(line) - 3.dp.toPx()), size = Size(kotlin.math.abs(x2 - x1), 2.5.dp.toPx()), cornerRadius = CornerRadius(1.5.dp.toPx()))
                            }
                        }
                    }
                )
            }
            item.previousText?.let {
                Text("Sebelum diedit: $it", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 10.dp))
            }
            if (item.copyPreview.adjustments.isNotEmpty() && item.effective != BdVerdict.OBROLAN) {
                Text("Hasil salinan: ${item.copyPreview.adjustments.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = panel.accentText, modifier = Modifier.padding(top = 10.dp))
                Text(item.copyPreview.text, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${item.group} · ${item.sender}", style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 9.dp))
                PanelButton("Buka grup", onOpenGroup, kind = ButtonKind.OUTLINE, icon = Icons.AutoMirrored.Outlined.OpenInNew, compact = true, modifier = Modifier.testTag("lembar_grup"))
            }
        }
    }
}

@Composable
private fun Story(item: BdItem, episode: BdEpisode, history: List<BdEpisode>, now: Long, onOpen: (Long) -> Unit) {
    val panel = LocalPanel.current
    PanelCard {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
            episode.events.forEach { e ->
                val here = e.itemId == item.id
                Row(Modifier.fillMaxWidth().clickable(enabled = !here) { onOpen(e.itemId) }.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Lamp(panel.tone(e.job, e.status).lamp, Modifier.padding(top = 7.dp))
                    Spacer(Modifier.width(12.dp))
                    Text((if (e.status == BdStatus.RFU) e.finish else e.start) ?: Format.time(e.sentAt), style = PlateNumber.copy(fontSize = 18.sp), color = panel.ink, modifier = Modifier.width(52.dp))
                    val what = if (e.status == BdStatus.RFU) e.action ?: e.problem else e.problem ?: e.waiting?.let { "menunggu $it" } ?: e.action
                    Text(
                        listOfNotNull(kindLabel(e.job, e.status), what?.replace('\n', ' ')).joinToString(", ") + if (here) " (laporan ini)" else "",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (here) FontWeight.SemiBold else FontWeight.Normal), color = panel.ink, modifier = Modifier.weight(1f)
                    )
                }
            }
            val total = BdStory.duration(episode.duration(now))
            Text(if (episode.open) "Belum RFU, sudah $total" else "Selesai dalam $total", style = MaterialTheme.typography.titleSmall, color = if (episode.open) panel.bd.text else panel.rfu.text, modifier = Modifier.padding(top = 5.dp))
            if (!episode.startWritten || (!episode.open && !episode.endWritten)) {
                Text("Ada jam yang tidak tertulis, jadi lamanya dihitung dari jam kirim.", style = MaterialTheme.typography.bodySmall, color = panel.ink3)
            }
            val before = history.filter { it !== episode && it.startedAt < episode.startedAt }.take(4)
            if (before.isNotEmpty()) {
                Text("Kejadian sebelumnya", style = MaterialTheme.typography.labelLarge, color = panel.ink2, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                for (e in before) Row(Modifier.fillMaxWidth().clickable { onOpen(e.last.itemId) }.padding(vertical = 5.dp)) {
                    Text(Format.listDate(e.startedAt), style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.width(72.dp))
                    Text(e.why.replace('\n', ' '), style = MaterialTheme.typography.bodySmall, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(if (e.open) "tanpa RFU" else BdStory.duration(e.duration(now)), style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                }
            }
        }
    }
}

@Composable
private fun Reasons(item: BdItem) {
    val panel = LocalPanel.current
    PanelCard {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            when (item.userVerdict) {
                BdItem.USER_LAPORAN -> Text("Anda menandainya sebagai laporan.", style = MaterialTheme.typography.bodyMedium, color = panel.ink)
                BdItem.USER_BUKAN -> Text("Anda menandainya bukan laporan.", style = MaterialTheme.typography.bodyMedium, color = panel.ink)
                BdItem.USER_HAPUS -> Text("Anda menghapusnya karena laporannya salah.", style = MaterialTheme.typography.bodyMedium, color = panel.ink)
            }
            for (r in item.reasons) Text(r.asHeadline(), style = MaterialTheme.typography.bodyMedium, color = panel.ink)
            for (f in item.flags) Text(f, style = MaterialTheme.typography.bodyMedium, color = panel.check.text)
            for (n in item.notes) Text(n, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (item.alsoIn.isNotEmpty()) Text("Juga dikirim di " + item.alsoIn.joinToString(", ") { "${it.first} (${Format.time(it.second)})" }, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (item.resentTimes.isNotEmpty()) Text("Dikirim ulang " + item.resentTimes.joinToString(", ") { Format.time(it) }, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            if (item.absorbedPhotos > 0) Text("${item.absorbedPhotos} foto berjudul digabung; yang disalin hanya teks lengkapnya.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            item.copiedAt?.takeIf { item.sent?.taken != true }?.let { Text("Disalin ${Format.dateTime(it)}", style = MaterialTheme.typography.bodySmall, color = panel.ink2) }
            item.sentNote()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (item.delivered) panel.rfu.text else panel.bd.text, modifier = Modifier.testTag("lembar_terkirim")) }
        }
    }
}

/** Pilihan resmi untuk satu isian Base Control, dengan ejaan ketentuan. */
private fun picksFor(part: BkPart, advice: BkAdvice, k: BdKnowledge): List<Pick> = when (part) {
    BkPart.MAJOR -> {
        val likely = listOf(advice.major) + advice.options.map { it.major }
        (likely + k.majors.keys.filter { it !in likely }).map { m -> Pick(m, note = advice.options.firstOrNull { it.major == m }?.let { "kemungkinan ${it.percent}%" }) }
    }
    BkPart.SUB -> k.subsOf(advice.major).let { list -> (listOf(advice.sub) + list).distinct().map { Pick(it) } }
    BkPart.REASON -> k.reasons.map { Pick(it) }
    BkPart.CODE -> k.codes.map { Pick(it.code, "${it.code} · ${it.label}", it.schedule.ifEmpty { null }) }
}

// =====================================================================
// Membetulkan
// =====================================================================

private class Word(val from: Int, val to: Int, val text: String)

private val TIME_PARTS = setOf(BdPart.MULAI, BdPart.SELESAI)

/** "8:15", "0815", "8.15" → "08.15"; null bila bukan jam. */
internal fun asTime(value: String): String? {
    val m = Regex("^\\s*(\\d{1,2})\\s*[.:]?\\s*(\\d{2})\\s*$").find(value) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    return if (h > 23 || min > 59) null else "%02d.%02d".format(h, min)
}

/** Mengisi satu isian: ketuk kata-katanya di pesan asli, atau ketik sendiri. Kutipan dari pesan bisa dipelajari asisten. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditSheet(editing: Editing, text: String, onSave: (String) -> Unit, onRestore: () -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    val part = editing.part
    var value by remember { mutableStateOf(editing.entry?.value.orEmpty()) }
    var from by remember { mutableIntStateOf(-1) }
    var to by remember { mutableIntStateOf(-1) }
    val words = remember(text) { Regex("\\S+").findAll(text).map { Word(it.range.first, it.range.last + 1, it.value) }.toList() }
    val time = part in TIME_PARTS
    val bad = time && value.isNotBlank() && asTime(value) == null
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp)) {
            Text(part.label, style = MaterialTheme.typography.titleLarge, color = panel.ink)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = value,
                onValueChange = {
                    value = it
                    from = -1
                    to = -1
                },
                isError = bad,
                placeholder = { Text(if (time) "Contoh: 08.15" else "Tulis ${part.label.lowercase()}") },
                supportingText = if (bad) ({ Text("Tulis jam seperti 08.15") }) else null,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().testTag("isi_nilai")
            )
            if (words.isNotEmpty()) {
                Text("Atau ketuk kata pertama dan terakhirnya di pesan:", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    words.take(220).forEachIndexed { i, w ->
                        val on = from in 0..i && i <= to
                        Text(
                            w.text, style = MaterialTheme.typography.bodyMedium, color = if (on) panel.onAccent else panel.ink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (on) panel.accent else panel.groove)
                                .clickable {
                                    if (from < 0) {
                                        from = i
                                        to = i
                                    } else if (i < from) from = i else if (i > to) to = i else {
                                        from = i
                                        to = i
                                    }
                                    value = text.substring(words[from].from, words[to].to).trim(' ', ',', '.', ';', ':', '*', '_')
                                }
                                .testTag("kata_$i")
                                .padding(horizontal = 9.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PanelButton("Simpan", { onSave(if (time) asTime(value) ?: value else value.trim()) }, enabled = value.isNotBlank() && !bad, modifier = Modifier.weight(1f).testTag("isi_simpan"))
                if (editing.entry != null) {
                    if (editing.entry.origin == BdOrigin.ANDA) PanelButton("Kembalikan", onRestore, kind = ButtonKind.OUTLINE)
                    else PanelButton("Memang kosong", { onSave("") }, kind = ButtonKind.OUTLINE)
                }
            }
        }
    }
}

private val KINDS = listOf(
    BdIntent.BD to BdCategory.BD, BdIntent.CONT to BdCategory.CONTINUE, BdIntent.RFU to BdCategory.RFU, BdIntent.RUN to BdCategory.RUNNING,
    BdIntent.SERV to BdCategory.SERVICE, BdIntent.GREAS to BdCategory.GREASING
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindSheet(sheet: BdSheet, onPick: (BdIntent) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    val current = BdCategory.of(sheet.job, sheet.status)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ini laporan apa?", style = MaterialTheme.typography.titleLarge, color = panel.ink)
            for ((intent, category) in KINDS) {
                PanelCard(Modifier.testTag("jenis_laporan_${intent.name}"), onClick = { onPick(intent) }, highlighted = category == current) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Lamp(panel.tone(category).lamp, size = 11.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(if (category == BdCategory.GREASING) "Greasing atau inspeksi" else category.label, style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.weight(1f))
                        if (category == current) Text("sekarang", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    }
                }
            }
        }
    }
}
