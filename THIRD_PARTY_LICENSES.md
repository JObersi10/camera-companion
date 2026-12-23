# Third-Party Licenses

Running record of external code/libraries this project depends on, bundles,
or was directly informed by. See `CONTRIBUTING.md` for the process: check
exact license, GPL-3.0 compatibility, maintenance status, and Android
compatibility before adding anything here as an actual dependency.

## In the build

| Library | License | Used by |
|---|---|---|
| AndroidX Core, Activity, Lifecycle, DataStore, ExifInterface | Apache-2.0 | `app`; Core also in `camera-sony`; ExifInterface in `media` |
| [libheif](https://github.com/strukturag/libheif) 1.23.7 | LGPL-3.0 | `media`, statically linked, unmodified |
| [libde265](https://github.com/strukturag/libde265) 1.1.3 | LGPL-3.0 | `media`, statically linked, unmodified |
| Jetpack Compose, Material 3 | Apache-2.0 | `app` |
| Kotlin standard library, kotlinx.coroutines | Apache-2.0 | all modules |
| Gradle wrapper | Apache-2.0 | build only |
| JUnit 4 | EPL-1.0 | tests only, not shipped |
| Robolectric | MIT | tests only, not shipped |

Versions are in `gradle/libs.versions.toml` and, for the native libraries, in
`media/src/main/cpp/CMakeLists.txt`, which downloads the official releases and
checks them against a SHA-256 checksum.

**Protocol reference:** [`Saschl/alpha-gps`](https://github.com/Saschl/alpha-gps)
(GPL-3.0, commit `f44c2cb`) informed the Sony protocol work in `camera-sony`,
with thanks to its author. [`jonaskroedel/rs4-remote`](https://github.com/jonaskroedel/rs4-remote)
(GPL-3.0) did the same for `gimbal-dji`, including two recorded messages used in
its tests. The code here was written for this project.

## Planned (not yet added to a build)

| Library | License | Notes |
|---|---|---|
| Hilt, Room, Media3/ExoPlayer | Apache-2.0 | Per the project brief, when a phase needs them |
| LibRaw | LGPL-2.1 / CDDL-1.0 (dual) | For ARW Stage-2 full RAW decode, linked as a native (NDK) library per LGPL's linking exception. Not a turnkey Android build — see `TECHNICAL_RESEARCH.md` §4 for what that entails. |

## Camera-connectivity prior art (evaluated during Phase 0; outcome in `TECHNICAL_RESEARCH.md` §10)

| Project | License (confirmed) | Last checked | Decision |
|---|---|---|---|
| [`Staacks/alpharemote`](https://github.com/Staacks/alpharemote) | GPL-3.0 (verbatim GPLv3 text in repo's LICENSE) | This research pass | Candidate reference/dependency for BLE pairing (`CompanionDeviceManager` pattern) + shutter trigger. Same license as this project — no compatibility issue either way. Not yet decided: depend on it directly, or reimplement against its documented approach. |
| [`Saschl/alpha-gps`](https://github.com/Saschl/alpha-gps) | GPL-3.0 (verbatim text in repo's LICENSE) | This research pass | **Primary candidate** for the BLE→Wi-Fi→PTP/IP connectivity layer and the ARW/HIF decode pipeline — see `TECHNICAL_RESEARCH.md` §3 and §8. Same license. Phase 1 used it as a protocol reference only. |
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
