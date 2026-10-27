package com.yasui.ui.builds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.BudgetStatus
import com.yasui.domain.Money
import com.yasui.domain.budgetStatus
import com.yasui.ui.common.formatMoney
import java.math.BigDecimal
import java.util.Locale

// Piezas del diseño de Presupuestos (prototipo de Open Design): barra del
// monto, línea de estado, foto sin recortar y etiquetas.

// Ámbar y verde del prototipo pasan a colores del tema: cerca = tertiary.
@Composable
private fun statusColor(st: BudgetStatus): Color {
    val cs = MaterialTheme.colorScheme
    return when (st) {
        BudgetStatus.OVER -> cs.error
        BudgetStatus.NEAR -> cs.tertiary
        else -> cs.primary
    }
}

@Composable
fun BudgetBar(total: Money?, budget: Money?, modifier: Modifier = Modifier) {
    val b = budget ?: return
    val ratio = ((total?.amount ?: BigDecimal.ZERO).toFloat() / b.amount.toFloat()).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { ratio },
        color = statusColor(budgetStatus(total, budget)),
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        drawStopIndicator = {},
        modifier = modifier.fillMaxWidth(),
    )
}

// "Te quedan $X", "Te pasas por $X" o "Sin monto".
@Composable
fun StatusLine(total: Money?, budget: Money?, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val st = budgetStatus(total, budget)
    val rest = budget?.let { (it.amount - (total?.amount ?: BigDecimal.ZERO)) }
    val text = when (st) {
        BudgetStatus.NONE -> stringResource(R.string.build_no_limit)
        BudgetStatus.OVER -> stringResource(R.string.build_over, usd(rest!!.negate()))
        else -> stringResource(R.string.build_left, usd(rest!!))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        when (st) {
            BudgetStatus.OVER -> Icon(Icons.Filled.Error, null, Modifier.size(16.dp), tint = cs.error)
            BudgetStatus.NEAR -> Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = cs.tertiary)
            else -> Unit
        }
        if (st == BudgetStatus.OVER || st == BudgetStatus.NEAR) Spacer(Modifier.width(4.dp))
        Text(
            text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            color = when (st) {
                BudgetStatus.OVER -> cs.error
                BudgetStatus.NEAR -> cs.tertiary
                else -> cs.onSurfaceVariant
            },
        )
    }
}

// Foto entera (sin recortar) sobre un fondo claro del tema.
@Composable
fun Thumb(url: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(4.dp),
        contentAlignment = Alignment.Center,
    ) { AsyncImage(url, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth()) }
}

@Composable
fun Tag(text: String, ai: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = if (ai) cs.secondaryContainer else Color.Transparent,
        contentColor = if (ai) cs.onSecondaryContainer else cs.onSurfaceVariant,
        border = if (ai) null else androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ai) Icon(Icons.Filled.AutoAwesome, null, Modifier.size(14.dp).padding(end = 2.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = if (ai) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}

fun scoreText(score: Double) = String.format(Locale.US, "%.1f", score)

fun usd(v: BigDecimal) = formatMoney(Money(v, "USD"))

// "+$40" / "−$20" / "±$0".
fun signedUsd(v: BigDecimal): String = when (v.signum()) {
    1 -> "+" + usd(v)
    -1 -> "−" + usd(v.negate())
    else -> "±" + usd(v)
}

@Composable
fun TotalHeader(total: Money?, budget: Money?, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(total?.let { formatMoney(it) } ?: usd(BigDecimal.ZERO), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            budget?.let {
                Text(
                    stringResource(R.string.build_of, formatMoney(it)), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                )
            }
        }
        if (budget != null) BudgetBar(total, budget, Modifier.padding(top = 12.dp))
        StatusLine(total, budget, Modifier.padding(top = 8.dp))
    }
}
