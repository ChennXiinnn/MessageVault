package com.messagevault.app.ui.screens.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PinDrop
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.data.db.ArchiveStats
import com.messagevault.app.data.repo.StatusSummary
import com.messagevault.app.data.send.SendState
import com.messagevault.app.data.sheet.SheetState
import com.messagevault.app.service.ReaderState
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.assistant.note
import com.messagevault.app.ui.screens.send.summary
import com.messagevault.app.ui.screens.sheet.summary
import com.messagevault.app.ui.theme.LocalPanel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MoreState(
    val stats: ArchiveStats = ArchiveStats.EMPTY, val status: StatusSummary = StatusSummary(0, 0), val media: Int = 0, val reader: ReaderState? = null, val send: SendState = SendState(), val sheet: SheetState = SheetState(), val brain: String? = null, val lock: Boolean = false,
    val loaded: Boolean = false
)

class MoreViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<MoreState> = combine(
        container.archive.observeStats(), container.status.observeSummary(), container.media.observeFileCount(), combine(container.reader.state, container.sender.state, container.sheet.state, ::Triple),
        combine(container.settings.settings.map { it.appLockEnabled to it.otakEnabled }, container.otak.state, container.shelf.items) { (lock, on), state, items -> lock to (items?.firstOrNull { it.used }?.let { "${it.model.title}. " }.orEmpty() + state.note(on)) }
    ) { stats, status, media, (reader, send, sheet), (lock, brain) -> MoreState(stats, status, media, reader, send, sheet, brain, lock, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoreState())

    init {
        viewModelScope.launch { container.otak.check() }
    }

    fun lockNow() = container.appLock.lockNow()
}

/** Lainnya: semua fitur di luar laporan, dikelompokkan menurut gunanya. */
@Composable
fun MoreScreen(navigator: Navigator) {
    val vm = vaultViewModel { MoreViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    VaultScaffold(
        title = "Lainnya",
        topLevel = true,
        actions = { if (s.lock) IconButton(onClick = vm::lockNow) { Icon(Icons.Outlined.Lock, contentDescription = "Kunci sekarang") } }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("lainnya"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
            item {
                Group {
                    Entry(Icons.Outlined.ChatBubbleOutline, "Pesan", s.stats.totalMessages.let { n -> if (n > 0) "${Format.number(n)} pesan WhatsApp tersimpan" else "Pesan WhatsApp yang tersimpan" }, "buka_pesan") { navigator.open(Routes.MESSAGES) }
                    // Sesudah tersambung ke website yang menghitung keadaan unit, isinya sudah ada di menu Cek laporan.
                    if (s.sheet.check?.units == null) {
                        Line()
                        Entry(Icons.AutoMirrored.Outlined.FactCheck, "Pantauan", s.sheet.summary(), "buka_sheet") { navigator.open(Routes.SHEET) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            item {
                Group {
                    Entry(Icons.Outlined.Sensors, "Pembaca", s.reader?.report?.let { if (it.ok) it.message else it.title }) { navigator.open(Routes.READER) }
                    Line()
                    Entry(Icons.Outlined.CloudUpload, "Kirim ke Base Control", s.send.summary(), "buka_kirim") { navigator.open(Routes.SEND) }
                    Line()
                    Entry(Icons.Outlined.PinDrop, "Posisi dan HM unit", "Dari semua pesan grup, laporan atau bukan", "buka_unit") { navigator.open(Routes.UNITS) }
                    Line()
                    Entry(Icons.Outlined.Tune, "Pengaturan laporan", "Pengingat, istilah lapangan, aturan") { navigator.open(Routes.BD_SETTINGS) }
                    Line()
                    Entry(Icons.Outlined.Psychology, "Otak asisten", s.brain, "buka_otak") { navigator.open(Routes.OTAK) }
                    Line()
                    Entry(Icons.Outlined.IosShare, "Bagikan aplikasi", "Aplikasi, pelajaran, dan otaknya", "buka_bagikan") { navigator.open(Routes.SHARE_APP) }
                    Line()
                    Entry(Icons.Outlined.Settings, "Pengaturan", "Kunci aplikasi, tampilan, penyimpanan", "open_settings") { navigator.open(Routes.SETTINGS) }
                }
            }
            item { SectionHeader("Arsip WhatsApp") }
            item {
                val st = s.stats
                Group {
                    Entry(Icons.Outlined.Inventory2, "Ringkasan arsip", "${Format.number(st.totalMessages)} pesan dari ${Format.number(st.totalSenders)} pengirim") { navigator.open(Routes.ARCHIVE_SUMMARY) }
                    Line()
                    Entry(Icons.Outlined.RestoreFromTrash, "Pesan ditarik dan dihapus", if (st.deletedAfterArchive > 0) "${Format.number(st.deletedAfterArchive)} pesan tetap tersimpan di sini" else "Belum ada yang ditarik") { navigator.open(Routes.RECOVERY) }
                    Line()
                    Entry(Icons.Outlined.Visibility, "Penonton Status", if (s.status.posts > 0) "${Format.number(s.status.posts)} Status, ${Format.number(s.status.uniqueViewers)} penonton" else "Siapa saja yang melihat Status Anda", "buka_status") { navigator.open(Routes.STATUS) }
                    Line()
                    Entry(Icons.Outlined.PhotoLibrary, "Media", if (s.media > 0) "${Format.number(s.media)} file terindeks" else "Foto, video, dan dokumen WhatsApp", "buka_media") { navigator.open(Routes.MEDIA) }
                    Line()
                    Entry(Icons.Outlined.Backup, "Cadangan arsip", "Simpan atau pulihkan arsip terenkripsi") { navigator.open(Routes.BACKUP) }
                    Line()
                    Entry(Icons.Outlined.FileOpen, "Impor seluruh chat", "Dari file Ekspor chat WhatsApp") { navigator.open(Routes.IMPORT) }
                    Line()
                    Entry(Icons.Outlined.EditNote, "Arsip manual", "Tambahkan pesan sendiri") { navigator.open(Routes.MANUAL) }
                }
            }
            item { SectionHeader("Bantuan") }
            item {
                Group {
                    Entry(Icons.Outlined.PrivacyTip, "Chat diarsipkan dan terkunci", "Petunjuk fitur resmi WhatsApp") { navigator.open(Routes.PRIVATE_ASSISTANT) }
                    Line()
                    Entry(Icons.Outlined.VerifiedUser, "Izin aplikasi", "Semua izin dan cara mencabutnya") { navigator.open(Routes.PERMISSIONS) }
                    Line()
                    Entry(Icons.Outlined.History, "Riwayat aktivitas", "Catatan Status, media, dan cadangan") { navigator.open(Routes.ACTIVITY) }
                    Line()
                    Entry(Icons.Outlined.MonitorHeart, "Diagnostik", "Uji lengkap dan angka teknis") { navigator.open(Routes.DIAGNOSTICS) }
                    Line()
                    Entry(Icons.Outlined.Info, "Tentang aplikasi", "Versi, privasi, dan batasannya") { navigator.open(Routes.ABOUT) }
                }
            }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) = PanelCard { Column(Modifier.padding(vertical = 4.dp)) { content() } }

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(start = 56.dp), color = LocalPanel.current.line)

@Composable
private fun Entry(icon: ImageVector, title: String, detail: String?, tag: String? = null, onClick: () -> Unit) {
    val panel = LocalPanel.current
    Row(
        Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier).clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = panel.ink2, modifier = Modifier.size(25.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = panel.ink)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3)
    }
}
