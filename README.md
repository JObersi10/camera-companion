# OpenAlpha *(working name — not finalized, see below)*

An open-source Android companion for Sony mirrorless cameras: live camera
monitoring and remote control, camera pairing/file import, and a standalone
local photo/video viewer with Sony RAW (ARW) and HEIF (HIF) support. Works
fully offline, and the media viewer works with no camera connected at all.

**Primary target camera: Sony α6700 (ILCE-6700).** The camera layer is
designed so other Sony Alpha bodies — and in principle other brands — can
be added later without rewriting the app.

> **Project status: Phase 0 (research), not yet buildable.** There is no
> Android module tree yet. See `ROADMAP.md` for what phase this is and
> `TECHNICAL_RESEARCH.md` for the feasibility research behind it. If
> you're picking this project up fresh, read `NEXT_AGENT.md` first.

## Why "working name"

"OpenAlpha" is a placeholder chosen during Phase 0 so the repo has *a*
name rather than none — it hasn't been checked for trademark conflicts,
package-name collisions, or app-store availability. Other candidates
considered (none finalized): **AlphaBridge**, **Framewright**,
**ShutterLink**, **LumaLink**. "Alpha" shows up in the names of several
existing GPL-3.0 open-source Sony-camera projects this project's research
is built on (`alpharemote`, `alpha-gps`, `AlphaWire`, `AlphaLoc`) — using it
seems to be accepted community practice, but that's not the same as a
cleared trademark check. Pick a real name before a public 1.0 release.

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

Only the α6700 is targeted so far, and **no camera has been tested against
this project's own code yet** (Phase 0 is research-only). See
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

Not yet finalized — depends on the minimum SDK research the brief calls
for, which hasn't been done yet (Phase 0 covered camera connectivity,
decoding, and background-execution research, not a min-SDK survey). A
reasonable starting point, to be confirmed: Android 10 (API 29) as a floor,
since that's the first version with native platform HEIF decoding, which
this project depends on; Android 14 (API 34)'s foreground-service-type
requirement affects the background-connection design (see
`TECHNICAL_RESEARCH.md` §5) regardless of the chosen minimum.

## Build instructions

Not applicable yet — no Gradle project exists. This will be filled in once
Phase 1 scaffolding lands.

## Installation instructions

Not applicable yet — no releases exist.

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
- No camera hardware has been available to this project during Phase 0;
  every connectivity and decoding claim above is research-stage, not
  verified against a real α6700 yet.

## Contributing

See `CONTRIBUTING.md` — in particular its rules on not fabricating
protocol/hardware support, keeping the Sony-specific code isolated in
`camera-sony`, and checking licenses before adding any dependency.

## License

GPL-3.0-only. See `LICENSE`. Third-party dependencies and their licenses
are tracked in `THIRD_PARTY_LICENSES.md`.
