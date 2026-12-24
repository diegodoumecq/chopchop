# Security

ChopChop is strictly offline:

- `INTERNET` and `ACCESS_NETWORK_STATE` are stripped at manifest merge time (`tools:node="remove"`).
- No `CAMERA` or `POST_NOTIFICATIONS` permission is requested.
- `android:allowBackup="false"` is enforced.
- Only `androidx.core:core-ktx` is bundled at runtime.

You can check the merged permissions of any APK with:

```bash
aapt2 dump permissions app-release-unsigned.apk
```

## Reporting an issue

If you find a security or privacy bug (permission leak, exported component issue, etc.), report it privately via [GitHub Security Advisories](https://github.com/diegodoumecq/chopchop/security/advisories/new) instead of opening a public issue.
