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
opening HIF and ARW files, focus boxes, battery, the import list with previews,
the editor, and the gimbal (RS 4 Mini) turning and following.

## Built, but not yet tried on real hardware

New in 0.9.1: a beta button that fills in the name of the phone's Wi-Fi when adding
a network to the camera. Android never gives apps the password.

New in 0.9.0:

1. LUT names (the reply has a header that was misread), and the Wi-Fi band (the
   camera only accepts a change while its Wi-Fi is off).
2. Tracking people: the camera's face boxes bring a lost person back at once,
   and autofocus is sent back to the followed subject every 1.5 seconds.
3. Shutter setting: on touch, focus while held, or burst while held. The volume
   keys follow it.
4. Accessories button and a gimbal picker. Other Ronin models can be chosen but
   are untested.
5. Monitor: waveform, RGB histogram, false colour, LUT preview, desqueeze,
   mirror and flip. A ribbed dial under the setting wheel.
6. Import of small previews, a camera checklist, saving and sharing a log,
   picture profile, remaining video time.

From 0.8.0, confirmed on the owner's camera: setting the clock, reading the
Wi-Fi bands, listing LUTs. Not yet: sending a LUT, adding a network.

New in 0.7.0:

1. Automatic picture rotation. The tilt sensor's `x` is roll: 0 level, about -92
   upright, 180 upside down. **Which way is up when upright is a guess**; the
   user can turn it over under Monitor. If they had to, change the sign in
   `Turn.following`.
2. Following without autofocus, now the default: `VisualTracker` recognises what
   the user tapped by its looks in the live view. "Camera focus" is the other
   choice, and only follows faces, tracked subjects, or a point the user tapped.
   Neither jumps to something else: after three seconds without the subject,
   camera following waits for a new tap. Phone following resumes only if it
   recognises the subject again.
3. Gimbal messages: angles, "not moving", and why connecting failed.
4. The mode menu, and symbols for drive modes and white balance.
5. Handing a photo to Samsung Gallery or another editor.

From before:

1. A saved photo being reported (needs a memory card), and automatic import.
2. Taking over the mode dial and handing it back.
3. Starting and stopping video.
4. Reconnecting after the camera is switched off and on.

`adb logcat -s SonyCamera Importer AutoImporter HeifDecoder SonyLocation DjiGimbal CameraTilt`
shows what happens. The logs hold no names, addresses or passwords.

## Next steps

Requested by the project owner, in a sensible order:

1. **Monitor:** vectorscope, image overlay, chroma key, timecode, screen lock,
   recording the live view on the phone, choice of refresh rate.
2. Focus puller, better touch functions.
3. Ronin: follow mode and speed, deadband, push mode, panorama, time lapse, track
   with key points, game controller, balance check, status. Push mode and moving
   to an angle are described by rs4-remote.
4. USB connection and card access, QR code pairing.
5. Other brands. Known projects: `frifox/zhiyun` (no licence, facts only),
   `alkersan/om-research` (DJI Osmo Mobile, MIT), `xaionaro-go/djictl` (DJI Osmo
   cameras, CC0), `camerahacks/canon-ccapi-node` (Canon, MIT). Nothing was found
   for the settings of DJI microphones.

Trackers considered: OpenCV's VitTrack (Apache-2.0). The model is 0.7 MB, the
library a 123 MB download. The owner has not decided yet.

9. **Phone as the tracker.** An alternative to the Sony picture: the phone's own
   camera finds the subject and steers the gimbal. `VisualTracker` can do the
   recognising; it needs pictures from the phone camera.
10. The project owner may send examples for the look of the camera controls.
11. Later: full RAW development (LibRaw), USB-C, tablets, translations.

## Decisions to keep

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
