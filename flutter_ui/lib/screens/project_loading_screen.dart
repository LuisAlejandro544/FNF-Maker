// Archivo: flutter_ui/lib/screens/project_loading_screen.dart
// Propósito: Pantalla dedicada de carga al abrir, crear o importar un proyecto desde el menú
// principal, reflejando el progreso real de lectura/decodificación en `Dispatchers.IO` y Rust.

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/studio_loading_visuals.dart';

class ProjectLoadingScreen extends StatelessWidget {
  const ProjectLoadingScreen({
    super.key,
    required this.payload,
  });

  final StudioProjectPayload payload;

  @override
  Widget build(BuildContext context) {
    final ProjectLoadingDto loading = payload.projectLoading;
    final GfxCapabilitiesDto gfx = payload.gfxCapabilities;
    final double clamped = loading.progress.clamp(0.0, 1.0);
    final int pct = (clamped * 100).round().clamp(0, 100);
    final int activeStep = clamped < 0.45
        ? 0
        : (clamped < 0.80 ? 1 : 2);

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 640),
            child: Container(
              margin: const EdgeInsets.all(16),
              padding: const EdgeInsets.all(22),
              decoration: BoxDecoration(
                color: StudioColors.bgCard,
                borderRadius: BorderRadius.circular(18),
                border: Border.all(
                  color: StudioColors.cyan.withValues(alpha: 0.5),
                ),
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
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
                          Icons.folder_open_rounded,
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
                              'Abriendo Proyecto',
                              style: TextStyle(
                                color: StudioColors.textSecondary,
                                fontSize: 12,
                                fontWeight: FontWeight.w500,
                              ),
                            ),
                            Text(
                              loading.projectName.trim().isEmpty
                                  ? 'FunkyAnvil Mod'
                                  : loading.projectName,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(
                                color: StudioColors.textPrimary,
                                fontSize: 18,
                                fontWeight: FontWeight.w800,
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
                        size: 64,
                        strokeWidth: 4.5,
                        child: Text(
                          '$pct%',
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
                    steps: const ['Proyecto', 'Personajes', 'Gráficos'],
                    activeIndex: activeStep,
                    accentColor: StudioColors.emerald,
                  ),
                  const SizedBox(height: 14),
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          loading.phase.trim().isEmpty
                              ? 'Preparando los archivos del proyecto...'
                              : loading.phase,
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
                  const SizedBox(height: 14),
                  Row(
                    children: [
                      const Expanded(
                        child: _LoadingSubsystemBadge(
                          icon: Icons.audio_file_rounded,
                          label: 'Audio del Estudio',
                          accent: StudioColors.emerald,
                        ),
                      ),
                      const SizedBox(width: 8),
                      const Expanded(
                        child: _LoadingSubsystemBadge(
                          icon: Icons.layers_rounded,
                          label: 'Personajes y Skins',
                          accent: StudioColors.amber,
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: _LoadingSubsystemBadge(
                          icon: Icons.memory_rounded,
                          label: 'Gráficos (${gfx.activeBackendBadge})',
                          accent: StudioColors.orange,
                        ),
                      ),
                    ],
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

class _LoadingSubsystemBadge extends StatelessWidget {
  const _LoadingSubsystemBadge({
    required this.icon,
    required this.label,
    required this.accent,
  });

  final IconData icon;
  final String label;
  final Color accent;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 7),
      decoration: BoxDecoration(
        color: StudioColors.bgCardElevated,
        borderRadius: BorderRadius.circular(9),
        border: Border.all(color: accent.withValues(alpha: 0.38)),
      ),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          Icon(icon, color: accent, size: 14),
          const SizedBox(width: 5),
          Flexible(
            child: Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                color: StudioColors.textSecondary,
                fontSize: 10.5,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
