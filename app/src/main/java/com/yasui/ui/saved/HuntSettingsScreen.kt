package com.yasui.ui.saved

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yasui.R
import com.yasui.data.hunts.HuntStore
import com.yasui.domain.ConditionGroup
import com.yasui.domain.HUNT_EVERY
import com.yasui.domain.Hunt
import com.yasui.domain.HuntRule
import com.yasui.domain.Money
import com.yasui.ui.builds.scoreText
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HuntSettingsViewModel @Inject constructor(private val store: HuntStore, saved: SavedStateHandle) : ViewModel() {
    private val id: String = saved.get<String>("id").orEmpty()

    // null mientras carga; Missing si se borró.
    val hunt: StateFlow<HuntLoad> = store.hunts.map { all ->
        if (all == null) HuntLoad.Loading else all.firstOrNull { it.id == id }?.let { HuntLoad.Ready(it) } ?: HuntLoad.Missing
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HuntLoad.Loading)

    init {
        viewModelScope.launch { store.load() }
    }

    fun save(edited: Hunt, onDone: () -> Unit) {
        viewModelScope.launch {
            store.update(id) { edited.copy(id = it.id, createdAt = it.createdAt, lastRunAt = it.lastRunAt, alerted = it.alerted, lastMatch = it.lastMatch) }
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            store.delete(id)
            onDone()
        }
    }
}

sealed interface HuntLoad {
    data object Loading : HuntLoad
    data object Missing : HuntLoad
    data class Ready(val hunt: Hunt) : HuntLoad
}

private enum class RuleKind { PRICE, CHEAPER, SCORE }

