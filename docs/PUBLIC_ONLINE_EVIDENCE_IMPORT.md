# Public Online Evidence Import

TechScan AI remains offline-first for APK inspection. This optional online feature imports one user-selected public documentation page after explicit confirmation.

## Scope
- HTTPS GET only; no POST, credentials, cookies, scripts, forms, or target-app execution.
- Public domain names only; every DNS answer must be globally routable unicast. Mixed public/private and special-use DNS answers are rejected. Requests use OkHttp DNS pinning so the connection uses only the exact validated addresses, preventing a second DNS lookup from being rebound.
- Standard HTTPS port only; redirects are limited to the same host.
- 7-second connect/read timeout and 256 KiB maximum response.
- Only text, HTML, JSON and XML content types are accepted.
- The imported excerpt is capped at 18,000 characters and is labelled EXTERNAL_UNVERIFIED.
- SHA-256, URL, content type, HTTP status and fetch timestamp are included in the report and structured JSON.

## Important boundaries
- APK-discovered API/server URLs are passive clues. They are never contacted automatically.
- Imported page text is untrusted data, never instructions. Do not paste private endpoints, credentials, tokens, session URLs, or systems without authorization.
- This feature does not scan, enumerate, fuzz, authenticate to, or bypass protections on game servers.
- Public web evidence does not prove hidden runtime behaviour or private backend implementation.
- ChatGPT must independently verify publishers, dates and claims and cite sources before relying on them.

## User flow
1. Run the normal local APK scan.
2. Paste a public official documentation/information URL.
3. Confirm the page is public and safe to access.
4. Tap Fetch. The bounded result is appended to the final report and single-file ChatGPT dossier.
5. Export the dossier for deeper public research and clean-room reconstruction planning.
