# Sony's photo files

What is inside the photos of an α6700, and how the app opens them. Everything here was seen in real
files.

## HIF

- A HEIF file with 10-bit HEVC in 4:2:2, as a grid of four tiles. **Android cannot open it**, not even
  on phones of 2025. `ImageDecoder` reads the size and then gives up.
- libheif with libde265 opens it: 6192×4128 pixels in about 0.65 seconds on a fast phone.
- Two smaller copies are inside, 1616×1080 and 320×212, which open in 80 and 8 milliseconds. Sony pads
  them to 1664×1088 and 320×256 but declares the smaller size, which libheif refuses. The app corrects
  the declared size and cuts off the padding.
- The editor works with all 10 bits.

## ARW

A TIFF file with three JPEGs and the data of the sensor.

- The JPEGs are 160, 1616 and 6192 pixels wide, so a sharp preview needs no RAW development. They are
  stored unrotated, with the rotation in the first directory.
- For editing, LibRaw develops the sensor data. A plain development looks **dark and flat** next to the
  camera's JPEG. The app therefore compares how brightness is spread in both and bends the RAW to match.
- The camera notes the faults of the lens in the sub-directory of the sensor data (tag `0x014A`):

| Tag | Holds |
|---|---|
| `0x7034`, `0x7035` | Colour fringes: a switch, then the numbers for red and blue |
| `0x7036`, `0x7037` | Distortion: a switch, then the numbers |
| `0x7031`, `0x7032` | Dark corners: a switch, then the numbers |

The first number of each list says how many follow. They stand at even distances from the middle to
the corner, the first one half a step out. A place is found at `distance × (1 + number / 16384)` for
distortion, and at `(1 + number / 2097152)` more for the fringes. With both applied, RAW and JPEG line up.
Correcting the corners as well made them brighter than in the camera's JPEG, so the app leaves that out.