@Composable
fun HuntSettingsScreen(onBack: () -> Unit, vm: HuntSettingsViewModel = hiltViewModel()) {
    val load by vm.hunt.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf(false) }
    var draft by remember { mutableStateOf<Hunt?>(null) }
    YasuiScaffold(
        title = stringResource(R.string.hunt_settings),
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        actions = {
            if (load is HuntLoad.Ready) {
                IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.hunt_delete)) }
                TextButton(onClick = { draft?.let { vm.save(it, onBack) } }, enabled = draft != null) { Text(stringResource(R.string.save)) }
            }
        },
    ) {
        when (val l = load) {
            HuntLoad.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            HuntLoad.Missing -> Text(stringResource(R.string.hunt_gone), Modifier.align(Alignment.Center))
            is HuntLoad.Ready -> HuntForm(l.hunt, onDraft = { draft = it })
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.hunt_delete_title)) },
        text = { Text(stringResource(R.string.hunt_delete_body)) },
        confirmButton = { TextButton(onClick = { deleting = false; vm.delete(onBack) }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
// Informa lo editado (null si no es válido): Guardar vive en la barra superior.
private fun HuntForm(h: Hunt, onDraft: (Hunt?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var name by rememberSaveable { mutableStateOf(h.name) }
    var query by rememberSaveable { mutableStateOf(h.query.q) }
    var every by rememberSaveable { mutableIntStateOf(h.everyHours) }
    var kind by rememberSaveable {
        mutableStateOf(when (h.rule) { is HuntRule.AtOrBelow -> RuleKind.PRICE; is HuntRule.CheaperThan -> RuleKind.CHEAPER; is HuntRule.MinScore -> RuleKind.SCORE })
    }
    var price by rememberSaveable { mutableStateOf((h.rule as? HuntRule.AtOrBelow)?.price?.amount?.toPlainString().orEmpty()) }
    var percent by rememberSaveable { mutableFloatStateOf((h.rule as? HuntRule.CheaperThan)?.percent?.toFloat() ?: 80f) }
    var score by rememberSaveable { mutableFloatStateOf((h.rule as? HuntRule.MinScore)?.rating?.toFloat() ?: 9f) }
    var conditions by rememberSaveable { mutableStateOf(h.query.conditions.map { it.name }.toSet()) }
    var notify by rememberSaveable { mutableStateOf(h.notify) }
    var quiet by rememberSaveable { mutableStateOf(h.quiet) }
    var telegram by rememberSaveable { mutableStateOf(h.telegram) }
    val priceValue = price.trim().replace(',', '.').toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    val valid = name.isNotBlank() && query.isNotBlank() && (kind != RuleKind.PRICE || priceValue != null)
    val rule = when (kind) {
        RuleKind.PRICE -> HuntRule.AtOrBelow(Money(priceValue ?: BigDecimal.ONE, "USD"))
        RuleKind.CHEAPER -> HuntRule.CheaperThan(percent.toInt())
        RuleKind.SCORE -> HuntRule.MinScore((score * 10).toInt() / 10.0)
    }
    val edited = h.copy(
        name = name.trim(), everyHours = every, rule = rule, notify = notify, quiet = quiet, telegram = telegram,
        query = h.query.copy(q = query.trim(), conditions = conditions.map { ConditionGroup.valueOf(it) }.toSet()),
    )
    SideEffect { onDraft(if (valid) edited else null) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.build_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.hunt_query)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
            item { SectionLabel(stringResource(R.string.hunt_check_ebay)) }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    HUNT_EVERY.forEachIndexed { i, f ->
                        SegmentedButton(selected = every == f, onClick = { every = f }, shape = SegmentedButtonDefaults.itemShape(i, HUNT_EVERY.size)) { Text("${f} h") }
                    }
                }
                Text(
                    stringResource(R.string.hunt_cost_hint), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item { SectionLabel(stringResource(R.string.hunt_alert_when)) }
            item {
                Column {
                    RuleRow(kind == RuleKind.PRICE, R.string.hunt_rule_price, R.string.hunt_rule_price_sub) { kind = RuleKind.PRICE }
                    RuleRow(kind == RuleKind.CHEAPER, R.string.hunt_rule_cheaper, R.string.hunt_rule_cheaper_sub) { kind = RuleKind.CHEAPER }
                    RuleRow(kind == RuleKind.SCORE, R.string.hunt_rule_score, R.string.hunt_rule_score_sub) { kind = RuleKind.SCORE }
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        when (kind) {
                            RuleKind.PRICE -> OutlinedTextField(
                                price, { price = it }, label = { Text(stringResource(R.string.hunt_target)) }, prefix = { Text("$") },
                                singleLine = true, isError = priceValue == null,
                                supportingText = if (priceValue == null) { { Text(stringResource(R.string.build_limit_invalid)) } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                            )
                            RuleKind.CHEAPER -> SliderRow(stringResource(R.string.hunt_percent_label), "${percent.toInt()}%") {
                                Slider(percent, { percent = it }, valueRange = 50f..95f, steps = 8)
                            }
                            RuleKind.SCORE -> SliderRow(stringResource(R.string.hunt_score_label), scoreText((score * 10).toInt() / 10.0)) {
                                Slider(score, { score = it }, valueRange = 7f..10f)
                            }
                        }
                        Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Text(stringResource(R.string.hunt_alert_for, ruleText(rule)), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
            item { SectionLabel(stringResource(R.string.hunt_filters)) }
            item {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ConditionGroup.NEW to R.string.condition_new, ConditionGroup.REFURBISHED to R.string.condition_refurbished, ConditionGroup.USED to R.string.condition_used).forEach { (c, label) ->
                        FilterChip(
                            selected = c.name in conditions,
                            onClick = { conditions = if (c.name in conditions) conditions - c.name else conditions + c.name },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
                Text(stringResource(R.string.hunt_conditions_hint), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
            item { SectionLabel(stringResource(R.string.hunt_notify)) }
            item { SwitchRow(R.string.hunt_notify_phone, R.string.hunt_notify_phone_sub, notify) { notify = it } }
            item { SwitchRow(R.string.hunt_quiet, R.string.hunt_quiet_sub, quiet) { quiet = it } }
            item { SwitchRow(R.string.hunt_telegram, R.string.hunt_telegram_sub, telegram) { telegram = it } }
        }
    }
}

@Composable
private fun RuleRow(selected: Boolean, title: Int, sub: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(start = 4.dp)) {
            Text(stringResource(title))
            Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SliderRow(label: String, value: String, slider: @Composable () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value, fontWeight = FontWeight.SemiBold)
        }
        slider()
    }
}

@Composable
private fun SwitchRow(title: Int, sub: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title))
            Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}
