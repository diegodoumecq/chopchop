# Changelog

All notable changes to Hachazo will be documented in this file.

## [1.0.0] - 2026-12-22

- Strict Motorola-style double karate-chop detector (`ChopDetector`) using `TYPE_LINEAR_ACCELERATION` + `TYPE_GYROSCOPE` (100 Hz) with two complete `accel → brake` strokes, axis dominance, wrist-twist rejection, and self-vibration suppression.
- 100% offline manifest with `INTERNET` and `ACCESS_NETWORK_STATE` explicitly stripped (`tools:node="remove"`), no `CAMERA` permission, and no in-app updater.
- Pixel / Android 13+ LED brightness control (`turnOnTorchWithStrengthLevel`) with live slider and Quick Settings tile integration.
- Three background power modes: Smart Wake (`TYPE_SIGNIFICANT_MOTION`), Screen On Only, and Always On.
- Pocket Guard (proximity sensor), auto-shutoff timer (Off / 2 / 5 / 10 min), distinct ON/OFF haptic pulses, and live `X / Y / Z / gZ` calibration readout.
- Full Android 15/16+ edge-to-edge `WindowInsets` support (status bar, display cutout, navigation bar).
- Custom *Canto Obsidiana* adaptive, Material You monochrome, and Quick Settings tile icons.
- English and Spanish localization.
