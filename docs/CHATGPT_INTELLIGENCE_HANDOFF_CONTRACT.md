# TechScan AI — ChatGPT Intelligence Handoff Contract

Version: 1.0  
Status: Design baseline for implementation

## 1. Product outcome

TechScan AI must produce a self-contained, portable evidence package that lets a separate ChatGPT conversation understand the inspected app, game, or software project without relying on this chat's history.

The package is an evidence handoff, not a claim that arbitrary closed-source software can be perfectly reconstructed. A report can be complete about what was observed while still documenting that important internals were inaccessible.

## 2. Two independent quality measures

Never collapse these into one percentage:

1. **Package integrity** — whether every required handoff file exists, parses, has a supported schema version, and has matching hashes. This can reach 100%.
2. **Evidence coverage** — how much of the applicable technical surface was actually observed. Calculate by domain and expose the denominator, unavailable sources, unknowns, and exclusions. Do not award coverage for inaccessible server logic, private app data, or unobserved runtime behavior.

Also report:
- Evidence-backed coverage
- Source availability (APK only, user source project, screenshots, runtime observations, public references)
- Verified / Probable / Unknown / Not applicable counts
- Collection failures and skipped items
- Redaction count and redaction policy
- Confidence and provenance for every material claim

## 3. Required ZIP layout

```
TechScanAI_<package-or-project>_<timestamp>/
  START_HERE.md
  MASTER_PROMPT.md
  PACKAGE_MANIFEST.json
  EXECUTIVE_SUMMARY.md
  EVIDENCE_REPORT.md
  evidence/
    evidence.json
    evidence.jsonl
    unknowns.json
    collection-log.json
  app/
    app-identity.json
    android-manifest-summary.json
    permissions.csv
    components.csv
    apk-inventory.csv
    native-libraries.csv
    signing-and-build-metadata.json
  architecture/
    framework-fingerprints.json
    dependency-inventory.json
    module-map.json
    entry-points.json
    routes-and-screens.json
    call-graph.json
  source/
    source-inventory.csv
    source-analysis.json
    source-findings.json
    source-tree.txt
    excerpts/                 # optional, user-approved, redacted
  behavior/
    screen-catalog.json
    interaction-flows.json
    observations.md
    screenshots/              # optional, user-selected
  runtime/
    measurements.json
    crashes-and-errors.json
  research/
    sources.json
    research-notes.md
  security/
    review-findings.json
    redaction-summary.json
  integrity/
    SHA256SUMS.txt
    validation-report.json
```

Files that do not apply must be marked NOT_APPLICABLE in the manifest rather than silently omitted. Large raw files and full source trees are optional and require user choice; the default package should prioritize compact, high-value summaries and line-referenced evidence.

## 4. Evidence record contract

Each evidence record must include:

- `id`: stable identifier within this package
- `claim`: concise factual statement
- `status`: VERIFIED, PROBABLE, UNKNOWN, NOT_APPLICABLE
- `domain`: identity, manifest, binary, framework, source, architecture, behavior, runtime, network, privacy, security, research
- `source_type`: PackageManager, APK_ENTRY, MANIFEST, SOURCE_FILE, USER_OBSERVATION, DEVICE_MEASUREMENT, PUBLIC_WEB, TOOL_DERIVED
- `source_locator`: package, path, line range, screen ID, timestamp, or URL
- `method`: exact collection or inference method
- `confidence`: 0..1, only when meaningful; do not invent numeric confidence
- `collected_at`: ISO-8601 timestamp
- `tool_version`: collector/schema version
- `limitations`: what this evidence does not establish
- `redacted`: boolean and redaction reason if true

A heuristic SDK filename is PROBABLE. A directly read package entry name is VERIFIED as a filename only, not proof that the SDK is active. A requested permission is VERIFIED as declared, not proof of runtime use.

## 5. Source-code intelligence pipeline

Use a staged, read-only pipeline:

