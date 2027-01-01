# PR #87 — Unity and AssetBundle evidence

## Objective
Improve read-only Unity APK evidence without claiming proprietary asset or source recovery.

## Implementation work
- Detect UnityFS and legacy bundle signatures using bounded header reads.
- Record signature, header/version fields only when structurally valid, source path, byte size, SHA-256, parser status and truncation.
- Mark bundle payload as NOT_DECODED unless a safe, tested parser is actually implemented.
- Add malformed, truncated, random-data and oversized fixtures.
- Keep existing Unity configuration-key extraction and ensure values/secrets are not emitted.

## Acceptance
- No APK code execution, network access, decryption, authentication bypass or asset redistribution.
- Invalid headers never become positive engine claims.
- Every limit and skipped item is reported.
- Unit tests and Android Debug APK CI pass on this branch.

## Status
Workstream opened; implementation and CI are pending.