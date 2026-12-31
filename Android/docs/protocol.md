# Quadstellar Wi-Fi commands

The Java codec implements the local commands used by QuadStellar v1.3, Android package `app.gamer.quadstellar`, version code 26. It targets the original case with motorized vents. The [transport layer](transport.md) handles communication with the case. The codec itself has no network or pairing logic.

## Encoding commands

The methods below return payloads. Wrap each payload with `control(id, mac, millis, payload)` to build the complete command. Use the paired installation ID and the selected case’s MAC address.

| Method | Intended action | Full datagram |
| --- | --- | --- |
| `light` | Apply global settings or select motherboard control in mode 20 | 48 bytes |
| `lightPower` | Switch the LEDs on or off outside motherboard mode | 48 bytes |
| `zones` | Set six colors in logical zone order, 0 through 5 | 98 bytes |
| `fan` | Change one fan group | 41 bytes |
| `vents` | Open or close the vents | 41 bytes |

The 32-bit counter uses Unix time in milliseconds divided by 16 and wraps on overflow. The installation ID field holds 16 bytes of data followed by four zero bytes. Supply a 32-digit hexadecimal ID and a 12-digit hexadecimal MAC address, both without separators. The codec rejects all-zero and broadcast MAC addresses.

Brightness ranges from 2 to 100. The codec multiplies each RGB channel by the brightness, divides by 100 and truncates the result. The original defaults are 100 for the fineness parameter and 50 for effect speed. The codec keeps fineness at 100, matching the original preset color behavior.

## Built-in lighting modes

| Code | Effect | Scope |
| --- | --- | --- |
| 0 | Solid | Global and by zone |
| 1 | Breathing | Global and by zone |
| 6 | Flash | Global and by zone |
| 4 | Alternating breathing | Global and by zone |
| 9 | Alternating flash | Global and by zone |
| 5 | Circular breathing | Global and by zone |
| 10 | Circular flash | Global and by zone |
| 18 | Clock | Global and by zone |
| 19 | Clock 2 | By zone |
| 3 | Seven colors | Global |
| 16 | Neon | Global |
| 21 | Multicolor clock | Global |
| 22 | Multicolor flow | Global |
| 20 | Motherboard | Global, requires compatible wiring |

The original global mode picker disabled color selection for 3, 16, 21 and 22. Studio animations run on the phone or PC and send a sequence of six-zone color frames.

## Fan commands

Channel 0 controls intake and channel 1 controls exhaust. Profiles 0, 1 and 2 correspond to Performance, Normal and Quiet. Profile 3 accepts a fixed speed from 0 to 100 in the protocol. The app’s slider covers 30–100% and starts at 100%. The other profiles carry the most recently stored speed in their payloads, initially 100.

## Offline verification

Run these commands from the `Android` directory with a recent JDK.

```powershell
javac --release 8 -encoding UTF-8 -d classes app/src/main/java/fr/quadstellar/local/QuadProtocol.java tests/QuadProtocolTest.java
java -cp classes fr.quadstellar.local.QuadProtocolTest
```

The 36 checks cover the header, payloads, full datagrams, counter wraparound and invalid inputs. Expected bytes come from a review of the original v1.3 app and a check of the Dalvik instructions in `DataControler` using `dexdump`. No physical device takes part in these tests. A successful UDP send cannot confirm delivery or execution.

### Reference points in v1.3

- Packet structure and transmission — `Prefix`, `utils/ByteUtils`, `controler/DataControler`, `net/UdpClient`.
- Lighting — `newdevices/Base/TabController`, `newdevices/Base/Light_Controller`, `newdevices/Controller_Light_Color`, `newdevices/Controller_Light_Mode`.
- Cooling — `newdevices/Controller_Fan_Intelligent`, `newdevices/Base/Tem_Controller`, `res/layout/controller_fan.xml`.
