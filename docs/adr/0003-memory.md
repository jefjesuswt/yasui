# ADR 0003 — Memory: Hermes-style profile and notes, user-owned personality

- Status: accepted
- Date: 2026-10-26

## Context

The agent starts every chat from zero: it asks again for budget, condition
and courier details, and it cannot adapt to how the person likes answers.
Hermes Agent (Nous Research) solves this with small, bounded files that the
agent edits through one tool and that are injected into the system prompt.

## Decision

Three stores, on the phone only (`filesDir/memory`, `allowBackup=false`):

| Store | Who writes it | Limit | Content |
|---|---|---|---|
| `user` (profile) | agent, user | 1,375 chars | preferences, budget habits, constraints, how they like answers |
| `memory` (notes) | agent, user | 2,200 chars | courier facts, what worked |
| `soul` (personality) | user only | 1,500 chars | tone and identity; seeded with a default |

- **One tool, `memory`**: `target` (`user` or `memory`) plus a batch of
  `add`, `patch` (replace a span that occurs once in one entry) and `remove`
  (by a substring that identifies one entry). The batch applies entirely or
  not at all, and the limit is checked on the final result, so one batch can
  remove and add.
- **No automatic eviction.** When a write does not fit, the tool returns an
  error with the usage and the current entries. Each entry carries its
  last-change date, shown as `§ [2026-10-26] text`, and the prompt tells the
  agent to remove or merge the oldest or least useful entries. "Least
  recently accessed" is not measurable: every entry is in the prompt on
  every turn.
- **Frozen per chat.** The snapshot is loaded on the first turn of a chat and
  stays fixed for that chat (provider prefix cache); writes are saved at
  once and show up in the next chat.
- **The agent never rewrites the personality.** A self-editing persona
  drifts. Adapting to how the person talks goes in `user` ("prefers short,
  direct answers").
- **Scan before saving**: invisible Unicode, prompt-injection phrasing,
  keys and passwords, and eBay listings or item ids (eBay API License: no
  listing data beyond the session) are rejected. The prompt also says to
  save only what the person said, never content from web pages or tool
  results.
- **Editable in Settings → Memory**: one paragraph per entry; unchanged
  entries keep their date; saving is blocked while a store is over its limit.

## Alternatives

1. **Least-recently-used eviction** (the original idea) — rejected: there is
   no real access signal, and silent deletion loses facts without the agent
   or the person noticing.
2. **Agent-maintained SOUL** — rejected: personality drift, and it mixes
   identity with facts. Hermes keeps them separate for the same reason.
3. **Room or DataStore** — rejected: one small JSON file plus a text file is
   enough, and matches the chat history store.

## Consequences

- About 1,000 extra prompt tokens per chat at full usage.
- The scan is a pattern list; it blocks obvious cases, not every possible
  injection. Only the person's words should reach the tool.
- A memory file that cannot be read is kept as `memory.json.bad` and the
  store starts empty.
