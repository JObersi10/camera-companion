# Sony over Bluetooth

What newer Sony Alpha cameras offer over Bluetooth Low Energy. Tested with an α6700.
See [how sure is it](README.md#how-sure-is-it) for the marks.

## Finding a camera ✅

Cameras announce themselves with manufacturer data for company `0x012D`. After it:

| Bytes | Meaning |
|---|---|
| `03 00` | This is a camera |
| two further on | A model code of two characters |
| then, in threes | A tag and two bytes of flags |

| Tag | Flags |
|---|---|
| `0x21` | `0x80` can be switched on over the air, `0x40` is on, `0x20` and `0x10` Wi-Fi handover supported and enabled |
| `0x22` | `0x80` and `0x40` pairing supported and open, `0x20` and `0x10` location supported and enabled |
| `0x23` | `0x80` remote control, `0x10` picture transfer, `0x02` can send photos chosen on the camera, `0x01` this is turned on 📖. It says nothing about whether photos are waiting ✅ |

A camera goes on announcing itself while it is off, and accepts connections then too. To react to a camera being
switched on, look at `0x40` of tag `0x21` 📖. `switchedOnPatterns` turns that into filters that the Bluetooth chip
checks by itself. While a phone is connected, the camera does not announce itself.

Pairing uses Android's normal bonding. The camera must have its pairing screen open once.

## Services

They follow the form `8000XX00-XX00-FFFF-FFFF-FFFFFFFFFFFF`, where `XX` is:

| `XX` | For |
|---|---|
| `EE` | Pairing |
| `CC` | Controlling and setting up the camera |
| `DD` | Location |
| `BB` | Another data channel, not used here |

The names below, such as `CC08`, are the 16-bit numbers of characteristics.

## Photos chosen on the camera 📖

No announcement tells it. Connect, read `CC03` and subscribe to it: four bytes, of which the last is 2 when photos were
chosen on it to be sent, and 1 when not. It then waits until its Wi-Fi is started.

This app once took the flag `0x01` of tag `0x23` for a request, and asked whenever the camera was on. Over Wi-Fi, the property `0xD1D8` over
Wi-Fi tells the same. ✅

## Battery 📖

`CC10` can be read and subscribed to. The fourth byte is 2 when the camera knows. The lowest bit of the fifth says whether there
is a battery, and bytes 11 to 14 hold its percentage, the highest first. A second battery in a grip has its own four bytes after it.

## Starting the camera's Wi-Fi ✅

1. Subscribe to `CC09`, which reports the state. Each record has a length, a type of two
   bytes, and data. Type 1 holds the state (0 off, 1 starting, 2 on, 3 stopping) and an
   error, where 5 means there is no memory card.
2. Write `01` to `CC08`.
3. When the state is 2, read the name from `CC06` and the password from `CC07`. Both start
   with three bytes to skip.
4. `CC0C` may hold the address of the access point.

Then join that network and go on with [Sony over Wi-Fi](sony-wifi.md). Keep Bluetooth connected.

## Clock ✅

Write date, time, time zone and daylight saving to `CC13`. The answer arrives on `CC0E` as
setting 4.

## Wi-Fi band ✅

Read `CCAB`, write `CCAC`, and wait for setting 16 on `CC0E`. The camera refuses while its
Wi-Fi is on or starting, and for a moment after it was used, although it then says that its Wi-Fi is off already.
The app asks again every two seconds, up to six times. ✅ Right after a connection ended, the list of characteristics can arrive empty once, as if the camera
offered nothing. A new connection brings all of it. Changing from 5 GHz to 2.4 GHz and back, and importing over 5 GHz, were tried on an α6700.

## Location ✅

Works without Wi-Fi, and even while nothing else is connected.

1. Write `01` to `DD30` and `DD31`.
2. Read `DD21`. Bit 1 of byte 4 says whether the camera wants the time zone too.
3. Write the position to `DD11` every few seconds: 91 bytes, or 95 with the time zone, with
   the highest byte first.
4. Write `00` to both when done.

How long the camera keeps a position when nothing new comes is not known. This app sends every 5 seconds while the phone
is awake, and about every 20 to 30 seconds while it sleeps. **Whether that is always enough has not been tried yet.**

`LocationPacket` builds the message, and its test shows every field.

## Adding a Wi-Fi network 📖

Name, password, security, addressing and priority go to `CC73` to `CC77`. `CC72` starts it,
and `CC71` answers.

## Thanks

[alpha-gps](https://github.com/Saschl/alpha-gps) (GPL-3.0) documented much of this first.
