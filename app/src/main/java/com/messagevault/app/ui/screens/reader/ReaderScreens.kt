package com.messagevault.app.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.core.reader.ReaderIssue
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.bd.MessageEvents
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PlateNumber

/** Halaman Pembaca: apakah laporan bisa masuk, apa yang menghalangi, tes baca, dan grup mana saja yang dibaca. */
@Composable
fun ReaderScreen(navigator: Navigator) {
    val vm = vaultViewModel { ReaderViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    val fixer = rememberReaderFixer(navigator)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    MessageEvents(vm.events, snackbar)

    VaultScaffold(title = "Pembaca", subtitle = "Bagaimana laporan masuk ke aplikasi ini", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("halaman_pembaca"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            val problems = state?.problems.orEmpty()
            if (problems.isEmpty()) item(key = "baik") {
                val report = state?.report
                PanelCard {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.messagevault.app.ui.common.Lamp(panel.rfu.lamp, size = 13.dp, on = report != null)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(report?.title ?: "Memeriksa…", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                            if (report != null) Text(report.message, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                        }
                    }
                }
            }
            for (p in problems) item(key = "masalah-${p.issue}") {
                // Memilih grup dikerjakan di daftar di bawah, jadi tombolnya tidak perlu diulang di sini.
                ProblemCard(if (p.issue == ReaderIssue.NO_GROUP) p.copy(fix = null) else p, fixer, Modifier.padding(bottom = 10.dp))
            }

            item(key = "tes-judul") { SectionHeader("Tes baca") }
            item(key = "tes") { ReadTestCard(vm, test, navigator, enabled = state?.facts?.permission == true) }

            item(key = "grup-judul") { SectionHeader("Grup yang dibaca") }
            item(key = "grup") { GroupsCard(vm, groups, settings, busy) }

            item(key = "ambil-judul") { SectionHeader("Laporan yang sudah terlanjur dikirim") }
            item(key = "ambil") {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        Text("Pesan lama tidak punya notifikasi lagi, tetapi bisa diambil dari chat grupnya.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                        Spacer(Modifier.height(12.dp))
                        PanelButton("Ambil dari chat WhatsApp", { navigator.open(Routes.INTAKE) }, kind = ButtonKind.OUTLINE, compact = true)
                    }
                }
            }

            item(key = "cara-judul") { SectionHeader("Yang perlu diketahui") }
            item(key = "cara") {
                PanelCard {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Fact("WhatsApp tidak perlu dibuka.", "Laporan dibaca dari notifikasinya, juga saat layar mati.")
                        Fact("Grup yang sedang dibuka tidak terbaca.", "Selama chatnya terbuka di layar, WhatsApp tidak mengirim notifikasi.")
                        Fact("Grup yang dibisukan sering tidak terbaca.", "Supaya tetap senyap, ganti bunyinya menjadi Hening di pengaturan notifikasi grup, jangan dibisukan.")
                        Fact("Yang sudah dibaca di WhatsApp Web bisa terlewat.", "Notifikasinya hilang sebelum sempat dibaca di HP.")
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(title: String, detail: String) {
    val panel = LocalPanel.current
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, color = panel.ink)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
    }
}

/** Membuka isi notifikasi yang disembunyikan Android 15+. Sesudah kembali dari pengaturan, tes baca jalan sendiri. */
@Composable
fun HiddenContentScreen(navigator: Navigator) {
    val vm = vaultViewModel { ReaderViewModel(it) }
    val test by vm.test.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val panel = LocalPanel.current
    val snackbar = remember { SnackbarHostState() }
    var left by rememberSaveable { mutableStateOf(false) }
    val start = rememberTestStarter(vm)
    MessageEvents(vm.events, snackbar)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refresh()
        if (left) {
            left = false
            start()
        }
    }
    VaultScaffold(title = "Buka isi yang disembunyikan", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item {
                Text(
                    "Android 15 ke atas menutupi notifikasi yang dikira berisi kode rahasia. Laporan dengan HM atau angka panjang sering ikut tertutup, jadi isinya tidak sampai ke aplikasi ini.",
                    style = MaterialTheme.typography.bodyLarge, color = panel.ink, modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 14.dp)
                )
            }
            item {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        Numbered(1, "Ketuk Buka pengaturan di bawah. Bila yang terbuka bukan halaman Notifikasi, buka Pengaturan HP, lalu Notifikasi.")
                        Numbered(2, "Masuk ke Pengaturan lanjutan.")
                        Numbered(3, "Matikan \"Sarankan tindakan dan balasan untuk notifikasi\". Namanya bisa sedikit berbeda.")
                        Numbered(4, "Kembali ke sini. Tes baca jalan sendiri.")
                        Spacer(Modifier.height(12.dp))
                        PanelButton(
                            "Buka pengaturan",
                            {
                                left = true
                                container.appLock.allowExternalTrip()
                                ListenerControl.openHiddenContentSettings(context)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item { SectionHeader("Hasil tes") }
            item { ReadTestCard(vm, test, navigator, enabled = state?.facts?.permission == true, showUnhide = false) }
            item { SectionHeader("Sebelum mematikannya") }
            item {
                PanelCard {
                    Text(
                        "Setelan ini juga menutupi kode OTP dari semua aplikasi yang punya izin membaca notifikasi. Sesudah dimatikan, aplikasi lain yang Anda beri izin itu bisa melihatnya lagi. " +
                            "Pastikan hanya aplikasi yang Anda percaya yang punya izin tersebut. MessageVault sendiri hanya memproses notifikasi WhatsApp.",
                        style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Numbered(number: Int, text: String) {
    val panel = LocalPanel.current
    Row(Modifier.padding(vertical = 5.dp)) {
        Text(number.toString(), style = PlateNumber, color = panel.accentText, modifier = Modifier.width(26.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = panel.ink)
    }
}

// =====================================================================
// 3 langkah
// =====================================================================

/** Petunjuk pertama kali (dan sesudah pembaruan): izin, grup, lalu tes baca. Setiap izin dinyalakan sendiri oleh pemilik HP. */
@Composable
fun SetupScreen(navigator: Navigator) {
    val vm = vaultViewModel { ReaderViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    MessageEvents(vm.events, snackbar)

    val facts = state?.facts
    val permission = facts?.permission == true
    val grouped = settings?.bdAllGroups == true || (facts?.groupsSelected ?: 0) > 0
    val tested = (test as? TestState.Done)?.ok == true
    val finish = {
        vm.finishSetup()
        navigator.openTopLevel(Routes.HOME)
    }
    VaultScaffold(title = "Siapkan pembaca", subtitle = "Sekali saja, tiga langkah", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("siapkan"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item {
                Step(1, "Izinkan membaca notifikasi", done = permission) {
                    Text(
                        "Laporan dibaca dari notifikasi WhatsApp yang masuk ke HP ini. Izinnya sensitif, jadi hanya bisa Anda nyalakan sendiri. Yang diproses hanya WhatsApp, dan tidak ada yang dikirim keluar HP.",
                        style = MaterialTheme.typography.bodyMedium, color = panel.ink2
                    )
                    Spacer(Modifier.height(12.dp))
                    PanelButton(if (permission) "Lihat izinnya" else "Lihat penjelasan dan nyalakan", { navigator.open(Routes.PERMISSION) }, kind = if (permission) ButtonKind.OUTLINE else ButtonKind.PRIMARY, compact = true, modifier = Modifier.testTag("siapkan_izin"))
                }
            }
            item {
                Step(2, "Pilih grup laporannya", done = grouped) {
                    Text("Nyalakan Baca semua grup bila laporannya tersebar di banyak grup.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    Spacer(Modifier.height(10.dp))
                    GroupsCard(vm, groups, settings, busy, limit = 8)
                    if ((groups?.size ?: 0) > 8) PanelButton("Lihat semua grup", { navigator.open(Routes.READER) }, kind = ButtonKind.QUIET, compact = true)
                }
            }
            item {
                Step(3, "Tes baca", done = tested) {
                    ReadTestCard(vm, test, navigator, enabled = permission)
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                PanelButton(if (permission && grouped) "Selesai" else "Nanti saja", finish, kind = if (permission && grouped) ButtonKind.PRIMARY else ButtonKind.OUTLINE, modifier = Modifier.fillMaxWidth().testTag("siapkan_selesai"))
            }
        }
    }
}

@Composable
private fun Step(number: Int, title: String, done: Boolean, content: @Composable () -> Unit) {
    val panel = LocalPanel.current
    Column(Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(if (done) panel.rfu.lamp else panel.background).border(1.5.dp, if (done) panel.rfu.lamp else panel.accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (done) Icon(Icons.Rounded.Check, contentDescription = "Sudah", tint = panel.background, modifier = Modifier.size(20.dp))
                else Text(number.toString(), style = PlateNumber.copy(fontSize = 18.sp), color = panel.accentText)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, color = panel.ink)
        }
        content()
    }
}
