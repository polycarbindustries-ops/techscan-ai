# TechScan AI — Comprehensive Technical Intelligence Plan

## Mission
Produce the most complete evidence-backed technical understanding reasonably available for a user-owned or explicitly authorized Android app, game, or software project. The target is aspirational 99% evidence coverage, never a guaranteed reverse-engineering result. The app must calculate coverage from defined evidence fields and expose every unknown.

## Evidence contract
Every claim includes:
- Status: VERIFIED, PROBABLE, UNKNOWN, or NOT_APPLICABLE.
- Source: PackageManager, APK entry, parsed manifest, imported file, user observation, public documentation, or runtime measurement.
- Locator: package/file path/line/page/screen/time where available.
- Confidence and method.
- Collection timestamp and tool/version.
- Redaction status.

Never present heuristic output as fact. Never call decompiled or inferred pseudocode original source. Never imply that a permission proves runtime use or that an SDK filename proves active integration.

## Collection layers

### A. App identity and installation
Package/application ID, label, version, version code, install/update timestamps where available, installer source where available, APK/split APK paths and sizes, signing certificate fingerprints and schemes where accessible, min/target SDK, supported ABIs, native libraries, app category and launch entry point.

### B. Manifest and platform contract
Permissions and protection levels, activities, services, receivers, providers, exported state, intent filters, deep links, task/launch modes, foreground service declarations, queries, features, hardware requirements, backup policy, cleartext traffic configuration, network security config references, SDK targeting and compatibility flags. Do not expose private app data.

### C. Binary and package inventory
APK and split APK structure, DEX count and metadata, native ELF libraries, resources, assets, resource qualifiers, package sizes, compression ratios, file hashes, duplicate assets and unusual file types. Bound archive processing and reject path traversal.

### D. Engine, framework and SDK intelligence
Unity, Unreal, Godot, Cocos, LibGDX, Flutter, React Native, Capacitor, Cordova, WebView and native Android indicators. Detect ad, analytics, crash, payment, authentication, multiplayer, database, networking and media SDKs. Each fingerprint must show its evidence and remain PROBABLE until corroborated.

### E. Readable web and configuration assets
Inventory and read bounded HTML, CSS, JavaScript, JSON, XML, source maps and configuration files when present in an accessible package or user-selected project. Extract script/module references, route strings, UI labels, dependency names and configuration keys. Redact credential-like values. Do not claim minified or bundled files are original source.

### F. Authorized source-project analysis
User-selected ZIP, folder or individual source files. Support Kotlin, Java, JavaScript, TypeScript, C#, C/C++, Dart, GDScript, Python, Swift, HTML/CSS, SQL and build/config formats. Build file/language inventory, dependency manifests, module graph, imports, declarations, entry points, routes, assets, build variants, TODOs, source references and line-based static review. Add language-aware parsers/ASTs incrementally. Never execute imported code by default.

### G. UI, interaction and game behavior
User-provided screenshots and recordings plus manual observation forms. Identify screen names, visible text, controls, dialogs, navigation, states, transitions, orientation, layout dimensions and interaction sequences. For games: rules, turns, board geometry, token/entity states, win/loss conditions, matchmaking and reconnect behavior only as observed. Distinguish observation from inference.

### H. Runtime and performance
Only user-authorized observation and device-supported measurements: launch/load timing, frame-rate samples, memory/CPU where available, battery/network responsiveness, crashes, device/OS/resolution/density and accessibility behavior. Record device, method, time and measurement limitations.

### I. Public online research
Optional online mode searches official developer documentation, public repositories, SDK docs, package registries, release notes, public issue trackers and known CVE/advisory sources. Cache source title, publisher, URL, retrieval time and exact claim supported. Do not upload private app files or user evidence automatically. No credential harvesting, unauthorized service access, private endpoint probing or bypassing authentication/DRM.

### J. Privacy and security review
Permission rationale, exported components, cleartext traffic, WebView settings, insecure configuration indicators, dependency age/advisories, secret-like patterns (redacted), unsafe storage indicators and privacy SDK signals. Static indicators are review prompts, not confirmed vulnerabilities.

## Evidence completeness score
Calculate coverage by applicable domain, not a single unqualified percentage:
- Identity/platform 10%
- Manifest/components 10%
- Binary/assets 10%
- Framework/SDK 10%
- Readable code/config 15%
- Architecture/dependencies 10%
- UI/behavior/gameplay 15%
- Runtime/performance 10%
- Network/backend evidence 5%
- Privacy/security 5%

