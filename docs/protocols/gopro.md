# GoPro

GoPros speak one of two languages over Wi-Fi. Bluetooth is the same for both. Tested with a
**HERO7 Black** (firmware 1.90). HERO9 and newer were built from GoPro's own description, and
**nobody has tried them with this app yet**. See [how sure is it](README.md#how-sure-is-it).

## Bluetooth ✅

The service is `FEA6`. Its characteristics start with `b5f9`:

| Number | For |
|---|---|
| `b5f90002`, `b5f90003` | Name and password of the camera's Wi-Fi, after bonding |
| `b5f90072`, `b5f90073` | Commands and their answers |
| `b5f90074` | Settings |
| `b5f90076`, `b5f90077` | Questions and their answers |

- Messages are cut into packets of 20 bytes with a counter. `GoProMessages.kt` does this.
- `17 01 01` starts the camera's Wi-Fi.
- `5B 01 42` every three seconds keeps a HERO9 or newer awake. **On older cameras the same number is
  the status light, so do not send it there.**

The phone then joins the Wi-Fi. The camera is always `10.5.5.9`.

## Which language?

Ask `http://10.5.5.9:8080/gopro/version`. Newer cameras answer. A HERO7 says 404.

## HERO9 and newer 📖

Published by GoPro as [Open GoPro](https://gopro.github.io/OpenGoPro/). Everything is plain HTTP on
port 8080, below `/gopro/`.

## HERO5 to HERO8 ✅

HTTP on port 80, below `/gp/gpControl`. **First of all, send this**, or a HERO7 leaves every other
question unanswered:

```
/gp/gpControl/command/wireless/pair/complete?success=1&deviceName=phone
```

| Address | Does |
|---|---|
| `/gp/gpControl` | Describes every setting with names, values and impossible combinations |
| `/gp/gpControl/status` | The state: numbered facts and numbered settings |
| `/gp/gpControl/setting/ID/VALUE` | Changes a setting |
| `/gp/gpControl/command/sub_mode?mode=0&sub_mode=4` | Mode (0 video, 1 photo, 2 burst and time lapse) and its kind, such as TimeWarp |
| `/gp/gpControl/command/mode?p=0` | Only the mode. **Avoid it:** a HERO7 answers mode 2 with a TimeWarp video |
| `/gp/gpControl/command/shutter?p=1` | 1 presses, 0 stops |
| `/gp/gpControl/command/setup/date_time?p=%1a%0c%17%01%0e%24` | Clock: year, month, day, hour, minute, second, each as one byte |
| `/gp/gpMediaList` | Everything on the card |
| `/gp/gpMediaMetadata?p=100GOPRO/GOPR0001.JPG` | A thumbnail |
| `:8080/videos/DCIM/100GOPRO/GOPR0001.JPG` | The file itself. Parts work with `Range`, but `HEAD` is refused |

Facts worth knowing, by number:

| Fact | Meaning |
|---|---|
| 1 | 1 with a battery inside, 0 when it runs on the cable alone |
| 6 | 1 when too hot. There is no temperature in degrees |
| 8, 10 | 1 while busy, 1 while recording |
| 13 | Seconds recorded so far |
| 33 | 0 when the card is fine |
| 34, 35 | Photos left, seconds of video left |
| 43, 44 | Mode, and the kind of the mode |
| 70 | Battery in percent |

**Protune** (setting 10 for video, 21 for photos, 34 for bursts) has to be on before ISO, shutter,
exposure, white balance, colour and sharpness can be changed.

The rules for impossible combinations come in three forms: many values of a setting (`values`), one
value (`setting_value`), or values of a fact (`status_id`).

## Preview ✅

Start it with `/gp/gpControl/execute?p1=gpStream&a1=proto_v2&c1=restart`, or on newer cameras with
`/gopro/camera/stream/start?port=8554`. H.264 video then arrives as an MPEG transport stream over UDP
port 8554. Older cameras stop after a few seconds unless they hear `_GPHD_:0:0:2:0.000000` every
2.5 seconds on that port.

## Time

There is no timecode over Wi-Fi. A GoPro whose battery was empty starts in 2016, so set the clock.

## Thanks

[goprowifihack](https://github.com/KonradIT/goprowifihack) (Apache-2.0) documented the older language.

## Small versions of videos

`glrv` in the media list is the size of the small copy that lies next to a video. It ends in `.LRV`, and begins with `GL` instead of `GH` or `GX` on
newer cameras. 📖 Not tried on a camera yet.
