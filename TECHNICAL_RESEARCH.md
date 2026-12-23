# Technical Research — Phase 0

Status: Phase 0, research-only. No camera hardware and no Creators' App APK
were available to this project while this document was written — see
`HANDOFF.md` for exactly what's blocked and how to unblock it. Everything
below is from public documentation and public open-source prior art, with
confidence levels stated explicitly. Nothing here should be read as "this
is confirmed to work" unless it says so.

---

## 1. Technical feasibility assessment

**Verdict: feasible, but not the way the brief's Phase 0 instructions
originally assumed.**

Sony's *official, documented, Android-targetable* path does not exist:

- The **Camera Remote SDK** (the one Sony lists the α6700 as supporting)
  only ships for **Windows, macOS, and Linux** — it is a PC/host library,
  not something embeddable in an Android app. There is no Android or iOS
  target. (High confidence — Sony's own SDK support page states the OS list
  explicitly.)
- The protocol behind **Creators' App** / **Imaging Edge Mobile** (what
  actually pairs a phone to an α6700 today) is **closed and undocumented**.
  Sony's help pages describe the user-facing pairing flow (BLE first-time
  pairing from inside the app, then Wi-Fi for the actual session, with a
  camera-hosted-AP fallback and a "shared access point" mode) but publish
  no API reference for it.
- Sony's **older Camera Remote API** (SSDP discovery + HTTP/JSON —
  `actTakePicture`, `startLiveview`, `getEvent`) is real, was used by
  several third-party clients historically, but its **current status on
  α6700 firmware is unconfirmed**. Sony has stated this API family is being
  wound down in favor of the new SDK; whether it's still reachable on this
  specific 2023 body has not been established either way by this research.