For each domain, calculate collected required fields / applicable required fields. Show evidence-backed coverage, source availability, and unknown count separately. A missing backend or private source component must never be silently treated as covered. Display “not assessable” when access is unavailable.

## ChatGPT Knowledge Package
Export a self-contained ZIP containing:
1. MASTER_PROMPT.md — analysis instructions and requested deliverables.
2. EXECUTIVE_SUMMARY.md — concise app identity and architecture summary.
3. EVIDENCE_REPORT.md — findings with VERIFIED/PROBABLE/UNKNOWN.
4. evidence.json — machine-readable schema and provenance.
5. inventory.csv — file/asset inventory.
6. permissions-and-components.csv — platform surface.
7. source-analysis/ — authorized readable source excerpts or file/line references, subject to user choice and secret redaction.
8. screenshots/ and observations/ — user-provided evidence and captions.
9. dependency-report.md — SDK/library evidence and research citations.
10. unknowns-and-questions.md — missing data and prioritized collection tasks.
11. manifest-and-hashes.txt — package metadata and hashes where available.

Prompt must ask ChatGPT to map architecture, explain workflows, identify uncertainties, propose an original improved design, generate new implementation plans/code, and provide test cases. It must explicitly prohibit claiming access to unavailable source or backend logic.

## Privacy, safety and consent
- Scan only user-owned or explicitly authorized apps/projects.
- No Android sandbox escape, credential theft, DRM/authentication bypass, unauthorized server access, or extraction of other users' data.
- No automatic cloud upload. Online research is opt-in and public-source-only by default.
- Redact secrets, tokens, personal data and private endpoints.
- User can preview and remove evidence before export.
- Archive limits, zip-slip protection, file count/size limits and safe text decoding are mandatory.

## Delivery sequence
1. Resolve and test the existing authorized source-import PR.
2. Integrate APK readable asset inspection and richer package metadata.
3. Implement a stable versioned evidence JSON schema.
4. Build coverage calculator and unknowns register.
5. Add safe evidence ZIP exporter and ChatGPT master prompt.
6. Add screenshot/recording references and gameplay observation templates.
7. Add optional public online research with citations and no auto-upload.
8. Add runtime measurement adapters and deeper parser support.
9. Run automated fixtures, CI and device acceptance tests.

## Success criteria
A successful report is traceable, honest, useful to another analyst without the original chat, and clearly states what was not observable. The 99% goal is a planning target, not a promise of complete reconstruction.


## Implemented resources.arsc decoder (bounded, partial)
The Android analyzer reads `resources.arsc` from base and split APKs without executing app code. It records table size/hash, package names, global string-pool samples, resource type/key labels, resource IDs, and supported literal typed values. It supports bounded table/package/string-pool/type-chunk parsing, including dense, sparse and 16-bit entry-offset arrays. It is not a complete Android resource resolver: references are preserved as IDs; style/theme inheritance, overlays, runtime configuration selection, dynamic feature delivery and unsupported complex resource semantics remain unknown. Output is labelled as partial static evidence and must not be represented as a complete UI reconstruction.


## Evidence ZIP bundle (implemented in app)
- Export a local ZIP containing FINAL_CHATGPT_REPORT.txt, evidence.json, evidence.csv, chatgpt_master_prompt.txt and manifest.json.
- A screenshot is included only after the user explicitly imports a reviewed PNG, JPEG or WebP image; import is bounded to 12 MB.
- manifest.json records each included file's byte size and SHA-256, screenshot provenance, timestamp, MIME type and limitations. The manifest is excluded from its own hash list.
- ZIP generation is on-device using Java ZIP APIs; no upload or paid service is involved.
- The bundle does not interpret screenshot contents. Users must review screenshots for private information before sharing.


## Evidence ZIP integrity tests
- JVM unit tests verify required archive entries, exact payload bytes, screenshot opt-in behavior, screenshot filename normalization, and every manifest-listed file's byte count and SHA-256.
- The Android CI workflow runs `testDebugUnitTest` before `assembleDebug`; a green APK build alone is no longer the only automated gate for these bundle invariants.


## Source analyzer hardening and regression tests
- Source inventory tests cover extension recognition, ignored/generated directories, unsupported files, and declaration/language counts.
- Static finding tests verify source-line locators and the PROBABLE confidence label; heuristic matches are not confirmed vulnerabilities.
- Source appendix regression tests ensure generic `secret` and password-like assignments are redacted before export.
- Finding storage is bounded to the first 300 findings while retaining the total count and reporting the omitted number, avoiding unbounded finding-object growth on repetitive inputs.
- Tests do not execute imported source code or establish runtime behavior.
