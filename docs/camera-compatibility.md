# Camera compatibility

**[Did you try one? Tell us](https://github.com/JObersi10/camera-companion/issues/new?template=camera_report.yml)**, whether it works or not. That is how this page grows.

| | Meaning |
|---|---|
| ✅ | Works on a real device |
| 🔄 | Built, but nobody has tried it on a real device yet |
| ➖ | The app cannot do it with this brand, or the camera does not offer it |

[Cameras](#cameras) · [What the app can do with each](#what-the-app-can-do-with-each) · [Gimbals](#gimbals) · [Other brands](#other-brands) · [RAW files](#raw-files-of-other-makers) · [Watches](#watches) · [Phones](#phones)

## Cameras

| Camera | Status | Good to know |
|---|---|---|
| **Sony α6700** | ✅ | The camera this app is made with |
| Sony α7 IV, α7C II, α7 V, α1, ZV-E1, ZV-E10 II, FX3, FX30, and others for Sony's [Creators' App](https://creatorscloud.sony.net/) | 🔄 | Should speak the same protocol. The app only offers what the camera itself lists |
| Sony α6000, α7 II, and others from before the Creators' App | ➖ | They use an older interface |
| **GoPro HERO7 Black** | ✅ | Firmware 1.90 |
| GoPro HERO5, HERO6, HERO8 | 🔄 | They describe themselves in the same way as the HERO7 |
| GoPro HERO9 and newer | 🔄 | Built from GoPro's own [Open GoPro](https://gopro.github.io/OpenGoPro/) |
| Blackmagic Pocket Cinema Camera 4K, 6K, 6K Pro and G2, URSA Mini Pro, and others with Bluetooth | 🔄 | Built from the [published manual](https://documents.blackmagicdesign.com/DeveloperManuals/BlackmagicCameraControl.pdf). Settings and recording, without a picture |

## What the app can do with each

✅ in this table means tried on the **α6700** and the **HERO7 Black**. For other models of the brand, read it as 🔄.

| | Sony | GoPro | Blackmagic |
|---|:---:|:---:|:---:|
| Finding and connecting | ✅ | ✅ | 🔄 |
| Live view | ✅ | ✅ ¹ | ➖ |
| Taking photos | ✅ | ✅ | ➖ |
| Recording videos | ✅ | ✅ | 🔄 |
| Changing settings | ✅ | ✅ | 🔄 |
| Touch focus | ✅ | ➖ | ➖ |
| Focusing by hand, and pulling focus between points | ✅ ⁶ | ➖ | ➖ |
| Shortcuts | ✅ ⁷ | 🔄 | 🔄 |
| USB cable: connecting and live view | ✅ | ➖ | ➖ |
| USB cable: copying photos | 🔄 | 🔄 | 🔄 |
| Switching between 2.4 and 5 GHz | ✅ | ➖ | ➖ |
| Zoom | 🔄 ² | ➖ | ➖ |
| Stabilisation | 🔄 ² | 🔄 | ➖ |
| Heat warning | ✅ | ➖ | ➖ |
| Importing photos and videos | ✅ | ✅ | ➖ |
| Watching videos before importing them | ✅ | 🔄 | ➖ |
| Photos chosen on the camera come to the phone | ✅ ⁵ | ➖ | ➖ |
| Time lapse from the phone | 🔄 | 🔄 | ➖ |
| Panorama with a DJI gimbal | 🔄 | 🔄 | ➖ |
| Gimbal follows a subject | ✅ ³ | 🔄 | ➖ |
| Take logger | 🔄 | 🔄 | 🔄 |
| Setting the clock | ✅ | 🔄 | ➖ |
| Location in photos | ✅ | 🔄 ⁴ | ➖ |
| LUTs in the camera, adding Wi-Fi networks | 🔄 | ➖ | ➖ |
| Waking up when the camera is switched on, importing in the background | 🔄 | ➖ | ➖ |

¹ Used to show about 5 of the 29 pictures that arrive each second. This has been rewritten, and is not tried yet.<br>
² Only if the camera offers it over Wi-Fi.<br>
³ With the DJI RS 4 Mini.<br>
⁴ A GoPro with GPS writes it by itself. The app only turns that on or off.<br>
⁵ They arrive. That the camera ends the transfer by itself afterwards is built, but not confirmed yet.<br>
⁶ In manual focus, if the camera offers it. The α6700 does.<br>
⁷ Started from the watch. Not every kind of step was tried.

The photo editor and the video player work without a camera, with everything that is on the phone. Sony's HIF and ARW files open with all of their shades.

### RAW files of other makers

They can be opened, edited and exported, and copied from a camera at a USB cable. [LibRaw](https://www.libraw.org) develops them, and
[its list](https://www.libraw.org/supported-cameras) says which cameras it knows. ✅ means that a public photo of
a real camera was opened, edited and exported on a phone. **Copying from these cameras over the cable has not been tried** 🔄.

| Maker | Files |
|---|---|
| Canon | ✅ CR3 (EOS R), CR2 (5D Mark IV), CRW (D60) |
| Nikon | ✅ NEF (Z6III), NRW (P1000). Not those with *High Efficiency* compression, which only show the camera's JPEG |
| Fujifilm | ✅ RAF (X-T4). A copy in full size takes longest, because its sensor has a pattern of its own |
| Panasonic, Leica | ✅ RW2 (G9). 🔄 RWL |
| Olympus, OM System | ✅ ORF (OM-1). 🔄 ORI |
| Hasselblad, Epson, Mamiya, Kodak | ✅ 3FR (H3D-39II), ERF (R-D1), MEF (ZD), DCR (DCS Pro), KDC (Z1015) |
| Pentax, Samsung, Minolta | 🔄 PEF, SRW, MRW. Developed on a computer with a public photo of each, not tried on a phone yet |
| Phase One, Leaf, Hasselblad's other kind | 🔄 IIQ, MOS, FFF |
| Sony, before 2006 | ✅ SR2 (R1), SRF (F828) |
| Phones, drones and others | ✅ DNG (iPhone 12 Pro, DJI Mavic 3 Pro, Ricoh GR III). Not those with lossy or JPEG XL compression, which only show the JPEG inside |
| GoPro | GPR only shows the JPEG inside |

- Faults of the lens are only corrected for Sony.
- Canon's CRW files from around 2002 open, but show no photo details.
- Photos of more than 64 megapixels are developed at half their width, because phones do not give an app more memory. Their JPEG is shown in full size.
- Imports are kept in *Documents/Camera Companion*, where galleries do not look. The settings can show them in the gallery, or a JPEG copy of each. A kind of RAW that the phone does not know, often CR3, never shows there itself.
- Not possible yet: Sigma's X3F, TIFF and JPEG XL.

**Not possible at the moment:** following with the camera's own subject detection. The camera does not send where its subject is while recording.

## Gimbals

| Gimbal | Status | Good to know |
|---|---|---|
| **DJI RS 4 Mini** | ✅ | Turning, following, copying how the phone is turned, recorded movements, saved positions, sleep and wake, battery, calibration |
| DJI RS 3, RS 3 Mini, RS 4, RS 4 Pro | 🔄 | Should use the same messages, but motors and limits differ. **Start slowly and keep a hand on the camera** |

## Other brands

None of these can be controlled yet. Their photos can be copied over a USB cable, and [most RAW files](#raw-files-of-other-makers) open, both 🔄. What is missing is **somebody who owns one**. You do not have to program.

| Brand | Status |
|---|---|
| Canon, Nikon, Fujifilm, Panasonic, OM System, Leica, Insta360, DJI Osmo, and all others | ⬜ [Be the first](https://github.com/JObersi10/camera-companion/issues/new?template=new_brand.yml) |

Do you write Kotlin? [How to add a brand](../CONTRIBUTING.md#add-a-camera-brand).

## Watches

✅ Galaxy Watch 4. Others with Wear OS 3 or newer should work too 🔄. [What was tried](watch.md).

## Phones

Android 10 or newer with a 64-bit processor. Every version runs the same features.

- While the phone shows its screen on a TV, it may not find the camera's Wi-Fi. End that first, or switch Wi-Fi off and on.
- On **Android 10 and 11**, looking for cameras needs the location permission, because Android asks for it there. 🔄
- Automatic colours need **Android 12**.
