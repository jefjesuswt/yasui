package com.yasui.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Ajustes del agente que no son secretos: modelo por defecto y dirección
// del courier (para que eBay calcule el envío real).
data class AgentSettings(
    val modelId: String? = null,
    val courierCountry: String = "US",
    val courierZip: String = "",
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
            modelId = p[MODEL],
            courierCountry = p[COUNTRY] ?: "US",
            courierZip = p[ZIP] ?: "",
        )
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

    private companion object {
        val MODEL = stringPreferencesKey("model_id")
        val COUNTRY = stringPreferencesKey("courier_country")
        val ZIP = stringPreferencesKey("courier_zip")
    }
}
