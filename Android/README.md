# Quadstellar Local for Android · 0.6.0

Control the original Quadstellar with four motorized vents over your local Wi-Fi network. Preview lighting in 3D, save profiles on your phone, adjust the fans and monitor the case temperature. The [desktop relay](../README.md#pairing) can keep Studio animations running with the phone switched off.

[Downloads](../README.md) · [First run](#first-run) · [Wi-Fi setup](docs/pair.md) · [Build instructions](#building-on-windows)

## Upgrading and choosing a language

**Install the APK over your existing copy.** Versions 0.1.0 through 0.6.0 share the same test signing key. Uninstalling the app or clearing its data removes the installation ID used for pairing and all saved profiles. An upgrade leaves your controller’s Wi-Fi settings in place.

In **PC → Language**, select **System**, **English** or **Français**. The system option uses French when the device language is French and English otherwise. The desktop app has its own language selector in **Settings**. Your saved profile names stay as you entered them.

The **PC** menu also offers a manual GitHub update check and a switch for the daily check. You choose when to download and install an update. These updates affect only the app. Quadstellar Local has no firmware updater or controller reset command.

## First run

1. Install the Android APK on Android 8 or later. Its package ID is `fr.quadstellar.local`. The original vendor app, `app.gamer.quadstellar`, uses a different package ID and signature, so you can keep both installed.
2. Try **Lighting → My profiles → Dawn** offline. Adjust the color, brightness or effect and save a profile. Readings appear only after the case responds.
3. With the case powered on, connect the phone to the same local network. Tap **Connect my case → Find my case**. Discovery can pair an available controller with the phone. The original v1.3 app describes one pairing per controller. Avoid resetting a working installation.
4. Once you see temperature and fan RPM, select **Lighting → All zones → Effect → Solid**. Pick a distinctive color and tap **Apply lighting**. Check the LEDs in person. A successful send cannot confirm that the controller applied the change.
5. For your first fan test, select **Normal** on one group. Before testing the motorized vents, clear the front of the case. Both actions require confirmation. Vent position reflects the discovery response and does not update continuously.
6. If the connection fails, check controller power, Wi-Fi client isolation, the local network and any existing pairing. When reporting a problem, include your phone model, Android version, the step that failed, the displayed message and what the LEDs did. Leave out passwords, pairing codes and network addresses.

### Connecting a new case to Wi-Fi

Use **Set up Wi-Fi** only if a compatible ESP8266 or ESP32 controller is already waiting for setup. The phone must use 2.4 GHz Wi-Fi. Android may request precise location permission to read Wi-Fi details. The app never requests GPS coordinates.

**ESPTouch v1 broadcasts Wi-Fi credentials without application-level encryption.** Nearby devices could read them. Use a trusted environment, preferably with a dedicated network. The app keeps passwords out of its preferences and logs. Finding a case already on the network requires no password.

[First-time setup guide](docs/pair.md) · [Espressif SmartConfig documentation](https://docs.espressif.com/projects/esp-idf/en/stable/esp32/api-reference/network/esp_smartconfig.html)

## Preview lighting in 3D

Drag the case in **Lighting** to rotate it. The view menu offers left and right three-quarter views, the front and the rear. Tap the expand icon for full screen. Pause freezes only the preview.

In **By zone**, tap a front strip or choose a zone from the **Zone** menu. The multicolor button opens the RGB sliders. The preview updates as you adjust brightness, color and speed. These controls work offline. Select **Apply lighting** or **Apply via PC** when ready to send your settings.

The model is an approximation based on the [Quadstellar manual](https://www.deepcool.com/download/pdf/Quadstellar.pdf) and a [three-quarter product view](https://www.terabyteshop.com.br/produto/11157/gabinete-gamer-deepcool-quadstellar-rgb-full-tower-vidro-temperado-black-s-fonte-dp-eatx-quadstlr). The phone renders the materials, reflections and effects locally. The internal components and rear panel are simplified. A basic front view is available if OpenGL ES cannot start.

The six zones cover the top, right, bottom and left strips, the logo outline and its center. The original v1.3 mask, `local_control.png`, overlays two regions in the middle of the front panel. The assignment of the fifth and sixth zones to the outline and center still needs physical confirmation. The protocol keeps the original zone IDs.

## Lighting and profiles

- **All zones** provides twelve built-in effects. **Motherboard** delegates control through the sync cable when connected. The controller supplies no preview colors in this mode.
- **By zone** provides nine built-in effects with six individual colors. [See the mode table](docs/protocol.md#built-in-lighting-modes).
- **My profiles** includes eight presets and supports saving, replacing and deleting your own profiles. Loading a profile changes the preview. Eclipse, Lagoon, Dusk and Glacier combine a six-color palette with an effect the controller can play on its own. Persistence across a power loss is unverified.
- **Multicolor flow** is under **Lighting → All zones → Effect**. Select **Front** and set speed to 50% to compare with the case. The simulated loop lasts about 3.07 seconds. Each strip has a uniform color, the bottom strip briefly dims and the diamond and logo change at slightly different times. Timing and colors at other speeds are estimates. The phone receives no animation phase information from the controller. The app sends the original mode 22 command.

### Studio effects

Preview all twelve scenes offline under **Lighting → Studio** and save favorites to **My profiles**.

| Scene | Animation |
| --- | --- |
| Aurora | Waves of mint, blue and violet |
| Magma | Glowing embers with pulses of orange |
| Comet | Light travels around the four strips, leaving a trail in your chosen color |
| Synthwave | Crossing bands of pink, blue and violet |
| Tide | A rising wave from midnight blue to sea foam |
| Supernova | A pulse in your chosen color spreads from the logo to the outer edges |
| Prism | A rainbow rotates around the front panel |
| Solstice | Sunrise and sunset shift from plum to gold |
| Duel | Ice and fire comets meet in a white flash |
| Nebula | Indigo and pink clouds swirl around the center |
| Reactor | Pulses in your chosen color travel inward from the strips |
| Perseids | Gold and blue shooting stars cross the case |

To turn one frame into a static profile, pause the preview and tap **Freeze colors**. In **By zone**, adjust the six colors and save or apply them.

### Keep the animation running on Windows or Linux

Open **PC → Pair my PC** and follow the [pairing guide](../README.md#pairing). Once paired, select **Apply via PC** to send the lighting settings. The desktop app generates the animation while the PC stays awake and the user is signed in. It can resume the last active Studio effect at startup. Fan controls, vent commands and readings are available on both the phone and computer.

The PC can connect to the router by Ethernet while the case stays on 2.4 GHz Wi-Fi. Both devices must be on the same private IPv4 subnet, the router must allow traffic between them and the controller must accept the association. The PC’s Ethernet port connects to the local network. It has no direct connection to the case’s Wi-Fi board. The [desktop relay](../Relay) reuses the phone’s installation ID after your confirmation.

### Stream directly from Android

**Start live** requires a connected six-zone case. After confirmation, the app sends at most four frames per second, each containing six colors. The controller’s sustained capacity and how it stores changes remain unknown. Try a short run first and check the LED transitions. UDP delivery is best effort, and the 3D preview runs more smoothly than live playback.

Tap **Stop live** to end playback. Streaming also stops when you leave **Lighting**, put the app in the background, lose Wi-Fi or miss a periodic controller check. It requires a manual restart. The case should retain the last colors received. Apply a built-in effect to switch back to autonomous playback.

## Cooling and monitoring

- **Fans** controls intake and exhaust independently. Choose Performance, Normal, Quiet or Fixed speed. The slider allows 30–100%. The lower limit is an interface choice and does not guarantee sufficient cooling.
- **Vents** opens or closes the four motorized front panels.
- **Monitor** plots the last 360 case temperatures and shows the minimum and maximum. Readings refresh roughly every ten seconds in the foreground. An optional visual alert, disabled by default, flags a threshold you choose. It never changes cooling settings. Ending the session clears the graph.

To check the controller version, tap **Connected** in the top right and read **Firmware**. The three numbers are enough to identify the reported version. The [firmware notes](docs/firmware.md) explain the original app’s behavior and include a message you can send to DeepCool.

## Testing and limits

Tests on an Android 17 emulator covered multiple screen sizes, profile persistence after restart, missing Wi-Fi and the setup flow without credentials. A separate test build with an in-memory controller exercised commands, alerts, the graph and missing responses. The distributed APK contains no simulated controller.

The JVM tests cover command encoding, transport, saved profiles, lighting previews, relay communication and English and French labels. Studio tests check all twelve animations, cycle lengths, frame timing, fixed colors and frame contents. The build script reports each suite’s result. The model tests cover 2,390 triangles, 480 camera views and 72 zone selections. Radio setup and desktop compatibility with physical controllers still need hardware testing. Use a trusted network.

[Command reference](docs/protocol.md) · [Wi-Fi transport](docs/transport.md) · [Gamer Storm product page](https://www.gamerstorm.com/jp/product/CASES/2018-07/2238_8876.shtml)

## Building on Windows

Install PowerShell 7, JDK 21, Android SDK Platform 35 and Build Tools 35.0.0. Set `JAVA_HOME` to the JDK directory, then run this command from `Android`. Adjust the SDK path as needed.

```powershell
./build.ps1 -Sdk "$env:LOCALAPPDATA\Android\Sdk" -Java "$env:JAVA_HOME"
```

The standalone PowerShell script compiles resources and Java, runs the JVM tests, produces the DEX file, aligns and signs the APK, then checks the result. It downloads nothing and places the APK in `out/`. The Gradle files support import into Android Studio. The PowerShell script is the tested build path.

On the first build, the script generates a local development key. Keep it private and reuse it for upgrades to your own builds. The published APK uses a separate signing key. Android requires the original signing key for an in-place update.

## Dependency

The project includes adapted sources from [ESPTouch Android v1.1.2](https://github.com/EspressifApp/EsptouchForAndroid/tree/370face1de6f22bfd9fc70abfc9e31d13c228d56/esptouch). The [Espressif license](app/src/main/assets/ESPTouch-LICENSE.txt) restricts use to ESP8266 or ESP32 modules. The build uses no Java files decompiled from the 2019 APK.
