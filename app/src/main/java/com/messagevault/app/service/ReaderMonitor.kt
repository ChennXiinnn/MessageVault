package com.messagevault.app.service

import android.content.Context
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.reader.ReaderFacts
import com.messagevault.app.core.reader.ReaderHealth
import com.messagevault.app.core.reader.ReaderReport
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.db.ReaderCountsRow
import com.messagevault.app.data.settings.DiagnosticsRepository
import com.messagevault.app.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keadaan pembaca laporan yang ditampilkan di Beranda: fakta dari HP ditambah kesimpulannya. */
data class ReaderState(val facts: ReaderFacts, val report: ReaderReport, val problems: List<ReaderReport>)

/**
 * Mengumpulkan fakta untuk [ReaderHealth] dan menjaga layanan pembaca tetap tersambung: dicek saat aplikasi dibuka,
 * sesudah diperbarui, dan berkala, bukan menunggu pengguna menyadarinya.
 */
class ReaderMonitor(
    context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val diagnostics: DiagnosticsRepository,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val environment = MutableStateFlow(Environment())
    private val settled = MutableStateFlow(false)
    private var watching: Job? = null

    private data class Environment(val permission: Boolean = false, val whatsApp: Boolean = true, val battery: Boolean = true)

    /** Izin dan setelan HP bisa berubah di luar aplikasi: dibaca ulang tiap kali layar kembali terlihat. */
    fun refresh() {
        environment.value = Environment(
            permission = ListenerControl.isPermissionGranted(appContext),
            whatsApp = ListenerControl.isAppInstalled(appContext, MonitoredApps.WHATSAPP) || ListenerControl.isAppInstalled(appContext, MonitoredApps.WHATSAPP_BUSINESS),
            battery = ListenerControl.isIgnoringBatteryOptimizations(appContext)
        )
        ensureConnected()
    }

    /** Bila izinnya ada tetapi layanannya tidak tersambung: minta diikat ulang, lalu paksa bila masih tidak tersambung. */
    fun ensureConnected() {
        if (watching?.isActive == true) return
        watching = scope.launch {
            if (ListenerStatus.connected.value || !ListenerControl.isPermissionGranted(appContext) || !settings.current().archivingEnabled) {
                settled.value = true
                return@launch
            }
            delay(2_500)
            if (!ListenerStatus.connected.value) {
                ListenerControl.requestRebind(appContext)
                diagnostics.recordRebindRequest(System.currentTimeMillis())
                delay(4_000)
            }
            if (!ListenerStatus.connected.value) {
                ListenerControl.forceRebind(appContext)
                delay(4_000)
            }
            settled.value = true
        }
    }

    private val ticks: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val counts: Flow<ReaderCountsRow> = ticks.map { it / HOUR_MS }.distinctUntilChanged()
        .flatMapLatest { hour -> db.assistantDao().observeReaderCounts(hour * HOUR_MS - ReaderHealth.DAY_MS, MonitoredApps.SIMULATION) }

    private data class Live(val connected: Boolean, val settled: Boolean, val environment: Environment, val now: Long)

    val state: Flow<ReaderState> = combine(
        combine(ListenerStatus.connected, settled, environment, ticks) { c, s, e, now -> Live(c, s, e, now) },
        settings.settings,
        diagnostics.diagnostics,
        combine(db.bdDao().observeGroupCount(), db.assistantDao().observeKnownGroups(MonitoredApps.SIMULATION)) { a, b -> a to b },
        counts
    ) { live, s, d, groups, c ->
        val now = maxOf(live.now, d.lastNotificationAt, c.lastRead ?: 0, c.lastHidden ?: 0)
        val facts = ReaderFacts(
            now = now, whatsAppInstalled = live.environment.whatsApp, permission = live.environment.permission, archiving = s.archivingEnabled,
            connected = if (live.connected) true else if (live.settled) false else null, batteryUnrestricted = live.environment.battery,
            groupsSelected = groups.first, groupsKnown = groups.second, allGroups = s.bdAllGroups, lastNotificationAt = d.lastNotificationAt,
            listeningSince = d.lastConnectedAt, lastReadAt = c.lastRead ?: 0, read24h = c.read, lastHiddenAt = maxOf(c.lastHidden ?: 0, d.lastHiddenAt),
            hidden24h = c.hidden, testHidden = d.readTestHidden && now - d.readTestAt <= 7 * ReaderHealth.DAY_MS
        )
        ReaderState(facts, ReaderHealth.diagnose(facts), ReaderHealth.problems(facts))
    }.flowOn(Dispatchers.Default)

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
