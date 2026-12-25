package com.messagevault.app.ui.screens.status

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.data.repo.ActivityType
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.AccessibilityControl
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.service.StatusReaderState
import com.messagevault.app.ui.common.CheckLine
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.theme.MonoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StatusSetupViewModel(private val container: AppContainer) : ViewModel() {
    val enabled = MutableStateFlow(false)
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun refresh() {
        enabled.value = AccessibilityControl.isEnabled(container.app)
    }

    fun setRecording(value: Boolean) = container.saveScope.launch { container.settings.setStatusRecording(value) }
    fun setAvatars(value: Boolean) = container.saveScope.launch { container.settings.setStatusAvatarCapture(value) }

    fun deleteAll(onDone: () -> Unit) = viewModelScope.launch {
        container.status.deleteAll()
        onDone()
    }

    /** Menulis rekaman kalibrasi (teks pribadi sudah disamarkan) ke file pilihan pengguna. */
    fun saveCalibration(uri: android.net.Uri, text: String, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            try {
                container.app.contentResolver.openOutputStream(uri, "w")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
            } catch (_: Exception) {
                false
            }
        }
        if (ok) container.activityLog.log(ActivityType.CALIBRATION, "Rekaman kalibrasi pembaca Status disimpan ke file")
        onResult(ok)
    }
}

