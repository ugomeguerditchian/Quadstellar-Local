# Wi-Fi transport for the original Quadstellar

The Android transport implements the exchanges observed in v1.3 of `app.gamer.quadstellar`, version code 26. Tests simulate the exchanges in memory. Behavior may vary across controller board revisions.

## Discover and query a case

The controller must already be on the local network. The phone needs a Wi-Fi connection that allows communication between devices. Use discovery only on the network where your own case is connected. Keep your existing installation and pairing while testing.

The app generates a random UUID on first launch and stores it locally. A controller may still recognize only its original app. The original discovery request uses the `wbind` message, which can request a pairing. The user must explicitly start discovery. Discovery does not configure Wi-Fi credentials or reset the controller. If the case fails to respond, check the network and existing pairing before considering any reset. Make sure a recovery procedure is available first.

These methods are synchronous. Run them off Android’s main thread. The constructor accepts `network::bindSocket` to select the Wi-Fi network. Each operation closes its own socket.

| Java method | Behavior |
| --- | --- |
| `discover()` | Sends one local broadcast, listens for three seconds and returns at most one result per MAC address. An empty list means no compatible response arrived. |
| `refresh(device)` | Asks the selected device for fan speeds and then temperature. Each request has a one-second response timeout. |
| `send(device, command)` | Sends one datagram to the selected case. Confirm the result on the case itself. |

When only one response arrives, `freshFans` and `freshTemperature` distinguish current measurements from cached values. If neither response arrives, the method throws `SocketTimeoutException`. A refresh updates only temperature and fan speeds. Vent position and lighting power reflect the last discovery response.

## Packet layout observed in v1.3

All offsets are zero-based.

### Discovery

`ui/fragment/HomeFragment.scan`, `Prefix.SCAN_WIFI_DEVICE` and `utils/ByteUtils.append` build a 50-byte discovery request. The 16-byte installation ID occupies offsets 6–21, followed by four zeros and the value 74. One broadcast goes to `255.255.255.255` on UDP port 5876. The app does not enumerate IP addresses.

`net/UdpClient.recvData` processes replies on the sending socket. The original presence signal uses a separate port, 9432, which this app leaves unused. Type 1 discovery responses must match the installation ID at offset 7. The six bytes at offset 27 and the source IP of the datagram identify the case.

| Response offsets | Value |
| --- | --- |
| 34–36 | [Firmware version](firmware.md) |
| 39–40 | Temperature in degrees and tenths |
| 41 | Vent position |
| 42 | Number of PWM fan groups |
| 46–47 and 51–52 | Fan speeds in RPM, most significant byte first |
| 53 | Lighting power |
| 55 | Number of lighting zones |

### Measurements

`newdevices/activity/ControlerActicity.startTask` sends a 50-byte type 12 request with the value 74 at offset 33. At offset 37, a value of 2 requests fan speeds and 3 requests temperature. Responses must match the selected case’s IP and MAC addresses. The response selector is at offset 34. Fan speeds start at offsets 39 and 44, while temperature occupies offsets 35–36.

## Offline verification

`QuadTransportTest` uses an in-memory transport and opens no sockets. It checks request layout, truncated and unrelated responses, deduplication, decoded measurements, partial responses, timeouts and unicast commands. The Android transport assumes a private or link-local IPv4 controller, one or two PWM fan groups and one to six lighting zones. These limits follow the v1.3 format and need confirmation on other hardware revisions.

The [desktop relay](../../README.md#pairing) additionally requires six lighting zones and private IPv4 addresses on the same subnet.