1. **Discover** — enumerate user-selected source files and readable package assets with strict archive/file/byte limits.
2. **Classify** — detect language, generated/minified status, encoding, likely role, and framework.
3. **Parse** — use language-aware parsers where available; record parser/version/errors. Regex-only findings must be labeled heuristic.
4. **Index** — build file tree, symbols, imports, declarations, package/module references, routes, UI labels, resources, and configuration references.
5. **Relate** — build an evidence-backed module/dependency graph. Add call edges only when parser evidence supports them. Never fabricate a complete call graph.
6. **Review** — identify security and quality review points with exact file/line references and false-positive cautions.
7. **Reconstruct** — propose architecture and pseudocode from observed evidence. Mark every inferred element PROBABLE or UNKNOWN and link it to supporting evidence.
8. **Validate** — compare predictions against observed screens, tests, runtime measurements, and source references where authorized.

For APK-only inputs, distinguish:
- Original source: usually unavailable.
- Decompiled representation: generated approximation, not original formatting/comments/build intent.
- Native binaries: metadata or disassembly/decompilation may be incomplete and architecture-specific.
- Obfuscated code: symbol names and control flow may be degraded.
- Inferred behavior: a hypothesis until corroborated.

Do not execute imported code automatically. Do not bypass platform sandboxing, authentication, DRM, or access controls. Do not access private app data or unauthorized services.

## 6. Code prediction rules

Prediction is a separate artifact, never mixed into observed source:

- `predictions.json` records each proposed component, behavior, or pseudocode item.
- Every prediction links to evidence IDs and states assumptions.
- Include alternative explanations where evidence is ambiguous.
- Confidence is calibrated from corroboration, not from model fluency.
- No prediction is labeled VERIFIED unless independently observed or tested.
- Generated implementation suggestions must be original designs, not presented as recovered proprietary source.

## 7. ChatGPT handoff prompt behavior

MASTER_PROMPT.md must instruct ChatGPT to:

1. Read START_HERE.md and PACKAGE_MANIFEST.json first.
2. Validate package version and integrity report.
3. Read the executive summary and evidence report.
4. Build a system map: app layers, modules, data flow, screens, dependencies, external services and runtime boundaries.
5. Separate verified facts, probable inferences, unknowns and not-applicable areas.
6. Identify contradictions and missing evidence before proposing implementation.
7. Explain what can and cannot be reconstructed from this package.
8. Produce an implementation-ready technical specification for an original improved product.
9. Provide module-by-module build plan, data models, APIs, UI flows, security requirements and test matrix.
10. Cite evidence IDs and source locators for every important conclusion.
11. Ask only for missing evidence that materially blocks the next engineering decision.
12. Never invent unseen source code, backend behavior, credentials, API contracts, or test results.

The prompt must include a clear instruction that ChatGPT should not claim full understanding merely because the archive is valid.

## 8. Online research mode

Online research is opt-in and public-source-only. Prefer official documentation, public source repositories, package registries, release notes, public issue trackers and security advisories. Save title, publisher, URL, retrieval timestamp, relevant claim and source reliability notes.

Do not upload private source, APKs, screenshots, personal data, tokens or local evidence to a remote service automatically. No private endpoint probing, credential harvesting, authentication bypass, or access-control evasion.

## 9. Validation gates

A package may be marked READY_FOR_CHATGPT only when:

- Manifest and schema versions are present.
- All required files are present or explicitly NOT_APPLICABLE.
- JSON files parse successfully.
- CSV files have stable headers and escaped fields.
- Every evidence ID is unique and referenced IDs resolve.
- Every claim has status, method and source locator or a stated reason it lacks one.
- Secret-like values are redacted from reports and excerpts.
- SHA-256 hashes match.
- The master prompt and START_HERE instructions are included.
- Unknowns and collection failures are visible.
- No claim says 100% app reconstruction unless a defined and independently verified scope genuinely supports it.

## 10. Implementation order

1. Versioned evidence schema and manifest.
2. Safe readable APK asset extraction and content analysis.
3. Source inventory, parser adapters and symbol/module index.
4. Architecture and dependency graph with provenance.
5. Coverage calculator and unknowns register.
6. ChatGPT handoff ZIP exporter and integrity validator.
7. Screenshots, interaction-flow and runtime evidence.
8. Optional public online research with citations.
9. Fixture-based tests, CI checks and device acceptance.


## 12. Single-file handoff fallback

