package com.yasui.domain

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class Seed { OCEAN, MEADOW, DUSK }

// Cómo se ven los anuncios del catálogo.
enum class CatalogLayout { GRID, LIST }

// Apariencia elegida en Ajustes. Con dynamic manda el wallpaper y la
// semilla solo se usa en Android < 12 o con dynamic apagado.
data class Appearance(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val seed: Seed = Seed.OCEAN,
    val dynamic: Boolean = true,
    val catalogLayout: CatalogLayout = CatalogLayout.GRID,
) {
    fun isDark(systemDark: Boolean): Boolean = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val seedsVisible: Boolean get() = !dynamic
}

// Lectura tolerante: un valor guardado que ya no existe vuelve al defecto.
inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default
