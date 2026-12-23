# Handoff — read this first

This file exists because Phase 0 of this project was done by an AI agent in
one session, and is handed off to whoever (human or agent) works on it
next. It tells you what's actually been established, what's genuinely
blocked, and what to do first. Everything factual here is cross-referenced
to `TECHNICAL_RESEARCH.md`, `CAMERA_COMPATIBILITY.md`, and
`THIRD_PARTY_LICENSES.md` — read those for the detail; this file is the map
and the status, not a duplicate of the content.

## What exists in this repo right now

- `README.md` — project overview. **The project has no name yet**; see its
  "Project name" section for the remaining candidates.
- `LICENSE` — GPL-3.0-only, full canonical text.
- `CODE_OF_CONDUCT.md`, `CONTRIBUTING.md` — standard scaffolding, with
  project-specific rules (no fabricated support, keep `camera-sony`
  isolated, license-check every new dependency).
- `ROADMAP.md` — the brief's 8 phases, with Phase 0's sub-items marked
  done/in-progress/blocked honestly (most are "research-level done,
  hardware-level unverified").
- `CAMERA_COMPATIBILITY.md` — what's confirmed vs. merely claimed, by
  model. **Nothing has been tested against this project's own code.**
  Everything in it is either Sony's own documentation or a third party's
  claim about their own project.
- `TECHNICAL_RESEARCH.md` — the actual Phase 0 deliverable: feasibility
  assessment, Sony communication research, OSS prior art, HIF/ARW decode
  strategy, Android background strategy, proposed architecture, licensing
  analysis, Phase 1 plan.
- `THIRD_PARTY_LICENSES.md` — running record of what's been
  license-checked and what hasn't.
- `app`, `core-camera`, `camera-sony`, `media` — the Android app.
  `TECHNICAL_RESEARCH.md` §10 says what each holds and where it departs from
  the original plan, and §11 what has been confirmed on real devices.

## The single most important finding

[`Saschl/alpha-gps`](https://github.com/Saschl/alpha-gps) (GPL-3.0, Kotlin
Multiplatform) is a working, actively-maintained, **α6700-hardware-tested**
implementation of almost exactly this project's connectivity + RAW/HEIF
scope: BLE pairing → camera's own Wi-Fi AP → PTP/IP sockets → Sony's
connect handshake → live view + remote capture, plus ARW preview
extraction and a libheif/libde265-based HIF decoder. It got its protocol
knowledge from decompiling Sony's own APK. Read `TECHNICAL_RESEARCH.md` §3
and §8 before writing any connectivity code. Phase 1 used it as a protocol
reference; see §9 and §10. [`Staacks/alpharemote`]
(https://github.com/Staacks/alpharemote) (also GPL-3.0, also confirmed
α6700-working, narrower scope — BLE shutter only) is the second key
reference.

Both were checked directly — license file read, commit history checked,
README claims read verbatim — not taken on faith from search snippets.
Still, re-verify before depending on either: software changes, and this
check was a point-in-time read.

## What's genuinely blocked, and how to unblock it

1. **Only a first test on a real camera has been done** (§11). Most
   connectivity/compatibility claim in `CAMERA_COMPATIBILITY.md` is
   either Sony's own documentation or a third party's claim about their
   own tested project — little of it has been re-verified on hardware
   by this project. Phase 1 cannot be called done until someone with
   access to a real α6700 runs the app against it.
2. **The Creators' App has been studied**; this is no longer a blocker. See
   `TECHNICAL_RESEARCH.md` §9. The decompiled output stays in the ignored
   `_analysis/` folder on the project owner's computer. Read
   `CONTRIBUTING.md` before using it: understanding may be reused, Sony's
   code may never be copied in.
3. A handful of repos were cloned **into this session's filesystem only**,
   at `/home/user/enlight3d/sonyarwview`, `/home/user/masterflai/pmca-re-reloaded`,
   and under similar `owner/repo` paths — these are **not part of this git
   repo** and will not exist in a fresh session or container. If you need
   to re-inspect any of them, re-run `add_repo` (owner, repo) then
   `git clone` as that tool instructs. Don't assume they're still on disk.

## Decisions made during Phase 0 that a fresh agent should not silently re-litigate

- **Project name**: still open. The project owner rejected the original
  placeholder. Candidates on the table: AlphaBridge, Framewright,
  ShutterLink, LumaLink. Ask the project owner before treating any of these
  as final, or before registering a package name (`com.example.whatever`)
  based on one.
- **License**: GPL-3.0-only, per the original brief. Not re-litigated.
- **Module architecture**: per `TECHNICAL_RESEARCH.md` §6 — `core-camera`
  interfaces + `camera-sony` implementation, kept strictly isolated, with
  a `media-raw` module doing two-stage ARW decode (TIFF/IFD preview
  extraction first, LibRaw JNI full decode second) inside one module
  rather than split across two, to keep the staging pipeline coherent.
- **`ma1co/Sony-PMCA-RE`**: investigated at the project owner's request,
  ruled out — the α6700 doesn't have the PlayMemories Camera Apps
  subsystem that tool targets at all (it was removed from Sony's cameras
  after the ~2012–2017 generation).
- **`masterflai/pmca-re-reloaded`**: also investigated at the project
  owner's request, also ruled out for *this* app — it's a well-made,
  actively-maintained MIT desktop USB tool for camera backup/settings/
  firmware management, a genuinely different problem domain from an
  Android BLE/Wi-Fi companion app, and doesn't name the α6700 in its own
  compatibility docs. Don't re-propose it without new information that
  changes this.

## Recommended first move for whoever picks this up

Test on the real camera with a memory card, in this order: take a photo, touch
to focus, change a setting, import a photo, then switch the camera off and on
to check reconnection. `adb logcat -s SonyCamera Importer HeifDecoder` shows
each step. Record the results in `CAMERA_COMPATIBILITY.md`.
