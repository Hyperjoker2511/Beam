<p align="center">
  <img src="docs/beam-mark.svg" alt="Beam logo" width="110">
</p>

<h1 align="center">Beam</h1>

<p align="center">Send photos, videos and files from your phone to your Android TV over Wi-Fi.<br>No phone app needed. No ads. No tracking. No account.</p>

<p align="center">
  <a href="https://github.com/Hyperjoker2511/Beam/actions/workflows/android.yml"><img src="https://github.com/Hyperjoker2511/Beam/actions/workflows/android.yml/badge.svg" alt="Android build"></a>
  <a href="https://github.com/Hyperjoker2511/Beam/releases"><img src="https://img.shields.io/github/v/release/Hyperjoker2511/Beam?label=release" alt="Latest release"></a>
  <a href="https://github.com/Hyperjoker2511/Beam/releases"><img src="https://img.shields.io/github/downloads/Hyperjoker2511/Beam/total?label=downloads" alt="Downloads"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/Hyperjoker2511/Beam" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/Hyperjoker2511/Beam/releases/latest/download/Beam-debug.apk"><img src="https://img.shields.io/badge/Download_APK-Beam_for_TV-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Download APK"></a>
</p>

Beam turns your Android TV into a file drop box. The TV shows a QR code and a link. Open the link in your phone browser, pick your files, and tap Send. The files land in your TV inbox. It works with Android TV, Google TV and AOSP TV boxes, including the Jio set-top box. No internet is needed. The phone page lives inside the app.

## Download

