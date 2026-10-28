# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Fixed
- Price stats only compare listings of the same model: titles must carry
  the model numbers of the search (and XT, Ti or Super when asked), and
  empty boxes are left out.
- Saving from the catalog no longer says it went to Budgets.
- Saved chats no longer keep anything about sellers (feedback percentage
  and count), neither in listings nor in the search results the agent saw.
  Existing chats are cleaned once on the next start.
- Jev no longer marks build parts as "not what you asked for": each carousel
  is scored against what the agent says it is for, and a part counts when a
  part is what you want.
- The chat no longer jumps to the first message when the agent starts
  thinking.
- The chat no longer jumps while the agent alternates between thinking and
  writing. It follows new content only when you are at the bottom; scrolled
  up, it stays put and a small button takes you back (with a ring while the
  agent is still writing). The top bar shows the generated title.
- The app asks for notification permission on the first answer (Android
  13+), so the "looking for deals" notification is visible.
- Minimizing the app no longer cuts the agent off mid-answer: a foreground
  service keeps the process alive while it works.
- Failed answers show a card with an icon, the cause and a Retry button
  that matches the rest of the chat.

### Added
- "Ask Yasui" widget: a search bar for the home screen (4x1, shrinks to 2x1)
  that opens a new chat with the keyboard up, or searches the catalog by
  photo from the camera or the gallery.
- "Latest deal" widget (2x2, or 2x1 compact): photo, price, score and age of
  the newest deal your hunts found; tapping it opens the listing.
- Home screen widget "Yasui deals": active hunts with the latest deal each
  one found (newest first, up to 5); tapping it opens Saved. It refreshes
  after every hunt run and every 30 minutes, and the widget picker shows a
  real preview.
- "Show auctions" setting, off by default: with it off every search (catalog,
  Yasui, hunts, similar and photo searches) asks eBay for Buy It Now only.
- Search by photo from the catalog: the camera icon in the search field
  takes a photo or picks one from the gallery and searches eBay with it,
  using the catalog filters. The photo is not stored.
- Share a listing from the eBay app to Yasui: it opens in the listing
  detail. Listings that do not come from a catalog search are compared
  against a short search with their title.
- Listing detail inside Yasui: all photos, the total broken down with
  delivery estimate and import charges, condition note, item specifics,
  returns and seller rating. "Is it a good price?" compares it live with
  the current search (lowest, median, highest, price per GB, cheaper
  listings with the same or better specs) and can score it with Jev on
  demand. Nothing of it is stored.
- Catalog showcase instead of an empty screen: a sticky search field,
  quick links (Ask Yasui, Saved, Budgets), rows with "See all" for deals
  your hunts found, listings viewed this session and saved listings with
  fresh prices, then categories and recent searches.
- Photos in the chat: attach from the camera or the gallery (up to 4 per
  message). Models with image input see them; any model can search eBay
  with them (`search_by_photo`). Photos stay on the phone, next to their
  chat, and are deleted with it.
- Charts in the chat: the agent can draw a bar, line, scatter or radar
  chart (`show_chart`), for example price against VRAM or criteria per
  option.
- "Cheaper than N% here" badge in the catalog: a listing's total against
  the others in the same search and condition (buy-it-now only, at least 8
  of them, top 25%). No AI and no price history.
- Auctions on cards: bid count and time left. Auction-only listings use the
  current bid as their price; the agent and Jev are told it is not final,
  and hunts and the price badge leave them out.
- Telegram alerts: deals from your hunts also arrive in Telegram through your
  own bot, as a short message without the listing's details. Set it up in
  More (token, /start, link, test); each hunt has its own switch.
- Voice input in the chat: tap the mic when the field is empty to dictate.
- Guided setup: step-by-step instructions and the same forms as Settings to
  get and test the eBay and OpenCode keys, pick the chat model, set the
  courier and, optionally, Tavily. It opens on first run without keys and
  from Settings.
- Hunts (ADR 0005): Yasui watches eBay in the background for a search and
  notifies the phone when a listing is at or below your price, gets a high
  Jev score, or is cheaper than most of the same search. Create them from a
  saved listing or by asking the chat; manage them at the top of Saved. No
  price history is kept (eBay license).
- Budgets (ADR 0004): the agent puts together sets across messages and
  chats (a PC, a setup), with one slot per component, the chosen item,
  alternative packs with their own totals and an optional budget. New
  Budgets tab to review and edit them, and a Saved list fed from the
  catalog card menu.
- "My pick" on carousel cards: mark the one you want even if it is not the
  agent's; the next message tells the agent, and it becomes the chosen item
  when added to a budget.
