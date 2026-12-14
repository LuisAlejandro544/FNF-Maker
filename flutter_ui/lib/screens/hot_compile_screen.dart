// Archivo: flutter_ui/lib/screens/hot_compile_screen.dart
// Propósito: Pantalla de compilación e inicialización de escena en Rust (`HotCompile`)
// mostrada antes de entrar a juego, con etapas claras (Imágenes, Eventos, Música, Listo).

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/studio_loading_visuals.dart';

class HotCompileScreen extends StatelessWidget {
  const HotCompileScreen({
    super.key,
    required this.payload,
  });

  final StudioProjectPayload payload;

  @override
  Widget build(BuildContext context) {
    final HotCompileDto hc = payload.hotCompile;
    final double clamped = hc.progress.clamp(0.0, 1.0);
    final int pctInt = (clamped * 100).round().clamp(0, 100);
    final int activeStep = clamped < 0.65
        ? 0
        : (clamped < 0.80 ? 1 : (clamped < 0.90 ? 2 : 3));

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 620),
            child: Container(
              margin: const EdgeInsets.all(16),
              padding: const EdgeInsets.all(22),
              decoration: BoxDecoration(
                color: StudioColors.bgCard,
                borderRadius: BorderRadius.circular(18),
                border: Border.all(
                  color: StudioColors.cyan.withValues(alpha: 0.45),
                ),
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Container(
                        padding: const EdgeInsets.all(10),
                        decoration: BoxDecoration(
                          color: StudioColors.cyan.withValues(alpha: 0.14),
                          borderRadius: BorderRadius.circular(12),
                          border: Border.all(
                            color: StudioColors.cyan.withValues(alpha: 0.35),
                          ),
                        ),
                        child: const Icon(
                          Icons.rocket_launch_rounded,
                          color: StudioColors.cyan,
                          size: 24,
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            const Text(
                              'Preparando el Escenario...',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: StudioColors.textPrimary,
                                fontWeight: FontWeight.w800,
                                fontSize: 18,
                              ),
                            ),
                            Text(
                              'Ajustando calidad para tu dispositivo (${hc.tierLabel})',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(
                                color: StudioColors.textSecondary,
                                fontSize: 11.5,
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(width: 12),
                      StudioOrbitProgressRing(
                        progress: clamped,
                        primaryColor: StudioColors.cyan,
                        secondaryColor: StudioColors.emerald,
                        size: 66,
                        strokeWidth: 4.5,
                        child: Text(
                          '$pctInt%',
                          style: const TextStyle(
                            color: StudioColors.textPrimary,
                            fontWeight: FontWeight.w800,
                            fontSize: 13,
                          ),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 14),
                  StudioMilestoneStepper(
                    steps: const ['Imágenes', 'Eventos', 'Música', 'Listo'],
                    activeIndex: activeStep,
                    accentColor: StudioColors.emerald,
                  ),
                  const SizedBox(height: 14),
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          hc.phase.trim().isEmpty
                              ? 'Optimizando recursos...'
                              : hc.phase,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            color: StudioColors.cyan,
                            fontWeight: FontWeight.w600,
                            fontSize: 12.5,
                          ),
                        ),
                      ),
                      const SizedBox(width: 10),
                      const StudioEqualizerBars(
                        barCount: 4,
                        primaryColor: StudioColors.cyan,
                        secondaryColor: StudioColors.emerald,
                        maxHeight: 16,
                        barWidth: 3.5,
                      ),
                    ],
                  ),
                  const SizedBox(height: 8),
                  StudioGlowingProgressBar(
                    progress: clamped,
                    primaryColor: StudioColors.cyan,
                    secondaryColor: StudioColors.emerald,
                    height: 8,
                  ),
                  if (hc.detail.trim().isNotEmpty) ...[
                    const SizedBox(height: 8),
                    Text(
                      hc.detail,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: StudioColors.textSecondary,
                        fontSize: 11.5,
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