The ZIP must also contain `CHATGPT_FULL_CONTEXT.md`, a consolidated, ordered, plain-Markdown report that includes the target identity, executive summary, architecture map, high-value evidence, findings, coverage by domain, limitations and prioritized unknowns. Each statement must retain its evidence IDs. It must not silently truncate content.

If the consolidated report exceeds a practical size limit, create numbered parts (`CHATGPT_FULL_CONTEXT_01.md`, etc.) and include a table of contents and exact reading order in START_HERE.md. Keep machine-readable JSON and CSV files alongside it.

The user-facing workflow should be:
1. Export the ZIP.
2. Open a new ChatGPT conversation and attach the ZIP where supported.
3. Paste or attach MASTER_PROMPT.md and CHATGPT_FULL_CONTEXT.md (or the numbered parts) if ZIP inspection is unavailable or incomplete.
4. Ask ChatGPT to confirm which files it read and list any unreadable or missing files before analysis.

A valid ZIP is not proof that ChatGPT has ingested every file. The handoff must require an explicit ingestion check before ChatGPT claims comprehensive understanding.

## 14. One-pass autonomous implementation requirement

The primary FINAL CHATGPT REPORT and exported master prompt must optimize for a fresh ChatGPT session to proceed directly from evidence to implementation without routine clarification loops.

ChatGPT must:
- Read the full report and every supplied evidence attachment; explicitly identify unreadable or missing files.
- Extract a structured feature/evidence matrix for games: genre, camera/view, world/board, players, controls, rules, turn/state model, entities, screens, progression, scoring, win/loss, animations/audio, multiplayer/network indicators, monetization indicators, engine, platform and assets.
- Separate VERIFIED, PROBABLE, UNKNOWN and ASSUMED. Assumptions are permitted for non-blocking gaps, but must be listed with rationale and confidence and must never be relabeled as observed facts.
- Resolve non-blocking unknowns autonomously with coherent, genre-appropriate defaults. Ask only when a missing fact blocks safe or technically meaningful progress.
- Produce an original, playable implementation with working source/project files, core loop, input, state, rules, UI, feedback, win/restart and responsive behavior as appropriate; not merely a design proposal.
- Use original or properly licensed assets. Do not copy proprietary source, protected art/audio or branding, and do not claim exact fidelity where the evidence cannot support it.
- Run available builds/tests, fix failures, and report only verified outcomes. Include run instructions, acceptance checks, implemented-vs-assumed features and limitations.

For non-game targets, apply the same principle to the core user workflow: choose safe defaults for non-blocking gaps and implement an end-to-end original working product.

The report validator should require the one-pass directive section. This is a workflow instruction, not a guarantee that any ChatGPT session, file-ingestion interface or execution environment can build a complete game without constraints.

## 11. Success definition

The package succeeds when a fresh ChatGPT session can identify the target, explain the evidence-backed architecture, distinguish facts from hypotheses, enumerate unknowns, and produce a defensible original implementation plan without needing the previous conversation. This is the operational definition of a high-quality handoff; it is not a promise of perfect reverse engineering.


## 13. Minimal product and one-report UX (supersedes multi-module UI proposals)

Keep the Android product deliberately small. Do not build a large dashboard, many studios, separate user workflows, or a complex multi-agent architecture for this MVP.

The primary user journey is exactly:
1. Show installed eligible apps in a searchable list.
2. User selects one app.
3. User taps **Analyze**.
4. Collect the maximum safe, authorized evidence available on-device and optionally use public online references only when the user has enabled online research.
5. Run bounded analysis and clearly show progress/errors.
6. Generate one **FINAL CHATGPT REPORT** as the primary deliverable.
7. Let the user share/save that report, and optionally export the supporting evidence bundle.

The report is the product. JSON/CSV, source excerpts, screenshots, inventories and logs are supporting material, not separate user-facing destinations. Internally keep machine-readable evidence and provenance so the single report can be audited.

### Minimal screens
- Home: searchable installed-app list.
- Selected target: one Analyze action.
- Analysis: concise progress and collection warnings.
- Result: Final ChatGPT Report with Share/Save. A secondary "Supporting evidence" export is optional.

Avoid a settings maze. Use sensible safe defaults, and expose only essential choices such as enabling public online research and including user-selected source files.

