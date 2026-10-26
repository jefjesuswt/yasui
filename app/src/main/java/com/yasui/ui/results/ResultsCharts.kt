package com.yasui.ui.results

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.yasui.R
import com.yasui.domain.Metric
import com.yasui.domain.ResultItem
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

// Métrica del pedido (x) frente al puntaje de Jev (y). El eje x va de peor a
// mejor, así que "arriba a la derecha" es siempre lo que más conviene.
@Composable
fun ValueChart(items: List<ResultItem>, metric: Metric, recommended: String) {
    val cs = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall
    val values = items.map { it.metric!! }
    val lo = values.min()
    val hi = values.max()
    val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    val bestValue = stringResource(R.string.results_best_value)
    OutlinedCard(shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(
                stringResource(R.string.results_chart_hint), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
            )
            Canvas(Modifier.fillMaxWidth().height(200.dp).padding(top = 10.dp)) {
                val left = 28.dp.toPx()
                val bottom = size.height - 20.dp.toPx()
                // Margen para que el punto de la recomendada (y su halo) no se corte.
                val right = size.width - 16.dp.toPx()
                val top = 16.dp.toPx()
                fun x(v: Double): Float {
                    val t = ((v - lo) / span).toFloat()
                    return left + (if (metric.lowerIsBetter) 1 - t else t) * (right - left)
                }
                fun y(score: Double): Float = bottom - ((score - 1) / 9).toFloat().coerceIn(0f, 1f) * (bottom - top)
                // Zona de mejor valor: cuarto superior derecho.
                drawRect(cs.tertiaryContainer.copy(alpha = 0.45f), Offset((left + right) / 2, top), Size((right - left) / 2, (bottom - top) / 2))
                drawText(measurer, bestValue, Offset(right - 80.dp.toPx(), top + 2.dp.toPx()), label.copy(color = cs.onTertiaryContainer))
                val grid = cs.outlineVariant
                drawLine(grid, Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.dp.toPx())
                drawLine(grid, Offset(left, top), Offset(left, bottom), strokeWidth = 1.dp.toPx())
                listOf(4.0, 7.0, 10.0).forEach { s ->
                    drawLine(grid, Offset(left, y(s)), Offset(right, y(s)), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
                    drawText(measurer, s.toInt().toString(), Offset(0f, y(s) - 8.dp.toPx()), label.copy(color = cs.onSurfaceVariant))
                }
                val worst = formatMetric(if (metric.lowerIsBetter) hi else lo, metric)
                val bestV = formatMetric(if (metric.lowerIsBetter) lo else hi, metric)
                drawText(measurer, worst, Offset(left, bottom + 4.dp.toPx()), label.copy(color = cs.onSurfaceVariant))
                val bestW = measurer.measure(bestV, label).size.width
                drawText(measurer, bestV, Offset(right - bestW, bottom + 4.dp.toPx()), label.copy(color = cs.onSurfaceVariant))
                items.forEach { r ->
                    val c = Offset(x(r.metric!!), y(r.score!!.rating))
                    val rec = r.listing.itemId == recommended
                    if (rec) {
                        drawCircle(cs.primary, radius = 8.dp.toPx(), center = c)
                        drawCircle(cs.primary.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = c)
                    } else {
                        drawCircle(cs.secondary, radius = 5.dp.toPx(), center = c, style = Stroke(2.dp.toPx()))
                    }
                }
                // Etiqueta de la recomendada, sin salirse del lienzo.
                items.firstOrNull { it.listing.itemId == recommended }?.let { r ->
                    val text = String.format(Locale.US, "%.1f", r.score!!.rating)
                    val w = measurer.measure(text, label).size.width
                    val cx = min(max(x(r.metric!!) - w / 2f, left), right - w)
                    drawText(measurer, text, Offset(cx, y(r.score.rating) - 26.dp.toPx()), TextStyle(color = cs.primary, fontSize = label.fontSize))
                }
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(cs.primary)
                Text(stringResource(R.string.best_pick), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, end = 14.dp))
                Dot(cs.secondary)
                Text(stringResource(R.string.results_others), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}
