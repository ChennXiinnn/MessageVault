package com.messagevault.app.ui.screens.assistant

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.otak.OtakModel
import com.messagevault.app.core.otak.OtakPart
import com.messagevault.app.otak.OtakClient
import com.messagevault.app.otak.OtakJobs
import com.messagevault.app.otak.OtakPartProvider
import com.messagevault.app.otak.OtakShelf
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OtakViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<OtakClient.State?> = container.otak.state
    val items: StateFlow<List<OtakShelf.Item>?> = container.shelf.items
    val work: StateFlow<OtakShelf.Work?> = container.shelf.work
    val opened: StateFlow<Set<String>> = container.shelf.opened
    val jobs: OtakJobs = container.otakJobs
    val enabled: StateFlow<Boolean?> = container.settings.settings.map { it.otakEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            container.shelf.look()
            container.otak.check()
        }
    }

    fun fits(m: OtakModel): Boolean = container.shelf.fits(m)
    fun pace(m: OtakModel): Pair<Int, Int>? = container.otak.pace(m)
    fun opened(m: OtakModel, part: Int) = container.shelf.markOpened(m, part)

    /** Berkas yang dibagikan ke aplikasi ini dari aplikasi lain. */
    fun takeShared() {
        val shared = container.pendingBrain.value ?: return
        container.pendingBrain.value = null
        jobs.install(shared)
    }

    fun enable(on: Boolean) {
        container.saveScope.launch {
            container.settings.setOtakEnabled(on)
            if (on) container.otak.warm() else container.otak.rest()
        }
    }

    fun retry() {
        container.saveScope.launch { container.otak.retry() }
    }
}

/** Token per detik; di bawah ini jawabannya terasa lama. */
private const val SLOW = 4

/** Satu kalimat keadaan otak asisten. */
internal fun OtakClient.State?.note(enabled: Boolean?): String = when (this) {
    null -> "Memeriksa…"
    OtakClient.State.Absent -> "Belum dipasang"
    is OtakClient.State.Unfit -> why
    is OtakClient.State.Broken -> why
    is OtakClient.State.Crowded -> if (enabled == false) "Dimatikan" else why
    else -> if (enabled == false) "Dimatikan" else when (this) {
        OtakClient.State.Waking -> "Sedang dimuat…"
        is OtakClient.State.Preparing -> "Sedang disiapkan di HP ini, sekali saja: ${(part * 100).toInt()}%"
        is OtakClient.State.Ready -> "Siap dipakai"
        else -> "Terpasang, dimuat saat halaman Asisten dibuka"
    }
}