### Final report contract
The primary Markdown report must be self-contained as far as collected evidence allows and include:
- Target identity and collection timestamp.
- Executive understanding of the product and its apparent purpose.
- Evidence-backed technical architecture and module map.
- Framework, SDK, dependency and platform findings.
- Source-code analysis or decompiled-code findings, explicitly distinguishing originals from approximations.
- Screens, UI, interactions and observed behavior.
- Data flow, network/service indicators only where lawfully observed.
- Security/privacy review findings with source locations.
- Verified / Probable / Unknown labels and evidence references.
- Coverage by domain, missing evidence, collection failures and limitations.
- Predictions and reconstruction hypotheses in a separate clearly labeled section.
- A ChatGPT instruction block asking it to read the entire report, confirm scope/sections read, explain the system, identify gaps and then produce an implementation-ready plan.

Do not claim that a selected app has been fully understood if its private source, backend, runtime behavior or other evidence was unavailable. The report should be as complete as evidence allows, not padded with speculative content.

### Implementation discipline
Prefer existing Android APIs and small Kotlin files. Add a library or service only when it materially improves evidence quality and can be maintained within the zero-cost constraint. Avoid a backend, login, cloud database, paid API, mandatory online account or automatic evidence upload. Keep analysis bounded so it remains usable on a phone. Do not sacrifice accuracy or safe handling merely to reduce line count.


## 15. Complete code and reverse-engineering evidence handoff

The single FINAL CHATGPT REPORT must include every safely collectable, authorized technical input that materially helps an original implementation:

- When the user imports an authorized source project, include a per-file path/line/byte/SHA-256 inventory and the complete accepted supported text-file contents in a clearly labeled appendix. Apply heuristic secret redaction to likely API keys, passwords, bearer tokens and private-key blocks. State that redaction is imperfect and the appendix contains only files accepted within import limits.
- For APK-only targets, inventory DEX and native binaries with base/split provenance and hashes. Extract bounded DEX string-table constants and printable native-library strings as clues, retaining the APK entry path and clue category. These strings are not decompiled source and do not prove runtime use.
- Include readable packaged code/config/assets, resource filenames, manifest/package metadata, permissions, components, signing fingerprint, framework/SDK/dependency clues, source imports, user observations, and collection failures where available.
- Never claim original source recovery from an APK. DEX method/control-flow reconstruction, native disassembly, runtime instrumentation, server-side code and private app data are separate capabilities and remain UNKNOWN unless an authorized method actually collects them.
- Add a complete game reconstruction matrix covering product/genre, camera/view, world/board, players, controls, rules/state machine, entities, screens/navigation, scoring/progression/economy, win/loss/restart/save, animation/audio/physics, AI, multiplayer/networking, monetization, assets, engine/dependencies, platform/build, persistence, APIs/server boundaries and security/privacy.
- The handoff prompt must instruct ChatGPT to read the entire report and code appendix, confirm which files were ingested, build an evidence matrix, label assumptions, autonomously resolve non-blocking gaps, and deliver original working project files with tests and run instructions.
- The validator must require the DEX/native code-clue section, source-appendix status and game reconstruction blueprint. Structural validation does not prove evidence completeness or factual accuracy.

Safety and authorization constraints remain: read-only collection; no imported-code execution; no access-control, DRM or authentication bypass; no private data extraction; no unauthorized endpoint probing; and no automatic upload of private files.

- Include the complete decoded text contents of every accepted readable base/split APK entry (HTML, JavaScript, CSS, XML, JSON, configuration and other supported text) in a redacted appendix and supporting JSON. Preserve APK role/path, byte count, line count and SHA-256 of the original observed bytes. Apply heuristic secret redaction to displayed content; explicitly warn that redaction may miss secrets and that this appendix is not DEX decompilation.


## 16. Bounded DEX structural and opcode evidence

The FINAL CHATGPT REPORT and supporting JSON now include a read-only DEX structural listing where accepted DEX files are within configured limits:

- DEX class descriptors, superclass and interfaces.
- Bounded field names/types and access flags.
- Method names, parameter/return descriptors and access flags.
- Bounded Smali-like opcode names, code-unit offsets, referenced symbols and numeric literals.
- Base/split APK provenance and parse/skip/truncation counts.

