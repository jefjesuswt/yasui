package com.yasui.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.data.agent.hostOf
import com.yasui.domain.ChatBlock
import com.yasui.domain.RatedListing
import com.yasui.domain.ToolActivity
import com.yasui.domain.AgentPart
import com.yasui.domain.ActivityState
import com.yasui.ui.common.ScoreBadge
import com.yasui.ui.common.ShippingLine
import com.yasui.ui.common.SpecBadges
import com.yasui.ui.common.formatMoney

// Pasos del agente en una línea ("Pensó 4 s · 8 búsquedas ›"): razonamiento
// y herramientas juntos. Trabajando: lo que hace ahora y, debajo, lo último
// (vista previa del razonamiento o los últimos pasos) con una guía vertical.
@Composable
fun StepsLine(items: List<AgentPart>) {
    val cs = MaterialTheme.colorScheme
    val thinking = (items.lastOrNull() as? AgentPart.Thinking)?.takeIf { it.endedAt == null }
    val running = thinking != null || items.any { it is AgentPart.Activity && it.state == ActivityState.RUNNING }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.clip(MaterialTheme.shapes.small).clickable { expanded = !expanded }.padding(vertical = 6.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                thinking != null -> Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp), tint = cs.primary)
                running -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else -> Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = cs.primary)
            }
            val label = when {
                thinking != null -> stringResource(R.string.agent_thinking)
                running -> runningText(items)
                items.size == 1 -> stepText(items.single())
                else -> stepsSummary(items)
            }
            val style = MaterialTheme.typography.bodyMedium
            Text(
                label,
                style = if (thinking != null) style.copy(brush = shimmerBrush()) else style,
                color = cs.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp, end = 4.dp).weight(1f, fill = false),
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                stringResource(R.string.show_steps), Modifier.size(18.dp), tint = cs.onSurfaceVariant,
            )
        }
        val shown = when {
            expanded -> items
            thinking != null -> listOf(thinking)
            running -> items.filterIsInstance<AgentPart.Activity>().takeLast(VISIBLE_WHILE_RUNNING)
            else -> emptyList()
        }
        if (shown.isNotEmpty()) Row(Modifier.height(IntrinsicSize.Min).padding(start = 9.dp, top = 2.dp, bottom = 4.dp)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(cs.outlineVariant))
            Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { p ->
                    when (p) {
                        is AgentPart.Activity -> StepRow(p)
                        // Pensando: solo el final, para ver que avanza. Desplegado: todo.
                        is AgentPart.Thinking -> ThoughtText(p, preview = !expanded)
                        else -> Unit
                    }
                }
            }
        }
    }
}

