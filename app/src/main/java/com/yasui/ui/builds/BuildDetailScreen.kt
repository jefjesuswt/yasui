package com.yasui.ui.builds

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.Build
import com.yasui.domain.BuildItem
import com.yasui.domain.BuildKind
import com.yasui.domain.Pack
import com.yasui.domain.Slot
import com.yasui.ui.chat.BudgetBar
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney

@Composable
// `onBack` null = pestaña de primer nivel (Guardados), sin flecha.
fun BuildDetailScreen(onBack: (() -> Unit)?, vm: BuildDetailViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val failedText = stringResource(R.string.build_edit_failed)
    LaunchedEffect(s.failed) {
        if (s.failed) {
            snack.showSnackbar(failedText)
            vm.failedShown()
        }
    }
    val b = s.build
    val saved = b?.kind == BuildKind.SAVED
    YasuiScaffold(
        title = if (saved) stringResource(R.string.builds_saved) else b?.name.orEmpty(),
        snack = snack,
        navigationIcon = onBack?.let { back -> { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } } },
        actions = {
            if (b != null && !saved) {
                IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.build_edit)) }
                IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
            }
        },
    ) {
        when {
            s.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            b == null -> Text(stringResource(R.string.build_gone), Modifier.align(Alignment.Center).padding(24.dp))
            else -> BuildDetailContent(b, s, onPack = vm::selectPack, onApplyPack = vm::applyPack, onChoose = vm::choose, onRemove = vm::remove)
        }
    }
    if (editing && b != null) EditDialog(b, onDismiss = { editing = false }, onSave = { n, budget -> editing = false; vm.rename(n, budget) })
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.build_delete_title)) },
        text = { Text(stringResource(R.string.build_delete_body)) },
        confirmButton = { TextButton(onClick = { deleting = false; vm.delete { onBack?.invoke() } }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuildDetailContent(
    b: Build,
    s: BuildDetailUiState,
    onPack: (String?) -> Unit,
    onApplyPack: (String) -> Unit,
    onChoose: (String, String) -> Unit,
    onRemove: (String, String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val saved = b.kind == BuildKind.SAVED
    val pack = b.packs.firstOrNull { it.name == s.pack }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "head") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!saved) {
                    val total = if (pack != null) b.total(pack) else b.total
                    Text(total?.let { formatMoney(it) } ?: "—", style = MaterialTheme.typography.headlineMedium)
                    BudgetBar(b)
                }
                Freshness(s)
                if (b.packs.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = pack == null, onClick = { onPack(null) }, label = { Text(stringResource(R.string.build_current)) })
                        b.packs.forEach { p ->
                            FilterChip(
                                selected = pack == p,
                                onClick = { onPack(p.name) },
                                label = { Text(p.name + (b.total(p)?.let { " · " + formatMoney(it) } ?: "")) },
                            )
                        }
                    }
                    if (pack != null) FilledTonalButton(onClick = { onApplyPack(pack.name) }) { Text(stringResource(R.string.build_use_pack)) }
                }
            }
        }
        b.slots.forEach { slot ->
            if (!saved) item(key = "label-${slot.name}") { SectionLabel(slot.name) }
            slot.items.forEach { i ->
                item(key = "${slot.name}-${i.itemId}") {
                    ItemRow(
                        i,
                        chosen = !saved && isChosen(slot, i, pack),
                        showChoice = !saved,
                        onChoose = { onChoose(slot.name, i.itemId) },
                        onRemove = { onRemove(slot.name, i.itemId) },
                    )
                }
            }
            if (saved && slot.items.isEmpty()) item(key = "empty") {
                Text(
                    stringResource(R.string.builds_saved_empty), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

// Con un pack resaltado se marcan sus elecciones; si no, las actuales.
private fun isChosen(slot: Slot, i: BuildItem, pack: Pack?): Boolean =
    (pack?.picks?.get(slot.name) ?: slot.pick?.itemId) == i.itemId

@Composable
private fun Freshness(s: BuildDetailUiState) {
    val cs = MaterialTheme.colorScheme
    val text = when {
        s.refreshing -> stringResource(R.string.build_refreshing)
        s.removed > 0 -> pluralStringResource(R.plurals.build_removed, s.removed, s.removed)
        s.stale -> stringResource(R.string.build_stale)
        else -> return
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = if (s.removed > 0) cs.tertiary else cs.onSurfaceVariant)
}

@Composable
private fun ItemRow(i: BuildItem, chosen: Boolean, showChoice: Boolean, onChoose: () -> Unit, onRemove: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    Row(
        Modifier.fillMaxWidth().clickable { uri.openUri(i.url) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showChoice) RadioButton(selected = chosen, onClick = onChoose)
        AsyncImage(
            i.imageUrl, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(cs.surfaceContainerHighest),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(i.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(formatMoney(i.total), i.condition).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
            )
            i.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        IconButton(onClick = { uri.openUri(i.url) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay)) }
        IconButton(onClick = onRemove) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.build_remove_item)) }
    }
}

@Composable
private fun EditDialog(b: Build, onDismiss: () -> Unit, onSave: (String, java.math.BigDecimal?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(b.name) }
    var budget by rememberSaveable { mutableStateOf(b.budget?.amount?.toPlainString().orEmpty()) }
    val budgetValue = budget.trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
    val budgetOk = budget.isBlank() || (budgetValue != null && budgetValue.signum() > 0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.build_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.build_name)) }, singleLine = true)
                OutlinedTextField(
                    budget, { budget = it },
                    label = { Text(stringResource(R.string.build_budget_usd)) },
                    singleLine = true, isError = !budgetOk,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, budgetValue) }, enabled = name.isNotBlank() && budgetOk) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
