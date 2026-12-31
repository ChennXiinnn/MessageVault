package com.messagevault.app.ui.screens.send

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.send.SendLine
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.core.send.SendRetry
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.send.SentMark
import com.messagevault.app.data.send.SendState
import com.messagevault.app.service.SendNotice
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.PasswordField
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.bd.MessageEvents
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SendPage(
    val send: SendState = SendState(),
    val groups: Int = 0,
    /** Laporan yang sampai dalam 24 jam terakhir. */
    val delivered: Int = 0,
    /** Alasan server menolak laporan dua hari terakhir; laporannya masih perlu disalin sendiri. */
    val refused: List<String> = emptyList(),
    /** Ajakan menyambungkan di Beranda disembunyikan. */
    val hintHidden: Boolean = true
) {
    val line: SendLine? get() = if (!send.loaded) null else SendLine.of(send.link, send.waiting, delivered, refused.size, groups, hintHidden, Format::clockDay)
}

class SendViewModel(private val container: AppContainer) : ViewModel() {
    private val sender = container.sender
    val page: StateFlow<SendPage> = combine(sender.state, container.send.marks, container.bd.observeGroupCount(), container.settings.settings) { send, marks, groups, settings ->
        val now = System.currentTimeMillis()
        SendPage(send, groups, marks.values.count { it.delivered && now - it.sentAt < DAY_MS }, refused(marks.values, now), settings.sendHintHidden)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SendPage())

    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()
    private val _sheetOpened = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sheetOpened: SharedFlow<Unit> = _sheetOpened.asSharedFlow()

    /** Satu permintaan ke server pada satu waktu. */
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

    /** [forSheet] = yang ditunggu pengguna isi sheetnya; sesudah HP ini boleh membacanya, halamannya langsung dibuka. */
    fun connect(address: String, id: String, password: String, forSheet: Boolean = false) = run {
        error.value = null
        error.value = sender.connect(address, id, password)
        if (error.value == null) {
            SendNotice.cancel(container.app)
            val allowed = container.send.link.value?.sheet == true
            if (allowed) container.saveScope.launch {
                container.sheet.refresh()
                container.book.refresh()
                container.sheet.learn(force = true)
            }
            if (forSheet && allowed) _sheetOpened.emit(Unit)
            else if (forSheet) _events.emit("Websitenya belum versi yang bisa membacakan sheet.")
        }
    }

    private fun refused(marks: Collection<SentMark>, now: Long): List<String> = marks.filter { now - it.messageAt < 2 * DAY_MS }.mapNotNull { it.refused }

    fun sendNow() = run {
        val trouble = sender.send(check = true)
        val left = refused(container.send.marks.value.values, System.currentTimeMillis()).size
        _events.emit(if (trouble != null) trouble.title + "." else if (left > 0) "$left laporan ditolak server, sisanya sudah sampai." else "Semua laporan sudah sampai.")
    }

    fun pause(on: Boolean) {
        container.saveScope.launch { sender.pause(on) }
    }

    fun includeCheck(on: Boolean) {
        container.saveScope.launch { sender.includeCheck(on) }
    }

    fun hideHint() {
        container.saveScope.launch { container.settings.setSendHintHidden(true) }
    }

    fun disconnect() = run {
        sender.disconnect()
        container.sheet.clear()
        container.book.clear()
        SendNotice.cancel(container.app)
        _events.emit("Diputuskan. Laporan kembali disalin sendiri.")
    }

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}

/** Satu kalimat keadaan kirimannya, untuk menu Lainnya. */
fun SendState.summary(): String = when {
    !loaded -> ""
    link == null -> "Belum tersambung: laporan belum muncul di website"
    link.paused -> "Dijeda"
    link.trouble != null -> link.trouble.title + if (waiting > 0) ", $waiting laporan menunggu" else ""
    link.lastOkAt > 0 -> "Tersambung, terakhir ${Format.clockDay(link.lastOkAt)}"
    else -> "Tersambung"
}

private fun PanelColors.lampOf(link: SendLink): Color = when {
    link.paused -> continued.lamp
    link.trouble == null -> rfu.lamp
    link.trouble.retry == SendRetry.SIGN_IN -> bd.lamp
    else -> continued.lamp
}

/** Kirim ke Base Control: menyambungkan HP ini ke alat di kantor, dengan persetujuan, dan melihat keadaannya. */
private val FROM_SHEET = setOf(Routes.SHEET_BOOK, Routes.SHEET, Routes.REPORTS)

