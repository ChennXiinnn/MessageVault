package com.messagevault.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Grafik ringan tanpa library: satu deret, satu warna (sekuensial), sesuai aturan:
 * batang ≤ 24 dp dengan ujung data membulat 4 dp & dasar persegi, celah 2 dp antar batang, garis 2 dp,
 * titik akhir ≥ 8 dp bercincin warna permukaan, area 10 %, garis bantu tipis, label angka hanya di titik penting.
 * Ketuk batang/titik untuk melihat nilainya; tombol "Tabel" menampilkan semua angka (alternatif aksesibel).
 */

/** Warna tanda grafik yang lolos uji kontras & lightness pada permukaan kartu terang/gelap aplikasi ini. */
@Composable
fun chartAccent(): Color =
    if (MaterialTheme.colorScheme.surfaceContainer.luminance() < 0.5f) Color(0xFF0AA8C9) else Color(0xFF0891B2)

@Composable
fun ChartCard(
    title: String,
    subtitle: String? = null,
    table: List<Pair<String, String>> = emptyList(),
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var showTable by rememberSaveable(title) { mutableStateOf(false) }
    VaultCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (table.isNotEmpty()) {
                TextButton(onClick = { showTable = !showTable }) { Text(if (showTable) "Grafik" else "Tabel") }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (showTable && table.isNotEmpty()) {
            Column {
                table.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        } else {
            content()
        }
    }
}

/**
 * Kolom vertikal (mis. penonton per jam). [labels] sejajar [values]; hanya label sumbu setiap [tickEvery]
 * yang digambar. Nilai tertinggi diberi label; nilai lain muncul saat kolom diketuk.
 */
@Composable
fun ColumnChart(
    values: List<Int>,
    labels: List<String>,
    describe: (index: Int) -> String,
    modifier: Modifier = Modifier,
    tickEvery: Int = 1,
    height: Dp = 150.dp
) {
    if (values.isEmpty()) return
    val accent = chartAccent()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val valueColor = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    val maxValue = max(1, values.maxOrNull() ?: 0)
    val peak = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0 }
    val axisStyle = TextStyle(fontSize = 10.sp, color = textColor)
    val valueStyle = TextStyle(fontSize = 11.sp, color = valueColor)

    Column(modifier) {
        Text(
            selected?.let { describe(it) } ?: "Ketuk kolom untuk melihat angkanya",
            style = MaterialTheme.typography.labelMedium,
            color = if (selected != null) MaterialTheme.colorScheme.onSurface else textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = values.indices.joinToString("; ") { describe(it) } }
                .pointerInput(values) {
                    detectTapGestures { offset ->
                        val slot = size.width.toFloat() / values.size
                        val index = (offset.x / slot).toInt().coerceIn(0, values.lastIndex)
                        selected = if (selected == index) null else index
                    }
                }
        ) {
            val labelBand = 18.dp.toPx()
            val topPad = 16.dp.toPx()
            val plotBottom = size.height - labelBand
            val plotHeight = plotBottom - topPad
            val slot = size.width / values.size
            val gap = 2.dp.toPx()
            val barWidth = min(24.dp.toPx(), slot - gap).coerceAtLeast(1f)
            val radius = min(4.dp.toPx(), barWidth / 2)

            // Garis dasar & garis bantu atas (tipis, samar).
            drawLine(grid, Offset(0f, plotBottom), Offset(size.width, plotBottom), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(0f, topPad), Offset(size.width, topPad), strokeWidth = 1.dp.toPx())

            values.forEachIndexed { i, v ->
                val left = i * slot + (slot - barWidth) / 2
                if (v > 0) {
                    val h = (v.toFloat() / maxValue) * plotHeight
                    val top = plotBottom - h
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = left, top = top, right = left + barWidth, bottom = plotBottom,
                                topLeftCornerRadius = CornerRadius(radius, radius),
                                topRightCornerRadius = CornerRadius(radius, radius),
                                bottomLeftCornerRadius = CornerRadius.Zero,
                                bottomRightCornerRadius = CornerRadius.Zero
                            )
                        )
                    }
                    drawPath(path, color = if (selected == null || selected == i) accent else accent.copy(alpha = 0.35f))
                }
                if (i % tickEvery == 0 && i < labels.size) {
                    val layout = measurer.measure(labels[i], axisStyle)
                    val x = (i * slot + slot / 2 - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                    drawText(layout, topLeft = Offset(x, plotBottom + 4.dp.toPx()))
                }
            }
            val labelIndex = selected ?: peak
            if (labelIndex != null && values[labelIndex] > 0) {
                val v = values[labelIndex]
                val layout = measurer.measure(Format.number(v), valueStyle)
                val h = (v.toFloat() / maxValue) * plotHeight
                val x = (labelIndex * slot + slot / 2 - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                val y = (plotBottom - h - layout.size.height - 2.dp.toPx()).coerceAtLeast(0f)
                drawText(layout, topLeft = Offset(x, y))
            }
        }
    }
}

