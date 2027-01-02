# Changelog

What changed for people who use the app. Technical details are in the
[commits](https://github.com/JObersi10/camera-companion/commits).

## 1.0.0 – January 2027

The first release.

**The app has a new package name, `app.jobersi10.cameracompanion`.** Android takes it for a new app: it installs beside older test builds and
begins empty. Remove the old one, or both will look for your camera. Photos stay on the phone, but the library only lists what the new app
imported.

### Added
- *Preview* for places of the gimbal, focus points and shortcuts: goes to all of them one right after the other, without waiting, recording or taking photos
- Tasker, MacroDroid and other apps can take photos, record and run shortcuts, and are told what happens. Off until you allow it
- Shortcuts: camera and gimbal do several things by themselves, one after the other or at the same time, such as turning while the focus is pulled during a recording. With countdowns, repeats, series of photos, slow changes of a setting, and waiting for a tap or for somebody. Started on the screen, on the watch or with a button of a controller
- The gimbal copies how you turn your phone, as if the phone was the camera, leans with it if you want, and goes back to its middle with one button
- Movements of the gimbal can be recorded. Their places and pauses appear on a line, where all of it can be changed, turned around, saved and loaded. A shortcut can record one with the phone while you put it together
- The picture can be rotated from the gimbal page
- *Stop for now* in the notification for locations only stops it until the camera turns on again
- After a peace sign you stay where you are in the picture, unless you turn that off
- On its side, a phone shows larger controls, and on 16:9 screens the whole picture beside them
- The app says when a busy 2.4 GHz Wi-Fi slows the live view down
- Shortcuts can be started from the gimbal page. New steps: keep the subject at a spot, how eagerly it is followed, push mode, and sleep. Focus points are marked right there, in the live picture
- The buttons beside the stick have options when they are held, and others can stand there
- *Troubleshooting* says what to try when something does not work
- Every position of a movement shows how long the gimbal stays and how long it takes to the next one. A preview goes through all of them as fast as it can
- Whoever walks out of the picture is chased faster through a wide lens, and the gimbal waits where they went
- One switch imports new photos by itself, while connected and in the background
- The gimbal page lies below the live picture, which stays in use, and moves with your finger: pulled up it fills the screen, and pulled down it is gone. *Control*, *Follow*, *Movements* and *Setup* lie side by side
- The stick for the gimbal has a speed of its own for panning, tilting and rotating, and smoothing, with which it starts softly and comes to rest slowly. The recording button is beside it
- The right stick of a game controller rotates the picture
- Places of the gimbal are visited in one flowing movement that starts and ends softly. The camera records meanwhile if you want, and the live picture stays visible
- A tap on the degrees of pan, tilt or rotation brings this one back to its middle, and the dial shows the whole way round
- *Movements* has push mode, to set positions by hand without leaving it
- Drag a figure in a small picture to where you want to be while you are followed
- Whoever sits down or stands up is followed down or up, also when they were out of the picture before the gimbal got there
- Beta updates: development builds can be offered as updates, if you turn that on. They have the same key as releases, so each can update the other
- Photos, settings and the live picture show their shape while they are loading
- Swiping over the photo in the editor selects everything the finger crosses
- Whatever cannot be done right now says why, in red and with a sign: a gimbal that sleeps, somebody who is being followed, a recording that did not start
- After an import that switched the camera to 5 GHz, the app offers to go back to 2.4 GHz, or always does so by itself
- In the editor, a tap on somebody selects this one person, and nobody beside or behind them. Zoomed in, a tap selects something smaller, such as a shirt
- What is selected stays red until you change something, and selections can be put in another order
- Presets can be imported, several at once: Lightroom (XMP, lrtemplate and DNG), Capture One styles, Photoshop curves, ZIP files with any of them, and .cube LUTs. Masks and camera profiles in them are left out
- Ranges of light and colour are chosen with a curve that can be grabbed
- Parts of an edit change their order when one is held and dragged. Only *Brush* paints, *+ Add* and *− Remove* select whole things
- Leaving the editor asks whether to keep the edits
- Sliders in the editor are stronger towards their end. Curves are larger, and the grading wheels follow slowly, for exact work
- *Add a camera* explains how to connect each kind. *About and help* looks for updates and leads to reporting a problem
- A second peace sign pauses following, and a third goes on
- While following is paused, the frame stays on whoever is followed and the gimbal can be moved. Going on, they stay where they are in the picture by then
- The app says so when the camera ends a recording by itself, for example because its card is full
- A photo while a Sony camera is set to video is explained after a few seconds, and a time-lapse stops instead of counting photos that were never taken
- RAW files of other makers: Canon (CR3, CR2), Nikon, Fujifilm, Panasonic, Olympus, Pentax and others, and DNG. They open, can be edited with all their shades, and are copied from a camera at a USB cable
- A setting for what the phone’s gallery shows of imports: nothing, JPEG only, or the original files. With JPEG, every RAW and HIF gets a JPEG copy while the next file arrives
- *Free movement*: whoever is followed may be anywhere in the picture, and the gimbal only turns when they are about to leave it
- In the editor, several things can be selected together by tapping them, and *− Remove* takes one away. On walls, trees or sky, a tap selects a zone around it that stops at edges and at other colours
- Importing over 2.4 GHz asks first whether to switch the camera to 5 GHz. Afterwards the app connects again and the import starts by itself
- The live picture can be shown whole beside the controls (*Fit*) instead of as large as possible (*Fill*)
- In manual focus, the dial is the focus ring. Focus points can be marked by tapping something or with the ring, and pulled between one by one or all in order, with the ring in a time you choose
- Sony cameras at a USB cable: connected in a moment, without Bluetooth and Wi-Fi. Photos can be copied from cameras of any brand
- An app for Wear OS watches: live picture with one button, settings, a stick for the gimbal, shortcuts, a timer, zoom, focus and marks for takes
- Photos, bursts and videos of the same thing are stacked, on the camera and in the library, by when they were taken and what they look like
- A stack opens at its sharpest photo, and the sharpest ones have a star
- Onion skin: lay what the camera sees now, or the last photo, over the live view, also as outlines only
- Buttons of game controllers, Bluetooth pedals, keyboards and key pads can be given any of 29 jobs, in three sets. A drawn controller shows what each button does, and other buttons are added by pressing them
- Short sounds and vibration for photos, recording, and when the gimbal finds or loses somebody
- A monitor or HDMI recorder at the phone shows only the picture of the camera
- The phone can record along whenever the camera records, and with sound from its own microphone
- Warnings when a battery, the card or the heat will soon end the shoot, and the battery of the gimbal beside that of the camera
- An interrupted import can go on where it stopped, also after the phone was restarted
- *Checksum on import* verifies every saved file with SHA-256
- Title, author, copyright, time and place of a photo can be changed, in a copy or in a file beside it
- The editor takes over the light and colours of another photo
- The library shows photos the way they were edited, and the original while a finger rests on them
- Two videos are put in step by their timecode or by what both heard
- Welcome pages that explain the app and its permissions, recommend two settings and show how to connect, and step-by-step guides for cameras, gimbals, monitors and buttons
- A choice of what happens while the app is closed: Dynamic, Always on, or Not in the background
- In Dynamic, the app sleeps until a Sony camera is switched on nearby, then offers to connect, import or send the location
- Live view in a small window over other apps, or following without a picture, if chosen in the settings
- The gimbal can be connected from the list of cameras, before any camera
- The overlap of a panorama can be chosen
- A path for the gimbal on a map, with a time and a pause for each place
- Shutter count and the real lens of newer Sony cameras in the photo details, and a button that shows the place on a map
- Accessories and zoom in full screen
- Following ends when the gimbal is centred
- Following aims at the eyes, else at the face, else at the middle of the subject, and goes on for a moment when somebody is lost while walking
- The camera only focuses on the followed subject when it is chosen, or stands still again after it was gone
- Following tells somebody who runs off from a jump to something that looks alike
- Somebody who left the picture is searched, somebody lost in the middle is waited for
- Following measures by the background how late the picture is and how far the gimbal turns, and then centres faster
- While following, the camera focuses on the subject again when it focused on something else
- On short screens, such as 16:9, the controls are lower and leave the picture free
- Videos on the camera can be watched before they are imported, in the small version (proxy) if the camera recorded one
- In landscape the dial and the zoom stand upright at the edge, under the thumb, and everything else has more room
- The subject can be kept where it is in the picture: with a button, whenever following starts, or by turning the gimbal while it follows
- How it follows (Smooth, Normal, Responsive) and where are remembered
- Hand signs: a palm held up for a second makes the gimbal go where the hand goes, closing the hand stops it, and a peace sign makes it follow that person’s face and eyes
- A button over the live view starts and stops following.
- The photos on the camera appear although following goes on in other menus. It waits while that page is open
- Whoever stands right in front of the camera is found again within a moment, also if a small face was followed by mistake before
- Following steers as strongly as the lens needs from the first second, and no longer becomes lame when it is unsure
- Close up, the camera is told to focus again when it focused beside the face
- Following can be paused with a button over the live view. The camera goes on focusing on the subject, and the gimbal can be turned by hand
- Somebody who comes very close is followed by the face alone, which a network made for close faces finds, and coming close no longer passes for zooming in, after which the gimbal hardly tilted any more
- The camera no longer hangs up again and again when the phone remembers its Wi-Fi by itself
- Whoever is about to leave the picture is followed faster
- Somebody close to the camera is no longer swapped for a small face on a poster behind them, and a hand counts although somebody else is followed
- In landscape, values are no longer cut off, and messages no longer cover the shutter button
- One picture that cannot be looked at no longer switches off finding hands or people
- The zoom button shows the focal length, and how much the camera enlarges by itself
- The connection survives when Android changes to another connection with the camera’s Wi-Fi, such as after joining it by hand
- Somebody on a poster no longer passes for the one who was lost, because nobody alive stands that still. It also learns from a tap on the right person
- The gimbal no longer swings after the picture stuttered
- A raised hand works at the first try, also when the face alone is hard to make out
- While following, the camera is only told to focus once everybody is still, so that it no longer focuses on the wall beside them
- Photos chosen on a Sony camera with “Send to Smartphone” arrive on the phone, and a notification offers to receive them
- Photos sent from the camera are shown while they arrive, with the speed. More can be chosen meanwhile, and cancelling works from both sides
- The camera can be switched to 5 GHz by itself before connecting. Choosing 2.4 GHz by hand turns that off
- The list of cameras shows the battery of a Sony camera while the location is sent to it
- Connecting is tried once more by itself when the camera refuses at first
- A tap to focus is no longer overruled at once, and is tried once more if the camera could not focus
- The gimbal leaves somebody alone who only talks or sways, with more room the larger the head is in the picture
- Whoever keeps turning round is no longer passed, and somebody who ducks and comes up again no longer rocks the picture
- Following notices when the lens is zoomed, from the picture, the size of the head, and the focal length if the camera says it
- Slow follows smoothly with soft starts and stops, fast reacts at once, normal is in between
- Following stays precise on a phone that was not restarted for days, uses less memory, and does less when the phone gets hot
- With "Keep following without a picture", the gimbal also follows while another menu of the app is open
- Somebody who is followed is centred and focused on by the eyes. Head and shoulders only help to hold on to them
- The gimbal used last connects by itself while the app is open, which can be switched off
- The gimbal can no longer get one more push just after following was switched off
- When somebody is tapped, only people are taken for them, and nobody on a poster. Things are followed as before
- The frame disappears as soon as the subject is lost
- Following remembers what else in the room looks like the subject, and does not take it for the subject later
- The gimbal no longer goes up or down when it lost the subject
- The gimbal no longer turns past somebody who stopped right beside the picture, and recognises them anywhere in it
- A setting that keeps following locked on its subject, on by default
- Importing new photos without opening the app, by a button in the notification or by itself
- The newest test build as `cc-debug.apk`, to download without a GitHub account
- Tap anything in a photo to change only that, "Pick a white", and a strength for automatic changes and presets

### Changed
- *+ Add* and *− Remove* are on the page for selecting from the beginning, and go on with what was selected last
- Messages over the live view leave after five seconds
- Centring only pan, tilt or rotation is one quick turn instead of a slow movement
- The four buttons beside the stick have one size and stand beside the middle of the ring
- One round pad for the gimbal, which shows the horizon and the direction like a look through the camera. The curve below it rotates the picture, two short taps make it level, and a finger that goes almost straight to a side turns only to that side
- Focus points are made, chosen and played right below the live view, without a page that covers the picture
- Focus points and places of the gimbal are numbers on a line with the time between them, and shortcuts a list with one line for each step
- The settings are sorted into pages, such as *Import and gallery*, *Shooting* and *Buttons and automation*, instead of one long list
- Imports no longer show in the phone’s gallery, unless you choose it. The library offers to move earlier ones out of it, and their ratings and edits stay
- The editor looks for people first, then for what stands out, and prefers what is in focus to a blurred wall. If there is no clear subject, it says so
- The stick of the gimbal is faster, answers small movements sooner, stops sooner, and is equally fast up and down
- Shorter texts, such as “Battery 80%” and “Location on”
- The gimbal starts and stops softly, whether it follows somebody or is turned with a stick, and is told its speed as often as in DJI's app
- The gimbal has one clear page with a large stick, and three pages behind it for everything else
- The buttons for full screen, lock and following are above the live picture instead of on it, and in landscape the wheel is right beside it
- The live view is as large as possible, also upright. The histogram is small and in the corner
- Zoom is a button next to aperture and ISO. Monitor, Look, Takes and More fit without scrolling
- A setting that is only on or off switches when it is tapped again
- Photo details are sorted and only show what means something
- Raised hands are found further away, in Log pictures, and with cameras that do not report faces
- Three ways to find the subject: the camera's focus, this phone by shape and colour as before 0.19, or a neural network as an experiment
- A lost subject is only followed again after it was recognised several times, and white or grey things are not taken for it so easily
- The gimbal follows more gently, and never faster than chosen
- New logo
- GPS runs every 20 seconds while walking instead of every 5, and not at all while standing still. The Bluetooth connection for it saves battery too
- The location notification stays while a camera is connected, and for 15 minutes after that
- Automatic changes and colour correction were written anew
- The viewer has fewer buttons and covers the whole app, and the editor goes on where it was left
- One calm slider at a time in the editor

### Fixed
- In the editor, every touch said *Nothing clear found there* after all of a selection was removed or undone while *− Remove* was on
- A thing that was lost is found again when it comes back closer, further away, or from a side that was seen before
- The gimbal shot up when somebody right in front of the camera was not recognised for a moment
- A thing that is followed is outlined where it was tapped, and no longer swapped for the face of somebody beside it
- Things beside or in front of somebody close to the camera can be tapped to follow them. Before, somebody was chosen instead
- Up and down, the gimbal turned too far after somebody who had just left the picture
- After *Discard*, a photo that was opened again at once could show other edits
- Somebody who turned away or leaned back was noted as a stranger and then refused for seconds, although nobody else was there
- A camera that answered with an empty list once was said not to offer a choice of Wi-Fi band
- After an update, the app no longer opens a photo again that is gone
- The bar of a finished import no longer hides the button for the next one
- Following took things on a table for the person it had lost. Now it needs to see a face, or somebody who moves
- The gimbal went down right before and after it lost somebody, because it believed that they had dropped
- Switching to 5 GHz before an import did nothing when the camera refused at first. Now it is asked again
- The app opened the last photo from another app again by itself, even if it was deleted by then
- Tapping something in a photo selected the top left corner instead
- JPEG copies of some RAW files, such as those of the Sony α7 III, were as small as the picture inside them
- After a photo was turned, the frame for cropping kept its old shape and reached beyond the photo
- A tap on the name of a preset did nothing
- Copies of photos from other folders were all called “photo”
- Most RAW files that are not from Sony were left out when photos were copied over a USB cable, without a word about it
- Settings could show an old value when a page was opened in the moment something was saved
- The notification about the location stayed after the time at which it said it would end
- Following forgot its subject while it was paused
- A tap did not focus while the camera was in manual focus
- A library for neural networks brought along a part that could send statistics to its maker. It is removed, and a test looks for such parts
- The app asked whether to receive photos although none were chosen on the camera. Now it asks the camera itself first
- While recording in full screen, buttons lay on top of each other, and on half a screen the controls were cut off
- An import in the background that was stopped no longer counts as complete, which had left photos behind on the camera for good
- Copies of photos above 26 megapixels are no longer made smaller without saying so, and every copy is opened once more before it counts as saved
- A full phone says so instead of failing file by file, and the phone stays awake while files arrive
- Copies keep the copyright and author of the photo
- Raised hands and selecting by a tap never worked in release builds, because R8 broke MediaPipe
- After losing its subject, the gimbal could turn on at nearly full speed and tip the camera over
- Sending locations kept the phone awake all day, also while the camera was off
- Touching the navigation bar threw edits away
- Opening the details of a photo closed the app
- The gimbal swung up and down while following, above all with long lenses
- Leaving the editor while it was still looking for the subject could crash the app

## 0.19.0 – test build only

### Added
- New photo editor with masks, automatic selection, curves, mixer, grading, perspective, presets, history, versions and batch editing
- Export as JPEG, PNG or TIFF, with a choice of size and whether the location goes along
- Take logger with marks, notes and exports for DaVinci Resolve, Final Cut Pro and spreadsheets
- Video player with jog wheel, shuttle, frame steps, loops, LUT, waveform, levels and comparison
- Full screen live view
- Zoom from the phone, and stabilisation, for Sony cameras that offer them
- Photo inspection, comparison, ratings and complete metadata
- Selecting several photos in the library
- Blackmagic cameras over Bluetooth, not tried on a camera yet
- Android 10 and 11

### Changed
- Time lapse and panorama moved from the accessories to the camera modes
- Holding a camera in the list opens its setup and lets you forget it

### Fixed
- The live view of GoPros showed only a few of the pictures that arrived (not tried on a camera yet)
- The burst button of older GoPros started a time lapse video

## 0.18.0
- RAW and HIF are developed with all their shades and take on the camera's own look
- A neural network follows subjects
- Guides to all protocols

## 0.17.0
- Time lapse, panorama, recording the live view, screen lock, volume buttons and game controllers
- Protune and the GoPro's own setup page
- Thermometer, vectorscope, and a photo over the live view

## 0.16.0
- Live view of GoPros
- Raising a hand starts following

## 0.14.0 to 0.15.4
- GoPro HERO5 to HERO8, and HERO9 and newer
- Calibrating the gimbal's motors
- Pictures of Sony cameras, loaded from Sony once

## 0.13.0
- Gimbal: sleep, wake and battery

## 0.12.0
- Creative looks and picture profiles

## 0.11.0 to 0.11.2
- Bursts are grouped, locked settings explain why
- Location per camera

## Before
- Connecting to Sony cameras, live view, shutter, settings, import, the first editor and viewer
- DJI RS 4 Mini: turning, positions and following a subject
- LUTs, camera setup, clock and location
