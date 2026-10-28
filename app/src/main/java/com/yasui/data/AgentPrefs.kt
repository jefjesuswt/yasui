package com.yasui.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.domain.enumOrDefault
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Ajustes del agente que no son secretos: modelo por defecto y dirección
// del courier (para que eBay calcule el envío real).
data class AgentSettings(
    val plan: OpenCodePlan = OpenCodePlan.ZEN,
    val modelId: String? = null,
    val courierCountry: String = "US",
    val courierZip: String = "",
    // Ya se pidió el permiso de notificaciones (Android 13+): no insistir.
    val notificationsAsked: Boolean = false,
    // La configuración guiada ya se terminó o se saltó.
    val setupDone: Boolean = false,
    // Subastas en catálogo, agente y búsquedas guardadas. Apagado: solo
    // "cómpralo ya" (desde algunos países no se pueden pagar subastas).
    val showAuctions: Boolean = false,
)

// Validación por país. Solo EE. UU. tiene regla: 5 dígitos o ZIP+4.
fun isValidZip(country: String, zip: String): Boolean = when (country.uppercase()) {
    "US" -> Regex("""\d{5}(-\d{4})?""").matches(zip.trim())
    else -> zip.isNotBlank()
}

@Singleton
class AgentPrefs @Inject constructor(private val store: DataStore<Preferences>) {
    val settings: Flow<AgentSettings> = store.data.map { p ->
        AgentSettings(
            plan = enumOrDefault(p[PLAN], OpenCodePlan.ZEN),
            modelId = p[MODEL],
            courierCountry = p[COUNTRY] ?: "US",
            courierZip = p[ZIP] ?: "",
            notificationsAsked = p[NOTIFICATIONS_ASKED] ?: false,
            setupDone = p[SETUP_DONE] ?: false,
            showAuctions = p[SHOW_AUCTIONS] ?: false,
        )
    }

    // Cada plan tiene su catálogo: el modelo elegido puede no existir en el otro.
    suspend fun setPlan(plan: OpenCodePlan) {
        store.edit {
            if (enumOrDefault(it[PLAN], OpenCodePlan.ZEN) != plan) it.remove(MODEL)
            it[PLAN] = plan.name
        }
    }

    suspend fun setModel(id: String) {
        store.edit { it[MODEL] = id }
    }

    suspend fun setCourier(country: String, zip: String) {
        store.edit {
            it[COUNTRY] = country.trim().uppercase()
            it[ZIP] = zip.trim()
        }
    }

    suspend fun markNotificationsAsked() {
        store.edit { it[NOTIFICATIONS_ASKED] = true }
    }

    suspend fun setShowAuctions(on: Boolean) {
        store.edit { it[SHOW_AUCTIONS] = on }
    }

    suspend fun markSetupDone() {
        store.edit { it[SETUP_DONE] = true }
    }

    private companion object {
        val PLAN = stringPreferencesKey("opencode_plan")
        val MODEL = stringPreferencesKey("model_id")
        val COUNTRY = stringPreferencesKey("courier_country")
        val ZIP = stringPreferencesKey("courier_zip")
        val NOTIFICATIONS_ASKED = booleanPreferencesKey("notifications_asked")
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        val SHOW_AUCTIONS = booleanPreferencesKey("show_auctions")
    }
}
