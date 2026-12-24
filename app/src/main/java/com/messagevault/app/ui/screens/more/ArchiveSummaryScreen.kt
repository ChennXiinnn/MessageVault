package com.messagevault.app.ui.screens.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.data.db.ArchiveStats
import com.messagevault.app.ui.common.ChartCard
import com.messagevault.app.ui.common.ColumnChart
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.StatTile
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ArchiveSummary(val stats: ArchiveStats = ArchiveStats.EMPTY, val daily: List<Pair<LocalDate, Int>> = emptyList())

class ArchiveSummaryViewModel(container: AppContainer) : ViewModel() {
    val state: StateFlow<ArchiveSummary> = combine(container.archive.observeStats(), container.archive.observeDailyIncoming(7)) { stats, daily -> ArchiveSummary(stats, daily) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArchiveSummary())
}

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.forLanguageTag("id-ID"))
private val weekdayFormat = DateTimeFormatter.ofPattern("EEE", Locale.forLanguageTag("id-ID"))

/** Isi arsip pesan dalam angka: semuanya hitungan dari pesan yang tersimpan. */
@Composable
fun ArchiveSummaryScreen(navigator: Navigator) {
    val vm = vaultViewModel { ArchiveSummaryViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val panel = LocalPanel.current
    VaultScaffold(title = "Ringkasan arsip", subtitle = "Semua pesan WhatsApp yang tersimpan", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val st = s.stats
            val tiles = listOf(
                Triple("Pesan", st.totalMessages, Icons.Outlined.Inventory2) to { navigator.openTopLevel(Routes.MESSAGES) },
                Triple("Pengirim", st.totalSenders, Icons.Outlined.Person) to null,
                Triple("Grup", st.totalGroups, Icons.Outlined.Groups) to null,
                Triple("Ditarik atau dihapus", st.deletedAfterArchive, Icons.Outlined.DeleteSweep) to { navigator.open(Routes.RECOVERY) },
                Triple("Dari notifikasi", st.notificationMessages, Icons.Outlined.Notifications) to null,
                Triple("Dari impor", st.importedMessages, Icons.Outlined.FileOpen) to null,
                Triple("Ditulis manual", st.manualMessages, Icons.Outlined.EditNote) to null,
                Triple("Favorit", st.favoriteMessages, Icons.Outlined.StarOutline) to null
            )
            for (row in tiles.chunked(2)) item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((tile, onClick) in row) StatTile(tile.first, Format.number(tile.second), tile.third, panel.ink2, Modifier.weight(1f), onClick = onClick)
                }
            }
            if (s.daily.isNotEmpty()) item {
                val days = s.daily
                Spacer(Modifier.height(4.dp))
                ChartCard(
                    title = "Pesan masuk 7 hari terakhir",
                    subtitle = "Dari notifikasi WhatsApp yang diarsipkan",
                    table = days.map { (d, c) -> dayFormat.format(d) to "${Format.number(c)} pesan" }
                ) {
                    ColumnChart(
                        values = days.map { it.second },
                        labels = days.map { weekdayFormat.format(it.first) },
                        describe = { i -> "${dayFormat.format(days[i].first)}: ${Format.number(days[i].second)} pesan" }
                    )
                }
            }
        }
    }
}
