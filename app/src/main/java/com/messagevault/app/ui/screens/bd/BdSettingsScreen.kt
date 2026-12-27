package com.messagevault.app.ui.screens.bd

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.settings.BD_COPIED_RETENTION_OPTIONS
import com.messagevault.app.service.ReportAlerts
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.screens.reader.needsPostPermission
import com.messagevault.app.ui.theme.LocalPanel

/** Pengaturan laporan: kabar laporan baru, pengingat, istilah lapangan, aturan per pengirim, dan lama penyimpanan. Grupnya diatur di Pembaca. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BdSettingsScreen(navigator: Navigator) {
    val vm = vaultViewModel { BdSettingsViewModel(it) }
    val rules by vm.rules.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val panel = LocalPanel.current
    MessageEvents(vm.events, snackbar)
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> vm.setReminders(true, permissionGranted = granted) }
    val alertPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> vm.setAlerts(true, permissionGranted = granted) }
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val s = settings ?: return

    VaultScaffold(title = "Pengaturan laporan", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("pengaturan_laporan"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item {
                PanelCard(Modifier.padding(bottom = 10.dp)) {
                    Column(Modifier.padding(start = 15.dp, end = 15.dp, top = 15.dp, bottom = 5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Kabari tiap laporan baru", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                                Text(
                                    if (s.appLockEnabled) "Begitu laporannya masuk. Karena kunci aplikasi menyala, yang ditulis hanya jumlahnya."
                                    else "Begitu laporannya masuk, lengkap dengan tombol Salin. Chat grup yang bukan laporan tidak dikabarkan.",
                                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = s.bdAlertsEnabled,
                                onCheckedChange = { on -> if (on && needsPostPermission(context)) alertPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setAlerts(on) },
                                modifier = Modifier.testTag("kabar_laporan")
                            )
                        }
                        PanelButton(
                            "Atur bunyi dan getar",
                            {
                                container.appLock.allowExternalTrip()
                                context.startActivity(ReportAlerts.soundSettings(context))
                            },
                            kind = ButtonKind.QUIET, compact = true, enabled = s.bdAlertsEnabled
                        )
                    }
                }
            }
            item {
                PanelCard {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Pengingat 06.30 dan 18.30", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                            Text("Sebelum ganti shift: jumlah laporan yang belum disalin dan unit yang belum RFU, tanpa isi pesannya.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(checked = s.bdRemindersEnabled, onCheckedChange = { on ->
                            if (on && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.setReminders(on)
                        })
                    }
                }
            }
            item {
                Spacer(Modifier.height(10.dp))
                PanelCard(onClick = { navigator.open(Routes.READER) }) {
                    Column(Modifier.padding(15.dp)) {
                        Text("Grup yang dibaca", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                        Text(if (s.bdAllGroups) "Semua grup, termasuk yang baru" else "Pilih grupnya di halaman Pembaca", style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    }
                }
            }

            item { SectionHeader("Istilah di lapangan") }
            item {
                var words by rememberSaveable(s.bdExtraProblemWords) { mutableStateOf(s.bdExtraProblemWords) }
                var prefixes by rememberSaveable(s.bdExtraUnitPrefixes) { mutableStateOf(s.bdExtraUnitPrefixes) }
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        Text(
                            "Asisten sudah mengenali istilah bengkel yang umum, kode unit ADT, EX, EXHJP, DZ, D, DT, RB, LP, MH, ST, WT, FT, LV, MG, VB, CP, CT, GS, TL, " +
                                "dan ejaan lain seperti exa, exca, dump truck, atau dozer. Tambahkan bila ada yang lain, dipisah koma. Untuk ejaan lain, tulis artinya: exka=EX.",
                            style = MaterialTheme.typography.bodyMedium, color = panel.ink2
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(value = words, onValueChange = { words = it }, label = { Text("Kata masalah") }, placeholder = { Text("ngadat, getar") }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = prefixes, onValueChange = { prefixes = it }, label = { Text("Awalan dan ejaan kode unit") }, placeholder = { Text("hjp, bs, exka=EX") }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        val changed = words != s.bdExtraProblemWords || prefixes != s.bdExtraUnitPrefixes
                        PanelButton("Simpan", { vm.saveWords(words, prefixes) }, enabled = changed, compact = true)
                    }
                }
            }

            item { SectionHeader("Aturan per pengirim") }
            item {
                PanelCard {
                    Column(Modifier.padding(horizontal = 15.dp, vertical = 6.dp)) {
                        if (rules.isEmpty()) Text(
                            "Belum ada. Setelah tiga koreksi serupa dari pengirim yang sama, aplikasi menawarkan aturannya di Cek laporan. Aturan tidak pernah dibuat diam-diam.",
                            style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(vertical = 9.dp)
                        )
                        rules.forEachIndexed { i, rule ->
                            if (i > 0) HorizontalDivider(color = panel.line)
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text((if (rule.action == BdItem.USER_BUKAN) "Abaikan" else "Selalu laporan") + ": “${rule.shape}” dari ${rule.sender}", style = MaterialTheme.typography.bodyLarge, color = panel.ink)
                                    Text((if (rule.state == "ACTIVE") "Berlaku" else "Ditawarkan, belum berlaku") + ", dari ${rule.corrections} koreksi", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                                }
                                if (rule.state != "ACTIVE") PanelButton("Pakai", { vm.acceptRule(rule) }, kind = ButtonKind.QUIET, compact = true)
                                IconButton(onClick = { vm.deleteRule(rule) }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus aturan", tint = panel.ink3, modifier = Modifier.size(21.dp)) }
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Lama penyimpanan") }
            item {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        Text("Laporan yang sudah disalin disimpan selama", style = MaterialTheme.typography.bodyLarge, color = panel.ink)
                        FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BD_COPIED_RETENTION_OPTIONS.forEach { days -> FilterPill("$days hari", null, s.bdCopiedRetentionDays == days, { vm.setCopiedRetention(days) }) }
                        }
                        Text(
                            "Yang belum disalin disimpan 30 hari, pesan yang disaring 3 hari. Semuanya terenkripsi di HP ini. Arsip pesan aslinya tidak terpengaruh.",
                            style = MaterialTheme.typography.bodySmall, color = panel.ink2
                        )
                    }
                }
            }
        }
    }
}
