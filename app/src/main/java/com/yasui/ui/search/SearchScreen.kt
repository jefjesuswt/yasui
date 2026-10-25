package com.yasui.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.domain.ApiError
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.SearchSort
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.ListingCard
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.settings.errorText
import java.math.BigDecimal

@Composable
fun SearchScreen(onOpenSettings: () -> Unit, vm: SearchViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val res = LocalResources.current
    LaunchedEffect(vm) {
        vm.oneShot.collect { e ->
            val text = when (e) {
                is SearchEvent.Attached -> res.getQuantityString(R.plurals.attached_to_chat, e.total, e.added, e.total)
                is SearchEvent.ScoreFailed -> res.getString(R.string.score_failed)
            }
            snack.showSnackbar(text)
        }
    }
    SearchContent(state, vm, snack, onOpenSettings)
}

@Composable
private fun SearchContent(s: SearchUiState, vm: SearchViewModel, snack: SnackbarHostState, onOpenSettings: () -> Unit) {
    val uri = LocalUriHandler.current
    val focus = LocalFocusManager.current
    BackHandler(enabled = s.selecting) { vm.clearSelection() }

    YasuiScaffold(
        title = if (s.selecting) pluralStringResource(R.plurals.selected_count, s.selection.size, s.selection.size)
        else stringResource(R.string.app_name),
        titleContent = if (s.selecting) null else {
            {
                SearchField(vm.text, vm::onText) {
                    focus.clearFocus()
                    vm.submit()
                }
            }
        },
        snack = snack,
        navigationIcon = if (s.selecting) {
            { IconButton(onClick = vm::clearSelection) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) } }
        } else null,
        actions = {
            if (s.selecting) {
                IconButton(onClick = vm::sendSelectionToChat) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.action_send_to_chat))
                }
            } else if (s.results is Results.Loaded) {
                ScoreAction(s, vm)
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            FiltersRow(s, vm)
            (s.source as? Source.Similar)?.let { src ->
                InputChip(
                    selected = true,
                    onClick = vm::backToText,
                    label = { Text(stringResource(R.string.similar_to, src.to.title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.ImageSearch, null, Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.close), Modifier.size(18.dp)) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            AnimatedVisibility(s.scoring.running) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            Box(Modifier.weight(1f)) {
                when (val r = s.results) {
                    Results.Idle -> EmptyState(
                        icon = Icons.Filled.Search,
                        title = stringResource(R.string.search_empty_title),
                        body = stringResource(R.string.search_empty_body),
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Results.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    is Results.Failed -> ErrorState(r.error, vm::retry, onOpenSettings, Modifier.align(Alignment.Center))
                    is Results.Loaded -> if (r.listings.isEmpty()) EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.no_results_title),
                        body = stringResource(R.string.no_results_body),
                        actionLabel = if (s.filters.active > 0) stringResource(R.string.clear_filters) else null,
                        onAction = vm::clearFilters,
                        modifier = Modifier.align(Alignment.Center),
                    ) else ResultsList(s, r, vm, onOpen = { uri.openUri(it.url) })
                }
            }
        }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, onSubmit: () -> Unit) {
    TextField(
        value = text,
        onValueChange = onText,
        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = if (text.isNotEmpty()) {
            { IconButton(onClick = { onText("") }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }
        } else null,
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
    )
}

// Puntuar con IA lo cargado; con puntajes ya, el menú ordena u oculta.
@Composable
private fun ScoreAction(s: SearchUiState, vm: SearchViewModel) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { if (s.scoring.scores.isEmpty()) vm.scoreLoaded() else menu = true }, enabled = !s.scoring.running) {
            BadgedBox(badge = { if (s.scoring.scores.isNotEmpty() && s.unscored > 0) Badge { Text("${s.unscored}") } }) {
                Icon(Icons.Filled.AutoAwesome, stringResource(R.string.action_score))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (s.unscored > 0) DropdownMenuItem(
                text = { Text(pluralStringResource(R.plurals.score_more, s.unscored, s.unscored)) },
                onClick = { menu = false; vm.scoreLoaded() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sort_by_score)) },
                trailingIcon = { if (s.scoring.sortByScore) Icon(Icons.Filled.Check, null) },
                onClick = { menu = false; vm.toggleSortByScore() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.hide_irrelevant)) },
                trailingIcon = { if (s.scoring.hideIrrelevant) Icon(Icons.Filled.Check, null) },
                onClick = { menu = false; vm.toggleHideIrrelevant() },
            )
        }
    }
}

@Composable
private fun FiltersRow(s: SearchUiState, vm: SearchViewModel) {
    val f = s.filters
    var sortMenu by remember { mutableStateOf(false) }
    var priceDlg by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            FilterChip(
                selected = f.sort != SearchSort.BEST_MATCH,
                onClick = { sortMenu = true },
                label = { Text(stringResource(f.sort.label)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp)) },
            )
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                SearchSort.entries.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(stringResource(o.label)) },
                        trailingIcon = { if (o == f.sort) Icon(Icons.Filled.Check, null) },
                        onClick = { sortMenu = false; vm.setSort(o) },
                    )
                }
            }
        }
        FilterChip(
            selected = f.priceMin != null || f.priceMax != null,
            onClick = { priceDlg = true },
            label = { Text(priceLabel(f.priceMin, f.priceMax)) },
        )
        listOf(ConditionGroup.NEW, ConditionGroup.REFURBISHED, ConditionGroup.USED).forEach { c ->
            Chip(c in f.conditions, stringResource(c.label)) { vm.toggleCondition(c) }
        }
        Chip(f.buyNowOnly, stringResource(R.string.filter_buy_now), vm::toggleBuyNow)
        Chip(f.freeShipping, stringResource(R.string.filter_free_shipping), vm::toggleFreeShipping)
    }
    if (priceDlg) PriceDialog(f.priceMin, f.priceMax, onDismiss = { priceDlg = false }) { min, max ->
        priceDlg = false
        vm.setPrice(min, max)
    }
}

