# PR #89 — Evidence-ranked game logic fitment engine

## Objective
Turn existing genre and gameplay clues into explicit, testable reconstruction candidates while keeping assumptions separate from target facts.

## Implementation work
- Add a structured subsystem matrix for core loop, rules, state transitions, progression, AI, networking, persistence and monetization.
- Emit evidence references, evidence class, confidence rationale, alternatives, missing observations and clean-room design choices.
- Add genre baselines only when genre identification is supported; mark them PUBLIC_RULE_BASELINE / ASSUMED_BASELINE.
- Never fabricate probabilities, economy rates, matchmaking policy, server validation or target-specific rule values.
- Add deterministic tests for ambiguous genre, contradictory observations and missing evidence.

## Acceptance
- Every inference is traceable to a clue or explicitly marked as a baseline/design choice.
- No proprietary code/assets copied.
- Unit tests and Android Debug APK CI pass.

## Status
Workstream opened; implementation and CI are pending.