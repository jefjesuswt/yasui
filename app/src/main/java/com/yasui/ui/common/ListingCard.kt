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
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

// Tarjeta de anuncio: catálogo, chat y comparativas. Lo que importa para
// decidir va arriba: total con envío y puntaje IA.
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
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(104.dp).clip(MaterialTheme.shapes.medium).background(cs.surfaceContainerHighest)) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (selected) Icon(
                    Icons.Filled.CheckCircle, stringResource(R.string.selected), tint = cs.primary,
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(cs.surface, CircleShape),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        listing.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (score != null) ScoreBadge(score, Modifier.padding(start = 8.dp))
                }
                PriceLine(listing)
                Text(
                    listOfNotNull(listing.condition, sellerText(listing)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listing.specs.ramGb?.let { InfoBadge(stringResource(R.string.spec_ram, it), Icons.Filled.Memory) }
                    listing.specs.storageGb?.let { InfoBadge(storageText(it), Icons.Filled.Storage) }
                    listing.specs.cpu?.let { InfoBadge(it) }
                    if (listing.hasVariations) InfoBadge(
                        stringResource(R.string.listing_variations), Icons.Filled.Tune,
                        cs.tertiaryContainer, cs.onTertiaryContainer,
                    )
                    if (score?.irrelevant == true) InfoBadge(
                        stringResource(R.string.score_irrelevant), Icons.Filled.Inventory2,
                        cs.errorContainer, cs.onErrorContainer,
                    )
                }
            }
        }
        if (onSimilar != null || onAsk != null || onOpen != null) Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            onSimilar?.let { CardAction(Icons.Filled.ImageSearch, stringResource(R.string.action_similar), it) }
            onAsk?.let { CardAction(Icons.Filled.SmartToy, stringResource(R.string.action_ask), it) }
            onOpen?.let { CardAction(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.action_open_ebay), it) }
        }
    }
}

@Composable
private fun PriceLine(l: Listing) {
    val cs = MaterialTheme.colorScheme
    val total = l.total
    val ship = l.shipping
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            formatMoney(total ?: l.price),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        )
        Text(
            when {
                ship == null -> stringResource(R.string.shipping_unknown)
                ship.amount.signum() == 0 -> stringResource(R.string.shipping_free)
                l.calculatedShipping -> stringResource(R.string.shipping_calculated, formatMoney(ship))
                else -> stringResource(R.string.shipping_included, formatMoney(ship))
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (total == null) cs.error else cs.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

// Puntaje IA: el número destacado; sin confianza alta se ve más tenue.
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
private fun CardAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun sellerText(l: Listing): String? = l.seller.feedbackPercent?.let { pct ->
    val n = l.seller.feedbackScore
    if (n != null) stringResource(R.string.seller_feedback_count, formatPercent(pct), n)
    else stringResource(R.string.seller_feedback, formatPercent(pct))
}

private fun storageText(gb: Int): String = if (gb >= 1024 && gb % 1024 == 0) "${gb / 1024} TB" else "$gb GB"
