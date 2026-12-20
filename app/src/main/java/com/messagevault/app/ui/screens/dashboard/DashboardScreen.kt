package com.messagevault.app.ui.screens.dashboard

import android.app.Application
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.data.db.ArchiveStats
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.data.settings.Diagnostics
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.service.ListenerStatus
import com.messagevault.app.ui.common.CheckLine
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.IconBadge
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.StatTile
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Environment(
    val permissionGranted: Boolean = false,
    val whatsappInstalled: Boolean = false,
    val whatsappBusinessInstalled: Boolean = false,
    val batteryUnrestricted: Boolean = true
)

data class DashboardState(
    val stats: ArchiveStats = ArchiveStats.EMPTY,
    val settings: AppSettings = AppSettings(),
    val diagnostics: Diagnostics = Diagnostics(),
    val connected: Boolean = false,
    val env: Environment = Environment()
) {
    val fullyActive: Boolean get() = env.permissionGranted && settings.archivingEnabled && connected
}

class DashboardViewModel(private val container: AppContainer) : ViewModel() {
    private val app: Application = container.app
    private val env = MutableStateFlow(Environment())

    val state: StateFlow<DashboardState> = combine(
        container.archive.observeStats(),
        container.settings.settings,
        container.diagnostics.diagnostics,
        ListenerStatus.connected,
        env
    ) { stats, settings, diagnostics, connected, environment ->
        DashboardState(stats, settings, diagnostics, connected, environment)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    fun refreshEnvironment() {
        env.value = Environment(
            permissionGranted = ListenerControl.isPermissionGranted(app),
            whatsappInstalled = ListenerControl.isAppInstalled(app, MonitoredApps.WHATSAPP),
            whatsappBusinessInstalled = ListenerControl.isAppInstalled(app, MonitoredApps.WHATSAPP_BUSINESS),
            batteryUnrestricted = ListenerControl.isIgnoringBatteryOptimizations(app)
        )
    }

    /** Tombol "Aktifkan Pengarsipan": mengerjakan langkah yang masih kurang. */
    fun activate(openPermission: () -> Unit) {
        val s = state.value
        when {
            !s.env.permissionGranted -> openPermission()
            !s.settings.archivingEnabled -> viewModelScope.launch { container.settings.setArchivingEnabled(true) }
            !s.connected -> ListenerControl.forceRebind(app)
        }
    }

    fun lockNow() = container.appLock.lockNow()
}

@Composable
fun DashboardScreen(navigator: Navigator) {
    val vm = vaultViewModel { DashboardViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshEnvironment() }
    val status = LocalStatusColors.current

    VaultScaffold(
        title = "MessageVault",
        subtitle = "Arsip pesan WhatsApp pribadi",
        topLevel = true,
        leading = { IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), 36.dp) },
        actions = {
            if (state.settings.appLockEnabled) {
                IconButton(onClick = vm::lockNow) { Icon(Icons.Outlined.Lock, contentDescription = "Kunci sekarang") }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            item {
                ServiceStatusCard(
                    state = state,
                    onActivate = { vm.activate { navigator.open(Routes.PERMISSION) } },
                    onDiagnostics = { navigator.open(Routes.DIAGNOSTICS) }
                )
            }

            item { SectionHeader("Ringkasan arsip") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(
                        "Pesan diarsipkan", Format.number(state.stats.totalMessages), Icons.Rounded.Archive,
                        MaterialTheme.colorScheme.primary, Modifier.weight(1f), onClick = { navigator.openTopLevel(Routes.MESSAGES) }
                    )
                    StatTile(
                        "Pengirim", Format.number(state.stats.totalSenders), Icons.Rounded.Person,
                        MaterialTheme.colorScheme.secondary, Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(
                        "Grup", Format.number(state.stats.totalGroups), Icons.Rounded.Groups,
                        MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)
                    )
                    StatTile(
                        "Ditarik/dihapus setelah diarsipkan", Format.number(state.stats.deletedAfterArchive),
                        Icons.Rounded.DeleteSweep, MaterialTheme.colorScheme.error, Modifier.weight(1f),
                        onClick = { navigator.openTopLevel(Routes.RECOVERY) }
                    )
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
                VaultCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MiniStat("Notifikasi", state.stats.notificationMessages)
                        MiniStat("Impor", state.stats.importedMessages)
                        MiniStat("Manual", state.stats.manualMessages)
                        MiniStat("Favorit", state.stats.favoriteMessages)
                    }
                }
            }

