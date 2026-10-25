package com.yasui.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.BuildConfig
import com.yasui.data.AgentPrefs
import com.yasui.data.AppLocale
import com.yasui.data.AppearanceRepository
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.isValidZip
import com.yasui.data.net.ApiError
import com.yasui.data.net.ApiResult
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.ChatProbe
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.data.opencode.ModelCatalog
import com.yasui.data.opencode.SystemOneClient
import com.yasui.data.secrets.SecretStore
import com.yasui.domain.Appearance
import com.yasui.domain.Seed
import com.yasui.domain.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Resultado de "Probar conexión".
sealed interface Check {
    data object Idle : Check
    data object Running : Check
    data object Ok : Check
    data class Failed(val error: ApiError) : Check
}

data class EbayForm(
    val clientId: String = "",
    val clientSecret: String = "",
    val stored: Boolean = false,
    val dirty: Boolean = false,
    val check: Check = Check.Idle,
) {
    val complete: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()
}

data class OpenCodeForm(
    val key: String = "",
    val plan: OpenCodePlan = OpenCodePlan.ZEN,
    val stored: Boolean = false,
    val dirty: Boolean = false,
    // Chat por el plan elegido; Jev siempre por Zen (su saldo).
    val chatCheck: Check = Check.Idle,
    val jevCheck: Check = Check.Idle,
) {
    val testing: Boolean get() = chatCheck == Check.Running || jevCheck == Check.Running
}

data class CourierForm(
    val country: String = "US",
    val zip: String = "",
    val dirty: Boolean = false,
) {
    val valid: Boolean get() = isValidZip(country, zip)
}

sealed interface ModelsState {
    data object Closed : ModelsState
    data object Loading : ModelsState
    data class Loaded(val models: List<ChatModel>) : ModelsState
    data class Failed(val error: ApiError) : ModelsState
}

data class Forms(
    val ebay: EbayForm = EbayForm(),
    val openCode: OpenCodeForm = OpenCodeForm(),
    val courier: CourierForm = CourierForm(),
    val modelId: String? = null,
    val models: ModelsState = ModelsState.Closed,
    // Aviso de una vez (snackbar). La UI llama a messageShown() al mostrarlo.
    val message: SettingsMessage? = null,
)

enum class SettingsMessage { EBAY_SAVED, OPENCODE_SAVED, COURIER_SAVED, MODEL_SAVED }

