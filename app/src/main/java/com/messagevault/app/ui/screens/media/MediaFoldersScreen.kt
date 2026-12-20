package com.messagevault.app.ui.screens.media

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.data.repo.MediaJobState
import com.messagevault.app.data.repo.MediaRepository
import com.messagevault.app.data.repo.MediaTreeItem
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.service.WorkScheduler
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MediaFoldersViewModel(private val container: AppContainer) : ViewModel() {
    val trees: StateFlow<List<MediaTreeItem>?> = container.media.observeTrees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val count: StateFlow<Int> = container.media.observeFileCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val job: StateFlow<MediaJobState> = container.media.jobState
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun add(uri: android.net.Uri, onResult: (String) -> Unit) = viewModelScope.launch {
        when (val r = container.media.addTree(uri)) {
            is MediaRepository.AddFolderResult.Added -> {
                onResult(if (r.looksLikeWhatsApp) "Folder ditambahkan: ${r.label}" else "Folder ditambahkan, tetapi tidak tampak seperti folder media WhatsApp. Pengirim tidak akan dicocokkan.")
                WorkScheduler.scanMediaNow(container.app)
            }
            is MediaRepository.AddFolderResult.AlreadyAdded -> onResult("Folder ini sudah ditambahkan.")
            is MediaRepository.AddFolderResult.Failed -> onResult(r.reason)
        }
    }

    fun remove(id: Long) = viewModelScope.launch { container.media.removeTree(id) }
    fun scan() = WorkScheduler.scanMediaNow(container.app)

    fun setMatching(enabled: Boolean) = viewModelScope.launch {
        container.settings.setMediaSenderMatching(enabled)
        if (enabled) WorkScheduler.scanMediaNow(container.app) else container.media.clearMatches()
    }
}

@Composable
fun MediaFoldersScreen(navigator: Navigator) {
    val vm = vaultViewModel { MediaFoldersViewModel(it) }
    val trees by vm.trees.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val job by vm.job.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var removing by remember { mutableStateOf<MediaTreeItem?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.add(uri) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    }

    VaultScaffold(title = "Folder media", subtitle = "${Format.number(count)} file terindeks", onBack = { navigator.back() }, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                VaultCard {
                    Text(
                        "Akses diberikan per folder lewat pemilih folder Android (Storage Access Framework). MessageVault hanya bisa membaca folder yang Anda pilih, dan Anda bisa mencabutnya kapan saja. Folder tersembunyi seperti .Statuses tidak dibaca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { launcher.launch(container.media.initialFolderUri(MonitoredApps.WHATSAPP)) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Tambah folder WhatsApp")
                    }
                    OutlinedButton(onClick = { launcher.launch(container.media.initialFolderUri(MonitoredApps.WHATSAPP_BUSINESS)) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Tambah folder WhatsApp Business")
                    }
                    OutlinedButton(onClick = { vm.scan() }, enabled = !job.scanning && !trees.isNullOrEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(if (job.scanning) (job.progress ?: "Memindai…") else "Pindai sekarang")
                    }
                    job.lastResult?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { SectionHeader("Folder yang diizinkan") }
            if (trees != null && trees.orEmpty().isEmpty()) {
                item {
                    Text("Belum ada folder. Galeri, pengelompokan, dan cadangan media baru tersedia setelah folder dipilih.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(trees.orEmpty(), key = { it.id }) { t ->
                VaultCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                buildString {
                                    append(if (t.sourcePackage != null) MonitoredApps.label(t.sourcePackage) else "Folder lain")
                                    append(" · ")
                                    append(t.lastScanAt?.let { "dipindai ${Format.relative(it)}, ${Format.number(t.lastScanFiles ?: 0)} file" } ?: "belum dipindai")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!t.permissionValid) {
                                Text("Izin sudah tidak berlaku — tambahkan ulang folder ini.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            } else if (t.lastError != null) {
                                Text(t.lastError, style = MaterialTheme.typography.bodySmall, color = LocalStatusColors.current.warning)
                            }
                        }
                        IconButton(onClick = { removing = t }) { Icon(Icons.Rounded.Delete, contentDescription = "Cabut akses folder") }
                    }
                }
            }
            item { SectionHeader("Pengirim media") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    SettingRow(
                        Icons.Rounded.Link,
                        "Cocokkan pengirim dari notifikasi",
                        "File WhatsApp tidak menyimpan nama pengirim. Bila aktif, file dikaitkan dengan notifikasi media HANYA jika keduanya satu-satunya pasangan dalam rentang waktu dekat; selain itu pengirim \"Tidak tersedia\"."
                    ) {
                        Switch(checked = settings.mediaSenderMatching, onCheckedChange = { vm.setMatching(it) })
                    }
                }
            }
        }
    }

    removing?.let { t ->
        ConfirmDialog(
            title = "Cabut akses folder?",
            message = "Indeks file dari \"${t.label}\" dihapus dari MessageVault dan izin foldernya dilepas. File aslinya di WhatsApp tidak disentuh.",
            confirmLabel = "Cabut",
            destructive = true,
            onConfirm = {
                vm.remove(t.id)
                removing = null
            },
            onDismiss = { removing = null }
        )
    }
}
