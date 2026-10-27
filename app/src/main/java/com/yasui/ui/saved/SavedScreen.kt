package com.yasui.ui.saved

import android.text.format.DateUtils
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.domain.BuildItem
import com.yasui.domain.Hunt
import com.yasui.domain.HuntRule
import com.yasui.domain.isStale
import com.yasui.ui.builds.Tag
import com.yasui.ui.builds.Thumb
import com.yasui.ui.builds.scoreText
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney

// Pestaña Guardados (prototipo de Open Design): búsquedas en marcha arriba y
// anuncios guardados debajo. Sin historial de precios (ADR 0005).
@Composable
fun SavedScreen(onOpenHunt: (String) -> Unit, vm: SavedViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val result = s.runResult?.let { r ->
        when (r) {
            is RunResult.Found -> pluralStringResource(R.plurals.hunts_found, r.count, r.count)
            is RunResult.Nothing -> pluralStringResource(R.plurals.hunts_nothing, r.checked, r.checked)
            RunResult.Full -> stringResource(R.string.hunts_full)
        }
    }
    LaunchedEffect(s.runResult) {
        if (result != null) {
            snack.showSnackbar(result)
            vm.resultShown()
        }
    }
    YasuiScaffold(title = stringResource(R.string.builds_saved), snack = snack) {
        val hunts = s.hunts
        val items = s.items
        if (hunts == null || items == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
            return@YasuiScaffold
        }
        if (hunts.isEmpty() && items.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.Bookmarks,
                title = stringResource(R.string.saved_empty_title),
                body = stringResource(R.string.saved_empty_body),
                modifier = Modifier.align(Alignment.Center),
            )
            return@YasuiScaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hunts.isNotEmpty()) {
                item(key = "strip") { HuntStrip(hunts, s.now, s.running, vm::runNow) }
                item(key = "hunts-label") { SectionLabel(pluralStringResource(R.plurals.hunts_count, hunts.size, hunts.size)) }
                // Ofertas primero, pausadas al final.
                items(hunts.sortedWith(compareByDescending<Hunt> { it.lastMatch != null && !it.paused }.thenBy { it.paused }), key = { it.id }) { h ->
                    HuntCard(h, s.now, onPause = { vm.togglePause(h.id) }, onEdit = { onOpenHunt(h.id) })
                }
            }
            if (items.isNotEmpty()) {
                item(key = "items-label") { SectionLabel(pluralStringResource(R.plurals.saved_count, items.size, items.size)) }
                items(items, key = { "item-${it.itemId}" }) { i ->
                    SavedItemCard(i, onHunt = { vm.huntFrom(i, onOpenHunt) }, onRemove = { vm.removeItem(i.itemId) })
                }
            }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(containerColor = cs.surfaceContainerLow),
        border = BorderStroke(1.dp, cs.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

// "N búsquedas en marcha · próxima en X", con un pulso mientras hay activas.
@Composable
private fun HuntStrip(hunts: List<Hunt>, now: Long, running: Boolean, onRun: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val active = hunts.filterNot { it.paused }
    val next = active.minByOrNull { it.nextRunAt ?: Long.MAX_VALUE }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (active.isNotEmpty()) {
                    val t = rememberInfiniteTransition("pulse")
                    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Restart), "p")
                    Box(Modifier.size(40.dp).scale(0.9f + 0.35f * p).border(2.dp, cs.primary.copy(alpha = 0.6f * (1 - p)), CircleShape))
                }
                Box(Modifier.size(40.dp).background(cs.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Radar, null, Modifier.size(20.dp), tint = cs.onSecondaryContainer)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(pluralStringResource(R.plurals.hunts_running, active.size, active.size), fontWeight = FontWeight.SemiBold)
                Text(
                    next?.nextRunAt?.let { stringResource(R.string.hunts_next, relative(it, now), next.name) } ?: stringResource(R.string.hunts_all_paused),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else TextButton(onClick = onRun, enabled = active.isNotEmpty()) { Text(stringResource(R.string.hunts_run_now)) }
        }
    }
}

@Composable
private fun relative(at: Long, now: Long): String = DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HuntCard(h: Hunt, now: Long, onPause: () -> Unit, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val m = h.lastMatch
    val deal = m != null && !h.paused
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when { h.paused -> Icons.Filled.Pause; deal -> Icons.Filled.Bolt; else -> Icons.Filled.Radar },
                null, Modifier.size(16.dp), tint = if (deal) cs.primary else cs.onSurfaceVariant,
            )
            Text(
                stringResource(when { h.paused -> R.string.hunt_paused; deal -> R.string.hunt_deal; else -> R.string.hunt_hunting }).uppercase(),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                color = if (deal) cs.primary else cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp),
            )
        }
        Text(h.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Text(ruleText(h.rule), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        if (m != null) Surface(
            onClick = { uri.openUri(m.url) },
            color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(m.imageUrl, 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(formatMoney(m.total), fontWeight = FontWeight.SemiBold)
                    Text(
                        listOfNotNull(m.condition, m.score?.let { "Jev " + scoreText(it) }, relative(m.foundAt, now)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    // Pasadas 6 h se dice la antigüedad (licencia de eBay).
                    if (m.isStale(now)) Text(stringResource(R.string.hunt_match_stale), style = MaterialTheme.typography.labelSmall)
                }
                Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay), Modifier.size(20.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Schedule, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
            Text(
                if (h.paused) stringResource(R.string.hunt_meta_paused)
                else stringResource(R.string.hunt_meta, h.everyHours, h.nextRunAt?.let { relative(it, now) }.orEmpty()),
                style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 6.dp),
            )
            OutlinedIconToggleButton(checked = h.paused, onCheckedChange = { onPause() }) {
                Icon(if (h.paused) Icons.Filled.Radar else Icons.Filled.Pause, stringResource(if (h.paused) R.string.hunt_resume else R.string.hunt_pause), Modifier.size(18.dp))
            }
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, stringResource(R.string.hunt_settings), Modifier.size(18.dp)) }
        }
    }
}

@Composable
fun ruleText(r: HuntRule): String = when (r) {
    is HuntRule.AtOrBelow -> stringResource(R.string.hunt_rule_price_short, formatMoney(r.price))
    is HuntRule.MinScore -> stringResource(R.string.hunt_rule_score_short, scoreText(r.rating))
    is HuntRule.CheaperThan -> stringResource(R.string.hunt_rule_cheaper_short, r.percent)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedItemCard(i: BuildItem, onHunt: () -> Unit, onRemove: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    Card(Modifier.clickable { uri.openUri(i.url) }) {
        Row {
            Thumb(i.imageUrl, 72.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(i.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatMoney(i.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    i.score?.let { Tag(scoreText(it), ai = true) }
                    i.condition?.let { Tag(it) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onHunt) {
                Icon(Icons.Filled.Radar, null, Modifier.size(18.dp))
                Text(stringResource(R.string.hunt_this), Modifier.padding(start = 6.dp))
            }
            IconButton(onClick = { uri.openUri(i.url) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay), tint = cs.onSurfaceVariant) }
            IconButton(onClick = onRemove) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.build_remove_item), tint = cs.onSurfaceVariant) }
        }
    }
}