/** Otak asisten: model bahasa yang berkasnya terpisah dari aplikasi. Dipasang, diganti, dibagikan, dan dimatikan di sini. */
@Composable
fun OtakScreen(navigator: Navigator) {
    val vm = vaultViewModel { OtakViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val enabled by vm.enabled.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    val note by vm.jobs.note.collectAsStateWithLifecycle()
    val opened by vm.opened.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val panel = LocalPanel.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.jobs.install(it) }
    var saving by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        items?.firstOrNull { it.model.id == saving }?.let { if (tree != null) vm.jobs.export(it.model, tree) }
        saving = null
    }
    var removing by remember { mutableStateOf<OtakModel?>(null) }
    LaunchedEffect(vm) { vm.takeShared() }
    // Layarnya tidak padam selama menyalin beberapa gigabita.
    val view = LocalView.current
    val busy = work != null
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    val used = items?.firstOrNull { it.used }

    VaultScaffold(title = "Otak asisten", subtitle = "Berkasnya terpisah, berjalan tanpa internet", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("otak"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item(key = "keadaan") {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        val usable = used != null && state !is OtakClient.State.Absent && state !is OtakClient.State.Unfit
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Lamp(if (state is OtakClient.State.Ready) panel.rfu.lamp else if (state is OtakClient.State.Broken) panel.bd.lamp else panel.ink3, on = state is OtakClient.State.Ready)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f).padding(end = 11.dp)) {
                                Text(used?.let { "Menjawab dengan ${it.model.title}" } ?: "Menjawab obrolan bebas", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                                Text(state.note(enabled), style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.testTag("keadaan_otak"))
                            }
                            Switch(checked = enabled == true && usable, enabled = enabled != null && usable, onCheckedChange = vm::enable, modifier = Modifier.testTag("saklar_otak"))
                        }
                        (state as? OtakClient.State.Preparing)?.let { Bar(it.part) }
                        used?.model?.let(vm::pace)?.takeIf { usable }?.let { (read, write) ->
                            Text(
                                "Di HP ini: menulis sekitar ${words(write)} per detik" + (if (read > 0) ", membaca ${words(read)} per detik." else ".") +
                                    (if (write < SLOW) " HP ini cukup lambat menjalankannya; pakai otak yang lebih kecil, atau matikan bila mengganggu." else ""),
                                style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(top = 9.dp).testTag("laju_otak")
                            )
                        }
                        if (state is OtakClient.State.Broken || state is OtakClient.State.Crowded && enabled == true) {
                            Spacer(Modifier.height(12.dp))
                            PanelButton("Coba lagi", vm::retry, compact = true, modifier = Modifier.testTag("otak_coba_lagi"))
                        }
                    }
                }
            }
            if (work != null || note != null) item(key = "pekerjaan") {
                Spacer(Modifier.height(11.dp))
                Progress(work, note, vm.jobs)
            }
            item(key = "pasang") {
                Spacer(Modifier.height(13.dp))
                PanelButton(
                    "Pasang dari berkas",
                    {
                        container.appLock.allowExternalTrip()
                        picker.launch(arrayOf("*/*"))
                    },
                    icon = Icons.Outlined.FolderOpen, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("otak_pasang")
                )
                Text(
                    "Pilih semua bagiannya sekaligus: tekan lama satu berkas, lalu ketuk yang lain. Boleh juga dicicil. Masih punya berkas MessageVault 3.0 atau 3.1? Pilih berkas itu, otaknya diambil dari sana tanpa mengunduh lagi.",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 9.dp)
                )
            }
            item(key = "pilihan-judul") { SectionHeader("Pilihan otak") }
            // Yang tidak diterbitkan sendiri hanya tampil bila sudah ada di HP ini.
            items(items.orEmpty().filter { it.model.page != null || it.have.isNotEmpty() }, key = { it.model.id }) { item ->
                Brain(
                    item, vm.fits(item.model), opened, busy,
                    onDownload = { part ->
                        vm.opened(item.model, part)
                        container.appLock.allowExternalTrip()
                        browse(context, item.model.link(part))
                    },
                    onPage = {
                        container.appLock.allowExternalTrip()
                        browse(context, item.model.page)
                    },
                    onUse = { vm.jobs.choose(item.model) },
                    onShare = {
                        container.appLock.allowExternalTrip()
                        shareBrain(context, item.model)
                    },
                    onSave = {
                        saving = item.model.id
                        container.appLock.allowExternalTrip()
                        folder.launch(null)
                    },
                    onRemove = { removing = item.model }
                )
                Spacer(Modifier.height(11.dp))
            }
            item(key = "untuk-judul") { SectionHeader("Yang dikerjakannya") }
            item(key = "untuk") {
                Notes(
                    "Mengobrol, menjawab pertanyaan umum, dan menjelaskan hal bengkel atau tambang.",
                    "Menulis: pesan WhatsApp, merapikan kalimat, ucapan, terjemahan. Tinggal disalin.",
                    "Angka, jam, dan keadaan unit tetap dihitung dari laporan, bukan ditulis model ini. Kalimat yang menyebut unit atau jam yang tidak ada di laporan dibuang.",
                    "Tetap bisa keliru untuk pengetahuan umum, dan tidak tahu berita, cuaca, atau harga terbaru.",
                    "Tanpa otak, asisten tetap menjawab soal laporan, unit, dan istilah seperti biasa."
                )
            }
            item(key = "aman-judul") { SectionHeader("Keamanan") }
            item(key = "aman") {
                Notes(
                    "Aplikasi ini tidak mengunduh apa pun sendiri. Berkasnya diunduh peramban HP Anda, dan hanya diterima bila isinya persis sama dengan yang diterbitkan.",
                    "Obrolan Anda tidak dikirim ke mana pun. Otaknya berjalan di proses terkurung yang tidak punya izin internet dan tidak bisa membaca arsip pesan. Yang dilihatnya hanya pertanyaan Anda dan ringkasan laporan yang diperlukan.",
                    "Memakai memori beberapa gigabita selama halaman Asisten dipakai, lalu dilepas lagi."
                )
            }
            item(key = "lisensi") {
                Text("Mesin: llama.cpp (lisensi MIT).", style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 12.dp, bottom = 9.dp))
                PanelButton("Teks lisensinya", { navigator.open(Routes.OTAK_LICENSE) }, kind = ButtonKind.QUIET, compact = true)
            }
        }
    }
    removing?.let { m ->
        ConfirmDialog(
            title = "Hapus ${m.title}?", message = "Ruang ${OtakShelf.size(m.size)} kembali kosong. Untuk memakainya lagi, berkasnya perlu dipasang ulang.", confirmLabel = "Hapus",
            onConfirm = {
                removing = null
                vm.jobs.remove(m)
            },
            onDismiss = { removing = null }, destructive = true
        )
    }
}