- New chat welcome: the logo over a slowly spinning halo, a greeting with a
  one-time shimmer, and "For you" tiles that pick up your recent chats.
- Memory: the agent keeps a short profile of you and its own notes across
  chats, and you set its personality. Everything stays on the phone and is
  editable in Settings → Memory (ADR 0003).
- Chat titles are written by a free model from your OpenCode plan (2 to 5
  words, in the app language) instead of copying the first message.
- Chat history: saved on the phone only, with search, filters, an icon
  per topic and a color and shape per outcome. Reopened chats refresh
  eBay prices older than 6 hours and drop ended listings (eBay API
  License §8.1).
- Full results screen (optional, from a link at the end of an answer):
  verdict, research, ranked listings with pros and cons, comparison and
  a metric-versus-score chart.
- Visible reasoning: "Thinking…" while the model reasons, folded to
  "Thought for N s" when done.
- OpenAI Responses API support (Muse and OpenAI models).
- Web research for the agent with Tavily (key in Settings, stored
  encrypted): `web_search` (whole web or specific sites such as Reddit)
  and `read_pages`, with a per-message budget. The agent turns
  open-ended requests into criteria and a metric before searching eBay.
- `show_table`: compact summary tables inside the chat (candidate models,
  computed metrics), with the recommended row highlighted.
- Sources block at the end of an answer that used web research.

- Chat tab with a shopping agent (OpenCode, streaming, tool calling): it
  runs several concrete eBay searches, reads listings to verify specs,
  shows its picks as cards scored 1-10 by Jev with a short reason, and
  builds comparison tables. Model picker in the chat, listings attached
  from Search, collapsible step panel, stop, retry and new chat.
- Catalog: eBay search with sort, price, condition, Buy It Now and
  free-shipping filters, infinite scroll and a two-column grid of listing
  cards (image, total cost to the courier ZIP, seller rating, parsed specs,
  variations warning).
- Grid or list view toggle (remembered); the list view uses wide, compact
  cards with the photo on the left and specs at a glance.
- Search FAB (shrinks on scroll) that opens a full-screen search with
  recent searches.
- Card menu: find similar (by photo, same category and filters), ask the
  agent, open in eBay. Long press to select several and send them to the
  chat draft.
- Settings for eBay keys, OpenCode key, default model and courier ZIP, each
  with a connection test. Secrets live in a Tink-encrypted DataStore keyed by
  the Android Keystore.
- OpenCode plan switch (Zen pay-as-you-go or Go subscription). Go sends a
  per-session `x-opencode-session` header; Jev scoring always uses Zen.
- Model picker built from OpenCode models plus models.dev capabilities
  (endpoint, tool calling, image input, price).
- eBay Browse client: cached app token with renewal, search with filters,
  aspects, sort and paging, item details, search by image. Listings carry
  total cost to the courier ZIP, parsed specs (RAM, storage, CPU) and a
  variations flag.
- Cloudflare Worker for eBay Marketplace Account Deletion notifications.

### Changed
- New launcher icon: black disc with a white price tag, no background.
- Hunt settings: Save moved to the top bar; the Cancel button is gone (back
  does that).
- Yasui opens on the agent: the first tab is "Yasui", with the logo, and the
  catalog comes second.
- The catalog connects to the rest: add a listing to a budget, hunt it, or
  hunt the whole search with its filters.
- Budgets redesign: a summary of what is committed, cards with status and
  thumbnails, Parts and Packs tabs, alternatives with price differences, what
  each pack changes, undo after choosing, and a sheet to create a budget.
- The agent's carousel is titled "What I found" so it does not clash with
  "My pick".
- Scores: an unsure answer from Jev moves the rating toward neutral and a
  doubtful match moves it down (ADR 0002). Confident, relevant ratings are
  unchanged.
- The agent always answers in the app language (per-app language or the
  system one) instead of drifting into English after tool results.
- Landscape and wide screens use a navigation rail instead of the bottom
  bar.
- Chat redesign (v2, `docs/design/`): replies without a bubble, steps on one
  collapsible line, picks as a card carousel with the best one marked,
  comparison table that highlights the winning value per row, follow-up
  suggestions from the agent, and a pill composer with attach button and
  model chip. New attach sheet with recently seen listings.
- Saved secrets (eBay client secret, OpenCode key) are never loaded back
  into Settings: the field starts empty and shows only the last 4
  characters, the eye toggle only reveals what is being typed, and saved
  secrets can be deleted. Connection tests use the saved value internally.

