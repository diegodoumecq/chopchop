# Security Policy

## Privacy & Permissions Guarantee

ChopChop is strictly offline:
- `INTERNET` and `ACCESS_NETWORK_STATE` are explicitly removed at manifest merge time (`tools:node="remove"`).
- No `CAMERA` permission is requested (LED torch control uses `CameraManager.setTorchMode` / `turnOnTorchWithStrengthLevel`).
- `android:allowBackup="false"` is enforced.

## Reporting a Vulnerability

If you discover a security issue in ChopChop, please open a private security advisory on GitHub or contact the maintainer before public disclosure.
