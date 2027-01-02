<div align="center">

![Camera Companion](docs/images/banner.svg)

**An open-source Android app for [Sony](docs/protocols/sony-wifi.md), [GoPro](docs/protocols/gopro.md) and [Blackmagic](docs/protocols/blackmagic.md) cameras, and for [DJI gimbals](docs/protocols/dji-ronin.md).**
See what the camera sees, control it, bring the photos over, edit them, and send your takes to DaVinci Resolve.

[![Build](https://img.shields.io/github/actions/workflow/status/JObersi10/camera-companion/build.yml?style=flat-square&label=build)](https://github.com/JObersi10/camera-companion/actions/workflows/build.yml)
[![Licence](https://img.shields.io/badge/licence-GPL--3.0-blue?style=flat-square)](LICENSE)
![Android](https://img.shields.io/badge/Android-10%2B-3ddc84?style=flat-square&logo=android&logoColor=white)
![Tracking](https://img.shields.io/badge/tracking-none-success?style=flat-square)

[Features](#features) · [Screens](#screens) · [Get it](#get-it) · [**Help wanted**](#help-wanted) · [**Camera compatibility**](docs/camera-compatibility.md) · [Roadmap](ROADMAP.md) · [Contribute](CONTRIBUTING.md) · [Privacy](docs/privacy.md)

<br>

<img src="docs/images/full-screen.webp" alt="Full screen live view with a green frame around the followed subject" width="820">

</div>

> **No account, no cloud, no tracking.** Everything runs on your phone, also the neural networks.
> **Canon, Nikon, Fujifilm, Panasonic, or another camera?** [We are looking for you](#help-wanted).
>
> This is a community project, [not made by or connected to](#not-affiliated) Sony, GoPro, Blackmagic Design or DJI.

## Screens

<div align="center">

| Shoot | Log takes |
|:---:|:---:|
| [<img src="docs/images/remote.webp" alt="Live view with exposure settings below" width="300">](docs/images/remote.webp) | [<img src="docs/images/takes.webp" alt="Live view with timer, scene, take and coloured buttons below" width="300">](docs/images/takes.webp) |
| **Let it do the move** | **Give every button a job** |
| [<img src="docs/images/shortcuts.webp" alt="A shortcut that records while the gimbal turns and the focus is pulled" width="300">](docs/images/shortcuts.webp) | [<img src="docs/images/controller.webp" alt="A drawn game controller with a symbol on each button for what it does" width="300">](docs/images/controller.webp) |
| **Turn the gimbal** | **From your wrist** |
| [<img src="docs/images/gimbal.webp" alt="The live picture, and below it a stick in a ring that shows where the gimbal points, with buttons to follow, use the phone, centre and make movements" width="300">](docs/images/gimbal.webp) | [<img src="docs/images/watch.webp" alt="A round watch with the live picture and one button, its menu, and a stick for the gimbal" width="300">](docs/watch.md) |
| **Edit** | **Tap what you want to change** |
| [<img src="docs/images/editor.webp" alt="Photo editor with automatic changes and presets" width="300">](docs/images/editor.webp) | [<img src="docs/images/editor-select.webp" alt="Cut-outs of the subject, the background and the sky to choose from" width="300">](docs/images/editor-select.webp) |

<sub>Real screens of the app. The scenes are drawn, so that nobody's photo is needed, and the app found the hiker by itself.</sub>

</div>

## Features

### 📷 Shoot
- **Live view** with touch focus, peaking, zebra, false colour, LUTs, frame guides, histogram, waveform and vectorscope
- **Full screen**, with one button that brings the controls back. The picture as large as possible, or whole beside the controls
- **Every setting the camera offers**, zoom, video, bursts, time lapse and panorama
- **Onion skin** to match the next shot to the last one, and a clean picture for a monitor or HDMI recorder
- **Focus by hand** with a dial that works like the ring of a lens, and pull focus between points you mark
- Volume buttons, headsets, **game controllers, pedals and key pads** with buttons that do what you choose
- **Over Wi-Fi or a [USB cable](docs/protocols/sony-usb.md)**
- **An app for [Wear OS watches](docs/watch.md)**

### ⚡ Automate
- **[Shortcuts](docs/shortcuts.md)** do several things by themselves, one after the other or at the same time: record, turn the gimbal, pull the focus, change settings, repeat, or wait until somebody comes
- **Record a movement of the gimbal**, change its places and pauses, and let it repeat it while the camera records
- Start one on the screen, with a button of a controller, or from **[Tasker, MacroDroid](docs/automation.md)** and other apps, which can also react to the camera

### 🎯 Follow
- **DJI RS gimbals follow what you tap**, a person or a thing, or your hand. Hold up a wide open hand to steer and close it to stop, or make a peace sign to be followed
- **Eyes in the middle, or anywhere you like**: pick a place, or turn the gimbal while it follows. Smooth, normal or responsive
- **Your phone is the camera**: turn it, and the gimbal copies you. Or use a large stick, on the phone or on your watch
- Saved positions, sleep and wake, motor calibration

### 🎬 Log takes
- **Every recording is noted by itself**, with scene and take
- Mark it **good, bad or favourite** while you watch, or speak a note
- **Export for DaVinci Resolve** as a timeline with coloured markers, and for Final Cut Pro and spreadsheets

### 🖼️ Import and view
- JPEG, **HIF** and **RAW**, also of Canon, Nikon, Fujifilm and others, by day, and continued after an interruption
- **Stacks what belongs together**, and marks the sharpest photos of a burst
- **Choose photos on a Sony camera and send them**. A notification offers to receive them, and you see them arrive
- **Watch videos before you import them**, straight from the card, in the small version (proxy) if there is one
- Inspect sharpness and clipping, compare two photos, rate them, read all metadata
- A **video player** with jog wheel, shuttle, frame steps, loops, LUT, sound levels, timecode, and two takes side by side

### 🪄 Edit
- **Auto** with a strength you choose, and **tap anything in the photo to change only that**. The subject, the background and the sky are found by themselves
- Curves, colour mixer, grading wheels, brush, gradients, control points, noise, perspective, LUTs and presets
- **All shades of RAW and HIF are kept**, originals are never changed, and every step can be undone
- **Take the look of another photo**, and hold a finger on a photo to see it as it was
- Many photos at once, saved as JPEG, PNG or TIFF

### 🧭 Set up
- **A short introduction** explains the app, its permissions and how to connect, and there are step-by-step guides and help with common problems
- Clock, Wi-Fi networks and LUTs of Sony cameras, and location in photos
- **Sleeps until your Sony camera is switched on nearby**, then offers to connect or import

## What works with what

| | Status |
|---|---|
| **Sony α6700** | ✅ Tested. Other cameras for Sony's [Creators' App](https://creatorscloud.sony.net/) should work too |
| **GoPro HERO7 Black** | ✅ Tested. HERO5 to HERO8 speak the same language, HERO9 and newer are built from [Open GoPro](https://gopro.github.io/OpenGoPro/) |
| **DJI RS 4 Mini** | ✅ Tested |
| **Wear OS watch** | ✅ Tested on a Galaxy Watch 4, with Wear OS 3 or newer. [What it can do](docs/watch.md) |
| **Blackmagic** with Bluetooth | 🔄 Built from the [published manual](https://documents.blackmagicdesign.com/DeveloperManuals/BlackmagicCameraControl.pdf), without a picture. Nobody could try it yet |

| Files | Open and edit |
|---|---|
| **JPEG, HIF, ARW** from Sony | ✅ Tested, with all shades |
| **CR3, CR2, NEF, RAF, RW2, ORF, DNG** and others | ✅ Opened, edited and exported with a public photo of each. [The whole list, and what is missing](docs/camera-compatibility.md#raw-files-of-other-makers) |

Cameras of other brands cannot be controlled yet, but their photos can be copied over a USB cable (🔄).

Some of the newest features have only run on a computer so far. **[Camera compatibility](docs/camera-compatibility.md)** lists every model and feature, and what was really tried.

<a id="help-wanted"></a>
## 🙌 Your camera is missing? Help us add it

Only a few cameras could be tried so far, because nobody here owns the others. **If you own one, you have what this project
needs most.** You do not have to program.

| You have | What you can do |
|---|---|
| **Another Sony, GoPro, Blackmagic or DJI RS** | [Install the test build](#get-it), try it for ten minutes, and [tell us what works](https://github.com/JObersi10/camera-companion/issues/new?template=camera_report.yml). "Nothing works" helps too |
| **Canon, Nikon, Fujifilm, Panasonic, OM System, Leica, Insta360 or anything else** | [Say that you are in](https://github.com/JObersi10/camera-companion/issues/new?template=new_brand.yml). Try test builds, or help to [find out how it talks](docs/protocols/README.md) |
| **Kotlin and a camera** | [Open a pull request](CONTRIBUTING.md#add-a-camera-brand). A brand is one module behind one interface. Live view tools, takes, the editor and gimbal tracking are there already |
| **An AI that can program**, and any of the above | [Paste our prompt](#with-ai), and test what it makes |

Everyone who helps to make a camera work is named in the release notes, if they like.

<a id="with-ai"></a>
### 🤖 No time to program? Let your AI help

Much of this app was written together with an AI, and tested by a person with a real camera. You can do the same: **you have the device, your AI
writes the code.** It works best with a tool that can read and run a project, such as Claude Code, Codex, Gemini CLI or Cursor.

1. [Fork this repository](https://github.com/JObersi10/camera-companion/fork) and open your copy in that tool.
2. Paste the prompt below, and fill in the first three lines.
3. Try what it builds on your camera, and tell it honestly what happened. That is the part no AI can do.

**Then send it back to everybody.** If you fixed or built something, please [open a pull request](https://github.com/JObersi10/camera-companion/compare), so that
all the others get it too. Small ones are as welcome as large ones, and unfinished ones too: one corrected setting, one clearer text, or one camera that
finally connects makes this app better for everybody who owns the same. Looking for an idea? Take anything with a ⬜ from the [roadmap](ROADMAP.md).

<details>
<summary><b>The prompt to paste</b></summary>

```text
I want to help with Camera Companion, an open-source Android app that controls cameras and gimbals:
https://github.com/JObersi10/camera-companion

What I want: <for example "add my Canon R7", "fix following with a long lens", or "find something useful for me">
What I own: <camera, gimbal, phone and its Android version, computer>
How much I can program: <not at all / a little / well>

Begin like this
1. Read README.md, AGENTS.md, CONTRIBUTING.md, ROADMAP.md and docs/protocols/README.md completely. They are the rules. If I ask for
   something that breaks them, say so instead of doing it.
2. Look through the open issues and pull requests, so that we do not do what somebody else is doing already.
3. Tell me in a few plain sentences what you will do, what I have to do, and what could go wrong. For anything large, draft an issue for
   me first. Wait for my yes.

How to research
- First official documents and published interfaces, then open projects whose licence fits GPL-3.0, then recordings of my own device, made
  as docs/protocols/README.md describes.
- Never copy code, texts, pictures or names of files from the camera makers' apps, and never put their apps or recordings into the
  repository. Describe how a device talks in your own words in docs/protocols.
- Mark every fact: seen working on my device, recorded, or only read. Never guess and call it a fact. If you do not know, say so.

How to work
- Make a branch in my fork, one topic per pull request, in small steps. Keep to the modules and the style that are there.
- Look at the log and find the cause before you change anything. Write a test that fails without your change.
- Run the tests and lint from AGENTS.md, and look at the pictures of changed screens in app/build/screens/.
- You cannot see my camera. When something needs a real device, tell me exactly what to press and what should happen, then wait for what I saw.
- Keep README, CHANGELOG, ROADMAP and docs/camera-compatibility.md true. What nobody tried on a real device is marked as not tried.

Never
- Open, copy or upload my photos, videos, messages or other personal files. Test with drawn or public pictures.
- Put names, serial numbers, network names, passwords, addresses, positions or paths of my computer into code, tests, commits or issues.
- Add statistics, crash reports, accounts, or a library that sends something anywhere.
- Send a gimbal a command that is not in docs/protocols/dji-ronin.md. Its motors hold an expensive camera.
- Delete anything on my camera's card, my phone or my computer.
- Install programs, push, or open issues and pull requests without asking me first.

At the end, show me the changes and explain them so that I understand them. Then write the pull request with the template: what changed, what I
tried on which device, what was not tried, and that an AI helped.
```

</details>

You are responsible for what you send in, also if an AI wrote it. Please read it, try it, and say in the pull request that an AI helped and what you
tried it on. A small change that was really tried is worth more than a large one that was not.

## Get it

You need **Android 10 or newer** with a 64-bit processor. What has not been tried on a real device yet is marked in the [roadmap](ROADMAP.md).

1. Download `camera-companion-….apk` from the **[latest release](https://github.com/JObersi10/camera-companion/releases/latest)**. The one with `watch` in its name is for Wear OS watches.
2. Open it on your phone. Android asks once whether you trust the source. If it refuses to install, remove an older test build first.
3. On the camera, start pairing with a smartphone in its network or connections menu. Then pick the camera in the app.

Want every change right away? The [test build](https://github.com/JObersi10/camera-companion/releases/tag/dev) is replaced after each one.

### Permissions

Only the first one is needed. The app asks for the others when you use what they are for.

| Permission | What for |
|---|---|
| **Nearby devices** | Needed to find your camera and gimbal over Bluetooth. Android 10 and 11 call this *location* |
| **Notifications** | Optional. Shows that your camera is nearby, and how far an import is |
| **Location** | Optional. Writes places into your photos, once you turn that on. *All the time* lets it start by itself when your camera is switched on |
| **Microphone** | Optional. Sound when the phone records along, and spoken notes for takes |

No permission for your whole gallery, contacts or the phone's camera. [Privacy](docs/privacy.md) says what leaves the phone, and when.

<details>
<summary><b>Build it yourself</b></summary>

JDK 17, Android SDK 36, NDK 28.2 and CMake 3.22.1:

```bash
git clone https://github.com/JObersi10/camera-companion.git
cd camera-companion
./gradlew :app:assembleRelease
```

The APK is then in `app/build/outputs/apk/release/`. [AGENTS.md](AGENTS.md) explains the modules and tests.

</details>

## Read more

| | |
|---|---|
| [Shortcuts](docs/shortcuts.md) · [Tasker and MacroDroid](docs/automation.md) · [Watch](docs/watch.md) | How to use what is new |
| [Protocols](docs/protocols/README.md) | How [Sony](docs/protocols/sony-wifi.md), [GoPro](docs/protocols/gopro.md), [Blackmagic](docs/protocols/blackmagic.md) and [DJI](docs/protocols/dji-ronin.md) devices talk, and what is inside [Sony's files](docs/protocols/sony-files.md) |
| [Release notes](RELEASE_NOTES.md) · [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md) | What is new, what changed, what comes next |
| [Contributing](CONTRIBUTING.md) · [Translating](docs/translating.md) · [Releasing](docs/releasing.md) | How to help, with and without programming |
| [Battery](docs/battery.md) | What the app used on a real phone, version by version |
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
