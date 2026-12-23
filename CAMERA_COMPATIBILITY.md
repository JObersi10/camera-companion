# Camera Compatibility

This file documents which camera models and firmware versions have actually
been **tested**, as distinct from which are merely *targeted* or *claimed*
to work by Sony or by third-party prior art. If a row has no test date, it
has not been tested by this project — treat any behavior described for it
as a research-stage hypothesis, not a guarantee.

## Primary target

| Model | ILCE-6700 (α6700) |
|---|---|
| Status | **Partly tested.** A real Sony camera connected, showed live view and fired its shutter on 2026-12-22 (`TECHNICAL_RESEARCH.md` §11). Its exact model and firmware still need to be recorded here. |
| Firmware tested | — |
| What's confirmed at the *research* level (not yet re-verified in code) | Listed on Sony's official Camera Remote SDK device list (added 2023-11-07; PC/desktop SDK only, no Android target — see `TECHNICAL_RESEARCH.md` §2). Records 10-bit `.HIF` HEIF stills per Sony's own support documentation, which most Android devices cannot natively decode (see `TECHNICAL_RESEARCH.md` §4). |
| What's explicitly unconfirmed | Whether our PTP/IP implementation works on it (Sony's app and `alpha-gps` both use PTP/IP, see `TECHNICAL_RESEARCH.md` §9); whether it ever needs the SSH tunnel; whether Sony's legacy Camera Remote API (SSDP/HTTP/JSON) is present on its firmware; exact BLE GATT layout for pairing/location-linkage (believed close to the α7/α6xxx-generation protocol reverse-engineered by third-party projects, but not confirmed against this specific body); XAVC HS 10-bit playback on arbitrary Android hardware decoders. |

## Models referenced by open-source prior art (not independently verified by this project's own code — this project has not yet run any code against a camera)

| Model / generation | Project | What it claims | Verification status |
|---|---|---|---|
| **ILCE-6700 (α6700) — our exact target** | `Staacks/alpharemote` | BLE remote shutter control. README explicitly lists α6700 as confirmed-working (also 6100/6400/6600, several α7/α9, ZV-E10). | Confirmed by that project's own README (GPL-3.0, last commit 2026-12-05); **not independently re-tested by this project** |
| **ILCE-6700 (α6700) — our exact target** | `Saschl/alpha-gps` | BLE bootstrap → camera's own Wi-Fi AP (`DIRECT-A6700` SSID observed) → PTP/IP sockets → Sony connect handshake → live view + remote capture; logged confirmed capture event (Sony `0xc206`) dated 2026-09-22. ARW preview extraction and HIF decode (via vendored libheif/libde265) also implemented. | **Tested by that project's own maintainer against a real α6700** (GPL-3.0, commits through 2026-12-21); Wi-Fi liveview/capture/browsing explicitly marked experimental by the project itself, with open "needs α6700 hardware test" items (disconnect/reconnect, AF-interval). **Not independently re-tested by this project.** |
| α6000 | `xbhatnag/Handicam` | Wi-Fi liveview, stills, zoom | Not independently verified by this project |
| α-series, generic | `watsonmw/alphawire` (MIT) | USB tethered capture + liveview, "pre- and post-2020 Alpha cameras" | α6700 not named specifically; not independently verified by this project |
| **ILCE-6700 (α6700) — our exact target** | `jakkuh/sony-alpha-python` | Explicitly names the α6700 (and FX30) as a working target over Sony's PTP-IP "Camera Control" protocol, using the camera's on-device "Remote Shoot Function" + username/password | Incomplete client per its own description; license not yet checked; **not independently verified by this project**, and not yet established whether this is the same session type `alpha-gps` drives or a separate one |
| α7 (older body) | SourceForge/libgphoto2 thread | Partial PC control | Not independently verified by this project |
| NEX/α/RX, 2012–2017 only | `ma1co/Sony-PMCA-RE` (MIT) | USB sideloading of custom PlayMemories Camera Apps | **Not applicable to the α6700** — that camera generation's PlayMemories Camera Apps subsystem doesn't exist on the α6700 at all |
| Newer Sony cameras generally (not α6700-specific) | `masterflai/pmca-re-reloaded` (MIT, desktop USB tool) | Camera-info reading + some settings-memory tweaks on "2018+" bodies; no app/firmware support for this camera generation | α6700 not named in its docs; out of scope for this project anyway (desktop USB tool, not Android/BLE/Wi-Fi) |

## How to add a row

When a camera is actually tested against this project's own code (simulator
doesn't count — see `CONTRIBUTING.md`), add a row with: model, firmware
version, date tested, connection method used, what worked, what didn't, and
a link to the test notes or PR. Don't upgrade a "research-level, unverified"
claim to "confirmed" without that test.
