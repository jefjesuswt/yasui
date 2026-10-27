package com.yasui.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasui.domain.ChartKind
import com.yasui.domain.ChatBlock
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Gráfico del agente (show_chart), dibujado a mano con los colores del tema:
// barras horizontales (etiquetas largas se leen en el teléfono), línea,
// dispersión y radar.
@Composable
fun ChartBlock(block: ChatBlock.Chart) {
    val cs = MaterialTheme.colorScheme
    val colors = listOf(cs.primary, cs.tertiary, cs.secondary)
    OutlinedCard(shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            block.title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            when (block.kind) {
                ChartKind.BAR -> Bars(block, colors)
                ChartKind.LINE -> Plot(block, colors)
                ChartKind.SCATTER -> Plot(block, colors)
                ChartKind.RADAR -> Radar(block, colors)
            }
            if (block.series.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                block.series.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(colors[i]))
                        Text(s.name, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            block.note?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant) }
        }
    }
}

@Composable
private fun Bars(block: ChatBlock.Chart, colors: List<Color>) {
    val cs = MaterialTheme.colorScheme
    val top = block.series.flatMap { it.values }.maxOf { max(it, 0.0) }.takeIf { it > 0 } ?: 1.0
    (block.yLabel ?: block.xLabel)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
    block.labels.forEachIndexed { i, label ->
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            block.series.forEachIndexed { s, series ->
                val v = series.values[i]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Box(
                            Modifier.fillMaxWidth((max(v, 0.0) / top).toFloat().coerceAtLeast(0.01f)).height(12.dp)
                                .clip(MaterialTheme.shapes.extraSmall).background(colors[s]),
                        )
                    }
                    Text(
                        chartNumber(v), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 52.dp).padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

// Línea (x = etiquetas en orden) y dispersión (x e y numéricos).
@Composable
private fun Plot(block: ChatBlock.Chart, colors: List<Color>) {
    val cs = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = cs.onSurfaceVariant)
    val scatter = block.kind == ChartKind.SCATTER
    val ys = if (scatter) block.points.map { it.y } else block.series.flatMap { it.values }
    val (yLo, ySpan) = range(ys)
    val (xLo, xSpan) = if (scatter) range(block.points.map { it.x }) else 0.0 to max(block.labels.size - 1, 1).toDouble()
    block.yLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val left = 40.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        fun x(v: Double) = left + ((v - xLo) / xSpan).toFloat() * (right - left)
        fun y(v: Double) = bottom - ((v - yLo) / ySpan).toFloat() * (bottom - top)
        val grid = cs.outlineVariant
        drawLine(grid, Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.dp.toPx())
        listOf(yLo, yLo + ySpan / 2, yLo + ySpan).forEach { v ->
            drawLine(grid, Offset(left, y(v)), Offset(right, y(v)), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
            drawText(measurer, chartNumber(v), Offset(0f, y(v) - 8.dp.toPx()), label)
        }
        val xTicks = if (scatter) listOf(chartNumber(xLo), chartNumber(xLo + xSpan)) else listOf(block.labels.first(), block.labels.last())
        drawText(measurer, xTicks[0], Offset(left, bottom + 4.dp.toPx()), label, maxLines = 1)
        val lastW = measurer.measure(xTicks[1], label).size.width
        drawText(measurer, xTicks[1], Offset(right - lastW, bottom + 4.dp.toPx()), label, maxLines = 1)
        if (scatter) block.points.forEach { p ->
            val c = Offset(x(p.x), y(p.y))
            drawCircle(colors[0], radius = 5.dp.toPx(), center = c)
            clampedText(measurer, p.label, c + Offset(0f, -18.dp.toPx()), label)
        } else block.series.forEachIndexed { s, series ->
            val pts = series.values.mapIndexed { i, v -> Offset(x(i.toDouble()), y(v)) }
            drawPath(Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }, colors[s], style = Stroke(2.dp.toPx()))
            pts.forEach { drawCircle(colors[s], radius = 3.5.dp.toPx(), center = it) }
        }
    }
    block.xLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
}

// Radar: mismo 0..máximo en todos los ejes (el agente usa 0-10).
@Composable
private fun Radar(block: ChatBlock.Chart, colors: List<Color>) {
    val cs = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = cs.onSurfaceVariant)
    val top = max(10.0, block.series.flatMap { it.values }.max())
    val n = block.labels.size
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f)) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = min(size.width, size.height) / 2 - 36.dp.toPx()
            fun at(i: Int, f: Float) = c + Offset(cos(angle(i, n)) * r * f, sin(angle(i, n)) * r * f)
            listOf(1f / 3, 2f / 3, 1f).forEach { f ->
                drawPath(Path().apply { (0 until n).forEach { i -> at(i, f).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }, cs.outlineVariant, style = Stroke(1.dp.toPx()))
            }
            (0 until n).forEach { i ->
                drawLine(cs.outlineVariant, c, at(i, 1f), strokeWidth = 1.dp.toPx())
                clampedText(measurer, block.labels[i], at(i, 1f) + Offset(cos(angle(i, n)) * 18.dp.toPx(), sin(angle(i, n)) * 14.dp.toPx() - 8.dp.toPx()), label)
            }
            block.series.forEachIndexed { s, series ->
                val shape = Path().apply {
                    series.values.forEachIndexed { i, v -> at(i, (max(v, 0.0) / top).toFloat()).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                    close()
                }
                drawPath(shape, colors[s].copy(alpha = 0.18f))
                drawPath(shape, colors[s], style = Stroke(2.dp.toPx()))
            }
        }
    }
}

// Primer eje hacia arriba, en el sentido del reloj.
private fun angle(i: Int, n: Int): Float = (-PI / 2 + 2 * PI * i / n).toFloat()

// Rango con un poco de aire; un solo valor no divide por cero.
private fun range(values: List<Double>): Pair<Double, Double> {
    val lo = values.min()
    val hi = values.max()
    val pad = if (hi > lo) (hi - lo) * 0.08 else max(abs(hi) * 0.1, 1.0)
    return (lo - pad) to (hi - lo + 2 * pad)
}

// Texto centrado en `at`, sin salirse del lienzo.
private fun DrawScope.clampedText(measurer: TextMeasurer, text: String, at: Offset, style: TextStyle) {
    val m = measurer.measure(text, style, maxLines = 1)
    val x = (at.x - m.size.width / 2).coerceIn(0f, max(0f, size.width - m.size.width))
    val y = at.y.coerceIn(0f, max(0f, size.height - m.size.height))
    drawText(m, topLeft = Offset(x, y))
}

// "1.2k", "35", "4.5", "0.25".
internal fun chartNumber(v: Double): String = when {
    abs(v) >= 10_000 -> String.format(Locale.US, "%.0fk", v / 1000)
    abs(v) >= 1000 -> String.format(Locale.US, "%.1fk", v / 1000).replace(".0k", "k")
    v % 1.0 == 0.0 -> v.toLong().toString()
    abs(v) >= 10 -> String.format(Locale.US, "%.1f", v).removeSuffix(".0")
    else -> String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
}
