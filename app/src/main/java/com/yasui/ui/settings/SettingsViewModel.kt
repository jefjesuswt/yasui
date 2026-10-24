package com.yasui.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.BuildConfig
import com.yasui.data.AppLocale
import com.yasui.data.AppearanceRepository
import com.yasui.domain.Appearance
import com.yasui.domain.Seed
import com.yasui.domain.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val appearance: Appearance = Appearance(),
    // null = el sistema no permite idioma por app (< Android 13).
    val language: String? = null,
    val version: String = "",
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appearance: AppearanceRepository,
    private val locale: AppLocale,
) : ViewModel() {

    val state: StateFlow<SettingsUiState> = appearance.appearance
        .map { SettingsUiState(it, language(), BuildConfig.VERSION_NAME) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { appearance.setThemeMode(mode) }
    fun setSeed(seed: Seed) = viewModelScope.launch { appearance.setSeed(seed) }
    fun setDynamic(on: Boolean) = viewModelScope.launch { appearance.setDynamic(on) }

    // Cambiarlo recrea la Activity; el estado se relee al volver.
    fun setLanguage(tag: String) = locale.set(tag)

    private fun language(): String? = if (locale.supported) locale.current() else null
}
