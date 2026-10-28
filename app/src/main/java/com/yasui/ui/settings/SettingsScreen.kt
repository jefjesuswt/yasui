package com.yasui.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.ui.common.ModelPickerSheet
import com.yasui.ui.common.ModelsState
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.domain.Seed
import com.yasui.domain.ThemeMode
import com.yasui.ui.common.RadioDialog
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.theme.color

// Destino del NavHost: conecta el ViewModel con la pantalla sin estado.
@Composable
fun SettingsScreen(onOpenMemory: () -> Unit, onOpenSetup: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    SettingsContent(state = state, actions = vm, onOpenMemory = onOpenMemory, onOpenSetup = onOpenSetup)
}

// Lo que la pantalla puede pedir. El ViewModel lo implementa; una preview o
// un test de UI pueden pasar otra cosa.
interface SettingsActions {
    fun setThemeMode(mode: ThemeMode)
    fun setSeed(seed: Seed)
    fun setDynamic(on: Boolean)
    fun setShowAuctions(on: Boolean)
    fun setLanguage(tag: String)
    fun onEbayClientId(v: String)
    fun onEbayClientSecret(v: String)
    fun testEbay()
    fun saveEbay()
    fun forgetEbaySecret()
    fun onOpenCodeKey(v: String)
    fun setPlan(plan: OpenCodePlan)
    fun testOpenCode()
    fun saveOpenCode()
    fun forgetOpenCodeKey()
    fun onTavilyKey(v: String)
    fun testTavily()
    fun saveTavily()
    fun forgetTavilyKey()
    fun onTelegramToken(v: String)
    fun saveTelegram()
    fun linkTelegram()
    fun testTelegram()
    fun forgetTelegram()
    fun openModels(refresh: Boolean = false)
    fun closeModels()
    fun pickModel(id: String)
    fun onCountry(v: String)
    fun onZip(v: String)
    fun saveCourier()
    fun messageShown()
}

