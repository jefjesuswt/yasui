package com.yasui.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.AssignmentReturn
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.data.ebay.ItemDetail
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.PriceSpot
import com.yasui.domain.Spec
import com.yasui.domain.UnitPrice
import com.yasui.ui.common.ScoreBadge
import com.yasui.ui.common.SpecBadges
import com.yasui.ui.common.YasuiTopBar
import com.yasui.ui.common.errorText
import com.yasui.ui.common.formatMoney
import com.yasui.ui.common.formatPercent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Detalle de un anuncio sin salir de Yasui: fotos, lo que cuesta de verdad,
// cómo está de precio frente a la búsqueda y la ficha de eBay. La compra
// siempre es en eBay.
@Composable
fun ListingScreen(
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
    onSimilar: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenBuild: (String) -> Unit,
    onOpenHunt: (String) -> Unit,
    onOpenSettings: () -> Unit,
    vm: ListingViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val uri = LocalUriHandler.current
    var budgetSheet by rememberSaveable { mutableStateOf(false) }
    SearchEvents(vm.oneShot, snack, onOpenChat, onOpenSaved, onOpenBuild, onOpenHunt)
    ListingContent(
        s = s,
        snack = snack,
        actions = ListingActions(
            onBack = onBack,
            onOpenEbay = { s.listing?.let { uri.openUri(it.url) } },
            onRetry = vm::load,
            onScore = vm::score,
            onSave = vm::save,
            onBudget = { vm.loadBudgets(); budgetSheet = true },
            onHunt = vm::hunt,
            onAsk = vm::askAgent,
            onSimilar = { vm.similar(); onSimilar() },
            onOpenListing = onOpenListing,
            onOpenSettings = onOpenSettings,
        ),
    )
    if (budgetSheet) AddToBudgetSheet(budgets, onDismiss = { budgetSheet = false }, onAdd = { b, slot -> budgetSheet = false; vm.addToBudget(b, slot) })
}

