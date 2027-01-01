# Screenshot and Screen-to-Screen Evidence

TechScan AI can collect user-selected PNG, JPEG and WebP screenshots locally and attach them to the evidence bundle.

## Import limits

- Up to 50 screenshots are retained in the multi-image batch.
- Each selected image is limited to 12 MiB.
- The retained multi-image batch is limited to 30 MiB.
- Duplicate image bytes are deduplicated by SHA-256.
- Unsupported, empty, unreadable, oversized or over-budget files are skipped.
- Images are not uploaded by this feature.

## Structured observation format

Enter one observation per line:

`screen | action | expected result | observed result | screenshot/file reference | destination screen (optional)`

Example:

`Home | Tap Play | Game opens | Game screen appeared | home.png | Game`

The sixth field is optional. A destination is only recorded when explicitly supplied. If it is absent, the destination remains UNKNOWN.

## Evidence interpretation

- Screen names, actions, outcomes and destination names are user-reported observations, not independently verified runtime facts.
- A screenshot reference is matched to an imported file by filename only.
- SHA-256 identifies imported bytes; it does not authenticate who created the image or prove what it depicts.
- This feature does not perform OCR, image understanding, automated navigation, app interaction or private server inspection.
- Review screenshots for personal or confidential information before exporting or sharing them.

## Final report

The final report and structured JSON include a screen inventory, observation transitions, screenshot provenance, filename matches, explicit unknown destinations and processing limits. The evidence ZIP contains imported image bytes and a manifest with byte counts and SHA-256 hashes.
