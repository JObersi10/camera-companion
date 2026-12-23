# What works with which device

Only what was really tried counts as tested here. If you own something from the second list, a
[report](https://github.com/JObersi10/sony-creators/issues/new?template=camera_report.yml) helps a lot, whether it works or not.

## Tested on a real device

| Device | Works | Not tried yet |
|---|---|---|
| **Sony α6700** (ILCE-6700) | Pairing, live view, touch focus, shutter, settings, import, temperature, setting up networks and clock | Panorama and time lapse, location in every situation |
| **GoPro HERO7 Black** | Connecting, live view, photos, video, all modes, Protune, import | Older sub modes one by one |
| **DJI RS 4 Mini** | Turning, following a subject, saved positions, sleep and wake, battery, calibration | Fast subjects with the new tracker |

The live view of the HERO7 used to show about 5 of the 29 pictures that arrive each second. This has been rewritten since, and is not tried yet.

## Should work, not tried

| Device | Why it should |
|---|---|
| Other Sony cameras for the Creators' App, such as α7 IV, α7C II, α7 V, α1, ZV-E1, ZV-E10 II, FX3, FX30 | They speak the same protocol, and the app only offers what the camera itself lists |
| GoPro HERO5, HERO6 and HERO8 | They describe themselves in the same way as the HERO7 |
| GoPro HERO9 and newer | GoPro publishes their interface as [Open GoPro](https://gopro.github.io/OpenGoPro/) |
| Blackmagic Pocket Cinema Camera 4K, 6K, 6K Pro and G2, URSA Mini Pro, and others with Bluetooth | Blackmagic [publishes](https://documents.blackmagicdesign.com/DeveloperManuals/BlackmagicCameraControl.pdf) how they are controlled. Settings and recording only, without a picture |
| DJI RS 3, RS 3 Mini, RS 4, RS 4 Pro | They use the same messages, but motors and limits differ. Start slowly and keep a hand on the camera |

## Not possible at the moment

- Sony cameras from before the Creators' App, such as the α6000 and α7 II. They use an older interface.
- Following with the camera's own subject detection. The camera does not send where its subject is while recording.

## Phones

Android 10 or newer with a 64-bit processor. Every version runs the same features. On Android 10 and 11, looking
for cameras needs the location permission, because Android asks for it there. Automatic colours need Android 12.
