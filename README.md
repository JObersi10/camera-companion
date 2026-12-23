# Sony camera companion for Android *(name to be decided)*

An open-source Android companion for Sony mirrorless cameras: live camera
monitoring and remote control, camera pairing/file import, and a standalone
local photo/video viewer with Sony RAW (ARW) and HEIF (HIF) support. Works
fully offline, and the media viewer works with no camera connected at all.

**Primary target camera: Sony α6700 (ILCE-6700).** The camera layer is
designed so other Sony Alpha bodies — and in principle other brands — can
be added later without rewriting the app.

> **Project status: working prototype.** Connecting, live view and the shutter
> have worked on a real camera. Touch focus, camera settings, video and photo
> import are built but not yet tried on one. See `ROADMAP.md`. If you're
> picking this project up fresh, read `HANDOFF.md` first.

## Project name

Not chosen yet. The earlier placeholder was rejected by the project owner.
Candidates still open: **AlphaBridge**, **Framewright**, **ShutterLink**,
**LumaLink**. None has been checked for trademark conflicts, package-name
collisions, or app-store availability; do that before a public 1.0 release.
Until then the app is labelled "Camera Companion".

## Independent project — not affiliated with Sony

This is a third-party, community project. It is not made by, endorsed by,
or connected to Sony. "Sony", "α"/"Alpha", "ILCE-6700" and other camera
model names are trademarks of Sony Group Corporation, used here only to
describe which hardware this software is compatible with. No proprietary
Sony code, assets, or SDK material is included — see `CONTRIBUTING.md`.

## Features (planned — see ROADMAP.md for what's actually built)

- **Monitor+-inspired live monitoring**: full-screen live view, focus
  peaking, zebras, histogram, grids, aspect-ratio guides, recording
  status/timer, remote exposure/focus/drive-mode controls.
- **Creators'-App-inspired import**: camera pairing, camera-side file
  browsing with thumbnails, multi-select wireless import into the Android
  gallery via MediaStore, resumable transfers.
- **Standalone media viewer**: JPEG, PNG, WebP, HEIF/HEIC, Sony HIF, and
  Sony ARW RAW (two-stage: instant embedded-preview, then full decode),
  plus MP4/XAVC video via Media3/ExoPlayer. Works with zero camera
  connection — folder browsing, search, favorites, EXIF panel.
- **Optional GPS Location Linking**: opt-in BLE sync of phone location to
  the camera, matching Sony's own feature.

## Supported cameras

Only the α6700 is targeted so far, and testing has only just begun. See
`CAMERA_COMPATIBILITY.md` for exactly what's confirmed vs. merely claimed
by third-party prior art.

## Supported file formats (planned)

JPEG/JPG, PNG, WebP, HEIF/HEIC, Sony HIF, Sony ARW (RAW), MP4 with
H.264/AVC and H.265/HEVC including Sony XAVC containers — with documented
limitations; see `TECHNICAL_RESEARCH.md` §4 for the real, researched
caveats (Sony's 10-bit HIF is not guaranteed to decode on all Android
devices; 10-bit HEVC XAVC HS hardware decode is not guaranteed on all
Android hardware). This project does not claim universal compatibility
anywhere it hasn't been verified.

## Android requirements

Android 12 (API 31) or later on a 64-bit ARM phone, with Bluetooth LE and Wi-Fi.

## Build instructions

Needs JDK 17 and the Android SDK with platform 36.1, NDK 28.2.13676358 and
CMake 3.22.1. The first build downloads libheif and libde265. Set `ANDROID_HOME`, or
put `sdk.dir` in `local.properties`.

```bash
./gradlew :app:assembleRelease
```

The app tests also draw every screen into `app/build/screens/`, so the interface
can be checked without a phone.

The APK lands in `app/build/outputs/apk/release/`. It is optimised but signed
with your local debug key, so it is for testing, not publishing.

```bash
./gradlew :core-camera:test :camera-sony:testReleaseUnitTest :gimbal-dji:testReleaseUnitTest :media:testReleaseUnitTest :app:testDebugUnitTest :app:lintRelease
```

## Installation instructions

No releases yet. Build the APK and install it with
`adb install -r app/build/outputs/apk/release/app-release.apk`.

Every pull request and every change to `main` is also built on GitHub. Open the
run under **Actions** and download `camera-companion-apk`. Each of those builds
is signed with a temporary key, so uninstall the app before switching to one.

## Known limitations

See `TECHNICAL_RESEARCH.md` for the full, sourced list. The headline ones:

- Sony has **not published an Android SDK or API** for the α6700 (its
  Camera Remote SDK is PC/Linux-only) and the Creators' App's own protocol
  is proprietary/undocumented. This project's connectivity work depends on
  reverse-engineering and open-source prior art, not an official API.
- Sony's 10-bit `.HIF` photos are **not guaranteed to decode** on all
  Android devices — Sony's own support documentation says so.
- XAVC HS (10-bit HEVC) video compatibility across Android hardware
  decoders is **untested** by this project.
- Most features have not been tried on a real camera yet.

## Contributing

See `CONTRIBUTING.md` — in particular its rules on not fabricating
protocol/hardware support, keeping the Sony-specific code isolated in
`camera-sony`, and checking licenses before adding any dependency.

## License

GPL-3.0-only. See `LICENSE`. Third-party dependencies and their licenses
are tracked in `THIRD_PARTY_LICENSES.md`.
