// Archivo: flutter_ui/lib/widgets/dialogue/dialogue_portraits_dialog.dart
// Propósito: Ventana emergente modular en Flutter para gestionar retratos de diálogo
// (Psych, V-Slice speakers/*.json y Codename <character>.xml) con sus archivos .png/.webp
// y atlas Sparrow .xml, usando AnimatedBuilder y barra Wrap sin recortes horizontales.

import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/chart_models.dart';
import '../../theme/studio_theme.dart';

class DialoguePortraitsDialog extends StatefulWidget {
  const DialoguePortraitsDialog({
    super.key,
    required this.bridge,
  });

  final StudioBridge bridge;

  @override
  State<DialoguePortraitsDialog> createState() =>
      _DialoguePortraitsDialogState();
}

class _DialoguePortraitsDialogState extends State<DialoguePortraitsDialog> {
  late final TextEditingController _targetIdController;

  @override
  void initState() {
    super.initState();
    final portraits = widget.bridge.payload.dialogue.portraits;
    final String initialId =
        portraits.isNotEmpty && portraits.first.id.trim().isNotEmpty
            ? portraits.first.id
            : 'dad';
    _targetIdController = TextEditingController(text: initialId);
  }

  @override
  void dispose() {
    _targetIdController.dispose();
    super.dispose();
  }

  List<String> _buildQuickIds(
    List<StageEntitySummaryDto> entities,
    List<DialoguePortraitDto> portraits,
  ) {
    final seen = <String>{'dad', 'bf', 'gf'};
    final out = <String>['dad', 'bf', 'gf'];
    for (final ent in entities) {
      if (ent.role != 'background' &&
          ent.id.trim().isNotEmpty &&
          seen.add(ent.id)) {
        out.add(ent.id);
      }
    }
    for (final p in portraits) {
      if (p.id.trim().isNotEmpty && seen.add(p.id)) {
        out.add(p.id);
      }
    }
    return out;
  }

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double viewBottom = MediaQuery.viewInsetsOf(context).bottom;
    final double safeAvailW = (screenSize.width - 28).clamp(260.0, 960.0);
    final double safeAvailH = (screenSize.height - viewBottom - 20).clamp(180.0, 640.0);
    final double dialogW = (screenSize.width * 0.90).clamp(280.0, safeAvailW);
    final double dialogH = (screenSize.height * 0.88).clamp(180.0, safeAvailH);