data class ListingActions(
    val onBack: () -> Unit,
    val onOpenEbay: () -> Unit,
    val onRetry: () -> Unit,
    val onScore: () -> Unit,
    val onSave: () -> Unit,
    val onBudget: () -> Unit,
    val onHunt: () -> Unit,
    val onAsk: () -> Unit,
    val onSimilar: () -> Unit,
    val onOpenListing: (String) -> Unit,
    val onOpenSettings: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListingContent(s: ListingUiState, snack: SnackbarHostState, actions: ListingActions) {
    val detail = (s.detail as? DetailState.Ready)?.detail
    Scaffold(
        topBar = {
            YasuiTopBar(
                title = "",
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (s.listing != null) ActionBar(actions) },
    ) { pad ->
        val l = s.listing
        when {
            l == null && s.detail is DetailState.Failed -> Box(Modifier.fillMaxSize().padding(pad)) {
                ErrorState(s.detail.error, actions.onRetry, actions.onOpenSettings, Modifier.align(Alignment.Center))
            }
            s.detail == DetailState.NotEbay -> Box(Modifier.fillMaxSize().padding(pad)) {
                com.yasui.ui.common.EmptyState(
                    icon = Icons.Filled.LinkOff,
                    title = stringResource(R.string.shared_not_ebay_title),
                    body = stringResource(R.string.shared_not_ebay_body),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            l == null -> Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "photos") { Photos(detail?.images ?: listOfNotNull(l.imageUrl)) }
                item(key = "head") { Head(l, detail, s.cheaperThan) }
                if (s.detail is DetailState.Failed) item(key = "err") {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(errorText(s.detail.error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                        TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.retry)) }
                    }
                }
                item(key = "stats") { Stats(s, actions.onScore) }
                if (s.cheaper.isNotEmpty()) item(key = "cheaper") { Cheaper(l, s.cheaper, actions.onOpenListing) }
                detail?.conditionNote?.takeIf { it.isNotBlank() }?.let { note ->
                    item(key = "note") { Section(stringResource(R.string.detail_condition_note)) { Text(note, style = MaterialTheme.typography.bodyMedium) } }
                }
                if (detail != null && detail.aspects.isNotEmpty()) item(key = "aspects") { Aspects(detail.aspects) }
                item(key = "trust") { Trust(l, detail) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Photos(images: List<String>) {
    val cs = MaterialTheme.colorScheme
    val pager = rememberPagerState { images.size.coerceAtLeast(1) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(cs.surfaceContainerHighest)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            AsyncImage(images.getOrNull(i), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        if (images.size > 1) Surface(
            color = cs.surface.copy(alpha = 0.85f), shape = MaterialTheme.shapes.small,
            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
        ) {
            Text("${pager.currentPage + 1}/${images.size}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Head(l: Listing, d: ItemDetail?, cheaperThan: Int?) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(l.title, style = MaterialTheme.typography.titleLarge)
        l.condition?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SpecBadges(l, null, withCpu = true, cheaperThan = cheaperThan)
        }
        Text(formatMoney(l.total ?: l.price), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        val ship = l.shipping
        Text(
            when {
                ship == null -> stringResource(R.string.detail_price_no_ship, formatMoney(l.price))
                ship.amount.signum() == 0 -> stringResource(R.string.detail_price_free_ship, formatMoney(l.price))
                else -> stringResource(R.string.detail_price_breakdown, formatMoney(l.price), formatMoney(ship))
            },
            style = MaterialTheme.typography.bodyMedium, color = if (ship == null) cs.error else cs.onSurfaceVariant,
        )
        d?.importCharges?.let { Text(stringResource(R.string.detail_import, formatMoney(it)), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
        deliveryText(d)?.let { InfoLine(Icons.Filled.LocalShipping, it) }
    }
}

@Composable
private fun deliveryText(d: ItemDetail?): String? {
    val from = d?.deliveryFrom ?: return null
    val f = DateTimeFormatter.ofPattern("EEE d MMM", LocalConfiguration.current.locales[0])
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(f)
    val to = d.deliveryTo
    return if (to == null || day(to) == day(from)) stringResource(R.string.detail_delivery_on, day(from))
    else stringResource(R.string.detail_delivery_between, day(from), day(to))
}

// "¿Está bien de precio?": barra min-mediana-max, $/GB y Jev bajo demanda.
@Composable
private fun Stats(s: ListingUiState, onScore: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Section(stringResource(R.string.detail_stats_title)) {
        OutlinedCard(shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, cs.outlineVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val spot = s.spot
                if (spot != null) SpotBar(spot)
                else Text(
                    stringResource(if (s.query == null) R.string.detail_stats_no_search else R.string.detail_stats_few),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
                s.units.forEach { UnitRow(it) }
                HorizontalDivider(color = cs.outlineVariant)
                when (val sc = s.score) {
                    ScoreState.Idle -> OutlinedButton(onClick = onScore) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.detail_score), Modifier.padding(start = 8.dp))
                    }
                    ScoreState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.detail_scoring), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
                    }
                    is ScoreState.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                        ScoreBadge(sc.score)
                        Text(
                            stringResource(if (sc.score.irrelevant) R.string.score_irrelevant else R.string.detail_score_done, s.query ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    is ScoreState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(errorText(sc.error), style = MaterialTheme.typography.bodySmall, color = cs.error, modifier = Modifier.weight(1f))
                        TextButton(onClick = onScore) { Text(stringResource(R.string.retry)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotBar(p: PriceSpot) {
    val cs = MaterialTheme.colorScheme
    val lo = p.min.amount.toDouble()
    val span = (p.max.amount.toDouble() - lo).takeIf { it > 0 } ?: 1.0
    fun at(m: Money) = ((m.amount.toDouble() - lo) / span).toFloat().coerceIn(0f, 1f)
    val below = p.belowMedian
    Text(
        when {
            below.signum() > 0 -> stringResource(R.string.detail_below_median, formatMoney(Money(below, p.value.currency)))
            below.signum() < 0 -> stringResource(R.string.detail_above_median, formatMoney(Money(below.negate(), p.value.currency)))
            else -> stringResource(R.string.detail_at_median)
        },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        color = if (below.signum() >= 0) cs.primary else cs.onSurface,
    )
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val y = size.height / 2
        val h = 8.dp.toPx()
        drawRoundRect(cs.surfaceContainerHighest, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawLine(cs.outline, Offset(size.width * at(p.median), y - h), Offset(size.width * at(p.median), y + h), strokeWidth = 2.dp.toPx())
        drawCircle(cs.primary, radius = 9.dp.toPx(), center = Offset((size.width * at(p.value)).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), y))
        drawCircle(cs.surface, radius = 4.dp.toPx(), center = Offset((size.width * at(p.value)).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), y))
    }
    Row {
        Legend(stringResource(R.string.detail_min), formatMoney(p.min), Modifier.weight(1f))
        Legend(stringResource(R.string.detail_median), formatMoney(p.median), Modifier.weight(1f), Alignment.CenterHorizontally)
        Legend(stringResource(R.string.detail_max), formatMoney(p.max), Modifier.weight(1f), Alignment.End)
    }
    Text(pluralStringResource(R.plurals.detail_compared, p.count, p.count), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
}

@Composable
private fun Legend(label: String, value: String, modifier: Modifier, align: Alignment.Horizontal = Alignment.Start) {
    Column(modifier, horizontalAlignment = align) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun UnitRow(u: UnitPrice) {
    val cs = MaterialTheme.colorScheme
    val better = u.perGb.amount <= u.medianPerGb.amount
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(if (u.spec == Spec.RAM) R.string.detail_per_gb_ram else R.string.detail_per_gb_storage), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Text(stringResource(R.string.detail_per_gb, formatMoney(u.perGb)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = if (better) cs.primary else cs.onSurface)
        }
        Text(pluralStringResource(R.plurals.detail_per_gb_median, u.count, formatMoney(u.medianPerGb), u.count), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun Cheaper(l: Listing, items: List<Listing>, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Section(stringResource(R.string.detail_cheaper)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable { onOpen(o.itemId) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(o.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.medium).background(cs.surfaceContainerHighest))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(o.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatMoney(o.total!!), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(
                            "-" + formatMoney(Money(l.total!!.amount - o.total!!.amount, o.total!!.currency)),
                            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Aspects(aspects: Map<String, String>) {
    val cs = MaterialTheme.colorScheme
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all) aspects.entries.toList() else aspects.entries.take(ASPECTS)
    Section(stringResource(R.string.detail_specs)) {
        Column {
            shown.forEachIndexed { i, (k, v) ->
                if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                Row(Modifier.padding(vertical = 10.dp)) {
                    Text(k, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.width(140.dp).padding(end = 12.dp))
                    Text(v, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
            if (aspects.size > ASPECTS) TextButton(onClick = { all = !all }) {
                Text(stringResource(if (all) R.string.detail_specs_less else R.string.detail_specs_all, aspects.size))
            }
        }
    }
}

// Devoluciones, vendedor (sin su usuario) y origen.
@Composable
private fun Trust(l: Listing, d: ItemDetail?) {
    Section(stringResource(R.string.detail_trust)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            d?.returns?.let { r ->
                InfoLine(
                    Icons.AutoMirrored.Filled.AssignmentReturn,
                    when {
                        !r.accepted -> stringResource(R.string.detail_returns_no)
                        r.days != null && r.buyerPays == false -> pluralStringResource(R.plurals.detail_returns_free, r.days, r.days)
                        r.days != null -> pluralStringResource(R.plurals.detail_returns_days, r.days, r.days)
                        else -> stringResource(R.string.detail_returns_yes)
                    },
                )
            }
            val pct = l.seller.feedbackPercent
            val n = l.seller.feedbackScore
            if (pct != null || n != null) InfoLine(
                Icons.Filled.Person,
                listOfNotNull(pct?.let { stringResource(R.string.seller_feedback, formatPercent(it)) }, n?.let { pluralStringResource(R.plurals.detail_ratings, it, it) }).joinToString(" · "),
            )
            if (d?.topRated == true) InfoLine(Icons.Filled.Verified, stringResource(R.string.detail_top_rated))
            l.locationCountry?.let { c ->
                InfoLine(Icons.Filled.LocalShipping, stringResource(R.string.detail_ships_from, Locale("", c).getDisplayCountry(LocalConfiguration.current.locales[0]).ifBlank { c }))
            }
        }
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

// Abrir en eBay manda; el resto, iconos con su nombre para lectores de pantalla.
@Composable
private fun ActionBar(a: ListingActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = a.onOpenEbay, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                Text(stringResource(R.string.detail_open_ebay), Modifier.padding(start = 8.dp), maxLines = 1)
            }
            ActionIcon(Icons.Filled.BookmarkAdd, stringResource(R.string.action_save), a.onSave)
            ActionIcon(Icons.Filled.RequestQuote, stringResource(R.string.action_add_to_budget), a.onBudget)
            ActionIcon(Icons.Filled.Radar, stringResource(R.string.action_hunt), a.onHunt)
            ActionIcon(Icons.Filled.SmartToy, stringResource(R.string.action_ask), a.onAsk)
            ActionIcon(Icons.Filled.ImageSearch, stringResource(R.string.action_similar), a.onSimilar)
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick) { Icon(icon, label) }
}

private const val ASPECTS = 8
