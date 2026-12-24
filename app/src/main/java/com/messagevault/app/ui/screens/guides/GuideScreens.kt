package com.messagevault.app.ui.screens.guides

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.service.ListenerControl
import com.messagevault.app.ui.common.EmptyState
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.SettingRow
import com.messagevault.app.ui.common.VaultCard
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalStatusColors

private fun iconFor(id: String): ImageVector = when (id) {
    "archived_chats" -> Icons.Rounded.Archive
    "locked_chats" -> Icons.Rounded.Lock
    "secret_code" -> Icons.Rounded.Key
    "chat_auth" -> Icons.Rounded.Fingerprint
    "export_chat" -> Icons.Rounded.IosShare
    else -> Icons.Rounded.MenuBook
}

@Composable
fun PrivateChatAssistantScreen(navigator: Navigator) {
    val context = LocalContext.current
    VaultScaffold(title = "Asisten Chat Privat", subtitle = "Chat diarsipkan, terkunci, & tersembunyi", onBack = navigator::back) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item {
                VaultCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(10.dp))
                        Text("Hanya fitur resmi WhatsApp", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Asisten ini membantu Anda menemukan dan mengelola chat yang diarsipkan, dikunci, atau disembunyikan memakai " +
                            "fitur resmi WhatsApp. MessageVault tidak membuka, membaca, atau membobol chat yang dilindungi PIN/biometrik, " +
                            "tidak memakai eksploitasi, dan tidak mengambil token atau kunci enkripsi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            item { SectionHeader("Panduan") }
            item {
                VaultCard(contentPadding = PaddingValues(6.dp)) {
                    Guides.privateChatGuides.forEach { g ->
                        SettingRow(iconFor(g.id), g.title, g.summary, onClick = { navigator.open(Routes.guide(g.id)) })
                    }
                }
            }
            item { SectionHeader("Aksi") }
            item {
                Button(
                    onClick = {
                        val opened = ListenerControl.openApp(context, MonitoredApps.WHATSAPP) ||
                            ListenerControl.openApp(context, MonitoredApps.WHATSAPP_BUSINESS)
                        if (!opened) Toast.makeText(context, "WhatsApp tidak ditemukan di HP ini", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Buka WhatsApp") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { navigator.open(Routes.IMPORT) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Impor hasil Export Chat")
                }
            }
        }
    }
}

@Composable
fun GuideScreen(guideId: String, navigator: Navigator) {
    val guide = Guides.byId(guideId)
    val context = LocalContext.current
    val status = LocalStatusColors.current
    VaultScaffold(title = guide?.title ?: "Panduan", subtitle = guide?.summary, onBack = navigator::back) { padding ->
        if (guide == null) {
            EmptyState(Icons.Rounded.MenuBook, "Panduan tidak ditemukan", "Kembali dan pilih panduan lain.", Modifier.padding(padding))
            return@VaultScaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Text(guide.intro, style = MaterialTheme.typography.bodyLarge) }
            if (guide.warnings.isNotEmpty()) {
                items(guide.warnings) { w ->
                    VaultCard(containerColor = status.warningContainer) {
                        Row {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = status.onWarningContainer)
                            Spacer(Modifier.width(10.dp))
                            Text(w, color = status.onWarningContainer, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item { SectionHeader("Langkah") }
            item {
                VaultCard {
                    guide.steps.forEachIndexed { index, step ->
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(26.dp)
                            )
                            Text(step, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (guide.notes.isNotEmpty()) {
                item { SectionHeader("Catatan") }
                items(guide.notes) { note ->
                    Row {
                        Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(18.dp))
                        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (guide.actions.isNotEmpty()) {
                item { Spacer(Modifier.height(4.dp)) }
                items(guide.actions) { action ->
                    OutlinedButton(
                        onClick = {
                            when (action.kind) {
                                GuideActionKind.OPEN_WHATSAPP -> {
                                    val ok = ListenerControl.openApp(context, MonitoredApps.WHATSAPP) ||
                                        ListenerControl.openApp(context, MonitoredApps.WHATSAPP_BUSINESS)
                                    if (!ok) Toast.makeText(context, "WhatsApp tidak ditemukan", Toast.LENGTH_SHORT).show()
                                }
                                GuideActionKind.OPEN_WHATSAPP_BUSINESS -> {
                                    if (!ListenerControl.openApp(context, MonitoredApps.WHATSAPP_BUSINESS)) {
                                        Toast.makeText(context, "WhatsApp Business tidak ditemukan", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                GuideActionKind.OPEN_IMPORT -> navigator.open(Routes.IMPORT)
                                GuideActionKind.OPEN_NOTIFICATION_SETTINGS -> ListenerControl.openPermissionSettings(context)
                                GuideActionKind.OPEN_APP_DETAILS -> ListenerControl.openAppDetails(context)
                                GuideActionKind.OPEN_BATTERY -> ListenerControl.openBatterySettings(context)
                                GuideActionKind.OPEN_MV_BACKUP -> navigator.open(Routes.BACKUP)
                                GuideActionKind.OPEN_DIAGNOSTICS -> navigator.open(Routes.DIAGNOSTICS)
                                GuideActionKind.OPEN_WHATSAPP_NOTIFICATIONS -> ListenerControl.openAppNotificationSettings(
                                    context, if (ListenerControl.isAppInstalled(context, MonitoredApps.WHATSAPP)) MonitoredApps.WHATSAPP else MonitoredApps.WHATSAPP_BUSINESS
                                )
                                GuideActionKind.OPEN_INTAKE -> navigator.open(Routes.INTAKE)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(action.label) }
                }
            }
        }
    }
}
