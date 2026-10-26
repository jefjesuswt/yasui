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
- [x] Horizontal: NavigationRail en vez de barra inferior (ancho >= 600 dp o alto < 480 dp, sin dependencia nueva)
- [x] Rail verificado en Pixel 9
- [ ] Coil 3.5+ pide Kotlin 2.4: subir Kotlin cuando toque

## Home (más adelante)
- [ ] Pantalla de inicio con tres bloques, cada uno con UI propia: sugerencias, recomendaciones e histórico (búsquedas y chats)

## Etapa 4: OpenCode con tool calling
- [x] Adaptadores `/chat/completions` y `/messages` con streaming SSE (probados con capturas reales de Go); `/responses` hecho (Muse, OpenAI); Gemini sale como "pronto"
- [x] Herramientas de datos: `search_ebay`, `get_item`; presupuesto por mensaje (8 búsquedas, 6 lecturas)
- [x] Herramientas de presentación: `show_products` (tarjetas + puntaje Jev + porqué), `show_comparison` (tabla)
- [x] En los últimos pasos solo herramientas de mostrar (quitarlas todas hace que DeepSeek escriba su sintaxis de llamada como texto)
- [x] Investigación web con Tavily (`web_search`, `read_pages`), `show_table`, bloque de fuentes
- [x] Pantalla de resultados completos (veredicto, ranking, pros/contras, gráfica métrica vs puntaje)
- [ ] `show_chart` (gráficas nativas: barras, líneas, dispersión, radar)
- [ ] Imágenes en el mensaje (solo modelos con entrada de imagen) y búsqueda por foto desde el chat
- [x] Idioma de respuesta: el de la app (`Locale.getDefault()`, respeta el idioma por app) va fijo en el prompt; solo cambia si el usuario escribe en otro

## Etapa 5: puntuación
- [x] Interfaz `Scorer`; `JevScorer` por OpenCode. Respuesta real: `answers.<id>.{noul | score, confidence, probabilities, legend}`; `score` es índice 0-based sobre `criteria` (con 10 niveles "1".."10": rating = score + 1). ~$0.00002 por anuncio
- ~~Alternativa: Jev por OpenRouter~~: descartada, Jev sigue solo por OpenCode
- [x] Descarte por `noul` con alta confianza (`AiScore.irrelevant`, < 0.15)
- [x] Fórmula documentada y ajustable (`ScoreWeights`, ADR 0002): poca confianza acerca a 5.5, poca relevancia acerca a 1
- [ ] Recalibrar umbrales de `ScoreWeights` con más respuestas reales de Jev
- [x] Laya (ONNX on-device): solo la interfaz, no implementar (`Scorer`)

## Etapa 6: chat
- [x] Pestaña Chat; selector de modelo (chip arriba, guarda el modelo por defecto)
- [x] Adjuntos desde el catálogo (chips con foto, quitar); aviso "Ver chat" en el catálogo
- [x] Bloques: tarjetas con puntaje y porqué, tabla comparativa, panel de pasos plegable
- [x] Estados: pensando, pasos en curso, detener, error con reintentar, nuevo chat
- [x] Verificado en emulador con DeepSeek V4.1 Flash por Go: búsqueda + puntaje + comparación de adjuntos
- [x] Historial de chats (archivos JSON + índice, no Room). De eBay solo id + título + imagen + precio con fecha; nada del vendedor; refrescar al abrir (> 6 h)
- [x] El turno sobrevive a minimizar: foreground service `dataSync` mientras el agente corre (`AgentKeepAlive`)
- [x] Error del turno como tarjeta (icono, título, detalle, reintentar tonal) en vez de la pastilla roja
- [x] Títulos cortos con un modelo gratis del plan (`ChatTitles`, elegido del catálogo); si falla, el primer mensaje
- [x] Verificado en Pixel 9: minimizar a mitad de turno, título generado, tarjeta de error
- [x] Pedir `POST_NOTIFICATIONS` (13+) en el primer turno, una sola vez
- [x] Scroll del chat: seguir el fondo solo si estás abajo; botón "ir a lo último" con anillo mientras escribe
- [x] Verificado en Pixel 9: permiso, notificación inmediata, seguir el fondo, botón, minimizar sin ANR
- [x] Revisar en la licencia de eBay los límites de caché de datos de listados antes de guardar historial
