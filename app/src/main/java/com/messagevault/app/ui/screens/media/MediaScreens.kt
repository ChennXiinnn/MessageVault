package com.messagevault.app.ui.screens.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.media.MediaCategory
import com.messagevault.app.core.media.MediaDirection
import com.messagevault.app.data.repo.ActivityType
import com.messagevault.app.data.repo.MediaCategoryCount
import com.messagevault.app.data.repo.MediaFileItem
import com.messagevault.app.data.repo.MediaFilter
import com.messagevault.app.data.repo.MediaJobState
import com.messagevault.app.data.repo.MediaNotificationItem
import com.messagevault.app.data.repo.MediaRepository
import com.messagevault.app.data.repo.MediaTreeItem
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.ReplyRegistry
import com.messagevault.app.service.WorkScheduler
import com.messagevault.app.ui.common.ChartCard
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.Pill
import com.messagevault.app.ui.common.RankedBarItem
import com.messagevault.app.ui.common.RankedBars
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("id-ID"))

fun categoryIcon(c: MediaCategory): ImageVector = when (c) {
    MediaCategory.IMAGE, MediaCategory.PROFILE_PHOTO -> Icons.Rounded.Image
    MediaCategory.VIDEO, MediaCategory.VIDEO_NOTE, MediaCategory.GIF -> Icons.Rounded.Videocam
    MediaCategory.DOCUMENT -> Icons.Rounded.Description
    MediaCategory.AUDIO -> Icons.Rounded.Audiotrack
    MediaCategory.VOICE -> Icons.Rounded.Mic
    MediaCategory.STICKER -> Icons.Rounded.EmojiEmotions
    MediaCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

fun messageTypeIcon(t: MessageType): ImageVector = when (t) {
    MessageType.IMAGE -> Icons.Rounded.Image
    MessageType.VIDEO, MessageType.GIF -> Icons.Rounded.Videocam
    MessageType.VOICE -> Icons.Rounded.Mic
    MessageType.AUDIO -> Icons.Rounded.Audiotrack
    MessageType.DOCUMENT -> Icons.Rounded.Description
    MessageType.STICKER -> Icons.Rounded.EmojiEmotions
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

/** Membuka file dengan aplikasi lain (izin baca sementara untuk URI itu saja). */
fun openMedia(context: Context, file: MediaFileItem): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(file.uri, file.mimeType ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

fun shareMedia(context: Context, file: MediaFileItem) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(file.mimeType ?: "application/octet-stream")
        .putExtra(Intent.EXTRA_STREAM, file.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, "Bagikan ${file.displayName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

// =====================================================================
// Beranda Media Manager
// =====================================================================

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class MediaHomeViewModel(private val container: AppContainer) : ViewModel() {
    private val media = container.media
    val filter = MutableStateFlow(MediaFilter())

    val files: StateFlow<List<MediaFileItem>?> = filter.debounce(200).flatMapLatest { media.observeFiles(it, GALLERY_LIMIT) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val stats: StateFlow<List<MediaCategoryCount>> = media.observeCategoryStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val trees: StateFlow<List<MediaTreeItem>?> = media.observeTrees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val history: StateFlow<List<MediaNotificationItem>?> = media.observeMediaNotifications(viewOnceOnly = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val viewOnce: StateFlow<List<MediaNotificationItem>?> = media.observeMediaNotifications(viewOnceOnly = true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val job: StateFlow<MediaJobState> = media.jobState
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val backupCounts: StateFlow<Triple<Int, Int, Long>> = media.observeBackupCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Triple(0, 0, 0L))
    val backupCategories = MutableStateFlow(MediaRepository.DEFAULT_BACKUP_CATEGORIES)

    fun addFolder(uri: Uri, onResult: (String) -> Unit) = viewModelScope.launch {
        when (val r = media.addTree(uri)) {
            is MediaRepository.AddFolderResult.Added -> {
                onResult(if (r.looksLikeWhatsApp) "Folder ditambahkan: ${r.label}. Memindai…" else "Folder ditambahkan, tetapi tidak tampak seperti folder media WhatsApp.")
                WorkScheduler.scanMediaNow(container.app)
            }
            is MediaRepository.AddFolderResult.AlreadyAdded -> onResult("Folder ini sudah ditambahkan.")
            is MediaRepository.AddFolderResult.Failed -> onResult(r.reason)
        }
    }

    fun scanNow() = WorkScheduler.scanMediaNow(container.app)

    fun setBackupFolder(uri: Uri, onResult: (String) -> Unit) = viewModelScope.launch {
        when (val r = media.setBackupFolder(uri)) {
            MediaRepository.SetBackupFolderResult.Ok -> onResult("Folder cadangan dipilih.")
            is MediaRepository.SetBackupFolderResult.Failed -> onResult(r.reason)
        }
    }

    fun backupNow() = WorkScheduler.backupMedia(container.app, backupCategories.value)
    fun stopBackup() = WorkScheduler.cancelMediaBackup(container.app)
    fun toggleBackupCategory(c: MediaCategory) {
        val current = backupCategories.value
        backupCategories.value = if (c in current) current - c else current + c
    }

    fun backupFolderLabel(uri: String?): String? = media.backupFolderLabel(uri)

    fun logResend(item: MediaNotificationItem, viaNotification: Boolean) = viewModelScope.launch {
        container.activityLog.log(
            ActivityType.RESEND_REQUEST,
            "Permintaan kirim ulang ${item.type.label.lowercase()} sekali lihat ke ${item.conversationTitle}" +
                if (viaNotification) " (lewat balasan notifikasi)" else " (lewat WhatsApp)",
            refId = item.messageId
        )
    }
}

private const val GALLERY_LIMIT = 900

private val GALLERY_CATEGORIES = listOf(
    MediaCategory.IMAGE, MediaCategory.VIDEO, MediaCategory.DOCUMENT, MediaCategory.AUDIO, MediaCategory.VOICE,
    MediaCategory.STICKER, MediaCategory.GIF, MediaCategory.VIDEO_NOTE, MediaCategory.OTHER
)

@Composable
fun MediaHomeScreen(navigator: Navigator) {
    val vm = vaultViewModel { MediaHomeViewModel(it) }
    val trees by vm.trees.collectAsStateWithLifecycle()
    val job by vm.job.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val container = LocalAppContainer.current
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addFolder(uri) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    }
    val addFolder: (String) -> Unit = { pkg -> folderLauncher.launch(container.media.initialFolderUri(pkg)) }

    VaultScaffold(
        title = "Media Manager",
        subtitle = job.progress ?: "Media WhatsApp di folder yang Anda izinkan",
        topLevel = true,
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = { vm.scanNow() }, enabled = !trees.isNullOrEmpty() && !job.scanning) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Pindai ulang")
            }
            IconButton(onClick = { navigator.open(Routes.MEDIA_FOLDERS) }) {
                Icon(Icons.Rounded.Folder, contentDescription = "Folder media")
            }
        },
        belowTopBar = {
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                listOf("Galeri", "Riwayat", "Sekali lihat", "Cadangan").forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label, maxLines = 1) }, modifier = Modifier.testTag("media_tab_$i"))
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> GalleryTab(vm, trees, addFolder, navigator)
                1 -> HistoryTab(vm, navigator)
                2 -> ViewOnceTab(vm, navigator) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                else -> BackupTab(vm) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
            }
        }
    }
}

