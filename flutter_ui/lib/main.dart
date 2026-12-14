// Archivo: flutter_ui/lib/main.dart
// Propósito: Punto de entrada del módulo Flutter Add-to-App embebido en FunkyAnvil Mobile
// (`StudioScreen.Audio`), conectando `StudioBridge` con `AudioMusicScreen`.

import 'package:material_ui/material_ui.dart';
import 'bridge/studio_bridge.dart';
import 'screens/audio_music_screen.dart';
import 'theme/studio_theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const FunkyAnvilFlutterApp());
}

class FunkyAnvilFlutterApp extends StatefulWidget {
  const FunkyAnvilFlutterApp({super.key});

  @override
  State<FunkyAnvilFlutterApp> createState() => _FunkyAnvilFlutterAppState();
}

class _FunkyAnvilFlutterAppState extends State<FunkyAnvilFlutterApp> {
  late final StudioBridge _bridge;

  @override
  void initState() {
    super.initState();
    _bridge = StudioBridge();
    _bridge.initAndFetch();
  }

  @override
  void dispose() {
    _bridge.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'FunkyAnvil Studio',
      theme: buildStudioTheme(),
      home: AudioMusicScreen(bridge: _bridge),
    );
  }
}