// Filas estilo Mihon (icono plano, sin círculo), igual que Nimbo.
@Composable
fun SettingsContent(state: SettingsUiState, actions: SettingsActions, onOpenMemory: () -> Unit, onOpenSetup: () -> Unit) {
    // Diálogos abiertos: estado efímero de la pantalla, sobrevive a rotar.
    var themeDlg by rememberSaveable { mutableStateOf(false) }
    var langDlg by rememberSaveable { mutableStateOf(false) }
    var aboutDlg by rememberSaveable { mutableStateOf(false) }
    val a = state.appearance
    val f = state.forms
    val cs = MaterialTheme.colorScheme
    val snack = remember { SnackbarHostState() }
    val savedText = f.message?.let { stringResource(it.text) }
    LaunchedEffect(f.message) {
        if (savedText != null) {
            snack.showSnackbar(savedText)
            actions.messageShown()
        }
    }

    YasuiScaffold(title = stringResource(R.string.tab_more), snack = snack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Group(stringResource(R.string.setup_group)) {
                    PrefRow(
                        icon = Icons.Filled.Checklist, title = stringResource(R.string.setup_row),
                        sub = stringResource(R.string.setup_row_sub),
                        onClick = onOpenSetup
                    )
                }
                Group(stringResource(R.string.settings_ebay)) {
                    EbaySection(f.ebay, actions::onEbayClientId, actions::onEbayClientSecret, actions::forgetEbaySecret, actions::testEbay, actions::saveEbay)
                }
                Group(stringResource(R.string.settings_opencode)) {
                    OpenCodeSection(f.openCode, actions::onOpenCodeKey, actions::forgetOpenCodeKey, actions::setPlan, actions::testOpenCode, actions::saveOpenCode)
                    PrefRow(
                        icon = Icons.Filled.SmartToy, title = stringResource(R.string.settings_model),
                        sub = f.modelId ?: stringResource(R.string.model_none),
                        onClick = { actions.openModels() }
                    )
                }
                Group(stringResource(R.string.settings_tavily)) {
                    TavilySection(f.tavily, actions::onTavilyKey, actions::forgetTavilyKey, actions::testTavily, actions::saveTavily)
                }
                Group(stringResource(R.string.settings_memory)) {
                    PrefRow(
                        icon = Icons.Filled.Psychology, title = stringResource(R.string.settings_memory),
                        sub = stringResource(R.string.memory_sub),
                        onClick = onOpenMemory
                    )
                }
                Group(stringResource(R.string.settings_telegram)) {
                    TelegramSection(f.telegram, actions::onTelegramToken, actions::saveTelegram, actions::linkTelegram, actions::testTelegram, actions::forgetTelegram)
                }
                Group(stringResource(R.string.settings_courier)) {
                    CourierSection(f.courier, actions::onCountry, actions::onZip, actions::saveCourier)
                    PrefRow(
                        icon = Icons.Filled.Gavel, title = stringResource(R.string.settings_auctions),
                        sub = stringResource(R.string.settings_auctions_sub),
                        trailing = { Switch(state.showAuctions, { actions.setShowAuctions(it) }) },
                    )
                }
                Group(stringResource(R.string.settings_appearance)) {
                    PrefRow(
                        icon = Icons.Filled.Palette, title = stringResource(R.string.settings_theme),
                        sub = stringResource(a.themeMode.label),
                        onClick = { themeDlg = true }
                    )
                    PrefRow(
                        icon = Icons.Filled.Palette, title = stringResource(R.string.settings_dynamic),
                        sub = stringResource(R.string.settings_dynamic_sub),
                        trailing = { Switch(a.dynamic, { actions.setDynamic(it) }) }
                    )
                    if (state.language != null) PrefRow(
                        icon = Icons.Filled.Language, title = stringResource(R.string.settings_language),
                        sub = Languages.firstOrNull { it.first == state.language }?.second
                            ?: stringResource(R.string.theme_system),
                        onClick = { langDlg = true }
                    )
                    if (a.seedsVisible) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(stringResource(R.string.settings_seed), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.settings_seed_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                            Row(Modifier.padding(top = 12.dp)) {
                                Seed.entries.forEach { s ->
                                    SeedSwatch(s, selected = a.seed == s, onClick = { actions.setSeed(s) }, Modifier.weight(1f))
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
                Group(stringResource(R.string.settings_about)) {
                    PrefRow(
                        icon = Icons.Filled.Info, title = stringResource(R.string.settings_about_app),
                        sub = stringResource(R.string.version, state.version),
                        onClick = { aboutDlg = true }
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (themeDlg) RadioDialog(
        title = stringResource(R.string.settings_theme),
        options = ThemeMode.entries.map { it.name to stringResource(it.label) },
        initial = a.themeMode.name,
        onDismiss = { themeDlg = false },
        onConfirm = { themeDlg = false; actions.setThemeMode(ThemeMode.valueOf(it)) }
    )
    if (langDlg) RadioDialog(
        title = stringResource(R.string.settings_language),
        options = listOf("" to stringResource(R.string.theme_system)) + Languages,
        initial = state.language.orEmpty(),
        onDismiss = { langDlg = false },
        onConfirm = { langDlg = false; actions.setLanguage(it) }
    )
    if (aboutDlg) AboutDialog(version = state.version, onDismiss = { aboutDlg = false })
    if (f.models != ModelsState.Closed) ModelPickerSheet(
        state = f.models,
        selectedId = f.modelId,
        onPick = { actions.pickModel(it) },
        onRefresh = { actions.openModels(refresh = true) },
        onDismiss = actions::closeModels,
    )
}

private val SettingsMessage.text: Int
    get() = when (this) {
        SettingsMessage.EBAY_SAVED -> R.string.saved_ebay
        SettingsMessage.OPENCODE_SAVED -> R.string.saved_opencode
        SettingsMessage.TAVILY_SAVED -> R.string.saved_tavily
        SettingsMessage.COURIER_SAVED -> R.string.saved_courier
        SettingsMessage.MODEL_SAVED -> R.string.saved_model
    }

// Cada idioma con su propio nombre. "" = el del sistema.
private val Languages = listOf("en" to "English", "es" to "Español")

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

private val Seed.label: Int
    get() = when (this) {
        Seed.OCEAN -> R.string.seed_ocean
        Seed.MEADOW -> R.string.seed_meadow
        Seed.DUSK -> R.string.seed_dusk
    }

@Composable
private fun SeedSwatch(seed: Seed, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(seed.color),
            contentAlignment = Alignment.Center
        ) {
            // Blanco sobre la muestra: las tres semillas son tonos medios.
            if (selected) Icon(
                Icons.Filled.Check, stringResource(R.string.item_selected),
                tint = Color.White, modifier = Modifier.size(28.dp)
            )
        }
        Text(stringResource(seed.label), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    SectionLabel(title)
    Column(Modifier.padding(horizontal = 8.dp)) { content() }
}

// Fila estilo Mihon: icono plano sin círculo, como M3 Settings.
@Composable
private fun PrefRow(
    icon: ImageVector,
    title: String,
    sub: String,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}
