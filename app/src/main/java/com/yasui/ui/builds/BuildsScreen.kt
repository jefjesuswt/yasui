package com.yasui.ui.builds

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yasui.R
import com.yasui.data.builds.BuildStore
import com.yasui.domain.Build
import com.yasui.domain.BuildKind
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.LeadingCircle
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiListRow
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class BuildsViewModel @Inject constructor(private val store: BuildStore) : ViewModel() {
    // null = aún leyendo el disco.
    val builds: StateFlow<List<Build>?> = store.builds

    init {
        viewModelScope.launch { store.load() }
    }
}

// Pestaña Presupuestos: Guardados primero, luego por último cambio.
@Composable
fun BuildsScreen(onOpen: (String) -> Unit, vm: BuildsViewModel = hiltViewModel()) {
    val builds by vm.builds.collectAsStateWithLifecycle()
    BuildsContent(builds, onOpen)
}

@Composable
fun BuildsContent(builds: List<Build>?, onOpen: (String) -> Unit) {
    YasuiScaffold(title = stringResource(R.string.tab_builds)) {
        if (builds == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
            return@YasuiScaffold
        }
        val saved = builds.firstOrNull { it.kind == BuildKind.SAVED }
        val projects = builds.filter { it.kind == BuildKind.PROJECT }.sortedByDescending { it.updatedAt }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            saved?.let { s ->
                item(key = s.id) {
                    YasuiListRow(
                        title = stringResource(R.string.builds_saved),
                        subtitle = pluralStringResource(R.plurals.build_items, s.items.size, s.items.size),
                        leading = { LeadingCircle(Icons.Outlined.Bookmarks) },
                        onOpen = { onOpen(s.id) },
                    )
                }
            }
            item(key = "label") { SectionLabel(stringResource(R.string.tab_builds)) }
            if (projects.isEmpty()) item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.RequestQuote,
                    title = stringResource(R.string.builds_empty_title),
                    body = stringResource(R.string.builds_empty_body),
                )
            }
            items(projects, key = { it.id }) { b ->
                YasuiListRow(
                    title = b.name,
                    subtitle = buildSubtitle(b),
                    leading = { LeadingCircle(Icons.Outlined.RequestQuote) },
                    onOpen = { onOpen(b.id) },
                )
            }
        }
    }
}

@Composable
private fun buildSubtitle(b: Build): String {
    val parts = pluralStringResource(R.plurals.build_slots, b.slots.size, b.slots.size)
    val total = b.total?.let { formatMoney(it) } ?: return parts
    val budget = b.budget?.let { stringResource(R.string.build_of_budget, total, formatMoney(it)) } ?: total
    return "$parts · $budget"
}
