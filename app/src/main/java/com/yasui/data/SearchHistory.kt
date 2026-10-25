package com.yasui.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// Búsquedas recientes del usuario (solo su texto, nada de eBay): la más
// reciente primero, sin repetidos (sin distinguir mayúsculas), máximo MAX.
@Singleton
class SearchHistory @Inject constructor(private val store: DataStore<Preferences>) {
    val recent: Flow<List<String>> = store.data.map { decode(it[KEY]) }

    suspend fun add(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        store.edit { it[KEY] = encode(pushRecent(decode(it[KEY]), q)) }
    }

    suspend fun remove(query: String) {
        store.edit { p -> p[KEY] = encode(decode(p[KEY]).filterNot { it.equals(query, ignoreCase = true) }) }
    }

    suspend fun clear() {
        store.edit { it.remove(KEY) }
    }

    private fun decode(raw: String?): List<String> =
        raw?.let { runCatching { Json.decodeFromString(LIST, it) }.getOrNull() }.orEmpty()

    private fun encode(l: List<String>) = Json.encodeToString(LIST, l)

    companion object {
        const val MAX = 20
        private val KEY = stringPreferencesKey("search_history")
        private val LIST = ListSerializer(String.serializer())
    }
}

// Pura: la búsqueda va arriba; si ya estaba, se mueve (con el texto nuevo).
fun pushRecent(list: List<String>, query: String, max: Int = SearchHistory.MAX): List<String> =
    (listOf(query) + list.filterNot { it.equals(query, ignoreCase = true) }).take(max)

// Sugerencias del historial para lo que se está escribiendo.
fun matchRecent(list: List<String>, typed: String): List<String> {
    val t = typed.trim()
    if (t.isEmpty()) return list
    return list.filter { it.contains(t, ignoreCase = true) && !it.equals(t, ignoreCase = true) }
}