/** Token per detik dalam kata; satu kata sekitar satu setengah token. */
private fun words(tokens: Int): String = (tokens * 0.65).let { if (it >= 3) "${it.toInt()} kata" else "%.1f kata".format(java.util.Locale.ROOT, it).replace('.', ',') }

@Composable
private fun Bar(part: Float) {
    val panel = LocalPanel.current
    LinearProgressIndicator(
        progress = { part }, color = panel.accent, trackColor = panel.groove, drawStopIndicator = {},
        modifier = Modifier.fillMaxWidth().padding(top = 11.dp).height(7.dp).clip(RoundedCornerShape(4.dp))
    )
}

/** Yang sedang dikerjakan, atau kabar terakhirnya. */
@Composable
private fun Progress(work: OtakShelf.Work?, note: OtakJobs.Note?, jobs: OtakJobs) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("otak_kabar"), highlighted = work != null) {
        Column(Modifier.padding(15.dp)) {
            if (work != null) {
                Text(work.title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Bar(work.part)
                Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${(work.part * 100).toInt()}% dari ${OtakShelf.size(work.total)}. Biarkan halaman ini terbuka.", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.weight(1f))
                    PanelButton("Hentikan", jobs::stop, kind = ButtonKind.QUIET, compact = true)
                }
            } else if (note != null) {
                Text(note.text, style = MaterialTheme.typography.bodyMedium, color = if (note.ok) panel.ink else panel.bd.text, modifier = Modifier.testTag("otak_hasil"))
                if (note.used.isNotEmpty()) {
                    Spacer(Modifier.height(11.dp))
                    PanelButton("Hapus berkas unduhannya" + (if (note.bytes > 0) " (${OtakShelf.size(note.bytes)})" else ""), jobs::deleteDownloads, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("otak_hapus_unduhan"))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Brain(
    item: OtakShelf.Item, fits: Boolean, opened: Set<String>, busy: Boolean,
    onDownload: (Int) -> Unit, onPage: () -> Unit, onUse: () -> Unit, onShare: () -> Unit, onSave: () -> Unit, onRemove: () -> Unit
) {
    val panel = LocalPanel.current
    val m = item.model
    PanelCard(Modifier.testTag("otak_${m.id}"), highlighted = item.used) {
        Column(Modifier.padding(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.title, style = MaterialTheme.typography.titleMedium, color = panel.ink, modifier = Modifier.weight(1f))
                Text(
                    when {
                        item.used -> "Dipakai"
                        item.ready -> "Terpasang"
                        item.have.isNotEmpty() -> "Kurang ${item.missing.size} bagian"
                        else -> "Belum ada"
                    },
                    style = MaterialTheme.typography.labelLarge, color = if (item.ready) panel.rfu.text else panel.ink2, modifier = Modifier.testTag("otak_${m.id}_keadaan")
                )
            }
            Text("${OtakShelf.size(m.download)}, ${m.parts.size} berkas. ${m.about}", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 4.dp))
            if (!fits) Text("Memori HP ini tidak cukup untuk otak ini.", style = MaterialTheme.typography.bodyMedium, color = panel.bd.text, modifier = Modifier.padding(top = 6.dp))
            if (item.ready) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!item.used) PanelButton("Pakai yang ini", onUse, compact = true, enabled = !busy && fits, modifier = Modifier.testTag("otak_${m.id}_pakai"))
                    PanelButton("Bagikan", onShare, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("otak_${m.id}_bagikan"))
                    PanelButton("Simpan ke folder", onSave, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("otak_${m.id}_simpan"))
                    PanelButton("Hapus", onRemove, kind = ButtonKind.QUIET, compact = true, enabled = !busy, modifier = Modifier.testTag("otak_${m.id}_hapus"))
                }
            } else {
                if (m.page != null) {
                    Text("Ketuk tiap nomor untuk mengunduhnya lewat peramban. Pakai Wi-Fi; boleh satu per satu.", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 11.dp, bottom = 9.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (p in 1..m.parts.size) PartButton(p, m.id, p in item.have, "${m.id}:$p" in opened) { onDownload(p) }
                    }
                    Row(Modifier.padding(top = 7.dp)) { PanelButton("Buka halaman unduhannya", onPage, kind = ButtonKind.QUIET, icon = Icons.Outlined.OpenInNew, compact = true) }
                } else Text("Masih kurang bagian ${OtakJobs.numbers(item.missing)}.", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 9.dp))
                if (item.have.isNotEmpty()) PanelButton("Hapus bagian yang sudah masuk", onRemove, kind = ButtonKind.QUIET, compact = true, enabled = !busy)
            }
        }
    }
}