- **PTP/IP on the α6700 is real** (medium confidence; revised from this
  doc's first pass, which called it unconfirmed). `jakkuh/sony-alpha-python`
  is a working, if incomplete, Python client that explicitly names the
  α6700 as a target over Sony's PTP-IP "Camera Control" protocol, gated by
  the camera's own on-device "Remote Shoot Function" plus a
  username/password — this is a *different*, lower-level mechanism than
  Creators' App's own session, and may or may not be the same channel
  `alpha-gps` drives. Needs direct testing to know which.
- There is a **fourth, previously-missed official path**: Sony's
  **"Camera Remote Command"** toolkit is a *separate product* from the
  PC-only Camera Remote SDK above — it's a documented PTP extension that
  Sony itself describes as OS-independent (usable from Python, or from
  iOS/Android, specifically because PTP is OS-independent), and it added
  **PTP-IP (network) control in v2024.1.0** (Oct 2024; latest found,
  v2.02.00, June 2026). The catch: there is **no public SDK download** —
  access requires submitting an application and accepting a (separate,
  possibly commercial) license agreement through a region-specific Sony
  form. Sony also warns some PTP2 commands may be deprecated on certain
  models starting 2027, pushing toward a PTP3 revision. This is a real,
  sanctioned route that trades reverse-engineering risk for an application
  process and licensing terms not yet reviewed — see the Phase 1 plan (§8)
  for how this should be weighed against building on `alpha-gps`.

So the literal plan in the original brief — "investigate Camera Remote
Command / SDK, prove the Android connection works" — runs into a wall:
**there is no official Android-facing protocol to prove.** What makes this
project feasible anyway, and considerably more feasible than it looked
before this research pass, is `Saschl/alpha-gps` (GPL-3.0, Kotlin
Multiplatform): its maintainer has already proven, **against a real
A6700**, that BLE pairing → camera-hosted Wi-Fi AP → PTP/IP command/event
sockets → Sony's connect handshake → live view + remote capture all work,
got there by decompiling Sony's own APK's BLE/PTP-IP client code, and has
already built the ARW Stage-1 preview extractor and a libheif/libde265-based
HIF decode path this project's own brief calls for. The realistic Phase 0→1
path is no longer "reimplement a protocol from zero" — it's "study, and
where license permits depend on or adapt, `alpha-gps`'s already-working,
same-licensed, same-camera-tested code," cross-checked against the other
BLE/PTP-IP prior art in §3, plus this project's own direct APK
decompilation/traffic capture for anything `alpha-gps` hasn't already
solved (interoperability understanding only, never code copying from
Sony's own APK — see `CONTRIBUTING.md`).

This changes the honest framing of the project: it is not "integrate Sony's
mobile SDK," it is "reimplement, clean-room, a subset of a protocol Sony
has not published for mobile, informed by prior reverse-engineering work."
That is more work and carries more protocol risk (undocumented behavior
can change between firmware versions without notice) than the brief's
Phase 0 section implicitly assumed. It is still a reasonable thing to build
— several other people have already done parts of it successfully, on
GPL-licensed code, for Sony Alpha bodies — but every "verified camera
command" claim in this project must trace back to either (a) a real test
against hardware, or (b) a specific prior-art project's own tested claim,
never to "the SDK should support this."

## 2. Sony α6700 communication research

| Question | Finding | Confidence |
|---|---|---|
| Camera Remote SDK OS support | macOS 14.1+/15.1+/26.0+, Windows 11, Linux (ARMv8/ARMv7/x86-64) only. No Android/iOS. | High — Sony's own [SDK support page](https://support.d-imaging.sony.co.jp/app/sdk/en/). |
| Is α6700 on the SDK's device list? | Yes, added 2023-11-07; included in the June 2025 v2.00.00 update. Connectivity: USB / wired LAN / wireless LAN (to a *PC*, not a phone). | Medium-high. |
| Legacy Camera Remote API (SSDP/JSON, `actTakePicture` etc.) on α6700 | Exists as a documented historical API family (third-party clients confirm it worked on older bodies). Sony has signaled it's being closed off as the new SDK takes over, but no dated "deprecated on body X" statement was found. | Low — current status on this specific body unconfirmed either way. |
| Creators' App pairing flow | BLE-first pairing done from inside the app (not phone Bluetooth settings), then camera+app auto-connect over Wi-Fi; a Wi-Fi-only fallback exists where the camera hosts its own AP; a "shared access point" mode also exists. | High — Sony's own [help guide](https://helpguide.sony.net/ilc/2620/v1/en/contents/202h_register_smartphone.html) describes this at the user level. |
| Creators' App protocol | No public API/protocol documentation. Closed/proprietary. | High confidence that it's undocumented; the protocol itself is the open question Phase 1 needs to resolve via the APK/traffic-capture work in `HANDOFF.md`. |
| BLE "Location Information Linkage" protocol | Documented by Sony only at the feature level (what it does), not the GATT/BLE level. However, **multiple independent open-source reimplementations exist and claim working protocol knowledge** — `anoulis/sony_camera_bluetooth_external_gps` and `finfinack/AlphaLoc` in particular. See §3. | Medium — the feature is real and third parties have working code against it; this project hasn't independently re-derived or tested that protocol yet. |
| PTP/IP on α6700 | **Real, medium confidence** (revised — first pass called this unconfirmed). `jakkuh/sony-alpha-python` names the α6700 explicitly as a working target over Sony's PTP-IP "Camera Control" protocol (requires the camera's on-device "Remote Shoot Function" + username/password). Separately, Sony's "Camera Remote Command" toolkit (distinct from the PC-only SDK) added PTP-IP network control in 2024 as an officially-documented, OS-independent PTP extension, gated behind an application/license, not a public download. Not yet established whether these are the same channel Creators'-App/`alpha-gps` uses, or a separate one. | Medium — real and demonstrated, but the relationship between the channels is unresolved. |
| BLE protocol detail (camera discovery, shutter opcodes) | Two independent technical write-ups give concrete bytes, not just "it exists": [gregleeds.com](https://gregleeds.com/reverse-engineering-sony-camera-bluetooth/) documents shutter half-press/full-press opcodes (credited by multiple BLE-remote projects, though forks disagree on exact code→action mapping — read Leeds's original, not a fork, before trusting one); [gethypoxic.com](https://gethypoxic.com/blogs/technical/sony-camera-ble-control-protocol-di-remote-control) documents Sony's manufacturer ID `0x012D` in BLE advertisement data for discovery, and confirms the BLE service's role is specifically to **hand off to a Wi-Fi session** (independently matching what `alpha-gps` found) — and that it's disabled when the camera's own "Bluetooth Rmt Cnt" setting is on, which is a real gotcha to document in user-facing help text later. | Medium-high for the mechanism; the exact opcode table should be verified against real α6700 hardware before being hardcoded anywhere, since Leeds's write-up predates this camera. |
| Possible patent documentation of the pairing handshake | Two US patents ([US11,153,475](https://patents.google.com/patent/US11153475) "Credential transfer management camera system," [US9,807,222](https://patents.google.com/patent/US9807222) "Communication apparatus, method of controlling same, and storage medium") describe a BLE-credential-exchange-then-camera-becomes-AP handshake matching what's observed elsewhere. **Assignee to Sony not independently confirmed from search alone — verify on Google Patents directly before citing these as Sony's own filings.** No patent found for the GPS/location-linkage BLE protocol specifically. | Low-medium, pending direct assignee confirmation. |

**Bottom line:** no official Android route. The realistic signal comes from
reverse-engineered BLE/Wi-Fi behavior documented across several
independent open-source Android projects (next section), which is strong
evidence the *camera itself* is reachable this way — just not through any
channel Sony has published for third parties.

## 3. Existing open-source repositories worth evaluating

All of the below are Sony Alpha-specific and (where stated) Android-native
— this is the strongest and most directly relevant prior art found.
License and activity details below are from a direct second-pass check of
each repo (not secondhand summaries) — see the per-repo verification notes;
where a detail couldn't be pinned down, it's marked so and should be
re-checked before being relied on in code.

| Project | What it does | Platform | License | Relevance |
|---|---|---|---|---|
| [`Staacks/alpharemote`](https://github.com/Staacks/alpharemote) ("α-Remote") | BLE remote shutter control for Sony Alpha cameras | Android 12+, native | **GPL-3.0, confirmed** (verbatim GPLv3 text in LICENSE) | **Confirmed active** (last commit 2026-12-05). **README explicitly lists ILCE-6700 (α6700) as a confirmed-working model**, alongside 6100/6400/6600, several α7/α9 bodies, ZV-E10. Uses Android `CompanionDeviceManager` so the OS handles start/stop without the app holding an active BLE scan — worth adopting as our own pairing pattern. Direct reference/dependency candidate for BLE pairing + shutter trigger. |
| [`Saschl/alpha-gps`](https://github.com/Saschl/alpha-gps) (package `com.saschl.cameragps`, "Alpha GPS") | BLE geotagging ("Location Linking"); Wi-Fi remote control, live view, remote capture, and photo browsing/download (marked experimental) | **Kotlin Multiplatform** — `sharednew/` common Kotlin (camera protocol logic), `app/` Android, `iosApp/` iOS | **GPL-3.0, confirmed** (verbatim text in LICENSE) | **The single most important piece of prior art found.** Extremely active (commits as recent as the day before this research). Maintainer has tested the Wi-Fi remote-control path **against a real α6700**: BLE bootstrap → camera opens its own Wi-Fi AP (`DIRECT-A6700` SSID observed) → PTP/IP command+event sockets → Sony's connect handshake → live view HTTP stream → remote capture, with a logged confirmed capture (Sony `0xc206` event) dated 2026-09-22. Already implements the brief's own two-stage ARW preview extraction (`SonyArwPreview.kt`) and already vendors `libheif`+`libde265` as git submodules to solve Sony's 10-bit HIF decode problem (§4). Protocol knowledge is attributed to decompiling Sony's own APK's BLE/PTP-IP client code, cross-checked against real hardware — the same kind of work this project's own Phase 1 needs to do. BLE geotagging/shutter is shipped/stable; Wi-Fi liveview/capture/browsing is explicitly marked experimental with some "needs α6700 hardware test" notes still open (e.g. disconnect/reconnect, autofocus-interval requirement). Credits `anoulis/sony_camera_bluetooth_external_gps` (original BLE-GPS protocol) and a now-deprecated `mlapaglia/AlphaSync` directly in its own README. **This repo should be read in full, and built on or depended on where practical, before writing any new BLE/Wi-Fi code from scratch.** |
| [`watsonmw/alphawire`](https://github.com/watsonmw/alphawire) | Sony Alpha protocol library, **USB only** (not BLE) — live view streaming, tethered capture | Portable C | **MIT, confirmed** | GPL-3.0-compatible. Claims compatibility with "both pre-2020 and post-2020 Alpha cameras" generically; α6700 not named specifically. Active (commit same day as this research). Candidate for a JNI layer if USB-C support is pursued (Phase 6). |
| [`anoulis/sony_camera_bluetooth_external_gps`](https://github.com/anoulis/sony_camera_bluetooth_external_gps) | Reverse-engineered BLE location-linkage protocol (Python) | Desktop/Python reference | Not yet re-verified by this project (license not checked) | The source `Saschl/alpha-gps` itself credits for "getting the BLE protocol right" — read its source directly for the GATT/characteristic layout before implementing |
| [`finfinack/AlphaLoc`](https://github.com/finfinack/AlphaLoc) | BLE location-linkage, implemented for ESP32 (documents Sony's base BLE service UUIDs) | Embedded (ESP32), not Android | Not yet re-verified by this project (license not checked) | Active (commit same day). Second independent cross-check for the same BLE protocol. |
| [`dakmh/camlib`](https://github.com/dakmh/camlib) | PTP/PTP-IP client library with working Android/Linux/Windows backends | C99, portable | Not yet re-verified (check LICENSE directly) | **Confirmed stale** (last commit 2023-10-27) and its own README checklist explicitly shows **`[ ] Sony support` unchecked** — Sony is an acknowledged, unimplemented gap here, not a working feature. Low priority relative to `alpha-gps`. |
| [`petabyt/fudge`](https://github.com/petabyt/fudge) | Android app, actively maintained (commit within days of this research) | Android | Not yet re-verified | README confirms it targets **Fujifilm** cameras ("and various other cameras and devices" generically) via `libfuji` — **no Sony-specific support claimed.** Architecture-pattern reference only. |
| [`petabyt/libpict`](https://github.com/petabyt/libpict) | PTP/IP library, confirmed tested on Android (also Win/Linux/macOS/iOS) | C, Android-tested | Not yet re-verified | Confirmed to implement Canon/EOS vendor functionality and extensive Fujifilm support — **no Sony vendor-extension claim.** Very active (commit same day as this research) but README states no stable release yet. |
| [`jakkuh/sony-alpha-python`](https://github.com/jakkuh/sony-alpha-python) | Python client over Sony's PTP-IP "Camera Control" protocol; built for driving an FX30 from a Raspberry Pi | Python (not Android) | Not yet checked | **Explicitly names FX30 and the α6700** as targets, requiring the camera's on-device "Remote Shoot Function" plus username/password. Incomplete per its own description, but concrete evidence that PTP-IP control works on this exact camera through a channel separate from (or possibly overlapping with) what `alpha-gps` uses — worth testing both against real hardware to see if they're the same session type. |
| [`gkoh/furble`](https://github.com/gkoh/furble), [`petabyt/vcam`](https://github.com/petabyt/vcam) | BLE-remote and PTP-responder projects, embedded-focused | Embedded (not Android) | Not yet checked | Secondary cross-references only; `vcam`'s own roadmap lists Sony as an unimplemented/unchecked item, so it adds little beyond `alpha-gps`/`alpharemote`. |
| [`ma1co/Sony-PMCA-RE`](https://github.com/ma1co/Sony-PMCA-RE) | Sideloads custom apps onto Sony's old PlayMemories Camera Apps Android subsystem; firmware dumping | USB tool | MIT (confirmed, `master/LICENSE.txt`) | **Not applicable to the α6700** — stale (last commit 2022-08-18), and the α6700 doesn't have the PlayMemories Camera Apps subsystem at all (Sony removed it after the ~2012–2017 generation this targets); historical background only |
| [`masterflai/pmca-re-reloaded`](https://github.com/masterflai/pmca-re-reloaded) ("PMCA-RE RELOADED") | Rust/Tauri desktop toolkit (Win/macOS/Linux) for Sony camera backup, settings tweaks, firmware, LUTs, apps — over USB, not BLE/Wi-Fi | Desktop (not Android) | MIT (confirmed, `LICENSE.txt`) | Actively maintained (commit on the same day as this research), genuinely useful as a *standalone* desktop tool, but **not relevant to this project's Android/BLE/Wi-Fi scope** — checked directly: its own compatibility table says "newer Sony cameras" (2018+, which covers the α6700's generation) only get camera-info reading + some settings tweaks over USB service mode, no app/firmware support, and the α6700 isn't named anywhere in its docs or changelog. Not pursued further for this app. |
| `libgphoto2` / `gphoto2` | General camera PTP/MTP driver library | Cross-platform, LGPL | LGPL (GPL-3.0 compatible) | **α6700 support unconfirmed** — the project's own docs say its camera list is stale; needs a direct `gphoto2 --auto-detect` test against real hardware, not an assumption from the list |
| `enlight3d/SonyArwView` | Windows shell extension: extracts the embedded JPEG preview from `.ARW` via TIFF/IFD tag walking, no RAW decode | Windows (C++/WIC/MSIX) | **No LICENSE file — all rights reserved**, code must not be reused | Not Android, not reusable as code — but its documented *technique* (walk IFD0→IFD1→SubIFDs, collect `JPEGInterchangeFormat` tags 0x0201/0x0202, validate by SOF dimensions, fall back to a `FFD8…FFD9` marker scan) is a standard, non-proprietary RAW-container technique, proven 17/17 on real α7 V files, and directly informs this project's own Stage-1 ARW preview extractor (§4) |

**Action items for whoever picks this up next** (see `HANDOFF.md` for
full detail): re-verify each "not yet verified" license/activity cell
against the repo's actual LICENSE file and commit history before writing
any code that depends on or adapts from it, and read `anoulis`'s and
`AlphaLoc`'s actual source (not just their README claims) before
implementing the BLE location-linkage flow.

## 4. HIF and ARW decoding strategy

**ARW (RAW):**
- **LibRaw**, dual-licensed **LGPL-2.1 / CDDL-1.0**, is LGPL-compatible with
  a GPL-3.0 Android app when linked as a shared/dynamic native library
  (standard LGPL linking exception). Confirmed still dual-licensed as of
  the current release (copyright line spans through the current year).
- LibRaw supports Sony's lossless-compressed ARW 4.0 format (introduced
  with the α1, used across subsequent bodies) at a general level; no
  changelog line names the α6700 specifically — treat as "should work,
  unverified for this exact body" until tested against a real α6700 ARW
  file.
- **Building LibRaw for Android is not a solved, turnkey problem.** A
  community Android port exists but looks stale (an open forum thread asks
  whether it'll be updated). Plan for doing the NDK/CMake integration
  directly from upstream LibRaw, and budget time for libc-portability
  snags (e.g., missing `swab` symbol under NDK has been reported as a known
  class of issue).
- Stock Android (`ImageDecoder`, API 30+) does **not** decode ARW at all.
  It does support DNG "via the DNG SDK" as a platform feature — this opens
  an *optional* fallback shape (ARW→DNG conversion, e.g., via LibRaw's own
  output or a DNG-writing step) but doesn't remove the need to parse ARW in
  the first place, so it's a secondary path, not a replacement for LibRaw.
- **Stage 1 (fast preview)**: implement a clean-room TIFF/IFD tag walker in
  Kotlin — walk the IFD chain, find the largest valid
  `JPEGInterchangeFormat`/`JPEGInterchangeFormatLength` (tags `0x0201`/
  `0x0202`) entry, hand the bytes to Android's built-in JPEG decoder. This
  is the same technique `SonyArwView` proved reliable (17/17 real files) —
  reimplemented from scratch (no code reuse; that project has no license
  permitting reuse anyway, and the technique itself is a standard,
  non-proprietary TIFF-container approach), as a small, dependency-free
  first pass before LibRaw is even needed.
- **Stage 2 (full decode)**: LibRaw via JNI, replacing the Stage-1 preview
  once ready, per the brief's own two-stage design.

**HIF (HEIF):**
- Confirmed: Sony's `.HIF` is their HEIF/HEIC still-image format, and —
  this is the important, documented limitation — **Sony's own support
  pages state some Sony HEIF output is 10-bit, and most smartphones only
  decode 8-bit HEIF.** Sony's own stated workaround is desktop-side
  conversion (Imaging Edge Desktop / their HEIF Converter); they don't
  claim a phone-side fix exists. Corroborated by real user reports
  (an October 2025 Adobe Bridge community thread specifically about α6700
  `.HIF` files, and an independent photography-blog writeup).
- Android's own platform HEIF support exists from API 29 (Android 10)
  onward (`source.android.com`), so devices below that have no native path
  regardless of the bit-depth issue.
- **Project decision, matching the brief's own "document limitations, don't
  fabricate support" instruction**: treat Sony's 10-bit `.HIF` as a format
  the app should attempt via the platform decoder, but must gracefully
  degrade to "preview unavailable / may not render on this device" rather
  than claim guaranteed full-quality display. This should be surfaced in
  the UI, not hidden.

**XAVC video (for the media-viewer component, not covered by the embedded
app brief section 4 but noted here since it's adjacent):**
- ExoPlayer/Media3 plays the MP4 container but defers *all* codec-level
  decode support to the device's own `MediaCodec` list — Media3 doesn't
  add HEVC/XAVC decode capability beyond what the phone's hardware
  provides.
- No source found specifically confirming or denying "XAVC HS" / "XAVC S-I"
  compatibility by name. Real-world reports exist (Jellyfin forum, a Mozilla
  bugzilla entry) of players incorrectly assuming HEVC Main10 hardware
  decode is universally available when it isn't — a believable risk for
  10-bit S-Log3 XAVC HS footage specifically on older/budget Android
  devices. Treat as **untested** until real α6700 clips are played on a
  range of real devices; do not claim universal compatibility (this matches
  the brief's own instruction in §9).

## 5. Android background connectivity strategy

- As of Android 14 (API 34)+, every foreground service **must** declare a
  `foregroundServiceType`. For "maintain a BLE/Wi-Fi connection to a paired
  camera," the correct type is **`connectedDevice`**
  (`FOREGROUND_SERVICE_CONNECTED_DEVICE`).
- For large transfers, **do not** rely on an unbounded `dataSync`
  foreground service: for apps targeting API 35+ (Android 15), `dataSync`
  and `mediaProcessing` foreground services are capped at a **combined
  6 hours per rolling 24-hour period**; once exhausted, the app can't start
  another until it's brought to the foreground again. Google's own guidance
  for this kind of work is **WorkManager** / user-initiated data transfer
  jobs instead. Also: apps targeting Android 15+ cannot launch a `dataSync`
  foreground service from `BOOT_COMPLETED`.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` still exists but Google Play
  restricts which app categories may declare it; a general
  battery-optimization settings deep-link to the user is the safer default
  path rather than requesting the permission outright. Separately, a Google
  Play policy taking effect **March 1, 2026** adds Play Store warning
  labels for apps with excessive wake-lock/battery drain — relevant to how
  aggressively this app should hold a background connection open.
- OEM background-process killing (Xiaomi/MIUI, Samsung, etc. — tracked
  historically by `dontkillmyapp.com`) is a real, long-standing problem;
  this project could not confirm the tracking site is still actively
  maintained as of now (most concrete coverage found dates 2019–2021) —
  re-check the repo's own commit history before citing it as a currently
  maintained resource in user-facing help text.
- `BLUETOOTH_CONNECT` (API 31+) is required for GATT operations on an
  already-paired device. Background BLE GATT connections are subject to the
  same background-start restrictions as everything else (Android 10+ for
  activities, Android 12+ for foreground services); Google's documented
  workarounds are a `connectedDevice`-type foreground service, or
  `CompanionDeviceService` with the appropriate background-run permission.
- **Design implication**: the persistent-connection foreground service
  (type `connectedDevice`) is legitimate and well-supported. File transfer
  should be designed from day one around WorkManager-driven chunked/
  resumable work, not "just keep the FGS alive until the transfer
  finishes" — that pattern will hit the Android 15+ time cap.

## 6. Proposed application architecture

Matches the brief's suggested module list (§4 of the brief), with the
camera layer kept strictly behind interfaces so a second camera vendor
could be added later without touching `app`, `feature-*`, or `core-media`:

```
app
core-common          (shared utilities, no Android framework deps where avoidable)
core-database         (Room)
core-preferences       (DataStore)
core-network          (shared HTTP/BLE plumbing, not vendor-specific)
core-camera           (vendor-agnostic interfaces: discovery, connection,
                       commands, live view, file browsing, transfer)
camera-sony           (Sony-specific implementation of core-camera's
                       interfaces; BLE pairing/location-link, Wi-Fi
                       session, command set, liveview decode — the only
                       module allowed to know Sony protocol details)
core-media
media-image           (JPEG/HEIF/PNG/WebP via platform decoders)
media-raw             (ARW Stage-1 TIFF/IFD preview extractor + LibRaw JNI
                       Stage-2 full decode)
media-video           (Media3/ExoPlayer wrapper)
feature-onboarding
feature-home
feature-monitor
feature-import
feature-library
feature-settings
```

Rationale for the one addition vs. the brief's literal list: splitting
`media-raw`'s "Stage 1 / Stage 2" explicitly inside the module (not as two
modules) keeps the two-stage pipeline (brief §7) as one coherent unit with
a single public API (`RawPreviewLoader` → fast bitmap, then
`RawFullDecoder` → final bitmap), rather than leaking the staging detail
into callers.

`core-camera`'s interfaces, at minimum:
- `CameraDiscovery` (BLE scan/pair)
- `CameraConnection` (Wi-Fi session lifecycle, reconnect, state)
- `CameraCommands` (settings get/set, reflecting actual camera state —
  never simulated locally, per the brief's explicit instruction)
- `CameraLiveView` (frame stream)
- `CameraFileBrowser` (list/thumbnail/transfer)

A `camera-simulator` module (or a fake implementation behind the same
interfaces, per `CONTRIBUTING.md`'s testing section) lets UI and non-camera
logic be developed and unit-tested without hardware, while being clearly
and permanently distinguished from real hardware behavior in the UI, per
the brief's explicit instruction not to blur simulated vs. real behavior.

## 7. Third-party dependency and licensing analysis

See `THIRD_PARTY_LICENSES.md` for the running record. Summary of the
licensing-relevant decisions from this research pass:

| Dependency | License | GPL-3.0 compatible? | Notes |
|---|---|---|---|
| AndroidX, Jetpack Compose, Material 3, Hilt, Room, DataStore, Media3 | Apache-2.0 | Yes | Standard Android stack, no concerns |
| LibRaw | LGPL-2.1 / CDDL-1.0 (dual) | Yes, as a dynamically-linked native library | Not a turnkey Android build — see §4 |
| `Staacks/alpharemote` | **GPL-3.0, confirmed** | Yes, same license | Confirmed α6700-working BLE shutter reference/dependency |
| `Saschl/alpha-gps` | **GPL-3.0, confirmed** | Yes, same license | **Primary candidate to build on** — confirmed α6700-tested BLE+Wi-Fi+PTP/IP+ARW+HIF code, same license as this project |
| `watsonmw/alphawire` | **MIT, confirmed** | Yes | Candidate for USB-C protocol layer (Phase 6) |
| `anoulis/sony_camera_bluetooth_external_gps`, `finfinack/AlphaLoc`, `dakmh/camlib`, `petabyt/libpict`, `petabyt/fudge` | **Unverified** | Unknown until checked | Do not adapt code from these until their actual license is confirmed; `camlib` explicitly has no Sony support yet, `fudge`/`libpict` target Fujifilm/Canon, not Sony |
| `ma1co/Sony-PMCA-RE` | **MIT, confirmed** | Yes, but N/A — doesn't apply to this camera generation | Historical reference only |
| `masterflai/pmca-re-reloaded` | **MIT, confirmed** | Yes, but out of scope — desktop USB tool, different problem domain | Not pursued for this app |
| `libgphoto2` | LGPL | Yes | α6700 support itself unconfirmed |
| `enlight3d/SonyArwView` | **None (all rights reserved)** | No — do not reuse code | Technique only, reimplemented clean-room |
| Adobe DNG SDK (if pursued as a fallback path) | Proprietary Adobe license, not yet reviewed | **Unverified** | Review Adobe's actual SDK license terms before any use; do not assume compatibility |

## 8. Phase 1 implementation plan

Goal (unchanged from the brief): a minimal Android app that discovers an
α6700, pairs over BLE, establishes the Wi-Fi connection, shows connection
state, executes at least one verified command, survives a dropped
connection, and reconnects to a previously paired camera. Do not proceed to
Phase 2 until this works reliably on physical hardware.

**This plan was revised mid-Phase-0** after finding `Saschl/alpha-gps`
(GPL-3.0, Kotlin Multiplatform, already proven against a real α6700 for BLE
pairing → Wi-Fi AP → PTP/IP → live view/capture). That find changes Phase 1
from "reimplement a protocol from zero" to "study, and where practical
build on, already-working same-licensed code" — considerably lower risk
than the original plan.

**One decision this document deliberately leaves open**: Sony's "Camera
Remote Command" toolkit (§2) is a real, officially-documented,
OS-independent PTP-IP path — but it requires submitting an application and
accepting a license agreement whose terms haven't been reviewed, and Sony
flags possible PTP2 command deprecation from 2027. Applying for it would
trade reverse-engineering risk for licensing/commercial terms and an
unknown approval timeline, and might not even cover the features
(BLE pairing, location-linking) that are specifically reverse-engineered
territory regardless. This is a project-owner decision, not something to
resolve by default — whoever starts Phase 1 should either get an explicit
answer from the project owner on whether to pursue that application in
parallel, or proceed on the reverse-engineering path alone and revisit if
it stalls.

Concrete steps, in order:

1. **Unblock research inputs** (see `HANDOFF.md`): get the Creators' App
   APK and a physical α6700 (or at minimum a willing tester with one)
   attached to the working environment. This is now the *secondary* source
   of protocol truth, not the primary one — `alpha-gps` already did a large
   part of this work and documents its own evidence trail
   (`wifi-remote-protocol-evidence.md`, `wifi-remote-control-plan.md`).
2. **Read `Saschl/alpha-gps` in full** — its `sharednew/` common Kotlin
   camera-protocol code, its two evidence/plan markdown docs, and its
   credited sources (`anoulis/sony_camera_bluetooth_external_gps`,
   deprecated `mlapaglia/AlphaSync`). Decide, under GPL-3.0 (same license,
   so legally straightforward either way): depend on it as a library,
   fork/vendor the relevant modules, or treat it as a detailed reference
   and write our own code against the same protocol understanding. This
   decision belongs to whoever implements Phase 1, not to this research
   document — but it should be a deliberate choice, not a default.
3. **Decompile/traffic-capture the Creators' App APK** for interoperability
   understanding only (no code copying — `CONTRIBUTING.md`): fill in
   whatever `alpha-gps` hasn't already solved, and cross-check its BLE
   service/characteristic UUIDs and Wi-Fi handshake against the APK
   directly, since protocol behavior can drift across firmware versions.
4. **Scaffold the module tree** from §6 — `app`, `core-camera`,
   `camera-sony` at minimum; everything else can be stubbed.
5. **Implement `CameraDiscovery`/BLE pairing** in `camera-sony`, using
   `Staacks/alpharemote`'s `CompanionDeviceManager`-based approach (same
   license, confirmed α6700-working) for the pairing/background-scan
   pattern, and `alpha-gps`'s BLE→Wi-Fi-AP bootstrap for the handoff into
   a Wi-Fi session.
6. **Implement the Wi-Fi/PTP-IP session handshake** and exactly one
   verified command (shutter trigger — matching both `alpharemote`'s and
   `alpha-gps`'s proven scope) against the real camera — prove the full
   round-trip before adding any more commands.
7. **Implement reconnection and dropped-connection handling** using the
   `connectedDevice` foreground-service pattern from §5. `alpha-gps`'s own
   open TODOs flag disconnect/reconnect as an area it hasn't fully solved
   on real hardware — don't assume this is free just because the happy
   path works.
8. **Document everything confirmed and everything that failed** in
   `CAMERA_COMPATIBILITY.md`, with firmware version and date, before
   calling Phase 1 done.

Do not add Phase 2+ scope (media viewer, importing, monitoring UI) inside
Phase 1 work — those are separate phases with their own gates.

---

## 9. Findings from studying the Creators' App

Studied on 2026-12-22: version 3.6.2 (build 362611200), package
`jp.co.sony.ips.portalapp`, decompiled with jadx 1.5.5. SHA-256 of the file:
`81f7f53ab5dd9c870e65738b53bbd13cd2739163f8886f2c33f6f11529e26719`.

This section describes behaviour in our own words, for interoperability. No
Sony code is included in this repository. Sources are marked **S** (seen in
Sony's app) and **A** (seen in `Saschl/alpha-gps`, commit `f44c2cb`).
§11 lists what this project has since confirmed on a real camera.

### Overall shape

The app's screens are largely Flutter; the camera communication is ordinary
Android code. Two foreground services of type `connectedDevice` keep the
Bluetooth and Wi-Fi connections alive. The Flutter (Dart) part was not studied.

Connection order: find over Bluetooth → pair → ask the camera to start its
own Wi-Fi → read that network's name and password over Bluetooth → join it →
open a PTP/IP session. This settles two Phase 0 unknowns at research level:
the app does use PTP/IP, and it has its own file-listing and transfer
operations.

### Bluetooth advertisement (S)

Manufacturer data with company ID `0x012D`. After the ID: `03 00` marks a
camera; two bytes further on is a two-character model code; then three-byte
records of tag plus flags.

| Tag | Flags |
|---|---|
| `0x21` | `0x80` wireless power-on enabled, `0x40` camera on, `0x20`/`0x10` Wi-Fi handover supported/enabled |
| `0x22` | `0x80`/`0x40` pairing supported/open, `0x20`/`0x10` location supported/enabled |
| `0x23` | `0x80` remote control supported, `0x10` image transfer supported, `0x02` push transfer supported |

### Bluetooth services (S)

Service UUIDs follow `8000XX00-XX00-FFFF-FFFF-FFFFFFFFFFFF`: `EE` pairing,
`CC` camera control, `DD` location, `BB` a further data channel.
Characteristics are 16-bit IDs. Those that matter for Wi-Fi (S and A agree):

| ID | Use |
|---|---|
| `CC08` | Write `01` to start the camera's Wi-Fi |
| `CC09` | Status records: length, two-byte type, data. Type 1 holds state (0 off, 1 starting, 2 on, 3 stopping) and error (5 = no memory card) |
| `CC06`, `CC07` | Network name, password: three-byte header, then ASCII |
| `CC0C` | Optional access-point address, ASCII |

For pairing, Sony's app either uses a pairing request on `EE01` or Android's
standard bonding, depending on the phone. `alpha-gps` uses only standard
bonding, and so does this project.

### PTP/IP session (S and A agree)

TCP port 15740 with standard PTP/IP framing: a command connection, then an
event connection. The camera may send probes, which must be answered. Order:

1. `0x1001` read the supported operations.
2. `0x923A` read two description files, giving the server version and
   preview address.
3. Server version 4 or later: `0x9210 (1, 2)`, a combined
   shooting-and-transfer session. Otherwise `0x1002 (1)`. The α6700 reports
   4.00 (A).
4. `0x9201` with 1, then 2.
5. `0x9216` vendor version. The α6700 reports 310 (A). From 310 on, control
   and property operations take an extra parameter of 1.
6. `0x9202 (300)` read the supported properties and controls.
7. `0x9201` with 3. The camera now accepts remote control.

### Commands

- **Shutter (S and A):** operation `0x9207`; value 2 presses, 1 releases.
  Half-press is `0xD2C1`, full press `0xD2C2`. Both must always be released.
  Event `0xC206` confirms a photo. Without it the outcome is unknown, so the
  command must never be repeated automatically.
- **Live view (A):** control `0xD313` starts the preview, which is then read
  over HTTP. Frames are JPEG behind a 16-byte offset table, 640×424 on the
  α6700.
- **Wi-Fi off (A):** `0xD308` or `0xD2E8`, when the matching property allows.
- **Touch focus (S):** control `0xD2E4` with a 32-bit value: column (0–639) in
  the upper half, row (0–479) in the lower half, whatever the picture's shape.
  `0xD2E5` cancels. Property `0xD284` says whether it is available, and
  `0xD213` reports the result (2 or 6 focused, 3 or 7 failed, 5 searching).
- **Settings (S):** operation `0x9205` writes a property using that property's
  own size. `0x9209 (0)` lists every property with its allowed values and
  `0x9209 (1)` only those that changed, which event `0xC203` announces.
- **Exposure mode (S):** property `0x500E` is 32 bits. The lower half names the
  mode and the upper half its family, so aperture priority is `0x00020003`.
  It is only writable while property `0xD25A` is 1 (phone decides) instead of 0
  (camera's dial decides). This app sets it back to 0 when it disconnects.
- **Video (S):** control `0xD2C8` is the record button; property `0xD21D`
  reads 1 while recording.
- **GPS tagging (S and A):** over Bluetooth, independent of Wi-Fi. Write 1 to
  `DD30` and `DD31`, read `DD21` (bit 1 of byte 4 asks for the time zone), then
  write the position to `DD11` every few seconds. Write 0 to both when done.
  The message is 91 bytes, or 95 with the time zone, and is big-endian.
- **File import (S and A):** `0x923B (slot)` lists capture dates in local time.
  `0x923C (time low, time high, count, slot, 1)` lists shots from a time on.
  `0x923D (ID low, ID high, offset low, offset high, length)` returns original
  bytes. `0x923E (ID low, ID high, 1)` returns a thumbnail. A file ID is the
  slot, file type and content number combined. Property `0xD1D4` is 1 when the
  card can be listed.

### Open questions

- **SSH tunnel.** For some cameras Sony's app reads SSH login details from
  `CC17` and tunnels every connection through SSH. We do not know whether the
  α6700 ever requires this. `alpha-gps` works without it. If a camera joins
  Wi-Fi but refuses port 15740, look here first.
- Whether the camera keeps its Wi-Fi on if Bluetooth drops mid-session. This
  project keeps the Bluetooth link open to be safe.

## 10. What was built

| Module | Contents |
|---|---|
| `core-camera` | Camera-neutral interfaces, connection states, reconnection policy. No Android code. |
| `camera-sony` | Everything Sony-specific: discovery, pairing, Wi-Fi, PTP/IP, live view, control, import |
| `media` | Opens HIF, ARW and ordinary photos |
| `gimbal-dji` | Turns a DJI RS 4 Mini over Bluetooth |
| `app` | Material 3 interface, monitoring tools, import queue, photo storage, foreground service |

Differences from the plan in §6 and §8:

- **Minimum Android 12 (API 31)**, not 10. It has Bluetooth permissions that
  do not require location access, and Material You colours.
- **No Hilt or Room yet.** There are too few objects and no data to query.
- **A `media` module** opens photos. It replaces the planned `media-raw`.
- **Protocol code was written from the descriptions above**, not copied from
  `alpha-gps`, although its licence would allow that.

Wi-Fi details are never stored or logged. The preview address supplied by the
camera is only used if it points back at the camera.

Tests run on a computer against a scripted camera server. They check our
reading of the protocol, not real camera behaviour.

## 11. Confirmed on real devices

2026-12-22, Samsung Galaxy S25 Ultra (Android 17) with the project owner's
Sony camera, app version 0.1.0:

- Bluetooth discovery, joining the camera's Wi-Fi and opening a session all
  worked on the first attempt, about ten seconds from tap to connected. No SSH
  tunnel was needed.
- Live view ran at roughly 10 to 20 frames per second.
- The shutter fired. The camera had no memory card, so no photo was saved and
  no capture event arrived.

Same phone, photo decoding, with one HIF and one ARW from the project owner:

- **Android cannot open Sony's HIF files.** They hold 10-bit 4:2:2 HEVC in a
  grid of four tiles. `ImageDecoder` reads the size and then fails, even on
  this 2025 flagship. This confirms the risk described in §4.
- libheif 1.23.7 with libde265 1.1.3 opens them: 6192×4128 in about 0.65 s.
- Each HIF also holds a 1616×1080 and a 320×212 copy, which open in about 80 ms
  and 8 ms. Sony stores these padded to 1664×1088 and 320×256 but declares the
  smaller size, which libheif rejects. `heif_jni.cpp` corrects the declared
  size and crops the padding.
- The ARW holds three JPEGs, one at the full 6192×4128, so a sharp preview
  needs no RAW decoding. They are stored unrotated.
- GPS tagging: the project owner confirmed that positions sent by the app are
  written into photos (app version 0.5.0).

### Live view metadata (S)

Each live view frame carries what the camera draws on its own screen. After a
version and focus lock header come the tilt sensor (status, then degrees for
three axes), the focus range, and lists of focus, face and tracking boxes. A
list starts with the size of its grid. A box has a type, a status (2 is
focused), and its centre, height and width on that grid. Of the tilt axes,
`x` is roll: near 0 when level, -92 held upright and 180 upside down on a real
camera. `y` or `z` reads 32767 when it does not apply.

### Setup over Bluetooth and LUTs (S)

- Clock: write to `CC13`, answer on `CC0E` with setting 4. **Confirmed.**
- Wi-Fi band: read `CCAB`, write `CCAC`, answer with setting 16. **Confirmed once;
  refused while the camera's Wi-Fi is on or starting.**
- Networks: name, password, security, addressing and priority to `CC73`-`CC77`,
  start with `CC72`, answer on `CC71`. Not tested.
- LUTs: upload with `0x921A`, store with `0x921B`, result in event `0xC214`. Slots
  are the values of `0xD03C`. Names come from `0x9215` with 0 for all lists: an
  offset, then at that offset the number of lists, then each list.

## 12. DJI RS 4 Mini over Bluetooth

DJI does not document this. The description comes from two independent projects
that tested it on an RS 4 Mini:
[rs4-remote](https://github.com/jonaskroedel/rs4-remote) (GPL-3.0) and
[rs4-mini-kit](https://github.com/dimpy123/rs4-mini-kit) (no licence, so only
its published facts were used). The code here was written for this project.
**Confirmed on an RS 4 Mini by this project:** connecting, turning, and following
what the camera focuses on.

- Service `FFF0`: write to `FFF5`, subscribe to `FFF4`. The gimbal accepts one
  app at a time. The other projects had to pair it first. On Android it accepted
  the subscription and moved without pairing.
- Messages use DJI's DUML format: `55`, length, a checksum, source, target,
  sequence, type, command set, command, payload, and a second checksum.
- Moving: target `04`, command `04/01`, about 15 times a second. The payload is
  tilt, roll and pan as 16-bit stick positions from 364 to 1684, with 1024 as
  the middle, followed by `00 00 02`. Full speed is about 32 degrees a second.
- Centring: command `04/4C` with `FE 01`. The reply is `00` when accepted.
- Push mode: `04/0F` three times with `14 01 xx`, `15 01 xx`, `16 01 00`, where xx
  is 1 for on. Exact moves: `04/14` with pan, roll and tilt in tenths of a degree,
  `05`, and the time in tenths of a second. Both confirmed by rs4-remote.
- **Sleep and wake:** `04/0F` with `23 01 01` to sleep and `23 01 00` to wake. The
  gimbal answers `00` followed by the same bytes. `04/27` arrives several times a
  second, and the lowest bit of its fifth byte is 1 while it sleeps. Recorded from
  DJI's app on an RS 4 Mini, three times each. An axis error puts it to sleep too:
  the fifth byte is then `21`, and the same wake command clears it.
- **Motor calibration:** `04/6A` with `00 01 01`. The gimbal then sends `04/6E` every
  few seconds with the percentage as its fourth byte, up to 100 after 27 seconds.
- **Battery:** `0D/02` arrives about once a second without asking. It holds the
  voltage in millivolts after the first byte, and the percentage as byte 21.
- **Track with key points,** recorded but not built yet. `04/62` starting with `0A`
  and the number of points runs a route. Each point is five 16-bit numbers: one
  that may be the speed (430 in all runs), 20, roll, tilt and pan in tenths of a
  degree. The same with `02` goes to the first point, and `06` stops. `04/6B`
  with `00 00 01 62` asks for progress every four seconds. What the first number
  does has to be seen in a recording with different speeds before this is built.
- Settings seen in the same recording, whose names are still unknown: `41` and
  `42` hold three 2-bit values, one per axis, from 0 to 3. `96` is a switch. `04`,
  `05` and `0D` are 16-bit numbers. `04/10` with a key reads a setting back.
- Angles: `04/05` about once a second, starting with three 16-bit numbers in
  tenths of a degree: 1800 minus tilt, roll, pan. The app uses them to notice
  when the gimbal is told to turn but stays still.
- A focus point can be fixed in the picture. Turning never brings it closer, so
  following it would turn forever. The app stops when a point has not moved at
  all during a second of turning.

The app steers with speeds, not positions, so an error can only cause a slow
turn. It stops within half a second if live view, the subject or the app stops
responding, and it never searches for a lost subject.

## 13. GoPro

HERO9 and newer are built from the published Open GoPro description
(`gopro/OpenGoPro`, MIT). **Never tried with a camera.** Only facts were used, no code.

- Bluetooth service `FEA6`. Messages are cut into packets of 20 bytes, see
  `GoProMessages.kt`. `17 01 01` starts the camera's Wi-Fi, whose name and password
  are read from `b5f90002` and `b5f90003`. `5B 01 42` every three seconds keeps it
  awake. `32` followed by numbers of settings asks which values they accept.
- Everything else is HTTP on `10.5.5.9:8080`: state, settings, mode, shutter, media
  list, thumbnails and files.
- The preview is H.264 in an MPEG transport stream over UDP port 8554.
  `TransportStream` takes the pictures out and `PreviewStream` decodes them. Older
  cameras stop sending unless they get `_GPHD_:0:0:2:0.000000` every 2.5 seconds.
- **HERO5 to HERO8** use the older `gpControl` interface. The Bluetooth part is the
  same. `/gp/gpControl` returns a description of every setting with names, values and
  impossible combinations, so `ClassicGoPro` only maps their names to places in the
  app. The number `5B`, which keeps new cameras awake, is the status light there and
  must not be sent. Facts from `KonradIT/goprowifihack` (Apache-2.0).
- The project owner has a **HERO7 Black**. Seen on it on 2026-12-23: pairing and joining
  its Wi-Fi work; `:8080/gopro/version` answers 404; `gpControl` lets every request
  wait without an answer until `command/wireless/pair/complete` was sent, and answers
  at once afterwards; the media list always works. Its rules for impossible
  combinations come in three forms, see `ClassicGoPro.condition`.
