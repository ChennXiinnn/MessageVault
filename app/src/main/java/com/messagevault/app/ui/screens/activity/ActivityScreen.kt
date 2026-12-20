package com.messagevault.app.ui.screens.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.data.repo.ActivityItem
import com.messagevault.app.data.repo.ActivityRepository
import com.messagevault.app.data.repo.ActivityType
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

fun activityIcon(type: ActivityType): ImageVector = when (type) {
    ActivityType.STATUS_NEW -> Icons.Rounded.Visibility
    ActivityType.STATUS_VIEWERS -> Icons.Rounded.People
    ActivityType.VIEW_ONCE -> Icons.Rounded.Timer
    ActivityType.RESEND_REQUEST -> Icons.AutoMirrored.Rounded.Reply
    ActivityType.MEDIA_FOLDER -> Icons.Rounded.Folder
    ActivityType.MEDIA_SCAN -> Icons.Rounded.PhotoLibrary
    ActivityType.MEDIA_BACKUP -> Icons.Rounded.Backup
    ActivityType.CALIBRATION -> Icons.Rounded.Tune
}

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityViewModel(container: AppContainer) : ViewModel() {
    val type = MutableStateFlow<ActivityType?>(null)
    val items: StateFlow<List<ActivityItem>?> = type.flatMapLatest { container.activityLog.observe(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val FILTERS = listOf(
    null to "Semua",
    ActivityType.STATUS_VIEWERS to "Penonton",
    ActivityType.STATUS_NEW to "Status",
    ActivityType.VIEW_ONCE to "Sekali lihat",
    ActivityType.MEDIA_SCAN to "Pindai",
    ActivityType.MEDIA_BACKUP to "Cadangan",
    ActivityType.MEDIA_FOLDER to "Folder",
    ActivityType.RESEND_REQUEST to "Kirim ulang"
)

@Composable
fun ActivityScreen(navigator: Navigator) {
    val vm = vaultViewModel { ActivityViewModel(it) }
    val type by vm.type.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val list = items.orEmpty()

    VaultScaffold(
        title = "Riwayat aktivitas",
        subtitle = "Disimpan ${ActivityRepository.RETENTION_DAYS} hari, terenkripsi",
        onBack = { navigator.back() },
        belowTopBar = {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FILTERS) { (t, label) ->
                    FilterChip(selected = type == t, onClick = { vm.type.value = t }, label = { Text(label) })
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (items != null && list.isEmpty()) {
                item { EmptyState(Icons.Rounded.History, "Belum ada aktivitas", "Pencatatan penonton Status, media sekali lihat, pemindaian, dan cadangan media akan muncul di sini.") }
            }
            var lastDay = Long.MIN_VALUE
            list.forEach { a ->
                val day = Format.dayKey(a.occurredAt)
                if (day != lastDay) {
                    lastDay = day
                    item(key = "d-$day") { SectionHeader(Format.dayHeader(a.occurredAt)) }
                }
                item(key = a.id) {
                    VaultCard(
                        onClick = targetFor(a)?.let { route -> { navigator.go(route) } },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(activityIcon(a.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.summary, style = MaterialTheme.typography.bodyMedium)
                                Text("${a.type.label} · ${Format.time(a.occurredAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun targetFor(a: ActivityItem): String? = when (a.type) {
    ActivityType.STATUS_NEW, ActivityType.STATUS_VIEWERS -> a.refId?.let { Routes.statusDetail(it) }
    ActivityType.MEDIA_FOLDER, ActivityType.MEDIA_SCAN -> Routes.MEDIA_FOLDERS
    ActivityType.MEDIA_BACKUP, ActivityType.VIEW_ONCE, ActivityType.RESEND_REQUEST -> Routes.MEDIA
    ActivityType.CALIBRATION -> Routes.STATUS_SETUP
}