@Composable
fun SendScreen(navigator: Navigator) {
    val vm = vaultViewModel { SendViewModel(it) }
    val page by vm.page.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    var leaving by remember { mutableStateOf(false) }
    MessageEvents(vm.events, snackbar)
    LaunchedEffect(vm) {
        vm.sheetOpened.collect {
            // Biasanya datang dari menu Laporan atau Cek laporan: kembali ke sana. Dari tempat lain, yang ditunggu pengguna isi sheetnya.
            navigator.back()
            if (navigator.current !in FROM_SHEET) navigator.go(Routes.SHEET_BOOK)
        }
    }
    // Dibuka dari menu Laporan atau Cek laporan: sesudah tersambung kembali ke sana.
    val fromSheet = remember { navigator.previous in FROM_SHEET }
    val link = page.send.link
    val listState = rememberLazyListState()
    // Sesudah tersambung, terputus, atau perlu masuk lagi, yang perlu dibaca ada di paling atas.
    LaunchedEffect(link == null, link?.trouble?.retry == SendRetry.SIGN_IN) { listState.scrollToItem(0) }

    VaultScaffold(title = "Kirim ke Base Control", subtitle = link?.host, onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).imePadding().testTag("kirim"), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            if (!page.send.loaded) return@LazyColumn
            if (link == null) {
                item(key = "pengantar") {
                    Text(
                        "Laporan yang masuk di HP ini langsung muncul di website Laporan BD dan alat Base Control di komputer, tanpa salin-tempel.",
                        style = MaterialTheme.typography.bodyLarge, color = panel.ink, modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 14.dp)
                    )
                }
                item(key = "isi") { WhatIsSent() }
                item(key = "masuk") {
                    Spacer(Modifier.height(12.dp))
                    SignInCard(null, busy, error, { address, id, password -> vm.connect(address, id, password, forSheet = fromSheet) })
                }
                if (page.groups == 0) item(key = "grup") { NoGroups(navigator) }
            } else {
                item(key = "keadaan") { StatusCard(page, link, busy, vm::sendNow) }
                if (link.trouble?.retry == SendRetry.SIGN_IN) item(key = "masuk-lagi") {
                    Spacer(Modifier.height(12.dp))
                    SignInCard(link, busy, error, { address, id, password -> vm.connect(address, id, password, forSheet = fromSheet) })
                } else if (!link.sheet) item(key = "masuk-sheet") {
                    Spacer(Modifier.height(12.dp))
                    SignInCard(link, busy, error, { address, id, password -> vm.connect(address, id, password, forSheet = true) }, forSheet = true)
                }
                if (page.groups == 0) item(key = "grup") { NoGroups(navigator) }
                item(key = "pilihan") {
                    Spacer(Modifier.height(12.dp))
                    PanelCard {
                        Column(Modifier.padding(horizontal = 15.dp, vertical = 5.dp)) {
                            Toggle("Jeda dulu", "Laporan tetap masuk di HP, tetapi tidak dikirim.", link.paused, "kirim_jeda", vm::pause)
                            HorizontalDivider(color = panel.line)
                            Toggle("Ikutkan yang perlu dicek", "Websitenya memastikan sekali lagi. Bila mati, dikirim sesudah Anda menjawab pertanyaannya di HP.", link.includeCheck, "kirim_cek", vm::includeCheck)
                        }
                    }
                }
                item(key = "isi-judul") { SectionHeader("Yang dikirim") }
                item(key = "isi") { WhatIsSent() }
                item(key = "putus") {
                    Spacer(Modifier.height(14.dp))
                    PanelButton("Putuskan", { leaving = true }, kind = ButtonKind.OUTLINE, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("kirim_putus"))
                }
            }
        }
    }

    if (leaving) ConfirmDialog(
        title = "Putuskan dari Base Control?",
        message = "Laporan baru tidak dikirim lagi dan kembali disalin sendiri. Yang sudah terkirim tetap ada di alat Base Control.",
        confirmLabel = "Putuskan",
        onConfirm = {
            leaving = false
            vm.disconnect()
        },
        onDismiss = { leaving = false }
    )
}

