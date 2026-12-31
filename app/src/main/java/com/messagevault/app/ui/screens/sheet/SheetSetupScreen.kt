package com.messagevault.app.ui.screens.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.sheet.SheetSetup
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.SheetLearned
import com.messagevault.app.data.sheet.SheetState
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.screens.bd.MessageEvents
import com.messagevault.app.ui.theme.LocalPanel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SheetSetupViewModel(private val container: AppContainer) : ViewModel() {
    private val checker = container.sheet
    val state: StateFlow<SheetState> = checker.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SheetState())
    val learned: StateFlow<SheetLearned?> = container.knowledge.state.map { (it as? KnowledgeStore.State.Ready)?.sheet }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val shiftCheck: StateFlow<Boolean> = container.settings.settings.map { it.shiftCheckEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        container.knowledge.prepare(advice = false)
        viewModelScope.launch { if (checker.refresh()) Unit }
    }

    private fun run(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        container.saveScope.launch {
            try {
                block()
            } catch (e: Exception) {
                error.value = "Gagal: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy.value = false
            }
        }
    }

    fun save(link: String, byMonth: Boolean, tab: String, units: String?) = run {
        error.value = null
        error.value = checker.save(link, byMonth, tab, units)
        if (error.value == null) _events.emit("Tersimpan. Berlaku juga di website.")
    }

    fun setShiftCheck(on: Boolean) {
        container.saveScope.launch { container.settings.setShiftCheck(on) }
    }

    fun learnNow() = run {
        val n = checker.learn(force = true)
        _events.emit(if (n == null) "Belum bisa mengambil barisnya. Coba lagi nanti." else if (n == 0) "Tidak ada baris yang baru." else "${Format.number(n)} baris dipelajari.")
    }
}

/** Link dan tab Google Sheet yang dibaca, keadaan jembatannya, dan yang sudah dipelajari dari sana. */
@Composable
fun SheetSetupScreen(navigator: Navigator) {
    val vm = vaultViewModel { SheetSetupViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val learned by vm.learned.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val shift by vm.shiftCheck.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    MessageEvents(vm.events, snackbar)
    VaultScaffold(title = "Pengaturan sheet", subtitle = "Berlaku di HP dan di website", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        val setup = state.check?.setup
        LazyColumn(Modifier.padding(padding).imePadding().testTag("atur_sheet"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            if (setup == null) {
                item { Text(if (state.trouble != null) "${state.trouble!!.title}. ${state.trouble!!.help}" else "Memuat…", style = MaterialTheme.typography.bodyLarge, color = LocalPanel.current.ink2, modifier = Modifier.padding(vertical = 18.dp)) }
                return@LazyColumn
            }
            item(key = "link") { LinkCard(setup, busy, error, vm::save) }
            item(key = "jembatan-judul") { SectionHeader("Jembatan ke Google Sheet") }
            item(key = "jembatan") { Bridge(setup) }
            item(key = "shift-judul") { SectionHeader("Pemberitahuan") }
            item(key = "shift") { ShiftCard(shift, vm::setShiftCheck) }
            item(key = "belajar-judul") { SectionHeader("Yang dipelajari asisten") }
            item(key = "belajar") { Learned(learned, busy, vm::learnNow) }
        }
    }
}

@Composable
private fun LinkCard(setup: SheetSetup, busy: Boolean, error: String?, onSave: (String, Boolean, String, String?) -> Unit) {
    val panel = LocalPanel.current
    val focus = LocalFocusManager.current
    var link by rememberSaveable(setup.link) { mutableStateOf(setup.link) }
    var byMonth by rememberSaveable(setup.byMonth) { mutableStateOf(setup.byMonth) }
    var tab by rememberSaveable(setup.tab) { mutableStateOf(setup.tab) }
    var units by rememberSaveable(setup.units?.link) { mutableStateOf(setup.units?.link.orEmpty()) }
    PanelCard {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Google Sheet yang dibaca", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            OutlinedTextField(
                link, { link = it }, label = { Text("Link Google Sheet Base Control") }, placeholder = { Text("https://docs.google.com/spreadsheets/d/…") }, maxLines = 3, isError = error != null,
                supportingText = error?.let { { Text(it, modifier = Modifier.testTag("atur_galat")) } }, modifier = Modifier.fillMaxWidth().testTag("atur_link"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)
            )
            Column(Modifier.selectableGroup()) {
                val reading = setup.reading.joinToString(" dan ")
                Choice(
                    "Otomatis ikut nama bulan", if (setup.byMonth && reading.isNotEmpty()) "Sekarang membaca $reading. Bulan depan berganti sendiri." else "Bulan ini mencari tab ${setup.month}, bulan depan berganti sendiri.",
                    byMonth, "atur_bulan"
                ) { byMonth = true }
                Choice("Selalu tab ini", "Pakai ini bila nama tabnya bukan nama bulan.", !byMonth, "atur_tetap") { byMonth = false }
            }
            if (!byMonth) {
                if (setup.tabs.isEmpty()) OutlinedTextField(tab, { tab = it }, label = { Text("Nama tab") }, placeholder = { Text("Contoh DESEMBER") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("atur_tab"))
                else TabPicker(setup.tabs, tab) { tab = it }
            }
            if (setup.units != null) OutlinedTextField(
                units, { units = it }, label = { Text("Link file UPDATE UNIT (boleh kosong)") }, placeholder = { Text("https://docs.google.com/spreadsheets/d/…") }, maxLines = 3,
                supportingText = { Text("Yang dibaca hanya unit STANDBY, lokasi, dan pembagian laporannya.") }, modifier = Modifier.fillMaxWidth().testTag("atur_uu"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)
            )
            PanelButton(
                if (busy) "Menyimpan…" else "Simpan",
                {
                    focus.clearFocus()
                    onSave(link, byMonth, tab, units.takeIf { setup.units != null && it.trim() != setup.units.link })
                },
                enabled = !busy && link.isNotBlank() && (byMonth || tab.isNotBlank()), modifier = Modifier.fillMaxWidth().testTag("atur_simpan")
            )
            if (setup.changedAt > 0 && setup.by.isNotEmpty()) Text("Terakhir diatur ${setup.by}, ${Format.clockDay(setup.changedAt)}.", style = MaterialTheme.typography.bodySmall, color = panel.ink3)
        }
    }
}

@Composable
private fun Choice(title: String, note: String, on: Boolean, tag: String, onClick: () -> Unit) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onClick).testTag(tag).padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        RadioButton(selected = on, onClick = null, modifier = Modifier.padding(top = 2.dp, end = 11.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
            Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
    }
}

