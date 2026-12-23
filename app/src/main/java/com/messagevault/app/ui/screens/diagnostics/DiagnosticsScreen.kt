package com.messagevault.app.ui.screens.diagnostics

import android.Manifest
import android.app.Application
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.messagevault.app.data.settings.Diagnostics
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.service.ListenerStatus
import com.messagevault.app.service.SelfTestRunner
import com.messagevault.app.service.WorkScheduler
import com.messagevault.app.ui.common.CheckLine
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.SectionHeader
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
import java.util.UUID

class DiagnosticsViewModel(private val container: AppContainer) : ViewModel() {
    private val app: Application = container.app

    data class Env(
        val permission: Boolean = false,
        val waInstalled: Boolean = false,
        val wabInstalled: Boolean = false,
        val battery: Boolean = false,
        val archiving: Boolean = true,
        val canPost: Boolean = false
    )

    sealed interface TestState {
        data object Idle : TestState
        data class Running(val current: SelfTestRunner.Scenario) : TestState
        data class Done(val results: List<SelfTestRunner.ScenarioResult>) : TestState
        data class Blocked(val reason: String) : TestState
    }

    val env = MutableStateFlow(Env())
    val diagnostics: StateFlow<Diagnostics> = container.diagnostics.diagnostics
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Diagnostics())
    val connected: StateFlow<Boolean> = ListenerStatus.connected
    val crypto: StateFlow<CryptoManager.Status> = container.crypto.status
    val test = MutableStateFlow<TestState>(TestState.Idle)
    val delayedResult = MutableStateFlow<SelfTestRunner.ScenarioResult?>(null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events

    fun refresh() {
        viewModelScope.launch {
            env.value = Env(
                permission = ListenerControl.isPermissionGranted(app),
                waInstalled = ListenerControl.isAppInstalled(app, MonitoredApps.WHATSAPP),
                wabInstalled = ListenerControl.isAppInstalled(app, MonitoredApps.WHATSAPP_BUSINESS),
                battery = ListenerControl.isIgnoringBatteryOptimizations(app),
                archiving = container.settings.current().archivingEnabled,
                canPost = container.selfTest.canPostNotifications()
            )
        }
    }

    fun reconnect() {
        ListenerControl.forceRebind(app)
        viewModelScope.launch {
            container.diagnostics.recordRebindRequest(System.currentTimeMillis())
            _events.emit("Permintaan sambung ulang dikirim ke sistem")
        }
    }

    fun runMaintenance() {
        WorkScheduler.runMaintenanceNow(app)
        _events.tryEmit("Pemeliharaan dijalankan di latar belakang")
    }

    fun resetCounters() {
        viewModelScope.launch {
            container.diagnostics.resetCounters()
            _events.emit("Statistik direset")
        }
    }

    fun runSelfTest() {
        viewModelScope.launch {
            when (val readiness = container.selfTest.readiness()) {
                is SelfTestRunner.Readiness.NotReady -> {
                    test.value = TestState.Blocked(readiness.reason)
                }
                SelfTestRunner.Readiness.Ready -> {
                    val results = container.selfTest.runAll { scenario -> test.value = TestState.Running(scenario) }
                    test.value = TestState.Done(results)
                }
            }
        }
    }

    fun scheduleScreenOffTest() {
        viewModelScope.launch {
            when (val readiness = container.selfTest.readiness()) {
                is SelfTestRunner.Readiness.NotReady -> _events.emit(readiness.reason)
                SelfTestRunner.Readiness.Ready -> {
                    val tag = "${SelfTestRunner.TAG_PREFIX}-delayed-${UUID.randomUUID().toString().take(5)}"
                    container.diagnostics.setDelayedTest(tag, System.currentTimeMillis())
                    WorkScheduler.scheduleDelayedProbe(app, tag, 20)
                    delayedResult.value = null
                    _events.emit("Matikan layar sekarang. Nyalakan lagi setelah ±40 detik, lalu tekan \"Periksa hasil\".")
                }
            }
        }
    }

    fun checkScreenOffTest() {
        viewModelScope.launch {
            val tag = diagnostics.value.delayedTestTag
            if (tag == null) {
                _events.emit("Belum ada uji layar mati yang dijadwalkan")
                return@launch
            }
            delayedResult.value = container.selfTest.verifyDelayedProbe(tag)
        }
    }

    fun clearSimulation() {
        viewModelScope.launch {
            val removed = container.selfTest.clearSimulationData()
            container.diagnostics.setDelayedTest(null, 0)
            test.value = TestState.Idle
            delayedResult.value = null
            _events.emit("$removed percakapan simulasi dihapus")
        }
    }
}

