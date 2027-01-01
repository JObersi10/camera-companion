# Roadmap

✅ works on a real device · 🔄 built, not tried on a real device yet · ⬜ planned

What was tried with which camera is in [docs/camera-compatibility.md](docs/camera-compatibility.md).

## Still open after 1.0

- ⬜ Dynamic mode, background import, editor and takes tried on a phone with a real camera, for a few days
- ✅ An export opened in DaVinci Resolve. ⬜ Its marks compared one by one
- ⬜ Reports from at least one other Sony and one other GoPro
- ✅ Logo
- ⬜ The name checked against existing apps and trademarks
- ⬜ [Battery use](docs/battery.md) of 1.0.0, measured over a day
- ⬜ A private signing key, kept by the owner. The workflow for it is ready: [how to release](docs/releasing.md)

## Connecting

- ✅ Sony over Bluetooth and Wi-Fi, GoPro HERO5 to HERO8
- 🔄 GoPro HERO9 and newer
- 🔄 Blackmagic over Bluetooth: settings and recording
- ⬜ Blackmagic over the network, with a picture
- ✅ Receiving photos that were chosen on a Sony camera, with a notification
- 🔄 The camera ends such a transfer by itself, and hears of it when the phone cancels
- ✅ Switching a Sony camera between 2.4 and 5 GHz, also by itself when connecting. 🔄 From the question before an import
- 🔄 Waking up when a Sony camera is switched on nearby, and importing in the background
- ⬜ The same for GoPro and Blackmagic
- ✅ Sony over a USB cable: connecting and live view. 🔄 Everything after that, and copying photos from any brand at a cable
- ⬜ A version for F-Droid whose watch app talks over plain Bluetooth, without Google's library
- ⬜ Canon, Nikon, Fujifilm, Panasonic and others. [Owners wanted](README.md#help-wanted)

## Shooting

- ✅ Live view, touch focus, shutter, video, camera settings, thermometer
- ✅ Zebra, histogram, frame guides, peaking, focus boxes
- 🔄 Full screen with buttons that can be hidden, screen lock
- ✅ The picture as large as possible, or whole beside the controls. 🔄 Drawn on 13 shapes of screens, from small phones to tablets
- 🔄 Small window over other apps, with buttons for photo, recording and following. Android passes no touches on, so no touch focus there
- 🔄 Following goes on without a picture, also with the screen off
- 🔄 Vectorscope, waveform, false colour, a photo laid over the live view, green screen
- 🔄 Time lapse and panorama
- 🔄 GoPro live view that shows every picture that arrives
- 🔄 Zoom and stabilisation of Sony cameras
- ⬜ Controlling playback on the camera, and showing its warnings
- ✅ Focusing by hand with the dial, and pulling focus between marked points
- ✅ [Shortcuts](docs/shortcuts.md) started from the watch. 🔄 Not every step: settings, recording, gimbal, focus and zoom, one after the other or together, with repeats, waiting for somebody and slow changes
- 🔄 [Tasker, MacroDroid and other apps](docs/automation.md) work the camera and hear what happens
- ⬜ Focus stacking, and a trigger for movement
- ✅ The phone records along, and the buttons beside the live view can be arranged
- 🔄 Onion skin, buttons of controllers, sounds, warnings, a clean picture for monitors
- ⬜ What the camera's other warnings mean. The app notes on the phone which numbers change
- ⬜ Matching the colours of two cameras, with a phone as the reference

## Gimbal

- ✅ DJI RS 4 Mini: turning, saved positions, sleep and wake, calibration, following a subject
- ✅ Softer starts and stops, and speeds sent as often as DJI's app does
- ✅ The gimbal copies how the phone is turned
- ✅ Recording a movement of the gimbal and repeating it. 🔄 Slower, faster or backwards
- ✅ Pausing while somebody is followed, and going on from there
- 🔄 Hand signs: an open hand steers the gimbal, a closed one stops it, a peace sign starts following
- ✅ Following somebody who is so close that only the face is left
- 🔄 A place in the picture of one's own, while the gimbal follows
- 🔄 Following that adapts to the lens at once, and tells people from posters
- ⬜ The phone's own ultra-wide camera as the tracker, with the phone mounted next to the camera. Sees more, and is hardly late, so it could keep up with quick movements
- ⬜ Other DJI gimbals
- 🔄 A path of places with their own times

## Takes

- 🔄 Notes every recording, with scene, take, marks and spoken notes
- 🔄 Export for DaVinci Resolve, Final Cut Pro and spreadsheets
- ✅ Resolve 20 finds all clips of the EDL, and those of the FCPXML in the folder that is chosen while importing
- ⬜ Turning everything that is said in a take into text

## Photos and videos

- ✅ Import of JPEG, HIF, RAW and video
- 🔄 RAW of other makers, such as CR3, CR2, NEF, RAF, RW2, ORF and DNG. Not tried with real photos yet. [The list](docs/camera-compatibility.md#raw-files-of-other-makers)
- ⬜ TIFF, JPEG XL and Sigma's X3F, and Nikon's *High Efficiency* RAW with all its shades
- ✅ Watching a video on a Sony camera before importing it. 🔄 With a GoPro
- 🔄 Viewer with inspection, comparison, ratings and all metadata
- 🔄 Editor: light, colour, curves, mixer, grading, detail, perspective, presets, history, versions, several photos at once
- 🔄 Selecting the subject, the sky, or whatever is tapped
- 🔄 Video player with jog wheel, shuttle, LUT, loop, levels and two takes side by side
- 🔄 Stacks of what belongs together, stars for the sharpest photos, looks taken from other photos, details to edit
- 🔄 Two videos in step by timecode or sound
- ⬜ Removing small things from a photo
- ⬜ Export with 16 bits per colour

## The app

- ✅ Android 12 and newer
- 🔄 Android 10 and 11
- 🔄 Ready for translations. See [how to translate](docs/translating.md)
- ⬜ Tablets
- ✅ [An app for Wear OS watches](docs/watch.md): photo, recording, gimbal and shortcuts. 🔄 Its other pages
- 🔄 Welcome pages and step-by-step guides
- ⬜ A page in an app store
