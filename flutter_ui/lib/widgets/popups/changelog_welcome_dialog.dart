// Archivo: flutter_ui/lib/widgets/popups/changelog_welcome_dialog.dart
// Propósito: Ventana emergente de bienvenida y novedades (`CHANGELOG.md`) migrada
// a Flutter 3.50 / Dart 3.14, replicando el diseño oscuro hardware-studio con tarjetas
// por sección, botón opcional "Buscar actualización" en compilaciones release y
// acción principal "¡Empezar!".

import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/popup_models.dart';

class ChangelogWelcomeDialog extends StatelessWidget {
  const ChangelogWelcomeDialog({
    super.key,
    required this.bridge,
    required this.appVersion,
    required this.dto,
  });

  final StudioBridge bridge;
  final String appVersion;
  final ChangelogDialogDto dto;

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double dialogW = (screenSize.width * 0.78).clamp(300.0, 760.0);
    final double maxBodyH = (screenSize.height * 0.48).clamp(160.0, 290.0);
    final String fallbackText = dto.changelogMarkdown.trim().isNotEmpty
        ? dto.changelogMarkdown
        : 'Primera versión estable v$appVersion lista para crear y jugar mods rítmicos en tu teléfono.';

    return Dialog(
      backgroundColor: PopupColors.bgPanel,
      insetPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(18),
        side: const BorderSide(color: PopupColors.borderSubtle),
      ),
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: dialogW,
          maxHeight: (screenSize.height * 0.90).clamp(300.0, 560.0),
        ),
        child: Padding(
          padding: const EdgeInsets.all(18),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  Container(
                    padding: const EdgeInsets.all(8),
                    decoration: BoxDecoration(
                      color: PopupColors.accentOrange.withValues(alpha: 0.16),
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: PopupColors.accentOrange.withValues(alpha: 0.50),
                      ),
                    ),
                    child: const Icon(
                      Icons.new_releases_rounded,
                      color: PopupColors.accentOrange,
                      size: 22,
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Bienvenido a FunkyAnvil Mobile v$appVersion',
                          style: const TextStyle(
                            color: PopupColors.textPrimary,
                            fontWeight: FontWeight.bold,
                            fontSize: 16,
                          ),
                        ),
                        const SizedBox(height: 2),
                        const Text(
                          'Novedades del lanzamiento oficial (CHANGELOG.md)',
                          style: TextStyle(
                            color: PopupColors.textMuted,
                            fontSize: 11,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              Flexible(
                child: ConstrainedBox(
                  constraints: BoxConstraints(maxHeight: maxBodyH),
                  child: SingleChildScrollView(
                    child: dto.sections.isEmpty
                        ? Container(
                            width: double.infinity,
                            padding: const EdgeInsets.all(10),
                            decoration: BoxDecoration(
                              color: PopupColors.bgCard,
                              borderRadius: BorderRadius.circular(10),
                              border:
                                  Border.all(color: PopupColors.borderSubtle),
                            ),
                            child: Text(
                              fallbackText,
                              style: const TextStyle(
                                color: PopupColors.textMuted,
                                fontSize: 11.5,
                                height: 1.4,
                              ),
                            ),
                          )
                        : Column(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              for (int i = 0; i < dto.sections.length; i++) ...[
                                _ChangelogSectionCard(section: dto.sections[i]),
                                if (i + 1 < dto.sections.length)
                                  const SizedBox(height: 8),
                              ],
                            ],
                          ),
                  ),
                ),
              ),
              const SizedBox(height: 14),
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                runAlignment: WrapAlignment.center,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 8,
                children: [
                  if (!dto.isDebugBuild)
                    OutlinedButton.icon(
                      onPressed: dto.isCheckingUpdate
                          ? null
                          : bridge.checkForAppUpdatesNow,
                      style: OutlinedButton.styleFrom(
                        side: const BorderSide(color: PopupColors.borderSubtle),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 12,
                          vertical: 8,
                        ),
                      ),
                      icon: const Icon(
                        Icons.system_update_rounded,
                        color: PopupColors.accentOrange,
                        size: 15,
                      ),
                      label: Text(
                        dto.isCheckingUpdate
                            ? 'Buscando...'
                            : 'Buscar actualización',
                        style: const TextStyle(
                          color: PopupColors.textPrimary,
                          fontSize: 12,
                        ),
                      ),
                    )
                  else
                    const SizedBox.shrink(),
                  FilledButton(
                    onPressed: bridge.dismissChangelogDialog,
                    style: FilledButton.styleFrom(
                      backgroundColor: PopupColors.accentEmerald,
                      foregroundColor: const Color(0xFF042117),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 18,
                        vertical: 10,
                      ),
                    ),
                    child: const Text(
                      '¡Empezar!',
                      style: TextStyle(fontWeight: FontWeight.bold),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ChangelogSectionCard extends StatelessWidget {
  const _ChangelogSectionCard({required this.section});

  final ChangelogSectionDto section;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: PopupColors.bgCard,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: PopupColors.borderSubtle),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                Icons.auto_awesome_rounded,
                color: PopupColors.accentYellow,
                size: 14,
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  section.title,
                  style: const TextStyle(
                    color: PopupColors.accentOrange,
                    fontWeight: FontWeight.bold,
                    fontSize: 12,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 4),
          for (final bullet in section.items)
            Padding(
              padding: const EdgeInsets.only(top: 2),
              child: Text(
                '• $bullet',
                style: const TextStyle(
                  color: PopupColors.textMuted,
                  fontSize: 11,
                  height: 1.35,
                ),
              ),
            ),
        ],
      ),
    );
  }
}
