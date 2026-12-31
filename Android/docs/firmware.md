# Controller firmware

The [Gamer Storm product page](https://www.gamerstorm.com/fr/product/CASES/2017-12/1632_7473.shtml) lists the original Quadstellar with motorized vents as **DP-EATX-QUADSTLR**. The product name alone cannot identify the controller board revision. Ask the manufacturer to confirm it before considering an update.

## Read the version

Once the case responds, tap **Connected** at the top right of the Android app and look for **Firmware**. The app reads three bytes from the discovery response and displays them as a dotted version number. This uses the response already in memory and sends no firmware command. The displayed value still needs comparison with a known physical controller.

## What the original app tells us

These observations come from Android package `app.gamer.quadstellar` v1.3, version code 26.

- `net/UdpClient.java` reads the controller version at zero-based offsets 34–36.
- `Config.java` defines a separate endpoint for Android app updates. The constant `VERSION_URL_7` points to `www.lingansmart.cn/ESP/FAN/version.txt`.
- In `ui/fragment/HomeFragment.java`, `getUpDataUrl` expects to fetch a version number and forward it to the controller. A version number alone cannot supply the board's firmware image. The v1.3 main menu offers an Android app update. The investigation found no usable controller update procedure.

The original APK, the product page and [DeepCool’s download center](https://fr.deepcool.com/downloadpage/) yielded no identifiable firmware image for this board. At the time of the investigation, the old version server did not respond and an [archive query](https://archive.org/wayback/available?url=www.lingansmart.cn%2FESP%2FFAN%2Fversion.txt) returned no snapshot. The latest official firmware version and the availability of remote updates remain unknown.

## Ask [DeepCool support](https://fr.deepcool.com/support/customersupport/index.shtml)

> Hello,
>
> I own an original Quadstellar DP-EATX-QUADSTLR with motorized vents and a 2.4 GHz Wi-Fi controller. My controller reports firmware version [enter version if available].
>
> How can I identify the board revision and find the latest official firmware for it? If an update is available, could you share the official file or tool for this model, the update instructions and the steps to recover from an interrupted update?
>
> Thank you.
