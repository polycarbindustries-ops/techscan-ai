# APK Asset Analysis — Evidence and Validation

## Scope
TechScan AI inspects the base APK and PackageManager-reported split APK archives as read-only ZIP containers. It does not execute packaged scripts, install imported packages, contact discovered URLs, decompile DEX bytecode, disassemble native libraries, or inspect private application data.

## Combined safety limits
- Maximum 600 readable text entries across all APK containers.
- Maximum 512 KiB read per entry.
- Maximum 12 MiB total readable text bytes across the complete base/split set.
- File SHA-256 is computed over the observed bytes.
- Every text-file record and heuristic clue retains the APK role (base, split-1, etc.) and archive entry path.
- Possible credential-like values are redacted from heuristic clue output.
- Unreadable, malformed, oversized, or unavailable containers/entries are reported as skipped or truncated.

## Evidence interpretation
- Archive path, byte count, line count, language label and SHA-256 are direct observations.
- Route, URL, import, and UI-label matches are heuristic PROBABLE clues, not proof of active code paths.
- A packaged asset may be unused, stale, sample data, minified, or generated.
- The report must not describe an asset inventory as original source recovery or complete reverse engineering.

## Manual device validation
1. Install the debug APK on an Android device.
2. Refresh the installed-app list and select an app with a base APK only.
3. Run a scan and confirm the report includes the base APK's readable assets.
4. Select an app delivered with split APKs, where available.
5. Confirm the report labels base and each inspected split separately.
6. Confirm the combined limits are stated and the total bytes never exceed 12 MiB.
7. Export TXT and JSON; confirm JSON parses and each asset record includes apk_role.
8. Confirm discovered URL clues are not opened and script files are not executed.
9. Confirm unavailable splits are recorded as skipped rather than silently treated as analyzed.

## Remaining limitations
This is static evidence collection, not runtime instrumentation. The app's actual execution, dynamic downloads, server-side behavior, private data, and full native/DEX semantics remain outside the scan.