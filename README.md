<p align="center">
  <img src="media/banner.svg" width="100%" alt="Quadstellar Local for Android and Windows">
</p>

<p align="center">
  <a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/latest/download/Quadstellar-Local.apk"><img src="media/download-android.svg" width="360" alt="Download the latest Android APK"></a>
  &nbsp;
  <a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/latest/download/Quadstellar-Windows.exe"><img src="media/download-windows.svg" width="360" alt="Download the latest Windows x64 app"></a>
</p>

<p align="center">
  Android 8+ &nbsp; · &nbsp; Windows x64 &nbsp; · &nbsp; English &amp; Français<br>
  <a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/latest">Release notes and checksums</a> &nbsp; · &nbsp;
  <a href="#pairing">Pair your PC</a> &nbsp; · &nbsp;
  <a href="Android/README.md#first-run">First-time setup</a>
</p>

Control the original **DeepCool Quadstellar** with four motorized vents. Preview the lighting on a 3D model, tune the fans and check the case temperature. Pick an effect on your phone and let your PC keep it running while your phone is off.

## Studio in motion

<img src="media/studio.gif" width="100%" alt="Prism cycles through a rainbow, Duel crosses two comet trails and Perseids lights up the case with shooting stars.">

Choose from twelve effects across the four light strips and the two logo zones. Set the speed and brightness, or pick your own color for **Comet**, **Supernova** and **Reactor**. To keep a single frame, pause the preview on Android and tap **Freeze colors**. You can edit each zone before applying it.

| Scene | Effects |
| --- | --- |
| Night sky | Aurora · Solstice · Nebula · Perseids |
| Energy | Magma · Duel · Supernova · Reactor |
| Moving colors | Comet · Synthwave · Tide · Prism |

The animation above is a preview. Live playback sends up to four frames per second. How smoothly the LEDs respond depends on the case controller.

## Two ways to control your case

<p align="center">
  <img src="media/windows.png" width="73%" alt="Windows Studio with all twelve effects, a Prism preview and brightness and speed sliders">
  &nbsp;
  <img src="media/android.png" width="23%" alt="Android showing Prism on a three-quarter view of the Quadstellar">
</p>

**Android** handles lighting, profiles, fans, motorized vents and temperature readings. Drag the model to rotate it, tap a strip in **By zone** to edit its color, or try a Studio scene offline.

**Windows** runs Studio in the system tray. Double-click the tray icon to reopen the controls. Closing the window keeps the animation running. Your last active Studio effect resumes at sign-in when the controller is reachable.

| Lighting mode | What needs to stay on? |
| --- | --- |
| Built-in effects and solid colors | The case controller plays these on its own. |
| Studio from Android | Keep the phone awake with the Lighting tab open. |
| Studio via PC | Leave the PC awake and signed in. Your phone can be off. |

Applying a built-in effect through the PC stops Studio playback. **Motherboard** mode requires a connected sync cable and lets the motherboard choose the colors.

## Pairing

<img src="media/link.svg" width="100%" alt="Choose an effect on Android. Windows runs the animation and sends colors to the case.">

**Already using Quadstellar Local?** Install the APK over the previous version to keep your profiles and pairing. Leave the case’s Wi-Fi settings in place. The relay uses the existing association with your permission.

1. **Android** — Connect to your home Wi-Fi and make sure the case responds. For a new installation, follow the [Android guide](Android/README.md#first-run).
2. **Windows** — Save the EXE in a permanent folder and open it. Click **Pair my phone**, select your home network adapter, then **Show PC code**. Your PC can use Ethernet while the case stays on Wi-Fi.
3. **Android** — Open **PC → Pair my PC**. Enter the PC’s IPv4 address and the five groups of four characters, then tap **Request pairing**. Compare the six digits on both screens before you approve the request on Windows.
4. **Try Prism** — Open **Lighting → Studio**, select **Prism** and tap **Apply via PC**. Once Windows confirms playback, you can turn your phone off.
5. **Start automatically** — Enable **Settings → Start when I sign in to Windows** on the PC. Use **Quit app** to stop the relay for this session.

<details>
<summary><strong>What if my PC cannot reach the case?</strong></summary>

- Check that the PC, phone and controller are on the same private IPv4 subnet. Guest Wi-Fi, client isolation and VPNs may prevent communication.
- Check which adapter you picked in Windows. If the firewall prompts you, limit access to your trusted home network. Never forward the relay port from the internet.
- If an address has changed, verify the PC address in the phone’s **PC** menu and reconnect to the case on Android. Windows checks that the controller responds before saving the pairing.
- Keep your Android pairing if the controller does not respond to Windows. Some controller firmware may reject commands from a second address.

</details>

## Language and updates

Both apps default to French on a French-language system and English elsewhere. Set them independently using **PC → Language** on Android and **Settings → Language** on Windows. Choose **System**, **English** or **Français**. Custom profile names stay as you entered them.

The apps can check [GitHub Releases](https://github.com/ugomeguerditchian/Quadstellar-Local/releases) once a day. You can disable the check or run it manually from the same menus. You decide when to install an update.

- **Android** — Install the new APK over your existing copy. The published builds use the same test signing key as the previous releases.
- **Windows** — Quit the relay before replacing the EXE. Keep its file name and location to preserve automatic startup. The self-contained EXE has no publisher signature. Each release includes SHA-256 checksums.

App updates leave the [case firmware](Android/docs/firmware.md) untouched.

## Network and privacy

Control works on your local network without an account. The Windows relay listens on the selected adapter during pairing and while paired (TCP 45876). The phone checks the PC’s TLS certificate. After approval, the phone shares its installation ID and the controller’s addresses with that PC. Windows protects the pairing data under your user account. Your Wi-Fi password is never sent to the relay.

Use a trusted network. The case’s UDP protocol and [first-time Wi-Fi setup](Android/docs/pair.md) with ESPTouch v1 lack application-level encryption. The optional update check contacts GitHub without sending case addresses, profiles or lighting settings.

## Build and test

On Windows, use PowerShell 7, .NET SDK 10, JDK 21, Android SDK Platform 35 and Build Tools 35.0.0. Run the commands from the repository root.

```powershell
# Build Android, run the JVM tests and sign locally
./Android/build.ps1

# Test the Windows transport with a simulated controller
dotnet run --project Tests/ControllerTests.csproj -c Release

# Publish the standalone Windows x64 executable
dotnet publish Relay/Quadstellar.csproj -c Release -r win-x64 --self-contained true
```

Local Android builds create a development signing key. Keep it private for future builds. It cannot update the published APK in place.

[Android build guide](Android/README.md#building-on-windows) · [Commands](Android/docs/protocol.md) · [Wi-Fi transport](Android/docs/transport.md) · [Release packaging](tools/README.md)

Android upgrades and language switching have been tested in an emulator. The relay and playback tests use a simulated controller. **Windows control on a physical case is still experimental.** Start with a short test and check the LEDs.

---

An independent project for the original Quadstellar, unaffiliated with DeepCool or Gamer Storm. The original vendor app is excluded. The adapted ESPTouch sources retain their [Espressif license](Android/app/src/main/assets/ESPTouch-LICENSE.txt).
