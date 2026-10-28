# PLAN.md — Yasui

## Stage 0: foundation
- [x] `yasui` repo (private), `main` branch
- [x] Logo A (price tag) + adaptive and monochrome icon
- [x] Browse API test in production: application token + search with `X-EBAY-C-ENDUSERCTX` (HTTP 200)
- [x] Nimbo theme and `ui/common`; new architecture (ADR 0001): Hilt, typed NavHost, ViewModels, DataStore
- [x] Build + tests green
- [x] Rotation keeps state (emulator: search, results and scores survive)
- [ ] Verify on the phone: theme/seed/language

## Stage 1: Settings + secure storage
- [x] `SecretStore`: DataStore + `AeadSerializer` (datastore-tink), keyset protected by the Android Keystore
- [x] eBay: Client ID + Secret, "Test connection" (requests an application token)
- [x] OpenCode: API key, "Test connection" (minimal `noul` question to `jev-1.13`)
- [x] Default model: catalog = `/inference/v1/models` crossed with models.dev (`opencode`): endpoint, tool calling, image, price
- [x] Courier: country + zip code (validated)
- [x] Verified on the phone: eBay gives a token from the app, real catalog, keys and zip persist after restart
- [x] Zen / Go plan in Settings: `/inference/go/...` routes, `opencode-go` catalog, `x-opencode-session` + custom User-Agent (Go requires it)
- [x] Go key tested with curl: chat OK through Go; Jev does not exist in Go and returns 402 in Zen (no balance)
- [x] Zen balance added; on the phone with the Go plan: "Chat: connected" and "Jev: connected", Go catalog loads
- ~~Cloudflare Workers AI~~: Jev goes through OpenCode (`/inference/systemone/v1/systemone`, same key)

## Stage 2: eBay client
- [x] OAuth token cached and renewed on expiry
- [x] `search` (limit/offset, filters, sort), dedupe by item_id; `getItem`
- [x] Normalized `Listing` + extracted specs (RAM, CPU, storage)
- [x] Verify that the courier zip changes shipping on listings with calculated shipping
- [x] Search by photo: `search_by_image` answers with our keyset (client done)
- [x] Find similar: listing photo (500 px) + its category + catalog filters
- Real findings: `sort=price` sorts by price + shipping to the zip; the zip changes calculated shipping (same item: $10.72 Miami, $15.43 Seattle); the "RAM Size" aspect is filled in by the seller and lies (a Chromebit 2GB RAM/16GB eMMC shows up as "16 GB") → validate with Jev; listings with variations (`itemGroupType`) show the price of an arbitrary configuration → flagged with `hasVariations`

## Stage 3: catalog (search only; the AI lives in the chat)
- [x] Search with filters (sort, price, new/refurbished/used, buy it now, free shipping) and pagination on scroll
- [x] Grid / list view (remembered): list = wide compact card with full-height photo, large price, condition, seller and specs
- [x] Grid of vertical cards (`ui/common/ListingCard`): square image, total with shipping, condition, seller, specs, variations; actions in the ⋮ menu
- [x] Actions: similar (eBay image search), ask the agent (chat draft), open in eBay
- [x] Multi-select (long press) → send to chat (`ChatDraft`, memory only)
- [x] "Search" FAB like Nimbo (shrinks on scroll) that opens full-screen search (M3) with history (`SearchHistory`, 20 recent)
- [x] States: empty, loading (centered), no results (clear filters), error with "Open settings"
- ~~Jev score in the catalog~~: the catalog uses no AI; the agent gives the score in the chat
- [x] Landscape: NavigationRail instead of the bottom bar (width >= 600 dp or height < 480 dp, no new dependency)
- [x] Rail verified on a Pixel 9
- [ ] Coil 3.5+ needs Kotlin 2.4: bump Kotlin when it fits

## Stage 7: memory (ADR 0003)
- [x] `memory` tool (add/patch/remove, all-or-nothing batch) over `user` (1,375) and `memory` (2,200) stores; entries carry their last-change date
- [x] Full store returns an error with usage and entries; the agent removes or merges the oldest; no automatic eviction
- [x] Snapshot frozen per chat; SOUL (personality) written by the user only, with a default seed
- [x] Scan: invisible Unicode, injection phrasing, keys, eBay listings/item ids
- [x] Settings → Memory: edit the three files, usage bar, clear
- [x] Verified on a Pixel 9: agent saves a preference, next chat uses it, editing in Settings
- [x] Welcome view like Gema (gInm): orb with rotating halo, greeting shimmer, "For you" (recent chats) + fixed suggestions, staggered tiles, pulsing placeholders
- [x] Welcome view verified on a Pixel 9

