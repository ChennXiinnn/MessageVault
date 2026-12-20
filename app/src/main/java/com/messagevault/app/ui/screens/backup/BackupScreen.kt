package com.messagevault.app.ui.screens.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.BackupCrypto
import com.messagevault.app.data.db.ArchiveStats
import com.messagevault.app.data.db.BackupHistoryEntity
import com.messagevault.app.data.repo.BackupRepository
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PasswordField
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.TypedConfirmDialog
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BackupViewModel(private val container: AppContainer) : ViewModel() {

    sealed interface Op {
        data object Idle : Op
        data class Working(val label: String, val done: Int = 0, val total: Int = 0) : Op
        data class Opened(val backup: BackupRepository.OpenedBackup) : Op
        data class Finished(val message: String, val success: Boolean) : Op
    }

    val op = MutableStateFlow<Op>(Op.Idle)
    val stats: StateFlow<ArchiveStats> = container.archive.observeStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArchiveStats.EMPTY)
    val history: StateFlow<List<BackupHistoryEntity>> = container.backup.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val lastExport: StateFlow<BackupHistoryEntity?> = container.backup.observeLastExport()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val dbSize = MutableStateFlow(0L)

    private var pendingExportPassword: CharArray? = null
    private var pendingOpenUri: Uri? = null

    fun refreshSize() {
        viewModelScope.launch(Dispatchers.IO) { dbSize.value = container.backup.localDatabaseSizeBytes() }
    }

    fun prepareExport(password: String) {
        pendingExportPassword = password.toCharArray()
    }

    fun cancelExport() {
        pendingExportPassword?.fill('\u0000')
        pendingExportPassword = null
    }

    fun export(uri: Uri, label: String) {
        val password = pendingExportPassword ?: return
        pendingExportPassword = null
        viewModelScope.launch {
            op.value = Op.Working("Mengekspor & mengenkripsi arsip…")
            op.value = try {
                val r = container.backup.export(uri, password, label)
                val skipped = if (r.skippedUnreadable > 0) " (${r.skippedUnreadable} pesan rusak dilewati)" else ""
                Op.Finished(
                    "Backup tersimpan: ${Format.number(r.messages)} pesan dari ${Format.number(r.conversations)} percakapan, " +
                        "${Format.bytes(r.sizeBytes)}$skipped. Simpan password Anda — tanpa password, backup tidak bisa dibuka.",
                    true
                )
            } catch (e: Exception) {
                Op.Finished("Ekspor gagal: ${e.message ?: e.javaClass.simpleName}", false)
            }
            refreshSize()
        }
    }

    fun setOpenUri(uri: Uri) {
        pendingOpenUri = uri
    }

    fun open(password: String, label: String?) {
        val uri = pendingOpenUri ?: return
        viewModelScope.launch {
            op.value = Op.Working("Membuka & memverifikasi backup…")
            op.value = try {
                Op.Opened(container.backup.open(uri, password.toCharArray(), label))
            } catch (e: BackupCrypto.WrongPasswordException) {
                Op.Finished("Password salah atau file backup rusak.", false)
            } catch (e: BackupCrypto.InvalidBackupException) {
                Op.Finished(e.message ?: "File bukan backup MessageVault.", false)
            } catch (e: Exception) {
                Op.Finished("Gagal membuka backup: ${e.message ?: e.javaClass.simpleName}", false)
            }
        }
    }

    fun restore(replace: Boolean) {
        val opened = (op.value as? Op.Opened)?.backup ?: return
        val label = if (replace) "Mengganti arsip dengan backup…" else "Menggabungkan backup ke arsip…"
        viewModelScope.launch {
            op.value = Op.Working(label, 0, opened.header.messages)
            op.value = try {
                val r = container.backup.restore(opened, replace) { done, total -> op.value = Op.Working(label, done, total) }
                val settingsNote = if (r.settingsRestored > 0) {
                    " Pengaturan tema, pengarsipan, dan retensi dari backup ikut diterapkan. PIN & kunci aplikasi tidak berubah."
                } else {
                    ""
                }
                Op.Finished(
                    "Selesai. ${Format.number(r.inserted)} pesan dipulihkan, ${Format.number(r.duplicates)} duplikat dilewati, " +
                        "${Format.number(r.conversationsCreated)} percakapan baru." + settingsNote,
                    true
                )
            } catch (e: Exception) {
                Op.Finished("Pemulihan gagal dan dibatalkan — arsip lama tidak berubah. (${e.message ?: e.javaClass.simpleName})", false)
            }
            refreshSize()
        }
    }

    fun dismiss() {
        op.value = Op.Idle
    }
}

