package com.messagevault.app.ui.screens.bd

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdSheet
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.core.bd.BkAdvice
import com.messagevault.app.core.bd.BkConfidence
import com.messagevault.app.core.bd.BkName
import com.messagevault.app.core.bd.BkPart
import com.messagevault.app.core.bd.BkUnitCheck
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.ui.common.ButtonKind
import com.messagevault.app.ui.common.PanelButton
import com.messagevault.app.ui.common.PanelCard
import com.messagevault.app.ui.common.StatusChip
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.StatusTone

/** Yang diketahui dari pengetahuan Base Control tentang satu lembar laporan. */
data class SheetKnowledge(
    val unit: BkUnitCheck?,
    /** Nama lokasi yang biasa ditulis di Base Control, bila berbeda dari tulisan di laporan. */
    val place: String?,
    val names: List<BkName>,
    /** Nama mekanik yang sudah pasti, siap untuk kolom MAN POWER (hanya mekanik). */
    val manPower: String,
    val advice: BkAdvice?,
    /** Problem yang dipakai untuk mencari komponennya; dari laporan BD unitnya bila laporan ini hanya berisi tindakan. */
    val problem: String?,
    /** Model sarannya masih dilatih. */
    val preparing: Boolean
) {
    companion object {
        fun of(ready: KnowledgeStore.State.Ready, item: BdItem, sheet: BdSheet, story: String?): SheetKnowledge {
            val k = ready.knowledge
            val names = ready.names(sheet)
            val problem = sheet.value(BdPart.PROBLEM) ?: story
            val hm = sheet.value(BdPart.HM)?.takeWhile { it.isDigit() || it == '.' }?.substringBefore(',')?.filter { it.isDigit() }?.toIntOrNull()
            val place = sheet.value(BdPart.LOKASI)
            return SheetKnowledge(
                unit = sheet.unit?.code?.let { k.checkUnit(it, hm, place) }?.takeIf { k.units.isNotEmpty() },
                place = place?.let { k.place(it)?.name }?.takeIf { !it.equals(place, ignoreCase = false) },
                names = names,
                manPower = names.filter { it.sure }.mapNotNull { it.person }.joinToString(", ") { k.sheetName(it) },
                advice = if (item.effective == BdVerdict.OBROLAN) null else ready.components?.let { KnowledgeStore.advise(it, sheet, problem) },
                problem = problem,
                preparing = ready.components == null && k.hasRules
            )
        }
    }
}

private fun BkAdvice.value(part: BkPart): String = when (part) {
    BkPart.MAJOR -> major
    BkPart.SUB -> sub
    BkPart.REASON -> reason
    BkPart.CODE -> code?.let { "${it.code} · ${it.label}" } ?: "belum ada"
}

private fun PanelColors.toneOf(c: BkConfidence): StatusTone = when (c) {
    BkConfidence.TINGGI -> rfu
    BkConfidence.SEDANG -> continued
    BkConfidence.RENDAH -> bd
}

/** Teks saran untuk ditempel di catatan atau dikirim; susunannya mengikuti isian Base Control. */
fun BkAdvice.asText(problem: String?, action: String?, manPower: String): String = listOfNotNull(
    problem?.let { "PROBLEM: $it" }, "MAJOR COMPONENT: $major", "SUB COMPONENT: $sub", "REASON: $reason", action?.let { "ACTION: $it" },
    code?.let { "CODE: ${it.code} (${it.label})" }, manPower.takeIf { it.isNotEmpty() }?.let { "MAN POWER: $it" },
    "KEYAKINAN: ${confidence.label.uppercase()}", "STATUS: ${if (ready) "SIAP INPUT" else "PERLU KONFIRMASI"}"
).joinToString("\n")

