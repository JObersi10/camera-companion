# Handoff — read this first

An open-source Android companion for Sony cameras (main target: α6700).
This file says where things stand and what to do next. Details live in the
files it points to.

## Where things are

| Path | What it holds |
|---|---|
| `core-camera` | Camera-neutral interfaces, reconnection, resuming downloads, subject tracking. Plain Kotlin. |
| `camera-sony` | Bluetooth, Wi-Fi, PTP/IP, live view, settings, card access, GPS link |
| `gimbal-dji` | DJI RS 4 Mini over Bluetooth |
| `media` | HIF decoding (libheif, C++), ARW previews, photo details |
| `app` | Interface, services, import queue, photo storage, editor |
| `TECHNICAL_RESEARCH.md` | §9 Sony protocol, §10 what was built, §11 confirmed on real devices, §12 gimbal |
| `ROADMAP.md` | Status of every feature |

Build and test commands are in `README.md`.

## Confirmed on a real camera and phone

Connecting, live view, shutter, GPS tagging, zebra, histogram, frame guides,
and opening HIF and ARW files.

## Built, but not yet tried on real hardware

In the order worth testing:

1. A saved photo being reported (needs a memory card).
2. Touch focus, and the camera's focus, face and tracking boxes on the picture.
3. Setting wheels, taking over the mode dial and handing it back.
4. Import: tap to preview, hold and drag to select, then automatic import.
5. Starting and stopping video.
6. The gimbal: move by hand first, then follow a subject at slow speed.
7. Reconnecting after the camera is switched off and on.

`adb logcat -s SonyCamera Importer AutoImporter HeifDecoder SonyLocation DjiGimbal CameraTilt`
shows what happens. The logs hold no names, addresses or passwords.

## Next steps

1. **Turn the picture automatically when the camera is turned.** The camera
   reports tilt on three axes, but which one is roll is unknown. Connect, turn
   the camera to portrait, and read `CameraTilt` in the log. Then set
   `TrackingState.turn` from that axis in `CameraViewModel`. A Rotate button does
   the job until then.
2. **Phone as the tracker.** An alternative to the Sony picture: the phone's own
   camera finds the subject and steers the gimbal. `SubjectTracker` only needs
   boxes, so a new source of boxes is the main work.
3. The project owner may send examples for the look of the camera controls.
4. Later: full RAW development (LibRaw), USB-C, tablets, translations.

## Decisions to keep

- **Reconnect only once** after a drop, then show Try again.
- **No demo camera in the app.** The scripted cameras exist only in tests.
- **The app's name is open.** "Camera Companion" is a placeholder. Candidates:
  AlphaBridge, Framewright, ShutterLink, LumaLink.
- **Shooting is always dark.** Other screens follow the chosen theme.
- **Nothing may cover the live view** when changing common settings.
- **The gimbal gets speeds, not positions**, and stops by itself when anything
  goes quiet. It never searches for a lost subject.
- **Live view and card access never overlap.** Sony's app keeps them apart too.
- Licence is GPL-3.0-only. Sony's code may be studied but never copied; see
  `CONTRIBUTING.md`. `rs4-mini-kit` has no licence, so none of its code either.
- `Sony-PMCA-RE` and `pmca-re-reloaded` were checked and do not fit this app.

## Traps already found

- Android cannot decode Sony's HIF files, even on new phones. Do not replace
  libheif with `ImageDecoder`.
- Sony pads the small pictures inside a HIF but declares the unpadded size.
- Exposure modes carry extra bits. Compare only the lower 16.
- ARW previews are stored unrotated.
- Android refuses to draw bitmaps above 100 MB and closes the app.
- Item keys in one lazy list must be unique across headers and rows.
- The native library takes several minutes to compile the first time.
