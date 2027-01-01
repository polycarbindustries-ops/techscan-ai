# External Analysis Toolchain Assessment

## Purpose

This document maps the suggested Android reverse-engineering and security tools to TechScan AI's current lightweight, read-only capabilities. It is an implementation boundary and roadmap, not a claim that the external tools are bundled or executed by TechScan AI.

Use only apps, APKs, source projects and runtime environments that the operator owns or is explicitly authorized to assess.

## Current in-app coverage

| External tool | What it normally contributes | Existing TechScan AI capability | Current gap |
|---|---|---|---|
| JADX | Java-like reconstruction from DEX | `ApkDexDisassembler` uses dexlib2 to list DEX classes, fields, methods, descriptors and bounded Smali-like instructions | No Java/Kotlin source reconstruction, decompiler UI, or exact original source/comments/variable names |
| Apktool | Decode resources, binary XML and Smali | `AndroidBinaryXmlAnalyzer`, `AndroidResourceTableAnalyzer`, and `ApkDexDisassembler` provide bounded read-only subsets | Not a complete Apktool-compatible resource decoder or full Smali project export |
| MobSF | Broad static security analysis and report | Package metadata, permission-risk mapping, sensitive-data review, dependency/source clues, binary inventory and evidence ledger | No MobSF engine, vulnerability database, complete API-key scanner, or MobSF-equivalent security verdict |
| Ghidra / IDA Pro | Native binary disassembly and deeper IL2CPP analysis | Native library inventory, byte identity and bounded IL2CPP metadata-header plausibility checks | No native disassembly, decompilation, symbol recovery or IL2CPP metadata-table reconstruction |
| Frida / Objection | Runtime instrumentation and observation | User-entered manual observations and consent-based single-frame screen capture | No runtime hooks, process instrumentation, network interception or live API tracing |

## Lightweight implementation decisions

### Keep in the Android app

1. Keep the existing dexlib2-based DEX inspection. It is materially lighter than embedding a full JADX decompiler and already provides class/method structure plus bounded opcode evidence.
2. Keep the existing binary XML and resource-table parsers. Extend only when a concrete missing resource type is demonstrated by a fixture and a bounded test.
3. Keep native and IL2CPP work at inventory, hash and metadata-header evidence level in the mobile prototype.
4. Preserve explicit limits, source paths, APK/split identity, hashes, skipped counts and truncation flags in every new analyzer.

### Optional external-tool handoff (future)

For authorized deep inspection, a desktop operator may run JADX, Apktool, MobSF or Ghidra separately and export reports. A future TechScan import feature may accept report-only text/JSON/CSV files and add them to the evidence ledger as **EXTERNAL_TOOL_REPORT** records.

Import requirements:
- Never execute imported scripts, APKs, plugins, macros or tool output.
- Keep original report bytes and SHA-256; record filename, size, import time and declared tool/version.
- Treat imported findings as externally reported claims, not independently verified facts.
- Preserve source file/DEX path, class/method, line or rule identifiers when supplied.
- Redact likely credentials and private personal data before including excerpts in a ChatGPT dossier.
- Bound file count, per-file bytes, total bytes, nesting depth and parsing time.
- Reject malformed/oversized archives and unknown executable formats.
- Keep VERIFIED, PROBABLE, UNKNOWN and CONFLICTING statuses distinct; never promote a MobSF/JADX heuristic to VERIFIED without corroboration.

### Runtime-analysis boundary

Frida and Objection are intentionally not part of the lightweight Android prototype. Runtime instrumentation can alter app behaviour and may expose private user data, session tokens or communications. If runtime testing is later approved for an owned test app, it must be a separate opt-in test harness with synthetic accounts/data, clear consent, a visible stop control, local-only capture by default and no credential harvesting or bypass of access controls.

## Recommended order

1. **Now:** retain and test the current dexlib2, binary XML, resource table and permission-risk analyzers; improve evidence labels and gap reporting.
2. **Next lightweight increment:** add bounded, read-only import of externally generated JADX/Apktool/MobSF/Ghidra *reports only*, without bundling the heavyweight tools.
3. **Later / desktop only:** evaluate optional JADX, Apktool and MobSF workflows outside the Android APK, with explicit user initiation and report provenance.
4. **Defer:** Ghidra/IDA integration and all Frida/Objection runtime instrumentation until a separately scoped, authorized test environment exists.

## Non-goals

- Recovering proprietary source code or private server logic from an APK.
- Claiming decompiled output is the original Java/Kotlin source.
- Claiming complete vulnerability detection or a 100% security assessment.
- Automatically opening discovered URLs, contacting app backends, or executing imported code.
- Bypassing authentication, licensing, DRM, anti-cheat, certificate pinning or other access controls.
- Treating packaged assets as reusable without independent licence verification.

## Validation checklist for future report import

- [ ] Valid text/JSON/CSV fixture imports within configured limits.
- [ ] Oversized, malformed and nested-archive inputs fail closed.
- [ ] Original report hash and import provenance are retained.
- [ ] Sensitive-value redaction is covered by tests.
- [ ] External findings remain labelled as externally reported / PROBABLE unless corroborated.
- [ ] Evidence dossier includes tool name/version and source locator.
- [ ] No imported code or script is executed.
- [ ] Unit tests, Debug APK build and uploaded artifact pass on the exact PR head.
