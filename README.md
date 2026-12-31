# TechScan AI

Offline-first Android technical evidence collector for apps installed on the device or project files explicitly supplied by the user.

## Scope and safety
TechScan AI records legally accessible app metadata and APK package contents. It does **not** bypass Android sandboxing, access another app's private data, recover proprietary source code, or claim that DEX metadata is original source. Findings must be labeled Verified, Probable, or Unknown. Only inspect apps and files you are authorized to analyze.

Google-owned/system apps are filtered from the installed-app picker using package-name and system-app heuristics. Third-party apps installed from Google Play remain eligible.

## MVP
- Installed third-party app discovery and selection
- Package metadata and permissions
- APK ZIP inventory, DEX/native-library indicators, basic engine/SDK fingerprints
- User gameplay observations and notes
- Missing-evidence checklist
- TXT/JSON report export through Android's document picker

## Build
Open this repository in Android Studio and run the `assembleDebug` Gradle task, or use the GitHub Actions workflow to build the APK.

The GitHub Actions workflow builds a debug APK on pushes and pull requests to `main`.

## Limitations
Android version, package visibility, vendor packaging, split APKs, and access permissions affect what can be observed. APK contents are not equivalent to source code. Performance, network behavior, UI flows, and game rules require manual observation or separate authorized evidence.
