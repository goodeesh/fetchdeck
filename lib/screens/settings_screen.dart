import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import 'package:fetchdeck/l10n/l10n.dart';
import 'package:fetchdeck/screens/app_info_sheet.dart';
import 'package:fetchdeck/services/download_bridge.dart';
import 'package:fetchdeck/state/app_state.dart';
import 'package:fetchdeck/theme/fetchdeck_theme.dart';
import 'package:fetchdeck/theme/mono_motion.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';
import 'package:fetchdeck/version.dart';
import 'package:fetchdeck/widgets/ui.dart';

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  String? _ytDlpVersion;
  bool _updatingYtDlp = false;

  Future<void> _checkOrUpdateYtDlp({String channel = 'STABLE'}) async {
    setState(() => _updatingYtDlp = true);
    try {
      final res = await DownloadBridge.updateYtDlp(channel: channel);
      if (!mounted) return;
      final version = res['version']?.toString();
      final status = res['status']?.toString() ?? 'DONE';
      setState(() => _ytDlpVersion = version);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            status == 'ALREADY_UP_TO_DATE'
                ? 'yt-dlp ($channel) is already up to date${version != null ? ' ($version)' : ''}.'
                : 'yt-dlp ($channel) updated${version != null ? ' to $version' : ''}.',
          ),
        ),
      );
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('yt-dlp update failed: $e')));
      }
    } finally {
      if (mounted) setState(() => _updatingYtDlp = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final tokens = context.tokens;
    final app = context.watch<AppState>();

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 96),
      children: [
        sectionTitle(context, l10n.settingsAppearance),
        const SizedBox(height: 8),
        card(
          context,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(l10n.settingsDynamicColor),
                subtitle: Text(
                  app.dynamicColorAvailable
                      ? l10n.settingsDynamicColorSub
                      : 'Unavailable on this Android version — using accent picker',
                  style: tokens.bodySm,
                ),
                value: app.useDynamicColor && app.dynamicColorAvailable,
                onChanged: app.dynamicColorAvailable
                    ? (v) => app.setUseDynamicColor(v)
                    : null,
              ),
              const SizedBox(height: 10),
              Text(l10n.settingsAccent, style: tokens.bodySm),
              const SizedBox(height: 8),
              Wrap(
                spacing: 10,
                runSpacing: 10,
                children: FetchDeckTheme.accentPresets.map((c) {
                  final selected =
                      (!app.useDynamicColor || !app.dynamicColorAvailable) &&
                          app.accentColor.toARGB32() == c.toARGB32();
                  return GestureDetector(
                    onTap: () => app.setAccentColor(c),
                    child: Container(
                      width: 34,
                      height: 34,
                      decoration: BoxDecoration(
                        color: c,
                        shape: BoxShape.circle,
                        border: Border.all(
                          color: selected ? tokens.textPrimary : Colors.transparent,
                          width: 2.5,
                        ),
                      ),
                      child: selected
                          ? const Icon(Icons.check_rounded, size: 18, color: Colors.white)
                          : null,
                    ),
                  );
                }).toList(),
              ),
              const SizedBox(height: 16),
              Text(l10n.settingsPaletteStyle, style: tokens.bodySm),
              const SizedBox(height: 8),
              MorphingSegmented<DynamicSchemeVariant>(
                value: app.paletteVariant,
                items: FetchDeckTheme.paletteVariants,
                labelBuilder: FetchDeckTheme.paletteLabel,
                onChanged: app.setPaletteVariant,
              ),
              const SizedBox(height: 16),
              Text(
                '${l10n.settingsContrast}: ${(app.contrastLevel * 100).round()}%',
                style: tokens.bodySm,
              ),
              Slider(
                min: 0,
                max: 1,
                divisions: 4,
                value: app.contrastLevel,
                onChanged: app.setContrastLevel,
              ),
              const SizedBox(height: 8),
              Text(l10n.settingsThemeMode, style: tokens.bodySm),
              const SizedBox(height: 8),
              MorphingSegmented<ThemeMode>(
                value: app.themeMode,
                items: const [ThemeMode.system, ThemeMode.dark, ThemeMode.light],
                labelBuilder: (m) => switch (m) {
                  ThemeMode.system => 'System',
                  ThemeMode.dark => 'Dark',
                  ThemeMode.light => 'Light',
                },
                onChanged: app.setThemeMode,
              ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        sectionTitle(context, l10n.settingsEngine),
        const SizedBox(height: 8),
        card(
          context,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('${l10n.settingsMaxConcurrent}: ${app.maxConcurrent}', style: tokens.bodyMd),
              Slider(
                min: 1,
                max: 8,
                divisions: 7,
                value: app.maxConcurrent.toDouble(),
                onChanged: (v) => app.setMaxConcurrent(v.round()),
              ),
              Text(
                '${l10n.settingsDefaultConnections}: ${app.defaultConnections}',
                style: tokens.bodyMd,
              ),
              Slider(
                min: 1,
                max: 16,
                divisions: 15,
                value: app.defaultConnections.toDouble(),
                onChanged: (v) => app.setDefaultConnections(v.round()),
              ),
              Text(
                '${l10n.settingsSpeedLimit}: ${app.globalSpeedLimitKbps == 0 ? l10n.settingsUnlimited : '${app.globalSpeedLimitKbps} KB/s'}',
                style: tokens.bodyMd,
              ),
              Slider(
                min: 0,
                max: 20480,
                divisions: 20,
                value: app.globalSpeedLimitKbps.clamp(0, 20480).toDouble(),
                onChanged: (v) => app.setGlobalSpeedLimitKbps(v.round()),
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(l10n.settingsWifiOnlyDefault),
                value: app.wifiOnlyDefault,
                onChanged: app.setWifiOnlyDefault,
              ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        sectionTitle(context, l10n.settingsTorrent),
        const SizedBox(height: 8),
        card(
          context,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(l10n.settingsDht),
                value: app.dhtEnabled,
                onChanged: app.setDhtEnabled,
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(l10n.settingsSeedAfterComplete),
                subtitle: Text(l10n.settingsSeedAfterCompleteSub, style: tokens.bodySm),
                value: app.seedAfterComplete,
                onChanged: app.setSeedAfterComplete,
              ),
              Text(
                '${l10n.settingsUploadLimit}: ${app.maxUploadKbps == 0 ? l10n.settingsUnlimited : '${app.maxUploadKbps} KB/s'}',
                style: tokens.bodyMd,
              ),
              Slider(
                min: 0,
                max: 10240,
                divisions: 20,
                value: app.maxUploadKbps.clamp(0, 10240).toDouble(),
                onChanged: (v) => app.setMaxUploadKbps(v.round()),
              ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        sectionTitle(context, l10n.settingsYtDlp),
        const SizedBox(height: 8),
        navTile(
          context,
          icon: Icons.ondemand_video_rounded,
          title: l10n.settingsYtDlpUpdate,
          subtitle: _ytDlpVersion != null
              ? 'Installed version: $_ytDlpVersion'
              : l10n.settingsYtDlpUpdateSub,
          trailing: _updatingYtDlp
              ? const SizedBox(
                  width: 18,
                  height: 18,
                  child: CircularProgressIndicator(strokeWidth: 2),
                )
              : TextButton(
                  onPressed: () => _checkOrUpdateYtDlp(channel: 'NIGHTLY'),
                  child: const Text('Nightly'),
                ),
          onTap: _updatingYtDlp ? null : () => _checkOrUpdateYtDlp(channel: 'STABLE'),
        ),
        const SizedBox(height: 20),
        sectionTitle(context, l10n.settingsStorage),
        const SizedBox(height: 8),
        navTile(
          context,
          icon: Icons.folder_outlined,
          title: l10n.settingsDefaultFolder,
          subtitle: app.defaultDestinationUri == null
              ? l10n.defaultDownloadsFolder
              : 'Custom folder selected',
          trailing: app.defaultDestinationUri != null
              ? TextButton(
                  onPressed: () => app.setDefaultDestinationUri(null),
                  child: Text(l10n.settingsResetFolder),
                )
              : null,
          onTap: () async {
            final uri = await DownloadBridge.pickDownloadFolder();
            if (uri != null) await app.setDefaultDestinationUri(uri);
          },
        ),
        navTile(
          context,
          icon: Icons.notifications_outlined,
          title: l10n.settingsNotifications,
          subtitle: l10n.settingsNotificationsSub,
          trailing: statusBadge(
            context,
            app.notificationsGranted
                ? l10n.settingsNotificationsGranted
                : l10n.settingsNotificationsEnable,
            app.notificationsGranted ? tokens.success : tokens.warning,
          ),
          onTap: () => app.requestNotificationPermission(),
        ),
        navTile(
          context,
          icon: Icons.info_outline_rounded,
          title: '${l10n.settingsAbout} · v${AppVersion.current}',
          subtitle: l10n.settingsAboutSub,
          onTap: () => AppInfoSheet.show(context),
        ),
      ],
    );
  }
}
