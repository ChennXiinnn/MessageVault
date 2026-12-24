package com.messagevault.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.ui.theme.BarlowPlate
import com.messagevault.app.ui.theme.LocalPanel
import com.messagevault.app.ui.theme.StatusTone
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Satu laporan di lingkaran jam. [minute] = menit sejak awal shift (0–719); pekerjaan terjadwal digambar kotak, bukan bulat. */
data class DialMark(val minute: Int, val tone: StatusTone, val scheduled: Boolean)

/** Jarum menyapu sekali saat aplikasi dibuka, seperti panel instrumen saat kontak dinyalakan. */
private object Ignition {
    var done = false
}

/**
 * Jam shift: shift 12 jam pas satu putaran jam analog, jadi 07.00 atau 19.00 ada di arah jam 7 dan setiap laporan jatuh tepat
 * di jam kejadiannya. Busur kuning = waktu shift yang sudah lewat; angka di tengah = [value].
 *
 * [minuteNow] null = shift yang sudah selesai (busurnya penuh, tanpa jarum).
 */
@Composable
fun ShiftDial(
    shift: BdShift,
    minuteNow: Int?,
    marks: List<DialMark>,
    value: String,
    label: String,
    description: String,
    modifier: Modifier = Modifier,
    valueColor: Color = LocalPanel.current.ink,
    onClick: (() -> Unit)? = null
) {
    val panel = LocalPanel.current
    val target = (minuteNow ?: MINUTES) / MINUTES.toFloat()
    val sweep = remember { Animatable(if (Ignition.done) target else 0f) }
    LaunchedEffect(Unit) {
        if (!Ignition.done) {
            Ignition.done = true
            sweep.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
            sweep.animateTo(target, tween(480, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(target) {
        if (!sweep.isRunning && sweep.value != target) sweep.animateTo(target, tween(600))
    }
    val measurer = rememberTextMeasurer()
    val hourStyle = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = panel.ink2)
    val hours = if (shift == BdShift.DAY) listOf(9, 12, 15, 18) else listOf(21, 24, 3, 6)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val outer = min(size.width, size.height) / 2 - 1.dp.toPx()
            val ring = outer - 17.dp.toPx()
            drawCircle(Brush.radialGradient(0f to panel.raised, 0.8f to panel.card, 1f to panel.card, center = center, radius = outer), radius = outer)
            drawCircle(panel.line, radius = outer, style = Stroke(1.dp.toPx()))
            val width = 9.dp.toPx()
            drawCircle(panel.groove, radius = ring, style = Stroke(width))
            val box = Offset(center.x - ring, center.y - ring)
            drawArc(panel.accent, START - 90f, 360f * sweep.value, useCenter = false, topLeft = box, size = Size(ring * 2, ring * 2), style = Stroke(width))
            for (i in 0 until 60) {
                val big = i % 5 == 0
                drawLine(
                    if (big) panel.ink2 else panel.ink3.copy(alpha = 0.7f), at(i * 6f, ring - 8.dp.toPx()), at(i * 6f, ring - (if (big) 17 else 12).dp.toPx()),
                    strokeWidth = (if (big) 2 else 1).dp.toPx()
                )
            }
            for (h in hours) {
                val layout = measurer.measure("%02d".format(h), hourStyle)
                val p = at((h % 12) * 30f, ring - 31.dp.toPx())
                drawText(layout, topLeft = Offset(p.x - layout.size.width / 2, p.y - layout.size.height / 2))
            }
            // Pergantian shift.
            drawLine(panel.ink, at(START, ring - 9.dp.toPx()), at(START, outer), strokeWidth = 2.5.dp.toPx())
            drawMarks(marks, ring + 9.5.dp.toPx(), panel.card)
            if (minuteNow != null || sweep.isRunning) {
                val a = START + 360f * sweep.value
                val hand = Path().apply {
                    val tip = at(a, ring + 3.dp.toPx())
                    val left = at(a - 4.4f, ring - 27.dp.toPx())
                    val right = at(a + 4.4f, ring - 27.dp.toPx())
                    moveTo(tip.x, tip.y)
                    lineTo(left.x, left.y)
                    lineTo(right.x, right.y)
                    close()
                }
                drawPath(hand, panel.ink)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.displayLarge, color = valueColor, maxLines = 1)
            Text(label, style = MaterialTheme.typography.bodySmall, color = panel.ink2, maxLines = 1)
        }
    }
}

private const val MINUTES = 720

/** Arah jam 7, dihitung dari arah jam 12. */
private const val START = 210f

/** Titik pada [degrees] derajat dari arah jam 12, searah jarum jam. */
private fun DrawScope.at(degrees: Float, radius: Float): Offset {
    val a = Math.toRadians(degrees - 90.0)
    return Offset(center.x + radius * cos(a).toFloat(), center.y + radius * sin(a).toFloat())
}

private fun DrawScope.drawMarks(marks: List<DialMark>, radius: Float, halo: Color) {
    if (marks.isEmpty()) return
    // Laporan yang jamnya berdekatan digeser sedikit supaya semuanya terlihat; saat ramai jaraknya dirapatkan.
    val gap = min(5.4f, 330f / marks.size)
    val dot = (if (gap < 4f) 3.4f else 4.6f).dp.toPx()
    var last = -1000f
    for (m in marks.sortedBy { it.minute }) {
        val a = maxOf(m.minute * 0.5f, last + gap)
        last = a
        val p = at(START + a, radius)
        if (m.scheduled) {
            rotate(START + a, p) {
                drawRect(halo, topLeft = Offset(p.x - dot - 1.5.dp.toPx(), p.y - dot - 1.5.dp.toPx()), size = Size((dot + 1.5.dp.toPx()) * 2, (dot + 1.5.dp.toPx()) * 2))
                drawRect(m.tone.lamp, topLeft = Offset(p.x - dot * 0.88f, p.y - dot * 0.88f), size = Size(dot * 1.76f, dot * 1.76f))
            }
        } else {
            drawCircle(halo, dot + 1.5.dp.toPx(), p)
            drawCircle(m.tone.lamp, dot, p)
        }
    }
}
