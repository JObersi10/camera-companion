# Several cameras at once

A plan. Nothing of it is built yet. It says what each kind of connection allows, and in which order it makes sense to build it.

## What stands in the way

Nearly every camera makes a Wi-Fi of its own, and a phone usually joins one of them at a time. So the picture of a second camera needs another way.

| Way | Pictures | Works with | How sure |
|---|---|---|---|
| Bluetooth | None, only recording, battery and card | Sony, GoPro, Blackmagic, several at a time | 📖 The app uses Bluetooth with all three, but never with two cameras at once |
| One camera over Wi-Fi, one over a USB cable | Two | A Sony at the cable, any other over Wi-Fi | Each way alone works ✅, both together are not tried 🔄 |
| One network that all cameras join: a router, or perhaps the phone's own hotspot | As many as the network and the phone can take | Many Sony cameras, among them the α6700, [according to Middle Control](https://www.middlethings.co/support/docs/compatibility/), which shows up to nine. GoPro HERO12 and 13 ([camera on the home network](https://gopro.github.io/OpenGoPro/docs/faq)) | 📖 Our app has not tried it. A Sony camera then wants to be paired, or a [user name and password](https://www.middlethings.co/support/docs/camera-control/sony-cameras/) |
| One more phone for each camera, which passes its picture on | One for each phone | Everything that the app supports | Only an idea. Needs the picture on a second phone first |

Starting together is never exact. GoPro names 20 to 500 milliseconds between its cameras. For editing, clips are lined up by timecode or by what they heard, which the app can do with two videos already.

## Steps

**1. Underneath.** The app knows one camera at a time (`AnyCameraClient`). It gets a list of them, each with its own connection, and one that is in front. Everything
that exists goes on working with the one in front. Battery and heat are measured with two connections before anything else is built.

**2. One button for all.** All known cameras with their battery, card and whether they record, and one button that starts and stops them, over Bluetooth. A camera that did not
start says so in red at once, because that is the worst that can happen. Useful without a single picture.

**3. Two pictures.** A Sony at the cable and another camera over Wi-Fi. Tap a picture to bring it to the front, where all controls belong to it.

**4. More than two.** Cameras in one network, with up to four pictures. The small ones get fewer pictures a second, so that the phone stays cool. First to find out: how a
Sony camera is reached there, and whether the phone's hotspot is enough, because outside there is no router. A picture that freezes is started again by itself, without touching the others.

**5. Like one shoot.**
- The same white balance, shutter speed and frame rate for all, where they offer it, and a mark at every value that differs
- The clocks set together, and takes that hold the clips of all cameras, for a timeline with one track for each
- Shortcuts that name a camera: *all record, camera 2 zooms, all stop*
- Marking which camera was the good one while they record, for a first cut

## What it looks like

One page that changes with what is connected:

- **One in front**: a large picture with all controls, the others small below it, or beside it when the phone is held sideways. The live view stays what it is now
- **Grid**: all the same size, with no camera in front. For watching
- A camera without a picture, such as one that is only connected over Bluetooth, keeps its place and shows large states instead

Each small picture shows its number, whether it records, how long its card lasts and its battery. A frame marks the camera that the controls belong to. Red is only for recording
and for what went wrong, so that it is seen from the corner of an eye.

- A tap brings a camera to the front. The pictures trade places, and no button moves
- The recording button says whether it is for *All* or for *This one*. After pressing it, every camera has to confirm. One that did not is named, with *Try again*
- *Match* copies chosen settings from the camera in front to the others, and shows before what will change. What a camera does not offer is left out, and named
- A place can be kept for all cameras together, and one tap brings all of them back to it
- A controller steers the camera in front, or always the same one

Some of this was learned from the help pages of [Middle Control](https://www.middlethings.co/support/docs/using-middle-control/live-view-multi-view/), a program for computers.

## What it will not do

Cut live between the cameras, or send a show to the internet. Other programs do that well.
