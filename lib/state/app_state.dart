import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:fetchdeck/services/download_bridge.dart';
import 'package:fetchdeck/services/wallpaper_palette.dart';
import 'package:fetchdeck/theme/fetchdeck_theme.dart';

class AppState extends ChangeNotifier {
  SharedPreferences? _prefs;

  // Appearance (Material You + MoniTune palette controls)
  bool useDynamicColor = true;
  Color? wallpaperSeed;
  Color accentColor = FetchDeckTheme.fallbackSeed;
  DynamicSchemeVariant paletteVariant = DynamicSchemeVariant.vibrant;
  double contrastLevel = 0.0;
  ThemeMode themeMode = ThemeMode.dark;

  // Engine defaults
  int maxConcurrent = 3;
  int defaultConnections = 8;
  int globalSpeedLimitKbps = 0; // 0 = unlimited
  bool wifiOnlyDefault = false;
  String? defaultDestinationUri;

  // BitTorrent defaults
  bool dhtEnabled = true;
  int maxUploadKbps = 0; // 0 = unlimited
  bool seedAfterComplete = false;

  // Notification state
  bool notificationsGranted = true;

  Color get effectiveSeed {
    if (useDynamicColor && wallpaperSeed != null) {
      return wallpaperSeed!;
    }
    return accentColor;
  }

  bool get dynamicColorAvailable => wallpaperSeed != null;

  Future<void> init() async {
    _prefs = await SharedPreferences.getInstance();
    wallpaperSeed = await WallpaperPalette.seedColor();

    useDynamicColor = _prefs?.getBool('use_dynamic_color') ?? true;
    final storedAccent = _prefs?.getInt('accent_color');
    if (storedAccent != null) accentColor = Color(storedAccent);

    final variantName = _prefs?.getString('palette_variant');
    if (variantName != null) {
      paletteVariant = FetchDeckTheme.paletteVariants.firstWhere(
        (v) => v.name == variantName,
        orElse: () => DynamicSchemeVariant.vibrant,
      );
    }
    contrastLevel = _prefs?.getDouble('contrast_level') ?? 0.0;
    final modeIdx = _prefs?.getInt('theme_mode') ?? ThemeMode.dark.index;
    themeMode = ThemeMode.values[modeIdx.clamp(0, ThemeMode.values.length - 1)];

    maxConcurrent = _prefs?.getInt('max_concurrent') ?? 3;
    defaultConnections = _prefs?.getInt('default_connections') ?? 8;
    globalSpeedLimitKbps = _prefs?.getInt('global_speed_limit_kbps') ?? 0;
    wifiOnlyDefault = _prefs?.getBool('wifi_only_default') ?? false;
    defaultDestinationUri = _prefs?.getString('default_destination_uri');

    dhtEnabled = _prefs?.getBool('dht_enabled') ?? true;
    maxUploadKbps = _prefs?.getInt('max_upload_kbps') ?? 0;
    seedAfterComplete = _prefs?.getBool('seed_after_complete') ?? false;

    notificationsGranted = await DownloadBridge.hasNotificationPermission().catchError((_) => true);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> refreshNotificationPermission() async {
    notificationsGranted = await DownloadBridge.hasNotificationPermission().catchError((_) => true);
    notifyListeners();
  }

  Future<bool> requestNotificationPermission() async {
    final ok = await DownloadBridge.requestNotificationPermission().catchError((_) => false);
    notificationsGranted = ok;
    notifyListeners();
    return ok;
  }

  Future<void> setUseDynamicColor(bool value) async {
    useDynamicColor = value;
    await _prefs?.setBool('use_dynamic_color', value);
    notifyListeners();
  }

  Future<void> setAccentColor(Color color) async {
    accentColor = color;
    useDynamicColor = false;
    await _prefs?.setInt('accent_color', color.toARGB32());
    await _prefs?.setBool('use_dynamic_color', false);
    notifyListeners();
  }

  Future<void> setPaletteVariant(DynamicSchemeVariant variant) async {
    paletteVariant = variant;
    await _prefs?.setString('palette_variant', variant.name);
    notifyListeners();
  }

  Future<void> setContrastLevel(double value) async {
    contrastLevel = value.clamp(0.0, 1.0);
    await _prefs?.setDouble('contrast_level', contrastLevel);
    notifyListeners();
  }

  Future<void> setThemeMode(ThemeMode mode) async {
    themeMode = mode;
    await _prefs?.setInt('theme_mode', mode.index);
    notifyListeners();
  }

  Future<void> setMaxConcurrent(int value) async {
    maxConcurrent = value.clamp(1, 8);
    await _prefs?.setInt('max_concurrent', maxConcurrent);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> setDefaultConnections(int value) async {
    defaultConnections = value.clamp(1, 16);
    await _prefs?.setInt('default_connections', defaultConnections);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> setGlobalSpeedLimitKbps(int value) async {
    globalSpeedLimitKbps = value.clamp(0, 1024 * 1024);
    await _prefs?.setInt('global_speed_limit_kbps', globalSpeedLimitKbps);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> setWifiOnlyDefault(bool value) async {
    wifiOnlyDefault = value;
    await _prefs?.setBool('wifi_only_default', value);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> setDefaultDestinationUri(String? uri) async {
    defaultDestinationUri = uri;
    if (uri == null || uri.isEmpty) {
      await _prefs?.remove('default_destination_uri');
    } else {
      await _prefs?.setString('default_destination_uri', uri);
    }
    notifyListeners();
  }

  Future<void> setDhtEnabled(bool value) async {
    dhtEnabled = value;
    await _prefs?.setBool('dht_enabled', value);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> setMaxUploadKbps(int value) async {
    maxUploadKbps = value.clamp(0, 1024 * 1024);
    await _prefs?.setInt('max_upload_kbps', maxUploadKbps);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> setSeedAfterComplete(bool value) async {
    seedAfterComplete = value;
    await _prefs?.setBool('seed_after_complete', value);
    await _syncNativeSettings();
    notifyListeners();
  }

  Future<void> _syncNativeSettings() async {
    try {
      await DownloadBridge.updateSettings(
        maxConcurrent: maxConcurrent,
        defaultConnections: defaultConnections,
        globalSpeedLimitBps: globalSpeedLimitKbps * 1024,
        wifiOnlyDefault: wifiOnlyDefault,
        dhtEnabled: dhtEnabled,
        maxUploadBps: maxUploadKbps * 1024,
        seedAfterComplete: seedAfterComplete,
      );
    } catch (_) {}
  }

  Future<void> recordUpdateCheck({
    required String currentVersion,
    String? latestVersion,
    String? url,
  }) async {
    await _prefs?.setString('last_update_check_ver', latestVersion ?? currentVersion);
    if (url != null) await _prefs?.setString('last_update_url', url);
  }
}
