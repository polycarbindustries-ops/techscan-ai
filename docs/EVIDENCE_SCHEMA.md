# TechScan AI Evidence Schema

Every observation must carry an evidence level:
- **VERIFIED** — directly read from PackageManager, APK metadata, or a supplied file entry/text.
- **PROBABLE** — heuristic inference such as an engine/SDK filename fingerprint or source-code pattern match.
- **UNKNOWN** — not established by available evidence.

## App identity
- Display name, package name, version, installed APK path (local-only).
- Package visibility and Android version can limit discovery.

## Package and APK evidence
- Requested permissions from package metadata.
- APK ZIP entry names and entry sizes where readable.
- DEX and native-library presence is structural evidence only, not source recovery.
- Engine/SDK fingerprints must include the matching filename and remain PROBABLE.

## Source project evidence
- Source is imported only when explicitly selected by the user.
- Supported text extensions are inventoried; generated/dependency folders are excluded.
- Structural counts (lines, import-like lines, declaration-like lines) are indicators, not a complete parser.
- Pattern-based security observations include the source path and line number and remain PROBABLE until manually validated.
- Secret-like values must never be copied into a report; report only that a credential-like assignment was detected.
- Source imports are read-only and bounded by archive, entry, file-count and expanded-data limits.
- Imported source code is never executed.

## User-collected evidence
- Screen name, screenshot/recording reference, timestamp, visible controls.
- Gameplay rules and behavior are user observations, not automatically verified facts.
- Personal notes must remain separate from technical findings.

## Privacy
Never collect credentials, authentication tokens, private messages, private app databases, or another person's data. Do not attempt sandbox bypasses or unauthorized runtime inspection.
