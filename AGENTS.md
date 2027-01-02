# For agents that work on this project

If you work for somebody who wants to contribute, also read [CONTRIBUTING.md](CONTRIBUTING.md), and ask them before you push or publish anything.

Camera Companion is an open-source Android app that controls cameras and gimbals, imports their photos and
edits them. Start here, then read [ROADMAP.md](ROADMAP.md) for what is open and
[docs/protocols](docs/protocols/README.md) for how the devices talk.

## Modules

| Module | What it does | Depends on |
| --- | --- | --- |
| `core-camera` | Pure Kotlin. What every camera has in common, subject tracking, photo series, takes and timecodes | – |
| `camera-link` | Bluetooth and Wi-Fi plumbing shared by all cameras | `core-camera` |
| `camera-sony`, `camera-gopro`, `camera-blackmagic` | One brand each, behind `CameraClient` | `camera-link` |
| `gimbal-dji` | DJI RS gimbals over Bluetooth | `core-camera` |
| `tracking` | Neural networks on ONNX Runtime: finding the subject and the sky of a photo | `core-camera` |
| `gestures` | MediaPipe: hand signs, finding people and cutting out one of them, selecting what was tapped. Google's statistics are removed here | `core-camera` |
| `media` | JPEG, HIF and RAW decoding (C++ with libheif, libde265 and LibRaw), metadata | – |
| `wear` | The app for watches. Shows what `WatchServer` in `app` sends, and asks it to do things. Both speak `WatchLink` from `core-camera` | `core-camera` |
| `app` | Screens in Jetpack Compose, the photo editor in `edit/`, the video player in `video/` | all |

A new brand is a new module that implements `CameraClient`. The app only learns about it in `AnyCameraClient.kt`.

## Building

JDK 17, Android SDK 36, NDK 28.2 and CMake 3.22.1. The first build downloads the C++ libraries.

```bash
./gradlew :core-camera:test :camera-sony:testReleaseUnitTest :camera-gopro:testReleaseUnitTest :camera-blackmagic:testReleaseUnitTest :gimbal-dji:testReleaseUnitTest \
  :media:testReleaseUnitTest :tracking:testReleaseUnitTest :app:testDebugUnitTest :wear:testDebugUnitTest \
  :app:lintRelease :app:assembleRelease :wear:lintRelease :wear:assembleRelease
```

`ScreensTest` draws every screen with Robolectric and saves pictures to `app/build/screens/`. Look at them after
changing a screen. `ReadmePicturesTest` draws the pictures of the README into `app/build/readme/`; copy them to
`docs/images/` and, as PNG, to `fastlane/metadata/android/en-US/images/` when those screens change. `StorePicturesTest` draws the icon and banner for stores. `FakeCamera.kt` speaks Sony's protocol, so connections are tested without a camera.

## Rules

- **Keep out of people's personal files.** Never search for, open, copy or show photos, videos, backups or
  messages on someone's computer or phone unless they gave permission for exactly that. Test with drawn or
  public pictures.
- **Nothing is sent anywhere.** No statistics, crash reports or accounts. Neural networks run on the phone. A
  new library must not phone home; check what it brings along.
- **No code, pictures or names of files from the camera makers' apps.** Describe protocols in your own words in
  `docs/protocols`, and mark what was tried on a real device and what was only read somewhere.
- **Nothing private in commits, tests or docs**: no names of someone's camera or phone, serial numbers, network
  names, addresses, file paths from a computer, or photos.
- `Automation.kt` is open for every app on the phone. A new command there must do nothing while automation is off, and events must carry nothing private.
- Send a gimbal only the commands in [docs/protocols/dji-ronin.md](docs/protocols/dji-ronin.md). An unknown
  one could move it or change its firmware settings.
- Originals are never changed. Edits are kept as numbers and saved as copies.
- Buttons keep their shape and size when pressed. The live view is as large as possible. Scopes are small, in its corner, and never make it smaller.
- Texts live in `strings.xml`, in plain English, so that the app is easy to translate.
- Say plainly in the docs what has not been tried on a real device.
- After a change to what runs in the background, measure it and add a row to [docs/battery.md](docs/battery.md).
- Keep the root of the repository short. Everything that explains something belongs in `docs/`.

## Things that cost time before

- A GoPro HERO5 to HERO8 answers nothing useful until it is told that pairing is complete. Choose modes with
  `sub_mode`, because the plain mode command ends in the wrong one.
