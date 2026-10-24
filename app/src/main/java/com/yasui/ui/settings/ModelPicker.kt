package com.yasui.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yasui.R
import com.yasui.data.opencode.ChatModel
import java.util.Locale

// Hoja con el catálogo: buscador, badges (imagen, gratis, precio) y los que
// aún no tienen adaptador en gris con "Pronto".
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    state: ModelsState,
    selectedId: String?,
    onPick: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.model_pick_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRefresh, enabled = state !is ModelsState.Loading) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.model_refresh))
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text(stringResource(R.string.model_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
        when (state) {
            ModelsState.Loading, ModelsState.Closed -> Box(
                Modifier.fillMaxWidth().heightIn(min = 240.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            is ModelsState.Failed -> Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(errorText(state.error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRefresh) { Text(stringResource(R.string.retry)) }
            }
            is ModelsState.Loaded -> {
                val q = query.trim().lowercase()
                val shown = state.models.filter { q.isEmpty() || q in it.name.lowercase() || q in it.id }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                    items(shown, key = { it.id }) { m ->
                        ModelRow(m, selected = m.id == selectedId, onClick = { onPick(m.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelRow(m: ChatModel, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    ListItem(
        headlineContent = { Text(m.name) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(m.id, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!m.usable) Badge(stringResource(R.string.model_soon))
                    if (m.vision) Badge(stringResource(R.string.model_vision), Icons.Filled.Image)
                    if (m.free) Badge(stringResource(R.string.model_free))
                    else if (m.costIn != null && m.costOut != null) Badge(
                        stringResource(R.string.model_price, price(m.costIn), price(m.costOut))
                    )
                }
            }
        },
        trailingContent = { if (selected) Icon(Icons.Filled.Check, stringResource(R.string.selected), tint = cs.primary) },
        colors = ListItemDefaults.colors(containerColor = cs.surfaceContainerLow),
        modifier = Modifier
            .then(if (m.usable) Modifier.clickable(onClick = onClick) else Modifier.alpha(0.5f)),
    )
}

@Composable
private fun Badge(text: String, icon: ImageVector? = null) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.secondaryContainer, contentColor = cs.onSecondaryContainer, shape = MaterialTheme.shapes.small) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.padding(end = 4.dp).heightIn(max = 14.dp))
            Text(text, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun price(v: Double): String = String.format(Locale.US, if (v < 1) "%.2f" else "%.1f", v)