            if (state.env.permissionGranted && !state.env.batteryUnrestricted) {
                item {
                    Spacer(Modifier.height(12.dp))
                    VaultCard(
                        containerColor = status.warningContainer,
                        onClick = { navigator.open(Routes.guide("battery")) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.BatteryAlert, contentDescription = null, tint = status.onWarningContainer)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Optimasi baterai masih aktif", style = MaterialTheme.typography.titleSmall, color = status.onWarningContainer)
                                Text(
                                    "Di beberapa merek HP, sistem bisa menghentikan layanan pengarsipan. Ketuk untuk panduan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = status.onWarningContainer
                                )
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Aksi cepat") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.FileOpen, "Impor Export Chat", "Masukkan riwayat chat dari file .txt/.zip WhatsApp", onClick = { navigator.open(Routes.IMPORT) })
                    SettingRow(Icons.Rounded.EditNote, "Arsip manual", "Tambahkan pesan sendiri ke arsip", onClick = { navigator.open(Routes.MANUAL) })
                    SettingRow(Icons.Rounded.Backup, "Backup & Restore", "Ekspor/impor arsip terenkripsi", onClick = { navigator.open(Routes.BACKUP) })
                    SettingRow(Icons.Rounded.PrivacyTip, "Asisten Chat Privat", "Chat diarsipkan, terkunci, & kode rahasia", onClick = { navigator.open(Routes.PRIVATE_ASSISTANT) })
                    SettingRow(Icons.Rounded.Forum, "Semua percakapan", "${Format.number(state.stats.totalConversations)} percakapan tersimpan", onClick = { navigator.openTopLevel(Routes.MESSAGES) })
                }
            }

            if (!state.env.whatsappInstalled && !state.env.whatsappBusinessInstalled) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "WhatsApp / WhatsApp Business tidak terdeteksi di HP ini. Pengarsipan otomatis baru bekerja jika salah satunya terpasang.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(Format.number(value), style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ServiceStatusCard(state: DashboardState, onActivate: () -> Unit, onDiagnostics: () -> Unit) {
    val status = LocalStatusColors.current
    val (headline, color, container) = when {
        state.fullyActive -> Triple("Pengarsipan aktif", status.success, status.successContainer)
        !state.env.permissionGranted -> Triple("Izin notifikasi belum diberikan", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer)
        !state.settings.archivingEnabled -> Triple("Pengarsipan dimatikan", status.warning, status.warningContainer)
        else -> Triple("Layanan belum tersambung", status.warning, status.warningContainer)
    }
    VaultCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(container),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(headline, style = MaterialTheme.typography.titleMedium, color = color, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        CheckLine("Izin Notification Access", state.env.permissionGranted, if (state.env.permissionGranted) "Diberikan oleh pemilik HP" else "Diperlukan untuk membaca notifikasi WhatsApp")
        CheckLine("Layanan pengarsipan", state.connected, if (state.connected) "Tersambung ke sistem notifikasi" else "Belum tersambung", warningInsteadOfError = state.env.permissionGranted)
        CheckLine("Pengarsipan otomatis", state.settings.archivingEnabled, if (state.settings.archivingEnabled) "Aktif" else "Dimatikan di Pengaturan", warningInsteadOfError = true)
        val lastCapture = state.stats.lastCaptureAt ?: 0L
        CheckLine(
            "Terakhir menangkap notifikasi",
            lastCapture > 0,
            if (lastCapture > 0) Format.relative(lastCapture) else "Belum ada pesan WhatsApp yang tertangkap",
            warningInsteadOfError = true
        )
        Spacer(Modifier.height(12.dp))
        if (!state.fullyActive) {
            Button(onClick = onActivate, modifier = Modifier.fillMaxWidth()) { Text("Aktifkan Pengarsipan") }
        }
        OutlinedButton(onClick = onDiagnostics, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.fullyActive) "Uji & diagnostik layanan" else "Lihat diagnostik")
        }
    }
}