@Composable
private fun FolderSetupCard(addFolder: (String) -> Unit) {
    VaultCard {
        Text("Pilih folder media WhatsApp", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "MessageVault tidak meminta izin penyimpanan menyeluruh. Anda memilih sendiri folder yang boleh dibaca lewat pemilih folder Android. Lokasinya: Android → media → com.whatsapp → WhatsApp → Media, lalu ketuk \"Gunakan folder ini\" → Izinkan.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = { addFolder(MonitoredApps.WHATSAPP) }, modifier = Modifier.fillMaxWidth()) { Text("Pilih folder WhatsApp") }
        OutlinedButton(onClick = { addFolder(MonitoredApps.WHATSAPP_BUSINESS) }, modifier = Modifier.fillMaxWidth()) { Text("Pilih folder WhatsApp Business") }
    }
}

@Composable
private fun GalleryTab(vm: MediaHomeViewModel, trees: List<MediaTreeItem>?, addFolder: (String) -> Unit, navigator: Navigator) {
    val filter by vm.filter.collectAsStateWithLifecycle()
    val files by vm.files.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val zone = ZoneId.systemDefault()
    val list = files.orEmpty()
    val grouped = remember(list) { list.groupBy { Instant.ofEpochMilli(it.lastModified).atZone(zone).toLocalDate().withDayOfMonth(1) } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (trees != null && trees.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { FolderSetupCard(addFolder) }
            return@LazyVerticalGrid
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { vm.filter.value = filter.copy(query = it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Cari nama file") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (filter.query.isNotEmpty()) {
                        IconButton(onClick = { vm.filter.value = filter.copy(query = "") }) { Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian") }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                item { FilterChip(selected = filter.category == null, onClick = { vm.filter.value = filter.copy(category = null) }, label = { Text("Semua") }) }
                items(GALLERY_CATEGORIES) { c ->
                    FilterChip(selected = filter.category == c, onClick = { vm.filter.value = filter.copy(category = if (filter.category == c) null else c) }, label = { Text(c.label) })
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filter.direction == null, onClick = { vm.filter.value = filter.copy(direction = null) }, label = { Text("Semua arah") })
                FilterChip(selected = filter.direction == MediaDirection.RECEIVED, onClick = { vm.filter.value = filter.copy(direction = MediaDirection.RECEIVED) }, label = { Text("Diterima") })
                FilterChip(selected = filter.direction == MediaDirection.SENT, onClick = { vm.filter.value = filter.copy(direction = MediaDirection.SENT) }, label = { Text("Dikirim") })
            }
        }
        if (filter.category == null && filter.query.isBlank() && stats.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ChartCard(
                    title = "File per jenis",
                    subtitle = "${Format.number(stats.sumOf { it.files })} file · ${Format.bytes(stats.sumOf { it.bytes })}",
                    table = stats.map { it.category.label to "${Format.number(it.files)} file · ${Format.bytes(it.bytes)}" },
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    RankedBars(stats.map { RankedBarItem(it.category.label, Format.bytes(it.bytes), it.files.toLong(), Format.number(it.files)) })
                }
            }
        }
        if (files != null && list.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Rounded.PhotoLibrary, "Tidak ada file", "Belum ada file yang cocok. Pindai ulang dengan tombol di kanan atas bila folder baru diberi izin.")
            }
        }
        if (list.size >= GALLERY_LIMIT) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Menampilkan ${Format.number(GALLERY_LIMIT)} file terbaru. Gunakan pencarian atau filter jenis untuk file lain.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
        grouped.forEach { (month, monthFiles) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "m-$month") {
                SectionHeader("${monthFormat.format(month).replaceFirstChar { it.titlecase() }} · ${monthFiles.size}")
            }
            val (visual, others) = monthFiles.partition { it.category.isVisual }
            items(visual, key = { it.id }) { f ->
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { navigator.open(Routes.mediaDetail(f.id)) }
                ) {
                    AsyncImage(
                        model = f.uri,
                        contentDescription = f.displayName,
                        imageLoader = container.imageLoader,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (f.category == MediaCategory.VIDEO || f.category == MediaCategory.VIDEO_NOTE) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.align(Alignment.Center).size(28.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape)
                        )
                    }
                }
            }
            items(others, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { f ->
                FileRow(f) { navigator.open(Routes.mediaDetail(f.id)) }
            }
        }
    }
}

