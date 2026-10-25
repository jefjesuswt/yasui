package com.yasui.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.ChatBlock
import com.yasui.domain.ToolActivity
import com.yasui.ui.common.ListingRow
import com.yasui.ui.common.formatMoney

// Pasos del agente (buscar, leer, puntuar). Trabajando: los últimos pasos.
// Terminado: un resumen ("6 búsquedas · 2 anuncios leídos") que se despliega.
@Composable
fun ActivityPanel(items: List<AgentPart.Activity>) {
    val cs = MaterialTheme.colorScheme
    val running = items.any { it.state == ActivityState.RUNNING }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Un solo paso no necesita resumen: se muestra tal cual.
    val single = items.size == 1
    val shown = when {
        expanded || single -> items
        running -> items.takeLast(VISIBLE_WHILE_RUNNING)
        else -> emptyList()
    }
    Surface(color = cs.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!single && (!running || items.size > VISIBLE_WHILE_RUNNING)) Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { expanded = !expanded }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (running) Icons.Filled.Search else Icons.Filled.CheckCircle, null, Modifier.size(16.dp), tint = cs.primary)
                Text(
                    activitySummary(items),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 10.dp).weight(1f),
                )
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, stringResource(R.string.show_steps), Modifier.size(20.dp))
            }
            shown.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (a.state) {
                        ActivityState.RUNNING -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        ActivityState.OK -> Icon(a.activity.icon, null, Modifier.size(16.dp), tint = cs.primary)
                        ActivityState.FAILED -> Icon(Icons.Filled.ErrorOutline, null, Modifier.size(16.dp), tint = cs.error)
                    }
                    Text(
                        activityText(a.activity),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (a.state == ActivityState.RUNNING) cs.onSurface else cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
    }
}

private const val VISIBLE_WHILE_RUNNING = 3

@Composable
private fun activitySummary(items: List<AgentPart.Activity>): String {
    val searches = items.count { it.activity is ToolActivity.Searching }
    val reads = items.count { it.activity is ToolActivity.ReadingItem }
    return listOfNotNull(
        searches.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_searches, it, it) },
        reads.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_reads, it, it) },
    ).ifEmpty { listOf(pluralStringResource(R.plurals.summary_steps, items.size, items.size)) }.joinToString(" · ")
}

private val ToolActivity.icon: ImageVector
    get() = when (this) {
        is ToolActivity.Searching -> Icons.Filled.Search
        is ToolActivity.ReadingItem -> Icons.Filled.Description
        is ToolActivity.Scoring -> Icons.Filled.AutoAwesome
        ToolActivity.Comparing -> Icons.AutoMirrored.Filled.CompareArrows
    }

@Composable
private fun activityText(a: ToolActivity): String = when (a) {
    is ToolActivity.Searching -> stringResource(R.string.activity_searching, a.query)
    is ToolActivity.ReadingItem -> stringResource(R.string.activity_reading, a.title)
    is ToolActivity.Scoring -> pluralStringResource(R.plurals.activity_scoring, a.count, a.count)
    ToolActivity.Comparing -> stringResource(R.string.activity_comparing)
}

// Tarjetas que eligió el agente: puntaje de Jev en la foto y su porqué debajo.
@Composable
fun ProductsBlock(block: ChatBlock.Products) {
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        block.title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        block.items.forEachIndexed { i, r ->
            Column {
                ListingRow(
                    listing = r.listing,
                    score = r.score,
                    onClick = { uri.openUri(r.listing.url) },
                    onOpen = { uri.openUri(r.listing.url) },
                )
                if (r.reason.isNotBlank()) Surface(
                    color = if (i == 0) cs.primaryContainer else cs.surfaceContainerHigh,
                    contentColor = if (i == 0) cs.onPrimaryContainer else cs.onSurface,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Row(Modifier.padding(10.dp)) {
                        Icon(
                            if (i == 0) Icons.Filled.CheckCircle else Icons.Filled.AutoAwesome, null,
                            Modifier.size(16.dp).padding(top = 2.dp),
                        )
                        Text(r.reason, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        if (block.items.any { it.score == null }) Text(
            stringResource(R.string.scores_unavailable),
            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
        )
    }
}

// Tabla comparativa con scroll horizontal: una columna por anuncio.
@Composable
fun ComparisonBlock(block: ChatBlock.Comparison) {
    val cs = MaterialTheme.colorScheme
    val label = 112.dp
    val col = 156.dp
    OutlinedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        block.title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp))
        }
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Row {
                Box(Modifier.width(label))
                block.listings.forEach { l ->
                    Column(Modifier.width(col).padding(end = 8.dp)) {
                        AsyncImage(
                            model = l.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1.4f).clip(MaterialTheme.shapes.medium)
                                .background(cs.surfaceContainerHighest),
                        )
                        Text(l.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, minLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        Text(formatMoney(l.total ?: l.price), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            block.rows.forEachIndexed { i, row ->
                HorizontalDivider(Modifier.width(label + col * block.listings.size).padding(vertical = 6.dp), color = cs.outlineVariant)
                Row(verticalAlignment = Alignment.Top) {
                    Text(row.label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.width(label))
                    block.listings.indices.forEach { c ->
                        Text(
                            row.values.getOrNull(c).orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (i == 0) FontWeight.Medium else FontWeight.Normal,
                            modifier = Modifier.width(col).padding(end = 8.dp),
                        )
                    }
                }
            }
            Box(Modifier.height(4.dp))
        }
    }
}

// Markdown mínimo que usan los modelos en el chat: **negrita**.
fun simpleMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val start = text.indexOf("**", i)
        val end = if (start >= 0) text.indexOf("**", start + 2) else -1
        if (start < 0 || end < 0) {
            append(text.substring(i))
            break
        }
        append(text.substring(i, start))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.substring(start + 2, end)) }
        i = end + 2
    }
}
