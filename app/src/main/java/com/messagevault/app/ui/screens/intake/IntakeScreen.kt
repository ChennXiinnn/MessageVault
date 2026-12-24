package com.messagevault.app.ui.screens.intake

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.IncomingShare
import com.messagevault.app.core.ExportParseException
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.data.repo.BdGroupChoice
import com.messagevault.app.data.repo.ReportIntake
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.screens.bd.BdTab
import com.messagevault.app.ui.screens.bd.ShiftClock
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PlateNumber
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Rentang pesan yang dimasukkan dari hasil Ekspor chat. */
enum class IntakeRange(val label: String) {
    SHIFT("Shift ini"), TWO_DAYS("2 hari"), WEEK("7 hari"), MONTH("30 hari");

    fun windowMs(now: Long): Long = when (this) {
        SHIFT -> now - ShiftClock.at(now).start
        TWO_DAYS -> 2 * DAY
        WEEK -> 7 * DAY
        MONTH -> 30 * DAY
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}

class IntakeViewModel(private val container: AppContainer) : ViewModel() {
    sealed interface Step {
        data object Start : Step
        data object Reading : Step

        /** Berasal dari berkas ([source]) atau dari teks yang ditempel ([text]). */
        data class Ready(val draft: ReportIntake.Draft, val source: Uri?, val text: String?) : Step
        data object Saving : Step
        data class Done(val result: ReportIntake.Result) : Step
        data class Failed(val message: String) : Step
    }

    val step = MutableStateFlow<Step>(Step.Start)
    val group = MutableStateFlow<BdGroupChoice?>(null)
    val range = MutableStateFlow(IntakeRange.TWO_DAYS)

    init {
        // "Ekspor chat" atau teks yang dibagikan ke aplikasi ini langsung dibaca.
        viewModelScope.launch {
            container.pendingShare.collect { share ->
                when {
                    share is IncomingShare.ChatFile && !share.fullHistory -> {
                        container.pendingShare.value = null
                        load(share.uri)
                    }
                    share is IncomingShare.Text && !share.manual -> {
                        container.pendingShare.value = null
                        paste(share.text)
                    }
                }
            }
        }
    }

    fun load(uri: Uri) = read(uri, null) { container.intake.fromExport(uri) }
    fun paste(text: String) = read(null, text) { container.intake.fromCopiedText(text) }

    private fun read(source: Uri?, text: String?, block: suspend () -> ReportIntake.Draft) {
        viewModelScope.launch {
            step.value = Step.Reading
            step.value = try {
                val draft = block()
                group.value = draft.group
                Step.Ready(draft, source, text)
            } catch (e: Exception) {
                Step.Failed(friendly(e))
            }
        }
    }

    fun save(title: String?) {
        val ready = step.value as? Step.Ready ?: return
        viewModelScope.launch {
            step.value = Step.Saving
            step.value = try {
                val now = System.currentTimeMillis()
                // Pesan yang ditempel dipilih sendiri oleh pengguna, jadi semuanya dimasukkan.
                val window = if (ready.source == null) now - (ready.draft.chat.firstTimestamp ?: now) + 60_000L else range.value.windowMs(now)
                Step.Done(container.intake.accept(ready.draft, group.value, title, window, now))
            } catch (e: Exception) {
                Step.Failed(friendly(e))
            }
        }
    }

    fun reset() {
        step.value = Step.Start
        group.value = null
    }

    /** Bukan untuk Laporan: seluruh riwayat chatnya, atau teksnya, disimpan di arsip pesan saja. */
    fun archiveOnly(ready: Step.Ready) {
        container.pendingShare.value = ready.source?.let { IncomingShare.ChatFile(it, fullHistory = true) } ?: ready.text?.let { IncomingShare.Text(it, manual = true) }
    }

