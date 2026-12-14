// Archivo: flutter_ui/lib/screens/hot_compile_screen.dart
// Propósito: Pantalla de compilación e inicialización de escena en Rust (`HotCompile`)
// mostrada antes de entrar a juego, protagonizada por la animación de forja
// (martillo golpeando yunque) junto a etapas claras (Imágenes, Eventos, Música, Listo).

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/forge_anvil_visual.dart';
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

    final Color forgeAccent = Color.lerp(
      StudioColors.amber,
      StudioColors.cyan,
      (0.20 + clamped * 0.80).clamp(0.0, 1.0),
    )!;

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        child: LayoutBuilder(
          builder: (context, constraints) {
            final bool compactLandscape = constraints.maxHeight < 460;
            final bool wide = constraints.maxWidth >= 560;
            final double pad = compactLandscape ? 10.0 : 16.0;
            final double cardPad = compactLandscape ? 14.0 : 20.0;

            return SingleChildScrollView(
              padding: EdgeInsets.all(pad),
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  minHeight: (constraints.maxHeight - pad * 2).clamp(0.0, 900.0),
                ),
                child: Center(
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 660),
                    child: Container(
                      padding: EdgeInsets.all(cardPad),
                      decoration: BoxDecoration(
                        gradient: const LinearGradient(
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight,
                          colors: [StudioColors.bgCard, StudioColors.bgCardElevated],
                        ),
                        borderRadius: BorderRadius.circular(18),
                        border: Border.all(
                          color: forgeAccent.withValues(alpha: 0.50),
                        ),
                        boxShadow: [
                          BoxShadow(
                            color: forgeAccent.withValues(alpha: 0.14),
                            blurRadius: 24,
                            spreadRadius: 1,
                          ),
                        ],
                      ),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          _buildForgeHeader(
                            hc: hc,
                            clamped: clamped,
                            pctInt: pctInt,
                            forgeAccent: forgeAccent,
                            wide: wide,
                            compact: compactLandscape,
                          ),
                          SizedBox(height: compactLandscape ? 10 : 14),
                          StudioMilestoneStepper(
                            steps: const ['Imágenes', 'Eventos', 'Música', 'Listo'],
                            activeIndex: activeStep,
                            accentColor: StudioColors.emerald,
                          ),
                          SizedBox(height: compactLandscape ? 10 : 14),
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
                                    fontWeight: FontWeight.w700,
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
                            primaryColor: forgeAccent,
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
          },
        ),
      ),
    );
  }

  Widget _buildForgeHeader({
    required HotCompileDto hc,
    required double clamped,
    required int pctInt,
    required Color forgeAccent,
    required bool wide,
    required bool compact,
  }) {
    final Widget forgeShowcase = Container(
      padding: EdgeInsets.symmetric(
        horizontal: wide ? 10 : 8,
        vertical: compact ? 4 : 6,
      ),
      decoration: BoxDecoration(
        color: StudioColors.bgWell,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: forgeAccent.withValues(alpha: 0.38),
        ),
      ),
      child: ForgeHammerAnvilCanvas(
        progress: clamped,
        width: compact ? 132 : 156,
        height: compact ? 74 : 92,
        active: true,
      ),
    );

    final Widget titleAndTier = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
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
        const SizedBox(height: 3),
        Text(
          'Ajustando calidad para tu dispositivo (${hc.tierLabel})',
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            color: StudioColors.textSecondary,
            fontSize: 11.5,
          ),
        ),
        const SizedBox(height: 6),
        Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.hardware_rounded, size: 13, color: forgeAccent),
            const SizedBox(width: 5),
            Text(
              'Forjando assets nativos',
              style: TextStyle(
                color: forgeAccent,
                fontSize: 11,
                fontWeight: FontWeight.w700,
              ),
            ),
          ],
        ),
      ],
    );

    final Widget ring = StudioOrbitProgressRing(
      progress: clamped,
      primaryColor: forgeAccent,
      secondaryColor: StudioColors.emerald,
      size: compact ? 58 : 66,
      strokeWidth: 4.5,
      child: Text(
        '$pctInt%',
        style: const TextStyle(
          color: StudioColors.textPrimary,
          fontWeight: FontWeight.w800,
          fontSize: 13,
        ),
      ),
    );

    if (wide) {
      return Row(
        children: [
          forgeShowcase,
          const SizedBox(width: 14),
          Expanded(child: titleAndTier),
          const SizedBox(width: 12),
          ring,
        ],
      );
    }

    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: titleAndTier),
            const SizedBox(width: 10),
            ring,
          ],
        ),
        const SizedBox(height: 10),
        Center(child: forgeShowcase),
      ],
    );
  }
}
