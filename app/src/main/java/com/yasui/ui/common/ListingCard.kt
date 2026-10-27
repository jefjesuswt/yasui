package com.yasui.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RequestQuote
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.AiScore
import com.yasui.domain.Listing
import java.util.Locale

// Tarjeta de anuncio vertical (modo rejilla, carrusel del chat):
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
    onSave: (() -> Unit)? = null,
    onHunt: (() -> Unit)? = null,
    onAddToBudget: (() -> Unit)? = null,
    cheaperThan: Int? = null,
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
                Icons.Filled.CheckCircle, stringResource(R.string.item_selected), tint = cs.primary,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(cs.surface, CircleShape),
            )
            else if (score != null) ScoreBadge(score, Modifier.align(Alignment.TopStart).padding(8.dp))
            if (onSimilar != null || onAsk != null || onOpen != null || onSave != null) {
                CardMenu(onSimilar, onAsk, onOpen, onSave, onHunt, onAddToBudget, Modifier.align(Alignment.TopEnd).padding(4.dp))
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
            // Una línea: las tarjetas de una misma fila miden lo mismo.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxLines = 1,
            ) {
                SpecBadges(listing, score, withCpu = false, cheaperThan)
            }
        }
    }
}

// `overImage`: botón con fondo para leerse encima de la foto (rejilla).
@Composable
private fun CardMenu(
    onSimilar: (() -> Unit)?,
    onAsk: (() -> Unit)?,
    onOpen: (() -> Unit)?,
    onSave: (() -> Unit)?,
    onHunt: (() -> Unit)?,
    onAddToBudget: (() -> Unit)?,
    modifier: Modifier,
    overImage: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        if (overImage) FilledTonalIconButton(
            onClick = { open = true },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            ),
            modifier = Modifier.size(36.dp),
        ) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_actions), Modifier.size(20.dp)) }
        else IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.more_actions), Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            onSimilar?.let { MenuItem(Icons.Filled.ImageSearch, stringResource(R.string.action_similar)) { open = false; it() } }
            onAsk?.let { MenuItem(Icons.Filled.SmartToy, stringResource(R.string.action_ask)) { open = false; it() } }
            onSave?.let { MenuItem(Icons.Filled.BookmarkAdd, stringResource(R.string.action_save)) { open = false; it() } }
            onAddToBudget?.let { MenuItem(Icons.Filled.RequestQuote, stringResource(R.string.action_add_to_budget)) { open = false; it() } }
            onHunt?.let { MenuItem(Icons.Filled.Radar, stringResource(R.string.action_hunt)) { open = false; it() } }
            onOpen?.let { MenuItem(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay)) { open = false; it() } }
        }
    }
}

// Tarjeta ancha y compacta (modo lista): foto a la izquierda a todo el alto,
// datos a la derecha; el menú en la esquina, nada colgando debajo.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListingRow(
    listing: Listing,
    modifier: Modifier = Modifier,
    score: AiScore? = null,
    selected: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onSimilar: (() -> Unit)? = null,
    onAsk: (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null,
    onHunt: (() -> Unit)? = null,
    onAddToBudget: (() -> Unit)? = null,
    cheaperThan: Int? = null,
) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(128.dp).heightIn(min = 140.dp).fillMaxHeight().background(cs.surfaceContainerHighest)) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (selected) Icon(
                    Icons.Filled.CheckCircle, stringResource(R.string.item_selected), tint = cs.primary,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(cs.surface, CircleShape),
                )
                else if (score != null) ScoreBadge(score, Modifier.align(Alignment.TopStart).padding(6.dp))
            }
            Column(
                Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        listing.title, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (onSimilar != null || onAsk != null || onOpen != null || onSave != null) {
                        CardMenu(onSimilar, onAsk, onOpen, onSave, onHunt, onAddToBudget, Modifier.padding(horizontal = 4.dp), overImage = false)
                    } else Spacer(Modifier.width(12.dp))
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        formatMoney(listing.total ?: listing.price),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    )
                    ShippingLine(listing, Modifier.padding(bottom = 3.dp))
                }
                Text(
                    listOfNotNull(listing.condition, sellerText(listing)).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 12.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    maxLines = 1,
                    modifier = Modifier.padding(end = 12.dp),
                ) {
                    SpecBadges(listing, score, withCpu = true, cheaperThan)
                }
            }
        }
    }
}

// Etiquetas compartidas por rejilla y lista.
@Composable
internal fun SpecBadges(listing: Listing, score: AiScore?, withCpu: Boolean, cheaperThan: Int? = null) {
    val cs = MaterialTheme.colorScheme
    // Primero lo que decide la compra: la fila muestra una sola línea.
    listing.auction?.let { a ->
        val left = a.endsAt?.let { timeLeft(it - System.currentTimeMillis()) } ?: ""
        InfoBadge(
            if (left.isEmpty()) pluralStringResource(R.plurals.auction_ended, a.bids, a.bids) else pluralStringResource(R.plurals.auction_badge, a.bids, a.bids, left),
            Icons.Filled.Gavel,
        )
    }
    cheaperThan?.let {
        InfoBadge(stringResource(R.string.good_price, it), Icons.AutoMirrored.Filled.TrendingDown, cs.primaryContainer, cs.onPrimaryContainer)
    }
    listing.specs.ramGb?.let { InfoBadge(stringResource(R.string.spec_ram, it), Icons.Filled.Memory) }
    listing.specs.storageGb?.let { InfoBadge(storageText(it), Icons.Filled.Storage) }
    if (withCpu) listing.specs.cpu?.let { InfoBadge(it) }
    if (listing.hasVariations) InfoBadge(
        stringResource(R.string.listing_variations_short), Icons.Filled.Tune,
        cs.tertiaryContainer, cs.onTertiaryContainer,
    )
    if (score?.irrelevant == true) InfoBadge(
        stringResource(R.string.score_irrelevant), Icons.Filled.Inventory2,
        cs.errorContainer, cs.onErrorContainer,
    )
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)

@Composable
internal fun ShippingLine(l: Listing, modifier: Modifier = Modifier) {
    val ship = l.shipping
    Text(
        when {
            ship == null -> stringResource(R.string.shipping_unknown)
            ship.amount.signum() == 0 -> stringResource(R.string.shipping_free)
            else -> stringResource(R.string.shipping_included, formatMoney(ship))
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (ship == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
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
