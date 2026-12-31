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

## Scan and export
1. Select an app you own or are authorized to inspect.
2. Run Scan technical evidence.
3. Confirm identity, requested permissions, APK inventory and heuristic labels appear.
4. Add manual gameplay observations and personal notes.
5. Export TXT and verify it opens.
6. Record any crash, empty inventory, or permission mismatch.

## Boundaries
A successful scan does not mean original source code, private app data, backend code, or proprietary algorithms were recovered. Do not test against apps or data without authorization.
