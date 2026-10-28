package com.yasui.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.yasui.ui.common.formatMoney
import com.yasui.domain.Build
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.Button
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.ui.WidgetOpen
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.flow.Flow
import com.yasui.domain.goodPrices
import com.yasui.data.matchRecent
import com.yasui.domain.ApiError
import com.yasui.domain.CatalogLayout
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.SearchSort
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.ListingCard
import com.yasui.ui.common.ListingRow
import com.yasui.ui.common.YasuiTopBar
import com.yasui.ui.common.errorText
import java.math.BigDecimal
import kotlinx.coroutines.launch

// Catálogo: solo buscar y juntar productos (sin IA). Lo que se manda al chat
// lo procesa el agente. Filtros arriba; el FAB abre la búsqueda a pantalla
// completa con el historial.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onOpenSettings: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenBuild: (String) -> Unit,
    onOpenHunt: (String) -> Unit,
    onOpenListing: (String) -> Unit,
    photoAsk: WidgetOpen? = null,
    onPhotoAsked: () -> Unit = {},
    vm: SearchViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val res = LocalResources.current
    val uri = LocalUriHandler.current
    val bar = rememberSearchBarState()
    val scope = rememberCoroutineScope()
    SearchEvents(vm.oneShot, snack, onOpenChat, onOpenSaved, onOpenBuild, onOpenHunt)
    // Buscar por foto: cámara o galería del sistema, sin permisos.
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { scope.launch { bar.animateToCollapsed() }; vm.searchPhoto(it) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) { scope.launch { bar.animateToCollapsed() }; vm.searchCameraPhoto() }
    }
    val photo = PhotoPick(
        onCamera = { camera.launch(vm.cameraUri()) },
        onGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
    // Los botones de foto del widget "Pregúntale a Yasui".
    LaunchedEffect(photoAsk) {
        when (photoAsk) {
            WidgetOpen.CAMERA -> photo.onCamera()
            WidgetOpen.GALLERY -> photo.onGallery()
            else -> return@LaunchedEffect
        }
        onPhotoAsked()
    }
    val focus = LocalFocusManager.current
    // Anuncio para la hoja "Agregar a presupuesto" (por id: sobrevive a rotar mientras siga en los resultados).
    var budgetFor by rememberSaveable { mutableStateOf<String?>(null) }
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val search: (String) -> Unit = { q ->
        vm.search(q)
        focus.clearFocus()
        scope.launch { bar.animateToCollapsed() }
    }
    BackHandler(enabled = s.selecting) { vm.clearSelection() }
    val grid = rememberLazyGridState()
    val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (s.selecting) SelectionBar(s.selection.size, vm::clearSelection, vm::sendSelectionToChat)
            else if (s.results != Results.Idle) FiltersRow(s, vm)
            (s.source as? Source.Photo)?.let { src ->
                InputChip(
                    selected = true,
                    onClick = vm::backToText,
                    label = { Text(stringResource(R.string.photo_search)) },
                    leadingIcon = {
                        AsyncImage(src.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(MaterialTheme.shapes.extraSmall))
                    },
                    trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.close), Modifier.size(18.dp)) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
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
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val r = s.results) {
                    Results.Idle -> CatalogHome(
                        showcase = s.showcase,
                        recent = s.recent,
                        courierZip = s.courierZip,
                        now = s.now,
                        onOpenSearch = { scope.launch { bar.animateToExpanded() } },
                        photo = photo,
                        onSearch = search,
                        onOpen = { onOpenListing(it.itemId) },
                        onOpenSaved = onOpenSaved,
                        onOpenBudgets = onOpenBudgets,
                        onAskYasui = onOpenChat,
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
                    ) else ResultsGrid(
                        s, r, vm, grid, onOpen = { uri.openUri(it.url) }, onDetail = { onOpenListing(it.itemId) },
                        onBudgetFor = { vm.loadBudgets(); budgetFor = it.itemId },
                    )
                }
            }
        }

        // FAB como en Nimbo: abre la búsqueda a pantalla completa. Encogido
        // al hacer scroll; oculto mientras se elige qué mandar al chat.
        // En la vitrina el buscador grande hace de FAB.
        AnimatedVisibility(
            visible = !s.selecting && s.results != Results.Idle,
            enter = scaleIn(),
            exit = scaleOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) {
            ExtendedFloatingActionButton(
                onClick = { scope.launch { bar.animateToExpanded() } },
                expanded = !scrolled,
                icon = { Icon(Icons.Filled.Search, null) },
                text = { Text(stringResource(R.string.action_search)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        budgetFor?.let { id ->
            val l = (s.results as? Results.Loaded)?.listings?.firstOrNull { it.itemId == id }
            if (l == null) budgetFor = null
            else AddToBudgetSheet(budgets, onDismiss = { budgetFor = null }, onAdd = { b, slot -> budgetFor = null; vm.addToBudget(l, b, slot) })
        }
        ExpandedFullScreenSearchBar(state = bar, inputField = { QueryField(vm, bar, search, photo) }) {
            RecentList(
                recent = matchRecent(s.recent, vm.query.text.toString()),
                typed = vm.query.text.toString(),
                onPick = search,
                onForget = { vm.forgetRecent(it) },
                onClear = { vm.clearRecent() },
            )
        }
        SnackbarHost(snack, Modifier.align(Alignment.TopCenter).padding(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueryField(vm: SearchViewModel, bar: SearchBarState, onSearch: (String) -> Unit, photo: PhotoPick) {
    val scope = rememberCoroutineScope()
    val expanded = bar.currentValue == SearchBarValue.Expanded
    SearchBarDefaults.InputField(
        textFieldState = vm.query,
        searchBarState = bar,
        onSearch = onSearch,
        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
        leadingIcon = {
            if (expanded) IconButton(onClick = { scope.launch { bar.animateToCollapsed() } }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
            } else Icon(Icons.Filled.Search, null)
        },
        trailingIcon = if (vm.query.text.isNotEmpty() && expanded) {
            { IconButton(onClick = { vm.query.edit { replace(0, length, "") } }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }
        } else {
            { PhotoSearchButton(photo) }
        },
    )
}

// Pantalla completa del buscador: recientes (o los que coinciden con lo
// escrito) y, si hay texto, buscarlo tal cual.
@Composable
private fun RecentList(recent: List<String>, typed: String, onPick: (String) -> Unit, onForget: (String) -> Unit, onClear: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        if (typed.isNotBlank()) item(key = "typed") {
            ListItem(
                headlineContent = { Text(stringResource(R.string.search_for, typed.trim())) },
                leadingContent = { Icon(Icons.Filled.Search, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onPick(typed) },
            )
        }
        if (recent.isNotEmpty() && typed.isBlank()) item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.recent_searches), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text(stringResource(R.string.clear_all)) }
            }
        }
        items(recent, key = { "r:$it" }) { q ->
            ListItem(
                headlineContent = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { Icon(Icons.Filled.History, null, tint = cs.onSurfaceVariant) },
                trailingContent = {
                    IconButton(onClick = { onForget(q) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove_recent, q)) }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onPick(q) },
            )
        }
        if (recent.isEmpty() && typed.isBlank()) item(key = "empty") {
            Text(
                stringResource(R.string.no_recent),
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onClose: () -> Unit, onSend: () -> Unit) {
    YasuiTopBar(
        title = pluralStringResource(R.plurals.selected_count, count, count),
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) } },
        actions = {
            TextButton(onClick = onSend) {
                Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                Text(stringResource(R.string.action_send_to_chat), Modifier.padding(start = 8.dp))
            }
        },
    )
}

@Composable
private fun FiltersRow(s: SearchUiState, vm: SearchViewModel) {
    val f = s.filters
    var sortMenu by remember { mutableStateOf(false) }
    var priceDlg by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Rejilla / lista (como el botón de vista de Nimbo): muestra el modo al que cambia.
        val grid = s.layout == CatalogLayout.GRID
        IconButton(onClick = vm::toggleLayout, modifier = Modifier.padding(start = 4.dp)) {
            Icon(
                if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                stringResource(if (grid) R.string.list_view else R.string.grid_view),
            )
        }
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
        if (s.showAuctions) Chip(f.buyNowOnly, stringResource(R.string.filter_buy_now), vm::toggleBuyNow)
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

// Elegir presupuesto y parte (una existente o una nueva).
// Snackbars y saltos de las acciones sobre un anuncio (catálogo y detalle).
@Composable
internal fun SearchEvents(
    events: Flow<SearchEvent>,
    snack: SnackbarHostState,
    onOpenChat: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenBuild: (String) -> Unit,
    onOpenHunt: (String) -> Unit,
) {
    val res = LocalResources.current
    LaunchedEffect(events) {
        events.collect { e ->
            when (e) {
                is SearchEvent.Attached -> {
                    val r = snack.showSnackbar(
                        res.getQuantityString(R.plurals.attached_to_chat, e.total, e.added, e.total),
                        actionLabel = res.getString(R.string.view_chat),
                    )
                    if (r == SnackbarResult.ActionPerformed) onOpenChat()
                }
                is SearchEvent.Saved -> {
                    val r = snack.showSnackbar(
                        res.getString(if (e.full) R.string.saved_full else R.string.saved_listing),
                        actionLabel = res.getString(R.string.view_builds),
                    )
                    if (r == SnackbarResult.ActionPerformed) onOpenSaved()
                }
                is SearchEvent.AddedToBudget -> {
                    val r = snack.showSnackbar(res.getString(R.string.added_to_budget, e.name), actionLabel = res.getString(R.string.view_builds))
                    if (r == SnackbarResult.ActionPerformed) onOpenBuild(e.buildId)
                }
                SearchEvent.BudgetFull -> snack.showSnackbar(res.getString(R.string.budget_slot_full))
                is SearchEvent.HuntCreated -> onOpenHunt(e.id)
                SearchEvent.HuntsFull -> snack.showSnackbar(res.getString(R.string.hunts_full))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddToBudgetSheet(budgets: List<Build>, onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var buildId by rememberSaveable { mutableStateOf(budgets.firstOrNull()?.id) }
    var slot by rememberSaveable { mutableStateOf("") }
    val chosen = budgets.firstOrNull { it.id == buildId }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.budget_pick_title), style = MaterialTheme.typography.titleLarge)
            if (budgets.isEmpty()) {
                Text(stringResource(R.string.budget_pick_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            budgets.forEach { b ->
                Row(Modifier.fillMaxWidth().clickable { buildId = b.id; slot = "" }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = b.id == buildId, onClick = { buildId = b.id; slot = "" })
                    Column(Modifier.weight(1f)) {
                        Text(b.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        b.total?.let { Text(formatMoney(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            if (chosen != null && chosen.slots.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chosen.slots.forEach { p -> FilterChip(selected = slot == p.name, onClick = { slot = p.name }, label = { Text(p.name) }) }
            }
            OutlinedTextField(
                slot, { slot = it.take(40) },
                label = { Text(stringResource(R.string.budget_pick_part)) },
                placeholder = { Text(stringResource(R.string.budget_pick_part_hint)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { buildId?.let { onAdd(it, slot.trim()) } }, enabled = buildId != null && slot.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.add))
            }
        }
    }
}

@Composable
private fun ResultsGrid(
    s: SearchUiState,
    r: Results.Loaded,
    vm: SearchViewModel,
    grid: LazyGridState,
    onOpen: (Listing) -> Unit,
    onDetail: (Listing) -> Unit,
    onBudgetFor: (Listing) -> Unit,
) {
    val nearEnd by remember {
        derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 6 }
    }
    LaunchedEffect(nearEnd, r.listings.size) { if (nearEnd) vm.loadMore() }
    val list = s.layout == CatalogLayout.LIST
    val good = remember(r.listings) { goodPrices(r.listings) }
    LazyVerticalGrid(
        // Lista: una columna en el teléfono, dos si la pantalla es ancha.
        columns = GridCells.Adaptive(minSize = if (list) 340.dp else 160.dp),
        state = grid,
        // Abajo, sitio para el FAB.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) { ResultsHeader(s, r, onHunt = vm::huntSearch) }
        items(r.listings, key = { it.itemId }, contentType = { s.layout }) { l ->
            val cheaperThan = good[l.itemId]
            val onSimilar = if (s.selecting) null else { { vm.similar(l) } }
            val onAsk = if (s.selecting) null else { { vm.askAgent(l) } }
            val onSave = if (s.selecting) null else { { vm.save(l) } }
            val onHunt = if (s.selecting) null else { { vm.hunt(l) } }
            val onAddToBudget = if (s.selecting) null else { { onBudgetFor(l) } }
            val onOpenThis = if (s.selecting) null else { { onOpen(l) } }
            val onClick = { if (s.selecting) vm.toggleSelect(l.itemId) else onDetail(l) }
            val onLongClick = { vm.toggleSelect(l.itemId) }
            val selected = l.itemId in s.selection
            if (list) ListingRow(
                listing = l, selected = selected, onClick = onClick, onLongClick = onLongClick,
                onSimilar = onSimilar, onAsk = onAsk, onOpen = onOpenThis, onSave = onSave, onHunt = onHunt, onAddToBudget = onAddToBudget, cheaperThan = cheaperThan, modifier = Modifier.animateItem(),
            ) else ListingCard(
                listing = l, selected = selected, onClick = onClick, onLongClick = onLongClick,
                onSimilar = onSimilar, onAsk = onAsk, onOpen = onOpenThis, onSave = onSave, onHunt = onHunt, onAddToBudget = onAddToBudget, cheaperThan = cheaperThan, modifier = Modifier.animateItem(),
            )
        }
        item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                when {
                    r.loadingMore -> CircularProgressIndicator(Modifier.size(24.dp))
                    r.moreError != null -> TextButton(onClick = vm::loadMore) {
                        Text(stringResource(R.string.load_more_failed, errorText(r.moreError)))
                    }
                    r.endReached -> Text(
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
private fun ResultsHeader(s: SearchUiState, r: Results.Loaded, onHunt: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(
            if (s.source !is Source.Text) pluralStringResource(R.plurals.similar_count, r.total, r.total)
            else pluralStringResource(R.plurals.results_count, r.total, r.total),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            if (s.courierZip.isNotBlank()) stringResource(R.string.prices_to_zip, s.courierZip)
            else stringResource(R.string.prices_no_zip),
            style = MaterialTheme.typography.bodySmall,
            color = if (s.courierZip.isNotBlank()) cs.onSurfaceVariant else cs.error,
        )
    }
    // Solo para búsquedas de texto: "similares" no es una consulta que se pueda repetir.
    if (s.source is Source.Text) TextButton(onClick = onHunt) {
        Icon(Icons.Filled.Radar, null, Modifier.size(18.dp))
        Text(stringResource(R.string.hunt_search), Modifier.padding(start = 6.dp))
    }
    }
}

@Composable
internal fun ErrorState(e: ApiError, onRetry: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier) {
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
                PriceField(lo, { lo = it }, R.string.price_min, invalid, Modifier.weight(1f))
                PriceField(hi, { hi = it }, R.string.price_max, invalid, Modifier.weight(1f))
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
private fun PriceField(value: String, onChange: (String) -> Unit, label: Int, invalid: Boolean, modifier: Modifier) =
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' }) },
        label = { Text(stringResource(label)) },
        prefix = { Text("$") },
        singleLine = true,
        isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )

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
