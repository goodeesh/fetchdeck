# FetchDeck

**A fast, clean, ad-free Android download manager.**

Direct multi-segment HTTP/HTTPS files, HLS (`.m3u8`) video streams, and BitTorrent / magnet links — wrapped in a Material You interface inspired by [MoniTune](https://github.com/goodeesh/monitune), with zero ads, zero trackers, and zero bloat.

<p align="center">
  <img src="assets/icon/fetchdeck_icon_preview.png" width="112" alt="FetchDeck icon" />
</p>

## Features

- **Multi-segment HTTP/HTTPS downloads** — `HEAD` + `Range` fallback probing, parallel `FileChannel` positional writes, dynamic work-stealing segment splitting, `ETag` / `Last-Modified` validation on resume, and expired-URL replacement without losing downloaded chunks.
- **HLS (`.m3u8`) video streams** — Pure-Kotlin master/media playlist parser with quality selection, clear `AES-128` decryption, concurrent segment fetching, resumable progress, and MPEG-TS (`.ts`) / fMP4 (`.mp4`) stitching to a local file for playback in VLC/gallery apps (no built-in player).
- **YouTube & 1,000+ video sites (`yt-dlp` + `FFmpeg`)** — Embedded `youtubedl-android` (`0.18.1`, `arm64-v8a`) initialized lazily, with auto-detection for YouTube/TikTok/Instagram/X/Reddit/Twitch/Vimeo/SoundCloud, manual **Extract video** chip for any supported site, quality presets (**Best MP4**, **4K** down to **360p**), **Audio (M4A / MP3)** extraction with metadata, and in-app **Update yt-dlp** in Settings.
- **BitTorrent & magnet links** — Powered by `libtorrent4j` (`arm64-v8a`), lazy session startup (zero overhead when you aren't downloading torrents), file selection before download, DHT toggle, upload/download speed limits, resume data persistence, and seeding disabled by default on mobile.
- **Modern Android background execution** — Uses Android 14+ **User-Initiated Data Transfer (UIDT)** jobs via `JobScheduler.setUserInitiated(true)` to avoid Android 15/16's 6-hour `dataSync` foreground service limit, with a defensive `dataSync` foreground service (`onTimeout()`) fallback on Android 10–13.
- **Scoped storage** — Saves completed files to `Downloads/FetchDeck/` via `MediaStore` or a custom folder picked with Storage Access Framework. No broad storage permissions required.
- **Material You UI** — Android 12+ wallpaper-derived colours (`dynamic_color`), accent picker, Bold/Exact/Expressive palette styles, contrast boost, light/dark/system themes, and Android 13+ monochrome themed launcher icon.
- **Link capture & utilities** — Share-sheet (`ACTION_SEND`), `magnet:` / `.torrent` / `.m3u8` `ACTION_VIEW` intent filters, global speed limit, Wi-Fi-only mode, notifications with quick Pause All, streaming MD5/SHA-1/SHA-256 checksum verification, and manual GitHub release update check.

## Requirements

- Android 10 (API 29) or newer
- `arm64-v8a` device (v0.1.0 release APK targets `arm64-v8a` to stay lean)

## Install

Download `FetchDeck-v0.2.2-arm64.apk` from the [Releases](https://github.com/goodeesh/fetchdeck/releases) page and sideload it.

## Build from source

```bash
flutter pub get
flutter gen-l10n
python3 tool/generate_icon.py   # optional: regenerate launcher icons & mark
flutter build apk --release --target-platform=android-arm64
```

Requires Flutter 3.47+ (Dart 3.13+), JDK 17, and Android SDK 35.

## License

MIT — see [LICENSE](LICENSE). Bundled fonts (`Inter`, `JetBrainsMono`) are SIL OFL — see `assets/fonts/`.
