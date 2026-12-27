package com.messagevault.app.ui.screens.assistant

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.ConfirmDialog
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.screens.bd.MessageEvents
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PlateNumber
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class KnowledgeViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<KnowledgeStore.State> = container.knowledge.state
    val busy = MutableStateFlow(false)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        container.knowledge.prepare()
    }

    fun import(uri: Uri) {
        if (busy.value) return
        busy.value = true
        container.saveScope.launch {
            _events.emit(
                try {
                    val k = container.knowledge.import(uri)
                    // Pertanyaan yang belum dijawab dinilai lagi: nomor unitnya mungkin sekarang dikenali.
                    container.bd.reclassifyRecent(System.currentTimeMillis())
                    "Tersimpan. Asisten sekarang mengenal ${Format.number(k.units.size)} unit dan ${Format.number(k.people.size)} orang."
                } catch (e: Json.Invalid) {
                    e.message ?: "Berkas ini tidak dikenali."
                } catch (e: IOException) {
                    e.message ?: "Berkasnya tidak bisa dibaca."
                } catch (e: SecurityException) {
                    "Izin membaca berkasnya tidak tersedia. Pilih ulang berkasnya."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "Gagal memasukkan berkasnya: ${e.message ?: e.javaClass.simpleName}"
                }
            )
            busy.value = false
        }
    }

    fun remove() {
        container.saveScope.launch {
            container.knowledge.remove()
            _events.emit("Pengetahuannya dihapus dari HP ini.")
        }
    }
}

/** Pengetahuan Base Control: memasukkan berkasnya, melihat isinya, atau menghapusnya. */
@Composable
fun KnowledgeScreen(navigator: Navigator) {
    val vm = vaultViewModel { KnowledgeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val panel = LocalPanel.current
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf(false) }
    MessageEvents(vm.events, snackbar)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.import(uri) }
    val pick = {
        container.appLock.allowExternalTrip()
        picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
    }
    VaultScaffold(title = "Pengetahuan Base Control", subtitle = "Tersimpan terenkripsi di HP ini", onBack = navigator::back, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("pengetahuan"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            when (val s = state) {
                KnowledgeStore.State.Loading -> item { Text("Membuka pengetahuannya…", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(vertical = 20.dp)) }
                is KnowledgeStore.State.Ready -> {
                    item { Contents(s) }
                    item {
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            PanelButton(if (s.importedAt > 0) "Ganti berkas" else "Tambah berkas", pick, kind = ButtonKind.OUTLINE, enabled = !busy, modifier = Modifier.weight(1f).testTag("pilih_berkas"))
                            PanelButton("Hapus", { confirm = true }, kind = ButtonKind.OUTLINE, enabled = !busy, modifier = Modifier.weight(1f).testTag("hapus_pengetahuan"))
                        }
                    }
                }
                KnowledgeStore.State.Empty, KnowledgeStore.State.Unreadable -> item {
                    PanelCard {
                        Column(Modifier.padding(15.dp)) {
                            Text(if (s == KnowledgeStore.State.Empty) "Belum ada pengetahuan" else "Perlu dimasukkan lagi", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                            Text(
                                if (s == KnowledgeStore.State.Empty) "Masukkan berkas pengetahuan Base Control (.json). Asisten lalu mengenali unit, nama mekanik, dan lokasi, serta menyarankan komponennya."
                                else "Berkas yang tersimpan tidak bisa dibuka lagi, biasanya karena kunci enkripsinya berganti.",
                                style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.padding(top = 3.dp, bottom = 14.dp)
                            )
                            PanelButton(if (busy) "Membaca berkas…" else "Pilih berkas", pick, enabled = !busy, modifier = Modifier.testTag("pilih_berkas"))
                        }
                    }
                }
            }
            item { SectionHeader("Dipakai untuk apa") }
            item {
                PanelCard {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        for (t in listOf(
                            "Kode unit yang tidak ada di daftar diberi tanda, dengan unit yang paling mungkin.",
                            "Nama panggilan dicocokkan ke nama resmi di man power. Yang bukan mekanik diberi tanda.",
                            "Major Component, Sub Component, Reason, dan Code disarankan dengan ejaan ketentuan, dari kasus serupa di log.",
                            "Semuanya saran. Teks laporan yang disalin tidak berubah."
                        )) Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    }
                }
            }
            item {
                Text(
                    "Berkasnya berisi nama karyawan dan daftar unit. Isinya tidak dikirim ke mana pun dan tidak ikut cadangan arsip, kecuali Anda sendiri membagikan aplikasinya beserta pengetahuannya. Simpan berkas aslinya di tempat yang aman.",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 12.dp)
                )
            }
        }
    }
    if (confirm) ConfirmDialog(
        title = "Hapus pengetahuan?",
        message = "Asisten tidak lagi mengenali unit dan nama, dan saran komponennya hilang. Laporan Anda tidak berubah. Berkasnya bisa dimasukkan lagi kapan saja, dan yang dari Google Sheet diambil lagi selama HP ini tersambung ke website.",
        confirmLabel = "Hapus",
        destructive = true,
        onConfirm = {
            confirm = false
            vm.remove()
        },
        onDismiss = { confirm = false }
    )
}

@Composable
private fun Contents(s: KnowledgeStore.State.Ready) {
    val panel = LocalPanel.current
    val k: BdKnowledge = s.knowledge
    PanelCard(Modifier.testTag("isi_pengetahuan")) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 6.dp)) {
            val rows = listOf(
                k.units.size to "unit", k.people.size to "orang, ${Format.number(k.mechanics)} mekanik", k.places.size to "lokasi",
                k.majors.size to "Major Component, ${Format.number(k.subs.values.sumOf { it.size })} Sub Component", k.cases.size to "kasus dari log" + (k.until?.let { " sampai $it" } ?: "")
            ).filter { it.first > 0 }
            rows.forEachIndexed { i, (n, label) ->
                if (i > 0) HorizontalDivider(color = panel.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Format.number(n), style = PlateNumber, color = panel.ink, modifier = Modifier.width(74.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = panel.ink2, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    Text(
        listOfNotNull(
            if (s.importedAt > 0) "Berkasnya dimasukkan ${Format.dateTime(s.importedAt)}." else "Belum ada berkas pengetahuan, jadi saran komponennya belum lengkap.",
            s.sheet?.let { "Ditambah ${Format.number(it.rows)} baris Google Sheet, terakhir ${Format.clockDay(it.at)}." },
            if (s.components == null && k.hasRules) "Saran komponennya sedang disiapkan." else null
        ).joinToString(" "),
        style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, top = 8.dp)
    )
    Spacer(Modifier.height(2.dp))
}
