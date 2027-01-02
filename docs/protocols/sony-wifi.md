# Sony over Wi-Fi

Newer Sony cameras speak PTP/IP on their own Wi-Fi: the Picture Transfer Protocol over TCP,
with many numbers of Sony's own. Tested with an α6700. See
[how sure is it](README.md#how-sure-is-it) for the marks, and
[Sony over Bluetooth](sony-bluetooth.md) for how to get onto that Wi-Fi.

## Opening a session ✅

TCP port 15740, first for commands and then a second connection for events. The camera may send
probes on either, which have to be answered.

| Step | Operation | Why |
|---|---|---|
| 1 | `0x1001` | Lists what the camera supports, and its model |
| 2 | `0x923A` | Two description files with the version and the address of the live view |
| 3 | `0x9210 (1, 2)` | Opens a session for shooting **and** files, from version 4 on. Older cameras: `0x1002 (1)` |
| 4 | `0x9201 (1)`, `0x9201 (2)` | Sony's handshake |
| 5 | `0x9216` | Vendor version. From 310 on, commands and settings take one more parameter: 1 |
| 6 | `0x9202 (300)` | Lists all properties and controls |
| 7 | `0x9201 (3)` | The camera now accepts remote control |

## Settings ✅

- `0x9209 (0)` lists every property with its value and the values it accepts right now.
- Event `0xC203` announces changes. `0x9209 (1)` then lists only those.
- `0x9205 (property)` writes a value, in the property's own size.

A property that cannot be changed at the moment says so, and the app shows a lock.

| Property | Setting |
|---|---|
| `0x5007`, `0xD20D`, `0xD21E` | Aperture, shutter speed, ISO |
| `0x500E` | Mode. The lower 16 bits name it, the upper ones its family |
| `0xD25A` | Who decides the mode: 0 the dial, 1 the phone |
| `0x5010`, `0x500A`, `0x5005`, `0x5013` | Exposure compensation, focus mode, white balance, drive mode |
| `0xD23F`, `0xD0FA`, `0xD0FB` to `0xD102` | Picture profile, creative look, and its fine tuning |
| `0xD251` | Heat 📖: 0 fine, 1 getting hot, 2 too hot. There is no temperature in degrees |
| `0xD0D9` | Stabilisation 📖: 1 off, 2 on. Listed by [libgphoto2](https://github.com/gphoto/libgphoto2). Not every camera offers it |
| `0xD25B`, `0xD25D` | Whether zooming is possible, and how far it is 📖: number of parts, current part, percent in it |
| `0xD00B` | Focal length in thousandths of a millimetre ✅. Percent instead if `0xD029` says so 📖. Not every camera offers it |
| `0xD25C` | How much the camera enlarges by itself, 1000 for not at all 📖 |
| `0xD218`, `0xD249`, `0xD24A` | Battery in percent, photos left, seconds of video left |

All others are in [`SonyProperties.kt`](../../camera-sony/src/main/kotlin/app/jobersi10/cameracompanion/sony/protocol/SonyProperties.kt).

## Taking photos ✅

Operation `0x9207` works buttons. Value 2 presses, 1 releases.

| Control | Button |
|---|---|
| `0xD2C1` | Shutter pressed halfway |
| `0xD2C2` | Shutter pressed fully |
| `0xD2C8` | Record |
| `0xD2D1` | Moves the focus by one step in manual focus, as a number of 16 bits: 1 to 7 further away, −1 to −7 nearer. The camera does not say how far a step is or where the lens is. 📖 Offered by the α6700 ✅ |
| `0xD2DD` | Zoom, one signed byte: 1 in, -1 out, 0 stop 📖 |

Always release both, also after an error. Event `0xC206` confirms the photo. **Without it nobody
knows whether a photo was taken, so never repeat the press by yourself.**

While its switch is on video, the α6700 accepts both presses, but takes no photo and sends no `0xC206` ✅ The app then waits 3 seconds
instead of 35, and says why.

## Focus by touch ✅

Control `0xD2E4` takes 32 bits: the column from 0 to 639 in the upper half, the row from 0 to 479
in the lower half, whatever the shape of the picture. `0xD2E5` ends it. Property `0xD213` tells
the result: 2 or 6 in focus, 3 or 7 failed, 5 searching.

## Live view ✅

Control `0xD313` starts it. The pictures then come over HTTP without end, from the address in
property `0xD278`. Each is a JPEG behind a table with its place and length. It also carries what the
camera draws on its own screen:

- the tilt sensor, where `x` is near 0 when level, -92 held upright and 180 upside down
- focus points, faces and tracking boxes, each with a type, a state, and its middle and size on a grid

**Never use the card while the live view runs.** Sony's app keeps them apart as well.

## Video and time

| What | Where | Mark |
|---|---|---|
| Recording or not | Property `0xD21D` is 1 while recording | ✅ |
| Seconds since the start | Property `0xD261` | 📖 |
| Timecode of a finished clip | In the list of files, see below | 📖 |

There is **no timecode during the recording**. Afterwards, the entry of a video in the list of files
holds 19 numbers. The first two are the timecodes of its first and last picture, and the eleventh is
the number of pictures in a thousand seconds, such as 29970. A timecode has two decimal digits a
byte: hours in the lowest byte, then minutes, seconds and pictures. Bit 30 marks drop-frame.
The same numbers are in the `LtcChangeTable` of the XML file that the camera writes next to each clip.

## Files ✅

| Operation | Gives |
|---|---|
| `0x923B (slot)` | The dates on which something was taken |
| `0x923C (time low, time high, count, slot, 1)` | What was taken from a time on |
| `0x923E (id low, id high, size)` | A thumbnail with size 1, or one for the screen with 2 |
| `0x923D (id low, id high, offset low, offset high, length)` | A part of the original file |

Times are local. Bursts share a group number, and the camera marks one photo to stand for all.
Reading in parts means that an import can go on after a lost connection.

## Photos chosen on the camera 📖

"Send to Smartphone" uses the same session as everything else. The camera stays at 0 % until the phone does this:

1. Property `0xD1D8` is 1 when there is a list of chosen photos. ✅
2. Press control `0xD30F`, which reserves the card. Property `0xD1D9` then changes from 1 to 2.
3. `0x923F` gives the list: a version (2 bytes), 2 unused, the time it was made (8), and the number of files (4).
   Each file has the slot (4), the photo (4) and the file (2) as in the catalogue, the length of the path (4) and the path,
   the format (4), the size (8), 32 bytes that name it, 1 byte that is 1 for a smaller copy, a number of marks (4) with
   1 byte each, 1 byte, and 4 bytes that say whether 20 more about a video follow.
4. Press `0xD310`, and read the files with `0x923D` like any other. After each, `0x923D` with offset 0 and length `0x80000001`
   says that it has arrived. Without that, the camera stays at 100 %.
5. Release `0xD310` and then `0xD30F`. The camera shows that it is done.

More photos can be chosen meanwhile. The camera then sends the event below with 1 again, and `0x923F` lists them too.

To stop it from the phone, send `0xD311` with the value 0, wait for event `0xC235` with 2, and then do step 5.

Event `0xC235` tells what happens on the camera: 1 started, 2 stopped, 3 paused. Standard commands for lists say that there
is no memory card, also after `0x9212`. ✅

## LUTs 📖

Upload a `.cube` file with `0x921A` and store it with `0x921B`. Event `0xC214` tells the result: 1 done,
3 bad name, 4 busy. Names of LUTs and looks come from `0x9215`.

## Open questions

- For some cameras Sony's app reads login details from Bluetooth `CC17` and sends everything through
  SSH. The α6700 did not need it. If a camera refuses port 15740, look there first.
- Deleting would be `0x100B`, but the α6700 does not list it.

## Things that end a connection

- An α6700 switches its Wi-Fi off about 2.5 seconds after the phone replaced its connection while a session was open, also when a new session
  was opened at once. ✅ This happens when Android remembers the camera's Wi-Fi: it joins by itself, and then puts the connection an app asked
  for in its place. So open nothing before that one is there.
- The camera shows either its live view or the contents of its card. A request for the card waits until the live view has ended. ✅

## Small versions of videos

With proxy recording switched on, the list of `0x923C` holds a second file of format `0xB982` in the entry of a video. The video itself has the
number 5. The app takes any other number for the proxy, and reads it with `0x923D` like every file. 🔄 The number was not seen on a camera yet.
