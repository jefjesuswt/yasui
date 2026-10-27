package com.yasui.ui.builds

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yasui.R
import com.yasui.data.builds.BuildStore
import com.yasui.data.ebay.Clock
import com.yasui.domain.Build
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildKind
import com.yasui.domain.BuildOp
import com.yasui.domain.Money
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.formatMoney
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class BuildsViewModel @Inject constructor(private val store: BuildStore, private val clock: Clock) : ViewModel() {
    // null = aún leyendo el disco.
    val builds: StateFlow<List<Build>?> = store.builds

    init {
        viewModelScope.launch { store.load() }
    }

    fun now() = clock.nowMs()

    fun create(name: String, budget: BigDecimal?, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val r = store.edit(null, listOf(BuildOp.Create(name, budget)))
            if (r is BuildEdit.Ok) onCreated(r.build.id)
        }
    }
}

// Pestaña Presupuestos: resumen de lo comprometido y una tarjeta por presupuesto.
@Composable
fun BuildsScreen(onOpen: (String) -> Unit, vm: BuildsViewModel = hiltViewModel()) {
    val builds by vm.builds.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    BuildsContent(builds, now = vm.now(), onOpen = onOpen, onNew = { creating = true })
    if (creating) BudgetSheet(
        build = null,
        onDismiss = { creating = false },
        onSave = { name, budget -> creating = false; vm.create(name, budget, onOpen) },
    )
}

@Composable
fun BuildsContent(builds: List<Build>?, now: Long, onOpen: (String) -> Unit, onNew: () -> Unit) {
    YasuiScaffold(
        title = stringResource(R.string.tab_builds),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNew,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(stringResource(R.string.build_new)) },
            )
        },
    ) {
        if (builds == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
            return@YasuiScaffold
        }
        val projects = builds.filter { it.kind == BuildKind.PROJECT }.sortedByDescending { it.updatedAt }
        if (projects.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.RequestQuote,
                title = stringResource(R.string.builds_empty_title),
                body = stringResource(R.string.builds_empty_body),
                modifier = Modifier.align(Alignment.Center),
            )
            return@YasuiScaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "summary") { Summary(projects) }
            item(key = "label") { SectionLabel(stringResource(R.string.builds_yours)) }
            items(projects, key = { it.id }) { b -> BudgetCard(b, now, onClick = { onOpen(b.id) }) }
        }
    }
}

// Lo comprometido entre todos los presupuestos (solo los que tienen monto suman al tope).
@Composable
private fun Summary(projects: List<Build>) {
    val total = projects.mapNotNull { it.total?.amount }.fold(BigDecimal.ZERO, BigDecimal::add)
    val limit = projects.mapNotNull { it.budget?.amount }.fold(BigDecimal.ZERO, BigDecimal::add)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            pluralStringResource(R.plurals.builds_committed, projects.size, projects.size),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(usd(total), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            if (limit.signum() > 0) Text(
                stringResource(R.string.build_of, usd(limit)), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            )
        }
        if (limit.signum() > 0) BudgetBar(Money(total, "USD"), Money(limit, "USD"), Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun BudgetCard(b: Build, now: Long, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = onClick,
        colors = CardDefaults.outlinedCardColors(containerColor = cs.surfaceContainerLow),
        border = BorderStroke(1.dp, cs.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(b.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(b.total?.let { formatMoney(it) } ?: usd(BigDecimal.ZERO), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    cardMeta(b, now), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                b.budget?.let { Text(stringResource(R.string.build_of, formatMoney(it)), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
            }
            if (b.budget != null) BudgetBar(b.total, b.budget, Modifier.padding(top = 12.dp))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusLine(b.total, b.budget, Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    b.slots.mapNotNull { it.pick }.take(4).forEach { Thumb(it.imageUrl, 28.dp) }
                }
            }
        }
    }
}

@Composable
private fun cardMeta(b: Build, now: Long): String {
    val parts = pluralStringResource(R.plurals.build_slots, b.slots.size, b.slots.size)
    val packs = if (b.packs.isEmpty()) null else pluralStringResource(R.plurals.build_packs, b.packs.size, b.packs.size)
    val edited = stringResource(R.string.build_edited, DateUtils.getRelativeTimeSpanString(b.updatedAt, now, DateUtils.MINUTE_IN_MILLIS).toString())
    return listOfNotNull(parts, packs, edited).joinToString(" · ")
}

// Crear o editar: nombre obligatorio y monto opcional (mayor que 0).
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetSheet(build: Build?, onDismiss: () -> Unit, onSave: (String, BigDecimal?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(build?.name.orEmpty()) }
    var limit by rememberSaveable { mutableStateOf(build?.budget?.amount?.toPlainString().orEmpty()) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val limitValue = limit.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
    val nameOk = name.isNotBlank()
    val limitOk = limit.isBlank() || (limitValue != null && limitValue.signum() > 0)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(if (build == null) R.string.build_new else R.string.build_edit), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                name, { name = it.take(40) },
                label = { Text(stringResource(R.string.build_name)) },
                placeholder = { Text(stringResource(R.string.build_name_hint)) },
                singleLine = true, isError = tried && !nameOk,
                supportingText = if (tried && !nameOk) { { Text(stringResource(R.string.build_name_required)) } } else null,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                limit, { limit = it },
                label = { Text(stringResource(R.string.build_budget_usd)) },
                placeholder = { Text(stringResource(R.string.build_limit_optional)) },
                prefix = { Text("$") },
                singleLine = true, isError = !limitOk,
                supportingText = if (!limitOk) { { Text(stringResource(R.string.build_limit_invalid)) } } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { tried = true; if (nameOk && limitOk) onSave(name.trim(), limitValue) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (build == null) R.string.build_create else R.string.save)) }
        }
    }
}