// Mientras el modelo piensa sin haber mandado nada aún (inicio de cada paso).
@Composable
fun ThinkingIndicator() {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 6.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp), tint = cs.primary)
        Text(
            stringResource(R.string.agent_thinking),
            style = MaterialTheme.typography.bodyMedium.copy(brush = shimmerBrush()),
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun ThoughtText(t: AgentPart.Thinking, preview: Boolean) {
    val cs = MaterialTheme.colorScheme
    val text = t.text.trim()
    Column {
        if (!preview && t.endedAt != null) Text(
            pluralStringResource(R.plurals.thought_for, t.seconds.toInt(), t.seconds.toInt()),
            style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
        )
        Text(
            if (preview) text.takeLast(PREVIEW_CHARS) else text,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = if (preview) 2 else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Brillo que recorre el texto de izquierda a derecha ("Pensando…").
@Composable
private fun shimmerBrush(): Brush {
    val cs = MaterialTheme.colorScheme
    val x by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -SHIMMER_WIDTH, targetValue = SHIMMER_SPAN,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1400, easing = LinearEasing)),
        label = "x",
    )
    return Brush.linearGradient(
        colors = listOf(cs.onSurfaceVariant, cs.onSurface, cs.primary, cs.onSurface, cs.onSurfaceVariant),
        start = Offset(x, 0f),
        end = Offset(x + SHIMMER_WIDTH, 0f),
    )
}

private const val SHIMMER_WIDTH = 220f
private const val SHIMMER_SPAN = 600f
private const val PREVIEW_CHARS = 160

@Composable
private fun StepRow(a: AgentPart.Activity) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (a.state) {
            ActivityState.RUNNING -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            ActivityState.OK -> Icon(a.activity.icon, null, Modifier.size(14.dp), tint = cs.primary)
            ActivityState.FAILED -> Icon(Icons.Filled.ErrorOutline, null, Modifier.size(14.dp), tint = cs.error)
        }
        Text(
            activityText(a.activity),
            style = MaterialTheme.typography.bodySmall,
            color = if (a.state == ActivityState.RUNNING) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

private const val VISIBLE_WHILE_RUNNING = 3

// Trabajando: qué hace ahora ("Leyendo anuncio: …").
@Composable
private fun runningText(items: List<AgentPart>): String =
    items.filterIsInstance<AgentPart.Activity>().lastOrNull { it.state == ActivityState.RUNNING }
        ?.let { activityText(it.activity) } ?: stepsSummary(items)

@Composable
private fun stepText(p: AgentPart): String = when (p) {
    is AgentPart.Activity -> activityText(p.activity)
    is AgentPart.Thinking -> pluralStringResource(R.plurals.thought_for, p.seconds.toInt(), p.seconds.toInt())
    else -> ""
}

@Composable
private fun stepsSummary(items: List<AgentPart>): String {
    val acts = items.filterIsInstance<AgentPart.Activity>()
    val thought = items.filterIsInstance<AgentPart.Thinking>().sumOf { it.seconds }.toInt()
    val searches = acts.count { it.activity is ToolActivity.Searching }
    val reads = acts.count { it.activity is ToolActivity.ReadingItem }
    val web = acts.count { it.activity is ToolActivity.ResearchingWeb }
    val pages = acts.count { it.activity is ToolActivity.ReadingPage }
    return listOfNotNull(
        thought.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.thought_for, it, it) },
        web.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_web, it, it) },
        pages.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_pages, it, it) },
        searches.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_searches, it, it) },
        reads.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_reads, it, it) },
    ).ifEmpty { listOf(pluralStringResource(R.plurals.summary_steps, items.size, items.size)) }.joinToString(" · ")
}

private val ToolActivity.icon: ImageVector
    get() = when (this) {
        is ToolActivity.Searching -> Icons.Filled.Search
        is ToolActivity.SearchingPhoto -> Icons.Filled.ImageSearch
        is ToolActivity.ReadingItem -> Icons.Filled.Description
        is ToolActivity.Scoring -> Icons.Filled.AutoAwesome
        ToolActivity.Comparing -> Icons.AutoMirrored.Filled.CompareArrows
        is ToolActivity.ResearchingWeb -> Icons.Filled.Public
        is ToolActivity.ReadingPage -> Icons.AutoMirrored.Filled.Article
        is ToolActivity.Remembering -> Icons.Filled.Bookmark
        ToolActivity.ReadingBuilds, is ToolActivity.EditingBuild -> Icons.Outlined.RequestQuote
        is ToolActivity.Hunting -> Icons.Filled.Radar
    }

@Composable
private fun activityText(a: ToolActivity): String = when (a) {
    is ToolActivity.Searching -> stringResource(R.string.activity_searching, a.query)
    is ToolActivity.SearchingPhoto -> stringResource(R.string.activity_searching_photo, a.photo)
    is ToolActivity.ReadingItem -> stringResource(R.string.activity_reading, a.title)
    is ToolActivity.Scoring -> pluralStringResource(R.plurals.activity_scoring, a.count, a.count)
    ToolActivity.Comparing -> stringResource(R.string.activity_comparing)
    is ToolActivity.ResearchingWeb ->
        if (a.site != null) stringResource(R.string.activity_web_site, a.site, a.query)
        else stringResource(R.string.activity_web, a.query)
    is ToolActivity.ReadingPage -> stringResource(R.string.activity_page, a.host)
    is ToolActivity.Remembering -> stringResource(if (a.target == "user") R.string.activity_remember_user else R.string.activity_remember_notes)
    ToolActivity.ReadingBuilds -> stringResource(R.string.activity_reading_builds)
    is ToolActivity.EditingBuild ->
        if (a.name.isBlank()) stringResource(R.string.activity_editing_build_unnamed) else stringResource(R.string.activity_editing_build, a.name)
    is ToolActivity.Hunting ->
        if (a.name.isBlank()) stringResource(R.string.activity_hunts) else stringResource(R.string.activity_hunt_create, a.name)
}

