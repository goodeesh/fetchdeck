import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_en.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations)!;
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[Locale('en')];

  /// No description provided for @appTitle.
  ///
  /// In en, this message translates to:
  /// **'FetchDeck'**
  String get appTitle;

  /// No description provided for @tabActive.
  ///
  /// In en, this message translates to:
  /// **'Active'**
  String get tabActive;

  /// No description provided for @tabCompleted.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get tabCompleted;

  /// No description provided for @tabTorrents.
  ///
  /// In en, this message translates to:
  /// **'Torrents'**
  String get tabTorrents;

  /// No description provided for @tabSettings.
  ///
  /// In en, this message translates to:
  /// **'Settings'**
  String get tabSettings;

  /// No description provided for @addDownload.
  ///
  /// In en, this message translates to:
  /// **'Add download'**
  String get addDownload;

  /// No description provided for @urlOrMagnetLabel.
  ///
  /// In en, this message translates to:
  /// **'URL or magnet link'**
  String get urlOrMagnetLabel;

  /// No description provided for @urlOrMagnetHint.
  ///
  /// In en, this message translates to:
  /// **'https://…, .m3u8, or magnet:?xt=…'**
  String get urlOrMagnetHint;

  /// No description provided for @paste.
  ///
  /// In en, this message translates to:
  /// **'Paste'**
  String get paste;

  /// No description provided for @pickTorrentFile.
  ///
  /// In en, this message translates to:
  /// **'Torrent file'**
  String get pickTorrentFile;

  /// No description provided for @probe.
  ///
  /// In en, this message translates to:
  /// **'Check link'**
  String get probe;

  /// No description provided for @probing.
  ///
  /// In en, this message translates to:
  /// **'Checking link…'**
  String get probing;

  /// No description provided for @fileNameLabel.
  ///
  /// In en, this message translates to:
  /// **'File name'**
  String get fileNameLabel;

  /// No description provided for @connectionsLabel.
  ///
  /// In en, this message translates to:
  /// **'Connections'**
  String get connectionsLabel;

  /// No description provided for @qualityLabel.
  ///
  /// In en, this message translates to:
  /// **'Stream quality'**
  String get qualityLabel;

  /// No description provided for @selectFilesLabel.
  ///
  /// In en, this message translates to:
  /// **'Files to download'**
  String get selectFilesLabel;

  /// No description provided for @customHeadersLabel.
  ///
  /// In en, this message translates to:
  /// **'Custom headers (optional)'**
  String get customHeadersLabel;

  /// No description provided for @customHeadersHint.
  ///
  /// In en, this message translates to:
  /// **'Referer: https://example.com\nCookie: key=value'**
  String get customHeadersHint;

  /// No description provided for @destinationLabel.
  ///
  /// In en, this message translates to:
  /// **'Destination'**
  String get destinationLabel;

  /// No description provided for @defaultDownloadsFolder.
  ///
  /// In en, this message translates to:
  /// **'Downloads/FetchDeck'**
  String get defaultDownloadsFolder;

  /// No description provided for @changeFolder.
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get changeFolder;

  /// No description provided for @wifiOnlyLabel.
  ///
  /// In en, this message translates to:
  /// **'Wi-Fi only'**
  String get wifiOnlyLabel;

  /// No description provided for @startDownload.
  ///
  /// In en, this message translates to:
  /// **'Download'**
  String get startDownload;

  /// No description provided for @pause.
  ///
  /// In en, this message translates to:
  /// **'Pause'**
  String get pause;

  /// No description provided for @resume.
  ///
  /// In en, this message translates to:
  /// **'Resume'**
  String get resume;

  /// No description provided for @retry.
  ///
  /// In en, this message translates to:
  /// **'Retry'**
  String get retry;

  /// No description provided for @cancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get cancel;

  /// No description provided for @delete.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get delete;

  /// No description provided for @deleteWithFile.
  ///
  /// In en, this message translates to:
  /// **'Delete with file'**
  String get deleteWithFile;

  /// No description provided for @openFile.
  ///
  /// In en, this message translates to:
  /// **'Open'**
  String get openFile;

  /// No description provided for @pauseAll.
  ///
  /// In en, this message translates to:
  /// **'Pause all'**
  String get pauseAll;

  /// No description provided for @resumeAll.
  ///
  /// In en, this message translates to:
  /// **'Resume all'**
  String get resumeAll;

  /// No description provided for @emptyActiveTitle.
  ///
  /// In en, this message translates to:
  /// **'No active downloads'**
  String get emptyActiveTitle;

  /// No description provided for @emptyActiveBody.
  ///
  /// In en, this message translates to:
  /// **'Tap + to add a direct link, HLS video stream, or magnet link.'**
  String get emptyActiveBody;

  /// No description provided for @emptyCompletedTitle.
  ///
  /// In en, this message translates to:
  /// **'Nothing completed yet'**
  String get emptyCompletedTitle;

  /// No description provided for @emptyCompletedBody.
  ///
  /// In en, this message translates to:
  /// **'Finished files are saved straight to Downloads/FetchDeck.'**
  String get emptyCompletedBody;

  /// No description provided for @emptyTorrentsTitle.
  ///
  /// In en, this message translates to:
  /// **'No torrents yet'**
  String get emptyTorrentsTitle;

  /// No description provided for @emptyTorrentsBody.
  ///
  /// In en, this message translates to:
  /// **'Paste a magnet link or open a .torrent file to get started.'**
  String get emptyTorrentsBody;

  /// No description provided for @filterAll.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get filterAll;

  /// No description provided for @filterHttp.
  ///
  /// In en, this message translates to:
  /// **'Files'**
  String get filterHttp;

  /// No description provided for @filterHls.
  ///
  /// In en, this message translates to:
  /// **'Streams'**
  String get filterHls;

  /// No description provided for @filterTorrent.
  ///
  /// In en, this message translates to:
  /// **'Torrents'**
  String get filterTorrent;

  /// No description provided for @statusQueued.
  ///
  /// In en, this message translates to:
  /// **'Queued'**
  String get statusQueued;

  /// No description provided for @statusProbing.
  ///
  /// In en, this message translates to:
  /// **'Probing'**
  String get statusProbing;

  /// No description provided for @statusRunning.
  ///
  /// In en, this message translates to:
  /// **'Downloading'**
  String get statusRunning;

  /// No description provided for @statusPaused.
  ///
  /// In en, this message translates to:
  /// **'Paused'**
  String get statusPaused;

  /// No description provided for @statusWaitingNetwork.
  ///
  /// In en, this message translates to:
  /// **'Waiting for Wi-Fi / network'**
  String get statusWaitingNetwork;

  /// No description provided for @statusMerging.
  ///
  /// In en, this message translates to:
  /// **'Finalizing'**
  String get statusMerging;

  /// No description provided for @statusCompleted.
  ///
  /// In en, this message translates to:
  /// **'Completed'**
  String get statusCompleted;

  /// No description provided for @statusFailed.
  ///
  /// In en, this message translates to:
  /// **'Failed'**
  String get statusFailed;

  /// No description provided for @statusCancelled.
  ///
  /// In en, this message translates to:
  /// **'Cancelled'**
  String get statusCancelled;

  /// No description provided for @detailTitle.
  ///
  /// In en, this message translates to:
  /// **'Download details'**
  String get detailTitle;

  /// No description provided for @detailSegments.
  ///
  /// In en, this message translates to:
  /// **'Segments'**
  String get detailSegments;

  /// No description provided for @detailTransfer.
  ///
  /// In en, this message translates to:
  /// **'Transfer'**
  String get detailTransfer;

  /// No description provided for @detailSource.
  ///
  /// In en, this message translates to:
  /// **'Source'**
  String get detailSource;

  /// No description provided for @detailChecksum.
  ///
  /// In en, this message translates to:
  /// **'Verify checksum'**
  String get detailChecksum;

  /// No description provided for @detailUpdateUrl.
  ///
  /// In en, this message translates to:
  /// **'Update URL'**
  String get detailUpdateUrl;

  /// No description provided for @detailUpdateUrlHint.
  ///
  /// In en, this message translates to:
  /// **'Replace an expired signed URL without losing progress.'**
  String get detailUpdateUrlHint;

  /// No description provided for @detailSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get detailSave;

  /// No description provided for @settingsAppearance.
  ///
  /// In en, this message translates to:
  /// **'Appearance'**
  String get settingsAppearance;

  /// No description provided for @settingsDynamicColor.
  ///
  /// In en, this message translates to:
  /// **'Wallpaper colours (Material You)'**
  String get settingsDynamicColor;

  /// No description provided for @settingsDynamicColorSub.
  ///
  /// In en, this message translates to:
  /// **'Pull theme colours from your Android 12+ wallpaper'**
  String get settingsDynamicColorSub;

  /// No description provided for @settingsAccent.
  ///
  /// In en, this message translates to:
  /// **'Accent colour'**
  String get settingsAccent;

  /// No description provided for @settingsPaletteStyle.
  ///
  /// In en, this message translates to:
  /// **'Palette style'**
  String get settingsPaletteStyle;

  /// No description provided for @settingsContrast.
  ///
  /// In en, this message translates to:
  /// **'Contrast boost'**
  String get settingsContrast;

  /// No description provided for @settingsThemeMode.
  ///
  /// In en, this message translates to:
  /// **'Theme mode'**
  String get settingsThemeMode;

  /// No description provided for @settingsEngine.
  ///
  /// In en, this message translates to:
  /// **'Download engine'**
  String get settingsEngine;

  /// No description provided for @settingsMaxConcurrent.
  ///
  /// In en, this message translates to:
  /// **'Simultaneous downloads'**
  String get settingsMaxConcurrent;

  /// No description provided for @settingsDefaultConnections.
  ///
  /// In en, this message translates to:
  /// **'Default HTTP/HLS connections'**
  String get settingsDefaultConnections;

  /// No description provided for @settingsSpeedLimit.
  ///
  /// In en, this message translates to:
  /// **'Global speed limit'**
  String get settingsSpeedLimit;

  /// No description provided for @settingsUnlimited.
  ///
  /// In en, this message translates to:
  /// **'Unlimited'**
  String get settingsUnlimited;

  /// No description provided for @settingsWifiOnlyDefault.
  ///
  /// In en, this message translates to:
  /// **'Default to Wi-Fi only'**
  String get settingsWifiOnlyDefault;

  /// No description provided for @settingsTorrent.
  ///
  /// In en, this message translates to:
  /// **'BitTorrent'**
  String get settingsTorrent;

  /// No description provided for @settingsDht.
  ///
  /// In en, this message translates to:
  /// **'Enable DHT'**
  String get settingsDht;

  /// No description provided for @settingsSeedAfterComplete.
  ///
  /// In en, this message translates to:
  /// **'Seed after completion'**
  String get settingsSeedAfterComplete;

  /// No description provided for @settingsSeedAfterCompleteSub.
  ///
  /// In en, this message translates to:
  /// **'Off by default to save battery and mobile data'**
  String get settingsSeedAfterCompleteSub;

  /// No description provided for @settingsUploadLimit.
  ///
  /// In en, this message translates to:
  /// **'Upload speed limit'**
  String get settingsUploadLimit;

  /// No description provided for @settingsStorage.
  ///
  /// In en, this message translates to:
  /// **'Storage & system'**
  String get settingsStorage;

  /// No description provided for @settingsDefaultFolder.
  ///
  /// In en, this message translates to:
  /// **'Default download folder'**
  String get settingsDefaultFolder;

  /// No description provided for @settingsResetFolder.
  ///
  /// In en, this message translates to:
  /// **'Reset to default'**
  String get settingsResetFolder;

  /// No description provided for @settingsNotifications.
  ///
  /// In en, this message translates to:
  /// **'Notifications'**
  String get settingsNotifications;

  /// No description provided for @settingsNotificationsSub.
  ///
  /// In en, this message translates to:
  /// **'Show active transfer progress and quick controls'**
  String get settingsNotificationsSub;

  /// No description provided for @settingsNotificationsGranted.
  ///
  /// In en, this message translates to:
  /// **'Enabled'**
  String get settingsNotificationsGranted;

  /// No description provided for @settingsNotificationsEnable.
  ///
  /// In en, this message translates to:
  /// **'Enable'**
  String get settingsNotificationsEnable;

  /// No description provided for @settingsAbout.
  ///
  /// In en, this message translates to:
  /// **'About'**
  String get settingsAbout;

  /// No description provided for @settingsAboutSub.
  ///
  /// In en, this message translates to:
  /// **'Version, source code and manual update check'**
  String get settingsAboutSub;

  /// No description provided for @notificationsHiddenBanner.
  ///
  /// In en, this message translates to:
  /// **'Notifications are off — downloads still run, but progress won\'t appear in the shade.'**
  String get notificationsHiddenBanner;

  /// No description provided for @infoVersion.
  ///
  /// In en, this message translates to:
  /// **'Version {version}'**
  String infoVersion(String version);

  /// No description provided for @infoVersionWithBuild.
  ///
  /// In en, this message translates to:
  /// **'Version {version} (build {build})'**
  String infoVersionWithBuild(String version, String build);

  /// No description provided for @infoChecking.
  ///
  /// In en, this message translates to:
  /// **'Checking…'**
  String get infoChecking;

  /// No description provided for @infoCheckForUpdates.
  ///
  /// In en, this message translates to:
  /// **'Check for updates'**
  String get infoCheckForUpdates;

  /// No description provided for @infoOpenReleasePage.
  ///
  /// In en, this message translates to:
  /// **'Open release page'**
  String get infoOpenReleasePage;

  /// No description provided for @infoDistributedVia.
  ///
  /// In en, this message translates to:
  /// **'Releases on GitHub'**
  String get infoDistributedVia;

  /// No description provided for @infoMitLicense.
  ///
  /// In en, this message translates to:
  /// **'MIT License · Source code'**
  String get infoMitLicense;

  /// No description provided for @infoPrivacyNotice.
  ///
  /// In en, this message translates to:
  /// **'No ads, no analytics, no background telemetry.'**
  String get infoPrivacyNotice;

  /// No description provided for @infoNoBrowser.
  ///
  /// In en, this message translates to:
  /// **'No browser app found to open this link.'**
  String get infoNoBrowser;

  /// No description provided for @copyLink.
  ///
  /// In en, this message translates to:
  /// **'Copy link'**
  String get copyLink;

  /// No description provided for @linkCopied.
  ///
  /// In en, this message translates to:
  /// **'Link copied to clipboard'**
  String get linkCopied;

  /// No description provided for @removeFromList.
  ///
  /// In en, this message translates to:
  /// **'Remove from list'**
  String get removeFromList;

  /// No description provided for @confirmDeleteTitle.
  ///
  /// In en, this message translates to:
  /// **'Delete download?'**
  String get confirmDeleteTitle;

  /// No description provided for @confirmDeleteBody.
  ///
  /// In en, this message translates to:
  /// **'Remove this item from FetchDeck and also delete the saved file?'**
  String get confirmDeleteBody;

  /// No description provided for @extractVideo.
  ///
  /// In en, this message translates to:
  /// **'Extract video'**
  String get extractVideo;

  /// No description provided for @filterVideo.
  ///
  /// In en, this message translates to:
  /// **'Videos'**
  String get filterVideo;

  /// No description provided for @settingsYtDlp.
  ///
  /// In en, this message translates to:
  /// **'YouTube & video sites (yt-dlp)'**
  String get settingsYtDlp;

  /// No description provided for @settingsYtDlpUpdate.
  ///
  /// In en, this message translates to:
  /// **'Update yt-dlp extractor'**
  String get settingsYtDlpUpdate;

  /// No description provided for @settingsYtDlpUpdateSub.
  ///
  /// In en, this message translates to:
  /// **'Keep YouTube and 1,000+ supported sites working without waiting for an app update'**
  String get settingsYtDlpUpdateSub;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppLocalizationsEn();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