## Stage 8: builds (budgets / carts)
- [x] ADR 0004: build model, license rules, agent tools
- [x] Build = name, optional budget, slots (CPU, RAM, GPU…) with candidate listings; packs (e.g. "Budget", "Balanced") pick one candidate per slot, with a total each
- [x] Listing data kept like history: id + title + image + price with date; refresh when older than 6 h, drop ended listings
- [x] Agent tools: list builds, read one, edit in batches (create, add/remove item, add/rename pack, set budget); available in any chat
- [x] Chat block: build card (slots, totals per pack, budget bar) and pack comparison
- [x] Builds tab in the navbar (Search · Chat · Builds · More): list, detail, edit by hand, open in eBay
- [x] "Saved" list for single listings (replaces a separate favorites feature), in its own navbar tab (Search · Chat · Budgets · Saved · More)
- [x] Redesign the Budgets screens from the Open Design prototype: committed summary, cards with status and thumbnails, Parts/Packs tabs, collapsible alternatives with price deltas, pack changes, undo, new-budget sheet, options sheet; Jev score kept per item
- [x] Budgets redesign verified on a Pixel 9
- [x] License review for hunts: no price history or averages, Telegram deferred (ADR 0005)
- [x] "My pick": tap any card in a carousel to mark it as the user's choice (one per carousel, saved with the chat), shown next to the agent's best pick
- [x] The next turn tells the agent which listing the user picked; it starts from it and may ask why when it differs from its own pick
- [ ] A clear pattern in the user's picks may go to the `user` memory as a preference (never the listing itself)
- [x] In a build, the user's pick is the one used in the pack
- [x] Builds verified on a Pixel 9: agent builds a PC across messages, packs, Budgets tab, Save from the catalog, My pick
- [x] Chat history on disk has nothing about the seller: listings and tool results are cleaned on save; index v3 rewrites existing chats once
- ~~Adjust Jev's score from user picks~~: the score rates the deal, the pick is a preference; also too close to training on eBay data

## Stage 9: deal insights and alerts
- [x] "Is it a good price?": percentile against comparable listings in the same search, as a card badge (no AI): same condition, buy-it-now only, 8+ comparables, top 25%
- [x] Auctions: time left, current bid and bid count on cards; the agent weighs auctions apart from buy-it-now; hunts and the price badge skip auction-only listings
- [x] Hunts (ADR 0005): saved query + rule (at or below a price, Jev score, cheaper than N% of the same run), checked hourly in the background (WorkManager), notification on a match; from a saved listing or the chat; no price history (eBay license)
- [x] Saved tab: hunts on top (status, rule, last match with its age, frequency, next run, pause, edit, run now), saved listings below with "Hunt this"; hunt settings screen
- [x] Catalog connected to the rest: "Hunt this" and "Add to budget" in the card menu, "Hunt this search" in the results header (max price becomes the target)
- [x] Yasui (logo) is the first tab and the start screen; the catalog is second
- [ ] Verify hunts on the phone: create from Saved and from the chat, run now, notification opens Saved, pause, edit
- [x] Telegram alerts (ADR 0005 amendment): own bot token, link with /start, test message, per-hunt switch; minimal message without listing data
- [x] Verify Telegram on the phone (Pixel 9): save token, /start, link, test

## Stage 10: onboarding and input
- [x] Voice input in the composer (system speech recognizer, no mic permission; mic shows when the field is empty)
- [x] Guided setup: welcome, eBay, OpenCode + model, courier, Tavily (optional), reusing the Settings forms; first run without keys, and from Settings → Guided setup
- [x] Voice and guided setup verified on a Pixel 9

## Other stores
- ~~Amazon~~: Creators API needs Associates + 10 qualifying sales in 30 days; revisit if that changes
- ~~AliExpress~~: viable (affiliate API) but parked; eBay only for now

