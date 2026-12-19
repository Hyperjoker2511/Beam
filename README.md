![Beam](docs/beam-mark.svg)

# Beam

Send photos, videos and files from your phone to your Android TV over your Wi-Fi. No app is needed on the phone. No ads, no tracking, no accounts.

- **Owner:** GitHub user [Hyperjoker2511](https://github.com/Hyperjoker2511)
- **Package:** `com.hyperjoker.beam` — version 1.1.2 (versionCode 4), minSdk 26, targetSdk 36
- **License:** MIT (see [`LICENSE`](LICENSE))

Beam runs a small web server on the TV. The TV shows a link and a QR code. Open the link on your phone, pick your files, and tap Send. The page works without internet: its CSS and JavaScript are inside the APK. No CDN, no web fonts, no external requests.

It is built for **every kind of Android TV**: Android TV, Google TV and AOSP TV boxes, including the Jio set-top box. Beam does not use Google Play Services, Firebase, Google Cast or Play Integrity.

## What is new in 1.1

- **Any file size, with resume.** Uploads stream to a temp file on the TV in 4 MB pieces. If Wi-Fi drops or the phone page reloads, the page offers **Resume** and continues from the last byte saved. 4 GB+ videos work without loading the file into memory.
- **Live speed and time left.** The phone page and the TV show MB/s and the time left while a file is arriving.
- **No crashes.** Every server route catches errors and answers with a clear message. Disk full, a dropped connection, a bad request and a busy port keep the server alive. **Settings → Last error** shows the latest problem in plain English.
- **Hotspot and Wi-Fi join.** A new **Hotspot / Wi-Fi** screen lists nearby networks, lets you type an SSID and password with the TV remote, joins the network, and remembers it for auto-join when Beam opens in Receive mode. It also offers a TV hotspot or a two-step phone hotspot guide with the QR link.
- **Send to device.** Any file or selection in the inbox can be shared with **Send to device**. The TV shows a QR code, a short link and a 4-digit code. A phone, tablet or PC opens the page and downloads the files with progress. More than one file can be downloaded as a ZIP.
- **Safer writes and free-space checks.** Files are written under a temp name and renamed only when complete. Free space is shown on the TV and the phone page, and uploads are refused with a clear message when space is low.
- **Optional 4-digit PIN.** Off by default. Turn it on in **Settings → PIN** and the phone must enter the PIN once before sending files or notes. Downloads do not need the PIN.
- **Receive mode.** A large QR code, the PIN when it is on, a live list of arriving files and a keep-screen-on flag. Back asks before leaving.
- **Slideshow and photo frame.** Play a folder of photos as a slideshow, or pin any photo as a screensaver-style frame from the inbox.
- **Text notes.** Send a short text from the phone and it pops up on the TV.
- **Save location choice.** Keep the app folder or save to public Movies / Pictures / Download with MediaStore. Free space is shown for the chosen place.

## What it does

- **Phone to TV with no phone app.** Scan the QR code or type the address, for example `http://192.168.1.20:8080`.
- **One or many files.** Pick photos, videos, documents, archives, APKs or any other file. The phone page shows a live upload progress bar, speed and time left.
- **List of sent files.** The phone page shows every file on the TV, its size, its time and its saved path.
- **Streaming uploads.** Files go from the phone socket to the TV disk in small chunks. Beam never loads a whole file in memory. Large videos are fine.
- **Clear save paths.** Each file shows where it went, for example `Pictures/Beam/cat.jpg` or `Movies/Beam/holiday.mp4`.
- **Material 3 TV interface.** Large type, rounded cards, tonal surfaces, safe margins and strong focus states. The layout responds from 720p to 4K; nothing is fixed to 1920×1080.
- **Remote first.** Up, down, left, right, OK and Back work on every screen.
- **Photo viewer.** OK on a photo opens it full screen. The photo moves from its card into the viewer with a shared-element style animation.
- **Video player.** OK on a video plays it with AndroidX Media3 ExoPlayer. OK pauses or plays, left and right seek, and Up reaches Back and Delete.
- **Delete and Clear all.** Both ask for confirmation first. Focus starts on Cancel, so one wrong OK press cannot delete a file.
- **New file alert.** A "new" badge and a snackbar appear when a file arrives while Beam is open. The inbox list updates at once.
- **History.** Beam keeps a small local history in SharedPreferences. It survives a restart. File bytes stay in your selected save folder.
- **ColorOS-style motion.** Spring-based slide and fade screen changes, cards that rise in one by one, focus and press scale feedback, and animated selection controls. Animations use transform and opacity only. There is no blur over video.
- **Settings.** Change the port, change the save folder, turn the PIN on or off, open the Hotspot / Wi-Fi screen, see free space, read the last error, see About, read open-source licenses, and exit. Back on the home screen asks before Beam closes.

## Screenshots

> Placeholders. Add real TV screenshots after the first device test and save them in `docs/images/` with the names below.

| Inbox and QR panel | Settings | Photo viewer |
| --- | --- | --- |
| `docs/images/inbox.png` — _placeholder_ | `docs/images/settings.png` — _placeholder_ | `docs/images/viewer.png` — _placeholder_ |

| Phone page | Save folder | Open-source licenses |
| --- | --- | --- |
| `docs/images/phone.png` — _placeholder_ | `docs/images/save-folder.png` — _placeholder_ | `docs/images/licenses.png` — _placeholder_ |

## Download

Get the latest debug APK from GitHub Releases:

- [Download Beam-debug.apk](https://github.com/Hyperjoker2511/Beam/releases/latest/download/Beam-debug.apk)
- [All releases](https://github.com/Hyperjoker2511/Beam/releases)

## Install

Get a signed APK from the [Releases](../../releases) page.

| APK | For | Notes |
| --- | --- | --- |
| `Beam-debug.apk` | Android TV 8.0 (API 26) and newer | One APK for phones, tablets and TV. No ABI split. |

Install it with a file manager on the TV, with the TV's Downloader app, or with ADB:

```
adb install -r Beam-debug.apk
```

A debug APK from the build steps below installs the same way.

## How to use

1. Open **Beam** on the TV.
2. Connect your phone and the TV to the same Wi-Fi.
3. On the phone, scan the QR code or type the address shown on the TV.
4. Pick one or many files. Tap **Send**.
5. Watch the progress bar. Keep Beam open on the TV.
6. The file appears in the TV inbox. Press **OK** to open it.

### Resumable uploads

If the phone leaves Wi-Fi or the page reloads during an upload, the phone page shows a **Resume** panel. Tap **Resume** and pick the same file again. Beam checks the file name and size, then continues from the last byte saved on the TV. The TV keeps the partial file for 24 hours. A finished file is renamed from its hidden temp name only after the last byte arrives.

### Send from the TV to a phone or PC

1. In the inbox, focus a file and press **Menu** (or use **Select** mode to pick several files).
2. Choose **Send to device**.
3. The TV shows a QR code, a short link such as `http://192.168.1.20:8080/d/4821` and a 4-digit code.
4. Open the link on the other device. Download each file, or tap **Download all as ZIP** when more than one file is shared.
5. Links last 6 hours and stop when Beam restarts. The 4-digit code is a short link, not a password; use it only on your own network.

### Hotspot and Wi-Fi

Open **Settings → Hotspot / Wi-Fi** or the **Hotspot / Wi-Fi** chip on the inbox.

- **Join a network.** Pick a nearby network, or choose **Type a name** and enter the SSID and password with the remote. On Android 8 and 9 Beam joins directly. On Android 10 and newer Android shows a one-time allow dialog; accept it. Beam warns you before the first join.
- **Auto-join.** After the first successful join, Beam remembers the SSID and joins it when the app opens in Receive mode.
- **Plain-English failures.** Wrong password, no signal, permission denied and timeout each show a clear reason.
- **No router?** The guide panel offers a TV hotspot when the box supports it. Otherwise it shows the two-step phone hotspot guide and the QR link. Turn on the phone hotspot, connect the TV to it, then open the address shown on the TV from the phone that shares the hotspot.

### Receive mode, slideshow and photo frame

- **Receive mode** (rail → Receive) shows a large QR code, the PIN when it is on, and files as they arrive. The screen stays on. Back asks before leaving.
- **Slideshow** plays the photos in the same folder as the focused photo. Left and Right move between photos; Back stops.
- **Pin as photo frame** turns a photo into a screensaver-style frame. Press **OK** or Back to leave the frame.
- **Text note.** Type a short note on the phone page and tap **Send note**. It pops up on the TV.

### Remote map

| Screen | Remote keys |
| --- | --- |
| Inbox | **OK** opens the file. Left goes to the rail. Up reaches Clear all. **Menu** opens the file actions (Open, Send to device, Slideshow, Pin as photo frame, Delete). **Select** mode allows multi-select and Send to device. |
| Photo viewer | **OK** on Back, Delete or Send. **Back** returns to the inbox. |
| Video player | **OK** plays or pauses. **Left / Right** seeks. **Up** reaches Back, Delete and Send. **Back** returns to the inbox. |
| Receive mode | **Back** asks before leaving. |
| Hotspot / Wi-Fi | Up / Down picks a network or action. **OK** joins or opens the keyboard. **Back** returns. |
| Slideshow / Photo frame | **Left / Right** changes photo in a slideshow. **OK** or **Back** leaves the frame. |
| File actions dialog | Up / Down picks an action. **OK** selects. **Back** closes. |
| Any confirm dialog | Focus starts on Cancel or Stay. Left / Right moves between buttons. **OK** selects. **Back** closes the dialog. |
| Settings | **OK** changes the port or save folder. **Back** returns to the inbox. |
| Inbox, at the top level | **Back** opens the Exit confirm dialog. |

## Where files go

Beam can save to two places. Pick one in **Settings → Save folder**.

| Choice | Photos | Videos | Other files | Permission |
| --- | --- | --- | --- | --- |
| **Public folders** (default on Android 10+) | `Pictures/Beam` | `Movies/Beam` | `Download/Beam` | None on Android 10+. MediaStore is used. |
| **App folder** | `Beam/Images` | `Beam/Videos` | `Beam/Files` | None on any version. |

- On **Android 8 and 9**, public folders need the storage permission. Beam asks only when you pick Public folders on those versions. If you say no, files go to the App folder instead.
- On **Android 10 and newer**, public folders use MediaStore and need no storage permission.
- Beam does not request notification, camera or microphone permissions.
- Network permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` and `CHANGE_WIFI_STATE`. They are used for the local server, for finding the TV's Wi-Fi address and for joining Wi-Fi.
- Wi-Fi scan and join permissions: `NEARBY_WIFI_DEVICES` on Android 13+ (marked `neverForLocation`) and `ACCESS_FINE_LOCATION` on Android 8–12, where Android requires it to list nearby networks. Beam asks for location permission only when you open the Hotspot / Wi-Fi screen on those versions. Beam does not use location for anything else.
- Beam sets `usesCleartextTraffic="false"`, so the app itself does not call web servers. The local server only serves the TV's own network.
- If port 8080 is busy, Beam tries the next free port and shows the real address on screen. The phone page always uses the port shown on the TV. Settings shows the last error.

### No Wi-Fi at home?

Use a phone hotspot. Open **Settings → Hotspot / Wi-Fi** on the TV and follow the guide, or turn on the phone hotspot, connect the TV to it in the TV's own settings, then open the address shown on the TV from the phone that shares the hotspot. The guide panel is also in Settings.

## Build on your PC (Android Studio)

You need JDK 17 and Android SDK Platform 36. Android Studio can install the SDK for you.

1. Clone this repo and open it in Android Studio.
2. Let Gradle sync. The first sync needs internet to download AndroidX, Media3 and ZXing from Google Maven and Maven Central.
3. Run unit tests:

   ```
   ./gradlew :app:testDebugUnitTest
   ```

4. Build the debug APK:

   ```
   ./gradlew :app:assembleDebug
   ```

   The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

On Linux or macOS, if `./gradlew` says "permission denied", run `chmod +x gradlew` once. Files pushed through GitHub's web upload lose the executable bit.

### Build a signed release

1. Create a keystore on your PC only. Never commit it or its passwords.
2. Add the signing config to `app/build.gradle.kts` or use Android Studio's **Generate Signed Bundle / APK**.
3. Build with `./gradlew :app:assembleRelease`. The APK is at `app/build/outputs/apk/release/`.

`.gitignore` already excludes `*.keystore`, `*.jks`, `keystore.properties` and APK files.

## Tests

The unit tests run on the JVM. They do not need a TV or an emulator.

```
./gradlew :app:testDebugUnitTest
```

- `FileNamesTest` covers safe names, path traversal, Unicode, reserved names, long names and "name (1).ext" duplicates.
- `MimeTypesTest` covers MIME fallback by extension and the image / video / file groups.
- `MultipartParserTest` covers large binary files, boundaries split across reads, multiple files, text fields, UTF-8 names, truncated uploads and abort handling.
- `BeamHttpServerTest` starts the real server on a free port. It covers the phone page, headers, file list, fixed-length and chunked uploads, error responses, busy-port fallback and checks that the bundled phone page has no external links.
- `ChunkedUploadTest` covers chunk assembly, resume from the last byte on disk after an interruption, wrong offsets, oversized pieces, disk-full handling, free-space rules and the speed meter / ETA text.
- `BeamV11ServerTest` covers the resumable upload flow (start, chunks, status, resume after reload, finish, repeat finish), bad chunks and missing uploads, disk full during a chunk and during finish, the PIN gate for uploads and notes (downloads stay open), text note validation, and the shared-file routes: share info, file download, byte ranges, HEAD, ZIP of all or some files, 404s and 405s.

## Project layout

```
app/src/main/java/com/hyperjoker/beam/
  MainActivity.kt          Compose entry point
  core/                    Pure Kotlin file name, MIME, chunked upload, speed and storage rules
  server/                  Local HTTP server, resumable uploads, PIN gate, share links, multipart parser
  storage/                 MediaStore, public folder and app folder saves, resumable temp files
  wifi/                    Nearby Wi-Fi scan, join, auto-join and TV hotspot
  data/                    History and settings stores
  util/                    Network address, QR code, text formatting
  ui/                      ViewModel, root navigation, theme, components, TV keyboard and PIN dialogs
    screens/               Inbox, Settings, Receive, Hotspot, Share, Slideshow, Photo frame, Licenses, Photo viewer, Video player
app/src/main/assets/web/   Offline phone page: HTML, CSS, JS, icon
app/src/test/              JVM unit tests
```

The server and file naming logic are plain Kotlin. They do not import Android classes, so they are easy to test and easy to grow.

## Design and safety notes

- **Local only.** The server listens on the TV's local interfaces. It serves the bundled page files, the file list, resumable upload routes, a text note route and short-lived share links. It has no shell, no remote control and no internet proxy.
- **Page security.** The phone page is sent with a strict Content-Security-Policy. It uses no inline script, no inline style, no external font and no CDN. File names from the TV are inserted with `textContent`, not HTML.
- **Safe file names.** Folder parts are removed. Control characters and unsafe symbols are replaced. Names are limited to 120 characters with the extension kept. Existing names get ` (1)`, ` (2)` and so on.
- **Safe writes.** Resumable uploads go to a hidden `.beam-upload-<uploadId>.part` temp file and are renamed only after the last byte arrives. MediaStore uploads stay pending (`IS_PENDING = 1`) until the full copy arrives. A dropped connection keeps the temp file for resume; leftover temp files are cleaned on the next app start.
- **PIN and share links.** The optional 4-digit PIN is checked on the TV for uploads and notes. Share codes are random 4-digit numbers kept in memory for 6 hours and are not a replacement for Wi-Fi security.
- **Small history.** The inbox keeps the newest 500 entries in SharedPreferences. A missing app-folder file is removed from history on the next start.
- **No background service.** The server runs while Beam is alive. On Android TV, Beam stays in memory while you watch the inbox, the photo viewer or the video player. Exit from the home screen stops the server.

## Open-source licenses

Beam is MIT licensed. It uses Kotlin, Jetpack Compose, Material 3, AndroidX Core / Activity / Lifecycle, AndroidX Media3 ExoPlayer and ZXing Core under the Apache License 2.0. JUnit is used for tests under the Eclipse Public License 1.0. The app has a plain-text **Open-source licenses** screen in Settings.

## Status

**1.1.2** — UI polish pass across the TV app and phone page: a cleaner home with clear Send steps, larger TV-readable type, nicer file and device cards, helpful empty states, settings grouped with icons, richer viewer overlays, and a refreshed offline phone page with a three-step strip.

**1.1.1** — makes the home QR larger and sharper with the address beside it, adds smooth Material 3 screen motion, focus highlight pulses and list item animations, and fixes Wi-Fi detection with ConnectivityManager so a connected TV box shows its network and starts the server without asking for a password.

**1.1.0** — adds resumable uploads, live speed, hotspot / Wi-Fi join, TV-to-device sharing, PIN, Receive mode, slideshow / photo frame, text notes, save-location choice and free-space checks.

## License

MIT © 2026 Hyperjoker2511. See [`LICENSE`](LICENSE).