    private fun friendly(e: Exception): String = when (e) {
        is ExportParseException -> e.message ?: "Isinya tidak dikenali sebagai chat WhatsApp."
        is IOException -> e.message ?: "File tidak dapat dibaca."
        is SecurityException -> "Izin membaca file tidak tersedia. Pilih ulang filenya."
        else -> "Gagal: ${e.message ?: e.javaClass.simpleName}"
    }
}

/** "Ambil laporan": memasukkan laporan yang tidak lewat notifikasi, dari Ekspor chat WhatsApp atau pesan yang disalin. */
@Composable
fun IntakeScreen(navigator: Navigator) {
    val vm = vaultViewModel { IntakeViewModel(it) }
    val step by vm.step.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.load(uri) }
    val pick = {
        container.appLock.allowExternalTrip()
        picker.launch(arrayOf("text/plain", "application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }
    VaultScaffold(title = "Ambil dari chat WhatsApp", subtitle = "Yang sudah pernah terbaca tidak digandakan", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding).imePadding().testTag("ambil"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            when (val s = step) {
                IntakeViewModel.Step.Start -> item { Start(vm, pick) }
                IntakeViewModel.Step.Reading, IntakeViewModel.Step.Saving -> item { Working(if (s == IntakeViewModel.Step.Saving) "Memilah laporannya…" else "Membaca chatnya…") }
                is IntakeViewModel.Step.Ready -> item { Ready(vm, s, navigator) }
                is IntakeViewModel.Step.Done -> item { Done(s.result, navigator, vm::reset) }
                is IntakeViewModel.Step.Failed -> item {
                    PanelCard {
                        Column(Modifier.padding(15.dp)) {
                            Text("Belum bisa dibaca", style = MaterialTheme.typography.titleMedium, color = LocalPanel.current.ink)
                            Text(s.message, style = MaterialTheme.typography.bodyMedium, color = LocalPanel.current.ink2, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
                            PanelButton("Coba lagi", vm::reset, compact = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Start(vm: IntakeViewModel, pick: () -> Unit) {
    val panel = LocalPanel.current
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    Column {
        SectionHeader("Banyak laporan: bagikan chat grupnya")
        PanelCard {
            Column(Modifier.padding(15.dp)) {
                listOf("Buka grupnya di WhatsApp.", "Ketuk ⋮, Lainnya, lalu Ekspor chat.", "Pilih Tanpa media, lalu pilih MessageVault.").forEachIndexed { i, line ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text("${i + 1}", style = PlateNumber, color = panel.accentText, modifier = Modifier.width(26.dp))
                        Text(line, style = MaterialTheme.typography.bodyLarge, color = panel.ink)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    PanelButton("Buka WhatsApp", { ListenerControl.openApp(context, MonitoredApps.WHATSAPP) || ListenerControl.openApp(context, MonitoredApps.WHATSAPP_BUSINESS) }, compact = true)
                    PanelButton("Pilih filenya", pick, kind = ButtonKind.OUTLINE, compact = true)
                }
            }
        }
        SectionHeader("Beberapa pesan saja: tempel")
        PanelCard {
            Column(Modifier.padding(15.dp)) {
                Text("Di WhatsApp, tekan lama pesannya, pilih yang lain bila perlu, lalu Salin. Nama dan jamnya ikut terbaca bila yang disalin lebih dari satu pesan.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, placeholder = { Text("Tempel pesannya di sini") }, minLines = 3, maxLines = 10,
                    shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().testTag("tempel_teks")
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (text.isBlank()) PanelButton("Tempel", { text = clipboardText(context) }, kind = ButtonKind.OUTLINE, compact = true)
                    else PanelButton("Baca pesannya", { vm.paste(text) }, compact = true, modifier = Modifier.testTag("tempel_baca"))
                }
            }
        }
    }
}

private fun clipboardText(context: Context): String {
    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return ""
    return if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context).toString()
}

@Composable
private fun Working(text: String) {
    val panel = LocalPanel.current
    Column(Modifier.fillMaxWidth().padding(vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = panel.accent, modifier = Modifier.size(36.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = panel.ink2, modifier = Modifier.padding(top = 16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Ready(vm: IntakeViewModel, ready: IntakeViewModel.Step.Ready, navigator: Navigator) {
    val panel = LocalPanel.current
    val group by vm.group.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val draft = ready.draft
    val now = System.currentTimeMillis()
    var title by rememberSaveable { mutableStateOf(draft.title ?: "") }
    val count = if (ready.source == null) draft.chat.messages.size else draft.messagesSince(now - range.windowMs(now))
    Column {
        SectionHeader("Dari grup mana?")
        PanelCard {
            Column(Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
                // Yang disarankan paling atas: grup yang dikenali, atau grup baru bila nama di berkasnya belum ada. Lalu yang sudah dibaca.
                val known = (listOfNotNull(draft.group) + draft.groups.sortedByDescending { it.selected }).distinctBy { it.conversationId }.take(8)
                val choices: List<BdGroupChoice?> = if (draft.group == null && draft.title != null) listOf(null) + known else known + null
                choices.forEachIndexed { i, g ->
                    if (i > 0) HorizontalDivider(color = panel.line, modifier = Modifier.padding(horizontal = 10.dp))
                    GroupChoice(
                        g?.title ?: draft.title?.let { "Grup baru: $it" } ?: "Grup lain", if (g?.selected == true) "sudah dibaca otomatis" else null,
                        group?.conversationId == g?.conversationId
                    ) { vm.group.value = g }
                }
            }
        }
        if (group == null && draft.title == null) {
            OutlinedTextField(
                value = title, onValueChange = { title = it }, placeholder = { Text("Nama grupnya") }, singleLine = true, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("nama_grup")
            )
        }
        if (ready.source != null) {
            SectionHeader("Pesan sejak kapan?")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in IntakeRange.entries) FilterPill(r.label, draft.messagesSince(now - r.windowMs(now)), r == range, { vm.range.value = r })
            }
        }
        Spacer(Modifier.height(20.dp))
        PanelButton(
            if (count == 0) "Tidak ada pesan di rentang ini" else "Masukkan $count pesan", { vm.save(title) },
            enabled = count > 0 && (group != null || title.isNotBlank()), modifier = Modifier.fillMaxWidth().testTag("masukkan")
        )
        Text(
            "Hanya laporannya yang masuk ke Laporan; sisanya disaring seperti biasa.",
            style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, top = 9.dp)
        )
        Spacer(Modifier.height(14.dp))
        PanelButton(if (ready.source != null) "Arsipkan seluruh riwayat chat ini" else "Simpan ke arsip pesan saja", {
            navigator.back()
            vm.archiveOnly(ready)
        }, kind = ButtonKind.QUIET, compact = true)
    }
}

@Composable
private fun GroupChoice(title: String, note: String?, selected: Boolean, onClick: () -> Unit) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
    }
}

@Composable
private fun Done(result: ReportIntake.Result, navigator: Navigator, onAgain: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("hasil_ambil")) {
        Column(Modifier.padding(18.dp)) {
            Text(Format.number(result.reports), style = MaterialTheme.typography.displayMedium, color = if (result.reports > 0) panel.rfu.text else panel.ink)
            Text(if (result.reports > 0) "laporan baru dari ${result.group}" else "laporan baru. Semua laporan di ${result.group} sudah pernah masuk, atau pesannya bukan laporan.", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text("${Format.number(result.read)} pesan diperiksa. Grup ini sekarang dibaca otomatis.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PanelButton("Buka Laporan", { navigator.reports(BdTab.SEMUA.name, leave = true) }, compact = true)
                PanelButton("Ambil lagi", onAgain, kind = ButtonKind.OUTLINE, compact = true)
            }
        }
    }
}
