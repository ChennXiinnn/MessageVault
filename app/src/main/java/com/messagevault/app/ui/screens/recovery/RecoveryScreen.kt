package com.messagevault.app.ui.screens.recovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MessagePreview
import com.messagevault.app.core.TextTools
import com.messagevault.app.data.db.ArchiveStats
import com.messagevault.app.data.repo.ContactItem
import com.messagevault.app.data.repo.ImportedChatItem
import com.messagevault.app.data.repo.MessageItem
import com.messagevault.app.data.repo.RecoveryCategory
import com.messagevault.app.data.repo.RecoveryFilter
import com.messagevault.app.ui.common.ConversationAvatar
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.SourcePill
import com.messagevault.app.ui.common.StatusPill
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class RecoveryViewModel(container: AppContainer) : ViewModel() {
    val category = MutableStateFlow(RecoveryCategory.REVOKED)
    val filter = MutableStateFlow(RecoveryFilter())
    val contactName = MutableStateFlow<String?>(null)

    val items: StateFlow<List<MessageItem>?> = combine(category, filter) { c, f -> c to f }
        .flatMapLatest { (c, f) ->
            val source: Flow<List<MessageItem>?> = container.archive.observeRecovery(c, f)
            source.onStart { emit(null) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val contacts: StateFlow<List<ContactItem>> = container.archive.observeContacts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val importedChats: StateFlow<List<ImportedChatItem>> = container.archive.observeImportedChats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stats: StateFlow<ArchiveStats> = container.archive.observeStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArchiveStats.EMPTY)

    fun setDateRange(from: Long?, to: Long?) {
        filter.value = filter.value.copy(from = from ?: 0L, to = to ?: Long.MAX_VALUE)
    }

    fun setContact(contact: ContactItem?) {
        filter.value = filter.value.copy(contactId = contact?.id)
        contactName.value = contact?.name
    }
}

private data class CategoryInfo(val category: RecoveryCategory, val icon: ImageVector, val explanation: String)

private val categoryInfos = listOf(
    CategoryInfo(
        RecoveryCategory.REVOKED, Icons.Rounded.Restore,
        "Pesan yang sudah tersimpan lalu ditarik pengirim. \"Ditarik pengirim\" = WhatsApp mengganti isinya dengan tanda " +
            "\"pesan ini telah dihapus\" di notifikasi. \"Kemungkinan ditarik\" = pesan hilang dari notifikasi tanpa tanda tersebut " +
            "(belum pasti). Jika isi belum sempat tertangkap, hanya kejadiannya yang dicatat."
    ),
    CategoryInfo(
        RecoveryCategory.DELETED, Icons.Rounded.DeleteSweep,
        "MessageVault tidak bisa melihat isi aplikasi WhatsApp, jadi pesan yang Anda hapus sendiri perlu ditandai: buka " +
            "percakapan → tekan pesan → \"Tandai sudah dihapus di WhatsApp\". Salinannya tetap utuh di sini."
    ),
    CategoryInfo(
        RecoveryCategory.IMPORTED, Icons.Rounded.Description,
        "Pesan dari file Export Chat WhatsApp. Lampiran hanya dicatat namanya — file foto/video tidak ikut dipulihkan."
    ),
    CategoryInfo(
        RecoveryCategory.PERSONAL, Icons.Rounded.EditNote,
        "Pesan milik Anda: balasan lewat notifikasi, pesan impor atas nama Anda, dan pesan yang ditambahkan manual."
    ),
    CategoryInfo(RecoveryCategory.FAVORITES, Icons.Rounded.Star, "Pesan yang Anda tandai favorit.")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryScreen(navigator: Navigator) {
    val vm = vaultViewModel { RecoveryViewModel(it) }
    val category by vm.category.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val contactName by vm.contactName.collectAsStateWithLifecycle()
    val imported by vm.importedChats.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()

    var showDatePicker by remember { mutableStateOf(false) }
    var showContactPicker by remember { mutableStateOf(false) }
    val info = categoryInfos.first { it.category == category }

    fun countFor(c: RecoveryCategory): Int? = when (c) {
        RecoveryCategory.REVOKED -> stats.revokedDetected + stats.possiblyRevoked
        RecoveryCategory.DELETED -> stats.userMarkedDeleted
        RecoveryCategory.IMPORTED -> stats.importedMessages
        RecoveryCategory.PERSONAL -> null
        RecoveryCategory.FAVORITES -> stats.favoriteMessages
    }

    VaultScaffold(
        title = "Recovery",
        subtitle = "Pesan ditarik, dihapus, impor, & arsip pribadi",
        onBack = { navigator.back() },
        belowTopBar = {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categoryInfos) { ci ->
                    val count = countFor(ci.category)
                    FilterChip(
                        selected = ci.category == category,
                        onClick = { vm.category.value = ci.category },
                        label = { Text(if (count != null) "${ci.category.title} ($count)" else ci.category.title) },
                        leadingIcon = { Icon(ci.icon, contentDescription = null) }
                    )
                }
            }
            if (category != RecoveryCategory.FAVORITES) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val hasDate = filter.from > 0L || filter.to != Long.MAX_VALUE
                    InputChip(
                        selected = hasDate,
                        onClick = { showDatePicker = true },
                        label = {
                            Text(
                                if (hasDate) "${if (filter.from > 0) Format.date(filter.from) else "…"} – " +
                                    (if (filter.to != Long.MAX_VALUE) Format.date(filter.to) else "…")
                                else "Semua tanggal"
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
                        trailingIcon = if (hasDate) {
                            { Text("✕", modifier = Modifier.clickable { vm.setDateRange(null, null) }) }
                        } else null
                    )
                    InputChip(
                        selected = contactName != null,
                        onClick = { showContactPicker = true },
                        label = { Text(contactName ?: "Semua pengirim", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                        trailingIcon = if (contactName != null) {
                            { Text("✕", modifier = Modifier.clickable { vm.setContact(null) }) }
                        } else null
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(info.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (category == RecoveryCategory.IMPORTED && imported.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(imported, key = { it.id }) { chat ->
                            VaultCard(
                                modifier = Modifier.width(250.dp),
                                onClick = { navigator.conversation(chat.conversationId) },
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Text(chat.conversationTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(chat.fileName ?: "File impor", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                Text("${Format.number(chat.insertedCount)} pesan baru · ${Format.number(chat.duplicateCount)} duplikat", style = MaterialTheme.typography.bodySmall)
                                Text("Diimpor ${Format.dateTime(chat.importedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            val list = items
            when {
                list == null -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                list.isEmpty() -> item {
                    EmptyState(
                        icon = info.icon,
                        title = "Belum ada pesan di kategori ini",
                        message = if (category == RecoveryCategory.IMPORTED) "Impor file Export Chat WhatsApp untuk mengisi riwayat."
                        else "Pesan akan muncul di sini setelah memenuhi kategori ${info.category.title.lowercase()}.",
                        action = if (category == RecoveryCategory.IMPORTED) {
                            { TextButton(onClick = { navigator.open(Routes.IMPORT) }) { Icon(Icons.Rounded.FileOpen, null); Spacer(Modifier.width(6.dp)); Text("Impor sekarang") } }
                        } else null
                    )
                }
                else -> {
                    items(list, key = { it.id }) { m ->
                        RecoveryCard(m) { navigator.conversation(m.conversationId, m.id) }
                    }
                    if (list.size >= 500) {
                        item {
                            Text(
                                "Menampilkan 500 pesan terbaru. Persempit dengan filter tanggal atau pengirim.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val start = state.selectedStartDateMillis
                    val end = state.selectedEndDateMillis ?: start
                    vm.setDateRange(
                        start?.let { Format.startOfDayFromPicker(it) },
                        end?.let { Format.endOfDayFromPicker(it) }
                    )
                    showDatePicker = false
                }) { Text("Terapkan") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Batal") } }
        ) {
            DateRangePicker(state = state, modifier = Modifier.heightIn(max = 520.dp), title = {
                Text("Pilih rentang tanggal", modifier = Modifier.padding(start = 24.dp, top = 16.dp))
            })
        }
    }

    if (showContactPicker) {
        var search by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showContactPicker = false },
            title = { Text("Filter pengirim") },
            text = {
                Column {
                    OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true, placeholder = { Text("Cari nama") })
                    Spacer(Modifier.height(8.dp))
                    val norm = TextTools.normalizeKey(search)
                    val filtered = contacts.filter { norm.isBlank() || TextTools.normalizeKey(it.name).contains(norm) }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        item {
                            Text(
                                "Semua pengirim",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        vm.setContact(null)
                                        showContactPicker = false
                                    }
                                    .padding(vertical = 12.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider()
                        }
                        items(filtered, key = { it.id }) { c ->
                            Text(
                                c.name,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        vm.setContact(c)
                                        showContactPicker = false
                                    }
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showContactPicker = false }) { Text("Tutup") } }
        )
    }
}

@Composable
private fun RecoveryCard(m: MessageItem, onClick: () -> Unit) {
    VaultCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConversationAvatar(m.conversationTitle ?: m.sender, null, m.conversationIsGroup, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (m.isOutgoing) "${m.sender} (Anda)" else m.sender,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (m.conversationIsGroup) "Grup: ${m.conversationTitle}" else (m.conversationTitle ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(m.type.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (m.decryptFailed) "[Tidak dapat didekripsi]" else MessagePreview.text(m.type, m.body, m.contentAvailable, m.attachmentName),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusPill(m.deletedStatus)
            SourcePill(m.source)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Waktu pesan: ${Format.dateTime(m.originalTimestamp)} · Ditangkap: ${Format.dateTime(m.capturedTimestamp)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        m.deletedDetectedAt?.let {
            Text("Status tercatat: ${Format.dateTime(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
