# TV Homescreen

A clean, ad-free home screen for Android TV / Google TV. Your apps come first, your Jellyfin library sits right below them (and opens in **Wholphin**), and Home Assistant tiles let you switch lights and scenes from the couch.

![Shelf layout](docs/screenshots/1_shelf_apps.png)

## Features

- **Apps up front.** A favorites row you can reorder, plus an All apps grid. All apps, Settings and the profile switcher live in a side menu: press Left past the leftmost item to open it. Hold OK on any app to add it to favorites, move it, hide it, open App info or uninstall it.
- **Three layouts.** Each person picks their own in Settings → Appearance. The settings panel floats over the right side of the screen, so you see each change behind it straight away.
  - **Shelf** is inspired by Apple TV. The featured movie or show is at the top, and one row shows at a time along the bottom of the screen; press Down for the next row. Press Up from your apps to play the featured movie or open the featured show.
  - **Spotlight** is one big carousel in the middle of the screen. Up and down switch between Apps, Watch and Home.
  - **Editorial** is a newspaper front page: the show you're watching is the headline, and apps and devices are a typeset list.
- **Styling options.** Six wallpapers, six accent colors, three tile sizes, app names (always / when highlighted / never), clock on or off, and Jellyfin artwork as the background on or off.
- **Jellyfin rows.** Continue watching, Next up and Recently added.
  - In **Wholphin**, selecting an item jumps straight into playback (resuming where you left off). Hold OK to open the details page instead. Recently added opens details by default.
  - Sign in with **Quick Connect** (approve the TV from your phone) or with a username and password.
- **Home Assistant row.** Pick the lights, switches, scenes, scripts, covers, locks, media players and sensors to show. Select a tile to toggle or run it. Select a thermostat to change its target temperature and mode. Hold OK on a tile to move it, remove it, or set a light's brightness. The tiles are shared by all profiles, so only the admin can move or remove them. States refresh every 15 seconds while the home screen is visible.
- **First-launch setup.** A new install starts with no profiles. Setup walks you through adding everyone (name, color and picture), choosing the admin and an optional admin PIN, the starting look, the weather town and the screensaver.
- **Profiles.** "Who's watching?" appears when the TV wakes up, and from the side menu (press Left past the leftmost item on the home screen). Each profile signs in to its own Jellyfin account, so Continue watching and Next up are its own, and keeps its own favorite apps, hidden apps, layout, colors, weather display and screensaver. Only the admin adds or removes profiles and changes what everyone shares: Home Assistant, the weather location and updates. The admin can also turn settings off for a profile, for example for kids.
- **Movie mode.** Choose a Home Assistant scene or script to run when you play something from the home screen (dim the lights), and another for when you come back.
- **Weather.** The temperature sits top right next to the clock, and the background follows the real sky: sun, clouds, fog, rain, snow and storms, by day and night. Select it for the week ahead, then select a day to see it hour by hour. It uses Open-Meteo for your town (no account needed) or your Home Assistant weather entity.
- **Screensaver.** After a few idle minutes the home screen fades to a big clock over the weather and slowly drifting artwork from Jellyfin. Any button brings you back. It can also be the TV's system screensaver (Settings → Screensaver), though Google TV may hide that option.
- **Updates from GitHub.** The app checks the repo's latest release twice a day. When there is one, a green dot appears on the side menu handle and next to Settings in the side menu, and Settings → About installs it.
- **Set up from your phone.** Settings shows a QR code. Scan it and type server addresses, passwords and the Home Assistant token on your phone instead of with the remote. This mini web page only works on your local network, only while that settings page is open, and only with the one-time key in the QR code.
- **Choose your rows.** Turn each row on or off and put them in any order.
- **No ads, no tracking, no accounts.** The app only talks to your own Jellyfin and Home Assistant servers, Open-Meteo for the weather and GitHub for updates.

| Shelf, scrolled | Spotlight | Editorial |
|---|---|---|
| ![](docs/screenshots/2_shelf_continue_watching.png) | ![](docs/screenshots/3_spotlight.png) | ![](docs/screenshots/4_editorial.png) |