@Composable
private fun StatusCard(page: SendPage, link: SendLink, busy: Boolean, onSend: () -> Unit) {
    val panel = LocalPanel.current
    val send = page.send
    PanelCard(Modifier.testTag("kirim_keadaan"), highlighted = link.trouble?.retry == SendRetry.SIGN_IN && !link.paused) {
        Column(Modifier.padding(15.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Lamp(panel.lampOf(link), Modifier.padding(top = 6.dp), size = 11.dp)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    val trouble = link.trouble
                    Text(
                        when {
                            link.paused -> "Dijeda"
                            send.sending -> "Mengirim…"
                            trouble != null -> trouble.title
                            else -> "Tersambung"
                        },
                        style = MaterialTheme.typography.titleMedium, color = panel.ink, modifier = Modifier.testTag("kirim_judul")
                    )
                    Text(
                        when {
                            link.paused -> "Matikan jedanya untuk mengirim lagi. Laporan dua hari terakhir ikut menyusul."
                            trouble != null -> trouble.help + (link.detail?.let { " Kata server: $it." } ?: "")
                            else -> "Laporan baru langsung dikirim. Salin di HP hanya untuk cadangan."
                        },
                        style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = panel.line)
            Spacer(Modifier.height(8.dp))
            Fact("Akun", link.name.ifEmpty { link.user })
            Fact("Terakhir berhasil", if (link.lastOkAt > 0) Format.clockDay(link.lastOkAt) else "belum pernah")
            Fact("Terkirim 24 jam terakhir", "${page.delivered} laporan")
            if (send.waiting > 0) Fact("Menunggu terkirim", "${send.waiting} laporan")
            if (page.refused.isNotEmpty()) Fact("Ditolak server", "${page.refused.size} laporan (${page.refused.distinct().take(2).joinToString(", ")}). Salin sendiri.")
            if (link.expiresAt > 0 && link.trouble != SendTrouble.EXPIRED) Fact("Berlaku sampai", Format.dateTime(link.expiresAt))
            if (link.active) {
                Spacer(Modifier.height(10.dp))
                PanelButton(if (link.trouble == null) "Kirim sekarang" else "Cek lagi", onSend, enabled = !busy && !send.sending, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.testTag("kirim_sekarang"))
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = panel.ink, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/**
 * [again] = sambungan yang masa berlakunya habis: alamat dan ID-nya sudah diketahui, tinggal passwordnya. [forSheet] = masih tersambung, tetapi masuknya
 * sebelum ada Cek sheet, jadi izinnya diminta dengan masuk sekali lagi.
 */
@Composable
private fun SignInCard(again: SendLink?, busy: Boolean, error: String?, onConnect: (String, String, String) -> Unit, forSheet: Boolean = false) {
    val panel = LocalPanel.current
    var address by rememberSaveable { mutableStateOf(again?.address.orEmpty()) }
    var id by rememberSaveable { mutableStateOf(again?.user.orEmpty()) }
    // Password sengaja tidak ikut disimpan Android saat layarnya dibuat ulang.
    var password by remember { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(again != null) }
    val focus = LocalFocusManager.current
    PanelCard(Modifier.testTag("kirim_masuk")) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (again == null) "Masuk dengan akun Base Control" else if (forSheet) "Buka isi sheet di HP ini" else "Masuk lagi", style = MaterialTheme.typography.titleMedium, color = panel.ink)
            if (forSheet) Text(
                (if (again?.sheetAsked == true) "Websitenya belum versi yang bisa mencocokkan sheet. Sesudah versi barunya dipasang, masuk sekali lagi di sini. " else "") +
                    "Dengan masuk sekali lagi, HP ini juga boleh membaca isi sheet untuk menu Laporan, hasil Cek laporan, chat grup yang pernah dikirim, daftar unit, dan daftar karyawan dari websitenya, serta mengganti link sheet yang dibaca. Google Sheet-nya sendiri tidak dibuka dan tidak pernah ditulis dari HP.",
                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.testTag("kirim_untuk_sheet")
            )
            if (again == null) OutlinedTextField(
                address, { address = it }, label = { Text("Alamat server") }, placeholder = { Text("nama-server.workers.dev") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("kirim_alamat"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
            )
            OutlinedTextField(
                id, { id = it }, label = { Text("ID karyawan atau nomor HP") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("kirim_id"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next)
            )
            PasswordField(password, { password = it }, label = "Password", modifier = Modifier.testTag("kirim_password"))
            Text(
                (if (again == null) "Alamatnya sama dengan website Laporan BD yang Anda buka di browser. " else "") + "Password dipakai sekali untuk masuk dan tidak disimpan.",
                style = MaterialTheme.typography.bodySmall, color = panel.ink2
            )
            if (again == null) Row(
                Modifier.fillMaxWidth().toggleable(agreed, role = Role.Checkbox, onValueChange = { agreed = it }).testTag("kirim_setuju"), verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = agreed, onCheckedChange = null, modifier = Modifier.padding(end = 11.dp, top = 6.dp, bottom = 6.dp))
                Text("Saya setuju laporan dari grup yang saya pilih dikirim ke server ini, dan HP ini membaca isi sheet serta hasil Cek laporan dari sana.", style = MaterialTheme.typography.bodyMedium, color = panel.ink)
            }
            if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = panel.bd.text, modifier = Modifier.testTag("kirim_galat"))
            PanelButton(
                if (busy) "Menyambungkan…" else if (again == null) "Sambungkan" else "Masuk",
                {
                    // Papan ketiknya ditutup dulu, supaya jawabannya terlihat.
                    focus.clearFocus()
                    onConnect(address, id, password)
                    password = ""
                },
                enabled = !busy && agreed && address.isNotBlank() && id.isNotBlank() && password.isNotEmpty(), modifier = Modifier.fillMaxWidth().testTag("kirim_sambung")
            )
        }
    }
}

@Composable
private fun WhatIsSent() {
    val panel = LocalPanel.current
    PanelCard(Modifier.testTag("kirim_isi")) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Bullet(true, "Laporan dari grup yang Anda pilih: teksnya, jam, nama grup, dan nama pengirim seperti yang tampil di notifikasi (nomornya, bila belum ada di kontak).")
            Bullet(true, "Unit dan status yang dibaca asisten. Yang Anda betulkan atau hapus di HP ikut berubah di sana.")
            Bullet(true, "Juga yang masih perlu dicek dan yang sudah Anda salin, supaya tidak ada yang ketinggalan.")
            HorizontalDivider(color = panel.line)
            Bullet(false, "Obrolan, chat pribadi, dan grup lain tidak pernah dikirim.")
            Bullet(false, "Foto, arsip pesan, dan yang diajarkan ke asisten tetap di HP ini.")
            HorizontalDivider(color = panel.line)
            Text("Yang dibaca dari server itu: isi sheet untuk menu Laporan, hasil Cek laporan beserta chat grup yang pernah dikirim, serta baris sheet, daftar unit, dan daftar karyawan untuk bahan belajar asisten. Semuanya disimpan terenkripsi di HP ini.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
        }
    }
}

@Composable
private fun Bullet(yes: Boolean, text: String) {
    val panel = LocalPanel.current
    Row(verticalAlignment = Alignment.Top) {
        Icon(if (yes) Icons.Rounded.Check else Icons.Rounded.Close, contentDescription = if (yes) "Dikirim" else "Tidak dikirim", tint = if (yes) panel.rfu.text else panel.ink3, modifier = Modifier.padding(top = 1.dp).size(19.dp))
        Spacer(Modifier.width(11.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = panel.ink)
    }
}

@Composable
private fun NoGroups(navigator: Navigator) {
    val panel = LocalPanel.current
    PanelCard(Modifier.padding(top = 12.dp), highlighted = true, onClick = { navigator.open(Routes.READER) }) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Belum ada grup yang dipilih, jadi belum ada yang bisa dikirim. Pilih grupnya di Pembaca.", style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
        }
    }
}

@Composable
private fun Toggle(title: String, note: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).testTag(tag).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
            Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = null)
    }
}

