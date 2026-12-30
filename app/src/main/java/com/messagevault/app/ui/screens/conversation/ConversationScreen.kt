package com.messagevault.app.ui.screens.conversation

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.MessagePreview
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.SourceType
import com.messagevault.app.core.TextTools
import com.messagevault.app.data.repo.ConversationHeader
import com.messagevault.app.data.repo.ImportSources
import com.messagevault.app.data.repo.MessageItem
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.ConversationAvatar
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.Pill
import com.messagevault.app.ui.common.StatusPill
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.nameColor
import com.messagevault.app.ui.common.highlight
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

sealed interface ChatRow {
    val key: String

    data class DayHeader(val label: String, override val key: String) : ChatRow
    data class Bubble(val item: MessageItem, val showSender: Boolean, override val key: String) : ChatRow
}

class ConversationViewModel(
    private val container: AppContainer,
    private val conversationId: Long
) : ViewModel() {

    val header: StateFlow<ConversationHeader?> = container.archive.observeConversationHeader(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val messages: StateFlow<List<MessageItem>?> = container.archive.observeMessages(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val rows: StateFlow<List<ChatRow>?> = combine(messages, header) { list, h -> list?.let { buildRows(it, h?.isGroup == true) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messageCount: StateFlow<Int> = combine(messages, header) { list, _ -> list?.size ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val searchQuery = MutableStateFlow("")
    val matchCursor = MutableStateFlow(0)

    val searchMatches: StateFlow<List<Long>> = combine(messages, searchQuery) { list, q ->
        val norm = q.trim().lowercase(Locale.getDefault())
        if (norm.length < 2 || list == null) emptyList()
        else list.filter {
            it.body.lowercase(Locale.getDefault()).contains(norm) || it.sender.lowercase(Locale.getDefault()).contains(norm)
        }.map { it.id }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events

    var initialScrollDone = false

    private fun buildRows(list: List<MessageItem>, isGroup: Boolean): List<ChatRow> {
        val multiSender = isGroup || list.filter { !it.isOutgoing && it.type != MessageType.SYSTEM }.map { it.sender }.distinct().size > 1
        val rows = ArrayList<ChatRow>(list.size + 16)
        var lastDay = Long.MIN_VALUE
        var lastSender: String? = null
        for (m in list) {
            val day = Format.dayKey(m.originalTimestamp)
            if (day != lastDay) {
                rows += ChatRow.DayHeader(Format.dayHeader(m.originalTimestamp), "d$day")
                lastDay = day
                lastSender = null
            }
            val senderKey = if (m.isOutgoing) "~self" else m.sender
            rows += ChatRow.Bubble(m, multiSender && !m.isOutgoing && senderKey != lastSender, "m${m.id}")
            lastSender = senderKey
        }
        return rows
    }

    fun toggleFavorite(item: MessageItem) {
        viewModelScope.launch {
            container.archive.setFavorite(item.id, !item.isFavorite)
            _events.emit(if (item.isFavorite) "Dihapus dari favorit" else "Ditandai favorit")
        }
    }

    fun setUserDeleted(item: MessageItem, deleted: Boolean) {
        viewModelScope.launch {
            container.archive.setUserDeleted(item.id, deleted)
            _events.emit(if (deleted) "Ditandai sudah dihapus di WhatsApp — salinan tetap aman" else "Tanda dihapus dibatalkan")
        }
    }

    fun deleteMessage(item: MessageItem) {
        viewModelScope.launch {
            container.archive.deleteMessage(item.id)
            _events.emit("Pesan dihapus dari arsip")
        }
    }

    fun markAllUserDeleted() {
        viewModelScope.launch {
            val count = container.archive.markConversationUserDeleted(conversationId)
            _events.emit("$count pesan ditandai sudah dihapus di WhatsApp")
        }
    }

    fun deleteConversation(onDone: () -> Unit) {
        viewModelScope.launch {
            val key = header.value?.conversationKey
            container.archive.deleteConversation(conversationId)
            if (key != null) withContext(Dispatchers.IO) { container.avatars.delete(key) }
            onDone()
        }
    }

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            try {
                val (_, text) = container.archive.buildConversationText(conversationId)
                withContext(Dispatchers.IO) {
                    val out = container.app.contentResolver.openOutputStream(uri, "w")
                        ?: throw IOException("Lokasi tidak dapat ditulisi")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                _events.emit("Percakapan berhasil diekspor")
            } catch (e: Exception) {
                _events.emit("Ekspor gagal: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }
}

private enum class BubbleAction { COPY, FAVORITE, MARK_DELETED, UNMARK_DELETED, INFO, DELETE }

@Composable
fun ConversationScreen(conversationId: Long, highlightMessageId: Long?, navigator: Navigator) {
    val vm = vaultViewModel(key = "conversation-$conversationId") { ConversationViewModel(it, conversationId) }
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val header by vm.header.collectAsStateWithLifecycle()
    val rows by vm.rows.collectAsStateWithLifecycle()
    val count by vm.messageCount.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val matches by vm.searchMatches.collectAsStateWithLifecycle()
    val cursor by vm.matchCursor.collectAsStateWithLifecycle()

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var exportWarning by remember { mutableStateOf(false) }
    var confirmDeleteConversation by remember { mutableStateOf(false) }
    var confirmMarkAll by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<MessageItem?>(null) }
    var infoItem by remember { mutableStateOf<MessageItem?>(null) }

    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    // Gulir awal: ke pesan yang dicari (dari Recovery/pencarian) atau ke pesan terbaru.
    LaunchedEffect(rows) {
        val r = rows ?: return@LaunchedEffect
        if (!vm.initialScrollDone && r.isNotEmpty()) {
            val target = highlightMessageId
                ?.let { id -> r.indexOfFirst { it is ChatRow.Bubble && it.item.id == id } }
                ?.takeIf { it >= 0 }
                // Dua pesan sebelumnya ikut terlihat, supaya jelas pesan ini menjawab apa.
                ?.let { (it - 2).coerceAtLeast(0) } ?: r.lastIndex
            listState.scrollToItem(target)
            vm.initialScrollDone = true
        }
    }
    LaunchedEffect(matches) { vm.matchCursor.value = (matches.size - 1).coerceAtLeast(0) }
    val currentMatch = matches.getOrNull(cursor)
    LaunchedEffect(currentMatch) {
        val id = currentMatch ?: return@LaunchedEffect
        val index = rows?.indexOfFirst { it is ChatRow.Bubble && it.item.id == id } ?: -1
        if (index >= 0) listState.animateScrollToItem(index)
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }

    val searchBar: (@Composable ColumnScope.() -> Unit)? = if (searchOpen) {
        {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { vm.searchQuery.value = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Cari dalam percakapan") },
                    shape = MaterialTheme.shapes.extraLarge
                )
                Text(
                    if (matches.isEmpty()) "0/0" else "${cursor + 1}/${matches.size}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                IconButton(onClick = { if (cursor > 0) vm.matchCursor.value = cursor - 1 }, enabled = matches.isNotEmpty()) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Hasil sebelumnya")
                }
                IconButton(onClick = { if (cursor < matches.lastIndex) vm.matchCursor.value = cursor + 1 }, enabled = matches.isNotEmpty()) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Hasil berikutnya")
                }
            }
        }
    } else null

    val h = header
    VaultScaffold(
        title = h?.title ?: "Percakapan",
        subtitle = h?.let {
            listOf(
                if (it.isGroup) "Grup" else "Pribadi",
                "${Format.number(count)} pesan",
                MonitoredApps.label(it.sourcePackage)
            ).joinToString(" · ")
        },
        onBack = navigator::back,
        snackbarHostState = snackbar,
        leading = { if (h != null) ConversationAvatar(h.title, h.conversationKey, h.isGroup, size = 38.dp) },
        actions = {
            IconButton(onClick = {
                searchOpen = !searchOpen
                if (!searchOpen) vm.searchQuery.value = ""
            }) {
                Icon(if (searchOpen) Icons.Rounded.Close else Icons.Outlined.Search, contentDescription = "Cari dalam percakapan")
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menu") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Ekspor percakapan (.txt)") },
                        leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            exportWarning = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Tandai semua sudah dihapus di WhatsApp") },
                        leadingIcon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            confirmMarkAll = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Hapus arsip percakapan", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            confirmDeleteConversation = true
                        }
                    )
                }
            }
        },
        belowTopBar = searchBar
    ) { padding ->
        val list = rows
        when {
            list == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Box(Modifier.padding(padding)) {
                EmptyState(Icons.Outlined.Info, "Percakapan kosong", "Semua pesan di percakapan ini sudah dihapus dari arsip.")
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                items(list, key = { it.key }) { row ->
                    when (row) {
                        is ChatRow.DayHeader -> DayHeaderView(row.label)
                        is ChatRow.Bubble -> if (row.item.type == MessageType.SYSTEM) {
                            SystemRow(row.item)
                        } else {
                            MessageBubble(
                                row = row,
                                query = query,
                                highlighted = row.item.id == currentMatch || (row.item.id == highlightMessageId && query.isBlank()),
                                onAction = { action, item ->
                                    when (action) {
                                        BubbleAction.COPY -> {
                                            copyToClipboard(context, item.body.ifBlank { MessagePreview.text(item.type, item.body, item.contentAvailable, item.attachmentName) })
                                        }
                                        BubbleAction.FAVORITE -> vm.toggleFavorite(item)
                                        BubbleAction.MARK_DELETED -> vm.setUserDeleted(item, true)
                                        BubbleAction.UNMARK_DELETED -> vm.setUserDeleted(item, false)
                                        BubbleAction.INFO -> {
                                            infoItem = item
                                        }
                                        BubbleAction.DELETE -> {
                                            pendingDelete = item
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (exportWarning) {
        ConfirmDialog(
            title = "Ekspor tanpa enkripsi?",
            message = "File .txt hasil ekspor bisa dibaca siapa saja yang membukanya. Simpan di lokasi yang aman. " +
                "Untuk cadangan terenkripsi, gunakan Backup & Restore.",
            confirmLabel = "Pilih lokasi",
            onConfirm = {
                exportWarning = false
                container.appLock.allowExternalTrip()
                val safeTitle = (h?.title ?: "percakapan").replace(Regex("[^\\p{L}\\p{N} _.-]"), "").trim().take(40)
                exportLauncher.launch("MessageVault - $safeTitle - ${Format.fileStamp(System.currentTimeMillis())}.txt")
            },
            onDismiss = { exportWarning = false }
        )
    }
    if (confirmMarkAll) {
        ConfirmDialog(
            title = "Tandai semua sudah dihapus?",
            message = "Gunakan ini jika Anda sudah menghapus/membersihkan chat ini di WhatsApp. MessageVault tidak bisa " +
                "mendeteksinya sendiri. Semua salinan tetap tersimpan di arsip dan muncul di Recovery › Pesan Dihapus.",
            confirmLabel = "Tandai",
            onConfirm = {
                confirmMarkAll = false
                vm.markAllUserDeleted()
            },
            onDismiss = { confirmMarkAll = false }
        )
    }
    if (confirmDeleteConversation) {
        ConfirmDialog(
            title = "Hapus arsip percakapan?",
            message = "Semua pesan percakapan ini akan dihapus permanen dari MessageVault. Chat di WhatsApp tidak terpengaruh.",
            confirmLabel = "Hapus permanen",
            destructive = true,
            onConfirm = {
                confirmDeleteConversation = false
                vm.deleteConversation { navigator.back() }
            },
            onDismiss = { confirmDeleteConversation = false }
        )
    }
    pendingDelete?.let { item ->
        ConfirmDialog(
            title = "Hapus pesan dari arsip?",
            message = "Salinan pesan ini akan dihapus permanen dari MessageVault.",
            confirmLabel = "Hapus",
            destructive = true,
            onConfirm = {
                pendingDelete = null
                vm.deleteMessage(item)
            },
            onDismiss = { pendingDelete = null }
        )
    }
    infoItem?.let { item -> MessageInfoDialog(item, h) { infoItem = null } }
}

@Composable
private fun DayHeaderView(label: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Pill(label, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SystemRow(item: MessageItem) {
    Text(
        item.body,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 6.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    row: ChatRow.Bubble,
    query: String,
    highlighted: Boolean,
    onAction: (BubbleAction, MessageItem) -> Unit
) {
    val m = row.item
    val status = LocalStatusColors.current
    val outgoing = m.isOutgoing
    var menu by remember { mutableStateOf(false) }
    val bubbleColor = if (outgoing) status.outgoingBubble else status.incomingBubble
    val textColor = if (outgoing) status.onOutgoingBubble else MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (outgoing) 18.dp else 4.dp,
        bottomEnd = if (outgoing) 4.dp else 18.dp
    )
    val mark = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start
    ) {
        Box {
            Column(
                Modifier
                    .widthIn(min = 96.dp, max = 320.dp)
                    .clip(shape)
                    .background(bubbleColor)
                    .then(if (highlighted) Modifier.testTag("pesan_dituju").border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                    .combinedClickable(onClick = { menu = true }, onLongClick = { menu = true })
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (row.showSender) {
                    Text(m.sender, style = MaterialTheme.typography.labelLarge, color = nameColor(m.sender))
                    Spacer(Modifier.height(2.dp))
                }
                BubbleContent(m, query, textColor, mark)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (m.isFavorite) Icon(Icons.Rounded.Star, contentDescription = "Favorit", tint = status.warning, modifier = Modifier.size(14.dp))
                    if (m.isEdited || m.isRevision) Text("diedit", style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.7f))
                    Icon(sourceIcon(m.source), contentDescription = m.source.label, tint = textColor.copy(alpha = 0.55f), modifier = Modifier.size(13.dp))
                    Text(Format.time(m.originalTimestamp), style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.7f))
                }
                if (m.deletedStatus != DeletedStatus.NONE) {
                    Spacer(Modifier.height(6.dp))
                    StatusPill(m.deletedStatus)
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                fun pick(action: BubbleAction) {
                    menu = false
                    onAction(action, m)
                }
                DropdownMenuItem(text = { Text("Salin") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = { pick(BubbleAction.COPY) })
                DropdownMenuItem(
                    text = { Text(if (m.isFavorite) "Hapus dari favorit" else "Tandai favorit") },
                    leadingIcon = { Icon(if (m.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarOutline, null) },
                    onClick = { pick(BubbleAction.FAVORITE) }
                )
                when (m.deletedStatus) {
                    DeletedStatus.NONE -> DropdownMenuItem(
                        text = { Text("Tandai sudah dihapus di WhatsApp") },
                        leadingIcon = { Icon(Icons.Outlined.DeleteSweep, null) },
                        onClick = { pick(BubbleAction.MARK_DELETED) }
                    )
                    DeletedStatus.USER_MARKED_DELETED -> DropdownMenuItem(
                        text = { Text("Batalkan tanda dihapus") },
                        leadingIcon = { Icon(Icons.Rounded.Restore, null) },
                        onClick = { pick(BubbleAction.UNMARK_DELETED) }
                    )
                    else -> Unit
                }
                DropdownMenuItem(text = { Text("Info arsip") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { pick(BubbleAction.INFO) })
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Hapus dari arsip", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { pick(BubbleAction.DELETE) }
                )
            }
        }
    }
}

@Composable
private fun BubbleContent(m: MessageItem, query: String, textColor: Color, mark: Color) {
    val muted = textColor.copy(alpha = 0.75f)
    when {
        m.decryptFailed -> Text("[Tidak dapat didekripsi di perangkat ini]", color = MaterialTheme.colorScheme.error, fontStyle = FontStyle.Italic)
        m.type == MessageType.REDACTED -> Text(
            "🔒 Ada pesan masuk, tetapi Android menyembunyikan isinya dari aplikasi ini. Buka WhatsApp untuk membacanya.",
            color = muted,
            fontStyle = FontStyle.Italic,
            style = MaterialTheme.typography.bodyMedium
        )
        m.type.isUnreadable || (!m.contentAvailable && m.type != MessageType.DELETED_PLACEHOLDER) -> Text(
            "🔒 Isi pesan tidak tersedia — WhatsApp tidak menampilkan isinya di notifikasi.",
            color = muted,
            fontStyle = FontStyle.Italic,
            style = MaterialTheme.typography.bodyMedium
        )
        m.type == MessageType.DELETED_PLACEHOLDER -> Text(
            if (m.source == SourceType.IMPORT) "🚫 Pesan ini sudah dihapus sebelum chat diekspor."
            else "🚫 Pesan ditarik sebelum isinya sempat tertangkap.",
            color = muted,
            fontStyle = FontStyle.Italic,
            style = MaterialTheme.typography.bodyMedium
        )
        m.type == MessageType.MEDIA_OMITTED -> Text("📎 Media tidak disertakan saat ekspor", color = muted, fontStyle = FontStyle.Italic)
        m.type.isMedia -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "${MessagePreview.icon(m.type)} ${m.type.label}${m.attachmentName?.let { " · $it" }.orEmpty()}",
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor
                )
            }
            Text(
                "File media tidak tersimpan (hanya keterangan yang tersedia).",
                style = MaterialTheme.typography.labelSmall,
                color = muted
            )
            val caption = m.body.trim().removePrefix(MessagePreview.icon(m.type)).trim()
            val looksLikeLabel = TextTools.normalizeKey(caption) in setOf("foto", "photo", "video", "audio", "stiker", "sticker", "gif", "dokumen", "document")
            if (caption.isNotEmpty() && !looksLikeLabel) {
                Spacer(Modifier.height(4.dp))
                Text(highlight(caption, query, mark), color = textColor, style = MaterialTheme.typography.bodyLarge)
            }
        }
        else -> Text(highlight(m.body, query, mark), color = textColor, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun sourceIcon(source: SourceType): ImageVector = when (source) {
    SourceType.NOTIFICATION -> Icons.Rounded.NotificationsActive
    SourceType.IMPORT -> Icons.Rounded.Description
    SourceType.MANUAL -> Icons.Rounded.EditNote
}

@Composable
private fun MessageInfoDialog(item: MessageItem, header: ConversationHeader?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Info arsip") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                InfoLine("Pengirim", if (item.isOutgoing) "${item.sender} (Anda)" else item.sender)
                InfoLine("Percakapan", header?.title ?: "-")
                InfoLine("Waktu pesan", Format.dateTimeSeconds(item.originalTimestamp))
                InfoLine(
                    if (item.source == SourceType.NOTIFICATION) "Waktu ditangkap" else "Waktu disimpan",
                    Format.dateTimeSeconds(item.capturedTimestamp)
                )
                InfoLine("Sumber", "${item.source.label} — ${ImportSources.label(item.importSource)}")
                InfoLine("Aplikasi", MonitoredApps.label(item.sourcePackage))
                InfoLine("Jenis pesan", item.type.label)
                InfoLine("Status arsip", item.deletedStatus.label)
                Text(item.deletedStatus.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                item.deletedDetectedAt?.let { InfoLine("Status tercatat", Format.dateTimeSeconds(it)) }
                item.attachmentName?.let { InfoLine("Lampiran", "$it (file tidak dipulihkan)") }
                if (item.isEdited || item.isRevision) InfoLine("Catatan", "Versi suntingan (diedit)")
                InfoLine("Penyimpanan", "Terenkripsi AES-256-GCM di perangkat ini")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(Modifier.padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Menyalin teks; di Android 13+ ditandai sensitif agar tidak tampil di pratinjau clipboard. */
private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText("Pesan MessageVault", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    clipboard.setPrimaryClip(clip)
}
