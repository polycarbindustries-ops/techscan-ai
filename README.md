# TechScan AI

Offline-first Android technical evidence collector for apps installed on the device and source projects explicitly supplied by the user.

## Scope and safety
TechScan AI records legally accessible app metadata, APK package contents, and user-selected source files. It does **not** bypass Android sandboxing, access another app's private data, recover proprietary source code from APKs, or execute imported project code. Findings must be labeled Verified, Probable, or Unknown. Only inspect apps and files you own or are authorized to analyze.

Google-owned/system apps are filtered from the installed-app picker using package-name and system-app heuristics. Third-party Play Store apps remain eligible when not classified as system apps.

## MVP
- Installed third-party app discovery and selection
- Package metadata and requested permissions
- APK ZIP entry inventory, DEX/native-library indicators, basic engine/SDK fingerprints
- Import a user-selected source file or project ZIP through Android's document picker
- Bounded, read-only source inventory and heuristic checks for selected languages
- File/line evidence for possible hard-coded credentials, plain HTTP URLs, WebView JavaScript settings, process execution, HTML assignment and SQL string-concatenation review points
- English explanations and TXT report export; original source code is preserved in its original programming language and is never translated or rewritten

## Source import limits
- Input file/archive: 20 MB maximum
- ZIP entries inspected: up to 300
- Individual ZIP entry: 512 KB maximum
- Total expanded entry data: 15 MB maximum
- No archive extraction to shared storage and no imported code execution
- Common generated/dependency folders are excluded

## Build
Open this repository in Android Studio and run the `assembleDebug` Gradle task, or use the GitHub Actions workflow to build the APK.

The GitHub Actions workflow builds a debug APK on pushes and pull requests to `main`.

## Limitations
The source analyzer is an initial offline heuristic, not a full compiler, AST, call-graph or data-flow engine. It does not establish exploitability, prove a project safe, check dependency CVEs, or inspect runtime/server behavior. Android version, package visibility, vendor packaging, split APKs and access permissions also affect APK observations. APK contents are not equivalent to original source code.
