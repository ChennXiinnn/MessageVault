package com.messagevault.app.ui.common

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.ui.theme.BarlowPlate
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.PanelColors
import com.messagevault.app.ui.theme.StatusTone

fun PanelColors.tone(category: BdCategory): StatusTone = when (category) {
    BdCategory.BD -> bd
    BdCategory.CONTINUE -> continued
    BdCategory.RFU -> rfu
    BdCategory.SERVICE -> service
    BdCategory.GREASING -> greasing
    BdCategory.RUNNING -> running
}

fun PanelColors.tone(job: BdJob, status: BdStatus): StatusTone = tone(BdCategory.of(job, status))

/** Pelat kode unit, seperti nomor lambung: huruf rapat, dua baut di tepinya. */
@Composable
fun UnitPlate(code: String, modifier: Modifier = Modifier, fontSize: TextUnit = 19.sp) {
    val panel = LocalPanel.current
    val scale = fontSize.value / 19f
    Row(
        modifier = modifier
            .clip(RoundedCornerShape((5 * scale).dp))
            .background(panel.plate)
            .padding(horizontal = (6 * scale).dp, vertical = (4.5f * scale).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((5 * scale).dp)
    ) {
        val bolt = Modifier.size((3 * scale).dp).clip(CircleShape).background(panel.onPlate.copy(alpha = 0.38f))
        Box(bolt)
        Text(code, color = panel.onPlate, fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = fontSize, lineHeight = fontSize * 1.08f, letterSpacing = 0.4.sp, maxLines = 1)
        Box(bolt)
    }
}

/** Lampu indikator: titik menyala dengan pendar tipis; [on] false = padam. */
@Composable
fun Lamp(color: Color, modifier: Modifier = Modifier, size: Dp = 9.dp, on: Boolean = true) {
    val panel = LocalPanel.current
    Box(
        modifier
            .size(size)
            .drawBehind {
                if (on) {
                    val r = this.size.minDimension
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = if (panel.dark) 0.55f else 0.28f), Color.Transparent), center = center, radius = r * 1.5f), radius = r * 1.5f)
                    drawCircle(color)
                } else drawCircle(panel.line)
            }
    )
}

/** Status dengan lampunya: "● BD". */
@Composable
fun StatusChip(tone: StatusTone, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(tone.lamp.copy(alpha = if (LocalPanel.current.dark) 0.15f else 0.14f))
            .padding(start = 9.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Lamp(tone.lamp, size = 8.dp)
        Text(label, color = tone.text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 17.sp), maxLines = 1)
    }
}

enum class ButtonKind { PRIMARY, OUTLINE, QUIET }

/** Tombol panel: satu [ButtonKind.PRIMARY] kuning per layar untuk tindakan utamanya. */
@Composable
fun PanelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val panel = LocalPanel.current
    val container = when {
        kind == ButtonKind.PRIMARY && enabled -> panel.accent
        kind == ButtonKind.PRIMARY -> panel.groove
        kind == ButtonKind.OUTLINE -> panel.raised
        else -> Color.Transparent
    }
    val content = when {
        !enabled -> panel.ink3
        kind == ButtonKind.PRIMARY -> panel.onAccent
        kind == ButtonKind.QUIET -> panel.accentText
        else -> panel.ink
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(if (compact) 10.dp else 13.dp),
        color = container,
        border = if (kind == ButtonKind.OUTLINE) BorderStroke(1.dp, panel.line) else null
    ) {
        Row(
            Modifier
                .defaultMinSize(minHeight = if (compact) 42.dp else 50.dp)
                .padding(horizontal = if (kind == ButtonKind.QUIET) 10.dp else if (compact) 14.dp else 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = content, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Pilihan saring dengan jumlahnya: "RFU 4". */
@Composable
fun FilterPill(label: String, count: Int?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val panel = LocalPanel.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) panel.ink else panel.card)
            .border(1.dp, if (selected) panel.ink else panel.line, RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .defaultMinSize(minHeight = 42.dp)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(label, color = if (selected) panel.background else panel.ink2, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium), maxLines = 1)
        if (count != null) Text(count.toString(), color = if (selected) panel.background else panel.ink, fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

/** Kartu panel: permukaan baja dengan garis tepi tipis. */
@Composable
fun PanelCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlighted: Boolean = false,
    content: @Composable () -> Unit
) {
    val panel = LocalPanel.current
    val shape = MaterialTheme.shapes.large
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlighted) panel.accent.copy(alpha = if (panel.dark) 0.13f else 0.16f).compositeOver(panel.card) else panel.card)
            .border(1.dp, if (highlighted) panel.accent.copy(alpha = 0.45f) else panel.line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) { content() }
}

private fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(red * a + background.red * (1 - a), green * a + background.green * (1 - a), blue * a + background.blue * (1 - a), 1f)
}

data class DockItem(val route: String, val label: String, val icon: ImageVector, val badge: Int = 0)

/**
 * Menu bawah dengan lampu sorot: menu yang aktif disinari dari atas, seperti lampu kerja di unit. Lampunya bergeser ke menu
 * yang diketuk.
 */
@Composable
fun Dock(items: List<DockItem>, current: String?, onSelect: (String) -> Unit) {
    val panel = LocalPanel.current
    val index = items.indexOfFirst { it.route == current }
    Column(
        Modifier
            .fillMaxWidth()
            .background(panel.card)
            .drawBehind { drawRect(panel.line, size = Size(size.width, 1.dp.toPx())) }
            .navigationBarsPadding()
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(68.dp)) {
            val slot = maxWidth / items.size
            // Di layar sempit atau dengan huruf besar, kelima nama menu mengecil bersama supaya "Cek laporan" tetap terbaca utuh.
            val label = MaterialTheme.typography.labelSmall
            val measurer = rememberTextMeasurer()
            val widest = items.maxOf { measurer.measure(it.label, label.copy(fontWeight = FontWeight.SemiBold), softWrap = false, maxLines = 1).size.width }
            val fit = with(LocalDensity.current) { ((slot - 4.dp).toPx() / widest).coerceAtMost(1f) }
            val x by animateDpAsState(slot * index.coerceAtLeast(0), spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow), label = "sorot")
            if (index >= 0) {
                Box(
                    Modifier
                        // Lewat offset, bukan padding: pegasnya boleh sedikit melewati tujuan, termasuk ke kiri menu pertama.
                        .offset { IntOffset(x.roundToPx(), 0) }
                        .width(slot)
                        .fillMaxHeight()
                        .drawBehind {
                            val c = size.width / 2
                            val bar = 22.dp.toPx()
                            drawRoundRect(panel.accent, topLeft = Offset(c - bar, 0f), size = Size(bar * 2, 4.dp.toPx()), cornerRadius = CornerRadius(4.dp.toPx()))
                            val beam = Path().apply {
                                moveTo(c - bar * 0.8f, 4.dp.toPx())
                                lineTo(c + bar * 0.8f, 4.dp.toPx())
                                lineTo(c + bar * 1.75f, size.height * 0.86f)
                                lineTo(c - bar * 1.75f, size.height * 0.86f)
                                close()
                            }
                            drawPath(beam, Brush.verticalGradient(listOf(panel.accent.copy(alpha = if (panel.dark) 0.27f else 0.36f), Color.Transparent), startY = 0f, endY = size.height * 0.86f))
                        }
                )
            }
            Row(Modifier.fillMaxWidth().fillMaxHeight().selectableGroup()) {
                items.forEachIndexed { i, item ->
                    val on = i == index
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("nav_${item.route}")
                            .selectable(selected = on, role = Role.Tab, onClick = { onSelect(item.route) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box {
                            Icon(item.icon, contentDescription = null, tint = if (on) panel.ink else panel.ink2, modifier = Modifier.size(24.dp))
                            if (item.badge > 0) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(start = 17.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(panel.accent)
                                        .padding(horizontal = 5.dp)
                                ) {
                                    Text(if (item.badge > 99) "99+" else item.badge.toString(), color = panel.onAccent, fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            item.label,
                            color = if (on) panel.ink else panel.ink2,
                            style = label.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, fontSize = label.fontSize * fit),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
