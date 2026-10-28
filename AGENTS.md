# AGENTS.md — Yasui Android

Agente personal que busca las mejores ofertas en eBay a partir de una
conversación y las muestra como tarjetas puntuadas del 1 al 10. Kotlin +
Compose Material 3. Sin backend: todo corre en el teléfono. Apariencia de la
familia de Nimbo; arquitectura propia (ADR 0001).

## Comandos
- Emulador compartido por turnos (una sola instancia KVM para ahorrar RAM) con las sesiones de Kitto y Nimbo: `emulator-5556`. Pedir turno con `kvm-turn take nimbo-b3 "motivo"` (cola FIFO, bloquea hasta que toque; ver `kvm-turn status`), usar siempre `adb -s emulator-5556`, no apagar/reiniciar/wipe ni tocar com.kitto o com.nimbo, y `kvm-turn release nimbo-b3` en cuanto termine la tanda. Al celular solo se instala lo ya verificado.
- Build: `./gradlew assembleDebug`
- Tests: `./gradlew testDebugUnitTest`
- Lint: `./gradlew lintDebug`
- Instalar: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- Logs: `adb logcat --pid=$(adb shell pidof com.yasui)`
- `gradlew` es shim al Gradle cacheado + JDK 17 (ver archivo). Java 27 default rompe AGP.

## Estructura (`app/src/main/java/com/yasui/`)
- `data/` clientes HTTP, repositorios, DataStore. `domain/` modelos puros, `Scorer`, fórmula (sin Android ni Compose). `ui/` pantallas por destino. `di/` módulos Hilt.
- `ui/YasuiNavHost.kt`: NavHost con rutas `@Serializable` + navbar (Buscar · Más).
- `ui/common/`: `YasuiScaffold`, `YasuiTopBar`, `YasuiListRow`, `FilterChipRow`, `RadioDialog`, `SectionLabel`, `EmptyState`, `LeadingCircle`, `TopSnackBox`. Patrón usado 2+ veces → va ahí.
- Logo: disco negro sobre fondo transparente, con agujero en forma de etiqueta de precio (`docs/logo.svg`). Icono adaptativo en `res/drawable/ic_launcher_*`; el ojal es un subpath `evenOdd` que vuelve a ser opaco.

## Arquitectura (ADR 0001, no negociable)
- DI con Hilt. Todo por constructor. Nada de `object` con estado.
- Un `@HiltViewModel` por destino con `StateFlow<UiState>` inmutable. Pantalla con estado (`XxxScreen`) + sin estado (`XxxContent`). Composables sin `Context` ni repositorios.
- Navegación solo por NavHost. Sin `configChanges`.
- Errores como `sealed interface`, nunca `catch (_: Exception)` que devuelva vacío.
- Interfaz solo si hay segunda implementación real (fake de test, Jev/Laya).

## Reglas
- Solo componentes M3 estándar. Sin colores hardcodeados: `MaterialTheme.colorScheme`.
- Mínimo dependencias. Nada de abstracciones de un solo uso.
- Sin emojis en código, UI ni documentación.
- `ponytail:` marca shortcuts con techo conocido.
- PLAN.md: leer al inicio, marcar `[x]` al completar, añadir scope nuevo al momento.
- ADR en `docs/adr/`. TDD en lógica pura: `app/src/test/.../*Test.kt` (JUnit + kotlin-test).
- Verificar cada API contra su documentación actual, no de memoria.

## Seguridad
- Un secreto guardado nunca vuelve a la UI: el campo solo edita un valor nuevo; de lo guardado se muestran los últimos 4 caracteres.
- Ninguna API key en código ni repo. Se configuran en Ajustes y viven en un DataStore cifrado con Tink (llave en Android Keystore). Nunca EncryptedSharedPreferences.
- `allowBackup=false` + `data_extraction_rules`: las claves no salen del teléfono.
- eBay: solo token de aplicación (client credentials). No se guardan datos de usuarios ni listados más allá de la sesión (exención de Marketplace Account Deletion; endpoint en `tools/ebay-deletion-worker/`).
- Licencia eBay: no entrenar modelos con datos de la API; la compra la hace siempre el usuario en eBay (nada de agentes que compren).
- Nada de datos personales en tests/docs.
