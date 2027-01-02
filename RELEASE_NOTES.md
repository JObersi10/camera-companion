# Release notes

## 1.0.0

The first release. Tried so far on one phone with a Sony α6700, a GoPro HERO7 Black and a DJI RS 4 Mini. Some of what follows is built and tested on a
computer, but has not met a real device yet: [the roadmap](https://github.com/JObersi10/camera-companion/blob/main/ROADMAP.md) marks it with 🔄.
Please [tell us](https://github.com/JObersi10/camera-companion/issues) what works with your camera and what does not.

`camera-companion-1.0.0.apk` is for the phone, `camera-companion-watch-1.0.0.apk` for a Wear OS watch. Remove older test builds first.

**The app sleeps when your camera does.** Until now, sending locations ran all day. In the new **Automatic** mode, the app
sleeps until your Sony camera is switched on nearby. Then a notification offers to connect, import new photos, or send the
location. When the camera is gone, location stops after 15 minutes and the rest after 30. Prefer it differently? Choose *Always on* or
*Off* in the settings.

**More picture, less clutter.** The live view is as large as your phone allows, also when the camera is upright, or whole beside the controls if you choose *Fit*. No button lies on it any more. The histogram is
small and in the corner, zoom is a button like aperture, and tapping an on-or-off setting again switches it.

**Following that keeps your eyes in the middle.** Choose smooth, normal or responsive. It follows you when you come so close that only
your face is left, and hurries only when you are about to leave the picture. Want to stand somewhere else in it? Pick a place, be *anywhere* in the picture, or turn
the gimbal while it follows. One button starts, pauses or stops it.

**Follow a thing, too.** Tap a bottle, a dog or a car, and the app outlines it and follows that, also right beside you. Tap your face, and it is you again.
Quick movements and things that look like what is behind them can still get lost.

**Shortcuts for your camera.** Put steps in a list, and camera and gimbal do them by themselves: record, turn, pull the focus, stop. One after the other,
or at the same time. Start one with a tap, a button of a controller, or from Tasker and MacroDroid.

**Your phone is the camera.** Turn your phone, and the gimbal turns the same way. Record a movement once, change its places and pauses, and let the gimbal repeat it.

**A gimbal that moves softly.** It starts and stops without a jerk, and everything for it is on one clear page with a large stick. Choose how fast it pans, tilts and rotates, and how softly.

**Focus like on a lens.** In manual focus, the dial is the focus ring. Mark two or more points and let the app pull between them.

**Faster with a cable.** Plug your Sony camera into the phone, and it is connected in a moment.

**On your wrist.** A small app for Wear OS watches shows the picture with one button. Swipe for settings, gimbal, shortcuts, timer and takes.

**The best of a burst, right away.** What belongs together is stacked, a stack opens at its sharpest photo, and the sharpest have a star.

**Onion skin.** Lay the last photo over the live view and match the next one to it, also with outlines only.

**Your buttons.** Give the buttons of a game controller, a Bluetooth pedal or a key pad any job you like, in three sets. A drawn controller shows
what each button does.

**On a large screen.** A monitor at the phone shows only the camera's picture.

**RAW, whoever made your camera.** CR3 and CR2 from Canon, NEF from Nikon, RAF from Fujifilm, RW2 from Panasonic, DNG and more open in the editor with all their
shades. With a USB cable, they come straight from the camera. [Which ones, and what is missing](https://github.com/JObersi10/camera-companion/blob/main/docs/camera-compatibility.md#raw-files-of-other-makers).

**Your gallery stays yours.** Imports only show in this app, unless you want them in the gallery: as they are, or with a JPEG copy of every RAW and HIF.

**Faster imports.** If the camera is on the slow 2.4 GHz band, the app asks whether to switch to 5 GHz first, and then goes on by itself.

**Nothing gets lost.** An import that was interrupted goes on where it stopped, and warnings tell you before a battery or the card is empty.

**A clear beginning.** Five short pages show what the app does, why it asks for which permission, two settings worth turning on, and how to connect.

**Hand signs.** Hold up a wide open hand and the gimbal goes where your hand goes. Close it to stop. Make a peace sign, and it follows you.

**Your camera's card on your phone.** Watch videos before you import them, or choose photos on a Sony camera and send them over.

**Made for landscape.** The dial stands upright under your thumb, and the shutter button is never covered.

**A path for the gimbal.** Line up places, give each a time and a pause, see a quick preview, and let it go in one flowing movement, recording if you like.

**Photo details worth reading:** the real lens, the shutter count of newer Sony cameras, and a button that shows the place on a map.

**Leave the app, keep the picture.** Choose in the settings what happens when you leave during live view: stop, a small window
with buttons for photo, recording and following, or keep following without a picture.

**Gimbal first.** Connect your gimbal right from the list of cameras.

**Location without an empty battery.** GPS only runs while a camera is connected. When you stand still for two minutes, it switches
off until a motion sensor notices that you walk on.

**A new logo:** a lens, and its companion.

**Photos arrive by themselves**, if you want: new ones are fetched when the camera is switched on, without opening the app.

**A calmer editor.** Tap what you want to change, use one large slider at a time, and find everything where you left it.
Automatic changes are much better, and you choose how strong they are.

**Other cameras wanted.** Do you own a Canon, Nikon, Fujifilm, Panasonic, or a Sony or GoPro that nobody tried yet?
[Help us to make it work](https://github.com/JObersi10/camera-companion#help-wanted). You do not have to program.

**Good to know:** the gimbal by phone, pulling focus and the watch app work on the devices above, but are new. RAW files of other makers were tried with one public photo of each kind, and not copied from their cameras. Tasker, MacroDroid, the monitor output and many steps of shortcuts have not been tried for real. Waking up with the camera has not been tried on a real camera yet. Following can still take somebody on a poster for you.
Tap yourself, and it comes back.

## 0.19.0

**Edit photos without leaving the app.** The editor is new from the ground up:

- **Auto** fixes light, colour and a slanted horizon with one tap.
- **Tap anything** in the photo to change only that. The app also finds the subject, the background and the sky by itself.
  Add or remove with a tap or a finger, or use gradients, control points, colours and brightness.
- Curves, colour mixer, grading wheels, noise, perspective, grain, LUTs, and presets you can share.
- Undo everything, keep several versions of one photo, and edit many photos at once.
- RAW and HIF keep all their shades. Export as JPEG, PNG or TIFF.

**Takes.** Every recording is noted by itself. Mark it good, bad or favourite while you watch, speak a note, and send
the day to DaVinci Resolve with coloured markers.

**A video player for judging takes:** frame by frame, jog wheel, shuttle, loops, LUT preview, sound levels, the camera's
timecode, and two takes next to each other.

**Also new:**

- Full screen live view, with one button that brings the controls back
- Zoom and stabilisation, if your Sony camera offers them
- Inspecting, comparing and rating photos, and all of their metadata
- Hold a camera to set it up or to forget it
- Blackmagic cameras over Bluetooth, which nobody could try yet
- Android 10 and 11

**Good to know:** much of this has only been tested on a computer so far. The live view of GoPros
should be smoother, but that has not been tried on a camera yet.
