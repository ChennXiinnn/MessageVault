package com.messagevault.app.ui.screens.reader

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.messagevault.app.core.reader.ReaderFix
import com.messagevault.app.core.reader.ReaderHealth
import com.messagevault.app.core.reader.ReaderIssue
import com.messagevault.app.core.reader.ReaderReport
import com.messagevault.app.data.repo.ReaderGroup
import com.messagevault.app.data.repo.SharedSkill
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.service.ReaderState
import com.messagevault.app.service.ReadingProbe
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Tes baca yang sedang atau sudah jalan. */
sealed interface TestState {
    data object Idle : TestState
    data class Running(val step: Int) : TestState
    data class Done(val results: List<ReadingProbe.Result>) : TestState {
        val hidden: Boolean get() = results.any { it.outcome == ReadingProbe.Outcome.HIDDEN }
        val missed: Boolean get() = results.any { it.outcome == ReadingProbe.Outcome.MISSED }
        val ok: Boolean get() = !hidden && !missed
    }
}

/** Dipakai halaman Pembaca, "4 langkah", dan petunjuk setelannya. */
class ReaderViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<ReaderState?> = container.reader.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val groups: StateFlow<List<ReaderGroup>?> = container.bd.observeReaderGroups().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val settings: StateFlow<AppSettings?> = container.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val busy = MutableStateFlow(false)
    val test = MutableStateFlow<TestState>(TestState.Idle)

    /** Grup yang dibaca di HP pengirim aplikasi ini dan belum dipilih di sini. */
    val suggested: StateFlow<List<String>> = container.sharing.received.map { (it as? SharedSkill.Applied)?.groups.orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun refresh() = container.reader.refresh()

    fun runTest() {
        if (test.value is TestState.Running) return
        test.value = TestState.Running(0)
        viewModelScope.launch {
            try {
                val results = container.readingProbe.run { sample -> test.value = TestState.Running(sample.ordinal) }
                container.diagnostics.recordReadTest(System.currentTimeMillis(), results.count { it.outcome == ReadingProbe.Outcome.HIDDEN })
                test.value = TestState.Done(results)
            } catch (e: Exception) {
                test.value = TestState.Idle
                _events.emit("Tes baca gagal: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun change(block: suspend () -> String) {
        container.saveScope.launch {
            busy.value = true
            try {
                _events.emit(block())
            } catch (e: Exception) {
                _events.emit(e.message ?: "Gagal mengubah pilihan grup.")
            } finally {
                busy.value = false
            }
        }
    }

    fun setGroup(group: ReaderGroup, selected: Boolean) = change {
        val n = container.bd.setGroupSelected(group.conversationId, selected)
        if (selected) {
            askSetting()
            "\"${group.title}\" dibaca. $n pesan terakhirnya langsung dipilah."
        } else {
            group.twins.forEach { container.bd.setGroupSelected(it, false) }
            "\"${group.title}\" tidak dibaca lagi. Laporannya dihapus; arsip pesannya tetap ada."
        }
    }

    /** Grup yang belum muncul di daftar karena belum ada notifikasinya. */
    fun addGroup(name: String) = change {
        val known = container.bd.addGroupByName(name)
        askSetting()
        if (known) "\"${name.trim()}\" dibaca." else "\"${name.trim()}\" dibaca begitu ada pesan baru."
    }

    fun addSuggested(name: String) = change {
        container.bd.addGroupByName(name)
        container.sharing.chose(name)
        askSetting()
        "\"$name\" dibaca begitu ada pesan baru."
    }

    /** Setelan "Semua" di WhatsApp berlaku per grup, jadi ditanyakan lagi tiap ada grup baru yang dibaca. */
    private suspend fun askSetting() = container.settings.setGroupsSetToAll(false)

    fun setGroupsSetToAll() {
        container.saveScope.launch { container.settings.setGroupsSetToAll(true) }
    }

    fun copySummary() = change {
        val text = container.reader.summary(groups.value ?: groups.filterNotNull().first())
        container.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ringkasan pembaca", text))
        "Ringkasan disalin. Tidak ada isi pesan atau nama di dalamnya."
    }

    /** Semua grup yang ada dan grup baru dibaca; chat pribadi tidak pernah ikut. */
    fun setAllGroups(enabled: Boolean) = change {
        val n = container.bd.setAllGroups(enabled)
        if (enabled) askSetting()
        when {
            !enabled -> "Grup baru tidak lagi dibaca otomatis. Grup yang sudah menyala tetap dibaca."
            n > 0 -> "Semua grup dibaca, $n grup ditambahkan. Grup baru ikut otomatis."
            else -> "Semua grup dibaca. Grup baru ikut otomatis."
        }
    }

    fun finishSetup() {
        container.saveScope.launch { container.settings.setSetupDone(true) }
    }
}

/** Menjalankan satu perbaikan dari [ReaderHealth]. Izin sensitif selalu dijelaskan dulu di halamannya sendiri. */
@Composable
fun rememberReaderFixer(navigator: Navigator): (ReaderFix) -> Unit {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    fun openAlertSettings() {
        container.appLock.allowExternalTrip()
        ListenerControl.openAppNotificationSettings(context, context.packageName)
    }
    val alerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        container.reader.refresh()
        // Pernah ditolak: Android tidak menampilkan pertanyaannya lagi, jadi halamannya yang dibuka.
        if (!granted) openAlertSettings()
    }
    return { fix ->
        when (fix) {
            ReaderFix.OPEN_PERMISSION -> navigator.open(Routes.PERMISSION)
            ReaderFix.RESUME -> container.appScope.launch { container.settings.setArchivingEnabled(true) }
            ReaderFix.RECONNECT -> {
                ListenerControl.forceRebind(context)
                container.reader.refresh()
            }
            ReaderFix.CHOOSE_GROUPS -> navigator.open(Routes.READER)
            ReaderFix.UNHIDE -> navigator.open(Routes.READER_HIDDEN)
            ReaderFix.NOTIFY_ALL -> navigator.open(Routes.READER_ALL)
            ReaderFix.ALERTS -> if (needsPostPermission(context)) alerts.launch(Manifest.permission.POST_NOTIFICATIONS) else openAlertSettings()
            ReaderFix.CHECK -> navigator.open(Routes.guide("silent_group"))
            ReaderFix.BATTERY -> {
                container.appLock.allowExternalTrip()
                ListenerControl.openBatterySettings(context)
            }
        }
    }
}

/** Keadaan pembaca dalam satu kartu: hijau dan ringkas bila baik, atau penyebab dan satu tombol perbaikannya. */
@Composable
fun ReaderStrip(state: ReaderState?, navigator: Navigator, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    val fixer = rememberReaderFixer(navigator)
    val report = state?.report
    // Penghemat baterai belum tentu mengganggu, dan tanpa kabar pun laporannya tetap masuk: pembacanya ditulis sedang bekerja, sarannya di bawahnya.
    val advice = state?.problems?.filter { it.issue?.advice == true }.orEmpty()
    if (report == null || report.ok || report.issue?.advice == true) {
        val good = state?.let { ReaderHealth.healthy(it.facts) }
        PanelCard(modifier.testTag("pembaca"), onClick = { navigator.open(Routes.READER) }) {
            Column {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Lamp(panel.rfu.lamp, size = 11.dp, on = good != null)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(good?.title ?: "Memeriksa pembaca…", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                        if (good != null) Text(good.message, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
                }
                for (a in advice) {
                    val battery = a.issue == ReaderIssue.BATTERY
                    HorizontalDivider(color = panel.line)
                    Row(Modifier.padding(start = 38.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (battery) "Penghemat baterai bisa menghentikannya" else "Belum boleh mengabari laporan baru",
                            style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.weight(1f)
                        )
                        PanelButton(a.fix?.label.orEmpty(), { a.fix?.let(fixer) }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.testTag("perbaiki_${a.issue?.name}"))
                    }
                }
            }
        }
    } else ProblemCard(report, fixer, modifier.testTag("pembaca"), more = (state.problems.size - 1).coerceAtLeast(0)) { navigator.open(Routes.READER) }
}

@Composable
fun ProblemCard(report: ReaderReport, onFix: (ReaderFix) -> Unit, modifier: Modifier = Modifier, more: Int = 0, onOpen: (() -> Unit)? = null) {
    val panel = LocalPanel.current
    PanelCard(modifier, highlighted = report.blocking, onClick = onOpen) {
        Column(Modifier.padding(15.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Lamp((if (report.blocking) panel.bd else panel.continued).lamp, Modifier.padding(top = 6.dp), size = 11.dp)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(report.title, style = MaterialTheme.typography.titleMedium, color = panel.ink)
                    Text(report.message, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp))
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        report.fix?.let { fix -> PanelButton(fix.label, { onFix(fix) }, kind = if (report.blocking) ButtonKind.PRIMARY else ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("perbaiki_${report.issue?.name}")) }
                        if (more > 0) Text("$more hal lain", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(start = if (report.fix != null) 12.dp else 0.dp))
                    }
                }
            }
        }
    }
}

