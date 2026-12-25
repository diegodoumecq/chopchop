# Changelog

## [1.0.0] - 2026-12-24

### Gesture detection
- Added a double karate-chop detector (`ChopDetector`) that reads 100 Hz linear acceleration and gyroscope data on a dedicated background thread (`HandlerThread`), with an accelerometer fallback.
- Required narrow-edge axis dominance, wrist-pivot rotation, and two full chop-and-brake strokes to reject shakes, walking, and twists.
- Guarded sensor processing against invalid (`NaN`/infinite) values and suppressed false triggers during haptic vibration.

### Controls and UI
- Built a two-tab interface (**Control** and **Settings**) with an interactive light-beam brightness slider (`10%–100%`, also usable as a preset while OFF), circular power button, sensitivity slider (`0%–100%`), and 7-stop **Auto-shutoff** (`Off`, `1`, `2`, `5`, `10`, `15`, `30 min`).
- Added Android 13+ brightness control (`turnOnTorchWithStrengthLevel`), sync with external brightness changes, lazy camera-lookup retries, and a synced Quick Settings tile.
- Supported edge-to-edge layouts, scrollable landscape and split-screen views, TalkBack semantics with 48dp touch targets, and English and Spanish translations.

### Power and safety
- Added three power modes: **Smart** (8-second pickup window via `TYPE_SIGNIFICANT_MOTION`), **Screen**, and **Always** (auto-renewed timed wake lock).
- Added proximity-based **Pocket guard**, **Start on boot**, and distinct ON/OFF haptic feedback guarded against OEM vibration errors.

### Privacy and build
- Removed `INTERNET` and `ACCESS_NETWORK_STATE` at manifest merge time (`tools:node="remove"`), with no `CAMERA` or `POST_NOTIFICATIONS` permissions and ~105 KB minified release APK.
- Added 34 JVM unit tests and debug/release Android Lint checks in GitHub Actions.