@Composable
private fun Chip(selected: Boolean, label: String, onClick: () -> Unit) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label) },
    leadingIcon = if (selected) { { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) } } else null,
)

@Composable
private fun ResultsList(s: SearchUiState, r: Results.Loaded, vm: SearchViewModel, onOpen: (Listing) -> Unit) {
    val list = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 >= list.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(nearEnd, r.listings.size) { if (nearEnd) vm.loadMore() }
    val visible = s.visible
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header") { ResultsHeader(s, r) }
        items(visible, key = { it.itemId }) { l ->
            val selected = l.itemId in s.selection
            ListingCard(
                listing = l,
                score = s.scoring.scores[l.itemId],
                selected = selected,
                onClick = { if (s.selecting) vm.toggleSelect(l.itemId) else onOpen(l) },
                onLongClick = { vm.toggleSelect(l.itemId) },
                onSimilar = if (s.selecting) null else { { vm.similar(l) } },
                onAsk = if (s.selecting) null else { { vm.askAgent(l) } },
                onOpen = if (s.selecting) null else { { onOpen(l) } },
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "footer") {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                when {
                    r.loadingMore -> CircularProgressIndicator(Modifier.size(24.dp))
                    r.moreError != null -> TextButton(onClick = vm::loadMore) {
                        Text(stringResource(R.string.load_more_failed, errorText(r.moreError)))
                    }
                    r.endReached && visible.isNotEmpty() -> Text(
                        stringResource(R.string.end_of_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultsHeader(s: SearchUiState, r: Results.Loaded) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(
            if (s.source is Source.Similar) pluralStringResource(R.plurals.similar_count, r.total, r.total)
            else pluralStringResource(R.plurals.results_count, r.total, r.total),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            if (s.courierZip.isNotBlank()) stringResource(R.string.prices_to_zip, s.courierZip)
            else stringResource(R.string.prices_no_zip),
            style = MaterialTheme.typography.bodySmall,
            color = if (s.courierZip.isNotBlank()) cs.onSurfaceVariant else cs.error,
        )
        if (s.scoring.scores.isEmpty() && !s.scoring.running) Text(
            stringResource(R.string.score_hint),
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorState(e: ApiError, onRetry: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier) {
    val needsSettings = e == ApiError.NotConfigured || e == ApiError.InvalidCredentials
    EmptyState(
        icon = if (e is ApiError.Network) Icons.Filled.WifiOff else Icons.Filled.Settings,
        title = stringResource(if (needsSettings) R.string.error_keys_title else R.string.error_search_title),
        body = errorText(e),
        actionLabel = stringResource(if (needsSettings) R.string.open_settings else R.string.retry),
        onAction = if (needsSettings) onOpenSettings else onRetry,
        modifier = modifier,
    )
}

@Composable
private fun PriceDialog(min: BigDecimal?, max: BigDecimal?, onDismiss: () -> Unit, onApply: (BigDecimal?, BigDecimal?) -> Unit) {
    var lo by rememberSaveable { mutableStateOf(min?.toPlainString().orEmpty()) }
    var hi by rememberSaveable { mutableStateOf(max?.toPlainString().orEmpty()) }
    val loV = lo.toBigDecimalOrNull()
    val hiV = hi.toBigDecimalOrNull()
    val invalid = loV != null && hiV != null && loV > hiV
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_price_title)) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(lo, R.string.price_min) { v: String -> lo = v },
                    Triple(hi, R.string.price_max) { v: String -> hi = v },
                ).forEach { (v, label, set) ->
                    OutlinedTextField(
                        value = v,
                        onValueChange = { set(it.filter { c -> c.isDigit() || c == '.' }) },
                        label = { Text(stringResource(label)) },
                        prefix = { Text("$") },
                        singleLine = true,
                        isError = invalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(loV, hiV) }, enabled = !invalid) { Text(stringResource(R.string.apply)) } },
        dismissButton = {
            Row {
                OutlinedButton(onClick = { onApply(null, null) }) { Text(stringResource(R.string.clear)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun priceLabel(min: BigDecimal?, max: BigDecimal?): String = when {
    min != null && max != null -> "$${min.toPlainString()} - $${max.toPlainString()}"
    min != null -> stringResource(R.string.price_from, min.toPlainString())
    max != null -> stringResource(R.string.price_up_to, max.toPlainString())
    else -> stringResource(R.string.filter_price)
}

private val SearchSort.label: Int
    get() = when (this) {
        SearchSort.BEST_MATCH -> R.string.sort_best_match
        SearchSort.TOTAL_ASC -> R.string.sort_total_asc
        SearchSort.TOTAL_DESC -> R.string.sort_total_desc
        SearchSort.NEWLY_LISTED -> R.string.sort_newly_listed
        SearchSort.ENDING_SOONEST -> R.string.sort_ending_soonest
    }

private val ConditionGroup.label: Int
    get() = when (this) {
        ConditionGroup.NEW -> R.string.condition_new
        ConditionGroup.REFURBISHED -> R.string.condition_refurbished
        ConditionGroup.USED -> R.string.condition_used
        ConditionGroup.FOR_PARTS -> R.string.condition_for_parts
    }
