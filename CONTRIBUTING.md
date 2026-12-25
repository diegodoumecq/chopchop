# Contributing

Contributions are welcome, especially for gesture accuracy, battery life, accessibility, and device-specific fixes.

## Rules

- **Keep it offline:** Never add `INTERNET`, `ACCESS_NETWORK_STATE`, analytics, or auto-updaters.
- **Keep permissions minimal:** Do not add `CAMERA`, `POST_NOTIFICATIONS`, or other permissions unless we agree on the need in an issue first.
- **Keep the app small and fast:** Do not add Compose, Material Components, or heavy dependencies. Keep the release APK near ~100 KB and avoid allocating objects inside `View.onDraw()`.
- **Update both languages:** Whenever you change user-facing text, update both `app/src/main/res/values/strings.xml` and `app/src/main/res/values-es/strings.xml`.

## Test your changes

You need **JDK 17** and **Android SDK 35**. Run this command before opening a pull request:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

If you change `ChopDetector`, add or update tests in `app/src/test/java/com/chopchop/app/sensor/ChopDetectorTest.kt`. Cover both real chops and movements that must not trigger the flashlight (single flicks, shakes, walking, and wrist twists).