@Composable
fun StatusSetupScreen(navigator: Navigator) {
    val vm = vaultViewModel { StatusSetupViewModel(it) }
    val enabled by vm.enabled.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val connected by StatusReaderState.connected.collectAsStateWithLifecycle()
    val last by StatusReaderState.lastCapture.collectAsStateWithLifecycle()
    val calibrationUntil by StatusReaderState.calibrationUntil.collectAsStateWithLifecycle()
    val calibration by StatusReaderState.calibration.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(calibrationUntil) {
        while (System.currentTimeMillis() < calibrationUntil) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
        now = System.currentTimeMillis()
    }
    val calibrating = now < calibrationUntil
    val calibrationText = remember(calibration) {
        buildString {
            append("# Rekaman kalibrasi MessageVault (teks pribadi disamarkan menjadi ‹teks N›)\n")
            calibration.forEach { append(it.text).append('\n') }
        }
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.saveCalibration(uri, calibrationText) { ok ->
            scope.launch { snackbar.showSnackbar(if (ok) "Rekaman kalibrasi disimpan" else "Gagal menyimpan rekaman") }
        }
    }

    VaultScaffold(title = "Pembaca Status", subtitle = "Izin Aksesibilitas untuk Story Analytics", onBack = { navigator.back() }, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard {
                    CheckLine("Izin Aksesibilitas", enabled, if (enabled) "Diaktifkan oleh pemilik HP" else "Belum diaktifkan")
                    CheckLine("Layanan pembaca tersambung", connected, if (connected) "Siap membaca layar \"Dilihat oleh\"" else "Belum tersambung", warningInsteadOfError = enabled)
                    CheckLine("Perekaman penonton", settings.statusRecordingEnabled, if (settings.statusRecordingEnabled) "Aktif" else "Dimatikan di bawah", warningInsteadOfError = true)
                    val l = last
                    CheckLine(
                        "Pembacaan terakhir",
                        l != null,
                        l?.let { "${Format.relative(it.at)}: ${it.capturedViewers} penonton tercatat" + (it.reportedViewers?.let { r -> " dari $r" } ?: "") }
                            ?: "Belum ada sejak aplikasi dibuka",
                        warningInsteadOfError = true
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { AccessibilityControl.openSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (enabled) "Buka pengaturan Aksesibilitas" else "Aktifkan di pengaturan Aksesibilitas")
                    }
                    OutlinedButton(onClick = { AccessibilityControl.openAppInfo(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Info aplikasi (izinkan setelan terbatas)")
                    }
                }
            }
            item { SectionHeader("Yang dibaca & disimpan") }
            item {
                VaultCard {
                    listOf(
                        "Hanya aktif di WhatsApp dan WhatsApp Business. Aplikasi lain tidak pernah dibaca.",
                        "Hanya layar daftar penonton (\"Dilihat oleh\") dan daftar Status saya yang diolah. Layar chat tidak disimpan.",
                        "Yang disimpan: nama penonton, waktu tayang sesuai tampilan WhatsApp, tanda suka bila terlihat, jumlah penonton di judul, dan (opsional) foto profil kecil. Semuanya terenkripsi di HP ini.",
                        "Tidak tersedia dan tidak dikarang: jumlah pemutaran ulang, nomor/kontak penonton, penonton yang tidak tampil di layar.",
                        "Layanan tidak mengetuk, menggulir, atau mengetik apa pun. Anda sendiri yang membuka daftar penonton.",
                        "Aplikasi tidak punya izin internet, jadi tidak ada data yang dikirim ke mana pun."
                    ).forEach {
                        Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
            }
            item { SectionHeader("Cara mengaktifkan (Samsung One UI)") }
            item {
                VaultCard {
                    listOf(
                        "1. Ketuk \"Aktifkan di pengaturan Aksesibilitas\" di atas.",
                        "2. Pilih Aplikasi terinstal → MessageVault – Pembaca Status → aktifkan, lalu Izinkan.",
                        "3. Jika tombolnya abu-abu (\"Setelan terbatas\"): buka Info aplikasi → menu ⋮ di kanan atas → Izinkan setelan terbatas, lalu ulangi langkah 2.",
                        "4. Kembali ke sini; status di atas akan berubah menjadi aktif."
                    ).forEach {
                        Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
            }
            item { SectionHeader("Pengaturan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.Visibility, "Rekam penonton Status", "Simpan daftar \"Dilihat oleh\" saat Anda membukanya") {
                        Switch(checked = settings.statusRecordingEnabled, onCheckedChange = { vm.setRecording(it) })
                    }
                    SettingRow(
                        Icons.Rounded.AccountCircle,
                        "Simpan foto profil penonton",
                        "Android 11+: memotong foto dari layar saat daftar diam. Tangkapan layarnya langsung dibuang."
                    ) {
                        Switch(checked = settings.statusAvatarCapture, onCheckedChange = { vm.setAvatars(it) })
                    }
                    SettingRow(
                        Icons.Rounded.Accessibility,
                        "Aplikasi yang dibaca",
                        "WhatsApp: ${if (settings.monitorWhatsApp) "ya" else "tidak"} · WhatsApp Business: ${if (settings.monitorWhatsAppBusiness) "ya" else "tidak"} (ikut pengaturan pengarsipan)"
                    )
                }
            }
            item { SectionHeader("Kalibrasi pembaca") }
            item {
                VaultCard {
                    Text(
                        "Tampilan WhatsApp bisa berubah antar versi. Bila penonton tidak tercatat, rekam struktur layar: mulai kalibrasi, buka daftar \"Dilihat oleh\" di WhatsApp dalam 3 menit, lalu kembali ke sini. Semua teks pribadi (nama, isi) diganti ‹teks N›; yang tersisa hanya susunan layar, waktu, dan angka.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    if (calibrating) {
                        Text("Kalibrasi aktif · sisa ${(calibrationUntil - now) / 1000} detik · ${calibration.size} layar terekam", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                if (!ListenerControl.openApp(context, MonitoredApps.WHATSAPP)) ListenerControl.openApp(context, MonitoredApps.WHATSAPP_BUSINESS)
                            }) { Text("Buka WhatsApp") }
                            OutlinedButton(onClick = { StatusReaderState.stopCalibration() }) { Text("Selesai") }
                        }
                    } else {
                        Button(onClick = { StatusReaderState.armCalibration() }, enabled = enabled && connected, modifier = Modifier.fillMaxWidth()) {
                            Text("Mulai kalibrasi (3 menit)")
                        }
                        if (!enabled || !connected) {
                            Text("Aktifkan izin Aksesibilitas terlebih dahulu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (calibration.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        calibration.forEach { entry ->
                            Text("${Format.time(entry.capturedAt)} · ${entry.recognized}", style = MonoStyle, modifier = Modifier.padding(vertical = 2.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { saveLauncher.launch("kalibrasi-status-${Format.fileStamp(System.currentTimeMillis())}.txt") }) { Text("Simpan ke file") }
                            OutlinedButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, calibrationText)
                                context.startActivity(Intent.createChooser(send, "Bagikan rekaman kalibrasi"))
                            }) { Text("Bagikan") }
                        }
                        OutlinedButton(onClick = { StatusReaderState.clearCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Hapus rekaman") }
                    }
                }
            }
            item { SectionHeader("Data") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        Icons.Rounded.DeleteForever,
                        "Hapus semua data Story Analytics",
                        "Status, penonton, dan foto penonton yang tersimpan",
                        tint = MaterialTheme.colorScheme.error,
                        onClick = { confirmDelete = true }
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Hapus semua data Story Analytics?",
            message = "Semua catatan Status, daftar penonton, dan foto penonton dihapus permanen dari HP ini. Arsip pesan tidak terpengaruh.",
            confirmLabel = "Hapus",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                vm.deleteAll { scope.launch { snackbar.showSnackbar("Data Story Analytics dihapus") } }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

/** Dipakai Dashboard & hub izin: ringkasan satu baris status pembaca. */
fun readerStatusText(enabled: Boolean, connected: Boolean): String = when {
    enabled && connected -> "Aktif"
    enabled -> "Diizinkan, menunggu sistem menyambungkan layanan"
    else -> "Belum diaktifkan"
}
