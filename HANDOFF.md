# Handoff — read this first

An open-source Android companion for Sony cameras (main target: α6700).
This file says where things stand and what to do next. Details live in the
files it points to.

## Where things are

| Path | What it holds |
|---|---|
| `core-camera` | Camera-neutral interfaces, reconnection, resuming downloads, subject tracking. Plain Kotlin. |
| `camera-sony` | Bluetooth, Wi-Fi, PTP/IP, live view, settings, card access, GPS link |
| `gimbal-dji` | DJI Ronin gimbals over Bluetooth, tested with the RS 4 Mini |
| `media` | HIF decoding (libheif, C++), ARW previews, photo details |
| `app` | Interface, services, import queue, photo storage, editor |
| `TECHNICAL_RESEARCH.md` | §9 Sony protocol, §10 what was built, §11 confirmed on real devices, §12 gimbal |
| `ROADMAP.md` | Status of every feature |

Build and test commands are in `README.md`.

## Confirmed on a real camera, phone and gimbal

Connecting, live view, shutter, GPS tagging, zebra, histogram, frame guides,
opening HIF and ARW files, focus boxes, battery, the import list with previews,
the editor, opening Samsung Gallery, setting the clock, **switching the camera's
Wi-Fi between 2.4 and 5 GHz**, listing LUTs, and an RS 4 Mini turning and
following.

## Built, but not yet confirmed on real hardware

Version 0.10.0, newest first:

1. Gimbal: push mode, saved positions, and visiting them in order.
2. Filling in the phone's own network name (beta), and adding a network.
3. Finding a lost person again by the camera's face boxes. The owner found the
   version before this slow to pick them up again, and weak in the dark.
4. LUT names, sending a LUT, LUT preview on the live view.
5. Remaining video time in movie modes, picture profile.
6. Shutter setting (on touch, focus while held, burst while held).
7. Waveform, RGB histogram, false colour, desqueeze, mirror, flip.
8. Import of small previews, automatic import, import notifications.
9. Automatic picture rotation. The tilt sensor's `x` is roll: 0 level, -92
   upright, 180 upside down. **Which way is up when upright is a guess.** If the
   owner has to turn it over, change the sign in `Turn.following`.
10. Taking over the mode dial, video recording, reconnecting.

`adb logcat -s SonyCamera Importer AutoImporter HeifDecoder SonyLocation DjiGimbal CameraTilt`
shows what happens. The logs hold no names, addresses or passwords.

## Next steps

1. **Sleep and wake for the Ronin**, which the owner asked for, and other useful
   gimbal settings (follow speed, deadband, smoothness, battery, warnings).
   - DJI's app (2.2.2) has sleep and wake buttons, but its code is locked by a
     commercial protection. Do not try to break that. Only its class names are
     readable. None of them matches the "suspend and resume" command (`04/0D`)
     that drone gimbals use, so **do not send that command**.
   - The way forward is a recording: turn on Bluetooth HCI logging in the
     phone's developer options, press each button in DJI's app with pauses, then
     take a bug report and read the messages to `FFF5`.
   - Names of messages: `comm_dissector` in `o-gs/dji-firmware-tools` (GPL-3.0).
     Useful ones in set `04`: `0F`/`10` set and get parameters, `27` warnings
     with a sleep flag, `33` battery, `37`/`38` time lapse, `30` calibration.
2. **Ronin moves:** panorama, time lapse and track with key points, built on the
   exact moves that exist now. Game controller, balance check.
3. **Monitor:** vectorscope, image overlay, chroma key, timecode, screen lock,
   recording the live view on the phone, choice of refresh rate, focus puller.
4. Better touch functions, USB connection and card access, QR code pairing.
5. **Other brands.** Known projects: `frifox/zhiyun` (no licence, facts only),
   `alkersan/om-research` (DJI Osmo Mobile, MIT), `xaionaro-go/djictl` (DJI Osmo
   cameras, CC0), `camerahacks/canon-ccapi-node` (Canon, MIT). Nothing was found
   for the settings of DJI microphones.
6. **Phone's own camera as the tracker.** `VisualTracker` can do the recognising;
   it needs pictures from the phone camera.
7. Later: full RAW development (LibRaw), tablets, translations. The owner
   mentioned a status picture with wanted features that never arrived.

Trackers considered: OpenCV's VitTrack (Apache-2.0). The model is 0.7 MB, the
library a 123 MB download. The owner has not decided yet.

9. **Phone as the tracker.** An alternative to the Sony picture: the phone's own
   camera finds the subject and steers the gimbal. `VisualTracker` can do the
   recognising; it needs pictures from the phone camera.
10. The project owner may send examples for the look of the camera controls.
11. Later: full RAW development (LibRaw), USB-C, tablets, translations.

## Decisions to keep

- **No pop-ups that offer setup.** The owner wants it only under Settings.
- **Accessories look like a remote control**, and the gimbal lives inside.
- **Reconnect only once** after a drop, then show Try again.
- **No demo camera in the app.** The scripted cameras exist only in tests.
- **The app's name is open.** "Camera Companion" is a placeholder. Candidates:
  AlphaBridge, Framewright, ShutterLink, LumaLink.
- **Shooting is always dark.** Other screens follow the chosen theme.
- **Nothing may cover the live view** when changing common settings. The mode
  menu is the exception the project owner asked for.
- **Icons are drawn for this project.** The owner asked for the ones in Sony's
  app, but those are Sony's property and this repository is public.
- **The gimbal gets speeds, not positions**, and stops by itself when anything
  goes quiet. After losing a subject at the edge it turns on for 1.5 seconds at
  most, as the owner asked, and never searches beyond that.
- **Live view and card access never overlap.** Sony's app keeps them apart too.
- Licence is GPL-3.0-only. Sony's code may be studied but never copied; see
  `CONTRIBUTING.md`. `rs4-mini-kit` has no licence, so none of its code either.
- `Sony-PMCA-RE` and `pmca-re-reloaded` were checked and do not fit this app.

## Traps already found

- Samsung's photo editor cannot be opened by other apps. Its gallery can.
- Android cannot decode Sony's HIF files, even on new phones. Do not replace
  libheif with `ImageDecoder`.
- Sony pads the small pictures inside a HIF but declares the unpadded size.
- Exposure modes carry extra bits. Compare only the lower 16.
- ARW previews are stored unrotated.
- Android refuses to draw bitmaps above 100 MB and closes the app.
- Item keys in one lazy list must be unique across headers and rows.
- The native library takes several minutes to compile the first time.
