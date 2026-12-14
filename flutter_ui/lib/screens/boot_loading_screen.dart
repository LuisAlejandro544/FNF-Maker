// Archivo: flutter_ui/lib/screens/boot_loading_screen.dart
// Propósito: Pantalla inicial de arranque del motor nativo Rust (`libpulse_android.so`) y AAudio
// mostrada en Flutter mientras se inicializa la sesión y se sondea la GPU (Vulkan 1.1 / GLES).

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/studio_loading_visuals.dart';

class BootLoadingScreen extends StatelessWidget {
  const BootLoadingScreen({
    super.key,
    required this.payload,
  });

  final StudioProjectPayload payload;

  @override
  Widget build(BuildContext context) {
    final GfxCapabilitiesDto gfx = payload.gfxCapabilities;
    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: Container(
              margin: const EdgeInsets.all(16),
              padding: const EdgeInsets.symmetric(horizontal: 26, vertical: 24),
              decoration: BoxDecoration(
                color: StudioColors.bgCard,
                borderRadius: BorderRadius.circular(18),
                border: Border.all(
                  color: StudioColors.cyan.withValues(alpha: 0.45),
                ),
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const StudioOrbitProgressRing(
                    progress: 0.5,
                    indeterminate: true,
                    size: 68,
                    strokeWidth: 4.5,
                    child: StudioEqualizerBars(
                      barCount: 4,
                      maxHeight: 20,
                      barWidth: 4,
                    ),
                  ),
                  const SizedBox(height: 14),
                  const Text(
                    'FunkyAnvil Mobile',
                    style: TextStyle(
                      color: StudioColors.textPrimary,
                      fontSize: 19,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  const SizedBox(height: 4),
                  const Text(
                    'Preparando tu estudio musical y motor nativo...',
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      color: StudioColors.textSecondary,
                      fontSize: 12.5,
                    ),
                  ),
                  const SizedBox(height: 14),
                  const StudioGlowingProgressBar(
                    progress: 0.5,
                    indeterminate: true,
                    height: 6.5,
                  ),
                  const SizedBox(height: 12),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                    decoration: BoxDecoration(
                      color: StudioColors.bgWell,
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: StudioColors.borderSubtle),
                    ),
                    child: Text(
                      'Núcleo Rust + AAudio · ${gfx.shortSummary}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: StudioColors.textSecondary,
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