/**
 * Garis satu deret di atas titik-titik berurutan (mis. penonton kumulatif 15 mnt … 24 jam).
 * Titik berjarak sama (kategori), sehingga label sumbu wajib dibaca.
 */
@Composable
fun LineChart(
    values: List<Int>,
    labels: List<String>,
    describe: (index: Int) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp
) {
    if (values.size < 2) return
    val accent = chartAccent()
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val grid = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val valueColor = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    val maxValue = max(1, values.maxOrNull() ?: 0)
    val axisStyle = TextStyle(fontSize = 10.sp, color = textColor)
    val valueStyle = TextStyle(fontSize = 11.sp, color = valueColor)

    Column(modifier) {
        Text(
            selected?.let { describe(it) } ?: "Ketuk titik untuk melihat angkanya",
            style = MaterialTheme.typography.labelMedium,
            color = if (selected != null) MaterialTheme.colorScheme.onSurface else textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = values.indices.joinToString("; ") { describe(it) } }
                .pointerInput(values) {
                    detectTapGestures { offset ->
                        val pad = 12.dp.toPx()
                        val step = (size.width - 2 * pad) / (values.size - 1)
                        val index = ((offset.x - pad) / step).roundToInt().coerceIn(0, values.lastIndex)
                        selected = if (selected == index) null else index
                    }
                }
        ) {
            val pad = 12.dp.toPx()
            val labelBand = 18.dp.toPx()
            val topPad = 18.dp.toPx()
            val plotBottom = size.height - labelBand
            val plotHeight = plotBottom - topPad
            val step = (size.width - 2 * pad) / (values.size - 1)
            fun x(i: Int) = pad + i * step
            fun y(v: Int) = plotBottom - (v.toFloat() / maxValue) * plotHeight

            drawLine(grid, Offset(0f, plotBottom), Offset(size.width, plotBottom), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(0f, topPad), Offset(size.width, topPad), strokeWidth = 1.dp.toPx())

            val line = Path().apply {
                moveTo(x(0), y(values[0]))
                for (i in 1..values.lastIndex) lineTo(x(i), y(values[i]))
            }
            val area = Path().apply {
                addPath(line)
                lineTo(x(values.lastIndex), plotBottom)
                lineTo(x(0), plotBottom)
                close()
            }
            drawPath(area, color = accent.copy(alpha = 0.10f))
            drawPath(line, color = accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val marked = selected ?: values.lastIndex
            val cx = x(marked)
            val cy = y(values[marked])
            drawCircle(surface, radius = 6.dp.toPx(), center = Offset(cx, cy))
            drawCircle(accent, radius = 4.dp.toPx(), center = Offset(cx, cy))

            val valueLayout = measurer.measure(Format.number(values[marked]), valueStyle)
            val vx = (cx - valueLayout.size.width / 2f).coerceIn(0f, size.width - valueLayout.size.width)
            val vy = (cy - valueLayout.size.height - 8.dp.toPx()).coerceAtLeast(0f)
            drawText(valueLayout, topLeft = Offset(vx, vy))

            labels.forEachIndexed { i, label ->
                if (i >= values.size) return@forEachIndexed
                val layout = measurer.measure(label, axisStyle)
                val lx = (x(i) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                drawText(layout, topLeft = Offset(lx, plotBottom + 4.dp.toPx()))
            }
        }
    }
}

data class RankedBarItem(val label: String, val detail: String?, val value: Long, val valueText: String)

/** Batang horizontal berurutan dari terbesar (bagian dari keseluruhan / peringkat), satu warna. */
@Composable
fun RankedBars(items: List<RankedBarItem>, modifier: Modifier = Modifier, barThickness: Dp = 12.dp) {
    if (items.isEmpty()) return
    val accent = chartAccent()
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val maxValue = max(1L, items.maxOf { it.value })
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            Column(Modifier.semantics { contentDescription = "${item.label}: ${item.valueText}${item.detail?.let { ", $it" } ?: ""}" }) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(item.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (item.detail != null) {
                        Text(item.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(barThickness).background(track, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))) {
                        val fraction = (item.value.toFloat() / maxValue).coerceIn(0f, 1f)
                        if (fraction > 0f) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .height(barThickness)
                                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                                    .background(accent)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(item.valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}
