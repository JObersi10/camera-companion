# The app for watches

For Wear OS 3 and newer. ✅ Taking a photo, recording, the stick for the gimbal and shortcuts work on a Galaxy Watch 4.
🔄 Settings, timer, zoom, focus and takes have not been tried on a real watch yet.

<img src="images/watch.webp" alt="The live picture with one button, the menu, one setting, and a stick for the gimbal" width="420">

It is a remote for the app on your phone, which does all the work. The phone has to be nearby and connected to the camera.

| Page | What is on it |
|---|---|
| Picture | The live picture and one button, which takes a photo or records, whatever the camera is set to. A tap on the picture hides the button |
| Menu, one swipe away | Only what works at the moment, with battery and photos left at the top |
| Settings | ISO, shutter speed, aperture, white balance and more. One value fills the screen, with − and +, and the bezel or crown changes it too |
| Gimbal | A stick to turn it, following, pausing and centring |
| Shortcuts | Start, continue and stop [shortcuts](shortcuts.md) |
| Timer | Counts down 3 or 10 seconds on your wrist, then takes the photo |
| Zoom, focus | Zooms while you hold it, focuses on the middle, or pulls to the next focus point |
| Takes | Scene and take, and marks for good, favourite and bad |

Swipe to the right to go back. The gimbal, shortcuts and zoom need the app open on the phone.

## Installing it

Both apps have to come from the same place, because the watch and the phone only talk to each other if both are signed with the same key.

1. On the watch, open *Settings → About watch → Software information* and tap *Software version* seven times.
2. In *Settings → Developer options*, turn on *ADB debugging* and *Wireless debugging*, and choose *Pair new device*.
3. On a computer with [Android's platform tools](https://developer.android.com/tools/releases/platform-tools) in the same Wi-Fi:

   ```bash
   adb pair <address and port that the watch shows>
   adb connect <address and port under Wireless debugging>
   adb -s <the same address> install cc-watch-debug.apk
   ```

4. Turn wireless debugging off again. It uses a lot of the watch's battery.

## How it works

Both talk through Google's Wear OS services on the phone, over Bluetooth. Nothing goes over the internet. While the app is open on the watch, it says hello every four
seconds. Without that, the phone sends nothing, so a watch in a drawer costs no battery. The code is in [`wear`](../wear) and [`WatchServer.kt`](../app/src/main/kotlin/app/jobersi10/cameracompanion/WatchServer.kt).
