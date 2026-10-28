package com.yasui.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.BuildConfig
import com.yasui.data.AgentPrefs
import com.yasui.data.AgentSettings
import com.yasui.data.AppLocale
import com.yasui.data.AppearanceRepository
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.isValidZip
import com.yasui.domain.ApiError
import com.yasui.ui.common.ModelsState
import com.yasui.domain.ApiResult
import com.yasui.data.opencode.ChatProbe
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.data.opencode.ModelCatalog
import com.yasui.data.opencode.SystemOneClient
import com.yasui.data.research.TavilyClient
import com.yasui.data.telegram.TelegramClient
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.Secrets
import com.yasui.data.secrets.secretHint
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

// Los secretos guardados nunca vuelven a la UI: el campo empieza vacío y solo
// tiene lo que se escribe ahora; de lo guardado se ve `hint` (últimos 4).
data class EbayForm(
    val clientId: String = "",
    val newSecret: String = "",
    val secretHint: String? = null,
    val secretStored: Boolean = false,
    val dirty: Boolean = false,
    val check: Check = Check.Idle,
) {
    val complete: Boolean get() = clientId.isNotBlank() && (newSecret.isNotBlank() || secretStored)
}

data class OpenCodeForm(
    val newKey: String = "",
    val keyHint: String? = null,
    val keyStored: Boolean = false,
    val plan: OpenCodePlan = OpenCodePlan.ZEN,
    val dirty: Boolean = false,
    // Chat por el plan elegido; Jev siempre por Zen (su saldo).
    val chatCheck: Check = Check.Idle,
    val jevCheck: Check = Check.Idle,
) {
    val testing: Boolean get() = chatCheck == Check.Running || jevCheck == Check.Running
    val hasKey: Boolean get() = newKey.isNotBlank() || keyStored
}

// Telegram: token (secreto) y el chat vinculado con /start.
// `link`: Idle, Running (buscando el /start), Ok (vinculado) o Failed.
data class TelegramForm(
    val newToken: String = "",
    val tokenHint: String? = null,
    val tokenStored: Boolean = false,
    val dirty: Boolean = false,
    val botName: String? = null,
    val linked: Boolean = false,
    val check: Check = Check.Idle,
    val link: Check = Check.Idle,
    // No llegó ningún /start todavía.
    val waitingStart: Boolean = false,
)

data class TavilyForm(
    val newKey: String = "",
    val keyHint: String? = null,
    val keyStored: Boolean = false,
    val dirty: Boolean = false,
    val check: Check = Check.Idle,
) {
    val hasKey: Boolean get() = newKey.isNotBlank() || keyStored
}

data class CourierForm(
    val country: String = "US",
    val zip: String = "",
    val dirty: Boolean = false,
) {
    val valid: Boolean get() = isValidZip(country, zip)
}


data class Forms(
    val ebay: EbayForm = EbayForm(),
    val openCode: OpenCodeForm = OpenCodeForm(),
    val tavily: TavilyForm = TavilyForm(),
    val telegram: TelegramForm = TelegramForm(),
    val courier: CourierForm = CourierForm(),
    val modelId: String? = null,
    val models: ModelsState = ModelsState.Closed,
    // Aviso de una vez (snackbar). La UI llama a messageShown() al mostrarlo.
    val message: SettingsMessage? = null,
)

enum class SettingsMessage { EBAY_SAVED, OPENCODE_SAVED, TAVILY_SAVED, COURIER_SAVED, MODEL_SAVED }

