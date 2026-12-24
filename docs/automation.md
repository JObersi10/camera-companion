# Tasker, MacroDroid and other apps

🔄 Built and tested on a computer. **Not tried with the real Tasker or MacroDroid yet.**

Other apps on your phone can work the camera, and can react to what it does. A few ideas:

- Tap an NFC sticker on the tripod to start your interview shortcut.
- Turn on *Do not disturb* while the camera records, and off again afterwards.
- Hear "battery low" in your headphones when the camera is at 15 %.
- Switch on a smart plug with your lights when the camera connects.

## Turning it on

*Settings → Buttons, pedals and controllers → Tasker, MacroDroid and other apps → Allow automation.*

It is off at first, because **every app on the phone can use it once it is on**. Other apps are told what happens, but get no pictures, places
or names of cameras. Nothing goes over the internet.

## Telling the camera what to do

**The easy way.** Choose Camera Companion from a list, and then what it should do:

- **Tasker**: *Add action → Plugin → Camera Companion*, then the pencil.
- **MacroDroid**: *Add action → Tasker/Locale Plugin → Camera Companion*.

Your [shortcuts](shortcuts.md) are in that list too, so one action can do a whole camera move.

**With an intent.** For apps without plugins. Send a broadcast to the package `io.github.jobersi10.cameracompanion`. Its action is
`io.github.jobersi10.cameracompanion.action.` followed by one of these:

| Name | What it does |
|---|---|
| `PHOTO` | Takes a photo |
| `RECORD_START`, `RECORD_STOP` | Recording |
| `SHORTCUT` | Runs a shortcut. Its name goes into the text extra `name` |
| `SHORTCUT_STOP` | Stops it |
| `CONNECT` | Connects the camera that was used last. The app has to be open, see below |
| `DISCONNECT` | Ends the connection |
| `FOLLOW_START`, `FOLLOW_STOP` | The gimbal follows the largest face. Needs the app open in the background at least |
| `CENTER` | Centres the gimbal |
| `MARK_GOOD`, `MARK_BAD`, `MARK_FAVOURITE` | Marks the take that is being recorded |

From a computer, for trying it out:

```bash
adb shell am broadcast -p io.github.jobersi10.cameracompanion -a io.github.jobersi10.cameracompanion.action.SHORTCUT --es name "Reveal"
```

## Reacting to the camera

Wait for an intent (*Tasker: Event → System → Intent Received. MacroDroid: Trigger → Intent Received*). Its action is
`io.github.jobersi10.cameracompanion.event.` followed by one of these. The app shows the full names, and copies one when you tap it.

| Name | What comes along, as text |
|---|---|
| `CONNECTED` | `model`, if the camera says it |
| `DISCONNECTED` |  |
| `PHOTO_TAKEN` | Only photos that were taken with the phone, because cameras do not report the others |
| `RECORDING_STARTED`, `RECORDING_STOPPED` | Also when it was started on the camera |
| `IMPORT_DONE` | `count` |
| `IMPORT_INCOMPLETE` | `missing` |
| `GIMBAL_CONNECTED`, `GIMBAL_DISCONNECTED` |  |
| `FOLLOWING_STARTED`, `FOLLOWING_STOPPED` |  |
| `SHORTCUT_DONE`, `SHORTCUT_FAILED` | `name` |
| `BATTERY_LOW` | `percent`, once the camera is at 15 % or less |
| `COMMAND_FAILED` | `command`, the action that was not possible |

## What does not work

- **Connecting while the app is closed.** Android does not let an app begin that from the background. Let Tasker or MacroDroid open Camera
  Companion first, wait two seconds, and then connect. Once connected, everything else works in the background.
- **Following and focus points without the app.** They need the picture. Shortcuts that use them begin only while the app is still open, also
  behind other apps.
- The app must have been opened once since it was installed, or stopped in Android's settings. Android passes nothing on before that.
