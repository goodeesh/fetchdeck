// ignore: unused_import
import 'package:intl/intl.dart' as intl;

import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for English (`en`).
class AppLocalizationsEn extends AppLocalizations {
  AppLocalizationsEn([String locale = 'en']) : super(locale);

  @override
  String get appTitle => 'FetchDeck';

  @override
  String get tabActive => 'Active';

  @override
  String get tabCompleted => 'Done';

  @override
  String get tabTorrents => 'Torrents';

  @override
  String get tabSettings => 'Settings';

  @override
  String get addDownload => 'Add download';

  @override
  String get urlOrMagnetLabel => 'URL or magnet link';

  @override
  String get urlOrMagnetHint => 'https://…, .m3u8, or magnet:?xt=…';

  @override
  String get paste => 'Paste';

  @override
  String get pickTorrentFile => 'Torrent file';

  @override
  String get probe => 'Check link';

  @override
  String get probing => 'Checking link…';

  @override
  String get fileNameLabel => 'File name';

  @override
  String get connectionsLabel => 'Connections';

  @override
  String get qualityLabel => 'Stream quality';

  @override
  String get selectFilesLabel => 'Files to download';

  @override
  String get customHeadersLabel => 'Custom headers (optional)';

  @override
  String get customHeadersHint =>
      'Referer: https://example.com\nCookie: key=value';

  @override
  String get destinationLabel => 'Destination';

  @override
  String get defaultDownloadsFolder => 'Downloads/FetchDeck';

  @override
  String get changeFolder => 'Change';

  @override
  String get wifiOnlyLabel => 'Wi-Fi only';

  @override
  String get startDownload => 'Download';

  @override
  String get pause => 'Pause';

  @override
  String get resume => 'Resume';

  @override
  String get retry => 'Retry';

  @override
  String get cancel => 'Cancel';

  @override
  String get delete => 'Delete';

  @override
  String get deleteWithFile => 'Delete with file';

  @override
  String get openFile => 'Open';

  @override
  String get pauseAll => 'Pause all';

  @override
  String get resumeAll => 'Resume all';

  @override
  String get emptyActiveTitle => 'No active downloads';

  @override
  String get emptyActiveBody =>
      'Tap + to add a direct link, HLS video stream, or magnet link.';

  @override
  String get emptyCompletedTitle => 'Nothing completed yet';

  @override
  String get emptyCompletedBody =>
      'Finished files are saved straight to Downloads/FetchDeck.';

  @override
  String get emptyTorrentsTitle => 'No torrents yet';

  @override
  String get emptyTorrentsBody =>
      'Paste a magnet link or open a .torrent file to get started.';

  @override
  String get filterAll => 'All';

  @override
  String get filterHttp => 'Files';

  @override
  String get filterHls => 'Streams';

  @override
  String get filterTorrent => 'Torrents';

  @override
  String get statusQueued => 'Queued';

  @override
  String get statusProbing => 'Probing';

  @override
  String get statusRunning => 'Downloading';

  @override
  String get statusPaused => 'Paused';

  @override
  String get statusWaitingNetwork => 'Waiting for Wi-Fi / network';

  @override
  String get statusMerging => 'Finalizing';

  @override
  String get statusCompleted => 'Completed';

  @override
  String get statusFailed => 'Failed';

  @override
  String get statusCancelled => 'Cancelled';

  @override
  String get detailTitle => 'Download details';

  @override
  String get detailSegments => 'Segments';

  @override
  String get detailTransfer => 'Transfer';

  @override
  String get detailSource => 'Source';

  @override
  String get detailChecksum => 'Verify checksum';

  @override
  String get detailUpdateUrl => 'Update URL';

  @override
  String get detailUpdateUrlHint =>
      'Replace an expired signed URL without losing progress.';

  @override
  String get detailSave => 'Save';

  @override
  String get settingsAppearance => 'Appearance';

  @override
  String get settingsDynamicColor => 'Wallpaper colours (Material You)';

  @override
  String get settingsDynamicColorSub =>
      'Pull theme colours from your Android 12+ wallpaper';

  @override
  String get settingsAccent => 'Accent colour';

  @override
  String get settingsPaletteStyle => 'Palette style';

  @override
  String get settingsContrast => 'Contrast boost';

  @override
  String get settingsThemeMode => 'Theme mode';

  @override
  String get settingsEngine => 'Download engine';

  @override
  String get settingsMaxConcurrent => 'Simultaneous downloads';

  @override
  String get settingsDefaultConnections => 'Default HTTP/HLS connections';

  @override
  String get settingsSpeedLimit => 'Global speed limit';

  @override
  String get settingsUnlimited => 'Unlimited';

  @override
  String get settingsWifiOnlyDefault => 'Default to Wi-Fi only';

  @override
  String get settingsTorrent => 'BitTorrent';

  @override
  String get settingsDht => 'Enable DHT';

  @override
  String get settingsSeedAfterComplete => 'Seed after completion';

  @override
  String get settingsSeedAfterCompleteSub =>
      'Off by default to save battery and mobile data';

  @override
  String get settingsUploadLimit => 'Upload speed limit';

  @override
  String get settingsStorage => 'Storage & system';

  @override
  String get settingsDefaultFolder => 'Default download folder';

  @override
  String get settingsResetFolder => 'Reset to default';

  @override
  String get settingsNotifications => 'Notifications';

  @override
  String get settingsNotificationsSub =>
      'Show active transfer progress and quick controls';

  @override
  String get settingsNotificationsGranted => 'Enabled';

  @override
  String get settingsNotificationsEnable => 'Enable';

  @override
  String get settingsAbout => 'About';

  @override
  String get settingsAboutSub => 'Version, source code and manual update check';

  @override
  String get notificationsHiddenBanner =>
      'Notifications are off — downloads still run, but progress won\'t appear in the shade.';

  @override
  String infoVersion(String version) {
    return 'Version $version';
  }

  @override
  String infoVersionWithBuild(String version, String build) {
    return 'Version $version (build $build)';
  }

  @override
  String get infoChecking => 'Checking…';

  @override
  String get infoCheckForUpdates => 'Check for updates';

  @override
  String get infoOpenReleasePage => 'Open release page';

  @override
  String get infoDistributedVia => 'Releases on GitHub';

  @override
  String get infoMitLicense => 'MIT License · Source code';

  @override
  String get infoPrivacyNotice =>
      'No ads, no analytics, no background telemetry.';

  @override
  String get infoNoBrowser => 'No browser app found to open this link.';

  @override
  String get copyLink => 'Copy link';

  @override
  String get linkCopied => 'Link copied to clipboard';

  @override
  String get removeFromList => 'Remove from list';

  @override
  String get confirmDeleteTitle => 'Delete download?';

  @override
  String get confirmDeleteBody =>
      'Remove this item from FetchDeck and also delete the saved file?';

  @override
  String get extractVideo => 'Extract video';

  @override
  String get filterVideo => 'Videos';

  @override
  String get settingsYtDlp => 'YouTube & video sites (yt-dlp)';

  @override
  String get settingsYtDlpUpdate => 'Update yt-dlp extractor';

  @override
  String get settingsYtDlpUpdateSub =>
      'Keep YouTube and 1,000+ supported sites working without waiting for an app update';
}
