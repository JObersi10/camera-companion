# Blackmagic cameras

Blackmagic publishes how its cameras are controlled, in the
[Camera Control manual](https://documents.blackmagicdesign.com/DeveloperManuals/BlackmagicCameraControl.pdf). This
page is a short map of what this app uses. **Everything here is 📖 read, not tried on a camera.** If you own one, a
[report](https://github.com/JObersi10/camera-companion/issues/new?template=camera_report.yml) would help a lot.

## Bluetooth

Cameras with Bluetooth, such as the Pocket and URSA Mini Pro families, offer the service `291D567A-6D75-11E6-8B77-86F30CA893D3`.

| Characteristic | For |
|---|---|
| `5DD3465F-…` | Messages to the camera |
| `B864E140-…` | Messages from the camera |
| `6D8F2110-…` | Timecode, two decimal digits a byte |
| `7FE8691D-…` | State. Writing 1 switches the camera on, 0 off |
| `FFAC0C52-…` | A name for the phone, shown in the camera's menu |

The first time, the camera shows six digits that Android asks for. Right after that, it sends all of its settings.
It also reports every change that is made on the camera itself.

There is **no picture and no file transfer** over Bluetooth.

## Messages

The same messages go in both directions. All numbers are little-endian.

| Byte | Meaning |
|---|---|
| 0 | Which camera. 255 is every camera |
| 1 | Length from byte 4 on, without the filling at the end |
| 2, 3 | 0 |
| 4 | Group |
| 5 | Setting in that group |
| 6 | Kind of number: 0 nothing, 1, 2, 3 and 4 whole numbers of 1, 2, 4 and 8 bytes, 5 text, 128 a real number |
| 7 | 0 sets a value, 1 adds to it |
| 8… | The numbers, filled up with zeros to a multiple of four bytes |

A real number is sent as a 16-bit whole number and divided by 2048.

| Setting | Group, setting | Values |
|---|---|---|
| Autofocus now | 0, 1 | none |
| Aperture | 0, 2 | logarithm: f-number = √(2^value) |
| White balance | 1, 2 | kelvin, tint |
| Dynamic range | 1, 7 | 0 film, 1 video, 2 extended video |
| Recording format | 1, 9 | file rate, sensor rate, width, height, marks. Mark 1 means 23.976 instead of 24 |
| Shutter angle | 1, 11 | degrees × 100 |
| Shutter speed | 1, 12 | 50 for 1/50 s |
| ISO | 1, 14 | the number itself |
| Codec | 10, 0 | family, quality |
| Recording | 10, 1 | first number: 0 stop, 2 record |

## Over a network

Newer cameras also answer to plain web requests when they are on a network, as described in Blackmagic's
[REST API manual](https://documents.blackmagicdesign.com/DeveloperManuals/RESTAPIforBlackmagicCameras.pdf). The app does not use this yet.
