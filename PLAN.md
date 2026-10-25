# PLAN.md — Yasui

## Etapa 0: base
- [x] Repo `yasui` (privado), rama `main`
- [x] Logo A (etiqueta de precio) + icono adaptativo y monochrome
- [x] Prueba Browse API en producción: token de aplicación + búsqueda con `X-EBAY-C-ENDUSERCTX` (HTTP 200)
- [x] Tema y `ui/common` de Nimbo; arquitectura nueva (ADR 0001): Hilt, NavHost tipado, ViewModels, DataStore
- [x] Build + tests verdes
- [x] Rotar no pierde estado (emulador: búsqueda, resultados y puntajes sobreviven)
- [ ] Verificar en celu: tema/semilla/idioma

## Etapa 1: Ajustes + almacenamiento seguro
- [x] `SecretStore`: DataStore + `AeadSerializer` (datastore-tink), keyset protegido por Android Keystore
- [x] eBay: Client ID + Secret, "Probar conexión" (pide token de aplicación)
- [x] OpenCode: API key, "Probar conexión" (pregunta `noul` mínima a `jev-1.13`)
- [x] Modelo por defecto: catálogo = `/inference/v1/models` cruzado con models.dev (`opencode`): endpoint, tool calling, imagen, precio
- [x] Courier: país + código postal (validado)
- [x] Verificado en celu: eBay da token desde la app, catálogo real, claves y zip persisten tras reiniciar
- [x] Plan Zen / Go en Ajustes: rutas `/inference/go/...`, catálogo `opencode-go`, `x-opencode-session` + User-Agent propio (Go lo exige)
- [x] Key de Go probada por curl: chat OK por Go; Jev no existe en Go y en Zen da 402 (sin saldo)
- [x] Saldo en Zen; en celu con plan Go: "Chat: connected" y "Jev: connected", catálogo de Go carga
- ~~Cloudflare Workers AI~~: Jev va por OpenCode (`/inference/systemone/v1/systemone`, misma key)

## Etapa 2: cliente eBay
- [x] Token OAuth cacheado y renovado al expirar
- [x] `search` (limit/offset, filtros, sort), dedupe por item_id; `getItem`
- [x] `Listing` normalizado + specs extraídas (RAM, CPU, almacenamiento)
- [x] Verificar que el zip del courier cambia el envío en anuncios con envío calculado
- [x] Buscar por foto: `search_by_image` responde con nuestro keyset (cliente hecho)
- [x] Buscar similares: foto del anuncio (500 px) + su categoría + filtros del catálogo
- Hallazgos reales: `sort=price` ordena por precio + envío al zip; el zip cambia el envío calculado (mismo item: $10.72 Miami, $15.43 Seattle); el aspect "RAM Size" lo rellena el vendedor y miente (Chromebit 2GB RAM/16GB eMMC sale en "16 GB") → validar con Jev; anuncios con variantes (`itemGroupType`) muestran el precio de una configuración cualquiera → marcados con `hasVariations`

## Etapa 3: catálogo (solo buscar; la IA vive en el chat)
- [x] Búsqueda con filtros (orden, precio, nuevo/reacondicionado/usado, comprar ya, envío gratis) y paginación al hacer scroll
- [x] Vista rejilla / lista (se guarda): lista = tarjeta ancha y compacta con foto a todo el alto, precio grande, condición, vendedor y specs
- [x] Rejilla de tarjetas verticales (`ui/common/ListingCard`): imagen cuadrada, total con envío, condición, vendedor, specs, variantes; acciones en el menú ⋮
- [x] Acciones: similares (búsqueda por foto de eBay), preguntar al agente (borrador del chat), abrir en eBay
- [x] Selección múltiple (mantener pulsado) → enviar al chat (`ChatDraft`, solo memoria)
- [x] FAB "Buscar" como en Nimbo (se encoge al hacer scroll) que abre la búsqueda a pantalla completa (M3) con historial (`SearchHistory`, 20 recientes)
- [x] Estados: vacío, cargando (centrado), sin resultados (quitar filtros), error con "Abrir ajustes"
- ~~Puntaje Jev en el catálogo~~: el catálogo no usa IA; el puntaje lo da el agente en el chat
- [ ] Horizontal: NavigationRail en vez de barra inferior (hoy se come el alto)
- [ ] Coil 3.5+ pide Kotlin 2.4: subir Kotlin cuando toque

## Home (más adelante)
- [ ] Pantalla de inicio con tres bloques, cada uno con UI propia: sugerencias, recomendaciones e histórico (búsquedas y chats)

## Etapa 4: OpenCode con tool calling
- [ ] Adaptadores `/chat/completions` y `/messages` (streaming); en Go, `x-opencode-session` estable por conversación; `/responses` y Gemini salen como "pronto"
- [ ] Herramientas de datos: `search_ebay`, `get_item`, `find_similar`; tope de búsquedas por turno
- [ ] Herramientas de presentación: `show_products` (cards + rating + por qué), `show_comparison` (tabla), `show_chart` (barras, líneas, dispersión, radar)
- [ ] Imágenes en el mensaje (solo modelos con entrada de imagen)

## Etapa 5: puntuación
- [ ] Interfaz `Scorer`; `JevScorer` por OpenCode. Respuesta real: `answers.<id>.{noul | score, confidence, probabilities, legend}`; `score` es índice 0-based sobre `criteria` (con 10 niveles "1".."10": rating = score + 1). ~$0.00002 por anuncio
- [ ] Alternativa: Jev por OpenRouter (`/api/alpha/decisions`, modelo `typesafe/jev-1.13`, mismo formato)
- [ ] Fórmula documentada y ajustable (`ScoreWeights`) + descarte por `noul` con alta confianza
- [ ] Laya (ONNX on-device): solo la interfaz, no implementar

## Etapa 6: chat
- [ ] Selector de modelo por conversación (badges: imagen, precio)
- [ ] Adjuntos: fotos, productos (cards), varios a la vez desde el catálogo
- [ ] Bloques ricos: cards con rating, tabla comparativa, gráficas nativas en Compose (desde JSON, sin HTML)
- [ ] Historial de chats (Room). De eBay solo id + título + imagen + precio con fecha; nada del vendedor; refrescar al abrir
- [ ] Estados: escribiendo, llamando herramienta, error (key inválida, rate limit, sin resultados), reintentar
- [ ] Revisar en la licencia de eBay los límites de caché de datos de listados antes de guardar historial
