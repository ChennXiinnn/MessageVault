package com.messagevault.app.ui.screens.permissions

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.data.repo.MediaTreeItem
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.AccessibilityControl
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.service.ListenerStatus
import com.messagevault.app.service.StatusReaderState
import com.messagevault.app.ui.common.CheckLine
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.status.readerStatusText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

data class PermissionSnapshot(
    val notificationAccess: Boolean = false,
    val accessibility: Boolean = false,
    val appNotifications: Boolean = false,
    val batteryUnrestricted: Boolean = true
)

class PermissionsHubViewModel(private val container: AppContainer) : ViewModel() {
    val snapshot = MutableStateFlow(PermissionSnapshot())
    val link: StateFlow<SendLink?> = container.send.link
    val trees: StateFlow<List<MediaTreeItem>> = container.media.observeTrees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun refresh() {
        val app = container.app
        snapshot.value = PermissionSnapshot(
            notificationAccess = ListenerControl.isPermissionGranted(app),
            accessibility = AccessibilityControl.isEnabled(app),
            appNotifications = NotificationManagerCompat.from(app).areNotificationsEnabled(),
            batteryUnrestricted = ListenerControl.isIgnoringBatteryOptimizations(app)
        )
    }

    fun backupFolderLabel(): String? = container.media.backupFolderLabel(settings.value.mediaBackupTreeUri)
}

@Composable
fun PermissionsHubScreen(navigator: Navigator) {
    val vm = vaultViewModel { PermissionsHubViewModel(it) }
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val trees by vm.trees.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val link by vm.link.collectAsStateWithLifecycle()
    val listenerConnected by ListenerStatus.connected.collectAsStateWithLifecycle()
    val readerConnected by StatusReaderState.connected.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    val context = LocalContext.current
    val validTrees = trees.count { it.permissionValid }
    val backupLabel = vm.backupFolderLabel()

    VaultScaffold(title = "Izin aplikasi", subtitle = "Semua izin diberikan sendiri oleh pemilik HP", onBack = { navigator.back() }) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard {
                    CheckLine("Notification Access", snap.notificationAccess, if (snap.notificationAccess) (if (listenerConnected) "Aktif · arsip pesan & media sekali lihat" else "Diizinkan, layanan belum tersambung") else "Belum diizinkan · arsip pesan tidak berjalan")
                    CheckLine("Aksesibilitas (Story Analytics)", snap.accessibility, readerStatusText(snap.accessibility, readerConnected), warningInsteadOfError = true)
                    CheckLine("Folder media (Storage Access Framework)", validTrees > 0, if (validTrees > 0) "$validTrees folder diizinkan" else "Belum ada folder dipilih", warningInsteadOfError = true)
                    CheckLine("Folder cadangan media", backupLabel != null, backupLabel ?: "Belum dipilih", warningInsteadOfError = true)
                    CheckLine("Notifikasi aplikasi", snap.appNotifications, if (snap.appNotifications) "Diizinkan (hanya untuk Uji mandiri)" else "Tidak diizinkan (hanya dipakai Uji mandiri)", warningInsteadOfError = true)
                    CheckLine("Bebas optimasi baterai", snap.batteryUnrestricted, if (snap.batteryUnrestricted) "Layanan tidak dibatasi sistem" else "Sistem bisa menghentikan layanan di latar", warningInsteadOfError = true)
                    CheckLine("Internet", true, link?.let { if (it.paused) "Dijeda · hanya ke ${it.host}" else "Hanya ke ${it.host}: mengirim laporan${if (it.sheet) " serta membaca isi sheet" else ""}" } ?: "Tidak dipakai · hanya untuk mengirim laporan ke Base Control dan membaca isi sheet, bila Anda menyambungkannya")
                    CheckLine("Kunci aplikasi", settings.appLockEnabled, if (settings.appLockEnabled) "PIN${if (settings.biometricEnabled) " + sidik jari" else ""}" else "Tidak aktif", warningInsteadOfError = true)
                }
            }
            item { SectionHeader("Kelola") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.NotificationsActive, "Notification Access", "Membaca notifikasi WhatsApp untuk diarsipkan", onClick = { ListenerControl.openPermissionSettings(context) })
                    SettingRow(Icons.Rounded.Accessibility, "Aksesibilitas", "Membaca layar \"Dilihat oleh\" untuk Story Analytics", onClick = { navigator.open(Routes.STATUS_SETUP) })
                    SettingRow(Icons.Rounded.Folder, "Folder media", "Pilih / cabut folder media WhatsApp", onClick = { navigator.open(Routes.MEDIA_FOLDERS) })
                    SettingRow(Icons.Rounded.SdStorage, "Folder cadangan", "Atur di Media → Cadangan", onClick = { navigator.go(Routes.MEDIA) })
                    SettingRow(Icons.Rounded.Notifications, "Notifikasi aplikasi", "Pengaturan notifikasi MessageVault", onClick = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            ListenerControl.openAppDetails(context)
                        }
                    })
                    SettingRow(Icons.Rounded.BatteryChargingFull, "Optimasi baterai", "Panduan agar layanan tidak dihentikan", onClick = { navigator.open(Routes.guide("battery")) })
                    SettingRow(Icons.Rounded.CloudUpload, "Kirim ke Base Control", "Satu-satunya yang memakai internet. Sambungkan, jeda, atau putuskan", onClick = { navigator.open(Routes.SEND) })
                    SettingRow(Icons.Rounded.Fingerprint, "Kunci aplikasi", "PIN & sidik jari di Pengaturan", onClick = { navigator.go(Routes.SETTINGS) })
                }
            }
            item { SectionHeader("Tidak pernah diminta") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        Icons.Rounded.Block,
                        "Kontak, SMS, akses semua file, root",
                        "Aplikasi tidak mendeklarasikan izin READ_CONTACTS, READ_SMS, MANAGE_EXTERNAL_STORAGE, atau READ_MEDIA_*."
                    )
                }
                Text(
                    "Mencabut izin bisa dilakukan kapan saja dari Pengaturan Android. Data yang sudah tersimpan tetap ada sampai Anda menghapusnya di aplikasi ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp)
                )
            }
        }
    }
}
