# ADR 0002 — Scoring: Jev decides, the app only dampens doubt

- Status: accepted
- Date: 2026-10-26

## Context

Every listing the agent shows carries a score from 1 to 10. Jev
(`jev-1.13`, through OpenCode) computes it with a single call per listing
and two questions (`JevScorer`):

- `fit` (type `score`, criteria "1".."10"): how good a match and a deal it is
  for what was asked. `score` is the probability-weighted 0-based index, so
  the raw rating is `score + 1`. It comes with a `confidence`.
- `relevant` (type `noul`): probability that it is the kind of item the
  shopper is looking for. A part counts when that part is what they want (a
  CPU for a build); an accessory or a different product does not.

The request Jev compares against is the agent's `looking_for` for that
carousel ("CPU for a Lenovo P720 (LGA3647, dual socket)"), or the user's
message when the agent gives none. Scoring against the raw message marked
every part of a build as off-target (relevance 0.02-0.06 in a real chat).

Jev already receives price, shipping, condition, seller feedback and the
extracted specs. A formula that added price or seller again would count
them twice.

## Decision

The rating is Jev's raw value with two adjustments (`ScoreWeights.adjust`,
in `domain/Scorer.kt`):

1. Confidence: `sure = min(1, confidence / 0.5)`;
   `trusted = 5.5 + (raw - 5.5) * sure`. With low confidence the rating moves
   toward neutral. A response without confidence is not penalized.
2. Relevance: `fits = min(1, relevant / 0.5)`;
   `rating = 1 + (trusted - 1) * fits`. A doubtful listing moves down toward 1.

Above both thresholds the rating does not change. In addition,
`relevant < 0.15` marks the listing as discarded (`AiScore.irrelevant`): the
card says so and uses the error color.

## Consequences

- The thresholds come from a single real capture (confidence 0.56 on a
  clear answer, probabilities 0.39 and 0.3 on the two top levels). They must
  be recalibrated with more responses before being exposed in Settings.
- Chats saved before this change keep their raw rating; it is not
  recomputed.
- Laya (ONNX on the phone) will implement `Scorer`; its raw rating must go
  through the same `ScoreWeights`.
