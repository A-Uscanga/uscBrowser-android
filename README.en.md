<div align="center">

<img src="docs/icon.png" width="112" alt="UscBrowser icon">

# UscBrowser for Android

**English** · [Español](README.md)

**A browser that blocks ads, keeps playing with the screen off and can be controlled from your car.**

[![Download APK](https://img.shields.io/badge/Download-APK-3d7bff?style=for-the-badge&logo=android&logoColor=white)](https://github.com/A-Uscanga/uscBrowser-android/releases/latest)
[![APK downloads](https://img.shields.io/github/downloads/A-Uscanga/uscBrowser-android/total?style=for-the-badge&label=Downloads&color=2ea44f)](https://github.com/A-Uscanga/uscBrowser-android/releases)

Android 8.0 or later · Kotlin + Jetpack Compose · MIT License

*The app's interface is currently in Spanish.*

</div>

---

<p align="center">
  <img src="docs/screenshots/inicio.png" width="30%" alt="Start page with clock, search and shortcuts">
  <img src="docs/screenshots/reproductor.png" width="30%" alt="Video with floating player and audio visualizer">
  <img src="docs/screenshots/bloqueo.png" width="30%" alt="Test page with ads and trackers blocked">
</p>

## 🛡️ No ads, no trackers

- **Network-level blocking:** ad and analytics requests are cut off before they leave the phone. Less data, less battery, cleaner pages.
- **Community lists that update themselves:** EasyList, EasyPrivacy, uBlock Origin and Brave, plus built-in rules that work from the first launch.
- **Cosmetic cleanup:** ad slots disappear instead of staying blank.
- **Uninterrupted video:** in compatible players, ads are removed from the data **before** the player requests them.
- **Full control:** shields per tab and per site, with a counter of what was blocked on each page.

## 🎧 A player that keeps going

| | |
|---|---|
| **Background playback** | Music and video keep playing with the screen off, in another app or in another tab. |
| **Floating player** | Cover art, title, progress bar and large buttons, wherever you are. |
| **Notification and lock screen** | Previous, play and next from the notification shade and the lock screen. |
| **Car and Bluetooth** | Android Auto integration and steering wheel controls, with cover art and shortcuts. |
| **Shuffle and repeat** | Buttons in the car to shuffle a list or repeat the list or the song, on compatible sites. |
| **No annoying pauses** | Answers the "are you still there?" prompt and restores sound when a page starts muted. |
| **Visualizer** | Audio spectrum that reacts to the music, with its own close button. |
| **Full screen** | HTML5 video in landscape full screen. |

## 🔋 Built with battery in mind

A tab only works while it is visible or playing. The others go to sleep, and when nothing is playing in the background the app stops timers and polling until you come back or press a control (from the car too).

CPU usage measured on a Philips S8325 running Android 16, as a percentage of one core (debug build, before and after the optimizations):

| Background situation | Before | Now |
|---|---:|---:|
| Music paused | 7.1 % | **1.2 – 2.2 %** |
| Animated page with no audio | 2.0 % | **0.1 %** |
| Playing | 35.5 % | **31.2 %** |

These are CPU measurements, not milliamp-hours; figures vary with the phone and the site.

## 🧭 And everything you expect from a browser

<p align="center">
  <img src="docs/screenshots/menu.png" width="30%" alt="Browser menu">
  <img src="docs/screenshots/temas.png" width="30%" alt="Fourteen themes and the About screen">
</p>

- Tabs, pop-ups opened as tabs, and your session restored on the next launch.
- Private tabs with separate cookies and data, discarded when closed.
- Start page with clock, your own shortcuts, and search by text or voice.
- Suggestions as you type, history and bookmarks.
- Sidebar with pinned sites.
- **14 themes** and a top bar you can hide to see more of the page.
- User-Agent switching and the option to set it as your default browser.

## 📲 Installation

1. Download the APK from the [latest release](https://github.com/A-Uscanga/uscBrowser-android/releases/latest).
2. Open it on your phone and allow installs from that source when Android asks.
3. To keep the system from closing it during playback: *Settings → Apps → UscBrowser → Battery → Unrestricted*.
4. **Android Auto:** apps installed outside Google Play only appear after you enable *Unknown sources* in Android Auto's developer settings.

Each release lists the APK's SHA-256 so you can verify your download.

## 🛠️ Building

Requires JDK 17 and Android SDK 35.

```bash
./gradlew :app:assembleDebug                      # debug APK
./gradlew testDebugUnitTest                       # tests
./gradlew :app:assembleRelease                    # optimized APK
```

To sign the release build, create `keystore.properties` in the root folder (it is never committed):

```properties
storeFile=/path/to/your-key.jks
storePassword=...
keyAlias=...
keyPassword=...
```

### Layout

```
app/                  main activity and navigation
core/                 theme and preferences
feature/browser/      tabs, WebView, player, battery saver
feature/adblock/      filter engine and lists
feature/visualizer/   audio visualizer
feature/settings/     settings
```

## ⚠️ Limitations

- Player features depend on how each page is built; if a site changes, a control may stop working until the app is updated.
- The visualizer does not work on sites that restrict analysis of their audio.
- Tested on a Philips S8325 running Android 16.

Independent project, not affiliated with any website or service. Use it in line with the terms of the sites you visit.

## 👤 Author and license

**J.Uscanga** · Code released under the [MIT license](LICENSE).

- Filter lists are downloaded while using the app and belong to their authors, under their own licenses.
- Uses AndroidX, Hilt, Kotlin Coroutines and Coil libraries (Apache 2.0).
- The video in the screenshots is *Big Buck Bunny*, © Blender Foundation, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
