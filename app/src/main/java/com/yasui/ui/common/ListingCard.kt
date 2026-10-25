package com.yasui.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.AiScore
import com.yasui.domain.Listing
import java.util.Locale

// Tarjeta de anuncio vertical (rejilla del catálogo, carrusel del chat):
// imagen cuadrada arriba, lo que decide la compra debajo. Las acciones van en
// el menú de la imagen para que todas las tarjetas tengan la misma forma.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListingCard(
    listing: Listing,
    modifier: Modifier = Modifier,
    score: AiScore? = null,
    selected: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onSimilar: (() -> Unit)? = null,
    onAsk: (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(cs.surfaceContainerHighest)) {
            AsyncImage(
                model = listing.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (selected) Icon(
                Icons.Filled.CheckCircle, stringResource(R.string.selected), tint = cs.primary,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(cs.surface, CircleShape),
            )
            else if (score != null) ScoreBadge(score, Modifier.align(Alignment.TopStart).padding(8.dp))
            if (onSimilar != null || onAsk != null || onOpen != null) {
                CardMenu(onSimilar, onAsk, onOpen, Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Dos líneas siempre (minLines): todas las tarjetas miden lo mismo.
            Text(
                listing.title, style = MaterialTheme.typography.bodyMedium,
                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatMoney(listing.total ?: listing.price),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            )
            ShippingLine(listing)
            Text(
                listOfNotNull(listing.condition, sellerText(listing)).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxLines = 2,
            ) {
                listing.specs.ramGb?.let { InfoBadge(stringResource(R.string.spec_ram, it), Icons.Filled.Memory) }
                listing.specs.storageGb?.let { InfoBadge(storageText(it), Icons.Filled.Storage) }
                if (listing.hasVariations) InfoBadge(
                    stringResource(R.string.listing_variations_short), Icons.Filled.Tune,
                    cs.tertiaryContainer, cs.onTertiaryContainer,
                )
                if (score?.irrelevant == true) InfoBadge(
                    stringResource(R.string.score_irrelevant), Icons.Filled.Inventory2,
                    cs.errorContainer, cs.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun CardMenu(onSimilar: (() -> Unit)?, onAsk: (() -> Unit)?, onOpen: (() -> Unit)?, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalIconButton(
            onClick = { open = true },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            ),
            modifier = Modifier.size(36.dp),
        ) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_actions), Modifier.size(20.dp)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            onSimilar?.let { MenuItem(Icons.Filled.ImageSearch, stringResource(R.string.action_similar)) { open = false; it() } }
            onAsk?.let { MenuItem(Icons.Filled.SmartToy, stringResource(R.string.action_ask)) { open = false; it() } }
            onOpen?.let { MenuItem(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay)) { open = false; it() } }
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)

@Composable
private fun ShippingLine(l: Listing) {
    val ship = l.shipping
    Text(
        when {
            ship == null -> stringResource(R.string.shipping_unknown)
            ship.amount.signum() == 0 -> stringResource(R.string.shipping_free)
            else -> stringResource(R.string.shipping_included, formatMoney(ship))
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (ship == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// Puntaje IA (lo pone el agente en el chat).
@Composable
fun ScoreBadge(score: AiScore, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when {
        score.irrelevant -> cs.errorContainer to cs.onErrorContainer
        score.rating >= 7.5 -> cs.primary to cs.onPrimary
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(14.dp))
            Text(
                String.format(Locale.US, "%.1f", score.rating),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun sellerText(l: Listing): String? = l.seller.feedbackPercent?.let { stringResource(R.string.seller_feedback, formatPercent(it)) }

private fun storageText(gb: Int): String = if (gb >= 1024 && gb % 1024 == 0) "${gb / 1024} TB" else "$gb GB"
