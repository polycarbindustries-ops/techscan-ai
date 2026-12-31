# Security and Privacy Design

- Offline-first: scan and report generation run on device.
- No login, backend, cloud database, or telemetry is included in the MVP.
- App selection is limited to package metadata and readable APK package contents.
- Never access another app's private data directory or bypass Android protections.
- Do not collect passwords, tokens, private communications, or personal data belonging to others.
- Treat engine/SDK fingerprints as probabilistic and preserve the evidence filename.
- Exports are user-initiated through Android's document picker; the user chooses the destination.
- Imported archives in future versions must enforce entry-count, expanded-size, path-traversal and compression-ratio limits.
