# Battery

What the app really used on a real phone. **Add a row after every change to what runs in the background**, so that it is
noticed when a version gets worse.

| Date | Version | Phone | Time covered | In the background | Used | What happened |
|---|---|---|---|---|---|---|
| 2026-12-23 | 0.19.0 | Android 16, 5000 mAh | 2 h 15 min since charging | 1 h 18 min as a service | 13 mAh, **0.26 %** | Location was asked for every 5 seconds. 551 Wi-Fi scans and 41 wake-ups for it, 9 min awake, GPS below 1 min |
| | 0.20.0 | | | | *not measured yet* | Expected: hardly any scans or wake-ups while no camera is on. The Bluetooth chip also looks for a camera that wants to send photos |

"Used" is Android's own estimate for the app.

## What costs battery, and what is done about it

| | |
|---|---|
| **Waiting for a camera** | The Bluetooth chip looks for it by itself while the app sleeps ([how](protocols/sony-bluetooth.md)) |
| **Location** | Only while a camera is connected. Every 20 s while walking, every 5 s while driving. Off after two minutes in one place, until a motion sensor notices that the phone moves |
| **Live view** | The most expensive part, because of Wi-Fi and the screen. It stops when the app is left, unless the settings say otherwise |
| **Hand signs** | Looks for hands about three times a second, now also while somebody is followed. 🔄 Not measured since then |
| **Files on their way** | Keep the processor awake until they arrived. 🔄 Not measured |
| **A watch** | Gets pictures only while its app is open. 🔄 Not measured |
| **Following without a picture** | Keeps the processor and Wi-Fi awake. Only runs while a gimbal follows somebody or the phone records |

## How to measure

1. Charge the phone, unplug it, and use the app as usual for a few hours.
2. On the phone: *Settings → Battery → Camera Companion*.
3. More exactly, with a computer:

   ```bash
   adb shell dumpsys batterystats --charged io.github.jobersi10.cameracompanion
   ```

   The line `UID u0a…` with the number of the app says how many mAh it used. The section with the same number lists scans, wake locks and alarms.
   **Do not publish the whole output.** It also says things about other apps.
