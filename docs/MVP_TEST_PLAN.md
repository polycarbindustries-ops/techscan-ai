# MVP Device Test Plan

## Install and launch
1. Download the latest `TechScan-AI-Debug-APK` artifact from GitHub Actions.
2. Install it on a personal Android device and launch TechScan AI.
3. Confirm the home screen renders and does not crash.

## App discovery
1. Tap Refresh apps.
2. Confirm common third-party apps appear.
3. Search by app name and package name.
4. Confirm Google-owned/system apps are filtered; third-party Play Store apps should remain eligible when not classified as system apps.

## APK scan and export
1. Select an app you own or are authorized to inspect.
2. Run Scan technical evidence.
3. Confirm identity, requested permissions, APK inventory and heuristic labels appear.
4. Add manual gameplay observations and personal notes.
5. Export TXT and verify it opens.
6. Record any crash, empty inventory, or permission mismatch.

## Source code analysis
1. Import a small ZIP containing sample Kotlin/Java, JavaScript/TypeScript and Python files.
2. Confirm file counts, language groups, line counts, import-like and declaration-like counts.
3. Include harmless test examples for a credential-like assignment, plain HTTP URL, WebView JavaScript setting, process launch, innerHTML assignment and SQL string concatenation.
4. Confirm each matched finding shows the correct file and line and labels the result PROBABLE.
5. Confirm secret-like values are not printed in the report.
6. Import a single supported source file and verify analysis/export.
7. Try a file larger than 20 MB and confirm a clear rejection message.
8. Confirm imported code is never executed and the report explains heuristic limitations.

## Boundaries
A successful APK scan does not mean original source code, private app data, backend code, or proprietary algorithms were recovered. Source-code findings are review prompts, not proof of vulnerabilities. Do not test against apps, code or data without authorization.


## Dependency manifest coverage (planned verification)
- Include `package.json`, `requirements.txt`, `go.mod`, `Cargo.toml`, `pyproject.toml`, `build.gradle` / `build.gradle.kts`, and `pom.xml` in a test ZIP.
- Confirm manifest files are inventoried without executing package managers or downloading packages.
- Confirm version strings are reported as declared and are not presented as vulnerability results.
- Confirm malformed or incomplete manifests do not crash source analysis.
