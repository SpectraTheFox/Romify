# Romify


***SLIGHTLY VIBECODED APP, CUZ I SUCK WITH ANDROID. WILL SLOWLY MAKE THIS LESS AI OVER TIME.***

A [RomM](https://github.com/rommapp/romm) client for dual-screen Android handhelds, built for the AYN Thor.

Romify shows your RomM library and compares it with a ROM folder on your device, so you can see what's missing. You can then download single games, a selection, or every missing game for a platform.

- **Two screens.** The top screen shows the game library as a grid of covers or as a list. The bottom screen has the platform picker with console icons, a swap-screens button at the top left and settings at the top right.
- **Single-screen mode.** Platforms on the left, games on the right. Auto mode uses this whenever only one screen is on.
- **Liquid-glass look.** A custom AGSL refraction shader. You can tune refraction, edge depth, blur, opacity, tint, highlight, dispersion, corner radius and border, or pick a preset.
- **Accent colours.** Twelve built-in accents, or a custom one from HSV sliders or a hex code.
- **Controller support.** Full controller support with remappable buttons, an A/B swap, and adjustable stick dead zone and repeat rate.
- **Several servers.** Each server can have a local address and an external address (a domain or public IP). Romify picks whichever one answers.

## Requirements

- Android 13 or later (API 33). The glass shader needs AGSL.
- A RomM server with username and password login.

## Installation
Download Romify-0.X.X-beta.apk from [Releases](https://github.com/SpectraTheFox/Romify/releases/) and install it on an Android 13+ device, Or add via Obtanium fort auto updates. Or build it yourself as outlined below

[<img width="200" src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png">](obtainium://add/https://github.com/SpectraTheFox/Romify)

## Building

You need JDK 17 or later and the Android SDK (platform 35 and build-tools 35). Create a `local.properties` file that points at your SDK:

```properties
sdk.dir=C\:\\Users\\you\\AppData\\Local\\Android\\Sdk
```

Then build and install:

```sh
./gradlew assembleDebug                     # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest                 # unit tests
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`./gradlew assembleRelease` builds a minified APK. To sign it with a release key, put a `keystore.properties` file in the project root (it is gitignored):

```properties
storeFile=C:/path/to/romify-release.jks
storePassword=...
keyAlias=romify
keyPassword=...
```

The same values can come from the `ROMIFY_STORE_FILE`, `ROMIFY_STORE_PASSWORD`, `ROMIFY_KEY_ALIAS` and `ROMIFY_KEY_PASSWORD` environment variables. Without either, release builds fall back to the debug key.

## Setting it up

1. **Server.** Enter the server's local address (for example `192.168.1.20:3000`), your username and password, and optionally an external address. Romify logs in with RomM's OAuth password grant and falls back to HTTP Basic auth on older servers. Your password and tokens are encrypted with a key in the Android Keystore.
2. **ROM folder.** Pick your ROM root with the system folder picker. Each platform uses a subfolder named after RomM's `fs_slug`, such as `snes`, `gba` or `psx`. To use a different subfolder for a platform, set it in **Settings → ROM folders**.

### How games are matched

A game counts as **on device** if any of these is true in its platform folder:

- a file has the exact RomM file name;
- a file has the same name with a different extension (so `Game.zip`, `Game.7z` and `Game.chd` all match);
- for multi-file games, a folder has the game's name.

### Downloads

- Downloads run in a foreground worker, two at a time by default; you can change this in Settings.
- Each file is written as `name.romify-part` and renamed once it's complete, so a partial download never counts as on device.
- Multi-file games arrive as a zip. Romify extracts them into a folder named after the game; you can turn this off in Settings.

## Controls

| Button | Action |
| --- | --- |
| D-pad / left stick | Move |
| A | Open / confirm |
| B | Back |
| X | Select game (for batch download) |
| Y | Download |
| L1 / R1 | Previous / next platform |
| L2 / R2 | Page up / down |
| Select | Grid / list view |
| Start | Settings |
| R3 | Swap screens |
| L3 | Switch between platforms and games |

You can rebind all of these in **Settings → Controller**.

## Project layout

```
app/src/main/java/dev/spectrathefox/romify/
  data/api        RomM API (Retrofit), login, picks the local or external address
  data/db         Room cache of platforms and games
  data/local      Folder access (SAF), local index, matcher
  data/settings   DataStore settings, Keystore-backed secrets
  display         Which screen shows the library or the controls
  download        WorkManager download worker and queue
  input           Controller mapping and input routing for both windows
  ui/glass        AGSL glass shader, backdrop, backgrounds
  ui/screens      Library, controls, single-screen mode, settings, onboarding
```

The app runs two activities, one on each display (`MainActivity` and `CompanionActivity`). They share state through `AppContainer`, so swapping screens only changes which layout each window shows; nothing is relaunched.
