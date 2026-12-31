# First-time Wi-Fi setup

The original controller uses ESPTouch v1. **If the case is already on your network, tap Find my case first.** This avoids sending Wi-Fi credentials again. Keep a working installation paired. To link a Windows PC to the phone, use the [Windows pairing guide](../../README.md#pairing).

## Before you begin

ESPTouch v1 broadcasts Wi-Fi credentials without application-level encryption. Nearby devices could read the password. Use a trusted environment, preferably a dedicated network that you control.

The setup screen requires a direct 2.4 GHz Wi-Fi connection with IPv4 and a readable UTF-8 network name. Open networks, raw 64-character hexadecimal keys and captive portals are unsupported. Radio provisioning still needs testing on physical hardware.

## Connect a new case

1. Confirm that the case uses an Espressif ESP8266 or ESP32 module and that it is already waiting for Wi-Fi setup.
2. Connect your phone to the 2.4 GHz Wi-Fi network you want the case to join. The app checks the active network, frequency and IPv4 address. A VPN or a connection on a different band blocks setup.
3. Open **Set up Wi-Fi** and allow the app to read Wi-Fi details. Android may require precise location permission and location services to expose the network name and access point ID. The app never requests the phone’s coordinates. You can revoke the permission after setup.
4. Check the displayed network name. If the surroundings are suitable for sharing the credentials, enter the password. Its UTF-8 representation must be 8–63 bytes long.
5. Confirm and keep the screen open. The SDK broadcasts for up to about 45 seconds, then waits another 15 seconds for a response. To stop, tap **Cancel pairing** or leave the screen.
6. Use **Find my case** to identify the controller. An ESPTouch response alone cannot confirm which device received the credentials.

## Credential handling

The app keeps Wi-Fi credentials out of its files and logs, disables autofill and form state saving for the password field, and clears the field on submission or exit. It clears the password byte array when the task ends. The operating system or keyboard may retain copies in memory.

## Implementation and attribution

- The app includes adapted sources from [Espressif ESPTouch v1.1.2](https://github.com/EspressifApp/EsptouchForAndroid/tree/370face1de6f22bfd9fc70abfc9e31d13c228d56/esptouch). The downloaded files were checked against the upstream Git objects before adaptation. The [Espressif license](https://github.com/EspressifApp/EsptouchForAndroid/blob/370face1de6f22bfd9fc70abfc9e31d13c228d56/LICENSE) limits use to ESP8266 and ESP32 devices. Retain the complete [license notice](../app/src/main/assets/ESPTouch-LICENSE.txt) in the source tree and APK.
- The adapted library lives in `com.espressif.iot.esptouch`. Local changes remove logging, replace Gradle-generated constants, bind both sockets to the selected Wi-Fi network and close them on cancellation. The ESPTouch v1 wire format is unchanged. See [Espressif’s comparison of v1 and v2](https://github.com/espressif/ESP8266_RTOS_SDK/blob/master/examples/wifi/smart_config/README.md).
- `PairActivity` is internal to the app. It uses `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` and `CHANGE_WIFI_MULTICAST_STATE`. It requests `ACCESS_COARSE_LOCATION` and `ACCESS_FINE_LOCATION` when you choose to read the Wi-Fi details. Like the v1 SDK, it reads [Android Wi-Fi information](https://developer.android.com/reference/android/net/wifi/WifiInfo) with `WifiManager.getConnectionInfo()`, deprecated since Android 12.
