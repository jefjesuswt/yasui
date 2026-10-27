# ADR 0004 — Builds ("Presupuestos"): slots, choices and packs the agent can edit from any chat

- Status: accepted
- Date: 2026-10-27

## Context

People shop for sets, not single items: a PC (CPU, board, RAM, GPU, PSU), a
home office, a camera kit. Today each chat answers one question and the
picks stay buried in that chat. We want a saved, priced set that grows across
messages and chats, with alternative combinations to compare, and a way for
the person to say "this one" even when it is not the agent's pick.

## Decision

### Model (pure, `domain/Build.kt`)

```
Build(id, name, kind = PROJECT | SAVED, budget: Money?, createdAt, updatedAt,
      slots: List<Slot>, packs: List<Pack>)
Slot(name, items: List<BuildItem>, chosen: itemId?)      // "CPU", "RAM", ...
Pack(name, picks: Map<slotName, itemId>)                  // "Budget", "Balanced"
BuildItem(itemId, title, imageUrl, url, condition, total: Money,
          pricedAt, note: String?)                        // note = agent's reason
```

- **Chosen per slot** is the current selection; the build total is the sum of
  the chosen items (a slot without a choice uses its first item). The budget
  bar compares that total with `budget`.
- **Packs** are named alternative selections over the same candidates, each
  with its own total. Comparing packs is a table: one column per pack, one
  row per slot, plus the total.
- **SAVED** is one special build per install, "Saved", with a single slot
  and no packs. It replaces a separate favorites feature.
- Limits: 30 builds, 12 slots per build, 6 items per slot, 4 packs.

### eBay license

A `BuildItem` keeps only what history needs to show and re-check a listing:
id, title, image, URL, condition and total with the time it was priced.
Nothing about the seller. When a build is opened (tab or agent) and an item
was priced more than 6 hours ago, it is fetched again with `getItem`; ended
listings (404/410) are removed and the person is told. This is the same rule
as the chat history (eBay API License §8.1).

The chat history currently stores the full `Listing`, including the seller's
feedback percentage and count. That contradicts PLAN and CHANGELOG ("nothing
about the seller"); it is fixed separately, not in this change.

### Agent tools (available in every chat)

- `builds` — `list` (id, name, kind, total, budget, slot names) or `get`
  (`build_id`: full build with items and packs, after the 6-hour refresh).
- `edit_build` — one all-or-nothing batch, like `memory`:
  `create(name, budget?)`, `rename`, `set_budget`, `add_item(slot, item_id,
  note?)`, `remove_item(slot, item_id)`, `choose(slot, item_id)`,
  `set_pack(name, picks)`, `remove_pack(name)`. Items can only be added from
  listings seen in this chat, so every item is real and priced. The agent
  cannot delete a whole build; the person does that in the app.
- After a successful edit the chat shows a **build card**: slots with the
  chosen item, totals per pack, the budget bar, and a link to the build.
- The prompt tells the agent to check compatibility it can infer from specs
  (CPU socket, DDR4 vs DDR5, PSU wattage) and to say so, not to block.

### "My pick" in the chat

- Each `show_products` carousel gets a "My pick" toggle per card (one per
  carousel), stored in the block and saved with the chat. It shows next to
  the agent's best pick, not instead of it.
- The next user turn carries `<user_pick>` with the listing id and title, so
  the agent starts from it and may ask why when it differs from its own pick.
- When the agent adds a slot from that carousel to a build, the user's pick
  becomes the slot's `chosen` item.
- A clear pattern in picks may become a `user` memory entry (a preference,
  never the listing), under the memory rules of ADR 0003.
- Jev's score is not adjusted by picks: the score rates the deal, the pick is
  a preference, and learning from picks would be training on eBay data.

### App

- New navbar tab, "Presupuestos" (Search · Chat · Builds · More): list with
  "Saved" first, then builds by last change; detail with slots, chosen
  radio, packs as tabs, totals, budget bar, freshness note, open in eBay,
  remove item, rename, set budget, delete build (with confirmation).
- "Save" in the listing card menu (catalog and chat) adds to Saved.
- Storage: `filesDir/builds/builds.json`, written with
  `Files.move(REPLACE_EXISTING, ATOMIC_MOVE)`; phone only (`allowBackup=false`).

## Alternatives

1. **Room** — rejected: tens of small records; one JSON file matches the chat
   history and memory stores.
2. **Packs as separate builds** — rejected: the person compares combinations
   of the same candidates; copying them would drift.
3. **Favorites as their own feature** — rejected: a second place to save
   listings, with the same refresh rules.

## Consequences

- One more tab and two more tools in every chat (a few hundred prompt tokens).
- Opening a stale build costs one `getItem` per stale item (max 12 × 6).
- Mixed currencies inside one build are not supported: all totals are USD,
  like the rest of the app.