@Composable
private fun FileRow(f: MediaFileItem, onClick: () -> Unit) {
    VaultCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(categoryIcon(f.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${f.category.label} · ${Format.bytes(f.sizeBytes)} · ${Format.dateTime(f.lastModified)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (f.direction == MediaDirection.SENT) Pill("Dikirim", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun HistoryTab(vm: MediaHomeViewModel, navigator: Navigator) {
    val history by vm.history.collectAsStateWithLifecycle()
    val list = history.orEmpty()
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                "Riwayat notifikasi media yang masuk dari arsip notifikasi. Pengirim & waktu berasal dari notifikasi WhatsApp. Tanda \"File cocok\" muncul hanya jika satu file di folder media pasti cocok dengan notifikasi itu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (history != null && list.isEmpty()) {
            item { EmptyState(Icons.Rounded.PhotoLibrary, "Belum ada notifikasi media", "Notifikasi foto, video, dokumen, dan pesan suara yang masuk akan tercatat di sini.") }
        }
        var lastDay = Long.MIN_VALUE
        list.forEach { item ->
            val day = Format.dayKey(item.timestamp)
            if (day != lastDay) {
                lastDay = day
                item(key = "d-$day") { SectionHeader(Format.dayHeader(item.timestamp)) }
            }
            item(key = item.messageId) {
                NotificationRow(
                    item,
                    onOpenConversation = { navigator.conversation(item.conversationId, item.messageId) },
                    onOpenFile = item.matchedFileId?.let { id -> { navigator.open(Routes.mediaDetail(id)) } }
                )
            }
        }
    }
}

@Composable
private fun NotificationRow(item: MediaNotificationItem, onOpenConversation: () -> Unit, onOpenFile: (() -> Unit)?) {
    val status = LocalStatusColors.current
    VaultCard(onClick = onOpenConversation, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (item.isViewOnce) Icons.Rounded.Timer else messageTypeIcon(item.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.sender, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(item.type.label)
                        if (item.isGroup) append(" · ").append(item.conversationTitle)
                        append(" · ").append(Format.time(item.timestamp))
                        append(" · ").append(MonitoredApps.label(item.sourcePackage))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when {
                item.isViewOnce -> Pill("Sekali lihat", status.warningContainer, status.onWarningContainer)
                onOpenFile != null -> Pill("File cocok", status.successContainer, status.onSuccessContainer, Modifier.clickable(onClick = onOpenFile))
                else -> Unit
            }
        }
    }
}

@Composable
private fun ViewOnceTab(vm: MediaHomeViewModel, navigator: Navigator, notify: (String) -> Unit) {
    val items by vm.viewOnce.collectAsStateWithLifecycle()
    val list = items.orEmpty()
    var requesting by remember { mutableStateOf<MediaNotificationItem?>(null) }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            val status = LocalStatusColors.current
            VaultCard(containerColor = status.warningContainer) {
                Text("Media sekali lihat tidak disimpan", style = MaterialTheme.typography.titleSmall, color = status.onWarningContainer)
                Spacer(Modifier.height(4.dp))
                Text(
                    "WhatsApp tidak menyertakan isi media sekali lihat di notifikasi, dan MessageVault tidak mencoba melewati pembatasan itu. Yang dicatat hanya bukti penerimaan: dari siapa, kapan, dan jenisnya. Bila Anda perlu menyimpannya, minta pengirim mengirim ulang sebagai media biasa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = status.onWarningContainer
                )
            }
        }
        if (items != null && list.isEmpty()) {
            item { EmptyState(Icons.Rounded.Timer, "Belum ada", "Media sekali lihat yang masuk lewat notifikasi akan tercatat di sini.") }
        }
        items(list, key = { it.messageId }) { item ->
            VaultCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(messageTypeIcon(item.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.sender, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${item.type.label} sekali lihat · ${Format.dateTime(item.timestamp)}" + if (item.isGroup) " · grup ${item.conversationTitle}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Isi media: tidak tersedia", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { requesting = item }) { Text("Minta kirim ulang") }
                    OutlinedButton(onClick = { navigator.conversation(item.conversationId, item.messageId) }) { Text("Lihat di arsip") }
                }
            }
        }
    }

    requesting?.let { item ->
        ResendDialog(
            item = item,
            onDismiss = { requesting = null },
            onSent = { viaNotification ->
                vm.logResend(item, viaNotification)
                requesting = null
                notify(if (viaNotification) "Permintaan dikirim lewat balasan notifikasi" else "Pilih chat ${item.conversationTitle} di WhatsApp lalu kirim")
            },
            onFailed = { notify(it) }
        )
    }
}

@Composable
private fun ResendDialog(item: MediaNotificationItem, onDismiss: () -> Unit, onSent: (Boolean) -> Unit, onFailed: (String) -> Unit) {
    val context = LocalContext.current
    val kind = when (item.type) {
        MessageType.VIDEO -> "video"
        MessageType.VOICE, MessageType.AUDIO -> "pesan suara"
        else -> "foto"
    }
    var text by remember {
        mutableStateOf("Halo, $kind sekali lihat yang kamu kirim belum sempat saya simpan. Boleh kirim ulang sebagai $kind biasa? Terima kasih 🙏")
    }
    val canReply = ReplyRegistry.canReply(item.conversationKey)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Minta kirim ulang") },
        text = {
            Column {
                Text(
                    "Kepada: ${item.conversationTitle}" + if (item.isGroup) " (grup: semua anggota bisa membaca pesan ini)" else "",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = text, onValueChange = { text = it.take(500) }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (canReply) "\"Kirim sekarang\" memakai tombol Balas pada notifikasi WhatsApp yang masih tampil (WhatsApp bisa menandai chat sebagai dibaca). \"Buka WhatsApp\" menyalin teks ke WhatsApp dan Anda memilih chatnya sendiri."
                    else "Notifikasinya sudah hilang, jadi teks dibuka di WhatsApp dan Anda memilih chat ${item.conversationTitle} sendiri sebelum mengirim.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            if (canReply) {
                TextButton(onClick = {
                    if (ReplyRegistry.send(context, item.conversationKey, text.trim())) onSent(true)
                    else onFailed("Tombol balas notifikasi sudah tidak berlaku. Gunakan \"Buka WhatsApp\".")
                }, enabled = text.isNotBlank()) { Text("Kirim sekarang") }
            } else {
                TextButton(onClick = {
                    if (openWhatsAppWithText(context, item.sourcePackage, text.trim())) onSent(false) else onFailed("WhatsApp tidak dapat dibuka.")
                }, enabled = text.isNotBlank()) { Text("Buka WhatsApp") }
            }
        },
        dismissButton = {
            Row {
                if (canReply) {
                    TextButton(onClick = {
                        if (openWhatsAppWithText(context, item.sourcePackage, text.trim())) onSent(false) else onFailed("WhatsApp tidak dapat dibuka.")
                    }) { Text("Buka WhatsApp") }
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}

/** Membuka layar bagikan WhatsApp berisi teks; pengguna memilih sendiri chat tujuan & menekan kirim. */
fun openWhatsAppWithText(context: Context, sourcePackage: String?, text: String): Boolean {
    val pkg = if (sourcePackage == MonitoredApps.WHATSAPP_BUSINESS) MonitoredApps.WHATSAPP_BUSINESS else MonitoredApps.WHATSAPP
    return try {
        context.startActivity(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@Composable
private fun BackupTab(vm: MediaHomeViewModel, notify: (String) -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val counts by vm.backupCounts.collectAsStateWithLifecycle()
    val categories by vm.backupCategories.collectAsStateWithLifecycle()
    val job by vm.job.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setBackupFolder(uri, notify)
    }
    val folderLabel = vm.backupFolderLabel(settings.mediaBackupTreeUri)
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            VaultCard {
                Text("Cadangan lokal media", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "File media dari folder yang diizinkan disalin ke folder pilihan Anda (mis. kartu SD atau folder Dokumen), di dalam subfolder \"${MediaRepository.BACKUP_ROOT_NAME}\". Tidak ada yang diunggah ke internet. Media sekali lihat tidak pernah termasuk.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text("Folder tujuan: ${folderLabel ?: "belum dipilih"}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { launcher.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (folderLabel == null) "Pilih folder tujuan" else "Ganti folder tujuan")
                }
            }
        }
        item {
            VaultCard {
                Text("Jenis yang dicadangkan", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GALLERY_CATEGORIES) { c ->
                        FilterChip(selected = c in categories, onClick = { vm.toggleBackupCategory(c) }, label = { Text(c.label) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Sudah dicadangkan: ${Format.number(counts.first)} file · Belum: ${Format.number(counts.second)} file (${Format.bytes(counts.third)})",
                    style = MaterialTheme.typography.bodySmall
                )
                job.lastResult?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                if (job.backingUp) {
                    Text(job.progress ?: "Mencadangkan…", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedButton(onClick = { vm.stopBackup() }, modifier = Modifier.fillMaxWidth()) { Text("Hentikan") }
                } else {
                    Button(
                        onClick = { vm.backupNow(); notify("Pencadangan dimulai di latar belakang") },
                        enabled = folderLabel != null && categories.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Cadangkan sekarang")
                    }
                }
            }
        }
    }
}

// =====================================================================
// Detail file
// =====================================================================

class MediaDetailViewModel(container: AppContainer, fileId: Long) : ViewModel() {
    private val media = container.media
    val file: StateFlow<MediaFileItem?> = media.observeFile(fileId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val sender: StateFlow<MediaNotificationItem?> = file.flatMapLatest { f ->
        val id = f?.matchedMessageId
        if (id == null) kotlinx.coroutines.flow.flowOf(null) else media.observeMatchedNotification(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun MediaDetailScreen(fileId: Long, navigator: Navigator) {
    val vm = vaultViewModel(key = "media-$fileId") { MediaDetailViewModel(it, fileId) }
    val file by vm.file.collectAsStateWithLifecycle()
    val sender by vm.sender.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val f = file

    VaultScaffold(title = f?.displayName ?: "File media", subtitle = f?.category?.label, onBack = { navigator.back() }, snackbarHostState = snackbar) { padding ->
        if (f == null) {
            EmptyState(Icons.Rounded.PhotoLibrary, "File tidak ditemukan", "File mungkin sudah dihapus dari folder WhatsApp atau izin foldernya dicabut.", Modifier.padding(padding))
            return@VaultScaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { if (!openMedia(context, f)) scope.launch { snackbar.showSnackbar("Tidak ada aplikasi untuk membuka file ini") } },
                    contentAlignment = Alignment.Center
                ) {
                    if (f.category.isVisual) {
                        AsyncImage(model = f.uri, contentDescription = f.displayName, imageLoader = container.imageLoader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(categoryIcon(f.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { if (!openMedia(context, f)) scope.launch { snackbar.showSnackbar("Tidak ada aplikasi untuk membuka file ini") } }, modifier = Modifier.weight(1f)) { Text("Buka") }
                    OutlinedButton(onClick = { shareMedia(context, f) }, modifier = Modifier.weight(1f)) { Text("Bagikan") }
                }
            }
            item {
                VaultCard {
                    Fact("Jenis", f.category.label)
                    Fact("Arah", f.direction.label)
                    Fact("Ukuran", Format.bytes(f.sizeBytes))
                    Fact("Disimpan di HP", Format.dateTime(f.lastModified))
                    f.nameDate?.let { Fact("Tanggal pada nama file", Format.date(it)) }
                    Fact("Aplikasi", MonitoredApps.label(f.sourcePackage))
                    Fact("Lokasi", f.relativePath)
                    Fact("Cadangan", f.backedUpAt?.let { "Sudah, ${Format.dateTime(it)}" } ?: "Belum")
                }
            }
            item {
                VaultCard {
                    Text("Pengirim", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    val s = sender
                    if (s != null) {
                        Text(
                            "${s.sender}" + (if (s.isGroup) " · grup ${s.conversationTitle}" else "") + " · ${Format.dateTime(s.timestamp)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Dicocokkan dari notifikasi: hanya satu notifikasi ${s.type.label.lowercase()} dan satu file yang waktunya berdekatan. Ini kesimpulan, bukan data di file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { navigator.conversation(s.conversationId, s.messageId) }) { Text("Lihat di arsip pesan") }
                    } else {
                        Text(
                            if (f.direction == MediaDirection.SENT) "Anda (file ada di folder Terkirim)."
                            else "Tidak tersedia. File media WhatsApp tidak menyimpan nama pengirim, dan tidak ada satu notifikasi pun yang pasti cocok.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.6f))
    }
}
