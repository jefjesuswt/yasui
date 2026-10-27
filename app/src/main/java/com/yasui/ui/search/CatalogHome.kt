package com.yasui.ui.search

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.ui.common.formatMoney

// Atajos por categoría: etiqueta traducida, búsqueda en inglés (eBay US).
private data class Shortcut(val label: Int, val query: String, val icon: ImageVector)

private val SHORTCUTS = listOf(
    Shortcut(R.string.explore_laptops, "laptop", Icons.Outlined.Laptop),
    Shortcut(R.string.explore_mini_pcs, "mini pc", Icons.Outlined.Dns),
    Shortcut(R.string.explore_gpus, "graphics card", Icons.Outlined.DeveloperBoard),
    Shortcut(R.string.explore_phones, "unlocked smartphone", Icons.Outlined.PhoneAndroid),
    Shortcut(R.string.explore_cameras, "mirrorless camera", Icons.Outlined.CameraAlt),
    Shortcut(R.string.explore_headphones, "wireless headphones", Icons.Outlined.Headphones),
    Shortcut(R.string.explore_consoles, "game console", Icons.Outlined.SportsEsports),
    Shortcut(R.string.explore_monitors, "monitor", Icons.Outlined.Monitor),
    Shortcut(R.string.explore_watches, "smartwatch", Icons.Outlined.Watch),
)

// Vitrina del catálogo antes de buscar, al estilo de una tienda: el título se
// va con el scroll y el buscador queda fijo arriba; debajo accesos, filas de
// anuncios con "Ver todo", categorías y búsquedas recientes.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CatalogHome(
    showcase: Showcase,
    recent: List<String>,
    courierZip: String,
    now: Long,
    onOpenSearch: () -> Unit,
    onSearch: (String) -> Unit,
    onOpen: (ShowcaseItem) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenBudgets: () -> Unit,
    onAskYasui: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "title") {
            Text(
                stringResource(R.string.catalog_home_title), style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        stickyHeader(key = "search") {
            Surface(color = cs.surface, modifier = Modifier.fillMaxWidth()) {
                Surface(
                    onClick = onOpenSearch, color = cs.surfaceContainerHigh, shape = CircleShape,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Search, null, tint = cs.onSurfaceVariant)
                        Text(
                            stringResource(R.string.catalog_home_search), style = MaterialTheme.typography.bodyLarge,
                            color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                }
            }
        }
        item(key = "chips") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { QuickChip(stringResource(R.string.catalog_home_ask), onAskYasui) { Icon(painterResource(R.drawable.ic_yasui), null, Modifier.size(18.dp), tint = cs.primary) } }
                item { QuickChip(stringResource(R.string.builds_saved), onOpenSaved) { Icon(Icons.Outlined.Bookmarks, null, Modifier.size(18.dp)) } }
                item { QuickChip(stringResource(R.string.tab_builds), onOpenBudgets) { Icon(Icons.Outlined.RequestQuote, null, Modifier.size(18.dp)) } }
            }
        }
        if (courierZip.isNotBlank()) item(key = "zip") {
            Text(
                stringResource(R.string.catalog_home_zip, courierZip), style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 8.dp),
            )
        }
        if (showcase.deals.isNotEmpty()) item(key = "deals") {
            ShelfRow(stringResource(R.string.catalog_home_deals), showcase.deals, onSeeAll = onOpenSaved, onOpen = onOpen) { item ->
                item.foundAt?.let { DealTag(DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString()) }
            }
        }
        if (showcase.seen.isNotEmpty()) item(key = "seen") {
            ShelfRow(stringResource(R.string.catalog_home_seen), showcase.seen, onSeeAll = null, onOpen = onOpen)
        }
        if (showcase.saved.isNotEmpty()) item(key = "saved") {
            ShelfRow(stringResource(R.string.catalog_home_saved), showcase.saved, onSeeAll = onOpenSaved, onOpen = onOpen)
        }
        if (showcase.isEmpty) item(key = "empty") { EmptyShowcase() }
        item(key = "categories") {
            Column(Modifier.padding(top = 24.dp)) {
                SectionTitle(stringResource(R.string.catalog_home_categories), null)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(SHORTCUTS, key = { it.query }) { s ->
                        val label = stringResource(s.label)
                        Category(label, s.icon) { onSearch(s.query) }
                    }
                }
            }
        }
        if (recent.isNotEmpty()) item(key = "recent") {
            Column(Modifier.padding(top = 24.dp)) {
                SectionTitle(stringResource(R.string.catalog_home_recent), null)
                recent.take(RECENT).forEach { q ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onSearch(q) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.History, null, tint = cs.onSurfaceVariant)
                        Text(q, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) =
    AssistChip(onClick = onClick, label = { Text(label) }, leadingIcon = icon, shape = CircleShape)

@Composable
private fun SectionTitle(title: String, onSeeAll: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        if (onSeeAll != null) TextButton(onClick = onSeeAll) { Text(stringResource(R.string.see_all)) }
    }
}

// Fila de anuncios: foto cuadrada, etiqueta opcional, título y total debajo.
@Composable
private fun ShelfRow(
    title: String,
    items: List<ShowcaseItem>,
    onSeeAll: (() -> Unit)?,
    onOpen: (ShowcaseItem) -> Unit,
    tag: @Composable (ShowcaseItem) -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle(title, onSeeAll)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.itemId }) { item ->
                Column(Modifier.width(156.dp).clip(MaterialTheme.shapes.large).clickable { onOpen(item) }) {
                    AsyncImage(
                        item.imageUrl, item.title, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large).background(cs.surfaceContainerHighest),
                    )
                    Column(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        tag(item)
                        Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatMoney(item.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DealTag(ago: String) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bolt, null, Modifier.size(14.dp))
            Text(ago, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
        }
    }
}

@Composable
private fun Category(label: String, icon: ImageVector, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.width(88.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(60.dp).background(cs.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(28.dp), tint = cs.onSecondaryContainer)
        }
        Text(
            label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// Sin nada que mostrar todavía: explica de dónde salen las filas.
@Composable
private fun EmptyShowcase() {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(cs.tertiaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Radar, null, tint = cs.onTertiaryContainer)
            }
            Text(
                stringResource(R.string.showcase_empty), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

private const val RECENT = 3
