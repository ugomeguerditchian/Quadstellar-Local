# Quadstellar Local for Linux ARM64

This package targets **64-bit ARM Linux** with glibc. It includes the .NET runtime. Use a graphical desktop with a modern browser for the control panel. The program and its background playback run on the same PC.

## Start

Download [Quadstellar-Linux-arm64.tar.gz](https://github.com/ugomeguerditchian/Quadstellar-Local/releases/latest/download/Quadstellar-Linux-arm64.tar.gz). Open a terminal in the download folder.

```sh
uname -m
tar -xzf Quadstellar-Linux-arm64.tar.gz
cd quadstellar
./quadstellar-local
```

The expected architecture is `aarch64`. Keep the program running while using Studio. The browser only displays the controls. Closing the tab leaves playback active. To reopen the panel, run the program again in a second terminal. Use **Settings → Quit app** to stop the background process.

If your desktop cannot open a browser automatically, run `./quadstellar-local --no-browser` and paste the printed address into a browser on the same computer. Treat that address as private. It grants control of the local dashboard. The app binds it to the loopback interface on a dynamically assigned port.

## Connect your case

- **Already paired with Android** — Use **Connect case → Android**. Choose the home network adapter, click **Show PC code**, then use **PC → Pair my PC** on the phone. Check that the six digits match before accepting. You can use the computer independently after pairing.
- **Direct IP** — For a case already on your Wi-Fi network, enter the case’s private IPv4 address under **Connect case → Direct IP**. Use only your own case. A direct pairing request can replace an existing association. It sends a single targeted request and does not reset the controller. If it fails, keep your current Android association and try the phone-assisted option.

The dashboard controls Studio, built-in effects, six-zone lighting, fans and motorized vents. Check clearance before moving the vents. Watch temperatures after fan adjustments. The readings are from the case controller.

## Optional startup at login

Keep the extracted folder in a permanent location. In your desktop environment’s startup applications, add the absolute path to the `quadstellar-local` executable followed by `--background`. This starts playback without opening a browser. Launch the same executable again without arguments when you want to open the controls.

## Updates and local data

Check for updates in **Settings**. To install, quit the app and replace the executable with the one from the new archive. Keep the existing path if you use startup at login.

Preferences and pairing data are stored under the current user’s local application data directory, normally `~/.local/share/quadstellar-local`. The app restricts directory access to your user account. Linux pairing files are protected by filesystem permissions and are not encrypted at rest by the app. Keep this folder private.

The dashboard stays on the PC. The optional Android relay uses TLS on TCP 45876 on the adapter you select. The original controller uses UDP 5876. Use a trusted network, and do not forward either port to the internet.

Run `./quadstellar-local --self-test` to check the embedded dashboard, language selection, animation samples and local certificate storage in a temporary directory. This check does not contact the case.

[Project, troubleshooting and downloads](https://github.com/ugomeguerditchian/Quadstellar-Local)
