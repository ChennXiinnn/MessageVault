package com.messagevault.app.ui.screens.messages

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MessagePreview
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.SourceType
import com.messagevault.app.core.TextTools
import com.messagevault.app.data.repo.ConversationSummary
import com.messagevault.app.data.repo.SearchHit
import com.messagevault.app.ui.common.ConversationAvatar
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.Pill
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.highlight
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

enum class ConversationFilter(val label: String) {
    ALL("Semua"),
    PRIVATE("Pribadi"),
    GROUP("Grup"),
    IMPORTED("Impor & manual");

    fun matches(c: ConversationSummary): Boolean = when (this) {
        ALL -> true
        PRIVATE -> !c.isGroup
        GROUP -> c.isGroup
        IMPORTED -> c.origin != SourceType.NOTIFICATION
    }
}

sealed interface SearchUi {
    data object Idle : SearchUi
    data object Loading : SearchUi
    data class Results(val query: String, val conversations: List<ConversationSummary>, val messages: List<SearchHit>) : SearchUi
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MessagesViewModel(private val container: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(ConversationFilter.ALL)

    private val all: StateFlow<List<ConversationSummary>?> = container.archive.observeConversationSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val conversations: StateFlow<List<ConversationSummary>?> = combine(all, filter) { list, f ->
        list?.filter { f.matches(it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val search: StateFlow<SearchUi> = combine(query.debounce(300), all) { q, list -> q to list.orEmpty() }
        .transformLatest { (q, list) ->
            val norm = TextTools.normalizeKey(q)
            if (norm.length < 2) {
                emit(SearchUi.Idle)
            } else {
                emit(SearchUi.Loading)
                val matchingConversations = list.filter { TextTools.normalizeKey(it.title).contains(norm) }
                val hits = container.archive.search(q)
                emit(SearchUi.Results(q.trim(), matchingConversations, hits))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUi.Idle)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagesScreen(navigator: Navigator) {
    val vm = vaultViewModel { MessagesViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val searching = query.isNotBlank()

    VaultScaffold(
        title = "Pesan",
        subtitle = conversations?.let { "${Format.number(it.size)} percakapan diarsipkan" },
        topLevel = true,
        actions = {
            IconButton(onClick = { navigator.open(Routes.RECOVERY) }) {
                Icon(Icons.Rounded.Restore, contentDescription = "Recovery: pesan ditarik & dihapus")
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { navigator.open(Routes.MANUAL) }) {
                Icon(Icons.Rounded.Add, contentDescription = "Tambah arsip manual")
            }
        },
        belowTopBar = {
            OutlinedTextField(
                value = query,
                onValueChange = { vm.query.value = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text("Cari nama, grup, atau isi pesan") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian") }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge
            )
            if (!searching) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ConversationFilter.entries) { f ->
                        FilterChip(selected = f == filter, onClick = { vm.filter.value = f }, label = { Text(f.label) })
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (searching) {
                SearchResults(search, onOpenConversation = { navigator.conversation(it) }, onOpenHit = { navigator.conversation(it.conversationId, it.messageId) })
            } else {
                val list = conversations
                when {
                    list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    list.isEmpty() -> EmptyState(
                        icon = Icons.Rounded.Forum,
                        title = "Belum ada arsip",
                        message = "Aktifkan pengarsipan di Dashboard agar pesan WhatsApp yang masuk tersimpan otomatis, atau impor file Export Chat.",
                        action = { OutlinedButton(onClick = { navigator.open(Routes.IMPORT) }) { Text("Impor Export Chat") } }
                    )
                    else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                        items(list, key = { it.id }) { c ->
                            ConversationRow(c) { navigator.conversation(c.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(c: ConversationSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ConversationAvatar(c.title, c.conversationKey, c.isGroup)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.isGroup) {
                    Icon(Icons.Rounded.Groups, contentDescription = "Grup", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    c.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (c.sourcePackage != MonitoredApps.WHATSAPP) {
                    Spacer(Modifier.width(6.dp))
                    Pill(
                        MonitoredApps.label(c.sourcePackage),
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            val prefix = when {
                c.lastOutgoing -> "Anda: "
                c.isGroup && !c.lastSender.isNullOrBlank() -> "${c.lastSender}: "
                else -> ""
            }
            Text(
                prefix + c.lastPreview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Format.listStamp(c.lastTimestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Pill(Format.number(c.messageCount), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun SearchResults(state: SearchUi, onOpenConversation: (Long) -> Unit, onOpenHit: (SearchHit) -> Unit) {
    when (state) {
        SearchUi.Idle -> EmptyState(Icons.Outlined.Search, "Ketik minimal 2 huruf", "Pencarian dilakukan di perangkat setelah arsip didekripsi. Tidak ada data yang dikirim ke mana pun.")
        SearchUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is SearchUi.Results -> {
            if (state.conversations.isEmpty() && state.messages.isEmpty()) {
                EmptyState(Icons.Rounded.SearchOff, "Tidak ditemukan", "Tidak ada percakapan atau pesan yang cocok dengan \"${state.query}\".")
                return
            }
            val mark = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
                if (state.conversations.isNotEmpty()) {
                    item { SectionHeader("Percakapan (${state.conversations.size})") }
                    items(state.conversations, key = { "c${it.id}" }) { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenConversation(c.id) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ConversationAvatar(c.title, c.conversationKey, c.isGroup, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(highlight(c.title, state.query, mark), style = MaterialTheme.typography.titleSmall)
                                Text("${Format.number(c.messageCount)} pesan", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item { SectionHeader("Pesan (${state.messages.size}${if (state.messages.size >= 300) "+" else ""})") }
                items(state.messages, key = { "m${it.messageId}" }) { hit ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenHit(hit) }
                            .padding(vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                highlight(hit.sender, state.query, mark),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(Format.dateTime(hit.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(hit.conversationTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            highlight(MessagePreview.text(hit.type, hit.body, true), state.query, mark),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
