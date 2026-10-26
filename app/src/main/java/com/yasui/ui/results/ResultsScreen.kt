package com.yasui.ui.results

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.ChatBlock
import com.yasui.domain.Metric
import com.yasui.domain.ResultItem
import com.yasui.domain.STALE_AFTER_MS
import com.yasui.ui.chat.SourcesBlock
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.ScoreBadge
import com.yasui.ui.common.ShippingLine
import com.yasui.ui.common.SpecBadges
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney
import com.yasui.ui.common.formatPercent
import java.util.Locale
import kotlinx.coroutines.launch

private enum class Section(val label: Int) {
    SUMMARY(R.string.results_tab_summary),
    RESEARCH(R.string.results_tab_research),
    LISTINGS(R.string.results_tab_listings),
    COMPARE(R.string.results_tab_compare),
}

// Vista completa para decidir: una sola lista que se lee de corrido y pestañas
// que saltan a cada sección (y se marcan al hacer scroll).
@Composable
fun ResultsScreen(onBack: () -> Unit, onAsk: () -> Unit, vm: ResultsViewModel = hiltViewModel()) {
    val open by vm.results.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val b = open?.block
    YasuiScaffold(
        title = b?.title ?: stringResource(R.string.results_open),
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        },
    ) {
        if (b == null) {
            EmptyState(icon = Icons.Filled.AutoAwesome, title = stringResource(R.string.results_none), body = "")
            return@YasuiScaffold
        }
        val sections = remember(b) {
            Section.entries.filter {
                when (it) {
                    Section.RESEARCH -> b.criteria.isNotEmpty() || b.candidates.isNotEmpty() || b.sources.isNotEmpty() || b.whyNotBest != null
                    Section.COMPARE -> b.rows.isNotEmpty()
                    else -> true
                }
            }
        }
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        // Índice del primer elemento de cada sección en la lista.
        val starts = remember(b, sort) { mutableMapOf<Section, Int>() }
        val current by remember(sections) {
            derivedStateOf { sections.lastOrNull { (starts[it] ?: Int.MAX_VALUE) <= list.firstVisibleItemIndex } ?: sections.first() }
        }
        val pricesAt = open?.pricesAt
        Column(Modifier.fillMaxSize()) {
            if (pricesAt != null && vm.now() - pricesAt > STALE_AFTER_MS) StaleBar(((vm.now() - pricesAt) / HOUR_MS).toInt())
            PrimaryScrollableTabRow(selectedTabIndex = sections.indexOf(current), edgePadding = 12.dp) {
                sections.forEach { s ->
                    Tab(
                        selected = s == current,
                        onClick = { scope.launch { list.animateScrollToItem(starts[s] ?: 0) } },
                        text = { Text(stringResource(s.label)) },
                    )
                }
            }
            LazyColumn(state = list, modifier = Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
                var index = 0
                fun LazyListScope.section(s: Section, content: LazyListScope.() -> Int) {
                    starts[s] = index
                    index += content()
                }
                sections.forEach { s ->
                    when (s) {
                        Section.SUMMARY -> section(s) { summary(b) }
                        Section.RESEARCH -> section(s) { research(b) }
                        Section.LISTINGS -> section(s) { listings(b, sort, vm::setSort) }
                        Section.COMPARE -> section(s) { compare(b) }
                    }
                }
                item {
                    FollowUps(b, onAsk = { vm.askAbout(); onAsk() })
                }
            }
        }
    }
}

