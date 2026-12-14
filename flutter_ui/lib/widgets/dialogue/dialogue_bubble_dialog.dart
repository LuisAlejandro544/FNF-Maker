// Archivo: flutter_ui/lib/widgets/dialogue/dialogue_bubble_dialog.dart
// Propósito: Ventana emergente modular en Flutter para importar y revisar la burbuja de diálogo
// personalizada (Psych speech_bubble.json, V-Slice dialogue/boxes/*.json y Codename <box>.xml)
// junto con su spritesheet .png/.webp y atlas Sparrow .xml, adaptable a pantalla apaisada.

import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/chart_models.dart';
import '../../theme/studio_theme.dart';

class DialogueBubbleDialog extends StatelessWidget {
  const DialogueBubbleDialog({
    super.key,
    required this.bridge,
  });

  final StudioBridge bridge;

  String _formatLabel(String rawFormat) {
    return switch (rawFormat.trim().toLowerCase()) {
      'psych_bubble' => 'PSYCH ENGINE (.JSON)',
      'vslice_box' => 'V-SLICE BOX (.JSON)',
      'codename_box' => 'CODENAME ENGINE (.XML)',
      _ => rawFormat.trim().isEmpty ? 'DESCRIPCIÓN' : rawFormat.toUpperCase(),
    };
  }

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double viewBottom = MediaQuery.viewInsetsOf(context).bottom;
    final double safeAvailW = (screenSize.width - 28).clamp(260.0, 920.0);
    final double safeAvailH = (screenSize.height - viewBottom - 20).clamp(180.0, 620.0);
    final double dialogW = (screenSize.width * 0.88).clamp(280.0, safeAvailW);
    final double dialogH = (screenSize.height * 0.86).clamp(180.0, safeAvailH);

