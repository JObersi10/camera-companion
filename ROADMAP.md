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
- ✅ A private signing key, kept by the owner: [how to release](docs/releasing.md)

## Connecting

- ✅ Sony over Bluetooth and Wi-Fi, GoPro HERO5 to HERO8
- 🔄 GoPro HERO9 and newer
- 🔄 Blackmagic over Bluetooth: settings and recording
- ⬜ Blackmagic over the network, with a picture
- ✅ Receiving photos that were chosen on a Sony camera, with a notification
- 🔄 The camera ends such a transfer by itself, and hears of it when the phone cancels
- ✅ Switching a Sony camera between 2.4 and 5 GHz, also by itself when connecting. ✅ From the question before an import, and back afterwards
- 🔄 Waking up when a Sony camera is switched on nearby, and importing in the background
- ⬜ The same for GoPro and Blackmagic
- ✅ Sony over a USB cable: connecting and live view. 🔄 Everything after that, and copying photos from any brand at a cable
- ⬜ A version for F-Droid whose watch app talks over plain Bluetooth, without Google's library
- ⬜ DJI Osmo Pocket 3 and 4, and Osmo Nano: picture, settings and gimbal. [OpenPocketCine](https://github.com/erik-sutton95/OpenPocketCine) (Apache 2.0) shows
  how they talk, and [Pocket3Direct-Android](https://github.com/brianmerchant/Pocket3Direct-Android) (MIT) does it in Kotlin. Their gimbal understands the same
  messages as the RS gimbals. Needs somebody who owns one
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
- ✅ The phone records along
- 🔄 Onion skin, buttons of controllers, sounds, warnings, a clean picture for monitors
- ⬜ [Several cameras at once](docs/several-cameras.md): first one button that records with all of them, then two pictures, then up to four
- ⬜ Scopes that can be dragged and resized, one for each colour side by side (RGB parade), and lamps that show which colour is lost (traffic lights)
- ⬜ An exposure meter that can be turned on: how many stops too bright or too dark it is, as a small scale beside the picture. With a variable ND
  filter, the scale moves while the ring is turned, until it says stop. It has to know the log curve that is recorded, such as S-Log3, where a
  right exposure looks too dark
- ⬜ The live picture on a second phone or tablet, for a director or a client, who only watch. This phone passes its picture on, because the camera
  talks to one phone only
- ⬜ False colour in whole stops, and a map of what lies in front of and behind the focus
- ⬜ Time lapse from day to night, where the exposure follows the light without flicker
- ⬜ A timer for exposures longer than 30 seconds, and brackets with as many steps as one likes
- ⬜ Smooth crops out of a wide picture, like a second camera that pans and zooms
- ⬜ Where the sun and the moon will be, for planning a photo
- ⬜ What the camera's other warnings mean. The app notes on the phone which numbers change
- ⬜ Matching the colours of two cameras, with a phone as the reference

## Gimbal

- ✅ DJI RS 4 Mini: turning, saved positions, sleep and wake, calibration, following a subject
- ✅ Softer starts and stops, and speeds sent as often as DJI's app does
- ✅ The gimbal copies how the phone is turned
- ✅ Recording a movement of the gimbal. 🔄 As places that can be changed, saved and loaded
- ✅ Pausing while somebody is followed, and going on from there
- 🔄 Hand signs: an open hand steers the gimbal, a closed one stops it, a peace sign starts following
- ⬜ Actions for hand signs: choose what each one does, such as recording, pausing, a photo or a shortcut. Also without a gimbal
- ✅ Following somebody who is so close that only the face is left
- 🔄 A place in the picture of one's own, while the gimbal follows
- ✅ Following somebody who moves freely in the picture
- 🔄 Not taking whoever turned away for a stranger
- 🔄 The gimbal page below the live picture, over all of it, or gone
- 🔄 Following that adapts to the lens at once, and tells people from posters
- 🔄 Following a thing that was tapped: outlined, never swapped for somebody beside it, and found again in another size or from a side that was seen before
- ⬜ A small neural network that follows things, for those that turn quickly, blur, or look like what is behind them. It has to run on the phone, 20 times a second
- ⬜ The phone's own ultra-wide camera as the tracker, with the phone mounted next to the camera. Sees more, and is hardly late, so it could keep up with quick movements
- ✅ A speed of its own for panning, tilting and rotating, and smoothing. 🔄 The right stick of a controller for rotating
- 🔄 Places visited in one flowing movement, recorded if wanted, and each direction centred by itself
- ✅ Following tilts down sooner when a face is seen
- ⬜ Limits: how far the gimbal may turn to each side, so that no cable is pulled and nothing bumps into the camera. For the stick, following, the phone and places alike
- ⬜ A place also remembers the picture: focus, aperture, ISO, white balance and zoom. One tap brings all of it back
- ⬜ Going round through places again and again, with a rest at each
- ⬜ A little shake, as if somebody held the camera, for each direction by itself. Gentle, and only after trying how the motors take it
- ⬜ Turning a direction of the stick around, and locking it to one direction
- ⬜ Other DJI gimbals
- 🔄 A path of places with their own times

## Takes

- 🔄 Notes every recording, with scene, take, marks and spoken notes
- 🔄 Export for DaVinci Resolve, Final Cut Pro and spreadsheets
- ✅ Resolve 20 finds all clips of the EDL, and those of the FCPXML in the folder that is chosen while importing
- ⬜ Turning everything that is said in a take into text

## Photos and videos

- ✅ Import of JPEG, HIF, RAW and video
- ✅ RAW of other makers, such as CR3, CR2, NEF, RAF, RW2, ORF and DNG. 🔄 Copied from their cameras. [The list](docs/camera-compatibility.md#raw-files-of-other-makers)
- ⬜ TIFF, JPEG XL and Sigma's X3F, and Nikon's *High Efficiency* RAW with all its shades
- ✅ Watching a video on a Sony camera before importing it. 🔄 With a GoPro
- 🔄 Viewer with inspection, comparison, ratings and all metadata
- 🔄 Editor: light, colour, curves, mixer, grading, detail, perspective, presets, history, versions, several photos at once
- ✅ Selecting the subject, the sky, or whatever is tapped, also several things together. 🔄 People first
- 🔄 Video player with jog wheel, shuttle, LUT, loop, levels and two takes side by side
- 🔄 Stacks of what belongs together, stars for the sharpest photos, looks taken from other photos, details to edit
- 🔄 Two videos in step by timecode or sound

### Help

- 🔄 Step-by-step guides where a camera is added, looking for updates, and a way to report problems
- ⬜ A tutorial of its own in `docs/`: a picture of every page with what each part does, so that people can follow it and search in it. More detail than fits in the app
- ⬜ More that happens by itself: opening the live view once the camera is connected, following as soon as the gimbal is, and a favourite preset for every import

## Later, for a better photo editor

Nobody works on these yet. Everything stays on the phone, so there will be no accounts, no cloud and no links to shared albums.

Two free projects show how much is possible: [LightCraft](https://github.com/storytold/lightcraft) (Apache 2.0) and
[CalibRaw](https://github.com/Duecki1/CalibRaw) (GPL 3.0). Both licences allow to build on their ideas and, with their names kept, on their code.

**More pleasant, and quicker to a good photo**

- ⬜ Panoramas put together on the phone, from the photos that the gimbal takes one beside the other
- ⬜ *Auto* that learns, if it is turned on: it remembers what somebody changes after it, and which photos were edited how, and comes closer to that the next
  time. A small model of a few numbers, trained and kept on the phone, which can be looked at, paused and forgotten
- ⬜ The same for a look: learned from photos that somebody likes, and offered as a preset
- ⬜ Copying only some of the edits, and for several photos starting from what each of them has already
- ⬜ An editor with less on the screen: the most used sliders first, and the amount of a preset or of *Auto* with one finger on the photo
- ⬜ Short films that show an edit step by step

**Tools**

- ⬜ More ways to select: a line drawn by hand (lasso), corners that are tapped (polygon), and a brush that finds the edges by itself
- ⬜ Removing dust and small things from a photo, and later larger ones with a neural network on the phone
- ⬜ Blur that grows with the distance, like that of a lens. Now the whole background is blurred alike
- ⬜ Less noise and more detail with a neural network, and enlarging
- ⬜ Changing one colour that was picked in the photo, everywhere in it
- ⬜ A glow around bright places, and presets that look for the subject or the sky by themselves
- ⬜ Selecting by distance
- ⬜ Light, colour, presets and a LUT for videos, saved as a new video. Until now, a LUT is only shown while playing
- ⬜ Photos with a wider range of brightness (HDR), from RAW, for screens that can show it
- ⬜ Suggestions that fit the photo, each applied with one tap
- ⬜ Export with 16 bits per colour, in other colour spaces such as Display P3, and sharpened for its size
- ✅ Presets of Lightroom opened as XMP. 🔄 As DNG and the older lrtemplate, and those of Capture One and Photoshop curves. ⬜ Shared as XMP. Ours are files of our own
- ⬜ LUTs in more formats than .cube, such as .3dl and pictures (Hald CLUT), and several at once
- ⬜ Edits that go along with a RAW file, in an XMP file beside it or as DNG, so that other editors can go on with them
- ⬜ Faults of the lens corrected for other makers than Sony
- ⬜ RAW photos with the phone's own camera
- ⬜ Curves by regions (shadows, darks, lights, highlights) beside the points, and a main curve that keeps the colours as they are
- ⬜ A mix for black and white, where each colour gets its own brightness
- ⬜ Highlights that roll off softly like on film, and local contrast without halos
- ⬜ Parts that are put together from others by adding, taking away or overlapping, and parts of a person such as face, skin, hair and clothes
- ⬜ Cloning and healing with a brush
- ⬜ Effects: light rays, halation, fog, tilt-shift, motion blur, and light that is added afterwards
- ⬜ Several photos into one: brackets to one with all shades, focus stacks, star trails, long exposures, and bursts with less noise
- ⬜ Colour edges removed with any lens, by measuring them in the photo

**Library**

- ⬜ Showing where the camera focused, at full size, one photo after the other
- ⬜ Albums, with a cover that is chosen
- ⬜ Searching and sorting the library by date, name, camera, lens, rating and whether a photo was edited
- ⬜ Keywords, and finding photos by what is in them, with a neural network on the phone

## A calmer look, with a character of its own

- ⬜ The editor always dark, because a white page around a photo changes how its colours look
- ⬜ The tools of the editor as icons at the bottom that are all visible, with only one panel open above them
- ⬜ Nothing on the live picture that could be an icon: the heat belongs to the thermometer, and hints go away once they are known
- ⬜ The live view without the tabs at the bottom, for a larger picture
- ⬜ One choice for where somebody is followed (at one place, where they are, anywhere) instead of two switches
- ⬜ The import page begins with the photos, and its settings are behind a button
- ⬜ One ring, like that of a lens, that is turned and felt the same way for exposure, focus, zoom and every slider of the editor
- ⬜ Movement that means something: a photo flies into the library, the drawn gimbal moves like the real one, the blades of the shutter close,
  a camera is drawn while it connects. Buttons stay still, and all of it is off when the phone is set to less motion

## Making it your own

- ⬜ An accent colour of one's own: a few that fit the app, or any other, beside the one that Android takes from the wallpaper
- ⬜ Choosing which buttons the live view shows, also those for the gimbal, such as centring, copying the phone and recording a movement
- ⬜ Arranging them by dragging: hold a button, the others make room, and it drops where it is let go, right on the live view. A first version was
  a list with arrows and was removed before 1.0, because it was clunky. Its rules for what fits where are in commit 89e71c9 (`ButtonLayout.kt`)
- ⬜ Several arrangements to switch between, such as one for photos and one for filming with the gimbal

## The app

- ✅ Android 12 and newer
- 🔄 Android 10 and 11
- 🔄 Ready for translations. See [how to translate](docs/translating.md)
- ⬜ Tablets
- ✅ [An app for Wear OS watches](docs/watch.md): photo, recording, gimbal and shortcuts. 🔄 Its other pages
- 🔄 Welcome pages with permissions and recommended settings, and step-by-step guides
- ⬜ A page in an app store
