# Privacy

**This app collects nothing.** There is no account, no statistics, no crash reporting and no server of ours.

## What leaves the phone

| What | Where to | When |
|---|---|---|
| Shutter, settings and similar commands | Your camera or gimbal | While you use it |
| The time and, if you turn it on, your location | Your camera | Clock and location tagging |
| A request for a picture of your camera model | Sony's server for its camera apps, over HTTPS | Once per model, if the phone has internet |
| A question for the newest version | GitHub, over HTTPS | When you tap *Check for updates*, or once a day if you turn that on. Off at first. With *Beta updates*, it also asks for the newest development build |

If you use the app on a watch, it gets the live picture and the settings of the camera from your phone, through the Wear OS services of your phone. Nothing of it goes over the internet.

If you allow automation, every app on your phone can work the camera and is told when something happens, such as a recording. They get the model of the camera, and
the names you gave your shortcuts, but no pictures, places or other names. This is off until you turn it on.

The request to Sony holds the name of the model, such as "ILCE-6700", and nothing about you. Like any website,
Sony's server and GitHub see the internet address it comes from. The app does not tell them the model of your phone, which Android would do by itself. GoPro and other cameras are drawn by the app itself.

## What stays on the phone

- Photos and videos you import, in the phone's normal storage.
- Your edits, presets, ratings and take logs, in the app's own storage. Deleting the app deletes them.
- The Wi-Fi names and passwords of your cameras, also in the app's own storage, which other apps cannot read.
- Everything the neural networks look at. They run on the phone.
- A diary of what the app did in the last hours, such as when it lost whoever it followed. It lies in the app's own folder, holds no names, places or
  pictures, and is only for finding mistakes. It goes when the app is removed.

When you share or export a photo, you choose whether its location goes along.

## Permissions

| Permission | Why |
|---|---|
| Nearby devices (Android 12 and newer) or location (Android 10 and 11) | Finding cameras over Bluetooth |
| Location | Only for writing it into photos, and only once you turn that on |
| Where a photo was taken | Shown from the file itself. *Show on map* hands the place to the maps app of your phone, only when you tap it. The app has no map of its own, because that would tell a map service where you were |
| Location all the time | Optional. Lets that start by itself when your camera is switched on. Without it, a tap on the notification starts it. The position is only looked up while a camera is listening |
| Starting with the phone | Going on to look for your camera after a restart |
| Notifications | Showing an import or a connection that goes on in the background |
| Microphone | Only for voice notes in the take logger, and for the sound of recordings on the phone if you turn that on |
| Vibration | Telling you without a look at the screen that a photo was taken or somebody was lost |

Everything here can be checked: the app is open source. If you find something else, please
[tell us](security.md).
