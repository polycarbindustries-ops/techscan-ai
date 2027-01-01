# PR #90 — Visual and gameplay evidence

## Objective
Make screenshot and manual gameplay observations useful, traceable evidence in the reconstruction dossier.

## Implementation work
- Improve screenshot metadata, screen grouping and source-path/hash references.
- Link user-entered observations to screens, controls, state transitions and mechanics without treating them as independently verified.
- Record missing/low-quality visual evidence and unsupported formats explicitly.
- Add tests for empty, duplicate, malformed and contradictory observations.

## Acceptance
- No invented screen or mechanic from filenames alone.
- No automated login, network probing or private endpoint interaction.
- User-observed claims remain labelled USER_OBSERVED / NOT_INDEPENDENTLY_VERIFIED.
- Unit tests and Android Debug APK CI pass.

## Status
Workstream opened; implementation and CI are pending.