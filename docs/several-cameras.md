# Several cameras at once

A plan. Nothing of it is built yet. It says what each kind of connection allows, and in which order it makes sense to build it.

## What stands in the way

Nearly every camera makes a Wi-Fi of its own, and a phone usually joins one of them at a time. So the picture of a second camera needs another way.

| Way | Pictures | Works with | How sure |
|---|---|---|---|
| Bluetooth | None, only recording, battery and card | Sony, GoPro, Blackmagic, several at a time | 📖 The app uses Bluetooth with all three, but never with two cameras at once |
| One camera over Wi-Fi, one over a USB cable | Two | A Sony at the cable, any other over Wi-Fi | Each way alone works ✅, both together are not tried 🔄 |
| One network that all cameras join | As many as the network and the phone can take | GoPro HERO12 and 13 ([camera on the home network](https://gopro.github.io/OpenGoPro/docs/faq)). Sony describes it for [some older cameras](https://helpguide.sony.net/dsc/1910/v1/en/contents/TP0002088374.html), for newer ones it has to be found out | 📖 |
| One more phone for each camera, which passes its picture on | One for each phone | Everything that the app supports | Only an idea. Needs the picture on a second phone first |

Starting together is never exact. GoPro names 20 to 500 milliseconds between its cameras. For editing, clips are lined up by timecode or by what they heard, which the app can do with two videos already.

## Steps

**1. Underneath.** The app knows one camera at a time (`AnyCameraClient`). It gets a list of them, each with its own connection, and one that is in front. Everything
that exists goes on working with the one in front. Battery and heat are measured with two connections before anything else is built.

**2. One button for all.** All known cameras with their battery, card and whether they record, and one button that starts and stops them, over Bluetooth. A camera that did not
start says so in red at once, because that is the worst that can happen. Useful without a single picture.

**3. Two pictures.** A Sony at the cable and another camera over Wi-Fi. Tap a picture to bring it to the front, where all controls belong to it.

**4. More than two.** Cameras in one network, with up to four pictures. The small ones get fewer pictures a second, so that the phone stays cool.

**5. Like one shoot.**
- The same white balance, shutter speed and frame rate for all, where they offer it, and a mark at every value that differs
- The clocks set together, and takes that hold the clips of all cameras, for a timeline with one track for each
- Shortcuts that name a camera: *all record, camera 2 zooms, all stop*
- Marking which camera was the good one while they record, for a first cut

## What it looks like

- **Grid**: all the same size. For watching
- **One in front**: a large picture with all controls, the others small below it. For one person who does everything
- **List**: no pictures, large states. For cameras that stand somewhere by themselves, and for Bluetooth alone

*One in front* is the best to begin with, because the live view stays what it is now. The grid is the same page with no camera chosen, and the list is what is left when there are no
pictures. So it is one page that changes with what is connected, and not three.

## What it will not do

Cut live between the cameras, or send a show to the internet. Other programs do that well.