Get the latest APK from the [Releases](https://github.com/Hyperjoker2511/Beam/releases) page.

| File | Works on | Size |
| --- | --- | --- |
| `Beam-debug.apk` | Android TV 8.0 (API 26) and newer | About 14 MB |

Direct link: [Beam-debug.apk](https://github.com/Hyperjoker2511/Beam/releases/latest/download/Beam-debug.apk)

## Install

1. Open the download link on your TV, or send the APK to the TV with the TV's Downloader app.
2. Install it. You may need to allow installs from this source.
3. Open **Beam** on the TV. That is all. Your phone needs no app.

With ADB: `adb install -r Beam-debug.apk`

## How to use

1. Open **Beam** on the TV and on your phone, connect both to the same Wi-Fi.
2. On the phone, scan the QR code or open the address shown on the TV, like `http://192.168.1.20:8080`.
3. Pick one or many files and tap **Send**.
4. Watch the progress bar. Keep Beam open on the TV.
5. The file appears in the TV inbox. Press **OK** to open it.

### No Wi-Fi at home? Use hotspot

Open the **Hotspot** screen on the TV and follow the steps with the big buttons. Beam shows the address and QR code when you are ready. Then connect your phone to the TV hotspot and open the link.

### Send files from TV to your phone or PC

Focus a file in the inbox, press **Menu**, and pick **Send to device**. The TV shows a QR code, a link and a 4-digit code. Open the link on the other device to download the files. More than one file can come as a ZIP. Links last 6 hours.

## Features

- **Any file size, with resume.** Uploads stream to the TV in small chunks. If Wi-Fi drops, tap **Resume** and Beam continues from the last saved byte. 4 GB+ videos work.
- **Live speed and time left.** See MB/s and the time left on both the phone page and the TV.
- **No crashes.** A dropped link, a full disk or a bad request never stops the server. **Settings - Last error** shows the latest problem in plain words.
- **Send from TV to device.** Share any file or selection with a QR code, a link and a ZIP option.
- **Hotspot and Wi-Fi.** Join a network with the remote, or use the simple hotspot steps when you have no router. Beam remembers the network and joins it when Receive mode starts.
- **Optional 4-digit PIN.** Off by default. Turn it on in Settings to protect uploads and notes.
- **Receive mode.** A big QR code, the PIN, and files as they arrive. The screen stays on.
- **Photo viewer and video player.** Open photos full screen, or play videos with smooth remote controls. **Left** and **Right** seek, **OK** pauses.
- **Slideshow and photo frame.** Play a folder of photos, or pin one photo as a frame.
- **Text notes.** Send a short note from the phone and it pops up on the TV.
- **Save folder choice.** Keep files in the app folder, or save to public Pictures, Movies and Download folders.
- **Delete with safety.** Delete and Clear all ask first, and focus starts on Cancel.
- **Material 3 TV interface.** Large text, rounded cards, strong focus states, smooth screen motion and layouts from 720p to 4K. All motion turns off when system animations are off.
- **Works offline.** No CDN, no web fonts, no external requests. No Google Play Services.

## Requirements

- An Android TV box with Android 8.0 (API 26) or newer. Tested target is Android 16 (API 36).
- A phone with a modern browser.
- Or no router at all: a phone hotspot works too.

## Remote map

| Screen | Remote keys |
| --- | --- |
| Inbox | **OK** opens the file. **Menu** shows actions (Open, Send to device, Slideshow, Pin as photo frame, Delete). **Left** reaches the side rail. **Back** asks before exit. |
| Photo viewer | **OK** on Back, Delete or Send. **Back** returns to the inbox. |
| Video player | **OK** plays or pauses. **Left / Right** seeks. **Back** returns to the inbox. |
| Hotspot / Wi-Fi | **Up / Down** picks an item. **OK** selects. **Back** goes back one step. |
| Settings | **OK** changes the port or save folder. **Back** returns to the inbox. |
| Confirm dialogs | **Left / Right** moves between buttons. **OK** selects. **Back** closes. |

## Where files go

Pick a place in **Settings - Save folder**.

| Choice | Photos | Videos | Other files |
| --- | --- | --- | --- |
| **Public folders** (default on Android 10+) | `Pictures/Beam` | `Movies/Beam` | `Download/Beam` |
| **App folder** | `Beam/Images` | `Beam/Videos` | `Beam/Files` |

On Android 8 and 9, public folders need the storage permission. Beam asks only when you pick that option. Beam asks for no notification, camera or microphone permission.

## Safety and privacy

- **Local only.** The server listens on your TV's local network. It does not call the internet and has no proxy.
- **Safe writes.** Files go to a hidden temp file and get their real name only when complete. Leftover temp files are cleaned on the next start.
- **Strict phone page.** The page uses no inline script, no external font and no external link.
- **Safe file names.** Folder paths, control characters and unsafe symbols are removed. Duplicate names get ` (1)`, ` (2)` and so on.
- **No background service.** The server runs while Beam is open. Exit stops it.

## Build on your PC

You need JDK 17 and Android SDK Platform 36.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also builds and tests every push to `main` and uploads the APK, see [`.github/workflows/android.yml`](.github/workflows/android.yml).

For a signed release, create your own keystore, add the signing config in `app/build.gradle.kts`, and run `./gradlew :app:assembleRelease`. Never commit the keystore or its passwords. `.gitignore` already excludes them.

## Tests

The unit tests run on a computer and need no TV:

```bash
./gradlew :app:testDebugUnitTest
```

They cover safe file names, MIME types, the upload parser, the real HTTP server on a free port, chunked and resumable uploads, disk-full handling, the PIN gate, share links and ZIP downloads.

## Project layout

```
app/src/main/java/com/hyperjoker/beam/
  core/       File name, MIME, upload and speed rules
  server/     Local HTTP server, resumable uploads, share links, PIN gate
  storage/    MediaStore, public folder, app folder saves
  wifi/       Nearby Wi-Fi scan, join, auto-join, hotspot
  data/       History and settings
  ui/         Compose screens, theme, components, TV keyboard
app/src/main/assets/web/   Offline phone page: HTML, CSS, JS
app/src/test/              JVM unit tests
```

## Status

**1.3.0** - New Material 3 TV interface: premium dark theme, big text and a clear white focus on every screen, with the phone page to match.

**1.1.3** - Simple step-by-step hotspot screen with big controls.

**1.1.2** - Full UI polish: cleaner home with clear steps, larger TV text, nicer cards, helpful empty screens, settings grouped with icons, and a refreshed phone page.

**1.1.1** - Bigger sharp home QR, smooth screen motion, and a real Wi-Fi check so a connected TV shows its network and starts the server.

**1.1.0** - Resumable uploads, live speed, hotspot / Wi-Fi join, send to device, PIN, Receive mode, slideshow, notes, save folder choice and free-space checks.

## License

MIT (c) 2026 Hyperjoker2511. See [LICENSE](LICENSE).
