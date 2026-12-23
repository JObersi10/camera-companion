# Handoff — read this first

An open-source Android companion for Sony cameras (main target: α6700).
This file says where things stand and what to do next. Details live in the
files it points to.

## Where things are

| Path | What it holds |
|---|---|
| `core-camera` | Camera-neutral interfaces, reconnection, resuming downloads, subject tracking. Plain Kotlin. |
| `camera-link` | Bluetooth and Wi-Fi access shared by all camera brands |
| `camera-sony` | PTP/IP, live view, settings, card access, GPS link |
| `camera-gopro` | GoPro HERO5 and newer, never tried with a real one. The owner has a HERO7 |
| `gimbal-dji` | DJI Ronin gimbals over Bluetooth, tested with the RS 4 Mini |
| `gestures` | Finds raised hands with MediaPipe, on the phone only |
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
following. Finding a person again by their face works much better than before, says
the owner, but fast movements still lose them.

Location tagging needs only Bluetooth. It works without the camera's Wi-Fi and
without remote control.

## Built, but not yet confirmed on real hardware

Version 0.16.0, newest first:

1. Gimbal: push mode, saved positions, and visiting them in order.
2. Filling in the phone's own network name (beta), and adding a network.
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

Agreed with the project owner on 2026-12-22, in this order. "Yes, exactly" was
the answer to the plan for looks, bursts, buttons and fast tracking.

### 1 to 4. Built in 0.11.0, not yet tried on real equipment

- **Location** is remembered in `AppPreferences` and starts again when the app
  opens. Android does not allow that from the background.
- **HIF files** go to `Documents/Camera Companion/` with a `.nomedia` file, so
  that galleries skip them. The library offers to move older ones, and only does
  so when the owner taps the button. Whether Samsung's gallery obeys, and whether
  Android lets the app create that file, has to be checked on the phone.
- **Tracking:** looks up to three subject sizes away, follows by colour for up to
  eight blurred frames, and hurries beyond the chosen speed after the subject was
  far off for a tenth of a second. The values come from a simulated gimbal seen
  0.17 to 0.27 s late. A higher gain made it swing, so do not simply raise it.
- **Cameras page:** Connected, Camera nearby or Offline. Back keeps the camera
  connected. The owner can replace our drawing with a photo.
- **Looks:** `ui/Buttons.kt` holds the app's own buttons, chips, shapes and type.
  Use those instead of Material's. Everything that can be pressed is filled.
  Buttons stay still: the owner disliked shapes that change when pressed.
- **Checklist:** `LockReason.kt` guesses why something is locked. Sony's app never
  uses `0x920B`, so how to ask the camera is unknown.
- **Bursts:** `groupSeries` uses the camera's own marks. It also knows time lapses
  and brackets.

- **Look page (0.12.0):** picture profiles, creative looks and their fine tuning.
  Looks are named by the camera itself (display names, list 19). What is inside a
  picture profile, such as gamma, has no known code, so it cannot be changed.
- **Camera picture (0.12.0):** `ModelPicture.kt` gets Sony's product picture from
  its open catalogue once per model, as the owner asked. It belongs to Sony, so
  never put it in this repository.

### 5. Deleting from the camera's card

**The owner's camera does not list `0x100B`** (seen in its log on 2026-12-22), so
this cannot be built with what is known. What follows is the plan if that changes.

- A delete button for selected photos that always asks first, and a setting to
  delete after import, off by default. Only after the full file is on the phone
  with the right size, never after importing previews, never for protected files.
- **Sony's app has no command for this**, so the camera may not allow it. The
  standard PTP command is `0x100B`. Check whether the camera lists it among its
  operations before building anything (the checklist now shows it), and test with a photo that does not matter.
- `CameraLibrary` promises that nothing is ever changed or deleted. Update that.

### 6. Other cameras and accessories

- **GoPro is built (0.14.0), but nobody has tried it.** It connects, shoots,
  records, changes the main settings and imports. Live view is missing. See
  `TECHNICAL_RESEARCH.md` §13. `AnyCameraClient` picks the brand.
- **Why GoPro was first.** GoPro publishes an official interface for
  Bluetooth, Wi-Fi and USB (`gopro/OpenGoPro`), with shutter, settings and
  preview, for HERO9 and newer. It says MIT, but check the licence file. Needs
  somebody with a GoPro to test.
- For later, two generations: HERO3 to HERO8 use GoPro's older Wi-Fi interface
  (`KonradIT/goprowifihack`, `KonradIT/gopro-py-api`, `KonradIT/gopro-ble-py`),
  HERO9 and newer use Open GoPro. HERO9 depends on its firmware. Check licences.
- `core-camera` is already independent of Sony, so a new brand is a new module.

### 7. Asked for earlier

1. **Ronin settings.** Sleep, wake, battery and motor calibration are built (0.14.0) from the owner's own
   recording. Follow speed, deadband and the rest are in it too, but which number
   is which has to be asked. See `TECHNICAL_RESEARCH.md`.
   - How to record on the owner's Samsung phone: set the Bluetooth HCI snoop log to
     Enabled, then **restart the phone**; switching Bluetooth off and on is not
     enough. An `adb bugreport` then holds `FS/data/log/bt/btsnoop_hci.log`.
     No service menu is needed. The recording holds private traffic: keep it local.
   - DJI's app (2.2.2) is locked by a commercial protection. Do not try to break it.
   - Names of messages: `comm_dissector` in `o-gs/dji-firmware-tools` (GPL-3.0).
2. **Ronin moves:** panorama, time lapse and track with key points, built on the
   exact moves that exist now. Game controller, balance check.
3. **Monitor:** vectorscope, image overlay, chroma key, timecode, screen lock,
   recording the live view on the phone, choice of refresh rate, focus puller.
4. Better touch functions, USB connection and card access, QR code pairing.
5. **Other brands.** Known projects: `frifox/zhiyun` (no licence, facts only),
   `alkersan/om-research` (DJI Osmo Mobile, MIT), `xaionaro-go/djictl` (DJI Osmo
   cameras, CC0), `camerahacks/canon-ccapi-node` (Canon, MIT). Nothing was found
   for the settings of DJI microphones.
6. **Raise a hand to be followed** is built (0.16.0), not yet tried on the phone. The
   module `gestures` uses MediaPipe, which wants to send statistics to Google. That
   part is left out and replaced by classes that do nothing. **Keep it that way**,
   the owner said so, and check it again when updating the library.
7. **Phone's own camera as the tracker.** `VisualTracker` can do the recognising;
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

- **Buttons never change shape or size when pressed.**
- **Each setting has one place.** Location is in Camera setup, with a
  switch per camera. Burst grouping is in Settings.
- **Camera names only where there are several cameras**, as in "Camera setup".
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
