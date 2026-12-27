package com.messagevault.app.ui.screens.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.messagevault.app.BuildConfig
import com.messagevault.app.R
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.CheckLine
import com.messagevault.app.ui.common.IconBadge
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Layar pertama: apa gunanya, apa batasannya, lalu empat langkah penyiapan. */
@Composable
fun WelcomeScreen(navigator: Navigator) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val panel = LocalPanel.current
    fun finish(setup: Boolean) {
        scope.launch(Dispatchers.Main) {
            container.settings.setOnboardingDone(true)
            navigator.finishWelcome()
            if (setup) navigator.open(Routes.SETUP)
        }
    }
    Surface(Modifier.fillMaxSize(), color = panel.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(30.dp))
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(112.dp).clip(RoundedCornerShape(26.dp)).background(colorResource(R.color.ic_launcher_background)))
                Spacer(Modifier.height(24.dp))
                Text("Laporan unit dari grup WhatsApp, terkumpul sendiri", style = MaterialTheme.typography.headlineLarge, color = panel.ink)
                Spacer(Modifier.height(14.dp))
                Text(
                    "MessageVault membaca notifikasi grup, memisahkan BD, Continue, RFU, service, dan greasing dari obrolan, lalu menyiapkannya untuk disalin.",
                    style = MaterialTheme.typography.bodyLarge, color = panel.ink2
                )
                Spacer(Modifier.height(24.dp))
                Feature(Icons.Rounded.NotificationsActive, "WhatsApp tidak perlu dibuka", "Tiap pesan dibaca saat itu juga dari notifikasinya, juga saat layar mati.")
                Feature(Icons.Rounded.CloudOff, "Pesannya tetap di HP ini", "Tersimpan terenkripsi. Laporan baru dikirim ke Base Control hanya bila Anda menyambungkannya sendiri.")
                Feature(Icons.Rounded.Restore, "Pesan yang ditarik tetap tersimpan", "Selama notifikasinya sempat masuk ke HP ini.")
                Spacer(Modifier.height(16.dp))
                Text(
                    "Yang tidak bisa dibaca: grup yang dibisukan atau hanya disetel Sorotan, grup yang sedang terbuka di layar, dan chat terkunci.",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2
                )
                Spacer(Modifier.height(20.dp))
            }
            PanelButton("Siapkan, empat langkah", { finish(true) }, modifier = Modifier.fillMaxWidth().testTag("mulai_siapkan"))
            PanelButton("Nanti saja", { finish(false) }, kind = ButtonKind.QUIET, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp).testTag("mulai_nanti"))
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    val panel = LocalPanel.current
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = panel.accentText, modifier = Modifier.padding(top = 1.dp).size(25.dp))
        Spacer(Modifier.width(15.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = panel.ink)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
        }
    }
}

