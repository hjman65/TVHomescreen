# TV Homescreen

A clean, ad-free home screen for Android TV / Google TV. Your apps come first, your Jellyfin library sits right below them (and opens in **Wholphin**), and Home Assistant tiles let you switch lights and scenes from the couch.

![Shelf layout](docs/screenshots/1_shelf_apps.png)

## Features

- **Apps up front.** A favorites row you can reorder, plus an All apps grid. Hold OK on any app to add it to favorites, move it, hide it, open App info or uninstall it.
- **Three layouts.** Switch between them in Settings → Appearance. The settings panel slides over the right side of the screen, so you see each change behind it straight away.
  - **Shelf** is inspired by Apple TV. A featured shelf sits at the top and folds away as you scroll down.
  - **Cinematic** is Projectivy-style. Full-screen artwork follows whatever you highlight.
  - **Minimal** shows a big clock and your apps on a calm gradient.
- **Styling options.** Six wallpapers, six accent colors, three tile sizes, app names (always / when highlighted / never), clock on or off, and Jellyfin artwork as the background on or off.
- **Jellyfin rows.** Continue watching, Next up and Recently added.
  - In **Wholphin**, selecting an item jumps straight into playback (resuming where you left off). Hold OK to open the details page instead. Recently added opens details by default.
  - Sign in with **Quick Connect** (approve the TV from your phone) or with a username and password.
- **Home Assistant row.** Pick the lights, switches, scenes, scripts, covers, locks, media players and sensors to show. Select a tile to toggle or run it. States refresh every 15 seconds while the home screen is visible.
- **Set up from your phone.** Settings shows a QR code. Scan it and type server addresses, passwords and the Home Assistant token on your phone instead of with the remote. This mini web page only works on your local network, only while that settings page is open, and only with the one-time key in the QR code.
- **Choose your rows.** Turn each row on or off and put them in any order.
- **No ads, no tracking, no accounts.** The app only talks to your own Jellyfin and Home Assistant servers.

| Shelf, scrolled | Cinematic | Minimal |
|---|---|---|
| ![](docs/screenshots/2_shelf_continue_watching.png) | ![](docs/screenshots/3_cinematic.png) | ![](docs/screenshots/4_minimal.png) |

| Home Assistant + All apps | Settings panel |
|---|---|
| ![](docs/screenshots/5_home_assistant.png) | ![](docs/screenshots/6_settings.png) |

*The screenshots are rendered from the real UI with sample data. The artwork and app tiles are placeholders.*

## Install

1. Get the APK:
   - Build it yourself (see below), or
   - download `tv-homescreen-apk` from the latest run on the repo's **Actions** tab.
2. Copy it to the TV and install it. Either:
   - run `adb install app-release.apk` over network ADB, or
   - use a sideloading app such as *Downloader* or *Send Files to TV*.
3. Open **Homescreen** from your app list.

### Making it the default home screen

- **Plain Android TV devices** (for example Nvidia Shield and many projectors): press Home after installing. When asked, pick *Homescreen* and choose *Always*. Some devices put this option under Settings → Apps → Default apps → Home app. *Settings → About → Make this the default home screen* opens that page when the TV has one.
- **Google TV** (Chromecast with Google TV, recent Sony/TCL/Hisense TVs) hides that option. People usually do one of two things:
  - Use a button-remapping app to send the Home button (or a spare button) to Homescreen.
  - Disable the stock launcher over ADB. *Some Google TV features (like the account setup screens) stop working while it's disabled.*
    ```sh
    adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
    adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
    # To undo:
    adb shell pm enable com.google.android.apps.tv.launcherx
    adb shell pm enable com.google.android.tungsten.setupwraith
    ```

## Connecting Jellyfin

1. Settings → **Jellyfin** → **Server address**. Enter something like `192.168.1.10` (port 8096 is assumed) or a full `https://` address.
2. Sign in:
   - **Quick Connect**: the TV shows a 6-digit code. In Jellyfin on your phone, open your profile → *Quick Connect*, then enter the code.
   - **Username and password**, either typed on the TV or entered through **Set up from your phone**.
3. *Open media with* chooses the player:
   - **Wholphin** (default). Uses Wholphin's documented deep links (`wholphin://view?itemId=…` and the `PLAYBACK` intent) and passes your server and user IDs so Wholphin uses the same account.
   - **Jellyfin for Android TV**. It has no deep links, so the app just opens.

## Connecting Home Assistant

1. In Home Assistant, open your **Profile → Security → Long-lived access tokens** and create a token.
2. On the TV, open Settings → **Set up from your phone**, scan the QR code, then paste the address (for example `http://homeassistant.local:8123`) and the token.
3. Settings → Home Assistant → **Choose devices**.

## Building

You need JDK 17 and the Android SDK (platform 35).

```sh
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk (minified, ~1.5 MB)
./gradlew testDebugUnitTest      # logic tests + screenshot rendering
./gradlew recordRoborazziDebug   # re-render the screenshots into app/build/outputs/roborazzi/
```

The release build is signed with the debug key so it can be sideloaded as-is. Use your own signing config if you ever distribute it.

## Project layout

```
app/src/main/java/com/tvhomescreen/
  MainActivity.kt          Launcher activity, navigation, app/media menus
  LauncherViewModel.kt     State: apps, favorites, Jellyfin rows, HA states, sign-in flows
  data/                    Settings model + DataStore, installed-app discovery and artwork
  jellyfin/                REST client, item → card mapping, Wholphin hand-off
  homeassistant/           REST client and entity actions
  setup/                   Phone setup web form and QR code
  ui/home/                 Home screen (3 layouts), tiles, long-press menus
  ui/settings/             Slide-over settings panel
  ui/apps/                 All apps / favorites picker
```

## Ideas for later

- Taking over the Home button on Google TV without ADB, through an accessibility service (the way Projectivy does it).
- Weather in the top bar.
- Per-library Jellyfin rows (for example "Movies" and "Shows" separately).
- Custom wallpapers from a photo URL or USB.
