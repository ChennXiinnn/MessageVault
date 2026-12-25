package com.messagevault.app.ui.screens.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.otak.OtakClient
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.Lamp
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.SectionHeader
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.theme.LocalPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OtakViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<OtakClient.State?> = container.otak.state
    val enabled: StateFlow<Boolean?> = container.settings.settings.map { it.otakEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val pace: Pair<Int, Int>? get() = container.otak.pace

    init {
        viewModelScope.launch { container.otak.check() }
    }

    fun enable(on: Boolean) {
        container.saveScope.launch {
            container.settings.setOtakEnabled(on)
            if (on) container.otak.warm() else container.otak.rest()
        }
    }

    fun retry() {
        container.saveScope.launch { container.otak.retry() }
    }
}

/** Token per detik; di bawah ini jawabannya terasa lama. */
private const val SLOW = 4

/** Satu kalimat keadaan model bahasa bawaan. */
internal fun OtakClient.State?.note(enabled: Boolean?): String = when (this) {
    null -> "Memeriksa…"
    OtakClient.State.Absent -> "Versi ini tidak membawanya"
    is OtakClient.State.Unfit -> why
    is OtakClient.State.Broken -> why
    else -> if (enabled == false) "Dimatikan" else when (this) {
        OtakClient.State.Waking -> "Sedang dimuat…"
        is OtakClient.State.Ready -> "Siap dipakai"
        else -> "Terpasang, dimuat saat halaman Asisten dibuka"
    }
}

/** Otak bawaan: model bahasa yang ditanam di aplikasi. Keadaannya, kecepatannya di HP ini, dan saklarnya. */
@Composable
fun OtakScreen(navigator: Navigator) {
    val vm = vaultViewModel { OtakViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val enabled by vm.enabled.collectAsStateWithLifecycle()
    val panel = LocalPanel.current
    VaultScaffold(title = "Otak bawaan", subtitle = "Ditanam di aplikasi, berjalan tanpa internet", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("otak"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp)) {
            item(key = "keadaan") {
                PanelCard {
                    Column(Modifier.padding(15.dp)) {
                        val usable = state !is OtakClient.State.Absent && state !is OtakClient.State.Unfit
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Lamp(if (state is OtakClient.State.Ready) panel.rfu.lamp else if (state is OtakClient.State.Broken) panel.bd.lamp else panel.ink3, on = state is OtakClient.State.Ready)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Menjawab obrolan bebas", style = MaterialTheme.typography.titleMedium, color = panel.ink)
                                Text(state.note(enabled), style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.testTag("keadaan_otak"))
                            }
                            Switch(checked = enabled == true && usable, enabled = enabled != null && usable, onCheckedChange = vm::enable, modifier = Modifier.testTag("saklar_otak"))
                        }
                        vm.pace?.takeIf { usable }?.let { (read, write) ->
                            Text(
                                "Di HP ini: menulis sekitar ${write * 6 / 10} kata per detik" + (if (read > 0) ", membaca ${read * 6 / 10} kata per detik." else ".") +
                                    (if (write < SLOW) " HP ini cukup lambat menjalankannya; matikan bila mengganggu." else ""),
                                style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(top = 9.dp)
                            )
                        }
                        if (state is OtakClient.State.Broken) {
                            Spacer(Modifier.height(12.dp))
                            PanelButton("Coba lagi", vm::retry, compact = true, modifier = Modifier.testTag("otak_coba_lagi"))
                        }
                    }
                }
            }
            item(key = "untuk-judul") { SectionHeader("Yang dikerjakannya") }
            item(key = "untuk") {
                PanelCard {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        for (t in listOf(
                            "Mengobrol, menjawab pertanyaan umum, dan menjelaskan hal bengkel atau tambang.",
                            "Menulis: pesan WhatsApp, merapikan kalimat, ucapan, terjemahan. Tinggal disalin.",
                            "Angka, jam, dan keadaan unit tetap dihitung dari laporan, bukan ditulis model ini. Kalimat yang menyebut unit atau jam yang tidak ada di laporan dibuang.",
                            "Tetap bisa keliru untuk pengetahuan umum, dan tidak tahu berita, cuaca, atau harga terbaru."
                        )) Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    }
                }
            }
            item(key = "aman-judul") { SectionHeader("Keamanan") }
            item(key = "aman") {
                PanelCard {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        for (t in listOf(
                            "Modelnya sudah ada di dalam berkas aplikasi. Tidak ada yang diunduh, dan obrolan Anda tidak dikirim ke mana pun.",
                            "Berjalan di proses terkurung yang tidak punya izin internet dan tidak bisa membaca arsip pesan. Yang dilihatnya hanya pertanyaan Anda dan ringkasan laporan yang diperlukan.",
                            "Memakai memori sekitar 1 sampai 2 GB selama halaman Asisten dipakai, lalu dilepas lagi."
                        )) Text(t, style = MaterialTheme.typography.bodyMedium, color = panel.ink2)
                    }
                }
            }
            item(key = "lisensi") {
                Text(
                    "Model: Gemma 4 E2B dari Google (lisensi Apache 2.0), kosakatanya dikurangi supaya muat di satu berkas aplikasi. Mesin: llama.cpp (lisensi MIT).",
                    style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 12.dp, bottom = 9.dp)
                )
                PanelButton("Teks lisensinya", { navigator.open(Routes.OTAK_LICENSE) }, kind = ButtonKind.QUIET, compact = true)
            }
        }
    }
}

/** Teks lisensi model dan mesinnya, yang harus ikut dibagikan bersama aplikasinya. */
@Composable
fun OtakLicenseScreen(navigator: Navigator) {
    val context = LocalContext.current
    val panel = LocalPanel.current
    val parts by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) { context.assets.open("lisensi/otak.txt").bufferedReader().use { it.readText() }.split("\n\n") }
    }
    VaultScaffold(title = "Lisensi otak bawaan", onBack = navigator::back) { padding ->
        LazyColumn(Modifier.padding(padding).testTag("otak_lisensi"), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(parts) { Text(it, style = MaterialTheme.typography.bodySmall, color = panel.ink2) }
        }
    }
}
