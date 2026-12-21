# Zelyr Mobile

Free, open-source Android client for **Zelyr Gateway** — connect your phone to your own local or Tailscale-hosted Zelyr instance with zero trackers, zero Google Play Services, and zero cloud lock-in.

- **100% FOSS:** Kotlin + standard AndroidX (`appcompat`, `core-ktx`, `webkit`, `activity-ktx`, `swiperefreshlayout`). No Firebase, no Play Services, no analytics.
- **Editorial Dark UI:** Sharp `#0d1017` / `#151923` surfaces and accent styling matching `www.zelyr.org` and the Zelyr Gateway WebUI.
- **Origin-Safe Token Handling:** Your bearer token is stored privately on-device and only ever passed to your configured gateway origin. External links open in your system browser.
- **Native File Downloads & Uploads:** Download shared PDFs/files straight into `Downloads/` via Android `DownloadManager`, and attach files through the native file picker.

## Features

- First-run **Gateway Setup** screen with URL validation and live **Test Connection** (`GET /v1/health`).
- Works over HTTPS (e.g. `https://your-host.ts.net/`) and explicit private LAN/Tailscale HTTP (e.g. `http://100.x.x.x:41146/`).
- In-app toolbar/menu actions to **Reload**, **Edit Gateway**, or **Open in Browser**.
- Pull-to-refresh and clean offline/unreachable error overlay with **Retry** and **Edit Gateway**.
- Adaptive monochrome/dark `Z.` launcher icon.

## Screenshots

_Screenshots coming soon._

## Installation (Free & Open Source)

### Option 1: GitHub Releases APK
Download the latest APK from the [Releases](../../releases) page and install it on your Android device (Android 8.0 / API 26+).

### Option 2: Obtainium
Add this repository URL in [Obtainium](https://github.com/ImranR98/Obtainium) to receive automatic updates directly from GitHub Releases.

### Option 3: F-Droid (Metadata Ready)
Fastlane metadata stubs live under `fastlane/metadata/android/en-US/` for future F-Droid inclusion.

## Setup

1. On your desktop/server, start your Zelyr Gateway (`zelyr gateway`).
2. Open **Zelyr** on Android.
3. Enter your Gateway URL (for example `https://your-host.ts.net/` or `http://100.x.x.x:41146/`).
4. Optionally paste your Gateway Bearer Token.
5. Tap **Test Connection** to verify `{"ok": true, "service": "zelyr-gateway"}`.
6. Tap **Save & Connect**.

## Building from Source

Requires **JDK 17** and the **Android SDK (API 35)**.

```bash
gradle testDebugUnitTest lintDebug assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## License

[MIT](LICENSE)
