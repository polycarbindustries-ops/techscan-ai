# Authorized server evidence import

TechScan AI can import bounded, user-selected evidence exports for systems the user owns or is authorized to assess. Supported input is UTF-8 TXT or JSON (and text-based exports supplied with a compatible MIME type). Typical examples include DNS lookup output, TLS certificate summaries, OpenAPI/Swagger JSON, and redacted gateway/application logs.

## Collection boundary

- Import is local and read-only. No DNS lookup, TLS handshake, HTTP request, endpoint enumeration, port scan, authentication, or private-server access is performed.
- A checkbox records the user's assertion that they own the system or have permission. It is not independent proof of authorization.
- Every claim remains USER_SUPPLIED / NOT_INDEPENDENTLY_VERIFIED.
- The importer records source filename, MIME type, byte count, SHA-256, import timestamp, parse status, authorization status and bounded redacted preview.
- Common authorization headers, access/refresh tokens, API keys, client secrets, passwords, signatures and session tokens are redacted from previews and extracted URLs.
- JSON syntax failures are explicitly labelled JSON_PARSE_FAILED; they are not treated as parsed OpenAPI schemas.
- Host correlation compares strings against passive APK host candidates only. A match, mismatch or absence does not prove runtime use, publisher ownership, server availability or backend behavior.

## Bounds

- 10 files per import.
- 4 MiB per file; 10 MiB aggregate.
- 100,000 characters analyzed per text file.
- 500 URL/host candidates and 100 TLS summary lines per file.
- JSON recursion depth 12.
- No imported code, scripts, commands or APKs are executed.

## Evidence interpretation

DNS answers, TLS subject/issuer/validity/fingerprint summaries, API paths and request/response examples must be attributed to the supplied file and its stated scope. Treat timestamps and source identity as claims unless independently established. Avoid importing credentials, personal data, production customer data or secrets. Prefer synthetic test data and redacted exports.

The final ChatGPT dossier contains the structured `authorized_server_evidence` object and a readable report section. Keep all UNKNOWN, mismatch and provenance details; do not fill gaps by probing a third-party service.