This is reconstructed bytecode evidence, not original Java/Kotlin source. It does not restore comments, source variable names, full high-level control flow, runtime behavior, or a guaranteed complete call graph. Obfuscated/dynamic/native behavior can remain unknown. Limits are explicit in the report. Sensitive-looking string references are heuristically redacted; review exports before sharing.

No imported APK code is executed. The parser only reads bounded DEX data.


## 17. Bounded Android compiled binary XML evidence

The FINAL CHATGPT REPORT and supporting JSON include a bounded, read-only decoder for selected compiled Android XML entries in base and split APKs:

- Root Android binary XML container and string-pool decoding.
- Element start/end structure, element names, attribute names and values, typed strings/booleans/integers/floats, and unresolved reference IDs.
- Target entries: AndroidManifest.xml and XML files under res/layout, res/menu, res/navigation and res/xml (including qualified resource-directory variants).
- Each file retains APK role, entry path, byte count, SHA-256, element/attribute counts and decode status.
- Sensitive-looking attribute values and bearer/query-string tokens are heuristically redacted.

Configured bounds are explicit in the analyzer and report. This is a partial compiled-XML structural decode, not original XML source recovery. It does not decode resources.arsc, resolve all resource IDs, reconstruct style/theme inheritance, or reveal runtime/dynamic UI. Plain-text XML remains in the readable APK text appendix. Failed/unsupported entries are reported rather than silently treated as decoded. No app code is executed.

## Missing-logic reconstruction and genre knowledge contract

The dossier is an evidence package, not a claim that an APK contains the complete original source. ChatGPT must use its general game-development knowledge to fill engineering gaps while preserving a strict boundary between recovered facts and new design decisions.

### Required evidence classes
- `APK_OBSERVED`: directly present in inspected manifest, DEX/ELF metadata, resources, strings, assets, config structure or other APK evidence.
- `USER_OBSERVED`: gameplay or screen behaviour supplied by the user or captured through an explicitly authorized observation workflow.
- `PUBLIC_RULE_BASELINE`: established public rules for a genre or game family; variants must be acknowledged.
- `INFERRED_TARGET_BEHAVIOR`: a hypothesis supported by one or more target-specific clues.
- `RECONSTRUCTION_CHOICE`: a proposed clean-room implementation choice where target behaviour is unknown.
- `UNAVAILABLE`: evidence could not be inspected, was absent, or was outside the scanner's safe scope. State which.

### Required subsystem fitment record
For every important missing subsystem, provide:
1. subsystem and its purpose;
2. evidence references and source paths;
3. candidate behaviour or state machine;
4. where it fits (client UI, local game engine, match coordinator, persistence, backend contract, analytics, etc.);
5. alternative explanations and variant points;
6. confidence (high/medium/low) with a short reason;
7. what authorized observation or additional input would verify it;
8. implementation proposal and deterministic test cases.

### Ludo baseline checklist (only when the target is actually identified as Ludo)
Consider board topology, player count, token homes, starting/entry conditions, dice outcomes, turn order, extra-turn rules, legal movement, safe squares, captures, home lanes, exact-finish rules, win condition, draw/timeout handling, reconnect/resume, bot policy, matchmaking, ranking, rewards and monetization. These are a checklist of possible systems, not assertions that every Ludo title implements them. Record target-specific variants separately. Never infer exact economy values, matchmaking thresholds, server authority or bot difficulty from genre knowledge alone.

### Other game families
Select a baseline only after genre evidence supports it. Depending on the target, consider platformer physics and collision, racing vehicle handling and checkpoints, shooter combat and cooldown systems, strategy resource/turn systems, puzzle validation and progression, sports rules and match flow, RPG stats/inventory/quests, or simulation economy and schedules. Do not force a genre template onto ambiguous evidence.

### Completion and validation
Produce a matrix with each subsystem marked `EXTRACTED`, `OBSERVED`, `INFERRED`, `PROPOSED`, `UNAVAILABLE` or `NOT_APPLICABLE`. A proposed implementation can be functionally complete without matching the unknown original implementation. Report test coverage separately from evidence coverage. Treat a 99% quality objective as a goal to validate through tests and gameplay acceptance—not as a percentage of original internals recovered.
