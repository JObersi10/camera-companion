# Sony over a USB cable

✅ tried on an α6700 · 📖 read somewhere · 🔄 built, not tried

The camera is a USB device with one interface of the class *still image* (6, 1, 1) and three pipes: one for sending, one for receiving and one for events. ✅
Over them runs the same PTP as over [Wi-Fi](sony-wifi.md), in the containers of the USB standard. The phone is the host, and needs no Bluetooth and no Wi-Fi.

## What the camera shows itself as

| Its menu says | Product number | What it can do | |
|---|---|---|---|
| Nothing chosen yet, it asks on its screen | `0x096F`, a HID device without a camera interface | Nothing. It waits for the choice | ✅ |
| Remote shooting (PC Remote) | `0x0E78` on the α6700 | Live view, shutter, recording, settings. Its card stays closed | ✅ connects |
| File transfer (MTP) | | Reading the card with Android's own `MtpDevice`, which works for any brand | 🔄 |

## Differences to Wi-Fi

- `GetDeviceInfo` and `OpenSession` have the transaction number 0. ✅
- There are no description files, so a plain `OpenSession` begins the session, and then the usual three steps of `0x9201`. ✅
- The live view is the object `0xFFFFC002`, fetched again and again with `GetObject`. The first numbers in it say where the JPEG begins and how long it is. ✅
- Connecting takes 30 milliseconds instead of ten seconds. ✅
- Commands of the camera for its card (`0x923B` and after) are not offered while it is controlled. ✅
