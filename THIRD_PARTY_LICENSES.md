# Third-Party Licenses

Running record of external code/libraries this project depends on, bundles,
or was directly informed by. See `CONTRIBUTING.md` for the process: check
exact license, GPL-3.0 compatibility, maintenance status, and Android
compatibility before adding anything here as an actual dependency.

**Nothing in this list is wired into a build yet** — Phase 0 has not
produced any app code. This is the research-stage record of what's been
evaluated, so Phase 1+ doesn't have to re-derive it.

## Planned core stack (not yet added to a build)

| Library | License | Notes |
|---|---|---|
| AndroidX, Jetpack Compose, Material 3, Hilt, Room, DataStore, Media3/ExoPlayer | Apache-2.0 | Standard stack per the project brief; no compatibility concerns |
| LibRaw | LGPL-2.1 / CDDL-1.0 (dual) | For ARW Stage-2 full RAW decode, linked as a native (NDK) library per LGPL's linking exception. Not a turnkey Android build — see `TECHNICAL_RESEARCH.md` §4 for what that entails. |

## Camera-connectivity prior art (evaluated during Phase 0; dependency/vendoring decision deferred to Phase 1 — see `TECHNICAL_RESEARCH.md` §8)

| Project | License (confirmed) | Last checked | Decision |
|---|---|---|---|
| [`Staacks/alpharemote`](https://github.com/Staacks/alpharemote) | GPL-3.0 (verbatim GPLv3 text in repo's LICENSE) | This research pass | Candidate reference/dependency for BLE pairing (`CompanionDeviceManager` pattern) + shutter trigger. Same license as this project — no compatibility issue either way. Not yet decided: depend on it directly, or reimplement against its documented approach. |
| [`Saschl/alpha-gps`](https://github.com/Saschl/alpha-gps) | GPL-3.0 (verbatim text in repo's LICENSE) | This research pass | **Primary candidate** for the BLE→Wi-Fi→PTP/IP connectivity layer and the ARW/HIF decode pipeline — see `TECHNICAL_RESEARCH.md` §3 and §8. Same license. Decision on depend-vs-fork-vs-reference deferred to whoever starts Phase 1. |
| [`watsonmw/alphawire`](https://github.com/watsonmw/alphawire) | MIT (confirmed) | This research pass | Candidate for a USB-C protocol layer in Phase 6 only; not needed for Phase 1. |
| [`anoulis/sony_camera_bluetooth_external_gps`](https://github.com/anoulis/sony_camera_bluetooth_external_gps) | **Not yet checked** | — | Read-only reference for BLE protocol understanding until its license is confirmed; do not vendor code from it unverified. |
| [`finfinack/AlphaLoc`](https://github.com/finfinack/AlphaLoc) | **Not yet checked** | — | Same as above — reference only until license confirmed. |
| [`dakmh/camlib`](https://github.com/dakmh/camlib) | **Not yet checked** | — | Stale (last commit 2023-10-27); its own checklist shows Sony support unimplemented. Low priority. |
| [`petabyt/fudge`](https://github.com/petabyt/fudge), [`petabyt/libpict`](https://github.com/petabyt/libpict) | **Not yet checked** | — | Fujifilm/Canon-focused, no Sony support claimed. Architecture reference only, not a dependency candidate for Sony-specific code. |
| [`ma1co/Sony-PMCA-RE`](https://github.com/ma1co/Sony-PMCA-RE) | MIT (confirmed, `master/LICENSE.txt`) | This research pass | Not applicable to the α6700 (different camera generation/subsystem). Not used. |
| [`masterflai/pmca-re-reloaded`](https://github.com/masterflai/pmca-re-reloaded) | MIT (confirmed, `LICENSE.txt`) | This research pass | Out of scope — desktop USB tool, different problem domain. Not used. |

## Explicitly rejected for code reuse

| Project | Reason |
|---|---|
| [`enlight3d/SonyArwView`](https://github.com/enlight3d/SonyArwView) | **No LICENSE file — all rights reserved by default.** Its documented *technique* (TIFF/IFD tag walking to extract an ARW's embedded JPEG preview) is a standard, non-proprietary approach and is reimplemented clean-room in this project; no code, not even a small snippet, may be copied from that repository. |

## Proprietary material — never to be included

- No code, assets, strings, icons, or SDK material from Sony's Creators'
  App, Imaging Edge Mobile, Camera Remote SDK, or Camera Remote API docs.
  Protocol *understanding* gained from decompiling/traffic-capturing the
  Creators' App APK may inform this project's own clean-room
  implementation; the decompiled code itself must never be copied in.
- Adobe DNG SDK, if ever used as an ARW→DNG fallback path, needs its own
  license review before inclusion — not yet done (see
  `TECHNICAL_RESEARCH.md` §4).