@Composable
fun BackupScreen(navigator: Navigator) {
    val vm = vaultViewModel { BackupViewModel(it) }
    val container = LocalAppContainer.current
    val op by vm.op.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val lastExport by vm.lastExport.collectAsStateWithLifecycle()
    val dbSize by vm.dbSize.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshSize() }

    var showExportPassword by remember { mutableStateOf(false) }
    var showOpenPassword by remember { mutableStateOf(false) }
    var openLabel by remember { mutableStateOf<String?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    var exportName by remember { mutableStateOf("") }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupRepository.MIME_TYPE)) { uri ->
        if (uri != null) vm.export(uri, exportName) else vm.cancelExport()
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.setOpenUri(uri)
            openLabel = uri.lastPathSegment
            showOpenPassword = true
        }
    }

    VaultScaffold(title = "Backup & Restore", subtitle = "Arsip terenkripsi milik Anda sendiri", onBack = navigator::back) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item { SectionHeader("Status arsip lokal") }
            item {
                VaultCard {
                    InfoRow("Pesan tersimpan", Format.number(stats.totalMessages))
                    InfoRow("Percakapan", Format.number(stats.totalConversations))
                    InfoRow("Ukuran database", Format.bytes(dbSize))
                    InfoRow("Backup terakhir", lastExport?.let { Format.dateTime(it.createdAt) } ?: "Belum pernah")
                    InfoRow("Enkripsi", "AES-256-GCM (kunci di Android Keystore)")
                }
            }

            item { OperationCard(op, onRestore = { replace -> if (replace) confirmReplace = true else vm.restore(false) }, onDismiss = vm::dismiss) }

            item { SectionHeader("Ekspor") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        Icons.Rounded.Upload,
                        "Ekspor arsip terenkripsi",
                        "Pilih lokasi (penyimpanan HP, SD card, atau folder cloud) lewat pemilih file Android",
                        onClick = { showExportPassword = true }
                    )
                }
            }

            item { SectionHeader("Impor & pulihkan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        Icons.Rounded.Download,
                        "Buka file backup (.mvbak)",
                        "Gabungkan ke arsip, atau ganti seluruh arsip. Butuh password backup.",
                        onClick = {
                            container.appLock.allowExternalTrip()
                            openLauncher.launch(arrayOf("*/*"))
                        }
                    )
                }
            }

            item { SectionHeader("Backup WhatsApp resmi") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(Icons.Rounded.CloudDone, "Periksa backup WhatsApp", "Tanggal backup, akun Google, backup terenkripsi", onClick = { navigator.open(Routes.guide("wa_backup")) })
                    SettingRow(Icons.Rounded.SettingsBackupRestore, "Cara restore lewat WhatsApp", "Baca peringatan sebelum memulihkan", onClick = { navigator.open(Routes.guide("wa_restore")) })
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "MessageVault tidak bisa (dan tidak mencoba) mendekripsi file backup WhatsApp (.crypt14/.crypt15). " +
                        "Pemulihan riwayat WhatsApp hanya melalui mekanisme resmi WhatsApp.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (history.isNotEmpty()) {
                item { SectionHeader("Riwayat backup") }
                items(history, key = { it.id }) { h -> HistoryRow(h) }
            }
        }
    }

    if (showExportPassword) {
        ExportPasswordDialog(
            onDismiss = { showExportPassword = false },
            onConfirm = { password ->
                showExportPassword = false
                vm.prepareExport(password)
                exportName = "MessageVault-backup-${Format.fileStamp(System.currentTimeMillis())}.${BackupRepository.FILE_EXTENSION}"
                container.appLock.allowExternalTrip()
                createLauncher.launch(exportName)
            }
        )
    }

    if (showOpenPassword) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showOpenPassword = false },
            title = { Text("Password backup") },
            text = {
                Column {
                    Text("Masukkan password yang dipakai saat backup dibuat.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    PasswordField(password, { password = it }, "Password")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showOpenPassword = false
                    vm.open(password, openLabel)
                }, enabled = password.isNotEmpty()) { Text("Buka") }
            },
            dismissButton = { TextButton(onClick = { showOpenPassword = false }) { Text("Batal") } }
        )
    }

    if (confirmReplace) {
        TypedConfirmDialog(
            title = "Ganti seluruh arsip?",
            message = "Semua isi arsip saat ini akan diganti dengan isi backup. Pengaturan tema, pengarsipan, dan retensi " +
                "juga mengikuti backup (PIN & kunci aplikasi tidak). Jika proses gagal di tengah jalan, perubahan dibatalkan " +
                "otomatis. Pertimbangkan membuat backup arsip saat ini terlebih dahulu.",
            keyword = "GANTI",
            confirmLabel = "Ganti arsip",
            onConfirm = {
                confirmReplace = false
                vm.restore(true)
            },
            onDismiss = { confirmReplace = false }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun OperationCard(op: BackupViewModel.Op, onRestore: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val status = LocalStatusColors.current
    when (op) {
        BackupViewModel.Op.Idle -> Unit
        is BackupViewModel.Op.Working -> {
            Spacer(Modifier.height(12.dp))
            VaultCard {
                Text(op.label, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(12.dp))
                if (op.total > 0) {
                    LinearProgressIndicator(progress = { op.done.toFloat() / op.total }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text("${Format.number(op.done)} / ${Format.number(op.total)} pesan", style = MaterialTheme.typography.labelMedium)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        is BackupViewModel.Op.Opened -> {
            val h = op.backup.header
            Spacer(Modifier.height(12.dp))
            VaultCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Text("Backup berhasil dibuka", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Dibuat ${Format.dateTime(h.createdAt)} (MessageVault ${h.appVersion})\n" +
                        "${Format.number(h.messages)} pesan · ${Format.number(h.conversations)} percakapan · ${Format.number(h.importedChats)} file impor",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onRestore(false) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Gabungkan ke arsip (lewati duplikat, pengaturan tetap)")
                }
                OutlinedButton(onClick = { onRestore(true) }, modifier = Modifier.fillMaxWidth()) { Text("Ganti seluruh arsip dengan backup ini") }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Batal") }
            }
        }
        is BackupViewModel.Op.Finished -> {
            Spacer(Modifier.height(12.dp))
            VaultCard(containerColor = if (op.success) status.successContainer else MaterialTheme.colorScheme.errorContainer) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        if (op.success) Icons.Rounded.CloudDone else Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = if (op.success) status.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        op.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (op.success) status.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Tutup") }
            }
        }
    }
}

@Composable
private fun HistoryRow(h: BackupHistoryEntity) {
    val label = when (h.operation) {
        BackupRepository.OP_EXPORT -> "Ekspor"
        BackupRepository.OP_IMPORT_MERGE -> "Impor (gabung)"
        BackupRepository.OP_RESTORE_REPLACE -> "Pulihkan (ganti)"
        else -> h.operation
    }
    val ok = h.status == BackupRepository.STATUS_SUCCESS
    VaultCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$label · ${if (ok) "Berhasil" else "Gagal"}", style = MaterialTheme.typography.titleSmall, color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                Text(Format.dateTime(h.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                h.fileLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                h.errorMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
            }
            if (ok) Text("${Format.number(h.messageCount)} pesan", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ExportPasswordDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val longEnough = password.length >= BackupCrypto.MIN_PASSWORD_LENGTH
    val matches = password == confirm
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Password backup") },
        text = {
            Column {
                Text(
                    "Backup dienkripsi AES-256 dengan password ini agar bisa dipulihkan di HP lain. Password tidak disimpan " +
                        "dan TIDAK bisa dipulihkan jika lupa.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                PasswordField(
                    password, { password = it }, "Password (min. ${BackupCrypto.MIN_PASSWORD_LENGTH} karakter)",
                    isError = password.isNotEmpty() && !longEnough
                )
                Spacer(Modifier.height(8.dp))
                PasswordField(
                    confirm, { confirm = it }, "Ulangi password",
                    isError = confirm.isNotEmpty() && !matches,
                    supportingText = if (confirm.isNotEmpty() && !matches) "Password tidak sama" else null
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(password) }, enabled = longEnough && matches) { Text("Lanjut pilih lokasi") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