- When the phone remembers the camera's Wi-Fi, it joins by itself, and seconds later Android replaces that with the connection the app asked for. A Sony
  camera then switches its Wi-Fi off. `CameraNetwork` waits for its own connection, which is the one without `NET_CAPABILITY_INTERNET`.
- A camera's Wi-Fi has no internet. Anything that needs it has to wait or use mobile data.
- Sony cameras refuse settings that do not fit the current mode. Offer only what the camera lists.
- Sony's RAW files are opened by `ArwPreviews`. For all others, LibRaw says where the JPEGs lie (`RawFile.kt`). A CR2 looks like an ARW at first, but only its tiny
  thumbnail stands where Sony puts its previews.
- Android renames a file or loses sight of it when its type does not fit its ending. `galleryType` asks first whether the phone knows a kind of RAW.
- A test camera that sends nothing is asked again after pauses of real time, which takes longer than tests wait.
- Android cannot show Sony's HIF files, so they are kept out of the gallery and decoded by `media`.
- Try hands, selecting by a tap and photo details in a release build on a phone. Three times something was broken there only, by R8.
- A camera's live view arrives 0.7 to 1.1 seconds late. `DelayedAxis` learns how late from the background (`BackgroundShift`).
  Steering harder than `FORCE` and `MORE_FORCE` makes the gimbal swing when the delay changes.
- MediaPipe's interactive segmenter (0.10.35) wants the tapped point in pixels, although it is called normalized. Otherwise it selects the corner at
  the top left. Look at what is selected on a phone after every update.
- The network for subjects takes what stands out, which can be a blurred wall. `Focus` corrects that, and `isSure` tells a subject from a guess. Try
  changes with many public photos side by side, because what helps one spoils another.
- A RAW file can hold only a tiny JPEG (1616 pixels in an α7 III). Copies for keeping have to ask for `forFile`.
- In release builds R8 removes what is only found by name from C++. The `consumer-rules.pro` files protect it.
- After the last byte of a file, a Sony camera has to be told that it arrived (`0x923D` with length `0x80000001`). Else a transfer that was
  started on the camera stays at 100 %.
- The live view is late, so the camera must only be told to focus once everybody was still for that long. Before, it focused on the wall.
- Somebody who comes close grows as if the lens was zoomed. Where the camera names its focal length, believe that. Believing in a zoom that never
  was left the gimbal hardly tilting for the rest of the session.
- A Sony camera shows either its live view or its card. Whatever keeps the live view running makes the import page wait forever, so it has to be in `isCardBusy`.
- Somebody on a poster looks like a person to every finder. They give themselves away by never moving, and by their size:
  nobody shrinks to a tenth within a second. Check the size wherever a face is taken for somebody.
- The network for people also sees somebody in things on a table. Only a face or a movement tells them apart, see `People.hasFace`. A subject that
  suddenly drops is mostly such a mistake, so `DelayedAxis.fallPatience` waits before it tilts down.
- One picture that MediaPipe cannot cope with must not switch it off for good. Never give it a cut-out of a few pixels.
- MediaPipe and the native decoders do not run in tests on a computer. Code that uses them must survive that.
- A large face can be the subject although it was noted as a stranger, when a small one was followed by mistake. Whoever fills a third of the
  picture is taken without asking about colours (`VisualTracker.nearest`).
- A Sony camera's announcement only tells that it could send photos, not that some were chosen. Only `CC03` over a Bluetooth connection says that (`isWaitingToSend`).
- An import that was stopped has no failed files. Only `ImportState.isComplete` says that everything arrived.
- At a USB cable a Sony camera is not a camera until its owner chose a mode on its screen. In PC Remote its card is closed, and in MTP it cannot be controlled.
- ExifInterface turns every letter that is not plain English into a question mark. Write those as XMP with numbers.
- DaVinci Resolve finds the clips of an EDL by itself, but those of an FCPXML only in a folder that is chosen while importing.
- ONNX Runtime for Android (1.32) brings a content provider that starts with the app and can send statistics to Microsoft. The manifest of
  `tracking` removes it, and `NothingIsSentTest` looks for such parts of any library. Look at the merged manifest after every update.
- A sheet that can be pulled fights with a stick inside it, and springs while its content is scrolled. `GimbalSheet` only moves by its handle.
- After a Sony camera changed its Wi-Fi band, it does not start its Wi-Fi for a moment, and Android refuses the first attempt to join. Both have to be tried again.
- A test that ends in the middle of saving a setting makes every later test wait forever. Tests that use `CameraRepository`
  need the rule `FinishSaves`.
