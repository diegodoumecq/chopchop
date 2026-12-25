# Security

## Privacy guarantees

ChopChop runs strictly offline:

- ChopChop removes `INTERNET` and `ACCESS_NETWORK_STATE` at build time (`tools:node="remove"`).
- ChopChop never requests `CAMERA` or `POST_NOTIFICATIONS`.
- ChopChop disables app backups (`android:allowBackup="false"`).
- ChopChop bundles only `androidx.core:core-ktx` as a direct runtime dependency.

## Verify APK permissions

You can inspect the merged permissions of any APK with this command:

```bash
aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk
```

## Report a security issue

If you find a security or privacy bug (such as an unexpected permission or an exported component flaw), report it privately through [GitHub Security Advisories](https://github.com/diegodoumecq/chopchop/security/advisories/new). Please do not open a public issue.
