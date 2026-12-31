# TechScan AI Evidence Schema

Every observation must carry an evidence level:
- **VERIFIED** — directly read from PackageManager, APK metadata, or a file entry.
- **PROBABLE** — heuristic inference such as an engine/SDK filename fingerprint.
- **UNKNOWN** — not established by available evidence.

## App identity
- Display name, package name, version, installed APK path (local-only).
- Package visibility and Android version can limit discovery.

## Package and APK evidence
- Requested permissions from package metadata.
- APK ZIP entry names and entry sizes where readable.
- DEX and native-library presence is structural evidence only, not source recovery.
- Engine/SDK fingerprints must include the matching filename and remain PROBABLE.

## User-collected evidence
- Screen name, screenshot/recording reference, timestamp, visible controls.
- Gameplay rules and behavior are user observations, not automatically verified facts.
- Personal notes must remain separate from technical findings.

## Privacy
Never collect credentials, authentication tokens, private messages, private app databases, or another person's data. Do not attempt sandbox bypasses or unauthorized runtime inspection.