data class SettingsUiState(
    val appearance: Appearance = Appearance(),
    // null = el sistema no permite idioma por app (< Android 13).
    val language: String? = null,
    val version: String = "",
    val forms: Forms = Forms(),
    val showAuctions: Boolean = false,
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
    private val tavily: TavilyClient,
    private val telegram: TelegramClient,
) : ViewModel(), SettingsActions {

    private val forms = MutableStateFlow(Forms())

    val state: StateFlow<SettingsUiState> = combine(appearance.appearance, forms, agent.settings) { a, f, s ->
        SettingsUiState(a, language(), BuildConfig.VERSION_NAME, f, s.showAuctions)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        // Los campos se cargan una vez; después mandan las ediciones.
        viewModelScope.launch {
            val s = secrets.secrets.first()
            val a = agent.settings.first()
            forms.update { initialForms(s, a) }
            // El nombre del bot no se guarda: se pregunta a Telegram para el enlace t.me.
            if (s.telegramToken.isNotBlank()) (telegram.botName(s.telegramToken) as? ApiResult.Ok)?.let { r ->
                forms.update { it.copy(telegram = it.telegram.copy(botName = r.value)) }
            }
        }
    }

    // Telegram
    override fun onTelegramToken(v: String) = forms.update {
        it.copy(telegram = it.telegram.copy(newToken = v.trim(), dirty = true, check = Check.Idle))
    }

    // Guardar prueba el token (getMe) y, si sirve, lo guarda y olvida el chat anterior.
    override fun saveTelegram() {
        val token = forms.value.telegram.newToken.takeIf { it.isNotBlank() } ?: return
        forms.update { it.copy(telegram = it.telegram.copy(check = Check.Running)) }
        viewModelScope.launch {
            when (val r = telegram.botName(token)) {
                is ApiResult.Err -> forms.update { it.copy(telegram = it.telegram.copy(check = Check.Failed(r.error))) }
                is ApiResult.Ok -> {
                    secrets.saveTelegramToken(token)
                    forms.update {
                        it.copy(telegram = TelegramForm(tokenHint = secretHint(token), tokenStored = true, botName = r.value, check = Check.Ok))
                    }
                }
            }
        }
    }

    // Busca el /start que la persona le mandó al bot.
    override fun linkTelegram() {
        forms.update { it.copy(telegram = it.telegram.copy(link = Check.Running, waitingStart = false)) }
        viewModelScope.launch {
            val token = secrets.secrets.first().telegramToken
            when (val r = telegram.startChat(token)) {
                is ApiResult.Err -> forms.update { it.copy(telegram = it.telegram.copy(link = Check.Failed(r.error))) }
                is ApiResult.Ok -> {
                    val chat = r.value
                    if (chat == null) forms.update { it.copy(telegram = it.telegram.copy(link = Check.Idle, waitingStart = true)) }
                    else {
                        secrets.saveTelegramChat(chat)
                        forms.update { it.copy(telegram = it.telegram.copy(link = Check.Ok, linked = true)) }
                    }
                }
            }
        }
    }

    override fun testTelegram() {
        forms.update { it.copy(telegram = it.telegram.copy(check = Check.Running)) }
        viewModelScope.launch {
            val s = secrets.secrets.first()
            val chat = s.telegramChatId ?: return@launch
            val r = telegram.send(s.telegramToken, chat, testMessage())
            forms.update { it.copy(telegram = it.telegram.copy(check = r.toCheck())) }
        }
    }

    override fun forgetTelegram() = launch {
        secrets.clearTelegram()
        forms.update { it.copy(telegram = TelegramForm()) }
    }

    // ponytail: texto de prueba fijo en inglés y español según el idioma del sistema; sin Context aquí.
    private fun testMessage() =
        if (java.util.Locale.getDefault().language == "es") "Yasui está conectado: aquí te avisaré de las ofertas."
        else "Yasui is connected: deal alerts will arrive here."

    override fun setThemeMode(mode: ThemeMode) = launch { appearance.setThemeMode(mode) }
    override fun setSeed(seed: Seed) = launch { appearance.setSeed(seed) }
    override fun setDynamic(on: Boolean) = launch { appearance.setDynamic(on) }

    override fun setShowAuctions(on: Boolean) = launch { agent.setShowAuctions(on) }

    // Cambiarlo recrea la Activity; el estado se relee al volver.
    override fun setLanguage(tag: String) = locale.set(tag)

    // eBay
    override fun onEbayClientId(v: String) = forms.update {
        it.copy(ebay = it.ebay.copy(clientId = v.trim(), dirty = true, check = Check.Idle))
    }

    override fun onEbayClientSecret(v: String) = forms.update {
        it.copy(ebay = it.ebay.copy(newSecret = v.trim(), dirty = true, check = Check.Idle))
    }

    // Campo vacío = probar con el secreto guardado (se lee aquí, no sube a la UI).
    override fun testEbay() {
        val f = forms.value.ebay
        if (!f.complete) return
        setEbayCheck(Check.Running)
        viewModelScope.launch {
            val secret = f.newSecret.ifBlank { secrets.secrets.first().ebayClientSecret }
            setEbayCheck(ebayAuth.requestToken(f.clientId, secret).toCheck())
        }
    }

    override fun saveEbay() = launch {
        val f = forms.value.ebay
        val secret = f.newSecret.ifBlank { secrets.secrets.first().ebayClientSecret }
        secrets.saveEbay(f.clientId, secret)
        forms.update {
            it.copy(
                ebay = it.ebay.copy(
                    newSecret = "",
                    secretHint = secretHint(secret),
                    secretStored = secret.isNotBlank(),
                    dirty = false,
                ),
                message = SettingsMessage.EBAY_SAVED,
            )
        }
    }

    override fun forgetEbaySecret() = launch {
        secrets.clearEbaySecret()
        forms.update {
            it.copy(ebay = it.ebay.copy(newSecret = "", secretHint = null, secretStored = false, check = Check.Idle))
        }
    }

    // OpenCode
    override fun onOpenCodeKey(v: String) = forms.update {
        it.copy(openCode = it.openCode.copy(newKey = v.trim(), dirty = true, chatCheck = Check.Idle, jevCheck = Check.Idle))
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
        if (!f.hasKey) return
        forms.update { it.copy(openCode = it.openCode.copy(chatCheck = Check.Running, jevCheck = Check.Running)) }
        viewModelScope.launch {
            val key = f.newKey.ifBlank { secrets.secrets.first().openCodeKey }
            launch {
                val r = chatProbe.probe(key, f.plan).toCheck()
                forms.update { it.copy(openCode = it.openCode.copy(chatCheck = r)) }
            }
            launch {
                val r = systemOne.probe(key).toCheck()
                forms.update { it.copy(openCode = it.openCode.copy(jevCheck = r)) }
            }
        }
    }

    override fun saveOpenCode() = launch {
        val key = forms.value.openCode.newKey
        if (key.isBlank()) return@launch
        secrets.saveOpenCode(key)
        forms.update {
            it.copy(
                openCode = it.openCode.copy(newKey = "", keyHint = secretHint(key), keyStored = true, dirty = false),
                message = SettingsMessage.OPENCODE_SAVED,
            )
        }
    }

    override fun forgetOpenCodeKey() = launch {
        secrets.clearOpenCode()
        forms.update {
            it.copy(
                openCode = it.openCode.copy(
                    newKey = "", keyHint = null, keyStored = false,
                    chatCheck = Check.Idle, jevCheck = Check.Idle,
                )
            )
        }
    }

    // Tavily (investigación web del agente)
    override fun onTavilyKey(v: String) = forms.update {
        it.copy(tavily = it.tavily.copy(newKey = v.trim(), dirty = true, check = Check.Idle))
    }

    override fun testTavily() {
        forms.update { it.copy(tavily = it.tavily.copy(check = Check.Running)) }
        launch {
            val key = forms.value.tavily.newKey.ifBlank { secrets.secrets.first().tavilyKey }
            val r = tavily.probe(key).toCheck()
            forms.update { it.copy(tavily = it.tavily.copy(check = r)) }
        }
    }

    override fun saveTavily() = launch {
        val key = forms.value.tavily.newKey
        if (key.isBlank()) return@launch
        secrets.saveTavily(key)
        forms.update {
            it.copy(
                tavily = it.tavily.copy(newKey = "", keyHint = secretHint(key), keyStored = true, dirty = false),
                message = SettingsMessage.TAVILY_SAVED,
            )
        }
    }

    override fun forgetTavilyKey() = launch {
        secrets.clearTavily()
        forms.update { it.copy(tavily = TavilyForm()) }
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

// Estado inicial de los formularios. De los secretos solo pasan "hay uno
// guardado" y sus últimos 4 caracteres: nunca el valor.
fun initialForms(s: Secrets, a: AgentSettings): Forms = Forms(
    ebay = EbayForm(
        clientId = s.ebayClientId,
        secretHint = secretHint(s.ebayClientSecret),
        secretStored = s.ebayClientSecret.isNotBlank(),
    ),
    openCode = OpenCodeForm(
        keyHint = secretHint(s.openCodeKey),
        keyStored = s.hasOpenCode,
        plan = a.plan,
    ),
    tavily = TavilyForm(keyHint = secretHint(s.tavilyKey), keyStored = s.hasTavily),
    telegram = TelegramForm(tokenHint = secretHint(s.telegramToken), tokenStored = s.telegramToken.isNotBlank(), linked = s.telegramChatId != null),
    courier = CourierForm(a.courierCountry, a.courierZip),
    modelId = a.modelId,
)
