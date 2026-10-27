package com.yasui.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.ui.common.ModelPickerSheet
import com.yasui.ui.common.ModelsState
import com.yasui.ui.settings.CourierSection
import com.yasui.ui.settings.EbaySection
import com.yasui.ui.settings.OpenCodeSection
import com.yasui.ui.settings.SettingsViewModel
import com.yasui.ui.settings.TavilySection

// Configuración guiada: los mismos formularios de Ajustes, uno por paso, con
// instrucciones para conseguir cada key. Nada bloquea: se puede saltar.
private enum class Step { WELCOME, EBAY, OPENCODE, COURIER, TAVILY }

@Composable
fun SetupScreen(onDone: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val f = s.forms
    val uri = LocalUriHandler.current
    var i by rememberSaveable { mutableIntStateOf(0) }
    val step = Step.entries[i]
    val last = i == Step.entries.lastIndex
    Scaffold { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            if (step != Step.WELCOME) Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(stringResource(R.string.setup_step, i, Step.entries.size - 1), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress = { i / (Step.entries.size - 1f) }, drawStopIndicator = {}, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    Step.WELCOME -> Welcome()
                    Step.EBAY -> {
                        Intro(R.string.setup_ebay_title, R.array.setup_ebay_steps, done = f.ebay.secretStored && f.ebay.clientId.isNotBlank())
                        Link(R.string.setup_ebay_link) { uri.openUri("https://developer.ebay.com/my/keys") }
                        EbaySection(f.ebay, vm::onEbayClientId, vm::onEbayClientSecret, vm::forgetEbaySecret, vm::testEbay, vm::saveEbay)
                    }
                    Step.OPENCODE -> {
                        Intro(R.string.setup_opencode_title, R.array.setup_opencode_steps, done = f.openCode.keyStored && f.modelId != null)
                        Link(R.string.setup_opencode_link) { uri.openUri("https://opencode.ai") }
                        OpenCodeSection(f.openCode, vm::onOpenCodeKey, vm::forgetOpenCodeKey, vm::setPlan, vm::testOpenCode, vm::saveOpenCode)
                        OutlinedButton(onClick = { vm.openModels() }, enabled = f.openCode.keyStored, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            Icon(Icons.Filled.SmartToy, null, Modifier.size(18.dp))
                            Text(f.modelId ?: stringResource(R.string.setup_pick_model), Modifier.padding(start = 8.dp))
                        }
                    }
                    Step.COURIER -> {
                        Intro(R.string.setup_courier_title, R.array.setup_courier_steps, done = f.courier.zip.isNotBlank() && !f.courier.dirty)
                        CourierSection(f.courier, vm::onCountry, vm::onZip, vm::saveCourier)
                    }
                    Step.TAVILY -> {
                        Intro(R.string.setup_tavily_title, R.array.setup_tavily_steps, done = f.tavily.keyStored)
                        Link(R.string.setup_tavily_link) { uri.openUri("https://tavily.com") }
                        TavilySection(f.tavily, vm::onTavilyKey, vm::forgetTavilyKey, vm::testTavily, vm::saveTavily)
                    }
                }
                Spacer(Modifier.size(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) TextButton(onClick = { i-- }) { Text(stringResource(R.string.setup_back)) }
                Spacer(Modifier.weight(1f))
                if (!last) TextButton(onClick = onDone) { Text(stringResource(R.string.setup_later)) }
                Button(onClick = { if (last) onDone() else i++ }, modifier = Modifier.padding(start = 8.dp)) {
                    Text(stringResource(when { i == 0 -> R.string.setup_start; last -> R.string.setup_finish; else -> R.string.setup_next }))
                }
            }
        }
    }
    if (f.models != ModelsState.Closed) ModelPickerSheet(
        state = f.models,
        selectedId = f.modelId,
        onPick = vm::pickModel,
        onRefresh = { vm.openModels(refresh = true) },
        onDismiss = vm::closeModels,
    )
}

@Composable
private fun Welcome() {
    Column(Modifier.fillMaxWidth().padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.ic_yasui), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.setup_welcome_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.setup_welcome_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// Título, pasos numerados y una marca si ese paso ya está hecho.
@Composable
private fun Intro(title: Int, steps: Int, done: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (done) Icon(Icons.Filled.CheckCircle, stringResource(R.string.setup_done), tint = cs.primary)
    }
    stringArrayResource(steps).forEachIndexed { n, t ->
        Row {
            Text("${n + 1}.", fontWeight = FontWeight.SemiBold, color = cs.primary, modifier = Modifier.padding(end = 8.dp))
            Text(t, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Link(label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
        Text(stringResource(label), Modifier.padding(start = 8.dp))
    }
}
