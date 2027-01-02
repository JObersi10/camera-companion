# DJI Ronin

How DJI's handheld gimbals are turned over Bluetooth. DJI does not document this. Tested with an
**RS 4 Mini**. Others may understand the same, but nobody has tried them with this app. See
[how sure is it](README.md#how-sure-is-it).

> **Careful.** A gimbal has strong motors and holds an expensive camera. Do not send commands that are
> not listed here. Record DJI's app first.

## Connecting ✅

Service `FFF0`: write to `FFF5` and subscribe to `FFF4`. The gimbal accepts one app at a time, so
DJI's has to be closed.

## Messages ✅

DJI's DUML format:

| Bytes | |
|---|---|
| `55` | Start |
| 2 | Length and version |
| 1 | Checksum of the first three |
| 1, 1 | From and to. The gimbal is `04` |
| 2 | A running number |
| 1 | Type, `40` when an answer is wanted |
| 1, 1 | Group and command, written as `04/01` below |
| … | Contents |
| 2 | Checksum of everything |

[`Duml.kt`](../../gimbal-dji/src/main/kotlin/app/jobersi10/cameracompanion/gimbal/Duml.kt) builds and
reads them, and its test holds real messages.

## Moving

| What | Command | Contents | Mark |
|---|---|---|---|
| Turn at a speed | `04/01`, about 23 times a second | Tilt, roll, pan as stick positions from 364 to 1684 with 1024 in the middle, then `00 00 02` | ✅ |
| Turn to exact angles | `04/14` | Pan, roll (counted like in the reports), tilt in tenths of a degree, `05`, the time in tenths of a second | ✅ |
| Centre | `04/4C` | `FE 01`. The answer `00` means accepted | ✅ |
| Push by hand | `04/0F`, three times | `14 01 xx`, `15 01 xx`, `16 01 00`, where `xx` is 1 for on | ✅ |

Full speed is about 53 degrees a second sideways, 101 up and down, and 177 for roll, measured on an RS 4 Mini. The angles come only once a second, so
whoever steers towards an angle has to reckon in between, and taking all of them for 32 made the gimbal swing to and fro. The gimbal stops by itself when the stick positions stop
arriving, which makes this the safe way to follow something.

DJI's app sends a new speed every 43 ms and lets it change little by little. With 66 ms and sudden changes, as this app did before, the
camera moved in small jerks. Now it sends every 40 ms, and [`SpeedSmoother.kt`](../../gimbal-dji/src/main/kotlin/app/jobersi10/cameracompanion/gimbal/SpeedSmoother.kt) rounds off
every change over about 0.08 seconds, and a stop much sooner, because the gimbal still moves on by itself after the last message: about 5 degrees
after a short push ✅

## State

| What | Command | Contents | Mark |
|---|---|---|---|
| Angles | `04/05`, once a second | 1800 minus tilt, roll, pan, in tenths of a degree. Roll goes down when it is told to go up | ✅ |
| Battery | `0D/02`, once a second | Percent in byte 21 | 📼 |
| Asleep | `04/27`, often | Lowest bit of the fifth byte | 📼 |

## Care

| What | Command | Contents | Mark |
|---|---|---|---|
| Sleep, wake up | `04/0F` | `23 01 01`, `23 01 00` | 📼 |
| Calibrate motors | `04/6A` | `00 01 01`. Then `04/6E` reports the progress in its fourth byte | 📼 |

## Not understood yet

- **Track with key points.** `04/62` with `0A` and the number of points runs a route, `02` goes to its
  start and `06` stops it. A point is five numbers: one unknown (430 so far), 20, roll, tilt, pan.
  Two recordings with different speeds would tell what the first one does.
- **Settings of `04/0F`:** `41` and `42` hold three values from 0 to 3, one per axis. `96` is a switch.
  `04`, `05` and `0D` are numbers. If you know which setting is which, please open an issue.

## Thanks

[rs4-remote](https://github.com/jonaskroedel/rs4-remote) (GPL-3.0) and
[rs4-mini-kit](https://github.com/dimpy123/rs4-mini-kit) found the way in. The latter has no licence, so
only its published facts were used.
