package com.yasui.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.Listing
import com.yasui.ui.common.formatMoneyShort

// Atajos de "Explora": etiqueta traducida, búsqueda en inglés (eBay US).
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
)

// Catálogo sin búsqueda: retomar lo último, lo visto hace poco (solo en
// memoria), atajos por categoría y el camino al agente.
@Composable
fun CatalogHome(
    recent: List<String>,
    seen: List<Listing>,
    courierZip: String,
    onSearch: (String) -> Unit,
    onOpen: (Listing) -> Unit,
    onAskYasui: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "hello") {
            Column(Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.catalog_home_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (courierZip.isBlank()) stringResource(R.string.catalog_home_body)
                    else stringResource(R.string.catalog_home_body_zip, courierZip),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (recent.isNotEmpty()) item(key = "recent") {
            Section(stringResource(R.string.catalog_home_recent)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    recent.take(RECENT).forEach { q ->
                        AssistChip(
                            onClick = { onSearch(q) },
                            label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Filled.History, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
        }
        if (seen.isNotEmpty()) item(key = "seen") {
            Section(stringResource(R.string.catalog_home_seen)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(seen, key = { it.itemId }) { l -> SeenCard(l) { onOpen(l) } }
                }
            }
        }
        item(key = "explore") {
            Section(stringResource(R.string.catalog_home_explore)) {
                // Dos columnas a mano: dentro de LazyColumn no cabe otra rejilla perezosa.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SHORTCUTS.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { s ->
                                val label = stringResource(s.label)
                                ShortcutTile(label, s.icon, Modifier.weight(1f)) { onSearch(s.query) }
                            }
                        }
                    }
                }
            }
        }
        item(key = "ask") {
            Surface(onClick = onAskYasui, color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = MaterialTheme.shapes.extraLarge) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_yasui), null, Modifier.size(26.dp), tint = cs.onPrimary)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(stringResource(R.string.catalog_home_ask_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.catalog_home_ask_body), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun SeenCard(l: Listing, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(onClick = onClick, shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.width(132.dp)) {
        AsyncImage(
            l.imageUrl, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(cs.surfaceContainerHighest),
        )
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(l.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                formatMoneyShort(l.total ?: l.price), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun ShortcutTile(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(onClick = onClick, shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, cs.outlineVariant), modifier = modifier) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = cs.onSecondaryContainer)
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

private const val RECENT = 6
