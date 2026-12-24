package com.messagevault.app.ui.screens.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.stats.StatsMath
import com.messagevault.app.core.status.TimeExpressionParser
import com.messagevault.app.data.repo.ConversationSummary
import com.messagevault.app.data.repo.StatusPostItem
import com.messagevault.app.data.repo.StatusSummary
import com.messagevault.app.data.repo.StatusViewerItem
import com.messagevault.app.data.repo.ViewerProfile
import com.messagevault.app.data.repo.ViewerRanking
import com.messagevault.app.service.AccessibilityControl
import com.messagevault.app.service.StatusReaderState
import com.messagevault.app.ui.common.ChartCard
import com.messagevault.app.ui.common.ColumnChart
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.ConversationAvatar
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LineChart
import com.messagevault.app.ui.common.Pill
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.StatTile
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Keterangan baku: data yang memang tidak disediakan WhatsApp. */
const val REPLAYS_UNAVAILABLE =
    "Tidak tersedia — WhatsApp tidak menampilkan jumlah pemutaran ulang, jadi MessageVault tidak menampilkan angka apa pun (tidak ada perkiraan)."

private val CUMULATIVE_CHECKPOINTS = listOf(15, 30, 60, 120, 240, 480, 720, 1440)
private val CUMULATIVE_LABELS = listOf("15m", "30m", "1j", "2j", "4j", "8j", "12j", "24j")

fun postedLabel(p: StatusPostItem): String = when {
    p.postedAt != null -> {
        val approx = if (p.postedPrecision == TimeExpressionParser.Precision.RELATIVE) "± " else ""
        "Diunggah $approx${Format.dateTime(p.postedAt)}"
    }
    else -> "Waktu unggah tidak terbaca · dibaca ${Format.dateTime(p.firstCapturedAt)}"
}

fun viewedLabel(v: StatusViewerItem): String = when {
    v.viewedAt != null -> {
        val approx = if (v.viewedPrecision == TimeExpressionParser.Precision.RELATIVE) "± " else ""
        "$approx${Format.dateTime(v.viewedAt)}"
    }
    !v.viewedText.isNullOrBlank() -> "\"${v.viewedText}\" (format waktu tidak dikenali)"
    else -> "Waktu tidak tersedia"
}

// =====================================================================
// Beranda Story Analytics
// =====================================================================

data class StatusHomeState(
    val posts: List<StatusPostItem> = emptyList(),
    val rankings: List<ViewerRanking> = emptyList(),
    val summary: StatusSummary = StatusSummary(0, 0),
    val connected: Boolean = false,
    val loaded: Boolean = false
)

class StatusHomeViewModel(private val container: AppContainer) : ViewModel() {
    val enabled = MutableStateFlow(false)

