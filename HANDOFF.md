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
following. Finding a person again by their face works much better than before, says
the owner, but fast movements still lose them.

Location tagging needs only Bluetooth. It works without the camera's Wi-Fi and
without remote control.

## Built, but not yet confirmed on real hardware

Version 0.10.0, newest first:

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

### 1. Fixes

- **Location tagging keeps turning itself off.** Cause found in the code: whether
  it is on is only kept in memory (`GpsTaggingService.state`), and the service is
  `START_NOT_STICKY`. Every update or restart of the app, and Android ending the
  process, turns it off. Store the choice in `AppPreferences` and start the
  service again when the app opens. Android does not allow starting it from the
  background, so say so in the text.
- **HIF files fill the gallery with grey error tiles.** They are saved in
  `DCIM/Camera Companion/`, which every gallery shows. Save HIF (and probably
  ARW) somewhere galleries do not look, keep JPEG and video in `DCIM`, and make
  `PhotoStore.photos` read both places. Do not move or delete what is already
  there without asking the owner.
- **Tracking loses fast movements**, although the subject is visible. Search a
  wider area when it speeds up, allow for motion blur, and let the gimbal react
  faster. See `VisualTracker.follow` and the constants of `SubjectTracker`.

### 2. Cameras page

- Three states only: **Connected**, **Camera nearby** (Bluetooth), **Offline**.
  Never "Not connected" together with "nearby".
- On the shooting screen, a back button instead of the X. It returns to the
  cameras page without disconnecting. There, the Connect button becomes
  Disconnect.
- Show on the last used camera whether location tagging is working.
- A picture of the camera. Sony's app downloads product pictures from its server.
  Those belong to Sony, and this app contacts nothing but the camera, so draw our
  own or let the user pick a photo.

### 3. Looks

- Playful Material 3: rounder and varied shapes, springy movement, bolder
  colours, buttons that change shape when pressed.
- Buttons get a clear filled shape. Plain text must never look like a button.
- Checklist: **leave it as it is**, but add a likely reason under a lock, such as
  "maybe because of the current mode". It does not have to be certain. Sony's
  `0x920B` (request inhibit reason) may give the real one; look into it first.

### 4. Bursts on the import page

- One tile per burst that looks like the burst icon: the photo in front, and two
  more behind it, each a little further left and up, **with the real pictures in
  them**. Show the number of frames.
- Tapping opens all frames, to pick and import some. Selecting the tile selects
  the whole burst.
- Setting: group bursts (default) or show every photo.
- **The camera does mark bursts.** Each entry of the content list has a group ID,
  a group type and a "representative" flag. `parseContents` skips them at the
  moment. No guessing by time is needed.

### 5. Deleting from the camera's card

- A delete button for selected photos that always asks first, and a setting to
  delete after import, off by default. Only after the full file is on the phone
  with the right size, never after importing previews, never for protected files.
- **Sony's app has no command for this**, so the camera may not allow it. The
  standard PTP command is `0x100B`. Check whether the camera lists it among its
  operations before building anything, and test with a photo that does not matter.
- `CameraLibrary` promises that nothing is ever changed or deleted. Update that.

### 6. Other cameras and accessories

- **GoPro is a good first one.** GoPro publishes an official interface for
  Bluetooth, Wi-Fi and USB (`gopro/OpenGoPro`), with shutter, settings and
  preview, for HERO9 and newer. It says MIT, but check the licence file. Needs
  somebody with a GoPro to test.
- `core-camera` is already independent of Sony, so a new brand is a new module.

### 7. Asked for earlier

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
