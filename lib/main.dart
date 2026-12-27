import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import 'package:fetchdeck/l10n/l10n.dart';
import 'package:fetchdeck/screens/home_shell.dart';
import 'package:fetchdeck/state/app_state.dart';
import 'package:fetchdeck/state/downloads_state.dart';
import 'package:fetchdeck/theme/fetchdeck_theme.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  final appState = AppState();
  await appState.init();

  final downloadsState = DownloadsState();
  await downloadsState.init();

  runApp(
    MultiProvider(
      providers: [
        ChangeNotifierProvider.value(value: appState),
        ChangeNotifierProvider.value(value: downloadsState),
      ],
      child: const FetchDeckApp(),
    ),
  );
}

class FetchDeckApp extends StatelessWidget {
  const FetchDeckApp({super.key});

  @override
  Widget build(BuildContext context) {
    final app = context.watch<AppState>();
    return MaterialApp(
      title: 'FetchDeck',
      debugShowCheckedModeBanner: false,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      themeMode: app.themeMode,
      theme: FetchDeckTheme.build(
        seed: app.effectiveSeed,
        brightness: Brightness.light,
        contrastLevel: app.contrastLevel,
        variant: app.paletteVariant,
      ),
      darkTheme: FetchDeckTheme.build(
        seed: app.effectiveSeed,
        brightness: Brightness.dark,
        contrastLevel: app.contrastLevel,
        variant: app.paletteVariant,
      ),
      home: const HomeShell(),
    );
  }
}
