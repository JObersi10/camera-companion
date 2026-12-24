# The app for watches

🔄 Built for Wear OS 3 and newer, such as the Galaxy Watch 4. **Not tried on a real watch yet.**

It is a remote for the app on your phone, which does all the work. The phone has to be nearby and connected to the camera.

| Page | What is on it |
|---|---|
| Camera | A small live picture, the shutter, recording, time and battery |
| Takes | Scene and take, and marks for good, favourite and bad |
| Gimbal | Turning, following, pausing. Needs the app open on the phone |
| Settings | ISO, shutter speed and aperture, step by step |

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
seconds. Without that, the phone sends nothing, so a watch in a drawer costs no battery. The code is in [`wear`](../wear) and [`WatchServer.kt`](../app/src/main/kotlin/io/github/jobersi10/cameracompanion/WatchServer.kt).
