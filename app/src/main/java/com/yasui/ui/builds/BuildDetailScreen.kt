package com.yasui.ui.builds

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.domain.Build
import com.yasui.domain.BuildItem
import com.yasui.domain.BuildKind
import com.yasui.domain.Pack
import com.yasui.domain.Slot
import com.yasui.domain.budgetStatus
import com.yasui.domain.changes
import com.yasui.domain.inUse
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney
import java.math.BigDecimal

// Detalle de un presupuesto (prototipo de Open Design): total y estado,
// pestañas Partes / Packs, alternativas plegables y "Deshacer".
// `onBack` null = pestaña de primer nivel (Guardados), sin flecha.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildDetailScreen(onBack: (() -> Unit)?, onOpenChat: () -> Unit = {}, vm: BuildDetailViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var menu by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val failedText = stringResource(R.string.build_edit_failed)
    val undoLabel = stringResource(R.string.undo)
    val undoText = s.undo?.let { undoMessage(it) }
    LaunchedEffect(s.failed) {
        if (s.failed) {
            snack.showSnackbar(failedText)
            vm.failedShown()
        }
    }
    LaunchedEffect(s.undo) {
        if (undoText != null) {
            val r = snack.showSnackbar(undoText, actionLabel = undoLabel)
            if (r == SnackbarResult.ActionPerformed) vm.undo() else vm.undoShown()
        }
    }
    val b = s.build
    val saved = b?.kind == BuildKind.SAVED
    if (saved) {
        SavedContent(s, snack, onRemove = vm::remove)
        return
    }
    YasuiScaffold(
        title = b?.name.orEmpty(),
        snack = snack,
        navigationIcon = onBack?.let { back -> { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } } },
        actions = {
            if (b != null) IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.build_options)) }
        },
    ) {
        when {
            s.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            b == null -> EmptyState(
                icon = Icons.Outlined.RequestQuote, title = stringResource(R.string.build_gone), body = "",
                modifier = Modifier.align(Alignment.Center),
            )
            else -> BuildDetailContent(b, s, onOpenChat, onApplyPack = vm::applyPack, onChoose = vm::choose, onRemove = vm::remove)
        }
    }
    if (menu) ModalBottomSheet(onDismissRequest = { menu = false }) {
        Column(Modifier.padding(bottom = 24.dp)) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.build_rename_limit)) },
                leadingContent = { Icon(Icons.Filled.Edit, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { menu = false; editing = true },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.build_delete), color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { menu = false; deleting = true },
            )
        }
    }
    if (editing && b != null) BudgetSheet(b, onDismiss = { editing = false }, onSave = { n, budget -> editing = false; vm.rename(n, budget) })
    if (deleting && b != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.build_delete_title)) },
        text = { Text(stringResource(R.string.build_delete_body, b.name)) },
        confirmButton = { TextButton(onClick = { deleting = false; vm.delete { onBack?.invoke() } }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun undoMessage(u: UndoNote): String = when (u) {
    is UndoNote.Chose -> stringResource(R.string.build_picked, u.slot, u.total?.let { formatMoney(it) }.orEmpty())
    is UndoNote.UsedPack -> stringResource(R.string.build_using_pack, u.pack, u.total?.let { formatMoney(it) }.orEmpty())
}

@Composable
private fun BuildDetailContent(
    b: Build,
    s: BuildDetailUiState,
    onOpenChat: () -> Unit,
    onApplyPack: (String) -> Unit,
    onChoose: (String, String) -> Unit,
    onRemove: (String, String) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.build_tab_parts)) })
            Tab(
                selected = tab == 1, onClick = { tab = 1 },
                text = { Text(stringResource(R.string.build_tab_packs) + if (b.packs.isEmpty()) "" else " (${b.packs.size})") },
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "total") {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
                    TotalHeader(b.total, b.budget)
                    Freshness(s, Modifier.padding(top = 8.dp))
                }
            }
            if (tab == 0) {
                if (b.slots.isEmpty()) item(key = "no-parts") {
                    EmptyWithChat(Icons.Outlined.Layers, R.string.build_no_parts_title, R.string.build_no_parts_body, onOpenChat)
                } else {
                    item(key = "parts-label") { SectionLabel(pluralStringResource(R.plurals.build_slots, b.slots.size, b.slots.size)) }
                    items(b.slots, key = { "slot-${it.name}" }) { slot -> PartCard(b, slot, onChoose, onRemove) }
                }
            } else {
                if (b.packs.isEmpty()) item(key = "no-packs") {
                    EmptyWithChat(Icons.Outlined.Layers, R.string.build_no_packs_title, R.string.build_no_packs_body, onOpenChat)
                } else {
                    item(key = "packs-label") { SectionLabel(stringResource(R.string.build_compare_packs)) }
                    items(b.packs, key = { "pack-${it.name}" }) { p -> PackCard(b, p, onApplyPack) }
                }
            }
        }
    }
}

