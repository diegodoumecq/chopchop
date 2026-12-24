# Changelog

## [1.0.0] - 2026-12-24

- Double karate-chop detector (`ChopDetector`) using 100 Hz `TYPE_LINEAR_ACCELERATION` + `TYPE_GYROSCOPE` (with `TYPE_ACCELEROMETER` fallback), X-axis dominance, Z-axis gyro window, two full `accel -> brake` strokes, and haptic self-vibration suppression.
- Minimal two-tab UI (`Control` / `Settings`) with interactive light-beam brightness slider (`10%–100%`, works while OFF as a preset), circular power button, continuous sensitivity slider (`0%–100%`), and 7-stop auto-shutoff (`Off / 1 / 2 / 5 / 10 / 15 / 30 min`).
- Android 13+ LED brightness control (`turnOnTorchWithStrengthLevel`) and Quick Settings tile sync.
- Three power modes: `Smart` (8 s `TYPE_SIGNIFICANT_MOTION` wake window), `Screen`, and `Always`.
- Proximity Pocket Guard, distinct ON/OFF haptics, Start on Boot, edge-to-edge `WindowInsets`, English and Spanish UI.
- Offline manifest (`INTERNET` and `ACCESS_NETWORK_STATE` removed via `tools:node="remove"`), no `CAMERA` or `POST_NOTIFICATIONS` permission, ~103 KB minified release APK.
- 31 JVM unit tests + Android Lint via GitHub Actions.
