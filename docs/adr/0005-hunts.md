# ADR 0005 — Hunts: background deal alerts without keeping eBay data

- Status: accepted
- Date: 2026-10-27

## Context

The Open Design prototype (`docs/design/budgets-saved.html`) turns Saved into
"hunts": each saved item is searched in the background and the person is
alerted when a deal shows up. It shows a 30-day average, a price-history
sparkline, a "% below average" rule, and Telegram messages.

The eBay API License Agreement allows only temporary intermediate copies of
eBay content, deleted once no longer needed; listing data shown must be at
most 6 hours older than eBay, or say how old it is. Since June 2025, market
trend, pricing and sales data is restricted, and building pricing tools with
eBay data needs eBay's prior written consent. A 30-day price history or
average built from repeated searches is exactly that kind of data.

## Decision

### What a hunt stores (all of it the person's own data)

```
Hunt(id, name, query: SearchQuery, rule: Rule, every: 1|3|6|12|24 h,
     notify: Boolean, quiet: Boolean, paused: Boolean,
     lastRunAt, alerted: Map<itemId, alertedAt>, lastMatch: Match?)
Rule = AtOrBelow(price) | MinScore(rating) | CheaperThan(percent)
Match(itemId, title, imageUrl, url, total, condition, score, foundAt)
```

- `query` reuses the catalog search (keywords, category, conditions, buying
  options, free shipping) and the courier ZIP, so totals include shipping.
- `CheaperThan(percent)` compares a listing with the other listings of the
  same run ("cheaper than 85% of comparable listings right now"). It is
  computed live and never stored; it is the same signal as the planned
  "is it a good price?" badge.
- `alerted` keeps only item ids and times, to avoid repeating an alert; ids
  older than 30 days are dropped.
- `lastMatch` lets the Saved tab show "Deal found". It follows the 6-hour
  rule like history and budgets: older than 6 hours, it shows its age and
  opening it re-checks the listing with `getItem`; ended listings are
  dropped.
- No price history, no averages, no sparkline.

### Running

- One periodic WorkManager job (every hour, network required) runs the hunts
  that are due. Each hunt costs one eBay search; only listings that pass the
  price and condition filters are scored with Jev (at most 5 per run, using
  the Zen balance).
- WorkManager is a new dependency (`androidx.work:work-runtime` 2.12.0;
  the `-ktx` artifact is empty since 2.9), the supported way to run
  deferrable background work. The worker gets its dependencies from Hilt
  through an `@EntryPoint`, so neither hilt-work nor a custom
  `WorkerFactory` with manifest changes is needed.
- A match posts a "Deals" notification (high importance; silent during quiet
  hours, 23:00–08:00) that opens the hunt in the app.

### Creating and editing

- From a saved listing ("Hunt this": its title as the query, its total as
  the target), from the catalog search ("Hunt this search"), or from the chat
  through a `hunt` agent tool (create, list, pause), with the same rules.
- Saved tab: hunts on top (status Hunting / Deal found / Paused, rule,
  frequency, next run, pause, edit), saved listings below.
- Hunt settings screen as in the prototype, minus the average-based rule and
  Telegram.

### Telegram (amended 2026-10-27)

Added with a minimal message: only the hunt name and a prompt to open the app
("Deal for "X100V". Open Yasui to see it."). No listing title, price, image
or link goes through Telegram, since the license does not clearly allow
passing eBay content to a third party.

- The person creates their own bot with @BotFather and pastes its token in
  Settings (encrypted in `SecretStore`, never shown again). Saving checks it
  with `getMe`.
- Linking: the person sends `/start` to the bot; the app reads `getUpdates`
  and keeps the chat id of the latest private `/start`. A new token forgets
  the linked chat.
- Each hunt has a Telegram switch (on by default); messages are sent from the
  phone during the run, so they wait if the phone is offline.

## Alternatives

1. **Price history and averages** (prototype) — rejected: stores and
   aggregates eBay pricing data beyond the session; needs eBay's consent.
2. **A foreground service polling** — rejected: battery and a permanent
   notification for something that can wait.
3. **A server with push (FCM)** — rejected: Yasui has no backend.

## Consequences

- Alerts are only as good as the person's target or Jev's score; there is no
  "below the usual price" without history.
- Background runs spend Jev balance; the settings screen says so, and the
  5-per-run cap bounds it.
- Doze can delay runs; "every hour" means "about every hour".
