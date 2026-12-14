// Archivo: flutter_ui/lib/main.dart
// Propósito: Punto de entrada del módulo Flutter Add-to-App embebido en FunkyAnvil Mobile,
// despachando dinámicamente entre las pantallas migradas (`boot_loading`, `project_loading`,
// `projects`, `hot_compile`, `audio_adapt`, `hub`, `chart`, `audio` y `modal_only`) y
// superponiendo los 4 diálogos modales (`changelog`, `countdown`, `character_icons`, `arrow_skin`).

import 'package:material_ui/material_ui.dart';
import 'bridge/studio_bridge.dart';
import 'models/studio_models.dart';
import 'screens/audio_adapt_screen.dart';
import 'screens/audio_music_screen.dart';
import 'screens/boot_loading_screen.dart';
import 'screens/chart_screen.dart';
import 'screens/hot_compile_screen.dart';
import 'screens/hub_screen.dart';
import 'screens/project_loading_screen.dart';
import 'screens/projects_screen.dart';
import 'theme/studio_theme.dart';
import 'widgets/popups/arrow_skin_dialog.dart';
import 'widgets/popups/changelog_welcome_dialog.dart';
import 'widgets/popups/character_icons_dialog.dart';
import 'widgets/popups/countdown_assets_dialog.dart';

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

  Widget? _buildActivePopup(StudioProjectPayload payload) {
    return switch (payload.activePopup) {
      'changelog' => ChangelogWelcomeDialog(
          bridge: _bridge,
          appVersion: payload.appVersion,
          dto: payload.changelogDialog ?? ChangelogDialogDto.empty(),
        ),
      'countdown' => CountdownAssetsDialog(
          bridge: _bridge,
          dto: payload.countdownDialog ?? CountdownDialogDto.empty(),
        ),
      'character_icons' => CharacterIconsDialog(
          bridge: _bridge,
          dto: payload.characterIconsDialog ?? CharacterIconsDialogDto.empty(),
        ),
      'arrow_skin' => ArrowSkinDialog(
          bridge: _bridge,
          dto: payload.arrowSkinDialog ?? ArrowSkinDialogDto.empty(),
        ),
      _ => null,
    };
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
          final StudioProjectPayload payload = _bridge.payload;
          final Widget? activePopupWidget = _buildActivePopup(payload);

          if (payload.activeRoute == 'modal_only') {
            return Scaffold(
              backgroundColor: Colors.transparent,
              body: Stack(
                children: [
                  if (activePopupWidget != null)
                    Positioned.fill(
                      child: GestureDetector(
                        behavior: HitTestBehavior.opaque,
                        onTap: () =>
                            _bridge.dismissActivePopup(payload.activePopup),
                      ),
                    ),
                  if (activePopupWidget != null)
                    Positioned.fill(child: activePopupWidget),
                ],
              ),
            );
          }

          final Widget screen = switch (payload.activeRoute) {
            'boot_loading' => BootLoadingScreen(payload: payload),
            'project_loading' => ProjectLoadingScreen(payload: payload),
            'projects' => ProjectsScreen(bridge: _bridge),
            'hot_compile' => HotCompileScreen(payload: payload),
            'audio_adapt' => AudioAdaptScreen(payload: payload),
            'hub' => HubScreen(bridge: _bridge),
            'chart' => ChartScreen(bridge: _bridge),
            _ => AudioMusicScreen(bridge: _bridge),
          };

          return Stack(
            children: [
              screen,
              if (activePopupWidget != null) ...[
                Positioned.fill(
                  child: GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: () =>
                        _bridge.dismissActivePopup(payload.activePopup),
                    child: const ColoredBox(color: Color(0xA6000000)),
                  ),
                ),
                Positioned.fill(child: activePopupWidget),
              ],
            ],
          );
        },
      ),
    );
  }
}