/** Penjelasan sebelum meminta Notification Access (izin sensitif). */
@Composable
fun PermissionScreen(navigator: Navigator) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val status = LocalStatusColors.current
    var granted by remember { mutableStateOf(ListenerControl.isPermissionGranted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = ListenerControl.isPermissionGranted(context) }

    VaultScaffold(title = "Izin Akses Notifikasi", subtitle = "Diberikan manual oleh pemilik HP", onBack = navigator::back) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard(containerColor = if (granted) status.successContainer else MaterialTheme.colorScheme.surfaceContainer) {
                    CheckLine(
                        if (granted) "Izin sudah diberikan" else "Izin belum diberikan",
                        granted,
                        if (granted) "MessageVault mulai mengarsipkan notifikasi WhatsApp berikutnya." else "Ikuti langkah di bawah."
                    )
                }
            }
            item {
                VaultCard {
                    Text("Apa yang diizinkan?", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Android memberi MessageVault salinan setiap notifikasi yang muncul di HP. Ini izin sensitif, karena itu " +
                            "hanya bisa Anda aktifkan sendiri di Pengaturan Android.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    SectionHeader("Yang dilakukan MessageVault")
                    Bullet("Hanya memproses notifikasi WhatsApp (com.whatsapp) dan WhatsApp Business (com.whatsapp.w4b). Notifikasi aplikasi lain diabaikan tanpa dibaca atau disimpan.")
                    Bullet("Menyimpan nama pengirim/grup, isi pesan yang tampil di notifikasi, dan waktunya — terenkripsi di HP ini.")
                    Bullet("Tidak mengirim apa pun ke luar HP. Bila Anda menyambungkan Kirim ke Base Control, yang dikirim hanya laporan dari grup yang Anda pilih, ke server yang Anda isi sendiri.")
                    Bullet("Pengarsipan pesan tidak memakai Aksesibilitas, root, atau WhatsApp modifikasi, dan tidak meminta kredensial apa pun. Aksesibilitas hanya dipakai fitur opsional Story Analytics, dengan izin terpisah.")
                    SectionHeader("Batasan")
                    Bullet("Isi yang disembunyikan WhatsApp (misalnya chat terkunci) tidak bisa dibaca — dicatat sebagai \"isi tidak tersedia\".")
                    Bullet("Pesan yang tidak memunculkan notifikasi (chat sedang dibuka, chat di-mute) tidak tertangkap.")
                    Bullet("Di Android 15+, sistem dapat menyamarkan isi notifikasi sensitif (mis. kode OTP) bagi aplikasi pendengar notifikasi.")
                }
            }
            item {
                VaultCard {
                    Text("Langkah", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Step(1, "Ketuk \"Buka pengaturan akses notifikasi\".")
                    Step(2, "Pilih MessageVault, aktifkan, lalu ketuk Izinkan pada peringatan Android.")
                    Step(3, "Kembali ke aplikasi ini — status di atas berubah otomatis.")
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            container.appLock.allowExternalTrip()
                            ListenerControl.openPermissionSettings(context)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Buka pengaturan akses notifikasi") }
                }
            }
            item {
                VaultCard(containerColor = status.warningContainer) {
                    Row {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = status.onWarningContainer)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Muncul \"Setelan terbatas\"? (Android 13+)", style = MaterialTheme.typography.titleSmall, color = status.onWarningContainer)
                            Text(
                                "Karena dipasang dari file APK, Android mengunci izin ini. Buka Info aplikasi → ketuk ⋮ di kanan atas → " +
                                    "\"Izinkan setelan terbatas\" → verifikasi, lalu ulangi langkah di atas. Menu ⋮ biasanya baru " +
                                    "muncul setelah Anda mencoba mengaktifkan izin sekali.",
                                style = MaterialTheme.typography.bodySmall,
                                color = status.onWarningContainer
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            container.appLock.allowExternalTrip()
                            ListenerControl.openAppDetails(context)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Buka Info aplikasi MessageVault", color = status.onWarningContainer) }
                }
            }
            if (granted) {
                item {
                    Button(onClick = navigator::back, modifier = Modifier.fillMaxWidth()) { Text("Selesai") }
                    TextButton(onClick = { navigator.open(Routes.DIAGNOSTICS) }, modifier = Modifier.fillMaxWidth()) { Text("Uji layanan sekarang") }
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Text("$number.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(22.dp), style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun AboutScreen(navigator: Navigator) {
    VaultScaffold(title = "Informasi aplikasi", onBack = navigator::back) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("MessageVault", style = MaterialTheme.typography.titleLarge)
                            Text("Versi ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Aplikasi pengarsipan pesan WhatsApp milik pengguna sendiri. Tidak berafiliasi dengan WhatsApp maupun Meta.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            item {
                VaultCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text("Privasi", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Bullet("Internet hanya untuk server Base Control (mengirim laporan dan membaca isi sheet), dan hanya sesudah Anda menyambungkannya. Selain laporan BD ke server itu, tidak ada data yang dikirim keluar HP.")
                    Bullet("Isi pesan, nama pengirim, judul percakapan, dan nama file dienkripsi AES-256-GCM; kunci induknya di Android Keystore.")
                    Bullet("Pencarian dilakukan di memori setelah dekripsi; tidak ada indeks teks polos di disk.")
                    Bullet("Auto Backup Android dimatikan agar arsip tidak tersalin ke cloud tanpa sepengetahuan Anda.")
                    Bullet("Kunci aplikasi (PIN/sidik jari) & perlindungan layar (blokir screenshot) tersedia di Pengaturan.")
                }
            }
            item {
                VaultCard {
                    Text("Batasan teknis", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Bullet("Hanya isi yang tampil di notifikasi yang bisa diarsipkan. Pesan sangat panjang bisa terpotong oleh Android (±5.000 karakter).")
                    Bullet("Deteksi pesan ditarik bergantung pada cara WhatsApp memperbarui notifikasi, yang bisa berubah antar versi.")
                    Bullet("Pesan keluar hanya tertangkap jika dikirim lewat balasan notifikasi; selebihnya lewat Ekspor chat atau arsip manual.")
                    Bullet("Media (foto, video, pesan suara, dokumen) tidak bisa diambil dari notifikasi.")
                    Bullet("Pesan tidak bisa dikembalikan ke aplikasi WhatsApp — tidak ada cara resmi untuk itu.")
                    Bullet("Backup WhatsApp (.crypt14/.crypt15) tidak bisa dan tidak akan didekripsi oleh MessageVault.")
                }
            }
            item {
                VaultCard {
                    Text("Huruf yang dipakai", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("Barlow dan Barlow Condensed, © 2017 The Barlow Project Authors, dengan lisensi SIL Open Font License 1.1.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
