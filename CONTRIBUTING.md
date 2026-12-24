# Contributing

Fixes for chop detection accuracy, battery life, accessibility, and device quirks are welcome.

## Ground rules

- **Stay offline:** never add `INTERNET`, `ACCESS_NETWORK_STATE`, analytics, or auto-updaters.
- **Keep permissions minimal:** don't add `CAMERA`, `POST_NOTIFICATIONS`, or other permissions without a strong reason discussed in an issue first.
- **Keep it small:** no Compose, Material Components, or heavy dependencies. Keep the release APK around ~100 KB and avoid allocations inside `View.onDraw()`.
- **Update both locales:** user-facing strings live in `app/src/main/res/values/strings.xml` and `app/src/main/res/values-es/strings.xml`.

## Testing

Requires JDK 17 and Android SDK 35:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

If you touch `ChopDetector`, add unit tests in `app/src/test/java/com/chopchop/app/sensor/ChopDetectorTest.kt` covering both real chops and false-positive rejection (single flicks, shakes, walking, wrist twists).