- A phone that steers the gimbal is held rather flat, with its back to the floor, where there is no left and right. `HeldPhone` takes the way it
  is held at first for level. Letting go there and starting anew made the gimbal climb with every movement.
- A Sony camera focuses on a tap in manual focus too, without saying so. Steps counted before that are worthless, so a focus point keeps its spot.
- Right after a Bluetooth connection ended, a Sony camera's list of services can be empty once. `whileListIsEmpty` connects anew before believing that something is not offered.
- The gimbal turns to an angle (`goTo`) at one constant speed, with a jerk at both ends. Movements that are filmed go through `Gimbal.play`, which steers by speed.
- MediaPipe's interactive segmenter takes trousers that look alike along from other people. `PersonCutter` asks the network for bodies whose place it is.
- Somebody is only a stranger if they and the subject are in the same picture. A head that turns away measures smaller, and was noted as somebody else in the very clothes of the subject.
- The gimbal page is part of the live view's page (`GimbalDock`), not a sheet. `DockPull` says how far it is pulled up, and is only read while something is laid out.
- Somebody who sits down is out of the late picture before the gimbal turned. `SubjectTracker.afterThem` goes after them, looks there for some seconds, and returns. Before, it searched to the side, where nobody was.
- A head that was measured too small for a moment made the real one look impossible, forever. Limits on what somebody can look like have to end after a while.
- Never keep somebody at the lower edge of the picture because they happened to be there (`inside`). Sitting down then counts as being in the right place.
- While it records, a Sony camera that is set to photos counts 0 photos left. That is no full card.
- A Sony camera often reports only what it tracks (`Tracking`), and no faces. Whatever waits for somebody has to look by itself (`seesSomebody`).
- A page that hides itself while the gimbal moves looks like a crash where no live picture is. The bar for stopping has to be somewhere (`RunningMotion`).
- Through a wide lens a turn moves the picture little, so speeds of the gimbal say nothing by themselves. Think in pictures a second (`reach`).
- Never draw a preview with `collectLatest` or `produceState` keyed by the value: each movement of the finger ends the drawing before it, so
  nothing is seen until it rests. `conflate().collect` finishes what it began, and then takes the newest.
- A page that slides is measured once before it has a width. Sizes that are worked out from it need a lower limit.
- A live view of 3 to 10 pictures a second with a good signal was a crowded 2.4 GHz band, not the app. `Live view:` in the log tells.
- Whoever leaves at a corner of the picture went sideways and down. Both axes have to go after them.
- Development builds tell their commit in the text of the release `dev` ("Built from …"), which `Updates` reads. The job `dev-release` signs them with the key of releases. Every release names its `Certificate`, which the app compares with its own.
- Android starts an app again after an update with the intent of before, without a word about it. What that points to may be gone (`isStillThere`).
- A slider's end is stronger than its number (`heavier`), but never warmth and tint, which have to make a picked white exactly white.
- DataStore before 1.3.0 can leave whoever begins to listen during a save with the old value until the next one. It looked like a flaky
  test for a while. `SavedForEveryoneTest` repeats that moment. Never go back to an older version.
- A test must not block the main thread (`runTest`, `runBlocking`) while it uses a `CameraRepository`, which saves there by itself. It hangs only when its class happens to run first.
- Run lint before calling something done. `readNBytes` passed every test, and would have crashed on Android 10 to 12.
- What is saved without waiting (`saveSoon`) has to be read in the same line, or a photo that is opened again at once shows older edits. Only a slow machine at GitHub showed it.
- A box around somebody close to the camera is half the picture. Whatever asks what was tapped has to use `Body.isMeantBy`, or things beside them cannot be chosen.
- What was told to the gimbal within the last delay is still under way, also once somebody is lost (`afterThem`).
- A thing in front of somebody must not learn their face (`VisualTracker.isThing`). Once it was lost, every face was taken for it.
- Right in front of the camera, a head is missed for half a second without going anywhere. Wait (`UNSURE_MILLIS`) before going after them.
- Builds for a phone that has a release on it must be signed with the same key, and the watch app too, or the two no longer talk to each other.
- A lost thing is searched from every side that was noticed (`sides`) and in five sizes, one after the other. All at once would miss pictures.
- A tool that needs something selected has to end when that is gone, whichever way it went (`leaveIfNothingIsSelected`). Undoing left *− Remove* on without a button to end it.
