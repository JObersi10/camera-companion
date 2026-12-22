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
- 🔄 Investigate camera file browsing and transfer — Sony's own proprietary
  protocol is undocumented; PTP/IP support on the α6700 is **unconfirmed**.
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

**Phase 0 is not fully closed**: it closes once a real α6700 (and the
Creators' App APK, for protocol study) are available to this project and at
least one BLE pairing + one Wi-Fi command round-trip have been attempted and
documented. See `NEXT_AGENT.md` for the exact blocker and how to unblock it.

## Phase 1 — Camera connectivity prototype — ⬜ planned

Minimal app that can discover, pair (BLE), connect (Wi-Fi), run one verified
command, survive a dropped connection, and reconnect to a previously paired
α6700. Do not proceed to Phase 2 until this works reliably on a physical
device. See `TECHNICAL_RESEARCH.md` §8 for the concrete implementation plan.

## Phase 2 — Media viewer prototype — ⬜ planned

Local file selection; JPEG, HIF, ARW (embedded preview, then full RAW
decode), EXIF extraction, MP4 playback. Real files from the α6700 only —
no synthetic/sample files standing in for real camera output.

## Phase 3 — Camera importing — ⬜ planned

Camera file browsing, thumbnails, multi-selection, wireless import,
MediaStore integration, transfer progress, interrupted-transfer recovery.
Depends on resolving the "unconfirmed" items in Phase 0 around file
browsing/transfer protocol.

## Phase 4 — Monitoring and remote control — ⬜ planned

Live view, monitoring overlays (focus peaking, zebras, histogram, grids),
remote camera settings, focus controls where supported, recording controls,
connection recovery.

## Phase 5 — Complete application UI — ⬜ planned

Full Material 3 app: onboarding, Home, Monitor, Library, Import, Settings.
Animations, adaptive layouts, accessibility, polish.

## Phase 6 — Advanced features — ⬜ planned

USB-C connectivity, additional Sony camera models (testing the
camera-compatibility-layer abstraction with a second body), lightweight
photo editing, automatic correction, additional monitoring tools, advanced
video playback. Must not compromise core-app stability.

## Phase 7 — Testing and release — ⬜ planned

Physical-device test matrix (connection stability, background operation,
screen-off, Wi-Fi interruption, large RAW/video files, transfer
interruption, battery, memory pressure, Android version compatibility).
Release-ready APK + reproducible build instructions.