    return AnimatedBuilder(
      animation: widget.bridge,
      builder: (context, _) {
        final payload = widget.bridge.payload;
        final portraits = payload.dialogue.portraits;
        final entities = payload.stageEntities;
        final quickIds = _buildQuickIds(entities, portraits);
        final String cleanId = _targetIdController.text.trim().isEmpty
            ? 'dad'
            : _targetIdController.text.trim();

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
                        Icons.face_rounded,
                        color: StudioColors.emerald,
                        size: 22,
                      ),
                      const SizedBox(width: 8),
                      const Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Retratos de Personaje en Diálogo',
                              style: TextStyle(
                                color: StudioColors.textPrimary,
                                fontWeight: FontWeight.w800,
                                fontSize: 15,
                              ),
                            ),
                            Text(
                              'Importa el .json/.xml de retrato (Psych, V-Slice speakers/*.json o Codename <character>.xml) junto con su .png/.webp y atlas Sparrow .xml.',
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

                  // Selector de ID + botones de importación
                  Container(
                    padding: const EdgeInsets.all(10),
                    decoration: BoxDecoration(
                      color: StudioColors.bgCardElevated,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: StudioColors.borderSubtle),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        TextField(
                          controller: _targetIdController,
                          onChanged: (_) => setState(() {}),
                          style: const TextStyle(
                            color: StudioColors.textPrimary,
                            fontSize: 12.5,
                          ),
                          decoration: const InputDecoration(
                            labelText:
                                "ID del retrato (debe coincidir con 'portrait' del diálogo)",
                            labelStyle: TextStyle(fontSize: 11),
                            isDense: true,
                            border: OutlineInputBorder(),
                            contentPadding: EdgeInsets.symmetric(
                              horizontal: 10,
                              vertical: 9,
                            ),
                          ),
                        ),
                        const SizedBox(height: 8),
                        SingleChildScrollView(
                          scrollDirection: Axis.horizontal,
                          child: Row(
                            children: [
                              const Text(
                                'IDs rápidos:',
                                style: TextStyle(
                                  color: StudioColors.textSecondary,
                                  fontSize: 10.5,
                                ),
                              ),
                              const SizedBox(width: 6),
                              for (int i = 0; i < quickIds.length; i++) ...[
                                if (i > 0) const SizedBox(width: 6),
                                _QuickIdChip(
                                  id: quickIds[i],
                                  selected: _targetIdController.text
                                          .trim()
                                          .toLowerCase() ==
                                      quickIds[i].toLowerCase(),
                                  onTap: () => setState(
                                    () => _targetIdController.text = quickIds[i],
                                  ),
                                ),
                              ],
                            ],
                          ),
                        ),
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 8,
                          runSpacing: 6,
                          children: [
                            FilledButton.icon(
                              onPressed: () => widget.bridge
                                  .importDialoguePortraitConfig(cleanId),
                              style: FilledButton.styleFrom(
                                backgroundColor: StudioColors.orange,
                                foregroundColor: const Color(0xFF1F0C00),
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 12,
                                  vertical: 8,
                                ),
                              ),
                              icon: const Icon(Icons.settings_applications_rounded,
                                  size: 15),
                              label: const Text(
                                'Config .json/.xml',
                                style: TextStyle(
                                  fontSize: 11,
                                  fontWeight: FontWeight.w800,
                                ),
                              ),
                            ),
                            FilledButton.icon(
                              onPressed: () => widget.bridge
                                  .importDialoguePortraitPng(cleanId),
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
                              onPressed: () => widget.bridge
                                  .importDialoguePortraitXml(cleanId),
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
                          ],
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 10),

                  // Lista de retratos
                  Expanded(
                    child: Container(
                      decoration: BoxDecoration(
                        color: StudioColors.bgCardElevated,
                        borderRadius: BorderRadius.circular(10),
                        border: Border.all(color: StudioColors.borderSubtle),
                      ),
                      child: portraits.isEmpty
                          ? const Center(
                              child: Padding(
                                padding: EdgeInsets.all(20),
                                child: Column(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Text(
                                      'Sin retratos de diálogo importados',
                                      style: TextStyle(
                                        color: StudioColors.textPrimary,
                                        fontWeight: FontWeight.w800,
                                        fontSize: 13.5,
                                      ),
                                    ),
                                    SizedBox(height: 6),
                                    Text(
                                      "Elige un ID arriba (por ejemplo 'dad', 'bf', 'senpai') e importa su archivo de retrato .json/.xml, su spritesheet .png y su atlas .xml.",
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
                          : ListView.separated(
                              padding: const EdgeInsets.all(10),
                              itemCount: portraits.length,
                              separatorBuilder: (_, __) =>
                                  const SizedBox(height: 8),
                              itemBuilder: (context, idx) {
                                final p = portraits[idx];
                                final bool isSelected = _targetIdController.text
                                        .trim()
                                        .toLowerCase() ==
                                    p.id.toLowerCase();
                                final bool hasCfg = p.configName != null &&
                                    p.configName!.trim().isNotEmpty;
                                final bool hasXml = p.xmlName != null &&
                                    p.xmlName!.trim().isNotEmpty;

                                return InkWell(
                                  borderRadius: BorderRadius.circular(9),
                                  onTap: () => setState(
                                    () => _targetIdController.text = p.id,
                                  ),
                                  child: Container(
                                    padding: const EdgeInsets.all(10),
                                    decoration: BoxDecoration(
                                      color: StudioColors.bgCard,
                                      borderRadius: BorderRadius.circular(9),
                                      border: Border.all(
                                        color: isSelected
                                            ? StudioColors.emerald
                                            : StudioColors.borderSubtle,
                                      ),
                                    ),
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        Row(
                                          children: [
                                            Text(
                                              p.id,
                                              style: const TextStyle(
                                                color: StudioColors.emerald,
                                                fontWeight: FontWeight.w800,
                                                fontSize: 13,
                                              ),
                                            ),
                                            if (p.displayName
                                                    .trim()
                                                    .isNotEmpty &&
                                                p.displayName != p.id) ...[
                                              const SizedBox(width: 6),
                                              Flexible(
                                                child: Text(
                                                  '(${p.displayName})',
                                                  maxLines: 1,
                                                  overflow:
                                                      TextOverflow.ellipsis,
                                                  style: const TextStyle(
                                                    color:
                                                        StudioColors.textPrimary,
                                                    fontSize: 11.5,
                                                  ),
                                                ),
                                              ),
                                            ],
                                            const SizedBox(width: 8),
                                            Container(
                                              padding:
                                                  const EdgeInsets.symmetric(
                                                horizontal: 6,
                                                vertical: 2,
                                              ),
                                              decoration: BoxDecoration(
                                                color: StudioColors.orange
                                                    .withValues(alpha: 0.16),
                                                borderRadius:
                                                    BorderRadius.circular(5),
                                                border: Border.all(
                                                  color: StudioColors.orange
                                                      .withValues(alpha: 0.45),
                                                ),
                                              ),
                                              child: Text(
                                                p.sourceFormat.toUpperCase(),
                                                style: const TextStyle(
                                                  color: StudioColors.orange,
                                                  fontSize: 9,
                                                  fontWeight: FontWeight.w800,
                                                ),
                                              ),
                                            ),
                                            const Spacer(),
                                            Text(
                                              'Lado: ${p.side} · Escala: ${p.scale.toStringAsFixed(2)}${p.flipX ? ' · FlipX' : ''}${p.noAntialiasing ? ' · Pixel' : ''}',
                                              style: const TextStyle(
                                                color:
                                                    StudioColors.textSecondary,
                                                fontSize: 10,
                                              ),
                                            ),
                                            const SizedBox(width: 4),
                                            IconButton(
                                              onPressed: () => widget.bridge
                                                  .removeDialoguePortrait(p.id),
                                              icon: const Icon(
                                                Icons.delete_outline_rounded,
                                                color: StudioColors.rose,
                                                size: 16,
                                              ),
                                              visualDensity:
                                                  VisualDensity.compact,
                                              tooltip: 'Eliminar retrato',
                                            ),
                                          ],
                                        ),
                                        const SizedBox(height: 4),
                                        Wrap(
                                          spacing: 12,
                                          runSpacing: 4,
                                          children: [
                                            Text(
                                              'Config: ${hasCfg ? p.configName! : 'Falta'}',
                                              style: TextStyle(
                                                color: hasCfg
                                                    ? StudioColors.textPrimary
                                                    : StudioColors.textSecondary,
                                                fontSize: 10.5,
                                              ),
                                            ),
                                            Text(
                                              'PNG: ${p.hasImage ? 'Listo' : 'Falta (.png)'}',
                                              style: TextStyle(
                                                color: p.hasImage
                                                    ? StudioColors.emerald
                                                    : StudioColors.amber,
                                                fontSize: 10.5,
                                                fontWeight: FontWeight.w700,
                                              ),
                                            ),
                                            Text(
                                              'XML: ${hasXml ? p.xmlName! : 'Opcional (.xml)'}',
                                              style: TextStyle(
                                                color: hasXml
                                                    ? StudioColors.emerald
                                                    : StudioColors.textSecondary,
                                                fontSize: 10.5,
                                              ),
                                            ),
                                            Text(
                                              '${p.animationCount} anims · ${p.frameCount} frames',
                                              style: const TextStyle(
                                                color:
                                                    StudioColors.textSecondary,
                                                fontSize: 10.5,
                                              ),
                                            ),
                                          ],
                                        ),
                                      ],
                                    ),
                                  ),
                                );
                              },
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

class _QuickIdChip extends StatelessWidget {
  const _QuickIdChip({
    required this.id,
    required this.selected,
    required this.onTap,
  });

  final String id;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(7),
      onTap: onTap,
      child: Container(
        height: 26,
        padding: const EdgeInsets.symmetric(horizontal: 9),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: selected
              ? StudioColors.orange.withValues(alpha: 0.22)
              : StudioColors.bgCard,
          borderRadius: BorderRadius.circular(7),
          border: Border.all(
            color: selected ? StudioColors.orange : StudioColors.borderSubtle,
          ),
        ),
        child: Text(
          id,
          style: TextStyle(
            color: selected ? StudioColors.orange : StudioColors.textSecondary,
            fontSize: 10.5,
            fontWeight: selected ? FontWeight.w800 : FontWeight.w500,
          ),
        ),
      ),
    );
  }
}