/**
 * Tes baca: tiga contoh laporan dikirim aplikasi ini ke dirinya sendiri lewat notifikasi, lalu dibaca lagi. Dengan begitu
 * penyembunyian isi oleh Android ketahuan di HP ini juga.
 */
@Composable
fun ReadTestCard(vm: ReaderViewModel, test: TestState, navigator: Navigator, enabled: Boolean, modifier: Modifier = Modifier, showUnhide: Boolean = true) {
    val panel = LocalPanel.current
    val start = rememberTestStarter(vm)
    PanelCard(modifier) {
        Column(Modifier.padding(15.dp)) {
            when (test) {
                is TestState.Idle -> Text(
                    "Aplikasi mengirim tiga contoh laporan ke dirinya sendiri lewat notifikasi, lalu membacanya. Contohnya tidak masuk ke Cek laporan.",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2
                )
                is TestState.Running -> ReadingProbe.Sample.entries.forEachIndexed { i, s ->
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (i == test.step) CircularProgressIndicator(Modifier.size(18.dp), color = panel.accent, strokeWidth = 2.dp) else Lamp(panel.ink3, Modifier.padding(5.dp), size = 8.dp, on = i < test.step)
                        Spacer(Modifier.width(12.dp))
                        Text(s.title, style = MaterialTheme.typography.bodyMedium, color = if (i <= test.step) panel.ink else panel.ink3)
                    }
                }
                is TestState.Done -> {
                    Text(
                        when {
                            test.ok -> "Semua contoh terbaca. Laporan di grup juga akan terbaca."
                            test.hidden -> "Android menyembunyikan isi contoh ini, jadi laporan sejenisnya juga tidak terbaca."
                            else -> "Contohnya tidak sampai ke pembaca. Periksa izinnya, lalu coba lagi."
                        },
                        style = MaterialTheme.typography.titleSmall, color = panel.ink, modifier = Modifier.padding(bottom = 6.dp).testTag("hasil_tes")
                    )
                    for (r in test.results) Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                        val (icon, tone) = when (r.outcome) {
                            ReadingProbe.Outcome.READ -> Icons.Rounded.Check to panel.rfu.text
                            ReadingProbe.Outcome.HIDDEN -> Icons.Rounded.VisibilityOff to panel.bd.text
                            ReadingProbe.Outcome.MISSED -> Icons.Rounded.Close to panel.bd.text
                        }
                        Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.padding(top = 1.dp).size(19.dp))
                        Spacer(Modifier.width(11.dp))
                        Column {
                            Text(r.sample.title, style = MaterialTheme.typography.bodyMedium, color = panel.ink)
                            Text(
                                when (r.outcome) {
                                    ReadingProbe.Outcome.READ -> r.reading?.let { "Dibaca: $it" } ?: "Teksnya sampai utuh"
                                    ReadingProbe.Outcome.HIDDEN -> "Isinya disembunyikan Android"
                                    ReadingProbe.Outcome.MISSED -> "Tidak sampai dalam 6 detik"
                                },
                                style = MaterialTheme.typography.bodySmall, color = panel.ink2
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                val hidden = (test as? TestState.Done)?.hidden == true && showUnhide
                if (hidden) PanelButton("Cara membukanya", { navigator.open(Routes.READER_HIDDEN) }, compact = true)
                PanelButton(
                    if (test is TestState.Done) "Tes lagi" else if (test is TestState.Running) "Sedang dites…" else "Tes baca", start,
                    kind = if (hidden || test is TestState.Done) ButtonKind.OUTLINE else ButtonKind.PRIMARY, compact = true, enabled = enabled && test !is TestState.Running, modifier = Modifier.testTag("tes_baca")
                )
            }
            if (!enabled) Text("Nyalakan izin membaca notifikasi dulu.", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Contohnya dikirim sebagai notifikasi, jadi di Android 13+ izin menampilkan notifikasi diminta tepat saat tombolnya ditekan. */
@Composable
fun rememberTestStarter(vm: ReaderViewModel): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) vm.runTest() }
    val context = LocalContext.current
    return { if (needsPostPermission(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.runTest() }
}

/** Android 13+: menampilkan notifikasi perlu izin tersendiri. */
fun needsPostPermission(context: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED

/** Memilih grup yang belum pernah mengirim notifikasi, lewat namanya. */
@Composable
private fun AddGroup(vm: ReaderViewModel, busy: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    if (!open) {
        PanelButton("Grup lain, tulis namanya", { open = true }, kind = ButtonKind.QUIET, compact = true, modifier = Modifier.padding(vertical = 4.dp).testTag("tambah_grup"))
        return
    }
    Column(Modifier.padding(vertical = 10.dp)) {
        OutlinedTextField(
            value = name, onValueChange = { name = it }, label = { Text("Nama grup, sama seperti di WhatsApp") }, singleLine = true,
            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().testTag("nama_grup")
        )
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            PanelButton(
                "Baca grup ini",
                {
                    vm.addGroup(name)
                    name = ""
                    open = false
                },
                enabled = !busy && name.isNotBlank(), compact = true, modifier = Modifier.testTag("tambah_grup_ok")
            )
            PanelButton("Batal", { open = false }, kind = ButtonKind.QUIET, compact = true)
        }
    }
}

/** "Semua grup" dan daftar grup dengan jumlah pesan yang terbaca dan yang disembunyikan. */
@Composable
fun GroupsCard(vm: ReaderViewModel, groups: List<ReaderGroup>?, settings: AppSettings?, busy: Boolean, modifier: Modifier = Modifier, limit: Int = Int.MAX_VALUE) {
    val panel = LocalPanel.current
    var confirmAll by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<ReaderGroup?>(null) }
    val suggested by vm.suggested.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    PanelCard(modifier) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 5.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Baca semua grup", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                    Text("Termasuk grup baru. Chat pribadi tidak pernah dibaca.", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                }
                Spacer(Modifier.width(10.dp))
                Switch(checked = settings?.bdAllGroups == true, enabled = !busy && settings != null, onCheckedChange = { on -> if (on) confirmAll = true else vm.setAllGroups(false) }, modifier = Modifier.testTag("semua_grup"))
            }
            for (g in groups.orEmpty().take(limit)) {
                HorizontalDivider(color = panel.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.title, style = MaterialTheme.typography.bodyLarge, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                g.waiting && g.selected -> "Dibaca begitu ada pesan pertamanya. Namanya harus sama dengan di WhatsApp."
                                g.lastAt <= 0 -> "Belum ada pesan"
                                g.read == 0 && g.hidden == 0 -> "Pesan terakhir ${ReaderHealth.ago(now - g.lastAt)}"
                                else -> "${g.read} pesan dari ${g.senders} orang dalam 24 jam, terakhir ${ReaderHealth.ago(now - g.lastAt)}"
                            },
                            style = MaterialTheme.typography.bodySmall, color = panel.ink2
                        )
                        if (g.hidden > 0) Text("${g.hidden} pesan disembunyikan Android", style = MaterialTheme.typography.bodySmall, color = panel.bd.text)
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(checked = g.selected, enabled = !busy, onCheckedChange = { on -> if (on) vm.setGroup(g, true) else release = g }, modifier = Modifier.testTag("grup_${g.conversationId}"))
                }
            }
            for (name in suggested) {
                HorizontalDivider(color = panel.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("saran_grup"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge, color = panel.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Dibaca di HP pengirim aplikasi ini", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    }
                    Spacer(Modifier.width(10.dp))
                    PanelButton("Baca", { vm.addSuggested(name) }, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy)
                }
            }
            if (groups != null && groups.isEmpty() && suggested.isEmpty()) {
                HorizontalDivider(color = panel.line)
                Text(
                    "Belum ada grup yang dikenali. Nama grup muncul di sini begitu ada notifikasinya, atau tulis namanya sekarang.",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(vertical = 12.dp)
                )
            }
            HorizontalDivider(color = panel.line)
            AddGroup(vm, busy)
        }
    }
    if (confirmAll) ConfirmDialog(
        title = "Baca semua grup?",
        message = "Pesan dari semua grup WhatsApp di HP ini dipilah untuk mencari laporan, termasuk grup keluarga atau grup lain di luar pekerjaan. " +
            "Semuanya tetap di HP ini. Grup yang tidak perlu bisa dimatikan satu per satu.",
        confirmLabel = "Baca semua",
        onConfirm = {
            confirmAll = false
            vm.setAllGroups(true)
        },
        onDismiss = { confirmAll = false }
    )
    release?.let { g ->
        ConfirmDialog(
            title = "Berhenti membaca \"${g.title}\"?",
            message = "Laporan dari grup ini dihapus dari halaman Cek laporan. Arsip pesannya tetap ada.",
            confirmLabel = "Berhenti",
            onConfirm = {
                release = null
                vm.setGroup(g, false)
            },
            onDismiss = { release = null }
        )
    }
}
