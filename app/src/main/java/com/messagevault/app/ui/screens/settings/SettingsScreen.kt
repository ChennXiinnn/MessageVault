package com.messagevault.app.ui.screens.settings

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.data.settings.AUTO_LOCK_OPTIONS
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.data.settings.RETENTION_OPTIONS
import com.messagevault.app.data.settings.ThemeMode
import com.messagevault.app.security.BiometricHelper
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.service.WorkScheduler
import com.messagevault.app.ui.common.PinSetupDialog
import com.messagevault.app.ui.common.PinVerifyDialog
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.TypedConfirmDialog
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val app: Application = container.app
    val settings: StateFlow<AppSettings?> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val permissionGranted = MutableStateFlow(false)
    val biometricAvailable = MutableStateFlow(false)
    val waInstalled = MutableStateFlow(false)
    val wabInstalled = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events

    fun refresh() {
        permissionGranted.value = ListenerControl.isPermissionGranted(app)
        biometricAvailable.value = BiometricHelper.isAvailable(app)
        waInstalled.value = ListenerControl.isAppInstalled(app, MonitoredApps.WHATSAPP)
        wabInstalled.value = ListenerControl.isAppInstalled(app, MonitoredApps.WHATSAPP_BUSINESS)
    }

    fun setArchiving(v: Boolean) = container.saveScope.launch { container.settings.setArchivingEnabled(v) }
    fun setMonitorWa(v: Boolean) = container.saveScope.launch { container.settings.setMonitorWhatsApp(v) }
    fun setMonitorWab(v: Boolean) = container.saveScope.launch { container.settings.setMonitorWhatsAppBusiness(v) }
    fun setRecordHidden(v: Boolean) = container.saveScope.launch { container.settings.setRecordHidden(v) }
    fun setTheme(mode: ThemeMode) = container.saveScope.launch { container.settings.setThemeMode(mode) }
    fun setSecureScreen(v: Boolean) = container.saveScope.launch { container.settings.setSecureScreen(v) }
    fun setAutoLock(seconds: Int) = container.saveScope.launch { container.settings.setAutoLockSeconds(seconds) }
    fun setBiometric(v: Boolean) = container.saveScope.launch { container.settings.setBiometricEnabled(v) }

    fun setRetention(days: Int, keepDeleted: Boolean) = container.saveScope.launch {
        container.settings.setRetention(days, keepDeleted)
        if (days > 0) WorkScheduler.runMaintenanceNow(app)
        _events.emit(if (days == 0) "Arsip disimpan selamanya" else "Pesan lebih lama dari $days hari akan dihapus otomatis")
    }

    fun enableLock(pin: String) = container.saveScope.launch {
        container.appLock.enableLock(pin)
        _events.emit("Kunci aplikasi aktif")
    }

    /** @return null jika PIN benar & aksi dijalankan, atau pesan error. */
    suspend fun verifyThen(pin: String, action: suspend () -> Unit): String? {
        return if (container.appLock.checkPinOnly(pin)) {
            action()
            null
        } else "PIN salah"
    }

    suspend fun disableLock() {
        container.appLock.disableLock()
        _events.emit("Kunci aplikasi dimatikan")
    }

    fun wipeAll() = container.saveScope.launch {
        container.wipeEverything()
        _events.emit("Seluruh arsip telah dihapus permanen")
    }
}

private enum class PinFlow { NONE, SETUP, DISABLE_VERIFY, CHANGE_VERIFY, CHANGE_NEW }

