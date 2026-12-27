import 'dart:async';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import 'package:fetchdeck/l10n/l10n.dart';
import 'package:fetchdeck/screens/add_download_sheet.dart';
import 'package:fetchdeck/screens/downloads_screen.dart';
import 'package:fetchdeck/screens/settings_screen.dart';
import 'package:fetchdeck/state/app_state.dart';
import 'package:fetchdeck/state/downloads_state.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';

class HomeShell extends StatefulWidget {
  const HomeShell({super.key});

  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> {
  int _index = 0;
  StreamSubscription<String>? _intentSub;

  @override
  void initState() {
    super.initState();
    final downloads = context.read<DownloadsState>();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final initial = downloads.consumePendingIncomingUri();
      if (initial != null && mounted) {
        AddDownloadSheet.show(context, initialUri: initial);
      }
    });
    _intentSub = downloads.incomingUriStream.listen((uri) {
      if (mounted) AddDownloadSheet.show(context, initialUri: uri);
    });
  }

  @override
  void dispose() {
    _intentSub?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final tokens = context.tokens;
    final app = context.watch<AppState>();
    final downloads = context.read<DownloadsState>();

    final body = switch (_index) {
      0 => const DownloadsScreen(mode: DownloadsTabMode.active),
      1 => const DownloadsScreen(mode: DownloadsTabMode.completed),
      2 => const DownloadsScreen(mode: DownloadsTabMode.torrents),
      _ => const SettingsScreen(),
    };

    return Scaffold(
      appBar: AppBar(
        title: Row(
          children: [
            Container(
              width: 30,
              height: 30,
              padding: const EdgeInsets.all(5),
              decoration: BoxDecoration(
                gradient: tokens.primaryGradient,
                borderRadius: BorderRadius.circular(9),
              ),
              child: Image.asset(
                'assets/icon/fetchdeck_mark.png',
                color: Colors.white,
              ),
            ),
            const SizedBox(width: 10),
            Text(l10n.appTitle),
          ],
        ),
        actions: [
          if (_index == 0)
            PopupMenuButton<String>(
              onSelected: (v) {
                if (v == 'pause') downloads.pauseAll();
                if (v == 'resume') downloads.resumeAll();
              },
              itemBuilder: (_) => [
                PopupMenuItem(value: 'resume', child: Text(l10n.resumeAll)),
                PopupMenuItem(value: 'pause', child: Text(l10n.pauseAll)),
              ],
            ),
        ],
      ),
      body: DecoratedBox(
        decoration: BoxDecoration(gradient: tokens.backgroundGradient),
        child: Column(
          children: [
            if (!app.notificationsGranted && _index != 3)
              MaterialBanner(
                backgroundColor: tokens.warning.withValues(alpha: 0.12),
                leading: Icon(Icons.notifications_off_outlined, color: tokens.warning),
                content: Text(l10n.notificationsHiddenBanner, style: tokens.bodySm),
                actions: [
                  TextButton(
                    onPressed: () => app.requestNotificationPermission(),
                    child: Text(l10n.settingsNotificationsEnable),
                  ),
                ],
              ),
            Expanded(child: body),
          ],
        ),
      ),
      floatingActionButton: _index == 3
          ? null
          : FloatingActionButton.extended(
              onPressed: () => AddDownloadSheet.show(context),
              icon: const Icon(Icons.add_rounded),
              label: Text(l10n.addDownload),
            ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: [
          NavigationDestination(
            icon: const Icon(Icons.downloading_outlined),
            selectedIcon: const Icon(Icons.downloading_rounded),
            label: l10n.tabActive,
          ),
          NavigationDestination(
            icon: const Icon(Icons.check_circle_outline_rounded),
            selectedIcon: const Icon(Icons.check_circle_rounded),
            label: l10n.tabCompleted,
          ),
          NavigationDestination(
            icon: const Icon(Icons.hub_outlined),
            selectedIcon: const Icon(Icons.hub_rounded),
            label: l10n.tabTorrents,
          ),
          NavigationDestination(
            icon: const Icon(Icons.settings_outlined),
            selectedIcon: const Icon(Icons.settings_rounded),
            label: l10n.tabSettings,
          ),
        ],
      ),
    );
  }
}