/** Satu bagian: sudah terpasang, sudah pernah diketuk, atau belum. */
@Composable
private fun PartButton(part: Int, id: String, have: Boolean, opened: Boolean, onClick: () -> Unit) {
    val panel = LocalPanel.current
    val shape = RoundedCornerShape(10.dp)
    val what = if (have) "sudah terpasang" else if (opened) "unduhannya sudah dibuka" else "unduh"
    Row(
        Modifier.clip(shape).background(if (have) panel.groove else panel.raised).border(1.dp, if (opened && !have) panel.accent.copy(alpha = 0.6f) else panel.line, shape)
            .clickable(enabled = !have, onClick = onClick).defaultMinSize(minWidth = 66.dp, minHeight = 46.dp).padding(horizontal = 12.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Bagian $part, $what" }.testTag("otak_${id}_bagian_$part"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Text("$part", style = MaterialTheme.typography.titleSmall, color = if (have) panel.ink3 else panel.ink)
        Spacer(Modifier.width(7.dp))
        Icon(if (have || opened) Icons.Rounded.Check else Icons.Outlined.FileDownload, contentDescription = null, tint = if (have) panel.rfu.text else if (opened) panel.accentText else panel.ink2, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun Notes(vararg lines: String) {
    val panel = LocalPanel.current
    PanelCard { Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { for (t in lines) Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink2) } }
}

private fun browse(context: Context, link: String?) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link ?: return)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Tidak ada peramban di HP ini.", Toast.LENGTH_LONG).show()
    }
}

/** Semua bagian otak ke menu Bagikan sekaligus, atau satu bagian saja. */
internal fun shareBrain(context: Context, m: OtakModel, part: Int? = null) {
    val uris = ArrayList((part?.let { it..it } ?: 1..m.parts.size).map { OtakPartProvider.uri(context, m, it) })
    val send = (if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris))
        .setType(OtakPart.MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(m.fileName(part ?: 1), uris[0]).apply { for (u in uris.drop(1)) addItem(ClipData.Item(u)) }
    context.startActivity(Intent.createChooser(send, "Bagikan ${m.title}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Teks lisensi model dan mesinnya, yang harus ikut dibagikan bersama berkasnya. */
@Composable
fun OtakLicenseScreen(navigator: Navigator) {
    val context = LocalContext.current
    val panel = LocalPanel.current
    val parts by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) { context.assets.open("lisensi/otak.txt").bufferedReader().use { it.readText() }.split("\n\n") }
    }
    VaultScaffold(title = "Lisensi otak asisten", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("otak_lisensi"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(parts) { Text(it, style = MaterialTheme.typography.bodySmall, color = panel.ink2) }
        }
    }
}