    val state: StateFlow<StatusHomeState> = combine(
        container.status.observePosts(),
        container.status.observeRankings(),
        container.status.observeSummary(),
        StatusReaderState.connected
    ) { posts, rankings, summary, connected ->
        StatusHomeState(posts, rankings, summary, connected, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatusHomeState())

    fun refresh() {
        enabled.value = AccessibilityControl.isEnabled(container.app)
    }
}

enum class ViewerSort(val label: String) { RECENT("Terakhir aktif"), MOST("Paling sering melihat"), NAME("Nama") }

@Composable
fun StatusHomeScreen(navigator: Navigator) {
    val vm = vaultViewModel { StatusHomeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val enabled by vm.enabled.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    var tab by rememberSaveable { mutableStateOf(0) }
    var sort by rememberSaveable { mutableStateOf(ViewerSort.RECENT) }

    VaultScaffold(
        title = "Penonton Status",
        subtitle = "Status WhatsApp milik Anda sendiri",
        onBack = navigator::back,
        actions = {
            IconButton(onClick = { navigator.open(Routes.STATUS_SETUP) }) {
                Icon(Icons.Rounded.Settings, contentDescription = "Pengaturan pembaca Status")
            }
        },
        belowTopBar = {
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Status") }, modifier = Modifier.testTag("status_tab_0"))
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Penonton") }, modifier = Modifier.testTag("status_tab_1"))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!enabled) {
                item { ReaderSetupCard(onOpen = { navigator.open(Routes.STATUS_SETUP) }) }
            }
            if (tab == 0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatTile("Status tercatat", Format.number(state.summary.posts), Icons.Rounded.BarChart, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        StatTile("Penonton unik", Format.number(state.summary.uniqueViewers), Icons.Rounded.People, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    }
                }
                val recent = state.posts.filter { it.capturedViewers > 0 }.take(14).reversed()
                if (recent.size >= 2) {
                    item {
                        ChartCard(
                            title = "Penonton tercatat per Status",
                            subtitle = "${recent.size} Status terakhir yang daftar penontonnya pernah dibuka",
                            table = recent.map { Format.dateTime(it.referenceTime) to viewersText(it) }
                        ) {
                            ColumnChart(
                                values = recent.map { it.capturedViewers },
                                labels = recent.map { Format.listStamp(it.referenceTime) },
                                describe = { i -> "${Format.dateTime(recent[i].referenceTime)}: ${viewersText(recent[i])}" },
                                tickEvery = if (recent.size > 7) 2 else 1
                            )
                        }
                    }
                }
                if (state.loaded && state.posts.isEmpty()) {
                    item { HowToCard() }
                }
                items(state.posts, key = { it.id }) { post ->
                    PostCard(post) { navigator.open(Routes.statusDetail(post.id)) }
                }
            } else {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ViewerSort.entries.toList()) { s ->
                            FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(s.label) })
                        }
                    }
                }
                val sorted = when (sort) {
                    ViewerSort.RECENT -> state.rankings.sortedByDescending { it.lastViewedAt ?: 0L }
                    ViewerSort.MOST -> state.rankings.sortedWith(compareByDescending<ViewerRanking> { it.statusesViewed }.thenByDescending { it.lastViewedAt ?: 0L })
                    ViewerSort.NAME -> state.rankings.sortedBy { it.name.lowercase() }
                }
                if (state.loaded && sorted.isEmpty()) {
                    item { HowToCard() }
                }
                items(sorted, key = { it.viewerKey }) { r ->
                    ViewerRankingRow(r, state.summary.posts) { navigator.open(Routes.viewerDetail(r.viewerKey)) }
                }
            }
        }
    }
}

private fun viewersText(p: StatusPostItem): String =
    if (p.reportedViewers != null) "${Format.number(p.capturedViewers)} dari ${Format.number(p.reportedViewers)} penonton tercatat"
    else "${Format.number(p.capturedViewers)} penonton tercatat"

@Composable
private fun ReaderSetupCard(onOpen: () -> Unit) {
    val status = LocalStatusColors.current
    VaultCard(containerColor = status.warningContainer, onClick = onOpen) {
        Text("Pembaca Status belum aktif", style = MaterialTheme.typography.titleSmall, color = status.onWarningContainer)
        Spacer(Modifier.height(4.dp))
        Text(
            "Story Analytics butuh izin Aksesibilitas yang Anda aktifkan sendiri. Tanpa izin itu, daftar penonton Status tidak dapat dibaca. Ketuk untuk melihat apa yang dibaca dan cara mengaktifkannya.",
            style = MaterialTheme.typography.bodySmall,
            color = status.onWarningContainer
        )
    }
}

