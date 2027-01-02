# Releasing

## Development builds

Every change that passes the tests replaces `cc-debug.apk` in the [dev release](https://github.com/JObersi10/camera-companion/releases/tag/dev).
Nothing has to be done for that. Pull requests from other people's copies of the repository do not change it.

They are signed with the key of real releases, so a development build and a release can update each other. The job `dev-release` does that.
It never runs code of the project, and is the only one that sees the key besides the release itself. As long as there is no key, or in a
copy of the repository, development builds keep the test key `TEST_SIGNING_KEY`. The old test key vouches for
the new one (`apksigner rotate`), so test builds from before can be updated without uninstalling them. Keep `TEST_SIGNING_KEY` for that.
The text of every release names the certificates it can update, and the app warns if it has another one.

## A real release

1. Look at "Still open" in the [roadmap](../ROADMAP.md).
2. Set `versionName` in `app/build.gradle.kts`, and raise `versionCode`.
3. Give the version a heading in `RELEASE_NOTES.md` and `CHANGELOG.md`, with the month, and merge everything.
4. Tag it on `main` and push the tag:

   ```bash
   git tag v1.1.0 && git push origin v1.1.0
   ```

5. GitHub tests, builds and signs it, and prepares a **draft**. Install its APK once, then press *Publish*.

## The signing key, once

Android only accepts updates that are signed with the same key. **Whoever loses it can never update the app again, and whoever
finds it can publish a false one.** So the owner makes it, on their own computer, outside of the repository:

```bash
mkdir -m 700 ~/camera-companion-key && cd ~/camera-companion-key
(umask 077; openssl rand -hex 24 | tr -d '\n' > password.txt)
KP="$(cat password.txt)" keytool -genkeypair -keystore camera-companion.jks -alias camera-companion -keyalg RSA -keysize 4096 \
  -validity 10000 -dname "CN=Camera Companion" -storepass:env KP
```

The name can be read by everybody in the APK. Keep the folder in a safe place, and a copy somewhere else.

On GitHub there are two environments with the same three secrets. `release` asks a person before every run and only works for tags like `v*`.
`beta` asks nobody, so everybody who can push to this repository can make a build that updates the app. Give that right to nobody you would
not trust with the key.

| Secret | Content |
|---|---|
| `SIGNING_KEY` | The file as text: `base64 -i camera-companion.jks` |
| `SIGNING_KEY_ALIAS` | `camera-companion` |
| `SIGNING_PASSWORD` | The content of `password.txt` |
