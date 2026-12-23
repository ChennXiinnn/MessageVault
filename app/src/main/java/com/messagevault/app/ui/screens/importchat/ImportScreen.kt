package com.messagevault.app.ui.screens.importchat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.IncomingShare
import com.messagevault.app.core.DateOrder
import com.messagevault.app.core.ExportParseException
import com.messagevault.app.core.ParsedChat
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.BdReconcileResult
import com.messagevault.app.data.repo.ChatImportManager
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class ImportViewModel(private val container: AppContainer) : ViewModel() {

    sealed interface Step {
        data object PickFile : Step
        data object Loading : Step
        data class Preview(val file: ChatImportManager.LoadedFile, val parsed: ParsedChat, val previousImportAt: Long?) : Step
        data class Importing(val done: Int, val total: Int) : Step
        data class Done(val result: ArchiveRepository.ImportResult, val title: String, val bd: BdReconcileResult? = null) : Step
        data class Error(val message: String) : Step
    }

    val step = MutableStateFlow<Step>(Step.PickFile)
    val title = MutableStateFlow("")
    val selfName = MutableStateFlow<String?>(null)
    val includeSystem = MutableStateFlow(false)
    val mergeTarget = MutableStateFlow<Pair<Long, String>?>(null)
    val conversationChoices = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
    private var loadedFile: ChatImportManager.LoadedFile? = null

    init {
        // File yang dibagikan dari WhatsApp ("Ekspor chat" → Bagikan → MessageVault).
        viewModelScope.launch {
            container.pendingShare.collect { share ->
                if (share is IncomingShare.ChatFile) {
                    container.pendingShare.value = null
                    load(share.uri)
                }
            }
        }
        viewModelScope.launch {
            conversationChoices.value = try {
                container.archive.conversationChoices()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun load(uri: Uri) {
        viewModelScope.launch {
            step.value = Step.Loading
            try {
                val file = container.importer.load(uri)
                loadedFile = file
                title.value = ""
                selfName.value = null
                preview(file, null)
            } catch (e: Exception) {
                step.value = Step.Error(friendly(e))
            }
        }
    }

    fun changeDateOrder(order: DateOrder) {
        val file = loadedFile ?: return
        viewModelScope.launch {
            step.value = Step.Loading
            try {
                preview(file, order)
            } catch (e: Exception) {
                step.value = Step.Error(friendly(e))
            }
        }
    }

    private suspend fun preview(file: ChatImportManager.LoadedFile, order: DateOrder?) {
        val parsed = container.importer.parse(file, order)
        val previous = container.importer.previousImportAt(file)
        if (title.value.isBlank()) title.value = parsed.suggestedTitle ?: "Chat impor"
        step.value = Step.Preview(file, parsed, previous)
    }

    fun startImport() {
        val preview = step.value as? Step.Preview ?: return
        val chosenTitle = (mergeTarget.value?.second ?: title.value).ifBlank { "Chat impor" }
        viewModelScope.launch {
            step.value = Step.Importing(0, preview.parsed.messages.size)
            try {
                val others = preview.parsed.participants.filter { it != selfName.value }
                val fingerprint = withContext(Dispatchers.IO) { container.importer.fileFingerprint(preview.file) }
                val request = ArchiveRepository.ImportRequest(
                    parsed = preview.parsed,
                    conversationTitle = chosenTitle,
                    targetConversationId = mergeTarget.value?.first,
                    selfName = selfName.value,
                    includeSystemMessages = includeSystem.value,
                    isGroup = others.size > 1,
                    fileName = preview.file.innerFileName?.takeUnless { it.equals("_chat.txt", true) } ?: preview.file.displayName,
                    fileFormat = preview.file.fileFormat,
                    fileFingerprint = fingerprint
                )
                val result = container.archive.importChat(request, System.currentTimeMillis()) { done, total ->
                    step.value = Step.Importing(done, total)
                }
                // Cek kelengkapan Kotak Laporan BD bila percakapan tujuan adalah grup BD yang dipilih.
                val bdResult = try {
                    container.bd.reconcileImport(result.conversationId, result.importedChatId)
                } catch (_: Exception) {
                    null
                }
                step.value = Step.Done(result, chosenTitle, bdResult)
                conversationChoices.value = container.archive.conversationChoices()
            } catch (e: Exception) {
                step.value = Step.Error(friendly(e))
            }
        }
    }

    fun reset() {
        loadedFile = null
        title.value = ""
        selfName.value = null
        mergeTarget.value = null
        step.value = Step.PickFile
    }

    private fun friendly(e: Exception): String = when (e) {
        is ExportParseException -> e.message ?: "Format file tidak dikenali."
        is IOException -> e.message ?: "File tidak dapat dibaca."
        is SecurityException -> "Izin membaca file tidak tersedia. Pilih ulang file dari pemilih file."
        else -> "Gagal: ${e.message ?: e.javaClass.simpleName}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(navigator: Navigator) {
    val vm = vaultViewModel { ImportViewModel(it) }
    val container = LocalAppContainer.current
    val step by vm.step.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.load(uri)
    }
    val openPicker = {
        container.appLock.allowExternalTrip()
        picker.launch(arrayOf("text/plain", "application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    VaultScaffold(title = "Impor Export Chat", subtitle = "Riwayat chat dari file .txt / .zip WhatsApp", onBack = navigator::back) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when (val s = step) {
                ImportViewModel.Step.PickFile -> PickFileContent(openPicker)
                ImportViewModel.Step.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Membaca file…")
                    }
                }
                is ImportViewModel.Step.Preview -> PreviewContent(vm, s)
                is ImportViewModel.Step.Importing -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Mengimpor & mengenkripsi pesan…", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(16.dp))
                    val fraction = if (s.total == 0) 0f else s.done.toFloat() / s.total
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("${Format.number(s.done)} / ${Format.number(s.total)}")
                }
                is ImportViewModel.Step.Done -> ResultContent(
                    s,
                    onOpen = { navigator.conversation(s.result.conversationId) },
                    onAnother = vm::reset
                )
                is ImportViewModel.Step.Error -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(12.dp))
                    Text(s.message, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = openPicker) { Text("Pilih file lain") }
                }
            }
        }
    }
}