@Composable
private fun EmptyWithChat(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, body: Int, onOpenChat: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyState(icon = icon, title = stringResource(title), body = stringResource(body))
        FilledTonalButton(onClick = onOpenChat) {
            Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(18.dp))
            Text(stringResource(R.string.open_chat), Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun Freshness(s: BuildDetailUiState, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val text = when {
        s.refreshing -> stringResource(R.string.build_refreshing)
        s.removed > 0 -> pluralStringResource(R.plurals.build_removed, s.removed, s.removed)
        s.stale -> stringResource(R.string.build_stale)
        else -> return
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = if (s.removed > 0) cs.tertiary else cs.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(containerColor = cs.surfaceContainerLow),
        border = BorderStroke(1.dp, cs.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

// Una parte: el elegido arriba y las alternativas plegadas con su diferencia.
@Composable
private fun PartCard(b: Build, slot: Slot, onChoose: (String, String) -> Unit, onRemove: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val cur = slot.pick ?: return
    val alts = slot.items.filter { it.itemId != cur.itemId }
    var open by rememberSaveable(slot.name) { mutableStateOf(false) }
    val pct = b.total?.amount?.takeIf { it.signum() > 0 }?.let { cur.total.amount.multiply(BigDecimal(100)).divide(it, 0, java.math.RoundingMode.HALF_UP).toInt() }
    SectionCard(Modifier.animateContentSize()) {
        Row {
            Text(
                slot.name.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                color = cs.primary, modifier = Modifier.weight(1f),
            )
            pct?.let { Text(stringResource(R.string.build_pct_total, it), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant) }
        }
        Row(Modifier.padding(top = 12.dp).clickable { uri.openUri(cur.url) }) {
            Thumb(cur.imageUrl, 64.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(cur.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    cur.score?.let { Tag(scoreText(it), ai = true) }
                    cur.condition?.let { Tag(it) }
                }
                cur.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatMoney(cur.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.build_shipping_incl), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = { uri.openUri(cur.url) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay), tint = cs.onSurfaceVariant) }
            IconButton(onClick = { onRemove(slot.name, cur.itemId) }) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.build_remove_item), tint = cs.onSurfaceVariant) }
        }
        if (alts.isNotEmpty()) {
            HorizontalDivider(color = cs.outlineVariant)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.build_alternatives, alts.size, alts.size),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Icon(Icons.Filled.ExpandMore, null, tint = cs.onSurfaceVariant, modifier = Modifier.rotate(if (open) 180f else 0f))
            }
            if (open) alts.forEachIndexed { i, a ->
                if (i > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                AltRow(a, cur, onChoose = { onChoose(slot.name, a.itemId) })
            }
        }
    }
}

@Composable
private fun AltRow(a: BuildItem, cur: BuildItem, onChoose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val delta = a.total.amount - cur.total.amount
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(a.condition, a.score?.let { scoreText(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(a.title, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            signedUsd(delta), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (delta.signum() < 0) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        OutlinedButton(onClick = onChoose) { Text(stringResource(R.string.build_choose)) }
    }
}

// Un pack: total, diferencia frente a lo actual y qué cambia.
@Composable
private fun PackCard(b: Build, p: Pack, onApply: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val total = b.total(p)
    val used = b.inUse(p)
    val diff = (total?.amount ?: BigDecimal.ZERO) - (b.total?.amount ?: BigDecimal.ZERO)
    SectionCard {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(total?.let { formatMoney(it) }.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Row {
            Text(
                if (used) stringResource(R.string.build_matches) else stringResource(R.string.build_vs_current, signedUsd(diff)),
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            if (b.budget != null) StatusLine(total, b.budget)
        }
        val changes = b.changes(p)
        if (changes.isNotEmpty()) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            changes.forEach { c ->
                Row {
                    Text(
                        "${c.slot} → ${c.item.condition ?: c.item.title}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(signedUsd(c.delta), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
            if (used) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = cs.primary)
                Text(stringResource(R.string.build_in_use), style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.padding(start = 4.dp))
            } else FilledTonalButton(onClick = { onApply(p.name) }) { Text(stringResource(R.string.build_use_pack)) }
        }
    }
}

// Guardados: lista simple de anuncios (las búsquedas en marcha llegan con las alertas).
@Composable
private fun SavedContent(s: BuildDetailUiState, snack: SnackbarHostState, onRemove: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val items = s.build?.items.orEmpty()
    YasuiScaffold(title = stringResource(R.string.builds_saved), snack = snack) {
        when {
            s.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            items.isEmpty() -> EmptyState(
                icon = Icons.Outlined.RequestQuote,
                title = stringResource(R.string.saved_empty_title),
                body = stringResource(R.string.builds_saved_empty),
                modifier = Modifier.align(Alignment.Center),
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "head") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Freshness(s, Modifier.padding(top = 4.dp))
                        SectionLabel(pluralStringResource(R.plurals.saved_count, items.size, items.size), Modifier.padding(top = 8.dp))
                    }
                }
                items(items, key = { it.itemId }) { i ->
                    SectionCard(Modifier.clickable { uri.openUri(i.url) }) {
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
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            IconButton(onClick = { uri.openUri(i.url) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay), tint = cs.onSurfaceVariant) }
                            IconButton(onClick = { onRemove(s.build!!.slots.first().name, i.itemId) }) {
                                Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.build_remove_item), tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
