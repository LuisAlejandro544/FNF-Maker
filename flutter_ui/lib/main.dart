// Archivo: flutter_ui/lib/main.dart
// Propósito: Punto de entrada del módulo Flutter Add-to-App embebido en FunkyAnvil Mobile,
// despachando dinámicamente entre las pantallas migradas (`boot_loading`, `project_loading`,
// `projects`, `hot_compile`, `audio_adapt` y `audio`) según `activeRoute` en `StudioBridge`.

import 'package:material_ui/material_ui.dart';
import 'bridge/studio_bridge.dart';
import 'screens/audio_adapt_screen.dart';
import 'screens/audio_music_screen.dart';
import 'screens/boot_loading_screen.dart';
import 'screens/hot_compile_screen.dart';
import 'screens/project_loading_screen.dart';
import 'screens/projects_screen.dart';
import 'theme/studio_theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const FunkyAnvilFlutterApp());
}

class FunkyAnvilFlutterApp extends StatefulWidget {
  const FunkyAnvilFlutterApp({super.key, this.bridge});

  final StudioBridge? bridge;

  @override
  State<FunkyAnvilFlutterApp> createState() => _FunkyAnvilFlutterAppState();
}

class _FunkyAnvilFlutterAppState extends State<FunkyAnvilFlutterApp> {
  late final StudioBridge _bridge;
  late final bool _ownsBridge;

  @override
  void initState() {
    super.initState();
    _ownsBridge = widget.bridge == null;
    _bridge = widget.bridge ?? StudioBridge();
    if (_ownsBridge) {
      _bridge.initAndFetch();
    }
  }

  @override
  void dispose() {
    if (_ownsBridge) {
      _bridge.dispose();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'FunkyAnvil Studio',
      theme: buildStudioTheme(),
      home: AnimatedBuilder(
        animation: _bridge,
        builder: (context, _) {
          return switch (_bridge.payload.activeRoute) {
            'boot_loading' => BootLoadingScreen(payload: _bridge.payload),
            'project_loading' => ProjectLoadingScreen(payload: _bridge.payload),
            'projects' => ProjectsScreen(bridge: _bridge),
            'hot_compile' => HotCompileScreen(payload: _bridge.payload),
            'audio_adapt' => AudioAdaptScreen(payload: _bridge.payload),
            _ => AudioMusicScreen(bridge: _bridge),
          };
        },
      ),
    );
  }
}
