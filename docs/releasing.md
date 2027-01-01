# Releasing

## Development builds

Every change that passes the tests replaces `cc-debug.apk` in the [dev release](https://github.com/JObersi10/camera-companion/releases/tag/dev).
Nothing has to be done for that. Pull requests from other people's copies of the repository do not change it.

These builds are all signed with the same test key, the secret `TEST_SIGNING_KEY`, so each one updates the one before. It is not the
key of real releases: going from a test build to a real release, or to one you built yourself, means uninstalling first.

## A real release

1. Look at "Still open" in the [roadmap](../ROADMAP.md).
2. Set `versionName` in `app/build.gradle.kts`, and raise `versionCode`.
3. Give the version a heading in `RELEASE_NOTES.md` and `CHANGELOG.md`, with the day instead of “not released yet”, and merge everything.
4. Tag it on `main` and push the tag:

   ```bash
   git tag v1.1.0 && git push origin v1.1.0
   ```

5. GitHub tests, builds and signs it, and prepares a **draft**. Install its APK once, then press *Publish*.

## The signing key, once

Android only accepts updates that are signed with the same key. **Whoever loses it can never update the app again, and whoever
finds it can publish a false one.** So the owner makes it, on their own computer, outside of the repository:

```bash
keytool -genkeypair -v -keystore ~/camera-companion.jks -alias camera-companion -keyalg RSA -keysize 4096 -validity 10000
```

It asks for a name, which everybody can read in the APK later. "Camera Companion" is enough. Keep the file and its password in a
password manager, and a copy somewhere else.

On GitHub, make an environment called `release` in *Settings → Environments*. Add yourself as a required reviewer and allow only tags like `v*`. Then add three secrets to it:

| Secret | Content |
|---|---|
| `SIGNING_KEY` | The file as text: `base64 -i ~/camera-companion.jks` |
| `SIGNING_KEY_ALIAS` | `camera-companion` |
| `SIGNING_PASSWORD` | The password |