## Stage 11: listing detail and more ways in
- [x] Listing detail screen in the catalog (getItem): photos, total breakdown and delivery estimate, condition note, aspects, returns, seller rating (no username), auction state; open in eBay, save, add to budget, hunt, ask Yasui, similar
- [x] Detail stats, live against the current search only (never stored): price position (min, median, max of the same condition), price per unit when specs allow, cheaper listings with equal or better specs, Jev score on demand
- [x] Share from the eBay app to Yasui (share intent, `getItemByLegacyId`, item group fallback): opens the listing detail; short links resolved hop by hop; compared against a short title search when not from the catalog
- [x] Search by photo from the catalog (camera in the search field; reuses the chat camera/gallery and `search_by_image`; photo kept in memory only)
- ~~Reminder before a saved auction ends~~: auctions cannot be paid from the user's country; hidden by default instead
- [x] "Show auctions" setting (off by default): Buy It Now only in the catalog, the agent, hunts, similar and photo searches
- [x] Home screen widget with hunt deals (Glance; new dependency)
- [x] "Ask Yasui" widget (4x1, shrinks to 2x1): new chat, or search by photo with the camera or gallery
- [x] "Latest deal" widget (2x2 or 2x1): photo, price and score of the newest hunt deal; opens its listing
- [ ] "Price dropped" on Saved after the 6 h refresh: check against the eBay license first (ADR 0005 avoids price history)

## Home (later)
- [x] Catalog showcase (no search yet): sticky search field, quick links, rows for hunt deals, recently viewed and fresh saved, categories, recent searches
- [ ] Home screen with three blocks, each with its own UI: suggestions, recommendations and history (searches and chats)

## Stage 4: OpenCode with tool calling
- [x] `/chat/completions` and `/messages` adapters with SSE streaming (tested with real Go captures); `/responses` done (Muse, OpenAI); Gemini shows as "soon"
- [x] Data tools: `search_ebay`, `get_item`; per-message budget (8 searches, 6 reads)
- [x] Presentation tools: `show_products` (cards + Jev score + reason), `show_comparison` (table)
- [x] In the last steps only presentation tools (removing all of them makes DeepSeek write its call syntax as text)
- [x] Web research with Tavily (`web_search`, `read_pages`), `show_table`, sources block
- [x] Full results screen (verdict, ranking, pros/cons, metric vs score chart)
- [x] `show_chart` (native charts: bar, line, scatter, radar): drawn with the theme colors; horizontal bars so long labels read on a phone; no price history (the app has none)
- [x] Images in the message (only models with image input) and search by photo from the chat: camera and gallery without permissions, 1024 px JPEG per chat (deleted with it), `search_by_photo` for any model; photos are not re-sent after reopening a chat
- [x] Answer language: the app's (`Locale.getDefault()`, honors the per-app language) is pinned in the prompt; it only switches if the user writes in another one

## Stage 5: scoring
- [x] `Scorer` interface; `JevScorer` through OpenCode. Real response: `answers.<id>.{noul | score, confidence, probabilities, legend}`; `score` is a 0-based index over `criteria` (with 10 levels "1".."10": rating = score + 1). ~$0.00002 per listing
- ~~Alternative: Jev through OpenRouter~~: dropped, Jev stays on OpenCode only
- [x] Discard by `noul` with high confidence (`AiScore.irrelevant`, < 0.15)
- [x] Documented, adjustable formula (`ScoreWeights`, ADR 0002): low confidence pulls toward 5.5, low relevance pulls toward 1
- [ ] Recalibrate `ScoreWeights` thresholds with more real Jev responses
- [x] Laya (ONNX on-device): interface only, not implemented (`Scorer`)

## Stage 6: chat
- [x] Chat tab; model picker (chip at the top, saves the default model)
- [x] Attachments from the catalog (photo chips, remove); "View chat" notice in the catalog
- [x] Blocks: cards with score and reason, comparison table, collapsible steps panel
- [x] States: thinking, steps in progress, stop, error with retry, new chat
- [x] Verified on the emulator with DeepSeek V4.1 Flash through Go: search + scoring + comparison of attachments
- [x] Chat history (JSON files + index, not Room). From eBay only id + title + image + price with date; nothing about the seller; refresh on open (> 6 h)
- [x] Review the eBay license limits on caching listing data before saving history
- [x] The turn survives minimizing: `dataSync` foreground service while the agent runs (`AgentKeepAlive`)
- [x] Turn error as a card (icon, title, detail, tonal retry) instead of the red pill
- [x] Short titles from a free model of the plan (`ChatTitles`, picked from the catalog); on failure, the first message
- [x] Verified on a Pixel 9: minimizing mid-turn, generated title, error card
- [x] Request `POST_NOTIFICATIONS` (13+) on the first turn, only once
- [x] Chat scroll: follow the bottom only when you are there; "jump to latest" button with a ring while writing
- [x] Verified on a Pixel 9: permission, immediate notification, follow the bottom, button, minimizing without ANR
- [x] Follow the bottom with the exact remaining distance (the giant scroll delta jumped to the first message when thinking started)
