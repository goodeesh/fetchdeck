# Changelog

All notable changes to FetchDeck are documented here.

## [0.2.2] - 2026-12-30

### Fixed
- Automatically recovers from YouTube **`HTTP Error 403: Forbidden`**: on first 403, clears cache, auto-updates `yt-dlp` to the latest `NIGHTLY` build once, and retries with fallback YouTube player clients (`android`, then `web_embedded,tv`).
- Added a **Nightly** update action directly on the **Update yt-dlp extractor** row in **Settings**.
- Failed download cards now display the concise error message directly on the list row.
- Fixed red indeterminate progress animation on failed downloads (now renders a static bar at actual progress).

## [0.2.1] - 2026-12-30

### Fixed
- Fixed YouTube / `yt-dlp` extraction crash (`PlatformException(YTDLP_ERROR, ci, null, null)`) in R8 release builds by adding ProGuard keep rules for `org.apache.commons.compress.**` and `org.apache.commons.io.**` (used reflectively by `youtubedl-android`'s `ZipUtils` / `ExtraFieldUtils` when extracting embedded Python and FFmpeg).
- Improved `yt-dlp` error reporting to include exception class and cause message when extraction or updates fail.

## [0.2.0] - 2026-12-30

### Added
- **YouTube & 1,000+ site video/audio downloader (`yt-dlp` + `FFmpeg`)** powered by `io.github.junkfood02.youtubedl-android:0.18.1` (`arm64-v8a`), initialized lazily so HTTP/HLS/torrent cold starts stay fast.
- Auto-detects YouTube, TikTok, Instagram, X/Twitter, Reddit, Twitch, Vimeo, Facebook, SoundCloud, Bilibili, Dailymotion, and Streamable URLs — plus an **Extract video** chip to force `yt-dlp` on any other supported link.
- Quality & audio presets inside **Add download**: **Best (Auto MP4)**, **4K (2160p)**, **1440p**, **1080p**, **720p**, **480p**, **360p**, **Audio (M4A)**, and **Audio (MP3)** (with embedded metadata).
- In-app **Update yt-dlp extractor** button in **Settings** (`UpdateChannel.STABLE`) so YouTube fixes apply without waiting for an APK update.
- **Videos** filter chip on Active/Done tabs.
- Proper Room DB `Migration(1, 2)` adding `formatSelector` so upgrading from `v0.1.x` keeps all existing download history.

## [0.1.3] - 2026-12-27

### Added
- Long-press menu on download rows with haptic feedback: **Open**, **Pause/Resume/Retry**, **Details**, **Copy link**, **Update URL**, **Remove from list**, and **Delete with file** (with confirmation dialog).

### Fixed
- Fixed clipped floating labels on `Add download` text fields (`URL or magnet link`, `File name`) by placing clear labels above inputs and giving filled text fields distinct surface contrast inside sheets.

## [0.1.2] - 2026-12-27

### Added
- Automatically extracts and pre-fills the filename immediately when sharing/opening/pasting a URL, magnet link (`dn=`), or `.torrent` file — without waiting for (or failing if) the network probe finishes.
- Checks `response-content-disposition`, `filename`, `file`, `name`, and `title` query parameters in both Dart and Kotlin (`HttpProbe`).
- Preserves the real filename of incoming `content://` `.torrent` files via `OpenableColumns.DISPLAY_NAME`.
- Upgrades the suggested filename once probing completes unless you manually edited the filename field.

## [0.1.1] - 2026-12-27

### Added
- Appears in Android's **Open with** (`ACTION_VIEW`) chooser alongside ADM/1DM for `http`/`https` links, including links with explicit MIME types (`video/*`, `audio/*`, `image/*`, `application/*`).
- Expanded `ACTION_SEND` handling to accept `EXTRA_STREAM` and automatically extract the first `http(s)://` or `magnet:?` link from shared text.
- Only copies `content://` URIs to cache when the intent is actually a `.torrent` file.

## [0.1.0] - 2026-12-27

Initial public release.

### Added
- Multi-segment HTTP/HTTPS downloader (OkHttp + `FileChannel` positional writes + dynamic work-stealing + `ETag`/`Last-Modified` resume validation + Room segment persistence).
- Pure-Kotlin HLS (`.m3u8`) downloader supporting master playlist quality selection, clear `AES-128` decryption, resumable segment fetching, and `.ts` / fMP4 (`.mp4`) stitching.
- BitTorrent and magnet link support via `libtorrent4j` (`arm64-v8a`) with lazy `SessionManager`, per-file selection, DHT toggle, speed limits, and persistent resume data.
- Android 14+ User-Initiated Data Transfer (UIDT) `JobService` scheduler with API 29–33 `dataSync` foreground service fallback (`onTimeout()` safe).
- Scoped storage export via `MediaStore` (`Download/FetchDeck/`) and custom SAF folder selection.
- Material You UI derived from MoniTune (`dynamic_color`, Bold/Exact/Expressive palette variants, contrast boost, spring motion, bundled Inter & JetBrainsMono fonts).
- Custom FetchDeck logo, adaptive launcher icons (`mdpi`–`xxxhdpi`), Android 13+ monochrome themed icon, and status-bar notification silhouette.
- Share-sheet and `magnet:` / `.torrent` / `.m3u8` intent handling, streaming MD5/SHA-1/SHA-256 checksum verifier, and manual GitHub update checker.
