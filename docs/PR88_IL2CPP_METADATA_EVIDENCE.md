# PR #88 — IL2CPP metadata structural evidence

## Objective
Extract additional safe semantic metadata from valid IL2CPP metadata tables where the format is supported.

## Implementation work
- Revalidate header, version and table ranges before every read.
- Add bounded table summaries and stable indices for supported metadata records.
- Preserve raw names only when safely decoded and non-sensitive; never claim a dump.cs or recovered source.
- Distinguish unsupported versions, malformed ranges, encrypted/obfuscated data and unavailable metadata.
- Add fixture tests for valid, truncated, out-of-range and unsupported-version inputs.

## Acceptance
- Strict byte/count budgets; no unbounded allocations.
- No APK execution or protection bypass.
- Output labels structural metadata, not runtime call graphs.
- Unit tests and Android Debug APK CI pass.

## Status
Workstream opened; implementation and CI are pending.