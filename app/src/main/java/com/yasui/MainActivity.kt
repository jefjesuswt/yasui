package com.yasui

import android.content.Intent
import com.yasui.ui.Shared
import com.yasui.ui.widget.EXTRA_WIDGET
import com.yasui.ui.widget.EXTRA_ITEM
import com.yasui.ui.WidgetOpen
import com.yasui.ui.Opened
import androidx.compose.runtime.mutableStateOf
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yasui.data.AppearanceRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import com.yasui.ui.setup.SetupScreen
import com.yasui.data.secrets.SecretStore
import com.yasui.data.AgentPrefs
import com.yasui.data.hunts.DealNotifier
import com.yasui.domain.Appearance
import com.yasui.ui.YasuiNavHost
import com.yasui.ui.theme.YasuiTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    // Sube cada vez que un aviso de oferta abre la app.
    private val openSaved = mutableIntStateOf(0)
    // Lo último compartido a Yasui (un enlace de la app de eBay).
    private val shared = mutableStateOf<Shared?>(null)
    // Lo último que pidió un widget (chat nuevo, foto, una oferta).
    private val opened = mutableStateOf<Opened?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        enableEdgeToEdge()
        setContent {
            // null hasta la primera lectura de DataStore: así no parpadea el tema.
            val appearance by vm.appearance.collectAsStateWithLifecycle()
            val a = appearance ?: return@setContent
            val setup by vm.needsSetup.collectAsStateWithLifecycle()
            YasuiTheme(
                darkTheme = a.isDark(isSystemInDarkTheme()),
                seed = a.seed,
                dynamicColor = a.dynamic,
            ) {
                // null = aún leyendo; así no asoma la app antes de la configuración guiada.
                when (setup) {
                    null -> Unit
                    true -> SetupScreen(onDone = vm::finishSetup)
                    false -> YasuiNavHost(openSaved.intValue, shared.value, opened.value)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.getBooleanExtra(DealNotifier.EXTRA_OPEN_SAVED, false) == true) openSaved.intValue++
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { shared.value = Shared(it, (shared.value?.n ?: 0) + 1) }
        }
        WidgetOpen.entries.find { it.name == intent?.getStringExtra(EXTRA_WIDGET) }?.let {
            opened.value = Opened(it, intent?.getStringExtra(EXTRA_ITEM), (opened.value?.n ?: 0) + 1)
        }
    }
}

// El tema y si toca la configuración guiada; lo demás vive en el ViewModel de cada destino.
@HiltViewModel
class MainViewModel @Inject constructor(repo: AppearanceRepository, private val agent: AgentPrefs, secrets: SecretStore) : ViewModel() {
    val appearance: StateFlow<Appearance?> =
        repo.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Primera vez sin claves: configuración guiada. Una vez terminada o saltada, no vuelve sola.
    val needsSetup: StateFlow<Boolean?> = combine(agent.settings, secrets.secrets) { a, s -> !a.setupDone && (!s.hasEbay || !s.hasOpenCode) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun finishSetup() {
        viewModelScope.launch { agent.markSetupDone() }
    }
}
