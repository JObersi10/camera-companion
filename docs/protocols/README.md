# Protocols

How this app talks to cameras and gimbals, written down so that others can build on it.

| Guide | What it covers | Tested with |
|---|---|---|
| [Sony over Bluetooth](sony-bluetooth.md) | Finding, pairing, starting Wi-Fi, clock, location, networks | α6700 |
| [Sony over Wi-Fi](sony-wifi.md) and [over a USB cable](sony-usb.md) | PTP/IP: live view, shutter, settings, files, LUTs, timecode | α6700 |
| [GoPro](gopro.md) | HERO5 to HERO8, and the published interface of HERO9 and newer | HERO7 Black |
| [Blackmagic](blackmagic.md) | Settings and recording over Bluetooth, from the published manual | Nothing yet |
| [DJI Ronin](dji-ronin.md) | Turning, exact moves, sleep, battery, calibration | RS 4 Mini |
| [Sony's photo files](sony-files.md) | What is inside HIF and ARW, and how to open it well | α6700 |

## How sure is it?

Every fact carries one of these marks:

- **✅ Seen working**: this app did it with a real device.
- **📼 Recorded**: seen in the traffic between the maker's own app and a real device.
- **📖 Read**: found by studying the maker's app or another open project, and not tried here.

Please keep the marks honest when you add something. A wrong ✅ costs the next person hours.

## The rules

- **Facts only.** Numbers, orders and meanings are written in our own words. No code,
  text or pictures of Sony, GoPro or DJI belong in this repository.
- **Never publish recordings.** They hold names, serial numbers and passwords.
- **Do not send unknown commands to a gimbal.** Motors hold an expensive camera. Record
  what the maker's app sends first.

## Recording Bluetooth yourself

1. On the phone, open **Developer options** and set **Enable Bluetooth HCI snoop log** to
   **Enabled**.
2. **Restart the phone.** Switching Bluetooth off and on is not enough.
3. Use the maker's app, one action at a time, and write down when you did what.
4. Run `adb bugreport`. The recording is inside at `FS/data/log/bt/btsnoop_hci.log`, and
   Wireshark opens it.
5. Set the option back to **Disabled**, because it stores all Bluetooth traffic of the phone.
