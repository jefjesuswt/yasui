package com.yasui.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasui.R
import com.yasui.domain.Build
import com.yasui.domain.ChatBlock
import com.yasui.ui.common.formatMoney

// Presupuesto tras una edición del agente: partes con su elegido, totales por
// pack y barra del monto. Es una foto del momento; el actual vive en la pestaña.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildBlock(block: ChatBlock.BuildCard, onOpen: (String) -> Unit) {
    val b = block.build
    val cs = MaterialTheme.colorScheme
    OutlinedCard(shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.RequestQuote, null, Modifier.size(20.dp)) }
                }
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(b.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        pluralStringResource(R.plurals.build_slots, b.slots.size, b.slots.size),
                        style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                    )
                }
                b.total?.let { Text(formatMoney(it), style = MaterialTheme.typography.titleMedium) }
            }
            BudgetBar(b)
            b.slots.forEach { s ->
                val pick = s.pick ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.name, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(72.dp),
                    )
                    Text(
                        pick.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(formatMoney(pick.total), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (b.packs.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                b.packs.forEach { p ->
                    Surface(color = cs.secondaryContainer, contentColor = cs.onSecondaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(
                            p.name + (b.total(p)?.let { " · " + formatMoney(it) } ?: ""),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            TextButton(onClick = { onOpen(b.id) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.build_open)) }
        }
    }
}

// Total frente al monto; en rojo si se pasa.
@Composable
fun BudgetBar(b: Build) {
    val budget = b.budget ?: return
    val total = b.total?.amount?.toFloat() ?: 0f
    val ratio = total / budget.amount.toFloat()
    val cs = MaterialTheme.colorScheme
    Column {
        LinearProgressIndicator(
            progress = { ratio.coerceIn(0f, 1f) },
            color = if (ratio > 1f) cs.error else cs.primary,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(if (ratio > 1f) R.string.build_over_budget else R.string.build_budget, formatMoney(budget)),
            style = MaterialTheme.typography.labelSmall,
            color = if (ratio > 1f) cs.error else cs.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
