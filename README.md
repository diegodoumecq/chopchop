# ChopChop

[![CI](https://github.com/diegodoumecq/chopchop/actions/workflows/ci.yml/badge.svg)](https://github.com/diegodoumecq/chopchop/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Offline Motorola-style double karate-chop flashlight for Android.

## What it does

Double-chop the phone downward (narrow edge first, screen sideways) to toggle the rear LED flashlight—even with the screen off.

- **Gesture detection (`ChopDetector`):** reads linear acceleration + gyroscope at 100 Hz (falls back to high-pass accelerometer if needed). Checks X-axis dominance, Z-axis wrist pivot, and two full `accel -> brake` strokes within 850 ms, so normal shakes, walking, screen slaps, and wrist twists don't trigger it.
- **Brightness & Quick Settings:** drag the light beam in the app (`10%–100%`, works while OFF to set a preset) on Android 13+ devices that expose `turnOnTorchWithStrengthLevel`. Includes a Quick Settings tile synced with the app.
- **Power modes:**
  - **Smart** *(default)*: sleeps while the screen is off and wakes the IMU for 8 s when `TYPE_SIGNIFICANT_MOTION` detects you picked up the phone.
  - **Screen**: only listens while the screen or flashlight is on.
  - **Always**: keeps listening with the screen off via a timed partial wake lock.
- **Safety & feedback:** proximity-based Pocket Guard (hidden if your phone lacks the sensor), auto-shutoff (`Off`, `1`, `2`, `5`, `10`, `15`, `30 min`), distinct ON/OFF vibration pulses, Start on Boot, English and Spanish UI.
- **Zero network, zero notification spam:** ~103 KB minified APK, no `INTERNET`, no `CAMERA`, no `POST_NOTIFICATIONS`.

## Requirements

- Android 8.0+ (API 26) and an accelerometer.
- Brightness slider requires Android 13+ (API 33) with multi-level flash support; older devices fall back to regular ON/OFF.
- Smart mode requires hardware `TYPE_SIGNIFICANT_MOTION`; otherwise it falls back to Screen mode.

## Setup

1. Install the APK from [Releases](https://github.com/diegodoumecq/chopchop/releases) or build it below.
2. Open ChopChop. The listener starts immediately with no notification permission prompt.
3. Tap the **Battery usage** prompt in the app (or go to *App info → App battery usage*) and set it to **Unrestricted**, otherwise Android will pause background detection with the screen off.

## Permissions

Declared in [AndroidManifest.xml](app/src/main/AndroidManifest.xml):

- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` — keeps the offline listener alive.
- `WAKE_LOCK` — timed wake locks during motion windows, active torch, or `Always` mode.
- `VIBRATE` — ON/OFF haptic feedback.
- `RECEIVE_BOOT_COMPLETED` — optional start on boot.

`INTERNET` and `ACCESS_NETWORK_STATE` are stripped at merge time (`tools:node="remove"`), `CAMERA` and `POST_NOTIFICATIONS` are not requested, and `android:allowBackup="false"` is set.

Verify an APK yourself:

```bash
aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk
```

## Build from source

Requires **JDK 17** and **Android SDK 35**.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Outputs:
- Debug: `app/build/outputs/apk/debug/app-debug.apk` (`com.chopchop.app.debug`)
- Release: `app/build/outputs/apk/release/app-release-unsigned.apk` (`com.chopchop.app`, ~103 KB)

Install debug build via ADB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For a signed release, place `keystore.jks` at the repo root and set the signing env vars:

```bash
export SIGNING_STORE_PASSWORD="..."
export SIGNING_KEY_ALIAS="..."
export SIGNING_KEY_PASSWORD="..."

./gradlew assembleRelease -PappVersionName=1.0.0 -PappVersionCode=1
```

## Code layout

```text
app/src/main/java/com/chopchop/app/
├── MainActivity.kt            # Control & Settings tabs, insets, UI sync
├── data/Prefs.kt              # SharedPreferences, sensitivity curve, enums
├── sensor/ChopDetector.kt     # Pure-JVM double-chop state machine
├── service/
│   ├── ChopListenerService.kt # Foreground service, Smart Wake, Pocket Guard
│   └── TorchTileService.kt    # Quick Settings tile
├── torch/TorchController.kt   # CameraManager torch/strength + auto-shutoff alarm
├── ui/
│   ├── TorchBeamSliderView.kt # Light-beam brightness slider
│   ├── TorchPowerButton.kt    # Circular power button
│   └── PillSliderView.kt      # Sensitivity slider
├── receiver/                  # BootReceiver, TorchActionReceiver
└── util/HapticHelper.kt       # ON/OFF vibration patterns
```

## License

MIT — see [LICENSE](LICENSE).

Originally based on the MIT-licensed [SensorLight](https://github.com/devangdarji/SensorLight) architecture, rewritten with a strict IMU+gyroscope chop detector, Android 13+ torch brightness control, minimal UI, and zero-network manifest hardening.
