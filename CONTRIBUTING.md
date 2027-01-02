# Contributing

Thank you for helping. Reports count as much as code, above all for cameras and gimbals that nobody here owns.

## Without programming

- **[Report a camera or gimbal](https://github.com/JObersi10/camera-companion/issues/new?template=camera_report.yml)**: what works and what does not.
- **[Ask for a new brand, and help to test it](https://github.com/JObersi10/camera-companion/issues/new?template=new_brand.yml)**: Canon, Nikon, Fujifilm, Panasonic, or whatever you own.
- **[Report a bug](https://github.com/JObersi10/camera-companion/issues/new?template=bug_report.yml)**. The log from the app's settings helps. It holds no passwords.
- **[Wish for a feature](https://github.com/JObersi10/camera-companion/issues/new?template=feature_request.yml)**, or say which one on the roadmap matters to you.
- **[Translate the app](docs/translating.md).**
- **[Describe a protocol](docs/protocols/README.md)**: how to record what a device says, safely.

## With programming

[AGENTS.md](AGENTS.md) explains the modules and how to build. It is written for coding agents, and just as useful for people.

1. For anything large, open an issue first, so that nobody works for nothing.
2. Keep a pull request to one topic, and say what you tried it on.
3. Run the tests and look at the pictures they draw in `app/build/screens/`.
4. Add tests for what can be tested without a device.

## With an AI

Very welcome, and how much of this app was made. The [README has a prompt to paste](README.md#with-ai) with the way of
working and the rules. You answer for what you send in:

- Read the changes, and only send what you understand well enough to explain.
- Try it on a real device, or say plainly that nobody did. An AI must never claim that something was tried.
- Say in the pull request that an AI helped.

## Add a camera brand

Pull requests for other brands are very welcome, also unfinished ones. Even just connecting is a good start.

1. Say so in [an issue](https://github.com/JObersi10/camera-companion/issues/new?template=new_brand.yml), so that people with the same camera find each other.
2. Write down how the camera talks in `docs/protocols`: from official documents, or [recorded safely](docs/protocols/README.md).
3. Make a module such as `camera-canon` that implements `CameraClient`. `camera-blackmagic` is the smallest example, `camera-gopro` one with a picture.
4. Add it to `AnyCameraClient.kt`. That is the only place where the app learns about a brand.
5. Offer only what the camera can do. The app hides the rest by itself.
6. Say in [what works](docs/camera-compatibility.md) what you tried on which camera, and what you did not.

## Rules that are not up for discussion

- **Nothing from the makers' apps.** No code, pictures, texts or logos of Sony, GoPro, DJI or others. You may study how a
  device talks and describe it in your own words.
- **Nothing is sent anywhere.** No statistics, no crash reporting, no accounts. See [privacy](docs/privacy.md).
- **Nothing private.** No serial numbers, passwords, recordings of traffic, or other people's photos.
- **Check licences first.** Everything must fit [GPL-3.0](LICENSE) and be listed in [third-party licences](docs/third-party-licenses.md).
- **No unknown commands to a gimbal.** It holds an expensive camera. See [the DJI guide](docs/protocols/dji-ronin.md).

## Style

Kotlin as in the [official conventions](https://kotlinlang.org/docs/coding-conventions.html). Comments say why, not what.
Texts in the app are short, plain English.

By contributing you agree to the [GPL-3.0](LICENSE) and the [code of conduct](docs/CODE_OF_CONDUCT.md).
