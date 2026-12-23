<div align="center">

![Camera Companion](docs/images/banner.svg)

**An open-source Android app for [Sony](docs/protocols/sony-wifi.md), [GoPro](docs/protocols/gopro.md) and [Blackmagic](docs/protocols/blackmagic.md) cameras, and for [DJI gimbals](docs/protocols/dji-ronin.md).**
See what the camera sees, control it, bring the photos over, edit them, and send your takes to DaVinci Resolve.

[![Build](https://img.shields.io/github/actions/workflow/status/JObersi10/sony-creators/build.yml?style=flat-square&label=build)](https://github.com/JObersi10/sony-creators/actions/workflows/build.yml)
[![Licence](https://img.shields.io/badge/licence-GPL--3.0-blue?style=flat-square)](LICENSE)
![Android](https://img.shields.io/badge/Android-10%2B-3ddc84?style=flat-square&logo=android&logoColor=white)
![Tracking](https://img.shields.io/badge/tracking-none-success?style=flat-square)

[Features](#features) · [Screens](#screens) · [Get it](#get-it) · [What works](docs/camera-compatibility.md) · [Roadmap](ROADMAP.md) · [Contribute](CONTRIBUTING.md) · [Privacy](docs/privacy.md)

<br>

<img src="docs/images/full-screen.webp" alt="Full screen live view with a green frame around the followed subject" width="820">

</div>

> **No account, no cloud, no tracking.** Everything runs on your phone, also the neural networks.
> This is a community project, [not made by or connected to](#not-affiliated) Sony, GoPro, Blackmagic Design or DJI.

## Screens

<div align="center">

| Shoot | Log takes |
|:---:|:---:|
| [<img src="docs/images/remote.webp" alt="Live view with exposure settings below" width="300">](docs/images/remote.webp) | [<img src="docs/images/takes.webp" alt="Live view with timer, scene, take and coloured buttons below" width="300">](docs/images/takes.webp) |
| **Edit** | **Tap what you want to change** |
| [<img src="docs/images/editor.webp" alt="Photo editor with automatic changes and presets" width="300">](docs/images/editor.webp) | [<img src="docs/images/editor-select.webp" alt="Cut-outs of the subject, the background and the sky to choose from" width="300">](docs/images/editor-select.webp) |

<sub>Real screens of the app. The scene is drawn, so that nobody's photo is needed, and the app found the hiker by itself.</sub>

</div>

## Features

### 📷 Shoot
- **Live view** with touch focus, peaking, zebra, false colour, LUTs, frame guides, histogram, waveform and vectorscope
- **Full screen**, with one button that brings the controls back
- **Every setting the camera offers**, zoom, video, bursts, time lapse and panorama
- Volume buttons, headsets and game controllers as the shutter

### 🎯 Follow
- **DJI RS gimbals follow what you tap**, a face, or whoever raises a hand
- Saved positions, sleep and wake, motor calibration

### 🎬 Log takes
- **Every recording is noted by itself**, with scene and take
- Mark it **good, bad or favourite** while you watch, or speak a note
- **Export for DaVinci Resolve** as a timeline with coloured markers, and for Final Cut Pro and spreadsheets

### 🖼️ Import and view
- JPEG, **HIF** and **RAW**, by day, with bursts grouped, and continued after a lost connection
- Inspect sharpness and clipping, compare two photos, rate them, read all metadata
- A **video player** with jog wheel, shuttle, frame steps, loops, LUT, sound levels, timecode, and two takes side by side

### 🪄 Edit
- **Auto** with a strength you choose, and **tap anything in the photo to change only that**. The subject, the background and the sky are found by themselves
- Curves, colour mixer, grading wheels, brush, gradients, control points, noise, perspective, LUTs and presets
- **All shades of RAW and HIF are kept**, originals are never changed, and every step can be undone
- Many photos at once, saved as JPEG, PNG or TIFF

### 🧭 Set up
- Clock, Wi-Fi networks and LUTs of Sony cameras, and location in photos
- **Sleeps until your Sony camera is switched on nearby**, then offers to connect or import

## What works with what

| | Status |
|---|---|
| **Sony α6700** | ✅ Tested. Other cameras for Sony's [Creators' App](https://creatorscloud.sony.net/) should work too |
| **GoPro HERO7 Black** | ✅ Tested. HERO5 to HERO8 speak the same language, HERO9 and newer are built from [Open GoPro](https://gopro.github.io/OpenGoPro/) |
| **DJI RS 4 Mini** | ✅ Tested |
| **Blackmagic** with Bluetooth | 🔄 Built from the [published manual](https://documents.blackmagicdesign.com/DeveloperManuals/BlackmagicCameraControl.pdf), without a picture. Nobody could try it yet |

Many of the newest features have only run on a computer so far. **[The full list](docs/camera-compatibility.md)** says exactly what was tried.
Own one of the untested ones? [Tell us how it went](https://github.com/JObersi10/sony-creators/issues/new?template=camera_report.yml).

## Get it

There is no release yet. You need **Android 10 or newer** with a 64-bit processor.

1. Open the latest successful [build](https://github.com/JObersi10/sony-creators/actions/workflows/build.yml?query=is%3Asuccess), signed in to GitHub, and download `camera-companion-apk`.
2. Unzip it and open the APK on your phone. Android asks once whether you trust the source.
3. On the camera, start pairing with a smartphone in its network or connections menu. Then pick the camera in the app.

<details>
<summary><b>Build it yourself</b></summary>

JDK 17, Android SDK 36, NDK 28.2 and CMake 3.22.1:

```bash
git clone https://github.com/JObersi10/sony-creators.git
cd sony-creators
./gradlew :app:assembleRelease
```

The APK is then in `app/build/outputs/apk/release/`. [AGENTS.md](AGENTS.md) explains the modules and tests.

</details>

## Read more

| | |
|---|---|
| [Protocols](docs/protocols/README.md) | How [Sony](docs/protocols/sony-wifi.md), [GoPro](docs/protocols/gopro.md), [Blackmagic](docs/protocols/blackmagic.md) and [DJI](docs/protocols/dji-ronin.md) devices talk, and what is inside [Sony's files](docs/protocols/sony-files.md) |
| [Release notes](RELEASE_NOTES.md) · [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md) | What is new, what changed, what comes next |
| [Contributing](CONTRIBUTING.md) · [Translating](docs/translating.md) | How to help, with and without programming |
| [Privacy](docs/privacy.md) · [Security](docs/security.md) | What leaves the phone (almost nothing), and how to report a problem |

## Thanks

To the people behind [libheif](https://github.com/strukturag/libheif), [LibRaw](https://github.com/LibRaw/LibRaw),
[U²-Net](https://github.com/xuebinqin/U-2-Net), [OpenCV](https://github.com/opencv/opencv_zoo),
[MediaPipe](https://github.com/google-ai-edge/mediapipe), [alpha-gps](https://github.com/Saschl/alpha-gps),
[rs4-remote](https://github.com/jonaskroedel/rs4-remote) and
[everyone else whose work is in here](docs/third-party-licenses.md).

## Licence

[GPL-3.0](LICENSE). Use it, change it and share it, under the same terms.

<a id="not-affiliated"></a>
<sub>Not made by, endorsed by or connected to Sony, GoPro, Blackmagic Design or DJI. Their names and product names are trademarks of their
owners and only say what this app works with. Nothing from their apps is part of this project.</sub>