@Composable
private fun PickFileContent(onPick: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            VaultCard {
                Text("Cara mengekspor chat dari WhatsApp", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                listOf(
                    "Buka chat yang ingin diarsipkan di WhatsApp (untuk chat terkunci, buka dulu dengan autentikasi Anda).",
                    "Ketuk ⋮ (Lainnya) → Lainnya → Ekspor chat.",
                    "Pilih \"Tanpa media\" (disarankan, file .txt) atau \"Sertakan media\" (.zip).",
                    "Pada menu Bagikan, pilih MessageVault — atau simpan file lalu pilih lewat tombol di bawah."
                ).forEachIndexed { i, text ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text("${i + 1}.", modifier = Modifier.width(22.dp), color = MaterialTheme.colorScheme.primary)
                        Text(text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        item {
            Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Pilih file .txt / .zip")
            }
        }
        item {
            Text(
                "Yang dipulihkan: teks pesan, pengirim, waktu, dan urutan. Pesan multiline dikenali, duplikat dilewati " +
                    "otomatis. Foto/video/dokumen hanya dicatat namanya — file media tidak ikut dipulihkan. Pesan yang sudah " +
                    "dihapus sebelum ekspor tidak ada di file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PreviewContent(vm: ImportViewModel, preview: ImportViewModel.Step.Preview) {
    val parsed = preview.parsed
    val title by vm.title.collectAsStateWithLifecycle()
    val selfName by vm.selfName.collectAsStateWithLifecycle()
    val includeSystem by vm.includeSystem.collectAsStateWithLifecycle()
    val mergeTarget by vm.mergeTarget.collectAsStateWithLifecycle()
    val choices by vm.conversationChoices.collectAsStateWithLifecycle()
    val status = LocalStatusColors.current
    var mergeMenu by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            VaultCard {
                Text(preview.file.displayName ?: "File impor", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${Format.bytes(preview.file.sizeBytes)} · ${if (preview.file.fileFormat.endsWith("zip")) "ZIP" else "TXT"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                PreviewLine("Pesan terbaca", Format.number(parsed.userMessageCount))
                PreviewLine("Pesan sistem", Format.number(parsed.systemCount))
                PreviewLine("Peserta", Format.number(parsed.participants.size))
                PreviewLine(
                    "Rentang waktu",
                    "${parsed.firstTimestamp?.let { Format.date(it) } ?: "-"} – ${parsed.lastTimestamp?.let { Format.date(it) } ?: "-"}"
                )
                PreviewLine("Lampiran (tidak dipulihkan)", Format.number(parsed.attachmentCount))
                PreviewLine("Pesan diedit", Format.number(parsed.editedCount))
                if (parsed.skippedLines > 0) PreviewLine("Baris tidak terbaca", Format.number(parsed.skippedLines))
            }
        }

        preview.previousImportAt?.let { at ->
            item {
                VaultCard(containerColor = status.warningContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = status.onWarningContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "File yang sama pernah diimpor pada ${Format.dateTime(at)}. Pesan yang sudah ada akan dilewati otomatis.",
                            color = status.onWarningContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item {
            SectionHeader("Format tanggal")
            if (parsed.dateOrderAmbiguous) {
                Text(
                    "Urutan tanggal tidak bisa dipastikan otomatis (semua tanggal ≤ 12). Pastikan pilihan ini sesuai dengan HP asal ekspor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = status.warning
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DateOrder.DAY_FIRST, DateOrder.MONTH_FIRST).forEach { order ->
                    FilterChip(
                        selected = parsed.dateOrder == order,
                        onClick = { if (parsed.dateOrder != order) vm.changeDateOrder(order) },
                        label = { Text(order.label) }
                    )
                }
            }
        }

        item {
            SectionHeader("Simpan ke")
            Row(Modifier.fillMaxWidth().clickable { vm.mergeTarget.value = null }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = mergeTarget == null, onClick = { vm.mergeTarget.value = null })
                Text("Percakapan baru")
            }
            if (mergeTarget == null) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { vm.title.value = it },
                    label = { Text("Nama percakapan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Box {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = choices.isNotEmpty()) { mergeMenu = true },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = mergeTarget != null, onClick = { if (choices.isNotEmpty()) mergeMenu = true }, enabled = choices.isNotEmpty())
                    Text(
                        mergeTarget?.let { "Gabungkan ke: ${it.second}" } ?: "Gabungkan ke percakapan yang sudah ada…",
                        color = if (choices.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(expanded = mergeMenu, onDismissRequest = { mergeMenu = false }) {
                    choices.forEach { choice ->
                        DropdownMenuItem(text = { Text(choice.second) }, onClick = {
                            vm.mergeTarget.value = choice
                            mergeMenu = false
                        })
                    }
                }
            }
        }

        item {
            SectionHeader("Nama Anda di chat ini")
            Text(
                "Pesan dari nama ini ditandai sebagai pesan milik Anda (muncul di Arsip Pribadi).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(parsed.participants.take(60)) { name ->
            Row(Modifier.fillMaxWidth().clickable { vm.selfName.value = name }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selfName == name, onClick = { vm.selfName.value = name })
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clickable { vm.selfName.value = null }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selfName == null, onClick = { vm.selfName.value = null })
                Text("Tidak ada / tidak yakin")
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Sertakan pesan sistem", style = MaterialTheme.typography.bodyLarge)
                    Text("Mis. \"Pesan terenkripsi end-to-end\", perubahan nama grup", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = includeSystem, onCheckedChange = { vm.includeSystem.value = it })
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Button(onClick = vm::startImport, modifier = Modifier.fillMaxWidth()) {
                Text("Impor ${Format.number(if (includeSystem) parsed.messages.size else parsed.userMessageCount)} pesan")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = vm::reset, modifier = Modifier.fillMaxWidth()) { Text("Batal") }
        }
    }
}

@Composable
private fun PreviewLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ResultContent(done: ImportViewModel.Step.Done, onOpen: () -> Unit, onAnother: () -> Unit) {
    val status = LocalStatusColors.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = status.success, modifier = Modifier.padding(8.dp))
        Text("Impor selesai", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        VaultCard {
            PreviewLine("Percakapan", done.title)
            PreviewLine("Pesan baru tersimpan", Format.number(done.result.inserted))
            PreviewLine("Duplikat dilewati", Format.number(done.result.duplicates))
            if (done.result.skippedSystem > 0) PreviewLine("Pesan sistem tidak diimpor", Format.number(done.result.skippedSystem))
        }
        done.bd?.let { bd ->
            Spacer(Modifier.height(12.dp))
            VaultCard {
                Text("Cek kelengkapan Kotak Laporan BD", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Pesan ${bd.windowHours} jam terakhir dibandingkan dengan yang tertangkap notifikasi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                PreviewLine("Pesan diperiksa", Format.number(bd.checked))
                PreviewLine("Sudah ada di Kotak/disaring", Format.number(bd.alreadyThere))
                PreviewLine("Laporan baru (tanda \"dari impor\")", Format.number(bd.addedReports))
                PreviewLine("Obrolan baru disaring", Format.number(bd.addedOther))
                if (bd.completedTexts > 0) PreviewLine("Teks dilengkapi dari ekspor", Format.number(bd.completedTexts))
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("Buka percakapan") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onAnother, modifier = Modifier.fillMaxWidth()) { Text("Impor file lain") }
    }
}