/** "Saran untuk Base Control": komponen, reason, dan code dengan ejaan ketentuan. Tiap baris bisa diganti; pilihan itu dipelajari. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdviceCard(known: SheetKnowledge, onChoose: (BkPart) -> Unit, onCopy: () -> Unit, onSwap: (String) -> Unit) {
    val panel = LocalPanel.current
    val advice = known.advice
    PanelCard(Modifier.testTag("saran_bc")) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 13.dp)) {
            if (advice == null) {
                Text(
                    if (known.preparing) "Menyiapkan saran dari log…" else "Belum ada saran untuk laporan ini.",
                    style = MaterialTheme.typography.bodyMedium, color = panel.ink2
                )
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (advice.ready) "Siap input" else "Perlu konfirmasi", style = MaterialTheme.typography.titleMedium, color = panel.ink, modifier = Modifier.weight(1f))
                StatusChip(panel.toneOf(advice.confidence), "Yakin ${advice.confidence.label.lowercase()}")
            }
            Spacer(Modifier.height(6.dp))
            BkPart.entries.forEachIndexed { i, part ->
                if (i > 0) HorizontalDivider(color = panel.line)
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Ganti ${part.label}") { onChoose(part) }.testTag("saran_${part.name}").padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(part.label, style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.width(126.dp))
                    Column(Modifier.weight(1f)) {
                        Text(advice.value(part), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = panel.ink)
                        if (part in advice.yours) Text("pilihan Anda", style = MaterialTheme.typography.bodySmall, color = panel.ink3)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = panel.ink3, modifier = Modifier.size(20.dp))
                }
            }
            if (known.manPower.isNotEmpty()) {
                HorizontalDivider(color = panel.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text("Man Power", style = MaterialTheme.typography.bodyMedium, color = panel.ink2, modifier = Modifier.width(126.dp))
                    Text(known.manPower, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = panel.ink, modifier = Modifier.weight(1f))
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 3.dp).dashedTop(panel.line).padding(top = 10.dp)) {
                for (w in advice.why) Text(w, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                advice.examples.firstOrNull()?.let { e ->
                    Text(
                        "Contoh di log: \"${e.problem}\"", style = MaterialTheme.typography.bodySmall, color = panel.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                if (advice.options.isNotEmpty() && BkPart.MAJOR !in advice.yours) {
                    Text("Kemungkinan lain, ketuk untuk memakainya:", style = MaterialTheme.typography.bodySmall, color = panel.ink2, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        for (o in advice.options) Chip("${o.major} ${o.percent}%", "lain_${o.major}") { onSwap(o.major) }
                    }
                }
                PanelButton("Salin saran", onCopy, kind = ButtonKind.OUTLINE, compact = true, modifier = Modifier.padding(top = 12.dp).testTag("salin_saran"))
            }
        }
    }
    Text(
        "Saran, bukan isian: teks laporan yang disalin tidak berubah. Pilihan Anda dipelajari untuk laporan serupa.",
        style = MaterialTheme.typography.bodySmall, color = panel.ink3, modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp)
    )
}

@Composable
private fun Chip(label: String, tag: String, onClick: () -> Unit) {
    val panel = LocalPanel.current
    Text(
        label, style = MaterialTheme.typography.labelLarge, color = panel.ink,
        modifier = Modifier.clip(MaterialTheme.shapes.small).background(panel.groove).clickable(onClick = onClick).testTag(tag).padding(horizontal = 11.dp, vertical = 9.dp)
    )
}

/** Nama resmi di bawah isian Mekanik: yang pasti, yang perlu dipilih, dan yang bukan mekanik. */
@Composable
fun NameLines(names: List<BkName>, onPick: (BkName) -> Unit) {
    val panel = LocalPanel.current
    Column(Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for (n in names) {
            val (text, color) = when (n.state) {
                BkName.State.PASTI -> "${n.person?.name}, ${n.person?.place}" to panel.rfu.text
                BkName.State.EJAAN -> "${n.person?.name}, ${n.person?.place} (ditulis ${n.typed})" to panel.rfu.text
                BkName.State.PILIH -> "${n.typed}: ${if (n.options.size > 1) "pilih dari ${n.options.size} orang" else "mungkin ${n.options.firstOrNull()?.name}"}" to panel.check.text
                BkName.State.BUKAN_MEKANIK -> "${n.typed}: ${n.person?.job}, bukan mekanik" to panel.bd.text
                BkName.State.TIDAK_ADA -> "${n.typed}: tidak ada di daftar man power" to panel.bd.text
            }
            Text(
                text, style = MaterialTheme.typography.bodySmall, color = color,
                modifier = Modifier.then(if (n.options.isNotEmpty() || n.state == BkName.State.PILIH) Modifier.clickable { onPick(n) } else Modifier).testTag("nama_${n.typed}").padding(vertical = 2.dp)
            )
        }
    }
}

/** Satu pilihan di [PickSheet]. */
data class Pick(val value: String, val label: String = value, val note: String? = null)

/** Memilih satu nilai resmi dari daftar; daftar yang panjang bisa dicari. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickSheet(title: String, picks: List<Pick>, current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val panel = LocalPanel.current
    var query by remember { mutableStateOf("") }
    val shown = remember(query, picks) { if (query.isBlank()) picks else picks.filter { p -> p.label.contains(query.trim(), ignoreCase = true) || p.note?.contains(query.trim(), ignoreCase = true) == true } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel.card) {
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = panel.ink)
            if (picks.size > 12) OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Cari") }, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("cari_pilihan")
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 460.dp).testTag("daftar_pilihan")) {
                items(shown, key = { it.value }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(p.value) }.testTag("pilih_${p.value}").padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (p.value == current) FontWeight.SemiBold else FontWeight.Normal), color = panel.ink)
                            if (p.note != null) Text(p.note, style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                        }
                        if (p.value == current) Text("sekarang", style = MaterialTheme.typography.bodySmall, color = panel.ink2)
                    }
                    HorizontalDivider(color = panel.line)
                }
                if (shown.isEmpty()) item { Box(Modifier.padding(vertical = 20.dp)) { Text("Tidak ada yang cocok.", style = MaterialTheme.typography.bodyMedium, color = panel.ink2) } }
            }
        }
    }
}