data class SettingsUiState(
    val appearance: Appearance = Appearance(),
    // null = el sistema no permite idioma por app (< Android 13).
    val language: String? = null,
    val version: String = "",
    val forms: Forms = Forms(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appearance: AppearanceRepository,
    private val locale: AppLocale,
    private val secrets: SecretStore,
    private val agent: AgentPrefs,
    private val ebayAuth: EbayAuth,
    private val systemOne: SystemOneClient,
    private val chatProbe: ChatProbe,
    private val catalog: ModelCatalog,
) : ViewModel(), SettingsActions {

    private val forms = MutableStateFlow(Forms())

    val state: StateFlow<SettingsUiState> = combine(appearance.appearance, forms) { a, f ->
        SettingsUiState(a, language(), BuildConfig.VERSION_NAME, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        // Los campos se cargan una vez; después mandan las ediciones.
        viewModelScope.launch {
            val s = secrets.secrets.first()
            val a = agent.settings.first()
            forms.update {
                it.copy(
                    ebay = EbayForm(s.ebayClientId, s.ebayClientSecret, stored = s.hasEbay),
                    openCode = OpenCodeForm(s.openCodeKey, a.plan, stored = s.hasOpenCode),
                    courier = CourierForm(a.courierCountry, a.courierZip),
                    modelId = a.modelId,
                )
            }
        }
    }

    override fun setThemeMode(mode: ThemeMode) = launch { appearance.setThemeMode(mode) }
    override fun setSeed(seed: Seed) = launch { appearance.setSeed(seed) }
    override fun setDynamic(on: Boolean) = launch { appearance.setDynamic(on) }

    // Cambiarlo recrea la Activity; el estado se relee al volver.
    override fun setLanguage(tag: String) = locale.set(tag)

    // eBay
    override fun onEbayClientId(v: String) = forms.update {
        it.copy(ebay = it.ebay.copy(clientId = v.trim(), dirty = true, check = Check.Idle))
    }

    override fun onEbayClientSecret(v: String) = forms.update {
        it.copy(ebay = it.ebay.copy(clientSecret = v.trim(), dirty = true, check = Check.Idle))
    }

    override fun testEbay() {
        val f = forms.value.ebay
        if (!f.complete) return
        setEbayCheck(Check.Running)
        viewModelScope.launch {
            setEbayCheck(ebayAuth.requestToken(f.clientId, f.clientSecret).toCheck())
        }
    }

    override fun saveEbay() = launch {
        val f = forms.value.ebay
        secrets.saveEbay(f.clientId, f.clientSecret)
        forms.update {
            it.copy(ebay = it.ebay.copy(stored = f.complete, dirty = false), message = SettingsMessage.EBAY_SAVED)
        }
    }

    // OpenCode
    override fun onOpenCodeKey(v: String) = forms.update {
        it.copy(openCode = it.openCode.copy(key = v.trim(), dirty = true, chatCheck = Check.Idle, jevCheck = Check.Idle))
    }

    override fun setPlan(plan: OpenCodePlan) = launch {
        agent.setPlan(plan)
        forms.update {
            it.copy(
                openCode = it.openCode.copy(plan = plan, chatCheck = Check.Idle, jevCheck = Check.Idle),
                modelId = agent.settings.first().modelId,
            )
        }
    }

    override fun testOpenCode() {
        val f = forms.value.openCode
        if (f.key.isBlank()) return
        forms.update { it.copy(openCode = it.openCode.copy(chatCheck = Check.Running, jevCheck = Check.Running)) }
        viewModelScope.launch {
            val r = chatProbe.probe(f.key, f.plan).toCheck()
            forms.update { it.copy(openCode = it.openCode.copy(chatCheck = r)) }
        }
        viewModelScope.launch {
            val r = systemOne.probe(f.key).toCheck()
            forms.update { it.copy(openCode = it.openCode.copy(jevCheck = r)) }
        }
    }

    override fun saveOpenCode() = launch {
        val key = forms.value.openCode.key
        secrets.saveOpenCode(key)
        forms.update {
            it.copy(
                openCode = it.openCode.copy(stored = key.isNotBlank(), dirty = false),
                message = SettingsMessage.OPENCODE_SAVED,
            )
        }
    }

    // Modelo por defecto
    override fun openModels(refresh: Boolean) {
        forms.update { it.copy(models = ModelsState.Loading) }
        viewModelScope.launch {
            val r = catalog.models(forms.value.openCode.plan, refresh)
            forms.update {
                it.copy(
                    models = when (r) {
                        is ApiResult.Ok -> ModelsState.Loaded(r.value)
                        is ApiResult.Err -> ModelsState.Failed(r.error)
                    }
                )
            }
        }
    }

    override fun closeModels() = forms.update { it.copy(models = ModelsState.Closed) }

    override fun pickModel(id: String) = launch {
        agent.setModel(id)
        forms.update { it.copy(modelId = id, models = ModelsState.Closed, message = SettingsMessage.MODEL_SAVED) }
    }

    // Courier
    override fun onCountry(v: String) = forms.update {
        it.copy(courier = it.courier.copy(country = v.uppercase().take(2), dirty = true))
    }

    override fun onZip(v: String) = forms.update { it.copy(courier = it.courier.copy(zip = v.trim(), dirty = true)) }

    override fun saveCourier() = launch {
        val c = forms.value.courier
        if (!c.valid) return@launch
        agent.setCourier(c.country, c.zip)
        forms.update { it.copy(courier = it.courier.copy(dirty = false), message = SettingsMessage.COURIER_SAVED) }
    }

    override fun messageShown() = forms.update { it.copy(message = null) }

    private fun setEbayCheck(c: Check) = forms.update { it.copy(ebay = it.ebay.copy(check = c)) }

    // Lanza sin devolver el Job: las acciones de la UI son "dispara y olvida".
    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun language(): String? = if (locale.supported) locale.current() else null
}

private fun ApiResult<*>.toCheck(): Check = when (this) {
    is ApiResult.Ok -> Check.Ok
    is ApiResult.Err -> Check.Failed(error)
}
