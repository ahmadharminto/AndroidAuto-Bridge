<p align="center">
  <img src="docs/icon.png" alt="CarbitLink Bridge icon" width="128" />
</p>

<h1 align="center">CarbitLink Bridge</h1>

<p align="center">
  <a href="https://github.com/ahmadharminto/AndroidAuto-Bridge/releases/latest"><img src="https://img.shields.io/github/downloads/ahmadharminto/AndroidAuto-Bridge/total?label=downloads&color=0F766E" alt="Downloads" /></a>
</p>

CarbitLink Bridge brings Android Auto to cars whose screen only supports CarbitLink (also called EasyConnection) or QDLink phone mirroring. It is a fork of [AA Bridge](https://github.com/alimorgaan/AA-Bridge) by Ali Morgan.

The app runs on your phone. It starts a local Android Auto session and sends it to the car, over a USB cable, Wi-Fi Direct or your phone's hotspot. Touches on the car screen go back to Android Auto.

## Download

Download [CarbitLink-Bridge.apk](https://github.com/ahmadharminto/AndroidAuto-Bridge/releases/latest/download/CarbitLink-Bridge.apk), the latest release. Android asks once to allow installs from your browser or chat app. The app checks for updates by itself.

If you have AA Bridge installed, uninstall it first: this app is signed with a different key.

If CarbitLink Bridge works in your car, star this repo. It helps other owners find it.

## What it adds to AA Bridge

- **Split screen:** Android Auto on one side of the car screen, your web shortcuts on the other. Drag to resize, tap ⇄ to swap sides.
- **Web shortcuts** with fullscreen video and an optional background photo.
- **Hotspot connection** for car screens that only join Wi-Fi networks.
- An editable car name and a shorter setup.

## Will it work in my car?

- **Tested with this app:** Suzuki XL7 (before the facelift), over USB cable and over the phone's hotspot.
- **Tested with the original AA Bridge:** 2026 Geely Emgrand (Egypt, head unit EC-KY-4350), over cable and wireless. One other CarbitLink head unit over cable. A 2026 Geely Emgrand with QDLink over cable.
- **Reported working by owners of the original:** Geely Atlas Pro 2023 (CarbitLink, cable), Livan X3 Pro (CarbitLink), Chery Tiggo 8 (QDLink), BAIC BJ30 and Changan CS35 Plus.
- **Likely to work:** cars from Geely, Chery, Jetour, BAIC, JAC, GAC and Proton whose screen has CarbitLink, EasyConnection or a "phone link" app. This list comes from adapter listings and owner guides, not from tests.
- **Tried it in your car?** Open an [issue](../../issues) with the car model and year, the name of the phone-link app on the car screen, how you connected, and whether it worked.

## What you need

- An Android 10 or newer phone with Android Auto
- A car whose screen has CarbitLink, EasyConnection or QDLink
- A USB data cable, Wi-Fi turned on for wireless, or your phone's hotspot

## Setup

The app walks you through the first two steps:

1. Allow notifications, location and the microphone.
2. Turn on Android Auto developer mode: open Android Auto settings and tap Version 10 times.
3. Start Android Auto's server: tap ⋮, then Start head unit server.
4. Connect to your car:
   - **Cable:** plug the phone into the car's USB port, then choose CarbitLink Bridge and Always.
   - **Wireless:** tap Connect without a cable, then tap your car. Keep the car screen on the phone-link page.
   - **Hotspot**, for car screens that only join Wi-Fi networks: turn on your phone's hotspot, connect the car screen to it, open the phone-link page, then tap Connect over hotspot.

## Every drive

- **Cable:** plug in. Android Auto opens on the car screen by itself.
- **Wireless:** open CarbitLink Bridge. It finds your car and connects. You can close the app after that.

Plugging in the cable while connected wirelessly switches over without restarting Android Auto. Music, navigation voice and calls play through the phone's Bluetooth to the car, so keep the phone paired with the car.

## If something goes wrong

- **"Android Auto needs a tap":** Android Auto's server stops when the phone restarts. Tap the notification, then ⋮ and Start head unit server.
- **Stuck on "Starting…":** go to Settings → Apps → Android Auto → Force stop, then start the server again.
- **The QDLink app opens instead:** go to Settings → Apps → QDLink → Open by default, clear it, then plug in again and choose CarbitLink Bridge.
- **Can't find your car:** make sure the car screen is on and showing the phone-link page, Wi-Fi is on, and the phone is close by.

## Known limits

- Android Auto's developer mode is not an official feature, so an Android Auto update can break it.
- QDLink cars work over cable only.
- The car connection can occasionally drop while Bluetooth audio keeps playing. Waking the phone reconnects Android Auto. Setting the app's battery use to unrestricted may help.

## Privacy and logs

The source code is open, so you can check everything below.

- **No tracking.** There are no ads, analytics or crash-reporting services in the app, and it has no account or sign-in.
- **Logs stay on your phone.** The app keeps a technical log of connection steps, errors and crashes in its own storage so problems can be diagnosed. Nothing uploads it. It only leaves the phone if you tap **Settings → Advanced → Debug → Send logs** and choose where to share the file.
- **What a log contains:** your phone model and Android version, the Android Auto version, the car or head unit's name, the Wi-Fi or hotspot addresses involved, and connection and error details. It also copies in the app's own Android system messages, which are mostly about video and audio decoding. I found no code that writes your messages, the websites you open in the split-screen panel, your contacts or your account to it, and none appeared in my own logs, but a website that prints to the browser console could in principle show up in those system messages. The car's name and addresses can still identify you, so send logs only to the person helping you and glance through the file before posting it publicly.
- **What the app connects to on the internet:** GitHub, to check for a newer release; the websites you add as shortcuts, to fetch their icons; and those same sites when you open them in the panel.
- **Permissions, and why:** location is passed to Android Auto on your phone for Google Maps and its day and night mode, and the car's own location request is answered with it. The microphone is for Android Auto voice commands. Notifications tell you when Android Auto needs a tap. Nearby devices and Wi-Fi are for finding the car.

## Building

Needs JDK 17 and the Android SDK.

```bash
./gradlew assembleDebug
```

Release builds are signed only when `keystore.properties` (storeFile, storePassword, keyAlias, keyPassword) is in the project root. It is gitignored.

## Credits

Enhanced by GhostProtocol, assisted by Claude. Based on [CarAALink](https://github.com/JObersi10/CarAALink) by JObersi10 and [AA Bridge](https://github.com/alimorgaan/AA-Bridge) by Ali Morgan. The Android Auto head unit certificate comes from aasdk, see [PROVENANCE.md](app/src/main/assets/aa/PROVENANCE.md).

## License

GPL-3.0, see [LICENSE](LICENSE).

Android Auto is a trademark of Google LLC. CarbitLink Bridge is not affiliated with Google or the makers of CarbitLink or QDLink.
