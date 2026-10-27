package com.yasui

import android.content.Intent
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        enableEdgeToEdge()
        setContent {
            // null hasta la primera lectura de DataStore: así no parpadea el tema.
            val appearance by vm.appearance.collectAsStateWithLifecycle()
            val a = appearance ?: return@setContent
            YasuiTheme(
                darkTheme = a.isDark(isSystemInDarkTheme()),
                seed = a.seed,
                dynamicColor = a.dynamic,
            ) { YasuiNavHost(openSaved.intValue) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.getBooleanExtra(DealNotifier.EXTRA_OPEN_SAVED, false) == true) openSaved.intValue++
    }
}

// Solo el tema: lo demás vive en el ViewModel de cada destino.
@HiltViewModel
class MainViewModel @Inject constructor(repo: AppearanceRepository) : ViewModel() {
    val appearance: StateFlow<Appearance?> =
        repo.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