// Elecciones del agente: carrusel de tarjetas; la primera es la recomendada.
@Composable
fun PicksBlock(block: ChatBlock.Products, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            block.title ?: stringResource(R.string.my_picks),
            style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
        )
        // El carrusel llega al borde de la pantalla.
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = CHAT_GUTTER),
            modifier = Modifier.bleed(CHAT_GUTTER),
        ) {
            itemsIndexed(block.items, key = { _, r -> r.listing.itemId }) { i, r ->
                PickCard(r, best = i == 0, mine = r.listing.itemId == block.userPick, onPick = { onPick(r.listing.itemId) })
            }
        }
        if (block.items.any { it.score == null }) Text(
            stringResource(R.string.scores_unavailable),
            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun PickCard(r: RatedListing, best: Boolean, mine: Boolean, onPick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val l = r.listing
    OutlinedCard(
        onClick = { uri.openUri(l.url) },
        shape = MaterialTheme.shapes.extraLarge,
        // Mi elección en tertiary para no confundirla con la del agente (primary).
        border = when {
            mine -> BorderStroke(2.dp, cs.tertiary)
            best -> BorderStroke(2.dp, cs.primary)
            else -> BorderStroke(1.dp, cs.outlineVariant)
        },
        modifier = Modifier.width(PICK_WIDTH),
    ) {
        Box(Modifier.fillMaxWidth().height(128.dp).background(cs.surfaceContainerHighest)) {
            AsyncImage(l.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(128.dp))
            r.score?.let { ScoreBadge(it, Modifier.align(Alignment.TopStart).padding(10.dp)) }
            if (best) Surface(
                color = cs.primaryContainer, contentColor = cs.onPrimaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            ) {
                Text(
                    stringResource(R.string.best_pick), style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)) {
            Text(l.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                formatMoney(l.total ?: l.price), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
            ShippingLine(l)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                maxLines = 1, modifier = Modifier.padding(top = 8.dp),
            ) { SpecBadges(l, r.score, withCpu = false) }
            if (r.reason.isNotBlank()) {
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = cs.outlineVariant)
                Text(r.reason, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            FilterChip(
                selected = mine,
                onClick = onPick,
                label = { Text(stringResource(R.string.my_choice)) },
                leadingIcon = { Icon(if (mine) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, null, Modifier.size(FilterChipDefaults.IconSize)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = cs.tertiaryContainer,
                    selectedLabelColor = cs.onTertiaryContainer,
                    selectedLeadingIconColor = cs.onTertiaryContainer,
                ),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private val PICK_WIDTH = 256.dp

// Ocupa también el margen lateral de la lista (para carruseles de borde a borde).
private fun Modifier.bleed(gutter: Dp) = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, p.height) { p.place(-extra / 2, 0) }
}

// Tabla comparativa con scroll horizontal: una columna por anuncio; el valor
// ganador de cada fila (si el agente lo marcó) va en primary.
@Composable
fun ComparisonBlock(block: ChatBlock.Comparison) {
    val cs = MaterialTheme.colorScheme
    val label = 104.dp
    val col = 148.dp
    OutlinedCard(
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        block.title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp))
        }
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp)) {
            Row {
                Box(Modifier.width(label))
                block.listings.forEach { l ->
                    Column(Modifier.width(col).padding(end = 10.dp)) {
                        AsyncImage(
                            model = l.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1.4f).clip(MaterialTheme.shapes.medium)
                                .background(cs.surfaceContainerHighest),
                        )
                        Text(l.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, minLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            block.rows.forEach { row ->
                HorizontalDivider(Modifier.width(label + col * block.listings.size).padding(vertical = 8.dp), color = cs.outlineVariant)
                Row(verticalAlignment = Alignment.Top) {
                    Text(row.label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.width(label))
                    block.listings.indices.forEach { c ->
                        val win = row.best == c
                        Text(
                            row.values.getOrNull(c).orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (win) cs.primary else cs.onSurface,
                            fontWeight = if (win) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.width(col).padding(end = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

// Tabla resumen en el chat: primera columna fija y legible, el resto con
// scroll horizontal si no cabe; la fila recomendada en primaryContainer.
@Composable
fun TableBlock(block: ChatBlock.Table) {
    val cs = MaterialTheme.colorScheme
    val first = 128.dp
    val col = 92.dp
    OutlinedCard(
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        block.title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp))
        }
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 10.dp)) {
            TableRow(block.columns, first, col, header = true, highlighted = false)
            block.rows.forEachIndexed { i, row ->
                TableRow(row, first, col, header = false, highlighted = i == block.highlight)
            }
        }
        block.note?.let {
            Text(
                it, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, first: Dp, col: Dp, header: Boolean, highlighted: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(MaterialTheme.shapes.medium)
            .background(if (highlighted) cs.primaryContainer else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = if (header) 6.dp else 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        cells.forEachIndexed { i, c ->
            Text(
                c,
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                color = when {
                    header -> cs.onSurfaceVariant
                    highlighted -> cs.onPrimaryContainer
                    else -> cs.onSurface
                },
                fontWeight = if (highlighted || (i == 0 && !header)) FontWeight.SemiBold else FontWeight.Normal,
                // Una nota larga en una celda no debe estirar toda la fila.
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(if (i == 0) first else col).padding(end = 8.dp),
            )
        }
    }
}

// Fuentes que consultó el agente; tocar una la abre en el navegador.
@Composable
fun SourcesBlock(block: ChatBlock.Sources) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shown = if (expanded) block.items else block.items.take(VISIBLE_SOURCES)
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Text(stringResource(R.string.sources), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        shown.forEach { s ->
            val host = hostOf(s.url) ?: s.url
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { uri.openUri(s.url) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val reddit = host.endsWith("reddit.com")
                Surface(
                    color = if (reddit) cs.tertiaryContainer else cs.surfaceContainerHighest,
                    contentColor = if (reddit) cs.onTertiaryContainer else cs.onSurfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(host.first().uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(host, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        }
        if (!expanded && block.items.size > VISIBLE_SOURCES) TextButton(onClick = { expanded = true }) {
            Text(pluralStringResource(R.plurals.more_sources, block.items.size - VISIBLE_SOURCES, block.items.size - VISIBLE_SOURCES))
        }
    }
}

private const val VISIBLE_SOURCES = 3

// Entrada a la vista completa: no repite la recomendada, dice qué hay dentro.
// El degradado (tertiary → primary) significa "vista completa" en toda la app.
@Composable
fun ResultsEntry(block: ChatBlock.Results, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.background(Brush.linearGradient(listOf(cs.tertiaryContainer, cs.primaryContainer)))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                block.items.take(3).forEachIndexed { i, r ->
                    AsyncImage(
                        r.listing.imageUrl, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(start = (i * 22).dp).size(40.dp).clip(CircleShape)
                            .background(cs.surfaceContainerHighest),
                    )
                }
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    stringResource(R.string.results_open), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer,
                )
                Text(
                    resultsContents(block), style = MaterialTheme.typography.labelMedium, color = cs.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(color = cs.primary, contentColor = cs.onPrimary, shape = CircleShape, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) }
            }
        }
    }
}

@Composable
private fun resultsContents(b: ChatBlock.Results): String = listOfNotNull(
    b.sources.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.results_sources, it, it) },
    pluralStringResource(R.plurals.results_listings, b.items.size, b.items.size),
    stringResource(R.string.results_compare).takeIf { b.rows.isNotEmpty() },
).joinToString(" · ")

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
