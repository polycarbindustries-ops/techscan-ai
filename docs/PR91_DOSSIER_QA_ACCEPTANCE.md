# PR #91 — Final dossier validation and QA gate

## Objective
Make the single-file ChatGPT dossier easier to audit and safer to use as a clean-room reconstruction handoff.

## Implementation work
- Validate required sections, schema versions, provenance, evidence references and size limits.
- Add explicit subsystem coverage matrix and separate analyzer execution from evidence completeness.
- Detect contradictory claims and missing provenance without deleting source records.
- Produce a clear READY / READY_WITH_GAPS / BLOCKED result with actionable reasons.
- Add end-to-end fixture tests across game genres and malformed/incomplete evidence.

## Acceptance
- No unsupported completeness or source-recovery percentages.
- Missing information remains visible; report never claims original-source recovery from APK-only data.
- All unit tests and Android Debug APK CI pass on the exact PR head.
- APK artifact is downloadable from the verified Actions run.

## Status
Workstream opened; implementation and CI are pending.