# Contributing to ChopChop

Contributions that improve chop accuracy, reduce battery consumption, or fix device-specific quirks on GrapheneOS / Pixel hardware are welcome.

## Guidelines

1. **Stay 100% offline and lightweight:** Never add network permissions, analytics, auto-updaters, or heavy UI frameworks.
2. **Preserve minimal permissions:** Do not add permissions (such as `CAMERA`) unless strictly required and justified.
3. **Include unit tests:** Changes to `ChopDetector` must include JVM unit tests under `app/src/test/`.
4. **Verify build & lint:** Run `./gradlew testDebugUnitTest lintDebug assembleRelease` before opening a PR.
