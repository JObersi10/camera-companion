# Third-party licences

The app itself is [GPL-3.0](../LICENSE). Before something new is added, its exact licence is checked, and whether it
sends anything anywhere. See [CONTRIBUTING](../CONTRIBUTING.md).

## In the app

| What | Licence | Used for |
|---|---|---|
| [AndroidX](https://developer.android.com/jetpack), [Jetpack Compose](https://developer.android.com/compose), Material 3 | Apache-2.0 | The app and its screens |
| [Media3](https://github.com/androidx/media) | Apache-2.0 | Playing videos |
| [Kotlin](https://github.com/JetBrains/kotlin), [coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Apache-2.0 | Everything |
| [libheif](https://github.com/strukturag/libheif), [libde265](https://github.com/strukturag/libde265) | LGPL-3.0 | HIF photos |
| [LibRaw](https://github.com/LibRaw/LibRaw) | LGPL-2.1 or CDDL-1.0 | RAW photos |
| [metadata-extractor](https://github.com/drewnoakes/metadata-extractor) | Apache-2.0 | Everything that is written in a file |
| [ExifTool](https://exiftool.org), its list of Sony lenses and where Sony hides the shutter count | GPL or Artistic | Photo details |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | MIT | Running neural networks |
| [MediaPipe](https://github.com/google-ai-edge/mediapipe) | Apache-2.0 | Hand signs, finding people, selecting what was tapped |

libheif, libde265 and LibRaw are unmodified. [CMakeLists.txt](../media/src/main/cpp/CMakeLists.txt) downloads their
official releases and checks them against a checksum, so anyone can build the app with other versions of them.

MediaPipe normally reports its use to Google. The library that does so is left out, and
[a stand-in](../gestures/src/main/kotlin) that does nothing takes its place.

The app for watches and the one for phones talk through [Google's Wear OS library](https://developer.android.com/training/wearables/data/overview) (`play-services-wearable`, Android Software Development Kit License). It hands
messages to the services that every phone with a watch has, and brings no statistics.

## Neural networks

They run on the phone. No picture leaves it.

| File | Source | Licence | Used for |
|---|---|---|---|
| `u2netp.onnx` | [U²-Net](https://github.com/xuebinqin/U-2-Net) by Xuebin Qin and others, as converted for [rembg](https://github.com/danielgatis/rembg) | Apache-2.0, MIT | Selecting the subject of a photo |
| `skyseg.onnx` | [Sky segmentation](https://github.com/xiongzhu666/Sky-Segmentation-and-Post-processing), © 2021 xiongzhu666, [converted](../tools/convert_sky_network.py) | MIT | Selecting the sky |
| `magic_touch.tflite` | [MediaPipe interactive segmenter](https://ai.google.dev/edge/mediapipe/solutions/vision/interactive_segmenter) | Apache-2.0 | Selecting what was tapped |
| `gesture_recognizer.task` | [MediaPipe gesture recognizer](https://ai.google.dev/edge/mediapipe/solutions/vision/gesture_recognizer) | Apache-2.0 | Hand signs |
| `blaze_face_short_range.tflite` | [MediaPipe face detector](https://ai.google.dev/edge/mediapipe/solutions/vision/face_detector) | Apache-2.0 | Following faces close to the camera |
| `pose_landmarker_lite.task` | [MediaPipe pose landmarker](https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker) | Apache-2.0 | Telling people from things while following |

## Only for tests

[JUnit 4](https://github.com/junit-team/junit4) (EPL-1.0) and [Robolectric](https://github.com/robolectric/robolectric) (MIT).

## Studied, not copied

The code here was written for this project. These helped to understand the devices, with thanks to their authors:

- [Saschl/alpha-gps](https://github.com/Saschl/alpha-gps) (GPL-3.0) for Sony cameras.
- [jonaskroedel/rs4-remote](https://github.com/jonaskroedel/rs4-remote) (GPL-3.0) for DJI gimbals. Two recorded messages from it are used in tests.
- [Open GoPro](https://github.com/gopro/OpenGoPro) (MIT) and [goprowifihack](https://github.com/KonradIT/goprowifihack) for GoPros.

Nothing from the apps of Sony, GoPro or DJI is part of this project: no code, pictures, texts or logos.
