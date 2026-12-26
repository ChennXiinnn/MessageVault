package com.messagevault.app.ui.screens.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.BuildConfig
import com.messagevault.app.core.BackupCrypto
import com.messagevault.app.data.repo.ShareContents
import com.messagevault.app.data.repo.ShareOptions
import com.messagevault.app.data.repo.SharedSkill
import com.messagevault.app.data.repo.SkillSharing
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.PasswordField
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PlateNumber
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class ShareAppViewModel(private val container: AppContainer) : ViewModel() {
    val contents = MutableStateFlow<ShareContents?>(null)
    val busy = MutableStateFlow(false)
    val progress: StateFlow<Float?> = container.sharing.progress

    /** Berkasnya sudah jadi: menu Bagikan dibuka oleh halamannya. */
    private val _ready = MutableSharedFlow<File>(extraBufferCapacity = 1)
    val ready: SharedFlow<File> = _ready.asSharedFlow()

    /** Kabar terakhirnya tetap tertulis di halaman: berkas sebesar ini ditulis cukup lama, jadi kabar yang lewat sekejap mudah terlewat. */
    val result = MutableStateFlow<Result?>(null)

    class Result(val text: String, val ok: Boolean)

    init {
        run("Gagal membaca isinya") { contents.value = container.sharing.contents() }
    }

    private fun run(failure: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            busy.value = true
            result.value = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                result.value = Result("$failure: ${e.message ?: e.javaClass.simpleName}", ok = false)
            } finally {
                busy.value = false
            }
        }
    }

    fun share(options: ShareOptions) = run("Gagal menyiapkan aplikasinya") { _ready.emit(container.sharing.build(options)) }

    fun save(uri: Uri, options: ShareOptions) = run("Gagal menyimpan") {
        val name = container.sharing.saveTo(uri, options)
        result.value = Result("Tersimpan${name?.let { " sebagai $it" }.orEmpty()}. Kirim berkasnya sebagai dokumen.", ok = true)
    }
}