@Composable
fun SettingsScreen(navigator: Navigator) {
    val vm = vaultViewModel { SettingsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permission by vm.permissionGranted.collectAsStateWithLifecycle()
    val biometric by vm.biometricAvailable.collectAsStateWithLifecycle()
    val waInstalled by vm.waInstalled.collectAsStateWithLifecycle()
    val wabInstalled by vm.wabInstalled.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    var pinFlow by remember { mutableStateOf(PinFlow.NONE) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showRetention by remember { mutableStateOf(false) }
    var showAutoLock by remember { mutableStateOf(false) }
    var showWipe by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val s = settings ?: return

    VaultScaffold(title = "Pengaturan", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item { SectionHeader("Pengarsipan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.Archive, "Pengarsipan otomatis", if (s.archivingEnabled) "Pesan WhatsApp yang masuk disimpan otomatis" else "Dimatikan — notifikasi tidak disimpan") {
                        Switch(checked = s.archivingEnabled, onCheckedChange = { vm.setArchiving(it) })
                    }
                    SettingRow(Icons.Rounded.Chat, "WhatsApp", if (waInstalled) "com.whatsapp · terpasang" else "com.whatsapp · tidak terdeteksi") {
                        Switch(checked = s.monitorWhatsApp, onCheckedChange = { vm.setMonitorWa(it) })
                    }
                    SettingRow(Icons.Rounded.Business, "WhatsApp Business", if (wabInstalled) "com.whatsapp.w4b · terpasang" else "com.whatsapp.w4b · tidak terdeteksi") {
                        Switch(checked = s.monitorWhatsAppBusiness, onCheckedChange = { vm.setMonitorWab(it) })
                    }
                    SettingRow(Icons.Rounded.VisibilityOff, "Catat notifikasi tanpa isi", "Mis. chat terkunci: dicatat sebagai \"isi tidak tersedia\"") {
                        Switch(checked = s.recordHiddenNotifications, onCheckedChange = { vm.setRecordHidden(it) })
                    }
                    SettingRow(
                        Icons.Rounded.NotificationsActive,
                        "Izin Notification Access",
                        if (permission) "Diberikan ✓ — ketuk untuk mengelola" else "Belum diberikan — ketuk untuk mengaktifkan",
                        onClick = { navigator.open(Routes.PERMISSION) }
                    )
                    SettingRow(Icons.Rounded.MonitorHeart, "Diagnostik layanan", "Status, statistik, & uji simulasi", onClick = { navigator.open(Routes.DIAGNOSTICS) })
                    SettingRow(Icons.Rounded.BatteryChargingFull, "Panduan baterai", "Agar layanan tidak dihentikan sistem", onClick = { navigator.open(Routes.guide("battery")) })
                }
            }

            item { SectionHeader("Story Analytics & Media") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.Visibility, "Pembaca Status", "Izin Aksesibilitas, foto penonton, kalibrasi", onClick = { navigator.open(Routes.STATUS_SETUP) })
                    SettingRow(Icons.Rounded.Folder, "Folder media", "Folder WhatsApp yang diizinkan & pencocokan pengirim", onClick = { navigator.open(Routes.MEDIA_FOLDERS) })
                    SettingRow(Icons.Rounded.Verified, "Izin aplikasi", "Ringkasan semua izin yang diberikan", onClick = { navigator.open(Routes.PERMISSIONS) })
                    SettingRow(Icons.Rounded.History, "Riwayat aktivitas", "Catatan Status, media, & cadangan (90 hari)", onClick = { navigator.open(Routes.ACTIVITY) })
                }
            }

            item { SectionHeader("Keamanan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.Lock, "Kunci aplikasi (PIN)", if (s.appLockEnabled) "Aktif" else "Minta PIN saat membuka MessageVault") {
                        Switch(checked = s.appLockEnabled, onCheckedChange = { enable ->
                            pinError = null
                            pinFlow = if (enable) PinFlow.SETUP else PinFlow.DISABLE_VERIFY
                        })
                    }
                    SettingRow(
                        Icons.Rounded.Fingerprint,
                        "Buka dengan sidik jari",
                        when {
                            !biometric -> "Biometrik tidak tersedia/terdaftar di HP ini"
                            !s.appLockEnabled -> "Aktifkan kunci aplikasi terlebih dahulu"
                            else -> "PIN tetap bisa dipakai sebagai cadangan"
                        },
                        enabled = biometric && s.appLockEnabled
                    ) {
                        Switch(
                            checked = s.biometricEnabled && s.appLockEnabled,
                            enabled = biometric && s.appLockEnabled,
                            onCheckedChange = { vm.setBiometric(it) }
                        )
                    }
                    SettingRow(
                        Icons.Rounded.LockClock,
                        "Kunci otomatis",
                        autoLockLabel(s.autoLockSeconds),
                        onClick = { showAutoLock = true },
                        enabled = s.appLockEnabled
                    )
                    SettingRow(
                        Icons.Rounded.Password,
                        "Ganti PIN",
                        null,
                        onClick = {
                            pinError = null
                            pinFlow = PinFlow.CHANGE_VERIFY
                        },
                        enabled = s.appLockEnabled
                    )
                    SettingRow(Icons.Rounded.ScreenLockPortrait, "Lindungi layar", "Blokir screenshot & sembunyikan pratinjau di Recent Apps") {
                        Switch(checked = s.secureScreen, onCheckedChange = { vm.setSecureScreen(it) })
                    }
                }
            }

            item { SectionHeader("Data & backup") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.Backup, "Backup & Restore", "Ekspor/impor arsip terenkripsi (.mvbak)", onClick = { navigator.open(Routes.BACKUP) })
                    SettingRow(Icons.Rounded.FileOpen, "Impor Export Chat WhatsApp", "File .txt / .zip", onClick = { navigator.open(Routes.IMPORT) })
                    SettingRow(Icons.Rounded.EditNote, "Arsip manual", "Tambah pesan sendiri", onClick = { navigator.open(Routes.MANUAL) })
                    SettingRow(Icons.Rounded.History, "Kebijakan penyimpanan arsip", retentionLabel(s.retentionDays, s.keepDeletedOnRetention), onClick = { showRetention = true })
                    SettingRow(
                        Icons.Rounded.DeleteForever,
                        "Hapus seluruh arsip",
                        "Permanen. Kunci enkripsi juga diganti.",
                        onClick = { showWipe = true },
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            item { SectionHeader("Tampilan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { vm.setTheme(mode) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = s.themeMode == mode, onClick = { vm.setTheme(mode) })
                            Text(if (mode == ThemeMode.DARK) "${mode.label} (bawaan)" else mode.label)
                        }
                    }
                }
            }

            item { SectionHeader("Bantuan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.PrivacyTip, "Asisten Chat Privat", "Chat diarsipkan, terkunci, kode rahasia", onClick = { navigator.open(Routes.PRIVATE_ASSISTANT) })
                    SettingRow(Icons.Rounded.HelpOutline, "Panduan backup WhatsApp resmi", "Cek tanggal backup & cara restore", onClick = { navigator.open(Routes.guide("wa_backup")) })
                    SettingRow(Icons.Rounded.Info, "Informasi aplikasi", "Versi, privasi, dan batasan teknis", onClick = { navigator.open(Routes.ABOUT) })
                }
            }
        }
    }

    when (pinFlow) {
        PinFlow.SETUP -> PinSetupDialog(
            title = "Buat PIN aplikasi",
            onDismiss = { pinFlow = PinFlow.NONE },
            onPinConfirmed = { pin ->
                pinFlow = PinFlow.NONE
                vm.enableLock(pin)
            }
        )
        PinFlow.DISABLE_VERIFY -> PinVerifyDialog(
            title = "Matikan kunci aplikasi",
            error = pinError,
            onDismiss = { pinFlow = PinFlow.NONE },
            onSubmit = { pin ->
                scope.launch {
                    pinError = vm.verifyThen(pin) { vm.disableLock() }
                    if (pinError == null) pinFlow = PinFlow.NONE
                }
            }
        )
        PinFlow.CHANGE_VERIFY -> PinVerifyDialog(
            title = "Masukkan PIN lama",
            error = pinError,
            onDismiss = { pinFlow = PinFlow.NONE },
            onSubmit = { pin ->
                scope.launch {
                    pinError = vm.verifyThen(pin) { }
                    if (pinError == null) pinFlow = PinFlow.CHANGE_NEW
                }
            }
        )
        PinFlow.CHANGE_NEW -> PinSetupDialog(
            title = "PIN baru",
            onDismiss = { pinFlow = PinFlow.NONE },
            onPinConfirmed = { pin ->
                pinFlow = PinFlow.NONE
                vm.enableLock(pin)
            }
        )
        PinFlow.NONE -> Unit
    }

    if (showAutoLock) {
        ChoiceDialog(
            title = "Kunci otomatis setelah",
            options = AUTO_LOCK_OPTIONS,
            selected = s.autoLockSeconds,
            label = ::autoLockLabel,
            onSelect = {
                vm.setAutoLock(it)
                showAutoLock = false
            },
            onDismiss = { showAutoLock = false }
        )
    }

    if (showRetention) {
        RetentionDialog(
            days = s.retentionDays,
            keepDeleted = s.keepDeletedOnRetention,
            onSave = { days, keep ->
                vm.setRetention(days, keep)
                showRetention = false
            },
            onDismiss = { showRetention = false }
        )
    }

    if (showWipe) {
        TypedConfirmDialog(
            title = "Hapus seluruh arsip?",
            message = "Semua pesan, percakapan, impor, foto profil tersimpan, riwayat backup, catatan Status & penonton, indeks media, " +
                "dan riwayat aktivitas di MessageVault akan dihapus permanen, izin folder media dilepas, lalu kunci enkripsi diganti. " +
                "Chat & media di WhatsApp serta file cadangan media di folder Anda tidak terpengaruh. Tindakan ini tidak bisa dibatalkan. " +
                "Buat backup terlebih dahulu jika perlu.",
            keyword = "HAPUS",
            confirmLabel = "Hapus permanen",
            onConfirm = {
                showWipe = false
                vm.wipeAll()
            },
            onDismiss = { showWipe = false }
        )
    }

}