@Composable
private fun StaleBar(hours: Int) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
            Text(
                pluralStringResource(R.plurals.prices_stale, hours, hours), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

// ---------- Resumen ----------

private fun LazyListScope.summary(b: ChatBlock.Results): Int {
    item { Verdict(b) }
    val plotted = b.items.filter { it.metric != null && it.score != null }
    if (b.metric != null && plotted.size >= 2) {
        item { SectionTitle(stringResource(R.string.results_chart_value)) }
        item { ValueChart(plotted, b.metric, recommended = b.items.first().listing.itemId) }
        return 3
    }
    return 1
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Verdict(b: ChatBlock.Results) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val best = b.items.first()
    val l = best.listing
    Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.background(Brush.verticalGradient(listOf(cs.tertiaryContainer, cs.primaryContainer))).padding(16.dp)
        ) {
            Box {
                AsyncImage(
                    l.imageUrl, l.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(MaterialTheme.shapes.large)
                        .background(cs.surfaceContainerHighest),
                )
                Surface(
                    color = cs.primary, contentColor = cs.onPrimary, shape = MaterialTheme.shapes.small,
                    modifier = Modifier.padding(10.dp),
                ) {
                    Text(
                        stringResource(R.string.best_pick), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                best.score?.let { s ->
                    Surface(
                        color = cs.primary, contentColor = cs.onPrimary, shape = MaterialShapes.Cookie12Sided.toShape(),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).size(64.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(String.format(Locale.US, "%.1f", s.rating), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Jev", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.results_verdict).uppercase(), style = MaterialTheme.typography.labelMedium,
                color = cs.onPrimaryContainer.copy(alpha = 0.8f), modifier = Modifier.padding(top = 14.dp),
            )
            Text(l.title, style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
                Text(formatMoney(l.total ?: l.price), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer)
                ShippingLine(l, Modifier.padding(start = 8.dp, bottom = 4.dp))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                metricText(best, b.metric)?.let { MetricChip(it) }
                SpecBadges(l, best.score, withCpu = false)
                l.seller.feedbackPercent?.let { Pill(stringResource(R.string.seller_feedback, formatPercent(it))) }
            }
            if (b.verdict.isNotBlank()) Text(
                b.verdict, style = MaterialTheme.typography.bodyLarge, color = cs.onPrimaryContainer,
                modifier = Modifier.padding(top = 12.dp),
            )
            Button(onClick = { uri.openUri(l.url) }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                Text(stringResource(R.string.open_in_ebay), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

// ---------- Investigación ----------

private fun LazyListScope.research(b: ChatBlock.Results): Int {
    var n = 0
    item { SectionTitle(stringResource(R.string.results_understood)) }; n++
    item { Criteria(b) }; n++
    if (b.candidates.isNotEmpty()) {
        item { SectionTitle(stringResource(R.string.results_candidates)) }; n++
        item { CandidateBars(b) }; n++
    }
    b.whyNotBest?.let { why ->
        item { WhyNotBest(why) }; n++
    }
    if (b.sources.isNotEmpty()) {
        item { Box(Modifier.padding(top = 16.dp)) { SourcesBlock(ChatBlock.Sources(b.sources)) } }; n++
    }
    return n
}

@Composable
private fun Criteria(b: ChatBlock.Results) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (b.criteria.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            b.criteria.forEach { Pill(it, outlined = true) }
        }
        b.metric?.let { m ->
            Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(stringResource(R.string.results_metric, m.name), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(if (m.lowerIsBetter) R.string.results_lower_better else R.string.results_higher_better),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

// Una barra por modelo, proporcional a la métrica; la mejor en tertiary y las
// descartadas en contorno con su motivo.
@Composable
private fun CandidateBars(b: ChatBlock.Results) {
    val cs = MaterialTheme.colorScheme
    val lower = b.metric?.lowerIsBetter ?: true
    val values = b.candidates.mapNotNull { it.metric }
    val max = values.maxOrNull() ?: 0.0
    val best = b.candidates.filterNot { it.rejected }.mapNotNull { it.metric }.let { if (lower) it.minOrNull() else it.maxOrNull() }
    OutlinedCard(shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            b.candidates.forEach { c ->
                val isBest = c.metric != null && c.metric == best && !c.rejected
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(112.dp)) {
                            Text(
                                c.model, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (isBest) cs.tertiary else cs.onSurface,
                            )
                            Text(c.detail, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.weight(1f).height(10.dp)) {
                            val frac = if (max > 0 && c.metric != null) (c.metric / max).toFloat().coerceIn(0.04f, 1f) else 0f
                            val bar = Modifier.fillMaxWidth(frac).height(10.dp).clip(CircleShape)
                            Box(
                                when {
                                    c.rejected -> bar.border(1.dp, cs.outline, CircleShape)
                                    isBest -> bar.background(cs.tertiary)
                                    else -> bar.background(cs.secondaryContainer)
                                }
                            )
                        }
                        Text(
                            c.metric?.let { formatMetric(it, b.metric) } ?: c.typicalTotal.orEmpty(),
                            style = MaterialTheme.typography.labelLarge, fontWeight = if (isBest) FontWeight.Bold else FontWeight.Normal,
                            color = if (isBest) cs.tertiary else cs.onSurface,
                            modifier = Modifier.padding(start = 10.dp).width(64.dp),
                        )
                    }
                    if (c.rejected && c.note != null) Text(
                        c.note, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(start = 112.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WhyNotBest(text: String) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        Row(Modifier.padding(14.dp)) {
            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(20.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text(stringResource(R.string.results_why_not_best), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

// ---------- Anuncios ----------

private fun LazyListScope.listings(b: ChatBlock.Results, sort: ItemSort, onSort: (ItemSort) -> Unit): Int {
    item { SectionTitle(stringResource(R.string.results_tab_listings)) }
    item { SortRow(sort, hasMetric = b.metric != null, onSort = onSort) }
    val ordered = sortItems(b.items, sort, b.metric?.lowerIsBetter ?: true)
    val recommended = b.items.first().listing.itemId
    ordered.forEachIndexed { i, r ->
        item(key = "item-${r.listing.itemId}") { RankedItem(i + 1, r, b.metric, recommended = r.listing.itemId == recommended) }
    }
    return 2 + ordered.size
}

@Composable
private fun SortRow(sort: ItemSort, hasMetric: Boolean, onSort: (ItemSort) -> Unit) {
    val options = ItemSort.entries.filter { it != ItemSort.METRIC || hasMetric }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        options.forEachIndexed { i, s ->
            SegmentedButton(
                selected = s == sort,
                onClick = { onSort(s) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = {
                    Text(
                        stringResource(
                            when (s) {
                                ItemSort.SCORE -> R.string.results_sort_score
                                ItemSort.METRIC -> R.string.results_sort_metric
                                ItemSort.TOTAL -> R.string.results_sort_total
                            }
                        )
                    )
                },
            )
        }
    }
}

@Composable
private fun RankedItem(rank: Int, r: ResultItem, metric: Metric?, recommended: Boolean) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val l = r.listing
    OutlinedCard(
        onClick = { uri.openUri(l.url) },
        shape = MaterialTheme.shapes.extraLarge,
        border = if (recommended) BorderStroke(2.dp, cs.primary) else BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box {
                AsyncImage(
                    l.imageUrl, l.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(88.dp).clip(MaterialTheme.shapes.large).background(cs.surfaceContainerHighest),
                )
                Surface(color = cs.surface, shape = CircleShape, modifier = Modifier.padding(6.dp).size(24.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("$rank", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                }
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(l.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    r.score?.let { ScoreBadge(it, Modifier.padding(start = 8.dp)) }
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    Text(formatMoney(l.total ?: l.price), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    ShippingLine(l, Modifier.padding(start = 6.dp, bottom = 3.dp))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    metricText(r, metric)?.let { MetricChip(it) }
                    SpecBadges(l, r.score, withCpu = false)
                }
                if (r.pros.isNotEmpty() || r.cons.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = cs.outlineVariant)
                    r.pros.forEach { ProCon(it, pro = true) }
                    r.cons.forEach { ProCon(it, pro = false) }
                }
            }
        }
    }
}

@Composable
private fun ProCon(text: String, pro: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 2.dp)) {
        Icon(
            if (pro) Icons.Filled.Check else Icons.Filled.Remove, null,
            Modifier.padding(top = 2.dp).size(14.dp), tint = if (pro) cs.primary else cs.tertiary,
        )
        Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

// ---------- Comparar ----------

private fun LazyListScope.compare(b: ChatBlock.Results): Int {
    item { SectionTitle(stringResource(R.string.results_tab_compare)) }
    item { CompareTable(b) }
    return 2
}

@Composable
private fun CompareTable(b: ChatBlock.Results) {
    val cs = MaterialTheme.colorScheme
    val listings = b.compareIds.mapNotNull { id -> b.items.firstOrNull { it.listing.itemId == id }?.listing }
    if (listings.size < 2) return
    val wins = listings.indices.map { c -> b.rows.count { it.best == c } }
    OutlinedCard(shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row {
                Box(Modifier.width(LABEL_W))
                listings.forEachIndexed { i, l ->
                    Column(Modifier.weight(1f).padding(end = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(
                            l.imageUrl, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(cs.surfaceContainerHighest),
                        )
                        Text(
                            l.title, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            pluralStringResource(R.plurals.results_rows_won, wins[i], wins[i]), style = MaterialTheme.typography.labelSmall,
                            color = if (wins[i] == wins.max()) cs.primary else cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            b.rows.forEach { row ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = cs.outlineVariant)
                Row(verticalAlignment = Alignment.Top) {
                    Text(row.label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.width(LABEL_W))
                    listings.indices.forEach { c ->
                        val win = row.best == c
                        Text(
                            row.values.getOrNull(c).orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (win) cs.primary else cs.onSurface,
                            fontWeight = if (win) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private val LABEL_W = 84.dp

// ---------- Pie ----------

@Composable
private fun FollowUps(b: ChatBlock.Results, onAsk: () -> Unit) {
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (b.followUps.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            b.followUps.forEach { q -> SuggestionChip(onClick = onAsk, label = { Text(q) }) }
        }
        FilledTonalButton(onClick = onAsk, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
            Text(stringResource(R.string.results_ask), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

// ---------- Piezas ----------

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 24.dp, bottom = 10.dp),
    )
}

@Composable
private fun Pill(text: String, outlined: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = if (outlined) cs.surface else cs.secondaryContainer,
        contentColor = if (outlined) cs.onSurface else cs.onSecondaryContainer,
        border = if (outlined) BorderStroke(1.dp, cs.outlineVariant) else null,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun MetricChip(text: String) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

private fun metricText(r: ResultItem, m: Metric?): String? = r.metric?.let { formatMetric(it, m) }

fun formatMetric(v: Double, m: Metric?): String {
    val n = if (v >= 100) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
    val unit = m?.unit.orEmpty()
    return when {
        unit.startsWith("$") -> "$$n${unit.removePrefix("$")}"
        unit.isEmpty() -> n
        else -> "$n $unit"
    }
}

private const val HOUR_MS = 60 * 60 * 1000L
