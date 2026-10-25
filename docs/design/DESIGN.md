# Design System: Yasui

> Category: Android app · Material 3
> Personal agent that hunts eBay deals. Same family as Nimbo: calm, dense, practical, Material You.

## 1. Visual theme

Yasui is a native Android app built with Jetpack Compose and **standard Material 3 components only**. It should feel like a quiet, competent tool: dark-first, information-dense but never cramped, with color reserved for meaning (price, score, the best pick). It shares its look with Nimbo (same seeds, type and shapes) so both apps feel like siblings.

- Dynamic color (Material You) on Android 12+; otherwise one of three seed palettes. The default is **Ocean**.
- No hardcoded colors in screens: everything comes from the color scheme roles below.
- No gradients, no glassmorphism, no emojis, no decorative illustrations.
- Product photos are the main imagery; UI chrome stays out of their way.

## 2. Color (Ocean seed; roles of `MaterialTheme.colorScheme`)

| Role | Dark | Light | Use |
|---|---|---|---|
| surface | `#111315` | `#FBF8FF` | Page background |
| surfaceContainerLow | `#191C1E` | `#F3F3F8` | Bottom sheets |
| surfaceContainer | `#1D2022` | `#EEEFF4` | Cards, navbar, step panels |
| surfaceContainerHigh | `#282A2D` | `#E8EAF0` | User bubble, composer, secondary notes |
| surfaceContainerHighest | `#333538` | `#E2E4EA` | Image placeholders, chips inside composer |
| onSurface | `#E2E2E5` | `#1A1C1E` | Primary text |
| onSurfaceVariant | `#C3C6CF` | `#43474E` | Secondary text, metadata |
| outlineVariant | `#43474E` | `#C3C6CF` | 1dp card borders, dividers |
| primary | `#ADC6FF` | `#445E91` | Score badge (good), send button, best-pick border, links |
| onPrimary | `#102F60` | `#FFFFFF` | Text on primary |
| primaryContainer | `#294786` | `#D8E2FF` | Search FAB, best-pick reason, tags |
| secondaryContainer | `#3E4759` | `#D9E2F3` | Spec badges (RAM, SSD), selected nav item, mid scores |
| tertiaryContainer | `#523F60` | `#F0DBFF` | Warnings that are not errors ("Variations", "No OS") |
| errorContainer | `#93000A` | `#FFDAD6` | "Not what you asked for", failures |

Other seeds: Meadow (`#5A9A5E`), Dusk (`#8B62BF`). Designs must work with any of them, so never rely on the blue hue itself.

## 3. Typography

Roboto Flex (variable, one file) mapped onto the standard Material 3 type scale; no custom sizes.

| Use | Style |
|---|---|
| Screen title, big greeting | headlineSmall / headlineMedium |
| Card title (listing) | bodyMedium, 2 lines fixed |
| Price total | titleMedium (grid) / titleLarge (list), SemiBold |
| Metadata (condition, seller, shipping) | labelSmall / labelMedium, onSurfaceVariant |
| Section label ("My picks") | labelLarge, uppercase allowed in mockups |
| Chat body | bodyLarge, line height ~1.5 |

## 4. Shape and spacing

- Shapes: extraSmall 4, small 8, medium 12, large 16, extraLarge 28 (dp). Cards use **large (16)**; sheets and the composer use **extraLarge (28)** or full pill.
- Grid: 16dp page gutter, 12dp between cards, 8dp between chips.
- Top bar fixed 64dp, no elevation change on scroll. Bottom nav (Mihon style): Search · Chat · More.
- Touch targets at least 40dp.

## 5. Components (existing, reuse them)

- **ListingCard (grid)**: square photo on top with a 36dp tonal ⋮ menu (Similar, Ask AI, Open in eBay); below: title 2 lines, total with shipping, shipping line, condition · seller %, one line of spec badges. Selected = 2dp primary border + check on the photo.
- **ListingRow (list)**: photo 128dp wide at full card height on the left; right: title, big total + shipping, condition · seller, spec badges incl. CPU; ⋮ in the corner. Never a row of buttons under a card.
- **InfoBadge**: small rounded label (secondaryContainer) with optional 14dp icon.
- **ScoreBadge**: sparkle icon + score `8.6`; primary when ≥ 7.5, secondaryContainer otherwise, errorContainer when irrelevant. Shown only in the chat, never in the catalog.
- **Search FAB**: ExtendedFloatingActionButton, primaryContainer, "Search" + icon; shrinks to icon on scroll; opens the M3 full-screen SearchBar with recent searches.
- **Filters**: FilterChip row at the top (sort, price, condition, Buy It Now, free shipping) plus a grid/list toggle.

## 6. Chat patterns (v2)

The chat is where the AI lives; the catalog has no AI.

- **Assistant replies have no bubble**: full-width text like a document. Only the user's messages sit in a bubble (surfaceContainerHigh, 22/22/6/22 radius), right aligned, with attached listings as 64dp thumbnails with price above it.
- **Steps on one line**: "8 searches · 4 listings read ›" with a check, expandable. While running: spinner + current step, and the last steps below with a thin vertical guide line.
- **Picks**: horizontal carousel of compact cards (score on the photo, total, spec badges, reason under a hairline). The best pick has a 2dp primary border and a tag ("Cheapest").
- **Comparison**: card with a table; winning values in primary, SemiBold.
- **Follow-ups**: outlined suggestion chips after the answer.
- **Composer**: pill (surfaceContainerHigh, 28dp) with the text on top and a row below: round + (attach), model chip (sparkle + name + chevron), round send (primary) that turns into stop while the agent works. Attachments appear inside the pill.
- **Attach sheet**: modal bottom sheet with Camera, Photos, From Search, plus recently seen listings with checkboxes and a primary "Attach N" button.
- **Empty chat**: brand mark in primaryContainer, large greeting, 2×2 suggestion cards (icon + title + hint) on surfaceContainer with 1dp outline.

## 7. Content

- Copy in the user's language (English and Spanish today). Short, concrete, money first: "$67.76 incl. shipping".
- Prices always mean **total to the courier ZIP** unless labelled "item price".
- Never invent data in mockups: use realistic eBay listings (mini PCs, GPUs).

## 8. Don'ts

- No non-Material components or custom-drawn controls when an M3 one exists.
- No AI scores or sparkle badges in the catalog.
- No colored bubbles for the assistant, no avatars, no chat-app gimmicks.
- No hardcoded hex values in production code; mockups may use the hex above.