@Composable
private fun HowToCard() {
    VaultCard {
        Text("Cara mencatat penonton", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        listOf(
            "1. Aktifkan pembaca Status (ikon roda gigi di kanan atas).",
            "2. Buka WhatsApp → tab Pembaruan → Status saya.",
            "3. Buka Status Anda, lalu ketuk ikon mata / geser ke atas sampai muncul \"Dilihat oleh\".",
            "4. Gulir daftar sampai bawah agar semua penonton tercatat.",
            "MessageVault hanya mencatat apa yang tampil di layar itu. WhatsApp tidak memberi akses ke data Status lewat cara lain."
        ).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}

@Composable
private fun PostCard(post: StatusPostItem, onClick: () -> Unit) {
    VaultCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(post.label ?: postedLabel(post), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (post.label != null) {
                    Text(postedLabel(post), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Text(viewersText(post), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Pill(MonitoredApps.label(post.sourcePackage), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                if (post.likedCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${post.likedCount} suka", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerRankingRow(r: ViewerRanking, totalPosts: Int, onClick: () -> Unit) {
    VaultCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConversationAvatar(title = r.name, conversationKey = r.avatarKey, isGroup = false, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Melihat ${r.statusesViewed} dari $totalPosts Status" + (r.lastViewedAt?.let { " · terakhir ${Format.listStamp(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (r.likes > 0) {
                Icon(Icons.Rounded.Favorite, contentDescription = "${r.likes} suka", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text("${r.likes}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// =====================================================================
// Detail satu Status
// =====================================================================

class StatusDetailViewModel(private val container: AppContainer, val statusId: Long) : ViewModel() {
    val post: StateFlow<StatusPostItem?> = container.status.observePost(statusId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val viewers: StateFlow<List<StatusViewerItem>?> = container.status.observeViewers(statusId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun rename(label: String?) = viewModelScope.launch { container.status.rename(statusId, label) }
    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        container.status.deletePost(statusId)
        onDone()
    }
}

@Composable
fun StatusDetailScreen(statusId: Long, navigator: Navigator) {
    val vm = vaultViewModel(key = "status-$statusId") { StatusDetailViewModel(it, statusId) }
    val post by vm.post.collectAsStateWithLifecycle()
    val viewers by vm.viewers.collectAsStateWithLifecycle()
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val p = post

    VaultScaffold(
        title = p?.label ?: "Detail Status",
        subtitle = p?.let { postedLabel(it) },
        onBack = { navigator.back() },
        actions = {
            IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, contentDescription = "Beri nama") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, contentDescription = "Hapus catatan Status ini") }
        }
    ) { padding ->
        if (p == null) {
            EmptyState(Icons.Rounded.Visibility, "Status tidak ditemukan", "Catatan ini mungkin sudah dihapus.", Modifier.padding(padding))
            return@VaultScaffold
        }
        val list = viewers.orEmpty()
        val sorted = if (newestFirst) list.sortedByDescending { it.viewedAt ?: it.firstCapturedAt } else list.sortedBy { it.viewedAt ?: it.firstCapturedAt }
        val likesKnown = list.any { it.liked != null }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard {
                    FactRow("Aplikasi", MonitoredApps.label(p.sourcePackage))
                    FactRow("Waktu unggah", p.postedAt?.let { (if (p.postedPrecision == TimeExpressionParser.Precision.RELATIVE) "± " else "") + Format.dateTime(it) } ?: "Tidak tersedia (tidak terbaca di layar)")
                    FactRow("Jumlah penonton menurut WhatsApp", p.reportedViewers?.let { Format.number(it) } ?: "Tidak tersedia")
                    FactRow("Penonton unik tercatat", Format.number(p.capturedViewers))
                    FactRow("Tanda suka", if (likesKnown) "${p.likedCount} penonton" else "Tidak tersedia")
                    FactRow("Pemutaran ulang", "Tidak tersedia")
                    FactRow("Terakhir dibaca", Format.dateTime(p.lastCapturedAt))
                    Spacer(Modifier.height(8.dp))
                    Text(REPLAYS_UNAVAILABLE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val reported = p.reportedViewers
                    if (reported != null && p.capturedViewers < reported) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${reported - p.capturedViewers} penonton belum tercatat. Buka lagi \"Dilihat oleh\" dan gulir sampai bawah.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalStatusColors.current.warning
                        )
                    }
                }
            }
            val zone = ZoneId.systemDefault()
            val viewTimes = list.mapNotNull { it.viewedAt }
            val postedAt = p.postedAt
            if (postedAt != null && viewTimes.isNotEmpty()) {
                val cumulative = StatsMath.cumulativeSincePost(postedAt, viewTimes, CUMULATIVE_CHECKPOINTS)
                item {
                    ChartCard(
                        title = "Penonton kumulatif sejak diunggah",
                        subtitle = "Dari waktu tayang yang tampil di WhatsApp",
                        table = cumulative.mapIndexed { i, (_, count) -> "Dalam ${CUMULATIVE_LABELS[i]}" to "${Format.number(count)} penonton" }
                    ) {
                        LineChart(
                            values = cumulative.map { it.second },
                            labels = CUMULATIVE_LABELS,
                            describe = { i -> "Dalam ${CUMULATIVE_LABELS[i]} setelah diunggah: ${Format.number(cumulative[i].second)} penonton" }
                        )
                    }
                }
            }
            if (viewTimes.isNotEmpty()) {
                val hours = StatsMath.hourHistogram(viewTimes, zone).toList()
                item {
                    ChartCard(
                        title = "Penonton per jam",
                        subtitle = "Jam saat Status dilihat (zona waktu HP)",
                        table = hours.mapIndexed { h, c -> "%02d.00–%02d.59".format(h, h) to "${Format.number(c)} penonton" }.filter { it.second != "0 penonton" }
                    ) {
                        ColumnChart(
                            values = hours,
                            labels = (0..23).map { "%02d".format(it) },
                            describe = { h -> "Pukul %02d.00–%02d.59: %d penonton".format(h, h, hours[h]) },
                            tickEvery = 6
                        )
                    }
                }
            }
            item {
                SectionHeader("Penonton (${list.size})", trailing = {
                    Row {
                        FilterChip(selected = newestFirst, onClick = { newestFirst = true }, label = { Text("Terbaru") })
                        Spacer(Modifier.width(6.dp))
                        FilterChip(selected = !newestFirst, onClick = { newestFirst = false }, label = { Text("Terlama") })
                    }
                })
            }
            if (viewers != null && list.isEmpty()) {
                item {
                    Text(
                        "Belum ada penonton tercatat untuk Status ini. Buka \"Dilihat oleh\" di WhatsApp agar daftarnya terbaca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(sorted, key = { it.id }) { v ->
                ViewerRow(v, likesKnown) { navigator.open(Routes.viewerDetail(v.viewerKey)) }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(p?.label.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Nama Status") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it.take(60) }, singleLine = true, placeholder = { Text("mis. Foto liburan") })
            },
            confirmButton = { TextButton(onClick = { vm.rename(text); renaming = false }) { Text("Simpan") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Batal") } }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Hapus catatan Status ini?",
            message = "Daftar penonton yang tercatat untuk Status ini dihapus dari MessageVault. Status di WhatsApp tidak terpengaruh.",
            confirmLabel = "Hapus",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                vm.delete { navigator.back() }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun FactRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ViewerRow(v: StatusViewerItem, likesKnown: Boolean, onClick: () -> Unit) {
    VaultCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConversationAvatar(title = v.name, conversationKey = v.avatarKey, isGroup = false, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(v.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(viewedLabel(v), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                v.liked == true -> Icon(Icons.Rounded.Favorite, contentDescription = "Menyukai", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                likesKnown && v.liked == false -> Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Tidak ada tanda suka", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                else -> Unit
            }
        }
    }
}

// =====================================================================
// Detail penonton
// =====================================================================

class ViewerDetailViewModel(private val container: AppContainer, val viewerKey: String) : ViewModel() {
    val profile: StateFlow<ViewerProfile?> = container.status.observeViewerProfile(viewerKey)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Percakapan pribadi di arsip dengan judul yang sama persis (bukan tebakan nomor/foto). */
    val archivedConversation: StateFlow<ConversationSummary?> = combine(
        profile,
        container.archive.observeConversationSummaries()
    ) { p, conversations ->
        val name = p?.name?.trim()?.lowercase() ?: return@combine null
        conversations.firstOrNull { !it.isGroup && it.title.trim().lowercase() == name }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun ViewerDetailScreen(viewerKey: String, navigator: Navigator) {
    val vm = vaultViewModel(key = "viewer-$viewerKey") { ViewerDetailViewModel(it, viewerKey) }
    val profile by vm.profile.collectAsStateWithLifecycle()
    val conversation by vm.archivedConversation.collectAsStateWithLifecycle()
    val p = profile

    VaultScaffold(title = p?.name ?: "Penonton", subtitle = "Aktivitas melihat Status Anda", onBack = { navigator.back() }) { padding ->
        if (p == null) {
            EmptyState(Icons.Rounded.People, "Belum ada data", "Penonton ini belum tercatat atau datanya sudah dihapus.", Modifier.padding(padding))
            return@VaultScaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ConversationAvatar(title = p.name, conversationKey = p.avatarKey, isGroup = false, size = 64.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (p.isPhoneNumber) "Nomor ini tampil tanpa nama: tidak tersimpan di kontak Anda"
                                else "Nama sesuai yang ditampilkan WhatsApp di daftar penonton",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Informasi kontak lain (nomor, info) tidak tersedia: daftar penonton WhatsApp hanya menampilkan nama dan foto profil, dan MessageVault tidak meminta izin membaca kontak.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    conversation?.let { c ->
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { navigator.conversation(c.id) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Forum, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Buka percakapan \"${c.title}\" di arsip")
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Status dilihat dari ${p.totalStatuses} tercatat", Format.number(p.statusesViewed), Icons.Rounded.Visibility, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    StatTile("Tanda suka", if (p.likesKnown) Format.number(p.likes) else "—", Icons.Rounded.Favorite, MaterialTheme.colorScheme.error, Modifier.weight(1f))
                }
            }
            item {
                VaultCard {
                    FactRow("Pertama terlihat melihat", p.firstViewedAt?.let { Format.dateTime(it) } ?: "Tidak tersedia")
                    FactRow("Terakhir melihat", p.lastViewedAt?.let { Format.dateTime(it) } ?: "Tidak tersedia")
                    FactRow(
                        "Selisih waktu unggah → dilihat (median)",
                        p.medianDelayMinutes?.let { formatMinutes(it) } ?: "Tidak tersedia"
                    )
                    FactRow("Jam paling sering", StatsMath.peakHour(p.hourHistogram)?.let { "%02d.00–%02d.59".format(it, it) } ?: "Tidak tersedia")
                    FactRow("Pemutaran ulang", "Tidak tersedia")
                    if (!p.likesKnown) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tanda suka: tidak tersedia. Tanda hati belum pernah terlihat di daftar penonton yang terbaca, jadi tidak diketahui apakah orang ini menyukai Status Anda.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (p.hourHistogram.any { it > 0 }) {
                val hours = p.hourHistogram.toList()
                item {
                    ChartCard(
                        title = "Jam melihat Status",
                        table = hours.mapIndexed { h, c -> "%02d.00–%02d.59".format(h, h) to "$c kali" }.filter { it.second != "0 kali" }
                    ) {
                        ColumnChart(
                            values = hours,
                            labels = (0..23).map { "%02d".format(it) },
                            describe = { h -> "Pukul %02d: %d kali".format(h, hours[h]) },
                            tickEvery = 6
                        )
                    }
                }
            }
            item { SectionHeader("Riwayat (${p.history.size} Status)") }
            items(p.history, key = { it.statusId }) { h ->
                VaultCard(onClick = { navigator.open(Routes.statusDetail(h.statusId)) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (h.statusPostedKnown) "Status ${Format.dateTime(h.statusTime)}" else "Status (dibaca ${Format.dateTime(h.statusTime)})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "Dilihat: " + (h.viewedAt?.let { Format.dateTime(it) } ?: h.viewedText ?: "waktu tidak tersedia"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (h.liked == true) Icon(Icons.Rounded.Favorite, contentDescription = "Menyukai", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

fun formatMinutes(minutes: Long): String = when {
    minutes < 60 -> "$minutes menit"
    minutes < 1440 -> "${minutes / 60} jam ${minutes % 60} menit"
    else -> "${minutes / 1440} hari ${(minutes % 1440) / 60} jam"
}
