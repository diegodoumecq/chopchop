# ChopChop

Offline, zero-network Motorola-style **double karate-chop flashlight** app for **GrapheneOS** and **Google Pixel** devices.

## Features

- **Strict double karate-chop detection** (`ChopDetector`): uses IMU `TYPE_LINEAR_ACCELERATION` + `TYPE_GYROSCOPE` at 100 Hz (with automatic fallback to high-pass filtered `TYPE_ACCELEROMETER`). Enforces narrow-edge X-axis dominance, Z-axis wrist chop swing, and two complete `accel → brake` strokes so random shakes, screen slaps, vertical walking bounces, and wrist twists are ignored.
- **100% offline & minimal permissions**: `INTERNET` and `ACCESS_NETWORK_STATE` are explicitly stripped from the merged manifest (`tools:node="remove"`), no `CAMERA` permission, no `POST_NOTIFICATIONS` spam on Android 13+, no auto-updater, no analytics.
- **Interactive logo brightness slider & optical lens button**: slide the app's own obsidian-and-gold light beam left-to-right (`10%–100%`, even while OFF via dashed preview) to control Android 13+ `CameraManager.turnOnTorchWithStrengthLevel`, paired with a tactile optical flashlight-lens power button and Quick Settings tile sync.
- **Battery-friendly 2-stage Smart Wake** (`ChopListenerService`): sleeps at ~0% idle drain with screen off and wakes for 8 s via hardware `TYPE_SIGNIFICANT_MOTION` when you pick up the phone (plus *Screen* and *Always* modes).
- **Safety & UX**: proximity-based Pocket Guard, continuous sensitivity slider (`0%–100%`), configurable auto-shutoff (`Off / 1 / 2 / 5 / 10 / 15 / 30 min`), distinct tactile ON/OFF haptic pulses, English & Spanish UI, and custom Obsidian Rim-Lit adaptive/monochrome icon.

## GrapheneOS Setup

1. Download and install the APK from Releases (or build from source below).
2. Open **ChopChop** — the background listener starts immediately with zero notification prompts on Android 13+.
3. Tap **Battery usage** inside the app (or go to *App info → App battery usage*) and set it to **Unrestricted** so GrapheneOS does not stop the background service when the screen is off.
4. Keep **Smart** mode enabled for minimal battery impact, or switch to **Always** if you want instant chop response without picking up the phone first.

## Build from Source

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

The minified release APK is written to `app/build/outputs/apk/release/` (~103 KB).

## Permissions

Only the minimum permissions required for offline gesture detection and foreground operation:
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`
- `WAKE_LOCK` (timed wake-locks during motion windows or active torch)
- `VIBRATE`
- `RECEIVE_BOOT_COMPLETED`

No `INTERNET`, no `CAMERA`, no `POST_NOTIFICATIONS`, no `REQUEST_INSTALL_PACKAGES`.

## License & Attribution

MIT License — see [LICENSE](LICENSE).

Originally derived from the MIT-licensed [SensorLight](https://github.com/devangdarji/SensorLight) architecture, hardened for GrapheneOS and rewritten with a strict IMU+gyroscope karate-chop detector, Pixel LED brightness control, minimal two-tab obsidian UI, edge-to-edge insets, and custom iconography.
