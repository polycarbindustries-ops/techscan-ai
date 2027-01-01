# In-Game Capture and Gameplay Video Evidence — Implementation Contract

## Objective
Collect user-consented visual/gameplay evidence without opening a share target or handing the capture to WhatsApp or another app.

## Capture UX
- User taps **Capture game screen** in TechScan AI.
- Android MediaProjection consent is requested by the OS.
- On approval, show a persistent foreground notification and an 8-second handoff countdown so the user can switch to the target game.
- Capture one frame only; do not record continuously in the screenshot flow.
- Save the PNG to TechScan AI's app-private files directory (not a share sheet, not a messaging app, and not a public gallery by default).
- Return to TechScan AI; show capture status, timestamp, dimensions, byte count and SHA-256.
- Provide explicit **Attach to current scan** and **Delete capture** actions. Never silently attach or upload.
- If target app blocks capture (for example secure-window protection), report that limitation; never bypass it.

## Gameplay video evidence
- Add a separate user-initiated video picker for MP4/WebM/MOV where supported.
- Treat imported video as user-provided evidence. Record filename, MIME, bytes, SHA-256, import timestamp and duration/dimensions when safely available.
- Bound each video to 100 MiB and total video evidence to 200 MiB; reject truncated, unsupported or over-budget inputs.
- Do not auto-play, execute, upload or share the video.
- Preserve the original video bytes in the evidence bundle only when the user explicitly chooses Attach.
- For first release, extract metadata only. Frame sampling/OCR/visual interpretation must be a separate opt-in local processing step, with frame count and sampling interval disclosed. Do not claim semantic understanding until implemented and tested.

## Dossier evidence model
Each capture/video record must include stable evidence ID, source type, source filename, MIME, byte count, SHA-256, capture/import timestamp, dimensions/duration if available, attachment status and limitations.
Every gameplay inference must cite exact video timecode or screenshot evidence ID. User-provided observations remain USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED until independently corroborated.
Do not infer unseen game rules, random probabilities, server behavior or source code.

## Acceptance tests
1. Screenshot consent denied: no file created; status explains cancellation.
2. Consent granted: one PNG saved privately after handoff; no ACTION_SEND/share chooser launched.
3. Returning to TechScan AI displays the capture and allows explicit attach/delete.
4. Secure target capture failure is reported without bypass.
5. Screenshot appears in dossier with SHA-256 and provenance only after explicit attach.
6. Video picker accepts supported video MIME types and rejects image/unknown MIME types.
7. Size limits and SHA-256 are tested, duplicate files are deduplicated, malformed metadata is handled.
8. Video metadata is labeled as metadata-only; no claims of gameplay comprehension.
9. Existing APK scan, report validation and one-file dossier tests remain green.

## 99% understanding target
No single analyzer score can certify 99% understanding. Track coverage by independent domains: screens/navigation, rules/state transitions, controls, board/world topology, entity behavior, scoring, progression/economy, offline/online boundaries, persistence, failure recovery, accessibility, assets/licensing, and runtime observations. Each domain requires evidence coverage, contradiction review and confidence. Publish a percentage only as a transparent weighted evidence-coverage estimate, never as factual certainty.
