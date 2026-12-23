# Handoff — read this first

An open-source Android companion for Sony cameras (main target: α6700), GoPros and
DJI Ronin gimbals. This file says where things stand and what to do next. Details live
in the files it points to.

## Where things are

| Path | What it holds |
|---|---|
| `core-camera` | Camera-neutral interfaces, reconnection, tracking, photo series (`PhotoSeries`), recordings and timecode (`takes/`). Plain Kotlin. |
| `camera-link` | Bluetooth and Wi-Fi access shared by all camera brands |
| `camera-sony` | PTP/IP, live view, settings, card access, GPS link |
| `camera-gopro` | HERO5 and newer. The owner has a HERO7 Black |
| `gimbal-dji` | DJI Ronin gimbals, tested with the RS 4 Mini |
| `gestures` | Raised hands with MediaPipe, on the phone only |
| `tracking` | VitTrack (OpenCV's network) with ONNX Runtime, on the phone only |
| `media` | HIF (libheif) and ARW (LibRaw) in C++, photo details, all metadata |
| `app` | Interface, services, import queue, photo storage, viewer, editor (`edit/`) |
| `docs/protocols/` | Sony, GoPro, DJI and Sony's files, with marks for how sure each fact is |

## Check this first

The external drive with the build tools was unplugged during the last full run of 0.19.0. The
tests of the editing engine, the viewer's inspection and the camera menu had passed on their own,
but **the full set, lint and the release build of 0.19.0 were not finished**. Run them before
anything else. The owner's phone has 0.18.0, without the photo viewer's new tools.

## Seen working on the owner's devices, 2026-12-23

- **HERO7 Black:** connects, live view, photos, recording, media list, full-size previews,
  settings, kinds of modes. The way in is in `docs/protocols/gopro.md`.
- **α6700:** connects, live view, thermometer (heat property).
- Recording the live view on the phone.
- Not tried yet: panorama and time lapse, screen lock, vectorscope, overlay, volume buttons
  for following, VitTrack on the gimbal, RAW editing on the phone, everything in 0.19.0.

## What the owner asked for, in this order

The owner wants to **edit photos quickly**, with AI selection as a high priority, and uses
**DaVinci Resolve** and a gimbal, often alone.

1. **Finish the editor.** The engine is done and tested: `PhotoEdits`, `edit/Renderer`
   (curves, colour mixer, grading, clarity, dehaze, noise, fringes, grain, perspective, LUT)
   and `edit/Masks` (linear, radial, brush, colour range, brightness range, found by a
   network). **The screen (`ui/PhotoEditor.kt`) still only shows the old sliders.** Missing:
   - Pages for curves, mixer, grading, detail, masks, crop by hand, presets.
   - **AI selection:** *Subject* with U²-Netp in ONNX Runtime (input 320×320, Apache-2.0,
     4.6 MB, `u2netp.onnx` from the rembg releases); *tap on anything* with MediaPipe's
     `InteractiveSegmenter` and `magic_touch.tflite` (6 MB); *Sky* by asking the latter at a
     bright or blue place near the top. Refine the edges with a guided filter.
   - Undo and redo, copy and paste of edits, several photos at once, presets, several
     versions of one photo, resetting single controls, before and after next to each other,
     export as JPEG, PNG and TIFF with sizes. Edits are to be kept per photo, so
     that they can be changed later. `MaskShape.toJson` exists, `PhotoEdits` needs the same.
   - Pass the `ColorTable` of a chosen LUT to `applyTo`.
2. **Full-screen live view:** one button for a larger picture, one for full screen, and in
   full screen a button that brings the controls out.
3. **Take Logger** with export to DaVinci Resolve. The core is written and tested in
   `core/takes`: timecode, sessions, markers, matching with clips on the card. The Sony tells
   the real timecode of finished clips in its file list, and only seconds while recording.
   Missing: storage, the screen (large timer, scene and take, large Good and Bad buttons,
   favourite, review, note, recent markers), history, and voice notes with whisper.cpp on
   the phone (ask before downloading its model). **The owner wants EDL above all**, and put an app
   that does this as an example into the computer's Downloads (`tc-logger.apk`): look at how it
   works, copy nothing. Further exports: FCPXML with a timeline of all takes, CSV for clip metadata, SRT, JSON. Good takes green, bad ones red, favourites yellow.
   Everything should set itself up. Resolve is on the owner's computer, so test the files there.
   Read the card only while live view is off. GoPros serve as second camera for the same take.
4. **Video player in the app** (Media3 is already a dependency): LUT preview, single frames, jog
   wheel, shuttle, loop between two points, comparing two takes, speeds, saving a frame,
   sound levels, waveform and thumbnails along the timeline, clip information. Sony writes an XML
   document into the `meta` box at the end of its MP4 files, with timecode, lens, gamma and LUT.
5. **Blackmagic cameras.** Nobody has one to test with. Blackmagic publishes its Bluetooth and SDI
   control protocol ("Blackmagic Camera Control") and a REST interface for newer models. Build
   from that, like HERO9 and newer, and say clearly that it is untested. The owner likes the
   Blackmagic Camera app for phones as an example of a good interface.
6. **GoPro preview shows only 5 of 29 pictures a second.** All arrive, and low-latency Wi-Fi
   changed nothing. 0.19.0 logs how many are decoded and how long each takes:
   `adb logcat -s GoPro`, line "Preview".
7. **README** with banner, screenshots and badges in the style of the owner's
   `apple-music-tv` repository; also `PRIVACY.md`, `SECURITY.md`, `CHANGELOG.md`, issue and
   pull request templates, and an up-to-date `CONTRIBUTING.md`, `ROADMAP.md`,
   `CAMERA_COMPATIBILITY.md` and `THIRD_PARTY_LICENSES.md` (new: LibRaw, ONNX Runtime,
   VitTrack, metadata-extractor, Media3, MediaPipe). `docs/protocols` is done.
8. **Easy translations:** the app stays English, but others should be able to add a language
   easily. Labels of settings still come from the camera modules in English.
9. Later: tablets, USB, focus puller, the phone's own camera as tracker.

Need the owner first: a slow and a fast **track** recorded in the Ronin app, and which Ronin
settings were changed around 00:10 on 2026-12-23.

## Useful to know

- Logs: `adb logcat -s SonyCamera GoPro DjiGimbal SubjectFinder DeepDecoder LiveRecorder HandFinder`.
  They hold no names or passwords. "Offers" lists the numbers of all settings of a Sony.
- **No statistics are ever sent**, the owner said so. MediaPipe's part for that is replaced by
  classes that do nothing. After updating it, check that the app contains none of
  `datatransport`, `CctTransport` and `firebaselogging`.
- RAW files take on the look of the camera's own JPEG (`matchLook` in `raw_photo.cpp`). Without
  that they are dark and flat. Correcting dark corners as well made them too bright.
- DJI's app is locked by a commercial protection. Do not try to break it.
- `ui/Buttons.kt` holds the app's own buttons, chips and shapes. Use those.
- A camera's name can be changed by its owner and may hold private data. Never write it down.
- Android's shrinker (R8) can take minutes on a computer with little free memory.
- After every install, check the crash log. While testing on the owner's phone, only tap
  when this app is in front.

## Decisions to keep

- **Buttons never change shape or size when pressed.**
- **Each setting has one place.** Location is in Camera setup, with a
  switch per camera. Burst grouping is in Settings.
- **Camera names only where there are several cameras**, as in "Camera setup".
- **No pop-ups that offer setup.** The owner wants it only under Settings.
- **Accessories look like a remote control**, and only the gimbal lives inside. Time lapse and
  panorama are in the mode menu.
- **Histogram, waveform and vectorscope stand below the picture**, never on it.
- **The thermometer is a symbol without a word** while all is well.
- **Camera setup shows only what the chosen camera can do.**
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
