package com.messagevault.app.ui.screens.bd

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.messagevault.app.AppContainer
import com.messagevault.app.core.TextTools
import com.messagevault.app.core.bd.BdUnitBook
import com.messagevault.app.core.bd.BookEntry
import com.messagevault.app.core.bd.BookPage
import com.messagevault.app.ui.common.Format
import com.messagevault.app.ui.common.FilterPill
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.UnitPlate
import com.messagevault.app.ui.common.VaultScaffold
import com.messagevault.app.ui.common.vaultViewModel
import com.messagevault.app.ui.navigation.Navigator
import com.messagevault.app.ui.theme.LocalPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Satu unit; [problem] = kenapa HM terakhirnya perlu dicek. */
data class UnitRow(val page: BookPage, val problem: String?)

/** [types] = jenis unit dan jumlahnya, yang terbanyak dulu; [odd] = unit yang HM-nya perlu dicek. */
data class UnitBookState(val rows: List<UnitRow>, val types: List<Pair<String, Int>>, val total: Int, val odd: Int)

class UnitBookViewModel(container: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")

    /** Jenis unit yang dipilih; null = semua, [ODD] = yang HM-nya perlu dicek. */
    val type = MutableStateFlow<String?>(null)

    /** Null selama catatannya masih dibuka. */
    val state: StateFlow<UnitBookState?> = combine(container.unitBook.book, query, type) { book, query, type -> book?.let { stateOf(it, query, type) } }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { container.unitBook.current() }
    }

    private fun stateOf(book: BdUnitBook, query: String, type: String?): UnitBookState {
        val rows = book.units.map { p -> UnitRow(p, p.hm?.let { h -> h.value?.let { book.hmProblem(p.unit, it, h.at, h.messageId) } }) }
        val words = TextTools.normalizeKey(query).split(' ').filter { it.isNotBlank() }
        fun matches(r: UnitRow): Boolean {
            val body = TextTools.normalizeKey("${r.page.unit} ${r.page.unit.replace("-", "")} ${r.page.unit.replace('-', ' ')} ${r.page.place?.text.orEmpty()}")
            return words.all { it in body }
        }
        return UnitBookState(
            rows.filter { r -> (type == null || type == ODD && r.problem != null || typeOf(r.page) == type) && matches(r) }.sortedByDescending { it.page.at },
            rows.groupingBy { typeOf(it.page) }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }), rows.size, rows.count { it.problem != null }
        )
    }

    private fun typeOf(p: BookPage): String = p.unit.substringBeforeLast('-')

    companion object {
        const val ODD = "?"
    }
}

/** Posisi dan HM terakhir tiap unit menurut semua pesan grup, laporan atau bukan. Isinya tidak pernah masuk ke Cek laporan. */
@Composable
fun UnitBookScreen(navigator: Navigator) {
    val vm = vaultViewModel { UnitBookViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()
    val panel = LocalPanel.current
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    VaultScaffold(title = "Posisi dan HM unit", subtitle = "Dari semua pesan grup, laporan atau bukan", onBack = navigator::back) { padding ->
        val s = state ?: return@VaultScaffold
        LazyColumn(Modifier.padding(padding).testTag("daftar_unit"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)) {
            if (s.total == 0) {
                item(key = "kosong") {
                    Text(
                        "Belum ada. Begitu ada pesan di grup yang dibaca menyebut posisi atau HM unit, misalnya \"DT 901 di parkiran\" atau \"EX 950 HM 1574\", catatannya muncul di sini.",
                        style = MaterialTheme.typography.bodyLarge, color = panel.ink2, modifier = Modifier.padding(horizontal = 2.dp, vertical = 12.dp)
                    )
                }
                return@LazyColumn
            }
            item(key = "cari") {
                OutlinedTextField(
                    value = query, onValueChange = { vm.query.value = it }, singleLine = true, placeholder = { Text("Cari unit atau tempat") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian") } },
                    shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().testTag("cari_unit")
                )
            }
            item(key = "jenis") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 11.dp, bottom = 13.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("Semua", s.total, type == null, { vm.type.value = null })
                    if (s.odd > 0) FilterPill("HM perlu dicek", s.odd, type == UnitBookViewModel.ODD, { vm.type.value = UnitBookViewModel.ODD }, Modifier.testTag("hm_dicek"))
                    for ((t, n) in s.types) FilterPill(t, n, type == t, { vm.type.value = t })
                }
            }
            if (s.rows.isEmpty()) item(key = "tidak-ada") {
                Text("Tidak ada unit atau tempat yang cocok.", style = MaterialTheme.typography.bodyLarge, color = panel.ink2, modifier = Modifier.padding(horizontal = 2.dp, vertical = 12.dp))
            }
            items(s.rows, key = { it.page.unit }) { r ->
                UnitCard(r, opened == r.page.unit, { opened = if (opened == r.page.unit) null else r.page.unit }, { e -> navigator.conversation(e.groupId, e.messageId) }, Modifier.padding(bottom = 9.dp))
            }
        }
    }
}

@Composable
private fun UnitCard(row: UnitRow, open: Boolean, onToggle: () -> Unit, onMessage: (BookEntry) -> Unit, modifier: Modifier) {
    val panel = LocalPanel.current
    val (page, problem) = row
    PanelCard(modifier.testTag("unit_${page.unit}")) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Ringkas" else "Lihat riwayatnya", onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                UnitPlate(page.unit, fontSize = 17.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val place = page.place
                    if (place != null) {
                        Text(if (place.heading) "Menuju ${place.text}" else place.text, style = MaterialTheme.typography.titleSmall, color = panel.ink)
                        Text("${Format.clockDay(place.at)}, ${place.sender}", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    }
                    page.hm?.let { hm ->
                        Text(
                            "HM ${hm.text}" + if (hm.messageId == place?.messageId) "" else " · ${Format.clockDay(hm.at)}, ${hm.sender}",
                            style = if (place == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall, color = if (place == null) panel.ink else panel.ink2, modifier = Modifier.padding(top = if (place == null) 0.dp else 3.dp)
                        )
                    }
                    if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = panel.check.text)
                }
                Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = panel.ink3, modifier = Modifier.size(22.dp))
            }
            if (open) Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 9.dp)) {
                Trail("Posisi", page.places, onMessage)
                Trail("HM", page.hms, onMessage)
            }
        }
    }
}

/** Riwayatnya, yang terbaru dulu. Ketuk satu baris untuk membuka pesannya. */
@Composable
private fun Trail(title: String, entries: List<BookEntry>, onMessage: (BookEntry) -> Unit) {
    if (entries.isEmpty()) return
    val panel = LocalPanel.current
    HorizontalDivider(color = panel.line)
    Text(title, style = MaterialTheme.typography.labelLarge, color = panel.ink2, modifier = Modifier.padding(top = 9.dp, bottom = 2.dp))
    for (e in entries) Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Buka pesannya") { onMessage(e) }.padding(vertical = 8.dp)) {
        Text(Format.clockDay(e.at), style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.width(112.dp))
        Text((if (e.heading) "menuju " else "") + e.text + (e.typed?.let { " (ditulis $it)" } ?: "") + ", ${e.sender}", style = MaterialTheme.typography.bodyMedium, color = panel.ink, modifier = Modifier.weight(1f))
    }
}