@Composable
fun DiagnosticsScreen(navigator: Navigator) {
    val vm = vaultViewModel { DiagnosticsViewModel(it) }
    val context = LocalContext.current
    val env by vm.env.collectAsStateWithLifecycle()
    val d by vm.diagnostics.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val crypto by vm.crypto.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val delayed by vm.delayedResult.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refresh()
        if (it) vm.runSelfTest()
    }
    val startSelfTest = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !env.canPost) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.runSelfTest()
        }
    }

    VaultScaffold(title = "Diagnostik", subtitle = "Kesehatan layanan pengarsipan", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item { SectionHeader("Pemeriksaan") }
            item {
                VaultCard {
                    CheckLine("Izin Notification Access", env.permission, if (env.permission) "Diberikan" else "Belum diberikan — wajib untuk pengarsipan otomatis")
                    CheckLine("Listener tersambung (proses ini)", connected, if (connected) "Sistem sedang mengirim notifikasi ke MessageVault" else "Belum terikat. Coba \"Sambungkan ulang\".", warningInsteadOfError = !env.permission)
                    CheckLine("Pengarsipan otomatis", env.archiving, if (env.archiving) "Aktif" else "Dimatikan di Pengaturan", warningInsteadOfError = true)
                    CheckLine("WhatsApp terpasang", env.waInstalled || env.wabInstalled, listOfNotNull(
                        if (env.waInstalled) "WhatsApp" else null,
                        if (env.wabInstalled) "WhatsApp Business" else null
                    ).joinToString(" & ").ifBlank { "Tidak terdeteksi" }, warningInsteadOfError = true)
                    CheckLine("Bebas optimasi baterai", env.battery, if (env.battery) "Ya" else "Disarankan untuk merek HP yang agresif mematikan aplikasi", warningInsteadOfError = true)
                    CheckLine(
                        "Kunci enkripsi",
                        crypto is CryptoManager.Status.Ready,
                        when (val c = crypto) {
                            CryptoManager.Status.Ready -> "Siap (Android Keystore)"
                            CryptoManager.Status.NotLoaded -> "Belum dimuat"
                            is CryptoManager.Status.Failed -> c.message
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::reconnect) { Text("Sambungkan ulang") }
                        OutlinedButton(onClick = { ListenerControl.openBatterySettings(context) }) { Text("Baterai") }
                    }
                    if (!env.permission) {
                        TextButton(onClick = { navigator.open(Routes.PERMISSION) }) { Text("Berikan izin Notification Access") }
                    }
                }
            }

            item { SectionHeader("Statistik layanan") }
            item {
                VaultCard {
                    Stat("Notifikasi WhatsApp diproses", Format.number(d.notificationsSeen))
                    Stat("Pesan baru tersimpan", Format.number(d.messagesSaved))
                    Stat("Duplikat dilewati", Format.number(d.duplicatesSkipped))
                    Stat("Notifikasi dilewati", Format.number(d.notificationsSkipped))
                    d.lastSkipReason?.let { Stat("Alasan terakhir dilewati", it) }
                    Stat("Penarikan terdeteksi", Format.number(d.revocationsDetected))
                    Stat("Kemungkinan ditarik", Format.number(d.possibleRevocations))
                    Stat("Notifikasi terakhir", Format.relative(d.lastNotificationAt))
                    Stat("Pesan terakhir tersimpan", Format.relative(d.lastCaptureAt))
                    Stat("Terakhir tersambung", Format.relative(d.lastConnectedAt))
                    Stat("Terakhir terputus", Format.relative(d.lastDisconnectedAt))
                    Stat("Permintaan sambung ulang", Format.relative(d.lastRebindRequestAt))
                    Stat("Pemeliharaan terakhir", Format.relative(d.lastMaintenanceAt))
                    d.lastRemovalReason?.let { Stat("Notifikasi terakhir hilang karena", it) }
                    Stat("Error", Format.number(d.errorCount))
                    d.lastError?.let { Stat("Error terakhir (${Format.relative(d.lastErrorAt)})", it) }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::runMaintenance) { Text("Jalankan pemeliharaan") }
                        TextButton(onClick = vm::resetCounters) { Text("Reset") }
                    }
                }
            }

            item { SectionHeader("Uji mandiri (data simulasi)") }
            item {
                VaultCard {
                    Text(
                        "MessageVault mengirim notifikasi simulasi bergaya WhatsApp dari aplikasinya sendiri, lalu memeriksa " +
                            "apakah layanan menangkap dan menyimpannya dengan benar di HP ini. Data simulasi tersimpan di " +
                            "percakapan berlabel \"Simulasi\" dan bisa dihapus kapan saja.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    when (val t = test) {
                        DiagnosticsViewModel.TestState.Idle -> Button(onClick = startSelfTest, modifier = Modifier.fillMaxWidth()) { Text("Jalankan ${SelfTestRunner.Scenario.entries.size} skenario uji") }
                        is DiagnosticsViewModel.TestState.Running -> {
                            Text("Menguji: ${t.current.title}…", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { (t.current.ordinal + 1f) / SelfTestRunner.Scenario.entries.size },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        is DiagnosticsViewModel.TestState.Blocked -> {
                            Text(t.reason, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = startSelfTest, modifier = Modifier.fillMaxWidth()) { Text("Coba lagi") }
                        }
                        is DiagnosticsViewModel.TestState.Done -> {
                            val passed = t.results.count { it.passed }
                            Text(
                                "Hasil: $passed dari ${t.results.size} skenario lulus",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (passed == t.results.size) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.height(6.dp))
                            t.results.forEach { r ->
                                CheckLine(r.scenario.title, r.passed, "${r.scenario.expectation}\n→ ${r.detail}")
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = startSelfTest, modifier = Modifier.fillMaxWidth()) { Text("Jalankan ulang") }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
                VaultCard {
                    Text("Uji pesan masuk saat layar mati", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "1) Tekan \"Kirim dalam 20 detik\". 2) Langsung matikan layar. 3) Nyalakan lagi setelah ±40 detik. " +
                            "4) Tekan \"Periksa hasil\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (d.delayedTestTag != null) {
                        Text(
                            "Uji terakhir dijadwalkan ${Format.relative(d.delayedTestScheduledAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    delayed?.let { CheckLine("Hasil uji layar mati", it.passed, it.detail) }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::scheduleScreenOffTest) { Text("Kirim dalam 20 detik") }
                        OutlinedButton(onClick = vm::checkScreenOffTest) { Text("Periksa hasil") }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = vm::clearSimulation) { Text("Hapus data simulasi", color = MaterialTheme.colorScheme.error) }
                Text(
                    "Catatan: uji simulasi membuktikan jalur Android (listener → parser → database) di HP ini. Perilaku " +
                        "aplikasi WhatsApp asli (misalnya cara notifikasi berubah saat pesan ditarik) tetap perlu dicek dengan " +
                        "pesan sungguhan, karena bisa berbeda antar versi WhatsApp.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Spacer(Modifier.padding(4.dp))
        Column(horizontalAlignment = androidx.compose.ui.Alignment.End, modifier = Modifier.weight(1f)) {
            Text(value, style = MaterialTheme.typography.bodySmall)
        }
    }
}
