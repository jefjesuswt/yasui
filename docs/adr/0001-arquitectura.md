# ADR 0001 — Arquitectura: Hilt + NavHost + ViewModel, sin los atajos de Nimbo

- Estado: aceptado
- Fecha: 2026-10-24

## Contexto

Yasui reutiliza la apariencia de Nimbo (tema, `ui/common`, navbar estilo
Mihon), pero no su arquitectura. En Nimbo:

1. El estado vive en `object` globales (`TgRepo`, `TgPlayer`, `PlayerNav`,
   `ViewerNav`…): no se pueden sustituir en tests y viven lo que el proceso.
2. No hay ViewModels: los composables llaman a la lógica y persisten
   (`SettingsPrefs.save(ctx, …)` dentro de un `onClick`).
3. `navigation-compose` está declarada pero no se usa: pestañas con un
   `String` y pantallas apiladas con `if`; "atrás" depende del orden de los
   `BackHandler`.
4. `configChanges` en el manifest para no perder estado al rotar.
5. Preferencias como `Map<String, Any>` con casts, leídas en el hilo
   principal.
6. Errores tragados (`catch (_: Exception)`) que se convierten en vacíos.
7. Archivos de más de 1000 líneas que mezclan datos, lógica y UI.
8. EncryptedSharedPreferences (deprecada).

## Decisión

- **DI con Hilt** (KSP). Todo entra por constructor; los únicos `object`
  son funciones puras o módulos de Hilt.
- **Capas por paquete** en un solo módulo `:app`:
  `data/` (clientes HTTP, repositorios, DataStore), `domain/` (modelos
  puros, `Scorer`, fórmula de puntuación; sin Android ni Compose),
  `ui/` (pantallas), `di/` (módulos).
- **Un ViewModel por destino** (`@HiltViewModel`, `hiltViewModel()`), con
  `StateFlow<UiState>` inmutable y eventos hacia el ViewModel. Cada pantalla
  es un composable con estado (lee el ViewModel) que llama a otro sin estado
  (`XxxContent`), previsualizable y testeable. Los composables no reciben
  `Context` ni tocan repositorios.
- **NavHost con rutas tipadas** (`@Serializable`). La navbar navega con
  `saveState`/`restoreState`; el back stack decide "atrás".
- **Sin `configChanges`**: los ViewModels y `rememberSaveable` sobreviven a
  la rotación.
- **DataStore tipado**: preferencias normales en `prefs`; secretos en otro
  DataStore cifrado con Tink (`datastore-tink`, llave en Android Keystore).
- **Errores como tipos** (`sealed interface`) que llegan a la UI.
- Interfaz de repositorio solo cuando hay una segunda implementación real
  (p. ej. falsa en tests de ViewModel o `Scorer` Jev/Laya), no por defecto.

## Alternativas

1. **Koin** — descartado: el grafo solo falla en ejecución.
2. **DI manual (AppContainer)** — descartado: factories de ViewModel a mano
   y sin scopes.
3. **Multimódulo Gradle** — descartado por ahora: app personal, los paquetes
   bastan como frontera. Revisar si el build se vuelve lento.

## Consecuencias

- KSP 2.3.x (la 2.2.x no soporta el Kotlin integrado de AGP 9).
- Más archivos por pantalla (Screen + ViewModel), a cambio de tests de
  lógica sin emulador.