    return AnimatedBuilder(
      animation: bridge,
      builder: (context, _) {
        final DialogueBubbleDto? bubble = bridge.payload.dialogue.bubble;

        return Dialog(
          backgroundColor: StudioColors.bgCard,
          insetPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
            side: const BorderSide(color: StudioColors.borderStrong),
          ),
          child: SizedBox(
            width: dialogW,
            height: dialogH,
            child: Padding(
              padding: const EdgeInsets.all(14),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  // Cabecera
                  Row(
                    children: [
                      const Icon(
                        Icons.chat_bubble_rounded,
                        color: StudioColors.orange,
                        size: 22,
                      ),
                      const SizedBox(width: 8),
                      const Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Burbuja de Diálogo Personalizada',
                              style: TextStyle(
                                color: StudioColors.textPrimary,
                                fontWeight: FontWeight.w800,
                                fontSize: 15,
                              ),
                            ),
                            Text(
                              'Importa el descriptor de burbuja (Psych speech_bubble.json, V-Slice boxes/*.json o Codename dialoguebox.xml) junto con su .png/.webp y atlas Sparrow .xml.',
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: StudioColors.textSecondary,
                                fontSize: 10.5,
                              ),
                            ),
                          ],
                        ),
                      ),
                      IconButton(
                        onPressed: () => Navigator.of(context).pop(),
                        icon: const Icon(
                          Icons.close_rounded,
                          color: StudioColors.textSecondary,
                        ),
                        visualDensity: VisualDensity.compact,
                      ),
                    ],
                  ),
                  const SizedBox(height: 10),

                  // Barra de importación
                  Container(
                    padding: const EdgeInsets.all(10),
                    decoration: BoxDecoration(
                      color: StudioColors.bgCardElevated,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: StudioColors.borderSubtle),
                    ),
                    child: Wrap(
                      spacing: 8,
                      runSpacing: 6,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        FilledButton.icon(
                          onPressed: bridge.importDialogueBubbleConfig,
                          style: FilledButton.styleFrom(
                            backgroundColor: StudioColors.orange,
                            foregroundColor: const Color(0xFF1F0C00),
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 8,
                            ),
                          ),
                          icon: const Icon(
                            Icons.settings_applications_rounded,
                            size: 15,
                          ),
                          label: const Text(
                            'Config .json/.xml',
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                        ),
                        FilledButton.icon(
                          onPressed: bridge.importDialogueBubblePng,
                          style: FilledButton.styleFrom(
                            backgroundColor: StudioColors.emerald,
                            foregroundColor: const Color(0xFF042014),
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 8,
                            ),
                          ),
                          icon: const Icon(Icons.image_rounded, size: 15),
                          label: const Text(
                            'Imagen .png/.webp',
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                        ),
                        OutlinedButton.icon(
                          onPressed: bridge.importDialogueBubbleXml,
                          style: OutlinedButton.styleFrom(
                            foregroundColor: StudioColors.textPrimary,
                            side: const BorderSide(
                              color: StudioColors.borderStrong,
                            ),
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 8,
                            ),
                          ),
                          icon: const Icon(Icons.view_in_ar_rounded, size: 15),
                          label: const Text(
                            'Atlas Sparrow .xml',
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                        ),
                        OutlinedButton.icon(
                          onPressed:
                              bubble != null ? bridge.clearDialogueBubble : null,
                          style: OutlinedButton.styleFrom(
                            foregroundColor: StudioColors.rose,
                            side: BorderSide(
                              color: StudioColors.rose.withValues(alpha: 0.6),
                            ),
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 8,
                            ),
                          ),
                          icon: const Icon(
                            Icons.delete_outline_rounded,
                            size: 15,
                          ),
                          label: const Text(
                            'Quitar burbuja',
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 10),

                  // Estado actual / Detalles de la burbuja
                  Expanded(
                    child: Container(
                      decoration: BoxDecoration(
                        color: StudioColors.bgCardElevated,
                        borderRadius: BorderRadius.circular(10),
                        border: Border.all(color: StudioColors.borderSubtle),
                      ),
                      child: bubble == null
                          ? const Center(
                              child: Padding(
                                padding: EdgeInsets.all(20),
                                child: Column(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Text(
                                      'Usando burbuja nativa por defecto',
                                      style: TextStyle(
                                        color: StudioColors.textPrimary,
                                        fontWeight: FontWeight.w800,
                                        fontSize: 13.5,
                                      ),
                                    ),
                                    SizedBox(height: 6),
                                    Text(
                                      'Si quieres usar una burbuja de mod (.json de Psych o V-Slice, o .xml de Codename), importa su archivo de configuración, su spritesheet .png/.webp y su atlas Sparrow .xml.',
                                      textAlign: TextAlign.center,
                                      style: TextStyle(
                                        color: StudioColors.textSecondary,
                                        fontSize: 11.5,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            )
                          : ListView(
                              padding: const EdgeInsets.all(12),
                              children: [
                                Row(
                                  children: [
                                    Container(
                                      padding: const EdgeInsets.symmetric(
                                        horizontal: 8,
                                        vertical: 3,
                                      ),
                                      decoration: BoxDecoration(
                                        color: StudioColors.orange
                                            .withValues(alpha: 0.16),
                                        borderRadius: BorderRadius.circular(6),
                                        border: Border.all(
                                          color: StudioColors.orange
                                              .withValues(alpha: 0.45),
                                        ),
                                      ),
                                      child: Text(
                                        _formatLabel(bubble.sourceFormat),
                                        style: const TextStyle(
                                          color: StudioColors.orange,
                                          fontSize: 10,
                                          fontWeight: FontWeight.w800,
                                        ),
                                      ),
                                    ),
                                    const SizedBox(width: 8),
                                    Expanded(
                                      child: Text(
                                        bubble.imageStem?.trim().isNotEmpty ==
                                                true
                                            ? 'Spritesheet: ${bubble.imageStem}'
                                            : 'Burbuja personalizada',
                                        maxLines: 1,
                                        overflow: TextOverflow.ellipsis,
                                        style: const TextStyle(
                                          color: StudioColors.textPrimary,
                                          fontWeight: FontWeight.w800,
                                          fontSize: 12.5,
                                        ),
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 8),
                                Wrap(
                                  spacing: 12,
                                  runSpacing: 6,
                                  children: [
                                    _StatusPill(
                                      label:
                                          'Config: ${bubble.configName?.trim().isNotEmpty == true ? bubble.configName! : 'Pendiente (.json/.xml)'}',
                                      ok: bubble.configName
                                              ?.trim()
                                              .isNotEmpty ==
                                          true,
                                    ),
                                    _StatusPill(
                                      label:
                                          'Imagen: ${bubble.hasImage ? 'Listo (.png/.webp)' : 'Falta (.png/.webp)'}',
                                      ok: bubble.hasImage,
                                    ),
                                    _StatusPill(
                                      label:
                                          'Atlas XML: ${bubble.xmlName?.trim().isNotEmpty == true ? bubble.xmlName! : 'Opcional (.xml)'}',
                                      ok: bubble.xmlName?.trim().isNotEmpty ==
                                          true,
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 10),
                                Container(
                                  padding: const EdgeInsets.all(10),
                                  decoration: BoxDecoration(
                                    color: StudioColors.bgCard,
                                    borderRadius: BorderRadius.circular(8),
                                    border: Border.all(
                                      color: StudioColors.borderSubtle,
                                    ),
                                  ),
                                  child: Wrap(
                                    spacing: 16,
                                    runSpacing: 6,
                                    children: [
                                      Text(
                                        'Posición: (${bubble.positionX.toStringAsFixed(0)}, ${bubble.positionY.toStringAsFixed(0)})',
                                        style: const TextStyle(
                                          color: StudioColors.textSecondary,
                                          fontSize: 11,
                                        ),
                                      ),
                                      Text(
                                        'Margen texto: (${bubble.textOffsetX.toStringAsFixed(0)}, ${bubble.textOffsetY.toStringAsFixed(0)})',
                                        style: const TextStyle(
                                          color: StudioColors.textSecondary,
                                          fontSize: 11,
                                        ),
                                      ),
                                      Text(
                                        'Escala: ${bubble.scale.toStringAsFixed(2)}x',
                                        style: const TextStyle(
                                          color: StudioColors.textSecondary,
                                          fontSize: 11,
                                        ),
                                      ),
                                      Text(
                                        'FlipX: ${bubble.flipX ? 'Sí' : 'No'} · Antialiasing: ${bubble.noAntialiasing ? 'Pixel Art' : 'Suave'}',
                                        style: const TextStyle(
                                          color: StudioColors.textSecondary,
                                          fontSize: 11,
                                        ),
                                      ),
                                      Text(
                                        '${bubble.animationCount} estados · ${bubble.frameCount} frames Sparrow',
                                        style: const TextStyle(
                                          color: StudioColors.emerald,
                                          fontSize: 11,
                                          fontWeight: FontWeight.w700,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                                if (bubble.animations.isNotEmpty) ...[
                                  const SizedBox(height: 10),
                                  const Text(
                                    'Estados de burbuja detectados (open -> loop):',
                                    style: TextStyle(
                                      color: StudioColors.textPrimary,
                                      fontSize: 11.5,
                                      fontWeight: FontWeight.w800,
                                    ),
                                  ),
                                  const SizedBox(height: 6),
                                  for (final anim in bubble.animations)
                                    Container(
                                      margin: const EdgeInsets.only(bottom: 6),
                                      padding: const EdgeInsets.symmetric(
                                        horizontal: 10,
                                        vertical: 7,
                                      ),
                                      decoration: BoxDecoration(
                                        color: StudioColors.bgCard,
                                        borderRadius: BorderRadius.circular(8),
                                        border: Border.all(
                                          color: StudioColors.borderSubtle,
                                        ),
                                      ),
                                      child: Row(
                                        children: [
                                          Text(
                                            anim.name,
                                            style: const TextStyle(
                                              color: StudioColors.orange,
                                              fontWeight: FontWeight.w800,
                                              fontSize: 11.5,
                                            ),
                                          ),
                                          const SizedBox(width: 8),
                                          Expanded(
                                            child: Text(
                                              'open: "${anim.idleName}" (${anim.idleFrames}f)${anim.loopName != null ? ' · loop: "${anim.loopName}" (${anim.loopFrames}f)' : ''}',
                                              maxLines: 1,
                                              overflow: TextOverflow.ellipsis,
                                              style: const TextStyle(
                                                color:
                                                    StudioColors.textSecondary,
                                                fontSize: 10.5,
                                              ),
                                            ),
                                          ),
                                          Text(
                                            '${anim.fps.toStringAsFixed(0)} FPS',
                                            style: const TextStyle(
                                              color: StudioColors.emerald,
                                              fontSize: 10.5,
                                              fontWeight: FontWeight.w700,
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                ],
                              ],
                            ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

class _StatusPill extends StatelessWidget {
  const _StatusPill({
    required this.label,
    required this.ok,
  });

  final String label;
  final bool ok;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: (ok ? StudioColors.emerald : StudioColors.amber)
            .withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(6),
        border: Border.all(
          color: (ok ? StudioColors.emerald : StudioColors.amber)
              .withValues(alpha: 0.45),
        ),
      ),
      child: Text(
        label,
        style: TextStyle(
          color: ok ? StudioColors.emerald : StudioColors.amber,
          fontSize: 10.5,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}
