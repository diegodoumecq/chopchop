# Hachazo

Offline, zero-network Motorola-style **double karate-chop flashlight** app for **GrapheneOS** and **Google Pixel** devices.

## Features

- **Strict double karate-chop detection** (`ChopDetector`): uses IMU `TYPE_LINEAR_ACCELERATION` + `TYPE_GYROSCOPE` at 100 Hz (with automatic fallback to high-pass filtered `TYPE_ACCELEROMETER`). Enforces narrow-edge X-axis dominance, Z-axis wrist chop swing, and two complete `accel → brake` strokes so random shakes, screen slaps, vertical walking bounces, and wrist twists are ignored.
- **100% offline & minimal permissions**: `INTERNET` and `ACCESS_NETWORK_STATE` are explicitly stripped from the merged manifest (`tools:node="remove"`), no `CAMERA` permission, no auto-updater, no analytics.
- **Pixel LED brightness control** (`TorchController`): uses Android 13+ `CameraManager.turnOnTorchWithStrengthLevel` with a live brightness slider (10%–100%) and Quick Settings tile sync.
- **Battery-friendly 2-stage Smart Wake** (`ChopLightService`): sleeps at ~0% idle drain with screen off and wakes for 8 s via hardware `TYPE_SIGNIFICANT_MOTION` when you pick up the phone (plus *Screen On Only* and *Always On* modes).
- **Safety & UX**: proximity-based Pocket Guard, configurable auto-shutoff timer (Off / 2 / 5 / 10 min), distinct tactile ON/OFF haptic pulses, live per-axis calibration readout (`X / Y / Z / gZ`), English & Spanish UI, and custom Obsidian Rim-Lit adaptive/monochrome icon.

## GrapheneOS Setup

1. Download and install the APK from [Releases](https://github.com/diegodoumecq/hachazo/releases) (or build from source below).
2. Open **Hachazo** and grant notification permission (required by Android for foreground services; you can disable the listener notification channel directly from the in-app shortcut without stopping detection).
3. Tap **Battery usage** inside the app (or go to *App info → App battery usage*) and set it to **Unrestricted** so GrapheneOS does not stop the background service when the screen is off.
4. Keep **Smart Wake** enabled for minimal battery impact, or switch to **Always On** if you want instant chop response without picking up the phone first.

## Build from Source

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

The minified release APK is written to `app/build/outputs/apk/release/app-release.apk` (~95 KB).

## Permissions

Only the minimum permissions required for offline gesture detection and foreground operation:
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`
- `POST_NOTIFICATIONS`
- `WAKE_LOCK` (timed wake-locks during motion windows or active torch)
- `VIBRATE`
- `RECEIVE_BOOT_COMPLETED`

No `INTERNET`, no `CAMERA`, no `REQUEST_INSTALL_PACKAGES`.

## License & Attribution

MIT License — see [LICENSE](LICENSE).

Originally derived from the MIT-licensed [SensorLight](https://github.com/devangdarji/SensorLight) architecture, hardened for GrapheneOS and rewritten with a strict IMU+gyroscope karate-chop detector, Pixel LED brightness control, edge-to-edge insets, and custom iconography.
