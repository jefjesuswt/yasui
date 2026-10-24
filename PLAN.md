# PLAN.md — Yasui

## Etapa 0: base
- [x] Repo `yasui` (privado), rama `main`
- [x] Logo A (etiqueta de precio) + icono adaptativo y monochrome
- [x] Prueba Browse API en producción: token de aplicación + búsqueda con `X-EBAY-C-ENDUSERCTX` (HTTP 200)
- [x] Tema y `ui/common` de Nimbo; arquitectura nueva (ADR 0001): Hilt, NavHost tipado, ViewModels, DataStore
- [x] Build + tests verdes
- [ ] Verificar en celu: navbar, atrás vuelve a Buscar, rotar no pierde estado, tema/semilla/idioma

## Etapa 1: Ajustes + almacenamiento seguro
- [ ] `SecretStore`: DataStore + `AeadSerializer` (datastore-tink) con keyset en Android Keystore
- [ ] eBay: Client ID + Secret, "Probar conexión" (pide token)
- [ ] OpenCode Zen: API key + selector de modelo desde `/zen/v1/models`, "Probar conexión"
- [ ] Cloudflare Workers AI: Account ID + API token, "Probar conexión"
- [ ] Courier: país + código postal

## Etapa 2: cliente eBay
- [ ] Token OAuth cacheado y renovado al expirar
- [ ] `search` (limit/offset, filtros, sort), dedupe por item_id; `getItem`
- [ ] `Listing` normalizado + specs extraídas (RAM, CPU, almacenamiento)
- [ ] Verificar que el zip del courier cambia el envío en anuncios con envío calculado

## Etapa 3: OpenCode Zen con tool calling
- [ ] Adaptadores `/chat/completions` y `/messages`; clasificar modelos por endpoint
- [ ] Herramientas `search_ebay`, `get_item`; tope de búsquedas por turno
- [ ] Justificación de 1-2 líneas para el top 5

## Etapa 4: puntuación
- [ ] Interfaz `Scorer`; `JevScorer` vía Cloudflare (`typesafe/jev`), confirmar ruta REST
- [ ] Fórmula documentada y ajustable (`ScoreWeights`) + descarte por `noul` con alta confianza
- [ ] Laya (ONNX on-device): solo la interfaz, no implementar

## Etapa 5: UI de resultados
- [ ] Chat + tarjetas (imagen, título, total con envío, condición, vendedor, puntaje, justificación, abrir en eBay)
- [ ] Orden por puntaje / precio total; estados de carga y error (key inválida, rate limit, sin resultados)
