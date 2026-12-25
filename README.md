# ChopChop

[![CI](https://github.com/diegodoumecq/chopchop/actions/workflows/ci.yml/badge.svg)](https://github.com/diegodoumecq/chopchop/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Turn your Android flashlight on or off with a double karate-chop gesture, completely offline.

## How it works

Hold your phone with the screen facing sideways and chop downward twice (narrow edge first). ChopChop turns the rear LED flashlight on or off, even when the screen is off.

The detector (`ChopDetector`) checks motion sensors at 100 Hz (linear acceleration and gyroscope, or a high-pass accelerometer fallback). It requires two full chop-and-brake strokes along the narrow edge within 850 ms, plus matching wrist rotation. Normal shakes, walking, screen taps, and wrist twists do not trigger it.

## Features

- **Brightness slider:** Drag the light beam in the app to adjust brightness from `10%` to `100%` (Android 13+ devices with multi-level flash). You can also drag it while the flashlight is off to set a preset.
- **Quick Settings tile:** Turn the flashlight on or off from Android Quick Settings. The tile stays in sync with the app.
- **Three power modes:**
  - **Smart** *(default)*: Sleeps while the screen is off. When you pick up the phone, it listens for 8 seconds.
  - **Screen**: Listens only while the screen or flashlight is on.
  - **Always**: Keeps listening with the screen off using an auto-renewed timed wake lock.
- **Safety and feedback:**
  - **Pocket guard:** Blocks accidental turn-on when the proximity sensor is covered (hidden if your phone has no proximity sensor).
  - **Auto-shutoff:** Turns the flashlight off after `1`, `2`, `5`, `10`, `15`, or `30 min`, or stays `Off`.
  - **Haptic feedback:** Uses distinct vibration patterns for ON and OFF.
  - **Start on boot:** Restarts the listener automatically after you reboot your phone.
- **Languages:** Available in English and Spanish.
- **Small and offline:** ~105 KB release APK with no network, camera, or notification permissions.

## Requirements

- Android 8.0 (API 26) or newer and an accelerometer.
- **Brightness slider:** Requires Android 13 (API 33) or newer with multi-level flash hardware. Older devices use regular ON/OFF.
- **Smart mode:** Requires a hardware significant-motion sensor (`TYPE_SIGNIFICANT_MOTION`). Without it, ChopChop falls back to **Screen** mode.

## Setup

1. Install the APK from [Releases](https://github.com/diegodoumecq/chopchop/releases), or build it from source below.
2. Open ChopChop. The gesture listener starts right away with no notification permission prompt.
3. Tap the **Battery usage** banner in the app (or open *App info → App battery usage*) and choose **Unrestricted**. If you skip this step, Android may pause chop detection while the screen is off.

## Permissions and privacy

ChopChop declares only the permissions listed in [AndroidManifest.xml](app/src/main/AndroidManifest.xml):

- `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`: Keep the offline gesture listener running.
- `WAKE_LOCK`: Keep motion sensors awake during brief pickup windows, while the flashlight is on, or in **Always** mode.
- `VIBRATE`: Play ON and OFF haptic feedback.
- `RECEIVE_BOOT_COMPLETED`: Resume the listener after a reboot when **Start on boot** is enabled.

For privacy:

- ChopChop removes `INTERNET` and `ACCESS_NETWORK_STATE` at build time (`tools:node="remove"`).
- ChopChop does not request `CAMERA` or `POST_NOTIFICATIONS`.
- ChopChop disables cloud and device backups (`android:allowBackup="false"`).

You can verify the permissions in any release APK with this command:

```bash
aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk
```

## Build from source

You need **JDK 17** and **Android SDK 35**.

Run the unit tests, lint checks, and debug/release builds:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Gradle writes the APKs to:

- **Debug:** `app/build/outputs/apk/debug/app-debug.apk` (`com.chopchop.app.debug`)
- **Release:** `app/build/outputs/apk/release/app-release-unsigned.apk` (`com.chopchop.app`, ~105 KB)

Install the debug build over ADB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Build a signed release

1. Place `keystore.jks` in the repository root.
2. Export your signing credentials and run `assembleRelease`:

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
│   ├── ChopListenerService.kt # Foreground service, Smart mode, Pocket guard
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

ChopChop started from the MIT-licensed [SensorLight](https://github.com/devangdarji/SensorLight) architecture. It replaces the original implementation with a strict accelerometer-and-gyroscope detector, Android 13+ brightness control, a minimal UI, and build-time network permission removal.
