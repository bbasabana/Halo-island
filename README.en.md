# Halo

**A dynamic island and home screen for Android, with zero third-party libraries.**

[Version française](README.md) · [Architecture (French)](docs/ARCHITECTURE.md) · [Privacy (French)](PRIVACY.md) · [Contributing (French)](CONTRIBUTING.md)

### [⬇ Download Halo for Android](https://github.com/bbasabana/Halo-island/releases/latest/download/Halo.apk)

Android 10 or later · about 0.5 MB · [all releases](https://github.com/bbasabana/Halo-island/releases)

Halo wraps the front camera in an animated island that reacts to calls, messages, music and charging. It also ships a self-organising home screen, 22 widgets, a lock screen overlay, an animated screen saver and an animated photo wallpaper.

![Island states](docs/images/island.png)

<sub>Images are demo renders. Names, messages and headlines are fictional.</sub>

## Features

- **Island:** calls, messages with inline reply, one-time codes, media, navigation, timers, recordings, file transfers, battery, headphones, network and ringer. Two activities can be shown at once.
- **Charging and themes:** 3 charging animations and 5 battery/network themes, drawn inside the island.
- **Quick panel:** torch, ringer, focus, screenshot, timer and lock. Long-press the island to open it.
- **Home screen:** 9 layouts, 22 built-in widgets, third-party widgets, 10 icon styles and 5 docks.
- **Live widgets:** news you can swipe by hand, with an in-app reader and a full list, weather for up to 4 cities, and 14 football competitions.
- **Screen saver:** 3 animations that run while charging and stop when the phone gets warm.
- **Lock screen:** 6 clocks with stacked notifications, or a news style with swipeable cards from the outlets you pick, drawn *in front of* the system keyguard. Your fingerprint, face or PIN is still required.

![Home screen layouts](docs/images/home.png)

**Battery and network themes.** Classic, Computing, Sport, Culture or My country. The country defaults to the phone's time zone and can be changed to any other.

![Battery and network themes](docs/images/battery-themes.png)
![Country flags](docs/images/battery-countries.png)

**Charging animations**

![Charging animations](docs/images/charging.png)

**Screen saver**

![Screen saver](docs/images/standby.png)

## Requirements

Android 10 (API 29) or later. Tested on a Galaxy S24 Ultra running Android 16; reports from other devices are welcome. The interface is available in English and French: it follows the phone language and can be changed in *Halo → Island → Language*. Code comments are in French.

## Install

Open the downloaded `Halo.apk` on your phone and allow your browser to install unknown apps. On Samsung devices, *Auto Blocker* may prevent the installation: turn it off while installing, then turn it back on. Only download Halo from this repository.

A setup guide opens on first launch. It takes you to the right screen for each permission and comes back once it is granted. If Android shows *Restricted setting*, dismiss the message, open Halo's app info, tap **⋮ → Allow restricted settings**, then try again: the ⋮ menu only appears after that first refusal. The guide shows these steps too.

![Setup guide](docs/images/setup.png)

## Build

You need JDK 17 or later and Android SDK 36.

```bash
git clone https://github.com/bbasabana/Halo-island.git
cd Halo-island
./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Without a `keystore.properties` file, release builds are signed with your local debug key. Android will not install such a build over the official one, so uninstall that first.

On first launch, follow the setup steps to enable the accessibility service (draws the island) and notification access (feeds it). If a setting is greyed out, open *Settings → Apps → Halo → ⋮ → Allow restricted settings*.

## Privacy

No account, no ads, no analytics. Notifications are processed in memory and never leave the device. Internet access is used only for news (widget, lock screen and screen saver), weather and sports widgets, and city search. The accessibility service cannot read screen content.

## Licence

[Apache 2.0](LICENSE). Icons are from Material Icons, see [NOTICE](NOTICE). Weather comes from Open-Meteo (free tier is non-commercial, data under CC BY 4.0) and sports data from TheSportsDB. News content belongs to its publishers.

Halo is an independent project, not affiliated with Apple, Samsung, Tecno or Google.
