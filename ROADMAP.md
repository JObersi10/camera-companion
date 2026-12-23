# Roadmap

Status key: ✅ done · 🔄 in progress · ⬜ planned · ⛔ blocked

Phases are gates, not a wishlist — see `CONTRIBUTING.md`. A phase is not
"done" until its deliverables exist and, where hardware is involved, have
been tested against a real device or an explicitly documented simulator.

## Phase 0 — Research and feasibility — 🔄 in progress

- ✅ Inspect Sony's official documentation (Camera Remote SDK, Camera Remote
  Command/API).
- ✅ Investigate existing open-source implementations.
- 🔄 Verify α6700 compatibility — resolved at the *documentation* level
  (what's officially supported, what's reverse-engineered); **not yet
  verified against physical hardware** — no camera has been tested yet in
  this project.
- ⬜ Verify Bluetooth pairing against real hardware.
- ⬜ Verify Wi-Fi communication against real hardware.
- ✅ Investigate USB support (research level).
- 🔄 Verify which camera commands are available — known from prior art
  (α-Remote, Alpha GPS, AlphaWire), not yet re-verified against this
  project's own code.
- ✅ Investigate live-view streaming (research level; no implementation yet).
- ✅ Investigate camera file browsing and transfer (research level) — the
  operations are identified in `TECHNICAL_RESEARCH.md` §9; not yet tried.
- ✅ Research Android background limitations.
- ✅ Research HIF and ARW decoding.

Deliverables:
- ✅ `TECHNICAL_RESEARCH.md` — technical research document.
- ✅ Architecture proposal (in `TECHNICAL_RESEARCH.md`).
- ✅ Dependency and licensing report (in `TECHNICAL_RESEARCH.md` and
  `THIRD_PARTY_LICENSES.md`).
- ✅ Feature feasibility matrix (in `TECHNICAL_RESEARCH.md`).
- ✅ Known limitations (in `TECHNICAL_RESEARCH.md` and
  `CAMERA_COMPATIBILITY.md`).
- ✅ Prototype plan (Phase 1 plan, in `TECHNICAL_RESEARCH.md`).

- ✅ Study the Creators' App (`TECHNICAL_RESEARCH.md` §9).

**Phase 0 is not fully closed**: it closes once at least one BLE pairing and
one Wi-Fi command round-trip have been attempted on a real α6700 and
documented.

## Phase 1 — Camera connectivity — 🔄 works on a real camera, not finished testing

- ✅ Discover, connect over Wi-Fi and fire the shutter on a real camera
  (`TECHNICAL_RESEARCH.md` §11).
- ✅ Live view, brought forward from Phase 4.
- ⬜ Confirm that a saved photo is reported (needs a memory card).
- ⬜ Confirm reconnection after a dropped connection. The app tries once.

## Phase 2 — Media viewer — 🔄 built

- ✅ HIF and ARW opened on a real phone, using real camera files.
- 🔄 JPEG, zoom, photo details, opening files from other apps, sharing as the
  original or as JPEG.
- 🔄 Video plays in the phone's own player.
- ⬜ Full RAW decode. The ARW shows the camera's full-size JPEG for now.

## Phase 3 — Camera importing — 🔄 built, not tested on a camera

- 🔄 Browse by day, tap to preview, hold and drag to select, import to the gallery, progress,
  retry after failure, skip photos already imported.
- 🔄 If the connection drops, an import waits for the camera and continues from
  the same byte.
- 🔄 Optional automatic import of photos taken while connected.

## Phase 4 — Monitoring and remote control — 🔄 built, not tested on a camera

- 🔄 Touch to focus with focus result.
- 🔄 30 camera settings, including exposure mode (with the option to override the
  camera's mode dial), formats, focus area, metering and flash. The app shows
  those the connected camera reports.
- 🔄 Start and stop video. Volume buttons work as the shutter.
- ✅ Zebra, histogram and frame guides, confirmed by the project owner.
- 🔄 Focus peaking, grid, and the camera's own focus, face and tracking boxes.
- ⬜ Turn the picture automatically with the camera. There is a button for now.

## Phase 5 — Complete application UI — 🔄 in progress

- 🔄 Remote, Import, Library and Settings tabs in Material 3, for portrait and
  landscape, light and dark. Shooting is always dark.
- ✅ Every main screen is drawn and tapped through by automated tests.
- ⬜ Onboarding, tablet layout, accessibility pass, translations.

## Phase 6 — Advanced features — 🔄 started

USB-C connectivity, additional Sony camera models (testing the
camera-compatibility-layer abstraction with a second body), lightweight
photo editing, automatic correction, additional monitoring tools, advanced
video playback. Must not compromise core-app stability.

- 🔄 Photo editor: exposure, contrast, saturation, warmth, rotation and an
  automatic setting. Saves a new JPEG and leaves the original alone.
- ✅ GPS tagging over Bluetooth, off by default. Confirmed on a real camera.

- 🔄 DJI RS 4 Mini over Bluetooth: follow the subject the camera is tracking,
  choose it with a tap and where it sits in the frame, or move by hand. Turning
  and following confirmed on a real gimbal. Since 0.7.0 the phone can recognise
  the subject itself, which is not tested on a gimbal yet. Protocol in `TECHNICAL_RESEARCH.md` §12.
- ⬜ Phone as the tracker: an alternative that finds the subject with the
  phone's own camera instead of the Sony picture.
- ⬜ Other DJI gimbals. The RS 3 Pro, RS 4, RS 4 Pro and RS 5 are documented by
  DJI for a cable connection only.

## Phase 7 — Testing and release — ⬜ planned

Physical-device test matrix (connection stability, background operation,
screen-off, Wi-Fi interruption, large RAW/video files, transfer
interruption, battery, memory pressure, Android version compatibility).
Release-ready APK + reproducible build instructions.
