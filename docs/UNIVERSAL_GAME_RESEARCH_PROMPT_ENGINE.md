# Universal Game Research Prompt Engine

TechScan AI must generate and execute a genre-adaptive research plan for every selected game, not a Ludo-specific prompt list.

## Prompt catalogue
The Kotlin engine defines 35 universal prompts across identity, genre, modes, UX, gameplay loop, world/board topology, entities, rules, state machines, randomness, AI, scoring, difficulty, progression, economy, inventory, social, multiplayer, synchronization, offline behavior, persistence, backend clues, assets, engine architecture, security, monetization, performance, failures, accessibility, compatibility, tests, reconstruction and evidence coverage.

It adds genre modules for board/card, puzzle, racing, sports, RPG, strategy, simulation, arcade and sandbox games. Secondary genre candidates are additive and deduplicated.

## Execution contract
For each prompt:
1. Resolve target app identity and selected APK version.
2. Gather only applicable evidence from APK static analysis, public publisher documentation, user-provided screenshots/video/observations, authorized source, and user-authorized server exports.
3. Record status as VERIFIED, PROBABLE, UNKNOWN, ASSUMED, NOT_APPLICABLE or EXTERNAL_UNVERIFIED.
4. Preserve exact evidence IDs, source locators, collection method, timestamp, confidence, limitations and contradictions.
5. Mark prompt COMPLETE only when a cited finding answers it to a declared confidence threshold. Prompt generation or parser execution alone is not completion.
6. Recompute domain coverage; report UNKNOWN separately from NOT_APPLICABLE.
7. Generate the single-file reconstruction dossier and trace every proposed requirement to evidence or a clearly labelled assumption.

## Safety and integrity
- Static APK analysis is read-only and bounded.
- Never execute target APK code or imported scripts.
- Never probe private endpoints, bypass authentication, guess credentials or collect secrets.
- Network/server claims require authorized user-supplied logs/schemas or public documentation; passive APK strings are clues only.
- Do not reuse assets unless their licence/provenance is independently verified.
- The goal is an original compatible design specification, not proprietary source recovery or copying protected branding/assets.
- A weighted evidence coverage score is not certainty and must not be marketed as "99% understanding".

## Current implementation boundary
This change adds the reusable Kotlin prompt catalogue/builder and unit tests. It does not yet wire prompt execution into MainActivity, persist per-game prompt statuses, or create video frame interpretation. Those are explicit follow-up tasks and must be completed before describing the engine as fully integrated.