| Side menu | Home Assistant + All apps | Settings panel |
|---|---|---|
| ![](docs/screenshots/7_drawer.png) | ![](docs/screenshots/5_home_assistant.png) | ![](docs/screenshots/6_settings.png) |

*The screenshots are rendered from the real UI with sample data. The artwork and app tiles are placeholders.*

## Install

1. Get the APK:
   - Build it yourself (see below), or
   - download `tv-homescreen.apk` from the repo's latest **Release** (or from the latest run on the **Actions** tab).
2. Copy it to the TV and install it. Either:
   - run `adb install app-release.apk` over network ADB, or
   - use a sideloading app such as *Downloader* or *Send Files to TV*.
3. Open **Homescreen** from your app list.

### Making it the default home screen

1. In Homescreen, open Settings → **About** → **Open with the Home button**. This opens the TV's accessibility settings. On the Nvidia Shield it opens the main settings; go to Device Preferences → Accessibility from there.
2. Turn on **Homescreen: Home button** there.

The Home button now opens Homescreen, and so does anything else that would show the TV's own home screen, such as a restart. Holding Home shows your recent apps. The service only uses the Home button and notices when the TV's own home screen appears; it can't read what is on the screen. Nothing on the TV is disabled, so turning it off puts everything back.

- **Another launcher or button app** (Projectivy, Button Mapper) may also be handling the Home button. Turn off its accessibility service, or its Home button action, so the two don't compete.
- **The switch is greyed out** on some Android 13+ TVs, because the app was sideloaded. Open the app's info page in the TV's settings and choose *Allow restricted settings*, or run `adb shell appops set com.tvhomescreen ACCESS_RESTRICTED_SETTINGS allow`.

*Make this the default home screen* (also under About) opens Android's own home-app setting on TVs that have one. Many, including the Nvidia Shield, still prefer their own launcher afterwards. As a last resort you can disable that launcher over ADB. *Some Google TV features (like the account setup screens) stop working while it's disabled.*

```sh
# Google TV
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
# Android TV (for example Nvidia Shield)
adb shell pm disable-user --user 0 com.google.android.tvlauncher
# To undo, run the same package names through:
adb shell pm enable <package>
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

### Signing and updates

Android only installs an update signed with the same key as the installed app, so every build (local and on GitHub) must use one key.

- **Locally**, put a `keystore.properties` next to `settings.gradle.kts` (it is git-ignored):
  ```properties
  storeFile=/path/to/tvhomescreen-release.jks
  storePassword=…
  keyAlias=tvhomescreen
  keyPassword=…
  ```
- **On GitHub**, add these repository secrets (Settings → Secrets and variables → Actions): `SIGNING_KEYSTORE_BASE64` (`base64 -w0 tvhomescreen-release.jks`), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.

With the secrets in place, each push to `main` builds a signed APK and publishes it as release `v0.2.<build>`, which is what installed copies update to. Without a key, builds fall back to the debug key and nothing is released. The update check reads public releases, so the repo needs to be public for it to work. Keep the keystore safe: if it is lost, the app has to be uninstalled once before builds with a new key will install.

## Project layout

```
app/src/main/java/com/tvhomescreen/
  MainActivity.kt          Launcher activity, navigation, app/media menus
  LauncherViewModel.kt     State: apps, favorites, Jellyfin rows, HA states, sign-in flows
  data/                    Settings model + DataStore, installed-app discovery and artwork
  jellyfin/                REST client, item → card mapping, Wholphin hand-off
  homeassistant/           REST client and entity actions
  setup/                   Phone setup web form and QR code
  weather/                 Open-Meteo and Home Assistant weather, forecast
  ambient/                 Screensaver (in the launcher and as a DreamService)
  update/                  GitHub release check, download and install
  home/                    Accessibility service that opens the launcher with the Home button
  ui/home/                 Home screen layouts, tiles, menus, weather effects, forecast and device panels
  ui/settings/             Slide-over settings panel
  ui/apps/                 All apps / favorites picker
```

## Ideas for later

- Per-library Jellyfin rows (for example "Movies" and "Shows" separately).
- Custom wallpapers from a photo URL or USB.