/** Keadaan kirimannya di Beranda: tersambung, belum, dijeda, atau tertahan beserta sebabnya. */
@Composable
fun SendStrip(navigator: Navigator, modifier: Modifier = Modifier) {
    val vm = vaultViewModel { SendViewModel(it) }
    val page by vm.page.collectAsStateWithLifecycle()
    val line = page.line ?: return
    val panel = LocalPanel.current
    val tag = when (line.kind) {
        SendLine.Kind.NOT_LINKED -> "kirim_belum"
        SendLine.Kind.PAUSED -> "kirim_dijeda"
        SendLine.Kind.TROUBLE -> "kirim_masalah"
        SendLine.Kind.FINE -> "kirim_lancar"
    }
    PanelCard(modifier.testTag(tag), highlighted = line.tone == SendLine.Tone.BAD, onClick = { navigator.open(Routes.SEND) }) {
        Row(Modifier.padding(start = 14.dp, end = if (line.canHide) 2.dp else 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Lamp(
                when (line.tone) {
                    SendLine.Tone.BAD -> panel.bd.lamp
                    SendLine.Tone.WAIT -> panel.continued.lamp
                    else -> panel.rfu.lamp
                },
                size = 11.dp, on = line.tone != SendLine.Tone.OFF
            )
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(line.title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                Text(line.text, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
            }
            if (line.canHide) IconButton(onClick = vm::hideHint, modifier = Modifier.testTag("kirim_sembunyikan")) {
                Icon(Icons.Rounded.Close, contentDescription = "Sembunyikan", tint = panel.ink3, modifier = Modifier.size(18.dp))
            } else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
        }
    }
}