/** Bagikan aplikasi: satu berkas berisi aplikasinya dan semua yang sudah diajarkan. Yang ikut selalu terlihat sebelum dikirim. */
@Composable
fun ShareAppScreen(navigator: Navigator) {
    val vm = vaultViewModel { ShareAppViewModel(it) }
    val contents by vm.contents.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val panel = LocalPanel.current
    var taught by rememberSaveable { mutableStateOf(true) }
    var knowledge by rememberSaveable { mutableStateOf(true) }
    var groups by rememberSaveable { mutableStateOf(true) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    val options = ShareOptions(taught, knowledge && contents?.knowledge != null, groups && contents?.groups?.isNotEmpty() == true, password.takeIf { locked })
    val allowed = contents != null && !busy && (!locked || password.length >= BackupCrypto.MIN_PASSWORD_LENGTH)
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SkillSharing.MIME)) { uri -> if (uri != null) vm.save(uri, options) }
    // Layarnya tidak padam selama berkasnya ditulis.
    val view = LocalView.current
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(vm) {
        vm.ready.collect { file ->
            container.appLock.allowExternalTrip()
            sendFile(context, file)
        }
    }

    VaultScaffold(title = "Bagikan aplikasi", subtitle = "Satu berkas, tinggal dipasang", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding).imePadding().testTag("bagikan"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item {
                Text(
                    "Penerima cukup memasang berkasnya. Yang sudah Anda ajarkan langsung dipakai di sana, tanpa ekspor atau impor.",
                    style = MaterialTheme.typography.bodyLarge, color = panel.ink, modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 14.dp)
                )
            }
            item {
                val c = contents
                PanelCard(Modifier.testTag("bagikan_isi")) {
                    Column(Modifier.padding(horizontal = 15.dp, vertical = 5.dp)) {
                        Included("Yang sudah dipelajari", c?.let(::taughtNote) ?: "Menghitung…", taught && c?.taught != 0, enabled = c != null && c.taught > 0) { taught = it }
                        HorizontalDivider(color = panel.line)
                        Included("Pengetahuan Base Control", c?.let { it.knowledge ?: "Belum dimasukkan di HP ini" }.orEmpty(), knowledge && c?.knowledge != null, enabled = c?.knowledge != null) { knowledge = it }
                        HorizontalDivider(color = panel.line)
                        Included("Nama grup yang dibaca", c?.let { if (it.groups.isEmpty()) "Belum ada grup" else "${it.groups.joinToString(", ")}. Di HP penerima hanya disarankan." }.orEmpty(), groups && c?.groups?.isNotEmpty() == true, enabled = c?.groups?.isNotEmpty() == true) { groups = it }
                        HorizontalDivider(color = panel.line)
                        Included("Kunci dengan kata sandi", "Bekalnya baru terbuka sesudah penerima menulis kata sandinya.", locked, enabled = true) { locked = it }
                        AnimatedVisibility(locked) {
                            PasswordField(
                                value = password, onValueChange = { password = it }, label = "Kata sandi, minimal ${BackupCrypto.MIN_PASSWORD_LENGTH} huruf",
                                modifier = Modifier.fillMaxWidth().padding(bottom = 13.dp).testTag("bagikan_sandi")
                            )
                        }
                    }
                }
                Text(
                    if (locked) "Laporan, arsip pesan, dan PIN tidak ikut. Beri tahu kata sandinya lewat jalan lain, jangan di chat yang sama."
                    else "Contohnya potongan pesan grup, dan pengetahuannya berisi nama karyawan. Tanpa kata sandi, siapa pun yang memegang berkasnya bisa membukanya, jadi kirim hanya ke yang berhak. Laporan, arsip pesan, dan PIN tidak ikut.",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 9.dp, bottom = 14.dp)
                )
            }
            item {
                PanelButton(if (busy && contents != null) "Menyiapkan…${progress?.let { " ${(it * 100).toInt()}%" }.orEmpty()}" else "Bagikan", { vm.share(options) }, icon = Icons.Outlined.IosShare, enabled = allowed, modifier = Modifier.fillMaxWidth().testTag("bagikan_kirim"))
                Spacer(Modifier.height(9.dp))
                PanelButton(
                    "Simpan ke HP dulu",
                    {
                        container.appLock.allowExternalTrip()
                        saver.launch("MessageVault-${BuildConfig.VERSION_NAME}-lengkap.apk")
                    },
                    kind = ButtonKind.OUTLINE, enabled = allowed, modifier = Modifier.fillMaxWidth().testTag("bagikan_simpan")
                )
                result?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium, color = if (it.ok) panel.rfu.text else panel.bd.text, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 11.dp).testTag("bagikan_hasil")) }
                if (busy && progress != null) Text("Biarkan halaman ini terbuka sampai selesai.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 11.dp))
                contents?.let { Text(sizeNote(it.appBytes), style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, top = 9.dp)) }
            }
            item { SectionHeader("Di HP penerima") }
            item {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        listOf(
                            "Buka berkasnya, izinkan memasang dari sumber ini, lalu Pasang. Bila MessageVault sudah ada, pasang di atasnya; data di sana tidak hilang.",
                            "Buka aplikasinya dan ikuti empat langkahnya. Izin membaca notifikasi hanya bisa dinyalakan pemilik HP itu.",
                            "Bila izinnya tidak bisa dinyalakan: Info aplikasi, titik tiga, Izinkan setelan terbatas, lalu coba lagi."
                        ).forEachIndexed { i, line ->
                            Row(Modifier.padding(vertical = 5.dp)) {
                                Text("${i + 1}", style = PlateNumber, color = panel.accentText, modifier = Modifier.width(26.dp))
                                Text(line, style = MaterialTheme.typography.bodyMedium, color = panel.ink)
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "Aturan per pengirim tidak ikut, karena nama kontak di HP lain bisa berbeda.",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(start = 2.dp, top = 9.dp)
                )
            }
        }
    }
}

/** Berkas yang membawa otak bawaan besar: yang perlu diketahui sebelum dikirim. Batas WhatsApp untuk satu berkas 2 GB. */
private fun sizeNote(bytes: Long): String = "Sekitar ${Format.bytes(bytes)}. Di WhatsApp, kirim sebagai dokumen." +
    (if (bytes > 500L * 1024 * 1024) " Pakai Wi-Fi, karena otak asistennya ikut di dalamnya. HP penerima perlu ruang kosong sekitar ${Format.bytes(bytes * 2)} saat memasang." else "")

