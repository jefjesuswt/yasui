# ADR 0001 — Architecture: Hilt + NavHost + ViewModel, without Nimbo's shortcuts

- Status: accepted
- Date: 2026-10-24

## Context

Yasui reuses Nimbo's look (theme, `ui/common`, Mihon-style navbar), but not
its architecture. In Nimbo:

1. State lives in global `object`s (`TgRepo`, `TgPlayer`, `PlayerNav`,
   `ViewerNav`…): they cannot be replaced in tests and live as long as the
   process.
2. There are no ViewModels: composables call the logic and persist
   (`SettingsPrefs.save(ctx, …)` inside an `onClick`).
3. `navigation-compose` is declared but unused: tabs held in a `String` and
   screens stacked with `if`; "back" depends on the order of the
   `BackHandler`s.
4. `configChanges` in the manifest to keep state on rotation.
5. Preferences as a `Map<String, Any>` with casts, read on the main thread.
6. Swallowed errors (`catch (_: Exception)`) that turn into empty results.
7. Files over 1000 lines that mix data, logic and UI.
8. EncryptedSharedPreferences (deprecated).

## Decision

- **DI with Hilt** (KSP). Everything comes in through the constructor; the
  only `object`s are pure functions or Hilt modules.
- **Layers by package** in a single `:app` module:
  `data/` (HTTP clients, repositories, DataStore), `domain/` (pure models,
  `Scorer`, scoring formula; no Android or Compose), `ui/` (screens), `di/`
  (modules).
- **One ViewModel per destination** (`@HiltViewModel`, `hiltViewModel()`),
  with an immutable `StateFlow<UiState>` and events going to the ViewModel.
  Each screen is a stateful composable (reads the ViewModel) that calls a
  stateless one (`XxxContent`), previewable and testable. Composables do not
  receive a `Context` or touch repositories.
- **NavHost with typed routes** (`@Serializable`). The navbar navigates with
  `saveState`/`restoreState`; the back stack decides "back".
- **No `configChanges`**: ViewModels and `rememberSaveable` survive
  rotation.
- **Typed DataStore**: regular preferences in `prefs`; secrets in another
  DataStore encrypted with Tink (`datastore-tink`, key in the Android
  Keystore).
- **Errors as types** (`sealed interface`) that reach the UI.
- A repository interface only when there is a real second implementation
  (for example a fake in ViewModel tests, or the Jev/Laya `Scorer`), not by
  default.

## Alternatives

1. **Koin** — rejected: the graph only fails at runtime.
2. **Manual DI (AppContainer)** — rejected: hand-written ViewModel factories
   and no scopes.
3. **Gradle multi-module** — rejected for now: personal app, packages are
   enough of a boundary. Revisit if the build gets slow.

## Consequences

- KSP 2.3.x (2.2.x does not support AGP 9's built-in Kotlin).
- More files per screen (Screen + ViewModel), in exchange for logic tests
  without an emulator.
