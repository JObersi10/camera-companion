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
| `camera-gopro` | GoPro HERO5 and newer. The owner has a HERO7 Black |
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

**Confirmed on 2026-12-22 and 23:** bursts shown as one stack; the camera's picture on
the cameras page; back without disconnecting; sleep, wake, battery and calibration
messages as recorded from DJI's app (our own buttons are not tried yet).

## Where to go on: 0.16.0

**0.16.0 is installed on the owner's phone** and started without a crash.
New in it: raising a hand, GoPro live view, and letting go of Bluetooth when
a GoPro stays silent.

### First: the owner's HERO7 Black does not connect yet

What was seen, in order:

1. Finding, pairing and switching on its Wi-Fi work.
2. It ignored every `gpControl` request until `command/wireless/pair/complete` was
   sent. Fixed in 0.15.3.
3. Its description uses three forms of rules. Fixed in 0.15.4, and tested with the
   published description of a HERO7 Black.
4. Since then the phone joins the Wi-Fi with a strong signal and gets an address
   after several seconds, but the camera answers nothing at all, not even a ping.
   The owner was asked to take the battery out for ten seconds; whether that was
   done before the last attempt is unknown.

Idea in 0.16.0: after two silent attempts the app closes Bluetooth, because both
share the 2.4 GHz band. `adb logcat -s GoPro` shows the steps. While the phone is on
the camera's Wi-Fi, `adb shell curl --interface wlan0 http://10.5.5.9/gp/gpControl/status`
asks the camera directly, which was the quickest way to find the first problems.
After "Language: ClassicGoPro" appears, check: file sizes (`HEAD`), thumbnails,
`Range` downloads, settings, live view.

### Then: what the owner asked for ("implement everything")

Can be built without the owner:

1. **Panorama and time lapse** with the gimbal and the Sony: turn with the exact move
   `04/14`, wait until the angles arrive, take the photo, go on. A plain time lapse
   without a gimbal too.
2. **Record the live view** on the phone, and a **screen lock**.
3. **Vectorscope**, and a recording time or timecode on the monitor.
4. **Volume or headset buttons** that start and stop following.
5. Later: image overlay, chroma key, refresh rate, focus puller, better touch
   functions, USB, QR pairing, the phone's own camera as the tracker, game
   controller, balance check, LibRaw, tablets, translations.

Need the owner first:

- **Smooth track with key points:** a recording with one slow and one fast run. What
  the first number of a point does is unknown until then.
- **Follow speed, joystick speed and more:** the numbers were recorded, but the owner
  has to say which settings were changed around 00:10, and in what order.
- **OpenCV's VitTrack** (library 123 MB) was offered and never decided.

### Built, but not yet confirmed

- **Raise a hand to be followed** (0.16.0, switch in the gimbal menu, off by default).
  An open hand next to a face for 0.7 s starts following that face. The module
  `gestures` uses MediaPipe 0.10.35, which wants to send statistics to Google. That
  part is left out and replaced by classes that do nothing. **Keep it that way**, the
  owner said so. After updating the library, check that the app contains none of
  `datatransport`, `CctTransport` and `firebaselogging`.
- **Gimbal** (0.13 and 0.14): sleep, wake, battery, motor calibration. Also push mode,
  saved positions, and visiting them.
- **Location** per camera, in Camera setup. Starts again when the app opens.
- **HIF files** go to `Documents/Camera Companion/` with a `.nomedia` file. Whether
  Samsung's gallery obeys has to be checked. Older ones move only when the owner taps
  the button in the library.
- **Tracking fast movement.** The values come from a simulated gimbal seen 0.17 to
  0.27 s late. A higher gain made it swing, so do not simply raise it.
- **Look page:** picture profiles, creative looks and their fine tuning. The contents
  of a picture profile have no known code.
- **Checklist reasons** in `LockReason.kt` are guesses.
- From before: network name (beta), adding a network, LUT names and sending, remaining
  video time, shutter modes, monitor tools, preview and automatic import, reconnecting.
- Automatic picture rotation: which way is up when upright is a guess. If it is
  wrong, change the sign in `Turn.following`.

### Known limits

- **Deleting from the card is impossible** with what is known: the owner's camera does
  not list `0x100B`.
- **HERO9 and newer** were built from the description and need somebody with one.

### Useful to know

- Logs: `adb logcat -s SonyCamera GoPro DjiGimbal ModelPicture HandFinder Importer
  AutoImporter HeifDecoder SonyLocation CameraTilt`. They hold no names or passwords.
- **Recording what DJI's app sends:** set the Bluetooth HCI snoop log to Enabled, then
  **restart the phone**; switching Bluetooth off and on is not enough. An
  `adb bugreport` then holds `FS/data/log/bt/btsnoop_hci.log`. The recording holds
  private traffic: keep it local. The owner was asked to set it back to Disabled.
- DJI's app is locked by a commercial protection. Do not try to break it.
- `ui/Buttons.kt` holds the app's own buttons, chips and shapes. Use those.
- A camera's name can be changed by its owner and may hold private data. Never write
  it down. The model comes from the camera itself (`CameraCapabilities.model`).
- After every install, check the crash log. 0.11.1 crashed at every start because of
  a value that was removed from the settings without being there.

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