private fun taughtNote(c: ShareContents): String {
    val parts = listOfNotNull(
        c.lessons.takeIf { it > 0 }?.let { "$it contoh pesan" }, c.fields.takeIf { it > 0 }?.let { "$it isian yang dibetulkan" }, c.phrases.takeIf { it > 0 }?.let { "$it cara bertanya" }, c.replies.takeIf { it > 0 }?.let { "$it balasan" }, c.words.takeIf { it > 0 }?.let { "$it istilah" }
    )
    return if (parts.isEmpty()) "Belum ada pelajaran dari Anda" else parts.joinToString(", ") + (c.percent?.let { ". Ketepatannya $it% dari ${c.checked} laporan" } ?: "")
}

@Composable
private fun Included(title: String, note: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
            Text(note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, enabled = enabled, onCheckedChange = onChange)
    }
}

private fun sendFile(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.berkas", file)
    val send = Intent(Intent.ACTION_SEND).setType(SkillSharing.MIME).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(file.name, uri)
    context.startActivity(Intent.createChooser(send, "Bagikan aplikasi").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// =====================================================================
// Di HP penerima
// =====================================================================

class SharedSkillViewModel(private val container: AppContainer) : ViewModel() {
    val received: StateFlow<SharedSkill?> = container.sharing.received
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    fun close() {
        viewModelScope.launch { container.sharing.close() }
    }

    fun unlock(password: String) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            error.value = try {
                container.sharing.unlock(password)
                null
            } catch (_: BackupCrypto.WrongPasswordException) {
                "Kata sandinya salah."
            } catch (e: Exception) {
                e.message ?: "Bekalnya tidak bisa dibuka."
            }
            busy.value = false
        }
    }
}

/** Pemberitahuan di Beranda: aplikasi ini membawa bekal dari pengirimnya. Tidak tampil bila tidak ada, atau sudah ditutup. */
@Composable
fun SharedSkillCard(navigator: Navigator, modifier: Modifier = Modifier) {
    val vm = vaultViewModel { SharedSkillViewModel(it) }
    val received by vm.received.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val panel = LocalPanel.current
    when (val r = received) {
        null -> Unit
        SharedSkill.Locked -> {
            var password by remember { mutableStateOf("") }
            PanelCard(modifier.testTag("bekal_terkunci"), highlighted = true) {
                Column(Modifier.padding(15.dp)) {
                    Text("Aplikasi ini membawa bekal yang dikunci", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                    Text("Minta kata sandinya ke orang yang mengirim aplikasi ini.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp, bottom = 11.dp))
                    PasswordField(value = password, onValueChange = { password = it }, label = "Kata sandi", modifier = Modifier.fillMaxWidth().testTag("bekal_sandi"))
                    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = panel.bd.text, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(11.dp))
                    PanelButton(if (busy) "Membuka…" else "Buka", { vm.unlock(password) }, enabled = !busy && password.isNotEmpty(), compact = true, modifier = Modifier.testTag("bekal_buka"))
                }
            }
        }
        is SharedSkill.Applied -> if (!r.seen && (r.taught > 0 || r.groups.isNotEmpty() || r.knowledge)) PanelCard(modifier.testTag("bekal_diterima"), highlighted = true) {
            Column(Modifier.padding(15.dp)) {
                Text("Asistennya sudah dibekali", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                val parts = listOfNotNull(
                    r.lessons.takeIf { it > 0 }?.let { "$it contoh pesan" }, r.fields.takeIf { it > 0 }?.let { "$it isian yang dibetulkan" }, r.talk.takeIf { it > 0 }?.let { "$it cara bertanya dan balasan" },
                    r.terms.takeIf { it > 0 }?.let { "$it istilah" }, "pengetahuan Base Control".takeIf { r.knowledge }
                )
                Text(
                    (if (parts.isEmpty()) "" else "Dari pengirim aplikasi ini: ${parts.joinToString(", ")}. Langsung dipakai mulai sekarang.") +
                        (if (r.checked > 0) " Di HP pengirim ketepatannya ${r.right * 100 / r.checked}% dari ${r.checked} laporan." else "") +
                        (if (r.groups.isNotEmpty()) " Grup yang disarankan: ${r.groups.joinToString(", ")}." else ""),
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp)
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    PanelButton("Mengerti", vm::close, compact = true, modifier = Modifier.testTag("bekal_mengerti"))
                    if (r.taught > 0) PanelButton("Lihat isinya", { navigator.open(Routes.LEARNED) }, kind = ButtonKind.QUIET, compact = true)
                }
            }
        }
    }
}
