package com.yasui.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yasui.domain.Appearance
import com.yasui.domain.CatalogLayout
import com.yasui.domain.Seed
import com.yasui.domain.ThemeMode
import com.yasui.domain.enumOrDefault
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Interfaz para poder sustituirla por una falsa en los tests de ViewModel.
interface AppearanceRepository {
    val appearance: Flow<Appearance>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setSeed(seed: Seed)
    suspend fun setDynamic(on: Boolean)
    suspend fun setCatalogLayout(layout: CatalogLayout)
}

@Singleton
class DataStoreAppearanceRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) : AppearanceRepository {

    override val appearance: Flow<Appearance> = store.data.map { p ->
        Appearance(
            themeMode = enumOrDefault(p[THEME_MODE], ThemeMode.SYSTEM),
            seed = enumOrDefault(p[SEED], Seed.OCEAN),
            dynamic = p[DYNAMIC] ?: true,
            catalogLayout = enumOrDefault(p[CATALOG_LAYOUT], CatalogLayout.GRID),
        )
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setSeed(seed: Seed) {
        store.edit { it[SEED] = seed.name }
    }

    override suspend fun setDynamic(on: Boolean) {
        store.edit { it[DYNAMIC] = on }
    }

    override suspend fun setCatalogLayout(layout: CatalogLayout) {
        store.edit { it[CATALOG_LAYOUT] = layout.name }
    }

    private companion object {
        val CATALOG_LAYOUT = stringPreferencesKey("catalog_layout")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SEED = stringPreferencesKey("seed")
        val DYNAMIC = booleanPreferencesKey("dynamic")
    }
}
