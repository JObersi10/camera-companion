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

## The network they share

Two modes, chosen once when several cameras are set up. Nothing of this has been tried.

| | **A network that is there** | **The phone's hotspot** |
|---|---|---|
| For | At home, in a studio | Outside, and everywhere without a router |
| Good | The phone keeps its internet and saves battery. Reaches further with a good router | Nothing else to carry. Always the same name, so cameras find it again |
| Bad | Guest networks often keep devices apart, and hotels want a login page. Neither works | The phone does all the work: heat and battery have to be measured. It allows only a few devices, and may use mobile data |
| The app can | Use the Wi-Fi that the phone is in already | Only open Android's page for it, because apps may not switch on the normal hotspot. Android lets apps make a network of their own, but its name and password are usually new each time, and would have to be typed into every camera again |

A small travel router is the first mode too, and likely the most reliable one outside.

**All in the network of one camera?** It would be the nicest, with nothing to set up, but probably does not work. A GoPro lets
[only one device](https://gopro.github.io/OpenGoPro/docs/faq) into its Wi-Fi, and a Sony camera's is made for one phone as well. Trying it with a second camera takes a few
minutes, so that comes before it is ruled out.

**Cameras that cannot join**, such as a GoPro HERO7, keep their own Wi-Fi. Some phones can be in one Wi-Fi and run a hotspot at the same time, so one such camera could still
be there. Otherwise it is controlled over Bluetooth, without a picture.

**Setting it up**, once for each camera:

1. *Where are you filming?* At a place with Wi-Fi, or anywhere with the phone's hotspot
2. The app checks the network: 5 GHz or not, and whether devices can see each other. It says so before anybody types a password into a camera
3. *Add a camera.* A GoPro HERO12 or 13 is told the network over Bluetooth, by the app. On a Sony camera, its owner chooses the network in the menu and types the password there
   once, while the app shows each step for that model
4. The app finds the camera in the network, and it is paired, or asks for its user name and password. Those stay on the phone, encrypted
5. Next time, everything connects by itself. A camera that does not appear within a few seconds is named, with what to look at

**To try first, in this order**: the α6700 in a home network; the same with a hotspot; a second camera in the Wi-Fi of the first; hotspot and the Wi-Fi of a GoPro together; an hour
with two pictures, for heat and battery.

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