private fun autoLockLabel(seconds: Int): String = when (seconds) {
    0 -> "Langsung saat meninggalkan aplikasi"
    in 1..59 -> "Setelah $seconds detik"
    else -> "Setelah ${seconds / 60} menit"
}

private fun retentionLabel(days: Int, keepDeleted: Boolean): String =
    if (days == 0) "Simpan selamanya"
    else "Hapus otomatis setelah $days hari" + if (keepDeleted) " (kecuali favorit & pesan ditarik/dihapus)" else " (kecuali favorit)"

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<Int>,
    selected: Int,
    label: (Int) -> String,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = option == selected, onClick = { onSelect(option) })
                        Text(label(option))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

@Composable
private fun RetentionDialog(days: Int, keepDeleted: Boolean, onSave: (Int, Boolean) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf(days) }
    var keep by remember { mutableStateOf(keepDeleted) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kebijakan penyimpanan arsip") },
        text = {
            Column {
                RETENTION_OPTIONS.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selected = option },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = option == selected, onClick = { selected = option })
                        Text(if (option == 0) "Simpan selamanya" else "$option hari")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = keep, onCheckedChange = { keep = it })
                    Spacer(Modifier.padding(4.dp))
                    Text("Jangan hapus pesan yang ditarik/dihapus", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Pesan favorit tidak pernah dihapus otomatis. Pembersihan berjalan di latar belakang (±6 jam sekali).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected, keep) }) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
