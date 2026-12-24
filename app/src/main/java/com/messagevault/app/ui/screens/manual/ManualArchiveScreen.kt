package com.messagevault.app.ui.screens.manual

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.IncomingShare
import com.messagevault.app.core.MessageType
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class ManualArchiveViewModel(private val container: AppContainer) : ViewModel() {
    val choices = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
    val existingTarget = MutableStateFlow<Pair<Long, String>?>(null)
    val newTitle = MutableStateFlow("Arsip pribadi")
    val isOutgoing = MutableStateFlow(true)
    val senderName = MutableStateFlow("")
    val body = MutableStateFlow("")
    val type = MutableStateFlow(MessageType.TEXT)
    val timestamp = MutableStateFlow(System.currentTimeMillis())
    val saving = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events

    init {
        viewModelScope.launch {
            choices.value = try {
                container.archive.conversationChoices()
            } catch (_: Exception) {
                emptyList()
            }
        }
        viewModelScope.launch {
            container.pendingShare.collect { share ->
                if (share is IncomingShare.Text && share.manual) {
                    container.pendingShare.value = null
                    body.value = share.text
                    isOutgoing.value = false
                    _events.emit("Teks yang dibagikan siap diarsipkan — lengkapi pengirim lalu simpan")
                }
            }
        }
    }

    fun save() {
        if (body.value.isBlank() && type.value == MessageType.TEXT) {
            _events.tryEmit("Isi pesan masih kosong")
            return
        }
        if (!isOutgoing.value && senderName.value.isBlank()) {
            _events.tryEmit("Isi nama pengirim")
            return
        }
        viewModelScope.launch {
            saving.value = true
            try {
                val saved = container.archive.addManualMessage(
                    existingConversationId = existingTarget.value?.first,
                    newConversationTitle = newTitle.value,
                    senderName = senderName.value.trim(),
                    isOutgoing = isOutgoing.value,
                    body = body.value,
                    type = type.value,
                    timestamp = timestamp.value
                )
                _events.emit(if (saved) "Pesan tersimpan di arsip" else "Pesan yang sama sudah ada di arsip")
                if (saved) body.value = ""
                choices.value = container.archive.conversationChoices()
            } catch (e: Exception) {
                _events.emit("Gagal menyimpan: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                saving.value = false
            }
        }
    }
}

private val manualTypes = listOf(
    MessageType.TEXT, MessageType.IMAGE, MessageType.VIDEO, MessageType.VOICE,
    MessageType.DOCUMENT, MessageType.LOCATION, MessageType.CONTACT, MessageType.UNKNOWN
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualArchiveScreen(navigator: Navigator) {
    val vm = vaultViewModel { ManualArchiveViewModel(it) }
    val choices by vm.choices.collectAsStateWithLifecycle()
    val target by vm.existingTarget.collectAsStateWithLifecycle()
    val newTitle by vm.newTitle.collectAsStateWithLifecycle()
    val outgoing by vm.isOutgoing.collectAsStateWithLifecycle()
    val sender by vm.senderName.collectAsStateWithLifecycle()
    val body by vm.body.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()
    val timestamp by vm.timestamp.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    var targetMenu by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    VaultScaffold(title = "Arsip manual", subtitle = "Simpan pesan Anda sendiri ke arsip", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                "Gunakan untuk menyimpan pesan yang tidak tertangkap otomatis, misalnya pesan yang Anda kirim dari WhatsApp. " +
                    "Pesan ditandai sebagai \"Manual\" agar jelas asalnya.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SectionHeader("Percakapan")
            Row(Modifier.fillMaxWidth().clickable { vm.existingTarget.value = null }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = target == null, onClick = { vm.existingTarget.value = null })
                Text("Percakapan baru / arsip pribadi")
            }
            if (target == null) {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { vm.newTitle.value = it },
                    label = { Text("Nama percakapan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Box {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = choices.isNotEmpty()) { targetMenu = true },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = target != null, onClick = { if (choices.isNotEmpty()) targetMenu = true }, enabled = choices.isNotEmpty())
                    Text(target?.let { "Ke: ${it.second}" } ?: "Percakapan yang sudah ada…")
                }
                DropdownMenu(expanded = targetMenu, onDismissRequest = { targetMenu = false }) {
                    choices.forEach { c ->
                        DropdownMenuItem(text = { Text(c.second) }, onClick = {
                            vm.existingTarget.value = c
                            targetMenu = false
                        })
                    }
                }
            }

            SectionHeader("Pengirim")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = outgoing, onClick = { vm.isOutgoing.value = true }, label = { Text("Saya") })
                FilterChip(selected = !outgoing, onClick = { vm.isOutgoing.value = false }, label = { Text("Orang lain") })
            }
            OutlinedTextField(
                value = sender,
                onValueChange = { vm.senderName.value = it },
                label = { Text(if (outgoing) "Nama Anda (opsional)" else "Nama pengirim") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            SectionHeader("Isi pesan")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(manualTypes) { t ->
                    FilterChip(selected = type == t, onClick = { vm.type.value = t }, label = { Text(t.label) })
                }
            }
            OutlinedTextField(
                value = body,
                onValueChange = { vm.body.value = it },
                label = { Text(if (type == MessageType.TEXT) "Teks pesan" else "Keterangan (opsional)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
            )

            SectionHeader("Waktu pesan")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showDate = true }) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.padding(3.dp))
                    Text(Format.date(timestamp))
                }
                OutlinedButton(onClick = { showTime = true }) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null)
                    Spacer(Modifier.padding(3.dp))
                    Text(Format.time(timestamp))
                }
            }

            Spacer(Modifier.height(24.dp))
            Button(onClick = vm::save, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                Text(if (saving) "Menyimpan…" else "Simpan ke arsip")
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDate) {
        val zone = ZoneId.systemDefault()
        val current = Instant.ofEpochMilli(timestamp).atZone(zone)
        val state = rememberDatePickerState(
            initialSelectedDateMillis = current.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc ->
                        val date = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        vm.timestamp.value = date.atTime(current.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                    }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Batal") } }
        ) {
            DatePicker(state = state)
        }
    }

    if (showTime) {
        val zone = ZoneId.systemDefault()
        val current = Instant.ofEpochMilli(timestamp).atZone(zone)
        val state = rememberTimePickerState(initialHour = current.hour, initialMinute = current.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("Pilih jam") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    val date: LocalDate = current.toLocalDate()
                    vm.timestamp.value = date.atTime(LocalTime.of(state.hour, state.minute)).atZone(zone).toInstant().toEpochMilli()
                    showTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Batal") } }
        )
    }
}