@Composable
private fun TabPicker(tabs: List<String>, tab: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Tab yang disimpan sudah tidak ada di berkasnya: tetap ditampilkan, supaya terlihat kenapa tidak terbaca.
    LaunchedEffect(tabs) { if (tab.isEmpty() && tabs.size == 1) onPick(tabs[0]) }
    Box {
        PanelButton(tab.ifEmpty { "Pilih tab" }, { open = true }, kind = ButtonKind.OUTLINE, modifier = Modifier.fillMaxWidth().testTag("atur_pilih_tab"))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (t in tabs) DropdownMenuItem(text = { Text(t) }, onClick = {
                onPick(t)
                open = false
            }, modifier = Modifier.testTag("tab_$t"))
        }
    }
}

@Composable
private fun ShiftCard(on: Boolean, onChange: (Boolean) -> Unit) {
    val panel = LocalPanel.current
    PanelCard {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ringkasan sebelum ganti shift", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text("Pukul 06.30 dan 18.30: unit mana yang masih harus dibereskan dan kenapa. Tidak ada kabar bila semuanya sudah cocok.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.testTag("atur_shift"))
        }
    }
}

@Composable
private fun Bridge(setup: SheetSetup) {
    val panel = LocalPanel.current
    val on = setup.bridgeReadAt > 0 && setup.error.isEmpty()
    PanelCard(Modifier.testTag("atur_jembatan")) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
            Lamp(if (on) panel.rfu.lamp else panel.continued.lamp, Modifier.padding(top = 5.dp), size = 11.dp, on = setup.bridgeMade)
            Spacer(Modifier.width(13.dp))
            Column {
                Text(if (setup.error.isNotEmpty()) setup.error else if (on) "Tersambung" else if (setup.bridgeMade) "Menunggu jembatannya dijalankan" else "Belum dipasang", style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text(
                    if (on) "Terakhir terbaca ${Format.clockDay(setup.bridgeReadAt)}. Perubahan di sheet sampai di sini dalam satu atau dua menit."
                    else "Sheet ini tidak dibuka untuk umum, jadi yang membacanya skrip kecil di akun Google Anda. Dipasang sekali dari komputer: buka website, menu Cek laporan, lalu Pengaturan.",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp)
                )
                setup.units?.takeIf { it.link.isNotEmpty() && on }?.let { u ->
                    Text(
                        if (u.error.isNotEmpty()) "File UPDATE UNIT belum terbaca: ${u.error}." else if (u.oldBridge) "Kode jembatannya perlu diperbarui sekali supaya unit STANDBY terbaca. Caranya ada di website, menu Cek laporan, lalu Pengaturan."
                        else if (u.readAt > 0) "UPDATE UNIT terbaca ${Format.clockDay(u.readAt)}, ${u.standby} unit STANDBY." else "File UPDATE UNIT dibaca dalam beberapa menit.",
                        style = MaterialTheme.typography.bodyMedium, color = if (u.error.isNotEmpty() || u.oldBridge) panel.continued.text else panel.ink2, modifier = Modifier.padding(top = 6.dp).testTag("atur_uu_keadaan")
                    )
                }
                Text("Jembatannya hanya bisa membaca. Google Sheet tidak pernah ditulis dari website maupun HP.", style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Learned(learned: SheetLearned?, busy: Boolean, onLearn: () -> Unit) {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("atur_belajar")) {
        Column(Modifier.padding(15.dp)) {
            Text(
                if (learned == null) "Belum ada baris yang dipelajari" else "${Format.number(learned.rows)} baris, ${Format.number(learned.units)} unit" + if (learned.people > 0) ", ${Format.number(learned.people)} karyawan" else "",
                style = MaterialTheme.typography.titleSmall, color = panel.ink
            )
            Text(
                "Baris baru diambil sendiri tiap setengah jam: komponen untuk masalah yang sama, HM dan lokasi terakhir, serta unit dan karyawan baru. Pesan grup yang tadinya diragukan, tetapi barisnya ada di sheet, langsung dijadikan laporan dan diingat." +
                    (learned?.let { " Terakhir ${Format.clockDay(it.at)}." } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp)
            )
            PanelButton(if (busy) "Mengambil…" else "Pelajari sekarang", onLearn, kind = ButtonKind.OUTLINE, compact = true, enabled = !busy, modifier = Modifier.testTag("atur_pelajari"))
        }
    }
}
