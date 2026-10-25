# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Changed
- Saved secrets (eBay client secret, OpenCode key) are never loaded back
  into Settings: the field starts empty and shows only the last 4
  characters, the eye toggle only reveals what is being typed, and saved
  secrets can be deleted. Connection tests use the saved value internally.

### Changed
- Saved secrets (eBay client secret, OpenCode key) are never loaded back
  into Settings: the field starts empty and shows only the last 4
  characters, the eye toggle only reveals what is being typed, and saved
  secrets can be deleted. Connection tests use the saved value internally.

### Added
- AI-enhanced catalog: eBay search with sort, price, condition, Buy It Now
  and free-shipping filters, infinite scroll, listing cards with image,
  total cost to the courier ZIP, seller rating, parsed specs and a
  variations warning.
- Card actions: find similar (by photo, same category and filters), ask
  the agent, open in eBay. Long press to select several and send them to
  the chat draft.
- On-demand Jev scoring (1-10) with sort by score and hiding listings that
  are not what was asked for.
- Project base: Material 3 theme and shared components from Nimbo, Hilt DI,
  type-safe NavHost (Search, More), DataStore-backed appearance settings.
- Price-tag logo with adaptive and themed (monochrome) icon.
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
