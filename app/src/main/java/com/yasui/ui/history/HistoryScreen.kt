package com.yasui.ui.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.ChatMood
import com.yasui.domain.ChatSummary
import com.yasui.domain.ChatTopic
import com.yasui.domain.isStale
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// Historial: cada chat con el icono de lo que se buscaba, el color y la forma
// de cómo salió, la vista previa y el dato que importa.
@Composable
fun HistoryScreen(onBack: () -> Unit, onOpened: () -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<ChatSummary?>(null) }
    YasuiScaffold(
        title = stringResource(R.string.history_title),
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.newChat(); onOpened() },
                icon = { Icon(Icons.Filled.Edit, null) },
                text = { Text(stringResource(R.string.new_chat)) },
            )
        },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item { SearchField(vm) }
            item { MoodFilters(s, vm::setMood) }
            val groups = s.groups
            when {
                groups == null -> Unit
                groups.isEmpty() -> item {
                    EmptyState(
                        icon = Icons.Outlined.Search,
                        title = stringResource(if (s.total == 0) R.string.history_empty_title else R.string.history_no_match),
                        body = if (s.total == 0) stringResource(R.string.history_empty_body) else "",
                    )
                }
                else -> groups.forEach { (day, chats) ->
                    item(key = day.name) {
                        Text(
                            stringResource(day.label), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(chats, key = { it.id }) { c ->
                        ChatRow(c, s.now, onOpen = { vm.open(c.id); onOpened() }, onDelete = { toDelete = c })
                    }
                }
            }
        }
    }
    toDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(c.title) },
            confirmButton = { TextButton(onClick = { vm.delete(c.id); toDelete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SearchField(vm: HistoryViewModel) {
    val cs = MaterialTheme.colorScheme
    TextField(
        state = vm.query,
        placeholder = { Text(stringResource(R.string.history_search)) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = if (vm.query.text.isNotEmpty()) {
            { IconButton(onClick = { vm.query.edit { replace(0, length, "") } }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }
        } else null,
        lineLimits = TextFieldLineLimits.SingleLine,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun MoodFilters(s: HistoryUiState, onMood: (ChatMood?) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(selected = s.mood == null, onClick = { onMood(null) }, label = { Text(stringResource(R.string.history_all, s.total)) })
        }
        items(ChatMood.entries.filter { (s.counts[it] ?: 0) > 0 }) { m ->
            val (bg, _) = m.colors()
            FilterChip(
                selected = s.mood == m,
                onClick = { onMood(m) },
                leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(bg)) },
                label = { Text("${stringResource(m.label)} ${s.counts[m] ?: 0}") },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(c: ChatSummary, now: Long, onOpen: () -> Unit, onDelete: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var menu by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val (bg, fg) = c.mood.colors()
            Surface(color = bg, contentColor = fg, shape = c.mood.shape(), modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(c.topic.icon, null, Modifier.size(24.dp)) }
            }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        timeLabel(c.updatedAt, now), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (c.preview.isNotEmpty()) Text(
                    if (c.previewIsUser) stringResource(R.string.history_you, c.preview) else c.preview,
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MoodTag(c)
                    if (isStale(c.pricesAt, now)) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.padding(start = 10.dp).size(14.dp), tint = cs.tertiary)
                        Text(
                            agoText(c.pricesAt!!, now), style = MaterialTheme.typography.labelSmall, color = cs.tertiary,
                            maxLines = 1, modifier = Modifier.padding(start = 4.dp).weight(1f, fill = false),
                        )
                    }
                    Box(Modifier.weight(1f))
                    Thumbs(c.thumbs)
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete)) },
                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}

// "Ganga · $79.99": cómo salió y el dato que importa.
@Composable
private fun MoodTag(c: ChatSummary) {
    val (bg, fg) = c.mood.colors()
    val detail = c.bestTotal?.let { formatMoney(it) } ?: c.bestScore?.let { String.format(Locale.US, "%.1f", it) }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.small) {
        Text(
            listOfNotNull(stringResource(c.mood.label), detail).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

// Miniaturas de las elecciones, superpuestas.
@Composable
private fun Thumbs(urls: List<String>) {
    Box {
        urls.forEachIndexed { i, u ->
            AsyncImage(
                u, null, contentScale = ContentScale.Crop,
                modifier = Modifier.offset(x = (i * 18).dp).size(26.dp).clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
        Box(Modifier.size(width = (26 + (urls.size - 1).coerceAtLeast(0) * 18).dp, height = 26.dp))
    }
}

@Composable
private fun agoText(t: Long, now: Long): String {
    val h = ((now - t) / HOUR_MS).toInt()
    return if (h < 48) pluralStringResource(R.plurals.prices_hours_ago, h, h)
    else pluralStringResource(R.plurals.prices_days_ago, h / 24, h / 24)
}

private fun timeLabel(t: Long, now: Long): String =
    if (now - t < DAY_MS) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t))
    else DateFormat.getDateInstance(DateFormat.SHORT).format(Date(t))

private const val HOUR_MS = 60 * 60 * 1000L
private const val DAY_MS = 24 * HOUR_MS

// Colores por rol del tema (funcionan con cualquier semilla y con Material You).
@Composable
private fun ChatMood.colors(): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (this) {
        ChatMood.GREAT -> cs.primaryContainer to cs.onPrimaryContainer
        ChatMood.GOOD -> cs.secondaryContainer to cs.onSecondaryContainer
        ChatMood.TOUGH -> cs.tertiaryContainer to cs.onTertiaryContainer
        ChatMood.NONE -> cs.errorContainer to cs.onErrorContainer
        ChatMood.OPEN -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
}

// Forma expresiva de Material 3 según cómo salió: más "pétalos", mejor resultado.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatMood.shape(): Shape = when (this) {
    ChatMood.GREAT -> MaterialShapes.Cookie9Sided
    ChatMood.GOOD -> MaterialShapes.Cookie6Sided
    ChatMood.TOUGH -> MaterialShapes.Sunny
    ChatMood.NONE -> MaterialShapes.Cookie4Sided
    ChatMood.OPEN -> MaterialShapes.Circle
}.toShape()

private val ChatMood.label: Int
    get() = when (this) {
        ChatMood.GREAT -> R.string.mood_great
        ChatMood.GOOD -> R.string.mood_good
        ChatMood.TOUGH -> R.string.mood_tough
        ChatMood.NONE -> R.string.mood_none
        ChatMood.OPEN -> R.string.mood_open
    }

private val ChatTopic.icon: ImageVector
    get() = when (this) {
        ChatTopic.GPU -> Icons.Outlined.Memory
        ChatTopic.MINI_PC -> Icons.Outlined.Computer
        ChatTopic.LAPTOP -> Icons.Outlined.Laptop
        ChatTopic.MONITOR -> Icons.Outlined.Monitor
        ChatTopic.PHONE -> Icons.Outlined.Smartphone
        ChatTopic.AUDIO -> Icons.Outlined.Headphones
        ChatTopic.OTHER -> Icons.Outlined.Category
    }

private val DayGroup.label: Int
    get() = when (this) {
        DayGroup.TODAY -> R.string.day_today
        DayGroup.YESTERDAY -> R.string.day_yesterday
        DayGroup.WEEK -> R.string.day_week
        DayGroup.OLDER -> R.string.day_older
    }
