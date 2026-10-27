package com.yasui.ui.search

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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

// Vitrina del catálogo antes de buscar: buscador grande, categorías, "Para
// ti" (ofertas de las búsquedas guardadas, lo visto y lo guardado), retomar
// búsquedas y el camino al agente.
@Composable
fun CatalogHome(
    items: List<ShowcaseItem>,
    recent: List<String>,
    courierZip: String,
    now: Long,
    onOpenSearch: () -> Unit,
    onSearch: (String) -> Unit,
    onOpen: (ShowcaseItem) -> Unit,
    onAskYasui: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(key = "search") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.catalog_home_title), style = MaterialTheme.typography.headlineMedium)
                Surface(onClick = onOpenSearch, color = cs.surfaceContainerHigh, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Search, null, tint = cs.onSurfaceVariant)
                        Text(
                            stringResource(R.string.catalog_home_search), style = MaterialTheme.typography.bodyLarge,
                            color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                }
                if (courierZip.isNotBlank()) Text(
                    stringResource(R.string.catalog_home_zip, courierZip),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        item(key = "categories") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SHORTCUTS, key = { it.query }) { s ->
                    val label = stringResource(s.label)
                    Category(label, s.icon) { onSearch(s.query) }
                }
            }
        }
        item(key = "foryou") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Header(stringResource(R.string.catalog_home_for_you))
                if (items.isEmpty()) EmptyShowcase()
                else ForYou(items, now, onOpen)
            }
        }
        if (recent.isNotEmpty()) item(key = "recent") {
            Column {
                Header(stringResource(R.string.catalog_home_recent))
                recent.take(RECENT).forEach { q ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onSearch(q) }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.History, null, tint = cs.onSurfaceVariant)
                        Text(q, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                        Icon(Icons.Filled.NorthWest, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                    }
                }
            }
        }
        item(key = "ask") {
            OutlinedCard(
                onClick = onAskYasui, shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_yasui), null, Modifier.size(32.dp), tint = cs.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(stringResource(R.string.catalog_home_ask_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.catalog_home_ask_body), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun Category(label: String, icon: ImageVector, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.width(88.dp).clickable(onClick = onClick).padding(vertical = 4.dp),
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

// Carrusel M3: la foto manda; precio y origen en una placa que se desvanece
// cuando el elemento se encoge hacia el borde.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForYou(items: List<ShowcaseItem>, now: Long, onOpen: (ShowcaseItem) -> Unit) {
    val cs = MaterialTheme.colorScheme
    HorizontalMultiBrowseCarousel(
        state = rememberCarouselState { items.size },
        preferredItemWidth = 240.dp,
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth().height(280.dp),
    ) { i ->
        val it = items[i]
        val info = carouselItemDrawInfo
        val shown = ((info.size - info.minSize) / (info.maxSize - info.minSize).coerceAtLeast(1f)).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge)
                .background(cs.surfaceContainerHighest).clickable { onOpen(it) },
        ) {
            AsyncImage(it.imageUrl, it.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (it.tag is ShowcaseTag.Deal) Surface(
                color = cs.primary, contentColor = cs.onPrimary, shape = CircleShape,
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp).alpha(shown),
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bolt, null, Modifier.size(16.dp))
                    Text(stringResource(R.string.hunt_deal), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
                }
            }
            Surface(
                color = cs.surfaceContainer.copy(alpha = 0.94f), shape = MaterialTheme.shapes.large,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp).alpha(shown),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(
                        when (val t = it.tag) {
                            is ShowcaseTag.Deal -> stringResource(R.string.showcase_deal, DateUtils.getRelativeTimeSpanString(t.foundAt, now, DateUtils.MINUTE_IN_MILLIS))
                            ShowcaseTag.Seen -> stringResource(R.string.showcase_seen)
                            ShowcaseTag.Saved -> stringResource(R.string.showcase_saved)
                        },
                        style = MaterialTheme.typography.labelSmall, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(it.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatMoney(it.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// Sin nada que mostrar todavía: explica de dónde sale "Para ti".
@Composable
private fun EmptyShowcase() {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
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
