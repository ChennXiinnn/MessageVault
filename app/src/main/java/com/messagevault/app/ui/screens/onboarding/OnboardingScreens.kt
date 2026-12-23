package com.messagevault.app.ui.screens.onboarding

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.FileOpen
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.messagevault.app.BuildConfig
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.ui.common.CheckLine
import com.messagevault.app.ui.common.IconBadge
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

@Composable
fun WelcomeScreen(navigator: Navigator) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    fun finish(openPermission: Boolean) {
        scope.launch {
            container.settings.setOnboardingDone(true)
            navigator.finishWelcome()
            if (openPermission) navigator.open(Routes.PERMISSION)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), 84.dp)
            Spacer(Modifier.height(20.dp))
            Text("Selamat datang di MessageVault", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Arsip pribadi untuk pesan WhatsApp yang masuk ke HP Anda — tersimpan sebelum sempat ditarik atau dihapus.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Feature(Icons.Rounded.NotificationsActive, "Arsip otomatis dari notifikasi", "Menyimpan isi notifikasi WhatsApp & WhatsApp Business yang muncul di HP ini.")
            Feature(Icons.Rounded.Restore, "Pesan ditarik tetap tersimpan", "Jika pesan sudah tertangkap, salinannya tetap ada walau pengirim menariknya.")
            Feature(Icons.Rounded.EnhancedEncryption, "Terenkripsi & hanya di HP ini", "AES-256-GCM dengan kunci Android Keystore. Tanpa izin internet.")
            Feature(Icons.Rounded.FileOpen, "Impor & backup", "Impor Export Chat WhatsApp, lalu backup arsip ke file terenkripsi.")
            Spacer(Modifier.height(12.dp))
            VaultCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text("Yang perlu diketahui", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• Hanya pesan yang tampil di notifikasi yang bisa diarsipkan. Pesan dari chat yang sedang dibuka, di-mute, " +
                        "atau dikunci tidak tertangkap isinya.\n" +
                        "• Foto/video/dokumen tidak tersimpan — hanya keterangannya.\n" +
                        "• Pesan yang Anda kirim dari WhatsApp tidak memunculkan notifikasi; arsipkan lewat Ekspor chat atau manual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = { finish(true) }, modifier = Modifier.fillMaxWidth()) { Text("Siapkan izin notifikasi") }
            TextButton(onClick = { finish(false) }, modifier = Modifier.fillMaxWidth()) { Text("Nanti saja") }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), 40.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Bullet("Tidak ada izin internet: data tidak pernah dikirim ke server mana pun.")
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
                    Button(onClick = { navigator.openTopLevel(Routes.DASHBOARD) }, modifier = Modifier.fillMaxWidth()) { Text("Selesai") }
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
                    Bullet("Tanpa izin INTERNET — tidak ada data yang dikirim keluar HP.")
                    Bullet("Isi pesan, nama pengirim, judul percakapan, dan nama file dienkripsi AES-256-GCM; kunci induknya di Android Keystore.")
                    Bullet("Pencarian dilakukan di memori setelah dekripsi; tidak ada indeks teks polos di disk.")
                    Bullet("Auto Backup Android dimatikan agar arsip tidak tersalin ke cloud tanpa sepengetahuan Anda.")
                    Bullet("Kunci aplikasi (PIN/sidik jari) & perlindungan layar (blokir screenshot) tersedia di Pengaturan.")
                }
            }
            item {
                VaultCard {
                    Text("Batasan teknis (jujur)", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Bullet("Hanya isi yang tampil di notifikasi yang bisa diarsipkan. Pesan sangat panjang bisa terpotong oleh Android (±5.000 karakter).")
                    Bullet("Deteksi pesan ditarik bergantung pada cara WhatsApp memperbarui notifikasi, yang bisa berubah antar versi.")
                    Bullet("Pesan keluar hanya tertangkap jika dikirim lewat balasan notifikasi; selebihnya lewat Ekspor chat atau arsip manual.")
                    Bullet("Media (foto, video, pesan suara, dokumen) tidak bisa diambil dari notifikasi.")
                    Bullet("Pesan tidak bisa dikembalikan ke aplikasi WhatsApp — tidak ada cara resmi untuk itu.")
                    Bullet("Backup WhatsApp (.crypt14/.crypt15) tidak bisa dan tidak akan didekripsi oleh MessageVault.")
                }
            }
        }
    }
}
