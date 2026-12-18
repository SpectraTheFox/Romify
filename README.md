<p align="center">
  <img src="docs/icon.png" alt="Romify icon" width="128">
</p>

<h1 align="center">Romify</h1>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.spectrathefox.romify%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSpectraTheFox%2FRomify%22%2C%22author%22%3A%22SpectraTheFox%22%2C%22name%22%3A%22Romify%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%7D%22%7D"><img src="docs/badge_obtainium.png" alt="Get it on Obtainium" height="54"></a>
</p>

***SLIGHTLY VIBECODED APP, CUZ I SUCK WITH ANDROID. WILL SLOWLY MAKE THIS LESS AI OVER TIME.***

A [RomM](https://github.com/rommapp/romm) client for dual-screen Android handhelds, built for the AYN Thor.

<p align="center">
  <img src="docs/screenshots/dual-screen.png" alt="Romify on the AYN Thor: the Game Boy Advance library on the top screen and the platform picker on the bottom screen" width="600">
</p>

Romify shows your RomM library and compares it with a ROM folder on your device, so you can see what's missing. You can then download single games, a selection, or every missing game for a platform.

- **Two screens.** The top screen shows the game library as a grid of covers or as a list. The bottom screen has the platform picker with console icons, a swap-screens button at the top left and settings at the top right.
- **Single-screen mode.** Platforms on the left, games on the right. Auto mode uses this whenever only one screen is on.
- **Liquid-glass look.** A custom AGSL refraction shader. You can tune refraction, edge depth, blur, opacity, tint, highlight, dispersion, corner radius and border, or pick a preset.
- **Accent colours.** Twelve built-in accents, or a custom one from HSV sliders or a hex code.
- **Controller support.** Full controller support with remappable buttons, an A/B swap, and adjustable stick dead zone and repeat rate.
- **Save sync.** Uploads and downloads game saves between the device and RomM. Romify finds each platform's save folders on its own, and you can add your own.
- **Several servers.** Each server can have a local address and an external address (a domain or public IP). Romify picks whichever one answers.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/list-view.png" alt="List view showing each game's file name, size and status"></td>
    <td width="50%"><img src="docs/screenshots/save-sync.png" alt="The Saves panel for Game Boy Advance, with Sync all and per-save upload and download buttons"></td>
  </tr>
  <tr>
    <td align="center">List view, with file names and sizes</td>
    <td align="center">Save sync for a platform</td>
  </tr>
</table>

## Requirements

- Android 13 or later (API 33). The glass shader needs AGSL.
- A RomM server with username and password login.

## Installation
Download Romify-0.X.X-beta.apk from [Releases](https://github.com/SpectraTheFox/Romify/releases/) and install it on an Android 13+ device, Or add via Obtainium for auto updates using the badge at the top (it's set up to include beta releases). Or build it yourself as outlined below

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

Setup runs on the top screen the first time you open Romify. You can use the touch screen or a controller.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/setup-1-welcome.png" alt="Setup step 1: Welcome"></td>
    <td width="50%"><img src="docs/screenshots/setup-2-server.png" alt="Setup step 2: Connect to RomM, with fields for the server address, username, password, name and external address"></td>
  </tr>
  <tr>
    <td align="center">1. Welcome</td>
    <td align="center">2. Connect to your server</td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/setup-3-folder.png" alt="Setup step 3: Pick your ROM folder"></td>
    <td><img src="docs/screenshots/setup-4-done.png" alt="Setup step 4: All set, with the connection and folder summary"></td>
  </tr>
  <tr>
    <td align="center">3. Pick your ROM folder</td>
    <td align="center">4. All set</td>
  </tr>
</table>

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

### Save sync

Open a platform's saves with the save button on the bottom screen, or see a game's saves in its details.

- **Where Romify looks.** The platform's ROM folder, RetroArch's save folders (`RetroArch/saves` and its per-core subfolders) and any folders you add in **Settings → Save sync**. Searching RetroArch's folders needs **All files access**, which you can grant from that page.
- **Matching.** A save belongs to a game when its name matches the ROM's file name (`Game.gba` → `Game.sav` or `Game.srm`). Battery saves and memory cards are synced; save states are not.
- **Which way.** Romify compares each save with RomM's copy by MD5 and remembers what it last synced, so it knows which side changed. **Sync all** uploads saves that changed on the device and downloads ones that changed on the server. Saves changed on both sides are left for you to choose.
- **Backups.** Before a download replaces a save, the old file is copied to `Android/data/dev.spectrathefox.romify/files/save-backups`.
- **Limits.** Android doesn't let other apps read `Android/data`, where some standalone emulators (such as DuckStation or Dolphin) keep saves by default. Point the emulator at a folder outside it, then add that folder.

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
  data/saves      Save folder search, save matching and sync with RomM
  data/settings   DataStore settings, Keystore-backed secrets
  display         Which screen shows the library or the controls
  download        WorkManager download worker and queue
  input           Controller mapping and input routing for both windows
  ui/glass        AGSL glass shader, backdrop, backgrounds
  ui/screens      Library, controls, single-screen mode, settings, onboarding
```

The app runs two activities, one on each display (`MainActivity` and `CompanionActivity`). They share state through `AppContainer`, so swapping screens only changes which layout each window shows; nothing is relaunched.
