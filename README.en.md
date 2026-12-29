# Halo

**A dynamic island and home screen for Android, with zero third-party libraries.**

[Version française](README.md) · [Architecture (French)](docs/ARCHITECTURE.md) · [Privacy (French)](PRIVACY.md) · [Contributing (French)](CONTRIBUTING.md)

Halo wraps the front camera in an animated island that reacts to calls, messages, music and charging. It also ships a self-organising home screen, 22 widgets, a lock screen overlay and an animated photo wallpaper.

![Island states](docs/images/island.png)

<sub>Images are demo renders. Names, messages and headlines are fictional.</sub>

## Features

- **Island:** calls, messages with inline reply, one-time codes, media, navigation, timers, recordings, file transfers, battery, headphones, network and ringer. Two activities can be shown at once.
- **Quick panel:** torch, ringer, focus, screenshot, timer and lock. Long-press the island to open it.
- **Home screen:** 9 layouts, 22 built-in widgets, third-party widgets, 10 icon styles and 5 docks.
- **Lock screen:** 6 clocks and stacked notifications, drawn *in front of* the system keyguard. Your fingerprint, face or PIN is still required.

![Home screen layouts](docs/images/home.png)

## Requirements

Android 10 (API 29) or later. Tested on a Galaxy S24 Ultra running Android 16; reports from other devices are welcome. The interface and code comments are in French.

## Build

You need JDK 17 or later and Android SDK 36.

```bash
git clone https://github.com/bbasabana/Halo-island.git
cd Halo-island
./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Release builds are signed with your local debug key. Replace it before distributing anything.

On first launch, follow the setup steps to enable the accessibility service (draws the island) and notification access (feeds it). If a setting is greyed out, open *Settings → Apps → Halo → ⋮ → Allow restricted settings*.

## Privacy

No account, no ads, no analytics. Notifications are processed in memory and never leave the device. Internet access is used only for the news, weather and sports widgets and for city search. The accessibility service cannot read screen content.

## Licence

[Apache 2.0](LICENSE). Icons are from Material Icons, see [NOTICE](NOTICE). Weather comes from Open-Meteo (free tier is non-commercial, data under CC BY 4.0) and sports data from TheSportsDB. News content belongs to its publishers.

Halo is an independent project, not affiliated with Apple, Samsung, Tecno or Google.
