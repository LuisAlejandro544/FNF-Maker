// Archivo: flutter_ui/lib/widgets/popups/character_icons_dialog.dart
// Propósito: Ventana emergente modal en Flutter 3.50 / Dart 3.14 para asignar íconos
// Normal / Perdiendo (<20%) / Ganando (>80%) por personaje, subir o restaurar marcos de
// barra de vida (PNG/WebP/SVG con insets proporcionales), ajustar colores globales o por
// personaje, y recortar hojas iconGrid (.PNG + .XML opcional).

import 'dart:math' as math;
import 'dart:ui' as ui;
import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/popup_models.dart';
import 'popup_image_helpers.dart';

const List<String> _opponentColorPresets = [
  '#E11D48',
  '#AF66CE',
  '#F97316',
  '#3B82F6',
  '#FACC15',
];

const List<String> _playerColorPresets = [
  '#22C55E',
  '#31B0D1',
  '#10B981',
  '#EC4899',
  '#F59E0B',
];

class CharacterIconsDialog extends StatefulWidget {
  const CharacterIconsDialog({
    super.key,
    required this.bridge,
    required this.dto,
  });

  final StudioBridge bridge;
  final CharacterIconsDialogDto dto;

  @override
  State<CharacterIconsDialog> createState() => _CharacterIconsDialogState();
}

class _CharacterIconsDialogState extends State<CharacterIconsDialog> {
  late final TextEditingController _oppHexController;
  late final TextEditingController _plrHexController;
  final Map<String, TextEditingController> _entityControllers = {};

  String _lastOppHexSynced = '';
  String _lastPlrHexSynced = '';
  final Map<String, String> _lastEntityHexSynced = {};

  @override
  void initState() {
    super.initState();
    _oppHexController = TextEditingController();
    _plrHexController = TextEditingController();
    _syncControllersFromDto(widget.dto);
  }

  @override
  void didUpdateWidget(covariant CharacterIconsDialog oldWidget) {
    super.didUpdateWidget(oldWidget);
    _syncControllersFromDto(widget.dto);
  }

  void _syncControllersFromDto(CharacterIconsDialogDto dto) {
    final hb = dto.healthBar;
    final String targetOpp = hb.opponentOverrideHex ?? hb.opponentColorHex;
    if (targetOpp != _lastOppHexSynced) {
      _lastOppHexSynced = targetOpp;
      if (_oppHexController.text != targetOpp) {
        _oppHexController.text = targetOpp;
      }
    }

    final String targetPlr = hb.playerOverrideHex ?? hb.playerColorHex;
    if (targetPlr != _lastPlrHexSynced) {
      _lastPlrHexSynced = targetPlr;
      if (_plrHexController.text != targetPlr) {
        _plrHexController.text = targetPlr;
      }
    }

    final activeIds = dto.entities.map((e) => e.id).toSet();
    final staleIds = _entityControllers.keys
        .where((id) => !activeIds.contains(id))
        .toList(growable: false);
    for (final staleId in staleIds) {
      _entityControllers.remove(staleId)?.dispose();
      _lastEntityHexSynced.remove(staleId);
    }

    for (final ent in dto.entities) {
      final String defaultHex = ent.role == 'player' ? '#22C55E' : '#E11D48';
      final String targetHex = ent.healthbarColorHex ?? defaultHex;
      final ctrl = _entityControllers.putIfAbsent(
        ent.id,
        () => TextEditingController(text: targetHex),
      );
      if (_lastEntityHexSynced[ent.id] != targetHex) {
        _lastEntityHexSynced[ent.id] = targetHex;
        if (ctrl.text != targetHex) {
          ctrl.text = targetHex;
        }
      }
    }
  }

  @override
  void dispose() {
    _oppHexController.dispose();
    _plrHexController.dispose();
    for (final ctrl in _entityControllers.values) {
      ctrl.dispose();
    }
    _entityControllers.clear();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double dialogW = (screenSize.width * 0.92).clamp(320.0, 940.0);
    final double dialogH = (screenSize.height * 0.92).clamp(320.0, 640.0);
    final hb = widget.dto.healthBar;
    final Color oppPreviewColor =
        parseHexColorSafe(hb.opponentColorHex, const Color(0xFFE11D48));
    final Color plrPreviewColor =
        parseHexColorSafe(hb.playerColorHex, const Color(0xFF22C55E));

    final String? frameName = hb.customFrameName ??
        widget.dto.healthBarSvgPath?.split('/').last;
    final String hbTitle = (hb.hasCustomFrame ||
            widget.dto.healthBarSvgPath != null)
        ? 'Barra personalizada (${hb.isRaster ? 'Imagen Raster' : 'Vector SVG'}): ${frameName ?? 'Personalizada'}'
        : 'Marco de Barra de Vida (Original Vector)';

    return Dialog(
      backgroundColor: PopupColors.bgPanel,
      insetPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(14),
        side: const BorderSide(color: PopupColors.borderSubtle),
      ),
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: dialogW,
          maxHeight: dialogH,
        ),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  const Icon(
                    Icons.face_rounded,
                    color: PopupColors.accentOrange,
                    size: 22,
                  ),
                  const SizedBox(width: 8),
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Íconos de Personajes y Barra de Vida (.PNG / .XML / .SVG)',
                          style: TextStyle(
                            color: PopupColors.textPrimary,
                            fontWeight: FontWeight.bold,
                            fontSize: 15,
                          ),
                        ),
                        Text(
                          'Soporta hojas iconGrid .PNG + .XML opcional, ícono bonus Ganando (>80%) y marcos healthBar',
                          style: TextStyle(
                            color: PopupColors.textMuted,
                            fontSize: 11,
                          ),
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    tooltip: 'Cerrar',
                    onPressed: widget.bridge.dismissCharacterIconsDialog,
                    icon: const Icon(
                      Icons.close_rounded,
                      color: PopupColors.textMuted,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Divider(
                height: 1,
                color: PopupColors.borderSubtle.withValues(alpha: 0.6),
              ),
              const SizedBox(height: 8),
              Expanded(
                child: SingleChildScrollView(
                  child: LayoutBuilder(
                    builder: (context, constraints) {
                      final bool wideLayout = constraints.maxWidth >= 560;
                      return Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          // Sección Barra de Vida + Colores Override
                          Container(
                            padding: const EdgeInsets.all(10),
                            decoration: BoxDecoration(
                              color: PopupColors.bgCard,
                              borderRadius: BorderRadius.circular(10),
                              border:
                                  Border.all(color: PopupColors.borderSubtle),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                Wrap(
                                  alignment: WrapAlignment.spaceBetween,
                                  crossAxisAlignment: WrapCrossAlignment.center,
                                  spacing: 8,
                                  runSpacing: 8,
                                  children: [
                                    Row(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        const Icon(
                                          Icons.favorite_rounded,
                                          color: PopupColors.accentCoral,
                                          size: 16,
                                        ),
                                        const SizedBox(width: 6),
                                        ConstrainedBox(
                                          constraints: BoxConstraints(
                                            maxWidth: math.max(
                                              160,
                                              constraints.maxWidth - 260,
                                            ),
                                          ),
                                          child: Text(
                                            hbTitle,
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                            style: const TextStyle(
                                              color: PopupColors.textPrimary,
                                              fontWeight: FontWeight.w600,
                                              fontSize: 12,
                                            ),
                                          ),
                                        ),
                                      ],
                                    ),
                                    Row(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        SizedBox(
                                          height: 30,
                                          child: OutlinedButton.icon(
                                            onPressed: widget
                                                .bridge.restoreDefaultHealthBar,
                                            style: OutlinedButton.styleFrom(
                                              side: const BorderSide(
                                                color: PopupColors.borderSubtle,
                                              ),
                                              padding:
                                                  const EdgeInsets.symmetric(
                                                horizontal: 8,
                                                vertical: 4,
                                              ),
                                            ),
                                            icon: const Icon(
                                              Icons.restart_alt_rounded,
                                              size: 14,
                                              color: PopupColors.accentOrange,
                                            ),
                                            label: const Text(
                                              'Original',
                                              style: TextStyle(
                                                fontSize: 11,
                                                color: PopupColors.accentOrange,
                                              ),
                                            ),
                                          ),
                                        ),
                                        const SizedBox(width: 8),
                                        SizedBox(
                                          height: 30,
                                          child: FilledButton.icon(
                                            onPressed: widget
                                                .bridge.importHealthBarFile,
                                            style: FilledButton.styleFrom(
                                              backgroundColor:
                                                  PopupColors.accentOrange,
                                              foregroundColor:
                                                  const Color(0xFF1F0C00),
                                              padding:
                                                  const EdgeInsets.symmetric(
                                                horizontal: 10,
                                                vertical: 4,
                                              ),
                                            ),
                                            icon: const Icon(
                                              Icons.upload_file_rounded,
                                              size: 14,
                                            ),
                                            label: const Text(
                                              'Subir .png / .svg',
                                              style: TextStyle(
                                                fontSize: 11,
                                                fontWeight: FontWeight.bold,
                                              ),
                                            ),
                                          ),
                                        ),
                                      ],
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 8),
                                Container(
                                  height: 46,
                                  decoration: BoxDecoration(
                                    color: PopupColors.bgDark,
                                    borderRadius: BorderRadius.circular(8),
                                  ),
                                  alignment: Alignment.center,
                                  child: FractionallySizedBox(
                                    widthFactor: 0.86,
                                    child: SizedBox(
                                      height: 38,
                                      child: DecodedUiImageBuilder(
                                        base64Data: hb.bitmapBase64,
                                        builder: (context, hbImage) {
                                          return CustomPaint(
                                            painter: _HealthBarPreviewPainter(
                                              fillInsets: hb.fillInsets,
                                              opponentColor: oppPreviewColor,
                                              playerColor: plrPreviewColor,
                                              frameImage: hbImage,
                                            ),
                                          );
                                        },
                                      ),
                                    ),
                                  ),
                                ),
                                const SizedBox(height: 8),
                                Divider(
                                  height: 1,
                                  color: PopupColors.borderSubtle
                                      .withValues(alpha: 0.6),
                                ),
                                const SizedBox(height: 8),
                                const Row(
                                  children: [
                                    Icon(
                                      Icons.color_lens_rounded,
                                      color: PopupColors.accentOrange,
                                      size: 15,
                                    ),
                                    SizedBox(width: 6),
                                    Expanded(
                                      child: Text(
                                        'Colores de Barra de Vida (Project Override · prioridad sobre personaje)',
                                        style: TextStyle(
                                          color: PopupColors.textPrimary,
                                          fontWeight: FontWeight.bold,
                                          fontSize: 11.5,
                                        ),
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 8),
                                if (wideLayout)
                                  Row(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Expanded(
                                        child: _HealthColorOverrideColumn(
                                          title: 'Enemigo (Izquierda)',
                                          controller: _oppHexController,
                                          activeHex: hb.opponentColorHex,
                                          isOverrideActive: hb
                                                  .opponentOverrideHex !=
                                              null &&
                                              hb.opponentOverrideHex!
                                                  .trim()
                                                  .isNotEmpty,
                                          presets: _opponentColorPresets,
                                          onApplyHex: (hex) {
                                            _oppHexController.text = hex;
                                            widget.bridge
                                                .setHealthBarColorOverrides(
                                              opponentHex: hex,
                                              playerHex:
                                                  hb.playerOverrideHex ?? '',
                                            );
                                          },
                                          onClearAuto: () {
                                            widget.bridge
                                                .setHealthBarColorOverrides(
                                              opponentHex: '',
                                              playerHex:
                                                  hb.playerOverrideHex ?? '',
                                            );
                                          },
                                        ),
                                      ),
                                      const SizedBox(width: 10),
                                      Expanded(
                                        child: _HealthColorOverrideColumn(
                                          title: 'Jugador (Derecha)',
                                          controller: _plrHexController,
                                          activeHex: hb.playerColorHex,
                                          isOverrideActive: hb
                                                  .playerOverrideHex !=
                                              null &&
                                              hb.playerOverrideHex!
                                                  .trim()
                                                  .isNotEmpty,
                                          presets: _playerColorPresets,
                                          onApplyHex: (hex) {
                                            _plrHexController.text = hex;
                                            widget.bridge
                                                .setHealthBarColorOverrides(
                                              opponentHex:
                                                  hb.opponentOverrideHex ?? '',
                                              playerHex: hex,
                                            );
                                          },
                                          onClearAuto: () {
                                            widget.bridge
                                                .setHealthBarColorOverrides(
                                              opponentHex:
                                                  hb.opponentOverrideHex ?? '',
                                              playerHex: '',
                                            );
                                          },
                                        ),
                                      ),
                                    ],
                                  )
                                else ...[
                                  _HealthColorOverrideColumn(
                                    title: 'Enemigo (Izquierda)',
                                    controller: _oppHexController,
                                    activeHex: hb.opponentColorHex,
                                    isOverrideActive:
                                        hb.opponentOverrideHex != null &&
                                            hb.opponentOverrideHex!
                                                .trim()
                                                .isNotEmpty,
                                    presets: _opponentColorPresets,
                                    onApplyHex: (hex) {
                                      _oppHexController.text = hex;
                                      widget.bridge.setHealthBarColorOverrides(
                                        opponentHex: hex,
                                        playerHex: hb.playerOverrideHex ?? '',
                                      );
                                    },
                                    onClearAuto: () {
                                      widget.bridge.setHealthBarColorOverrides(
                                        opponentHex: '',
                                        playerHex: hb.playerOverrideHex ?? '',
                                      );
                                    },
                                  ),
                                  const SizedBox(height: 10),
                                  _HealthColorOverrideColumn(
                                    title: 'Jugador (Derecha)',
                                    controller: _plrHexController,
                                    activeHex: hb.playerColorHex,
                                    isOverrideActive:
                                        hb.playerOverrideHex != null &&
                                            hb.playerOverrideHex!
                                                .trim()
                                                .isNotEmpty,
                                    presets: _playerColorPresets,
                                    onApplyHex: (hex) {
                                      _plrHexController.text = hex;
                                      widget.bridge.setHealthBarColorOverrides(
                                        opponentHex:
                                            hb.opponentOverrideHex ?? '',
                                        playerHex: hex,
                                      );
                                    },
                                    onClearAuto: () {
                                      widget.bridge.setHealthBarColorOverrides(
                                        opponentHex:
                                            hb.opponentOverrideHex ?? '',
                                        playerHex: '',
                                      );
                                    },
                                  ),
                                ],
                              ],
                            ),
                          ),
                          const SizedBox(height: 12),

                          // Tarjetas por personaje
                          if (widget.dto.entities.isNotEmpty) ...[
                            if (wideLayout)
                              Row(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  for (int i = 0;
                                      i < widget.dto.entities.length;
                                      i++) ...[
                                    Expanded(
                                      child: _CharacterIconEntityCard(
                                        entity: widget.dto.entities[i],
                                        colorController: _entityControllers[
                                            widget.dto.entities[i].id]!,
                                        onUploadSlot: (slot) => widget.bridge
                                            .importCharacterIconSlot(
                                          entityId: widget.dto.entities[i].id,
                                          slot: slot,
                                        ),
                                        onClearIcons: () => widget.bridge
                                            .clearCharacterIcons(
                                          widget.dto.entities[i].id,
                                        ),
                                        onSaveEntityColor: (hex) => widget
                                            .bridge
                                            .setEntityHealthBarColor(
                                          entityId: widget.dto.entities[i].id,
                                          colorHex: hex,
                                        ),
                                      ),
                                    ),
                                    if (i + 1 < widget.dto.entities.length)
                                      const SizedBox(width: 10),
                                  ],
                                ],
                              )
                            else
                              Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  for (int i = 0;
                                      i < widget.dto.entities.length;
                                      i++) ...[
                                    _CharacterIconEntityCard(
                                      entity: widget.dto.entities[i],
                                      colorController: _entityControllers[
                                          widget.dto.entities[i].id]!,
                                      onUploadSlot: (slot) => widget.bridge
                                          .importCharacterIconSlot(
                                        entityId: widget.dto.entities[i].id,
                                        slot: slot,
                                      ),
                                      onClearIcons: () =>
                                          widget.bridge.clearCharacterIcons(
                                        widget.dto.entities[i].id,
                                      ),
                                      onSaveEntityColor: (hex) => widget.bridge
                                          .setEntityHealthBarColor(
                                        entityId: widget.dto.entities[i].id,
                                        colorHex: hex,
                                      ),
                                    ),
                                    if (i + 1 < widget.dto.entities.length)
                                      const SizedBox(height: 10),
                                  ],
                                ],
                              ),
                            const SizedBox(height: 12),
                          ],

                          // Recortador de Hoja de Íconos
                          _IconSheetSlicerSection(
                            bridge: widget.bridge,
                            dto: widget.dto,
                            wideLayout: wideLayout,
                          ),
                        ],
                      );
                    },
                  ),
                ),
              ),
              const SizedBox(height: 8),
              Divider(
                height: 1,
                color: PopupColors.borderSubtle.withValues(alpha: 0.6),
              ),
              const SizedBox(height: 8),
              Align(
                alignment: Alignment.centerRight,
                child: FilledButton(
                  onPressed: widget.bridge.dismissCharacterIconsDialog,
                  style: FilledButton.styleFrom(
                    backgroundColor: PopupColors.accentOrange,
                    foregroundColor: const Color(0xFF1F0C00),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 20,
                      vertical: 10,
                    ),
                  ),
                  child: const Text(
                    'Listo',
                    style: TextStyle(fontSize: 12, fontWeight: FontWeight.bold),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _HealthColorOverrideColumn extends StatefulWidget {
  const _HealthColorOverrideColumn({
    required this.title,
    required this.controller,
    required this.activeHex,
    required this.isOverrideActive,
    required this.presets,
    required this.onApplyHex,
    required this.onClearAuto,
  });

  final String title;
  final TextEditingController controller;
  final String activeHex;
  final bool isOverrideActive;
  final List<String> presets;
  final ValueChanged<String> onApplyHex;
  final VoidCallback onClearAuto;

  @override
  State<_HealthColorOverrideColumn> createState() =>
      _HealthColorOverrideColumnState();
}

class _HealthColorOverrideColumnState
    extends State<_HealthColorOverrideColumn> {
  @override
  Widget build(BuildContext context) {
    final Color swatch = parseHexColorSafe(
      widget.controller.text,
      parseHexColorSafe(widget.activeHex, Colors.grey),
    );

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Flexible(
              child: Text(
                widget.title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  color: PopupColors.textPrimary,
                  fontSize: 11,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
            const SizedBox(width: 6),
            Text(
              widget.isOverrideActive
                  ? 'Manual: ${widget.activeHex}'
                  : 'Auto (${widget.activeHex})',
              style: TextStyle(
                color: widget.isOverrideActive
                    ? PopupColors.accentYellow
                    : PopupColors.textMuted,
                fontSize: 9.5,
              ),
            ),
          ],
        ),
        const SizedBox(height: 6),
        Row(
          children: [
            Container(
              width: 22,
              height: 22,
              decoration: BoxDecoration(
                color: swatch,
                shape: BoxShape.circle,
                border: Border.all(color: Colors.white.withValues(alpha: 0.55)),
              ),
            ),
            const SizedBox(width: 6),
            Expanded(
              child: TextField(
                controller: widget.controller,
                onChanged: (_) => setState(() {}),
                style: const TextStyle(
                  color: PopupColors.textPrimary,
                  fontSize: 12,
                ),
                decoration: const InputDecoration(
                  hintText: '#RRGGBB',
                  isDense: true,
                  contentPadding:
                      EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                  border: OutlineInputBorder(),
                ),
              ),
            ),
            const SizedBox(width: 4),
            SizedBox(
              width: 30,
              height: 30,
              child: IconButton(
                padding: EdgeInsets.zero,
                tooltip: 'Aplicar color',
                onPressed: () => widget.onApplyHex(widget.controller.text),
                icon: const Icon(
                  Icons.check_rounded,
                  color: PopupColors.accentEmerald,
                  size: 18,
                ),
              ),
            ),
            if (widget.isOverrideActive) ...[
              const SizedBox(width: 4),
              SizedBox(
                height: 28,
                child: OutlinedButton(
                  onPressed: widget.onClearAuto,
                  style: OutlinedButton.styleFrom(
                    side: const BorderSide(color: PopupColors.borderSubtle),
                    padding: const EdgeInsets.symmetric(horizontal: 8),
                    minimumSize: Size.zero,
                  ),
                  child: const Text(
                    'Auto',
                    style: TextStyle(
                      fontSize: 9.5,
                      color: PopupColors.textPrimary,
                    ),
                  ),
                ),
              ),
            ],
          ],
        ),
        const SizedBox(height: 6),
        Wrap(
          spacing: 6,
          runSpacing: 6,
          children: [
            for (final preset in widget.presets)
              GestureDetector(
                onTap: () => widget.onApplyHex(preset),
                child: Container(
                  width: 20,
                  height: 20,
                  decoration: BoxDecoration(
                    color: parseHexColorSafe(preset, Colors.grey),
                    shape: BoxShape.circle,
                    border: Border.all(
                      width: widget.activeHex.toUpperCase() ==
                              preset.toUpperCase()
                          ? 2
                          : 1,
                      color: widget.activeHex.toUpperCase() ==
                              preset.toUpperCase()
                          ? Colors.white
                          : Colors.white.withValues(alpha: 0.35),
                    ),
                  ),
                ),
              ),
          ],
        ),
      ],
    );
  }
}

class _CharacterIconEntityCard extends StatefulWidget {
  const _CharacterIconEntityCard({
    required this.entity,
    required this.colorController,
    required this.onUploadSlot,
    required this.onClearIcons,
    required this.onSaveEntityColor,
  });

  final CharacterIconEntityDto entity;
  final TextEditingController colorController;
  final ValueChanged<int> onUploadSlot;
  final VoidCallback onClearIcons;
  final ValueChanged<String> onSaveEntityColor;

  @override
  State<_CharacterIconEntityCard> createState() =>
      _CharacterIconEntityCardState();
}

class _CharacterIconEntityCardState extends State<_CharacterIconEntityCard> {
  @override
  Widget build(BuildContext context) {
    final ent = widget.entity;
    final bool isPlayer = ent.role == 'player';
    final Color accent =
        isPlayer ? PopupColors.accentEmerald : PopupColors.accentCoral;
    final Color swatch = parseHexColorSafe(
      widget.colorController.text.trim().isNotEmpty
          ? widget.colorController.text
          : ent.healthbarColorHex,
      accent,
    );

    return Container(
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: PopupColors.bgCard,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: accent.withValues(alpha: 0.50)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  '${ent.displayName} (${isPlayer ? 'Jugador' : 'Enemigo'})',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: accent,
                    fontWeight: FontWeight.bold,
                    fontSize: 12,
                  ),
                ),
              ),
              if (ent.hasAnyCustom)
                SizedBox(
                  width: 24,
                  height: 24,
                  child: IconButton(
                    padding: EdgeInsets.zero,
                    tooltip: 'Restaurar íconos originales',
                    onPressed: widget.onClearIcons,
                    icon: const Icon(
                      Icons.delete_outline_rounded,
                      color: PopupColors.textMuted,
                      size: 16,
                    ),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: _IconSlotPreviewTile(
                  title: 'Normal',
                  base64Data: ent.normalBase64,
                  isCustom: ent.hasCustomNormal,
                  onUpload: () => widget.onUploadSlot(0),
                ),
              ),
              const SizedBox(width: 6),
              Expanded(
                child: _IconSlotPreviewTile(
                  title: 'Perdiendo (<20%)',
                  base64Data: ent.losingBase64,
                  isCustom: ent.hasCustomLosing,
                  onUpload: () => widget.onUploadSlot(1),
                ),
              ),
              const SizedBox(width: 6),
              Expanded(
                child: _IconSlotPreviewTile(
                  title: 'Ganando (>80%)',
                  base64Data: ent.winningBase64,
                  isCustom: ent.hasCustomWinning,
                  emptyText: 'Opc.',
                  onUpload: () => widget.onUploadSlot(2),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Divider(
            height: 1,
            color: PopupColors.borderSubtle.withValues(alpha: 0.5),
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Container(
                width: 20,
                height: 20,
                decoration: BoxDecoration(
                  color: swatch,
                  shape: BoxShape.circle,
                  border: Border.all(color: Colors.white.withValues(alpha: 0.5)),
                ),
              ),
              const SizedBox(width: 6),
              Expanded(
                child: TextField(
                  controller: widget.colorController,
                  onChanged: (_) => setState(() {}),
                  style: const TextStyle(
                    color: PopupColors.textPrimary,
                    fontSize: 12,
                  ),
                  decoration: const InputDecoration(
                    labelText: 'Color personaje (Hex)',
                    labelStyle: TextStyle(fontSize: 10),
                    isDense: true,
                    contentPadding:
                        EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                    border: OutlineInputBorder(),
                  ),
                ),
              ),
              const SizedBox(width: 4),
              SizedBox(
                width: 30,
                height: 30,
                child: IconButton(
                  padding: EdgeInsets.zero,
                  tooltip: 'Guardar color del personaje',
                  onPressed: () =>
                      widget.onSaveEntityColor(widget.colorController.text),
                  icon: const Icon(
                    Icons.check_rounded,
                    color: PopupColors.accentEmerald,
                    size: 18,
                  ),
                ),
              ),
              if (ent.healthbarColorHex != null &&
                  ent.healthbarColorHex!.trim().isNotEmpty)
                SizedBox(
                  width: 28,
                  height: 28,
                  child: IconButton(
                    padding: EdgeInsets.zero,
                    tooltip: 'Auto',
                    onPressed: () => widget.onSaveEntityColor(''),
                    icon: const Icon(
                      Icons.restart_alt_rounded,
                      color: PopupColors.textMuted,
                      size: 16,
                    ),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

class _IconSlotPreviewTile extends StatelessWidget {
  const _IconSlotPreviewTile({
    required this.title,
    required this.base64Data,
    required this.isCustom,
    this.emptyText = 'SVG',
    required this.onUpload,
  });

  final String title;
  final String? base64Data;
  final bool isCustom;
  final String emptyText;
  final VoidCallback onUpload;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Text(
          title,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(color: PopupColors.textMuted, fontSize: 9.5),
        ),
        const SizedBox(height: 5),
        Container(
          width: 50,
          height: 50,
          decoration: BoxDecoration(
            color: PopupColors.bgDark,
            borderRadius: BorderRadius.circular(8),
          ),
          alignment: Alignment.center,
          child: Base64ImageView(
            base64Data: base64Data,
            width: 42,
            height: 42,
            placeholder: Text(
              emptyText,
              style: const TextStyle(color: PopupColors.textMuted, fontSize: 10),
            ),
          ),
        ),
        const SizedBox(height: 5),
        SizedBox(
          width: double.infinity,
          height: 27,
          child: FilledButton(
            onPressed: onUpload,
            style: FilledButton.styleFrom(
              backgroundColor: isCustom
                  ? PopupColors.accentAmberGold
                  : PopupColors.bgElevated,
              foregroundColor:
                  isCustom ? const Color(0xFF1F1202) : PopupColors.textPrimary,
              padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 2),
              minimumSize: Size.zero,
              tapTargetSize: MaterialTapTargetSize.shrinkWrap,
            ),
            child: Text(
              isCustom ? 'Cambiar' : 'Subir',
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 9.5),
            ),
          ),
        ),
      ],
    );
  }
}

class _IconSheetSlicerSection extends StatefulWidget {
  const _IconSheetSlicerSection({
    required this.bridge,
    required this.dto,
    required this.wideLayout,
  });

  final StudioBridge bridge;
  final CharacterIconsDialogDto dto;
  final bool wideLayout;

  @override
  State<_IconSheetSlicerSection> createState() =>
      _IconSheetSlicerSectionState();
}

class _IconSheetSlicerSectionState extends State<_IconSheetSlicerSection> {
  int _manualCols = 0;
  int _manualRows = 0;
  int _selectedSliceIdx = 0;
  String _targetEntityId = '';
  IconSheetSliceResultDto? _lastSliceRef;

  @override
  void initState() {
    super.initState();
    _targetEntityId = widget.dto.entities.isNotEmpty
        ? widget.dto.entities.first.id
        : '';
    _lastSliceRef = widget.dto.iconSheetSliceResult;
  }

  @override
  void didUpdateWidget(covariant _IconSheetSlicerSection oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!identical(widget.dto.iconSheetSliceResult, _lastSliceRef)) {
      _lastSliceRef = widget.dto.iconSheetSliceResult;
      _selectedSliceIdx = 0;
    }
    final validIds = widget.dto.entities.map((e) => e.id).toSet();
    if (!validIds.contains(_targetEntityId)) {
      _targetEntityId = widget.dto.entities.isNotEmpty
          ? widget.dto.entities.first.id
          : '';
    }
  }

  @override
  Widget build(BuildContext context) {
    final sliceResult = widget.dto.iconSheetSliceResult;
    final List<IconSheetItemDto> items = sliceResult?.items ?? const [];
    final IconSheetItemDto? selectedItem =
        (_selectedSliceIdx >= 0 && _selectedSliceIdx < items.length)
            ? items[_selectedSliceIdx]
            : null;
    final bool hasAnyStaged = widget.dto.hasStagedIconSheetImage ||
        (widget.dto.stagedIconSheetXmlName != null &&
            widget.dto.stagedIconSheetXmlName!.trim().isNotEmpty);

    return Container(
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: PopupColors.bgCard,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: items.isNotEmpty
              ? PopupColors.accentYellow.withValues(alpha: 0.65)
              : PopupColors.accentAmberGold.withValues(alpha: 0.45),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const Icon(
                Icons.auto_awesome_mosaic_rounded,
                color: PopupColors.accentYellow,
                size: 17,
              ),
              const SizedBox(width: 6),
              const Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Recortar Hoja de Íconos (.PNG + .XML opcional)',
                      style: TextStyle(
                        color: PopupColors.textPrimary,
                        fontWeight: FontWeight.bold,
                        fontSize: 12,
                      ),
                    ),
                    Text(
                      'Útil para iconGrid.png con varios personajes o atlas Sparrow: elige qué ícono va en Normal, Perdiendo o Ganando',
                      style: TextStyle(
                        color: PopupColors.textMuted,
                        fontSize: 10,
                      ),
                    ),
                  ],
                ),
              ),
              if (hasAnyStaged) ...[
                const SizedBox(width: 8),
                SizedBox(
                  height: 26,
                  child: OutlinedButton(
                    onPressed: widget.bridge.clearIconSheetState,
                    style: OutlinedButton.styleFrom(
                      side: const BorderSide(color: PopupColors.borderSubtle),
                      padding: const EdgeInsets.symmetric(horizontal: 8),
                      minimumSize: Size.zero,
                    ),
                    child: const Text(
                      'Limpiar',
                      style: TextStyle(
                        fontSize: 10,
                        color: PopupColors.textPrimary,
                      ),
                    ),
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: FilledButton.icon(
                  onPressed: widget.bridge.importIconSheetPng,
                  style: FilledButton.styleFrom(
                    backgroundColor: widget.dto.hasStagedIconSheetImage
                        ? PopupColors.accentEmerald
                        : PopupColors.accentOrange,
                    foregroundColor: const Color(0xFF1F0C00),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(8),
                    ),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 8,
                    ),
                  ),
                  icon: const Icon(Icons.image_rounded, size: 14),
                  label: Text(
                    widget.dto.stagedIconSheetImageName != null
                        ? 'PNG: ${widget.dto.stagedIconSheetImageName}'
                        : '1. Hoja .PNG',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      fontSize: 10.5,
                      fontWeight: FontWeight.bold,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: FilledButton.icon(
                  onPressed: widget.bridge.importIconSheetXml,
                  style: FilledButton.styleFrom(
                    backgroundColor: widget.dto.stagedIconSheetXmlName != null
                        ? PopupColors.accentEmerald
                        : PopupColors.accentAmberGold,
                    foregroundColor: widget.dto.stagedIconSheetXmlName != null
                        ? const Color(0xFF042117)
                        : const Color(0xFF1F1202),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(8),
                    ),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 8,
                    ),
                  ),
                  icon: const Icon(Icons.code_rounded, size: 14),
                  label: Text(
                    widget.dto.stagedIconSheetXmlName != null
                        ? 'XML: ${widget.dto.stagedIconSheetXmlName}'
                        : '2. Atlas .XML (Opcional)',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      fontSize: 10.5,
                      fontWeight: FontWeight.bold,
                    ),
                  ),
                ),
              ),
            ],
          ),
          if (widget.dto.hasStagedIconSheetImage) ...[
            const SizedBox(height: 8),
            Wrap(
              alignment: WrapAlignment.spaceBetween,
              crossAxisAlignment: WrapCrossAlignment.center,
              spacing: 10,
              runSpacing: 8,
              children: [
                Wrap(
                  spacing: 12,
                  runSpacing: 6,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    _GridCountStepper(
                      label: 'Cols',
                      value: _manualCols,
                      onChanged: (v) => setState(() => _manualCols = v),
                    ),
                    _GridCountStepper(
                      label: 'Filas',
                      value: _manualRows,
                      onChanged: (v) => setState(() => _manualRows = v),
                    ),
                  ],
                ),
                SizedBox(
                  height: 30,
                  child: FilledButton.icon(
                    onPressed: widget.dto.isSlicingIconSheet
                        ? null
                        : () => widget.bridge.sliceIconSheet(
                              cols: _manualCols,
                              rows: _manualRows,
                            ),
                    style: FilledButton.styleFrom(
                      backgroundColor: PopupColors.accentYellow,
                      foregroundColor: const Color(0xFF1F1202),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(8),
                      ),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 4,
                      ),
                    ),
                    icon: const Icon(Icons.content_cut_rounded, size: 14),
                    label: Text(
                      widget.dto.isSlicingIconSheet
                          ? 'Cortando...'
                          : 'Cortar Hoja',
                      style: const TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.bold,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ],
          if (sliceResult != null && sliceResult.ok && items.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(
              '${items.length} íconos detectados (${sliceResult.detectedCols}×${sliceResult.detectedRows} · ${sliceResult.usedXml ? 'Sparrow XML' : 'Rejilla Auto'}) · Toca uno para asignarlo:',
              style: const TextStyle(
                color: PopupColors.accentEmerald,
                fontSize: 10.5,
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 6),
            for (int rStart = 0; rStart < items.length; rStart += 5) ...[
              Row(
                children: [
                  for (int c = 0; c < 5; c++) ...[
                    if (rStart + c < items.length)
                      Expanded(
                        child: _SlicedIconThumbTile(
                          item: items[rStart + c],
                          selected: (rStart + c) == _selectedSliceIdx,
                          onTap: () =>
                              setState(() => _selectedSliceIdx = rStart + c),
                        ),
                      )
                    else
                      const Expanded(child: SizedBox.shrink()),
                    if (c < 4) const SizedBox(width: 6),
                  ],
                ],
              ),
              if (rStart + 5 < items.length) const SizedBox(height: 6),
            ],
            if (selectedItem != null && widget.dto.entities.isNotEmpty) ...[
              const SizedBox(height: 8),
              Divider(
                height: 1,
                color: PopupColors.borderSubtle.withValues(alpha: 0.5),
              ),
              const SizedBox(height: 8),
              Wrap(
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 6,
                runSpacing: 6,
                children: [
                  const Text(
                    'Destino:',
                    style: TextStyle(
                      color: PopupColors.textMuted,
                      fontSize: 10.5,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  for (final ent in widget.dto.entities)
                    SizedBox(
                      height: 26,
                      child: OutlinedButton(
                        onPressed: () =>
                            setState(() => _targetEntityId = ent.id),
                        style: OutlinedButton.styleFrom(
                          padding: const EdgeInsets.symmetric(horizontal: 8),
                          minimumSize: Size.zero,
                          side: BorderSide(
                            width: ent.id == _targetEntityId ? 1.5 : 1,
                            color: ent.id == _targetEntityId
                                ? (ent.role == 'player'
                                    ? PopupColors.accentEmerald
                                    : PopupColors.accentCoral)
                                : PopupColors.borderSubtle,
                          ),
                        ),
                        child: Text(
                          ent.displayName,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            color: ent.id == _targetEntityId
                                ? (ent.role == 'player'
                                    ? PopupColors.accentEmerald
                                    : PopupColors.accentCoral)
                                : PopupColors.textMuted,
                            fontSize: 10,
                            fontWeight: ent.id == _targetEntityId
                                ? FontWeight.bold
                                : FontWeight.normal,
                          ),
                        ),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(
                    child: SizedBox(
                      height: 30,
                      child: FilledButton(
                        onPressed: () => widget.bridge.assignSlicedIcon(
                          entityId: _targetEntityId,
                          slot: 0,
                          filePath: selectedItem.filePath,
                        ),
                        style: FilledButton.styleFrom(
                          backgroundColor: PopupColors.accentOrange,
                          foregroundColor: const Color(0xFF1F0C00),
                          padding: const EdgeInsets.symmetric(horizontal: 6),
                        ),
                        child: const Text(
                          'Poner en Normal',
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 10,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: SizedBox(
                      height: 30,
                      child: FilledButton(
                        onPressed: () => widget.bridge.assignSlicedIcon(
                          entityId: _targetEntityId,
                          slot: 1,
                          filePath: selectedItem.filePath,
                        ),
                        style: FilledButton.styleFrom(
                          backgroundColor: PopupColors.accentCoral,
                          foregroundColor: Colors.white,
                          padding: const EdgeInsets.symmetric(horizontal: 6),
                        ),
                        child: const Text(
                          'Perdiendo (<20%)',
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 10,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: SizedBox(
                      height: 30,
                      child: FilledButton(
                        onPressed: () => widget.bridge.assignSlicedIcon(
                          entityId: _targetEntityId,
                          slot: 2,
                          filePath: selectedItem.filePath,
                        ),
                        style: FilledButton.styleFrom(
                          backgroundColor: PopupColors.accentEmerald,
                          foregroundColor: const Color(0xFF042117),
                          padding: const EdgeInsets.symmetric(horizontal: 6),
                        ),
                        child: const Text(
                          'Ganando (>80%)',
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 10,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ] else if (sliceResult != null && !sliceResult.ok) ...[
            const SizedBox(height: 8),
            Text(
              sliceResult.message.trim().isNotEmpty
                  ? sliceResult.message
                  : 'No se encontraron íconos visibles en la hoja.',
              style: const TextStyle(
                color: PopupColors.accentCoral,
                fontSize: 10.5,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _SlicedIconThumbTile extends StatelessWidget {
  const _SlicedIconThumbTile({
    required this.item,
    required this.selected,
    required this.onTap,
  });

  final IconSheetItemDto item;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.all(5),
        decoration: BoxDecoration(
          color: selected
              ? PopupColors.accentYellow.withValues(alpha: 0.16)
              : PopupColors.bgDark,
          borderRadius: BorderRadius.circular(8),
          border: Border.all(
            width: selected ? 1.5 : 1,
            color:
                selected ? PopupColors.accentYellow : PopupColors.borderSubtle,
          ),
        ),
        child: Column(
          children: [
            SizedBox(
              width: 44,
              height: 44,
              child: Center(
                child: Base64ImageView(
                  base64Data: item.thumbBase64,
                  width: 40,
                  height: 40,
                  placeholder: Text(
                    '#${item.index + 1}',
                    style: const TextStyle(
                      color: PopupColors.textMuted,
                      fontSize: 10,
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 3),
            Text(
              item.label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                color: selected
                    ? PopupColors.accentYellow
                    : PopupColors.textMuted,
                fontSize: 9,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _GridCountStepper extends StatelessWidget {
  const _GridCountStepper({
    required this.label,
    required this.value,
    required this.onChanged,
  });

  final String label;
  final int value;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(
          '$label:',
          style: const TextStyle(color: PopupColors.textMuted, fontSize: 10.5),
        ),
        const SizedBox(width: 4),
        SizedBox(
          width: 24,
          height: 24,
          child: OutlinedButton(
            onPressed: () => onChanged(math.max(0, value - 1)),
            style: OutlinedButton.styleFrom(
              padding: EdgeInsets.zero,
              side: const BorderSide(color: PopupColors.borderSubtle),
            ),
            child: const Text(
              '-',
              style: TextStyle(fontSize: 12, fontWeight: FontWeight.bold),
            ),
          ),
        ),
        const SizedBox(width: 4),
        SizedBox(
          width: 30,
          child: Text(
            value == 0 ? 'Auto' : value.toString(),
            textAlign: TextAlign.center,
            style: const TextStyle(
              color: PopupColors.textPrimary,
              fontSize: 10.5,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        const SizedBox(width: 4),
        SizedBox(
          width: 24,
          height: 24,
          child: OutlinedButton(
            onPressed: () => onChanged(math.min(16, value + 1)),
            style: OutlinedButton.styleFrom(
              padding: EdgeInsets.zero,
              side: const BorderSide(color: PopupColors.borderSubtle),
            ),
            child: const Text(
              '+',
              style: TextStyle(fontSize: 12, fontWeight: FontWeight.bold),
            ),
          ),
        ),
      ],
    );
  }
}

class _HealthBarPreviewPainter extends CustomPainter {
  const _HealthBarPreviewPainter({
    required this.fillInsets,
    required this.opponentColor,
    required this.playerColor,
    required this.frameImage,
  });

  final List<double> fillInsets;
  final Color opponentColor;
  final Color playerColor;
  final ui.Image? frameImage;

  @override
  void paint(Canvas canvas, Size size) {
    final double insetL =
        (fillInsets.isNotEmpty ? fillInsets[0] : 0.014).clamp(0.0, 0.45);
    final double insetT =
        (fillInsets.length > 1 ? fillInsets[1] : 0.22).clamp(0.0, 0.45);
    final double insetR =
        (fillInsets.length > 2 ? fillInsets[2] : 0.014).clamp(0.0, 0.45);
    final double insetB =
        (fillInsets.length > 3 ? fillInsets[3] : 0.22).clamp(0.0, 0.45);

    final ui.Image? img = frameImage;
    if (img != null) {
      final double aspect =
          (img.width.toDouble() / math.max(1, img.height).toDouble())
              .clamp(2.0, 40.0);
      final double maxW = size.width;
      final double maxH = size.height;
      double frameW = maxW;
      double frameH = frameW / aspect;
      if (frameH > maxH) {
        frameH = maxH;
        frameW = frameH * aspect;
      }
      final double frameLeft = (size.width - frameW) * 0.5;
      final double frameTop = (size.height - frameH) * 0.5;
      final double barLeft = frameLeft + frameW * insetL;
      final double barTop = frameTop + frameH * insetT;
      final double barW = math.max(8.0, frameW * (1.0 - insetL - insetR));
      final double barH = math.max(4.0, frameH * (1.0 - insetT - insetB));

      canvas.drawRect(
        Rect.fromLTWH(barLeft, barTop, barW * 0.5, barH),
        Paint()..color = opponentColor,
      );
      canvas.drawRect(
        Rect.fromLTWH(barLeft + barW * 0.5, barTop, barW * 0.5, barH),
        Paint()..color = playerColor,
      );
      canvas.drawImageRect(
        img,
        Rect.fromLTWH(0, 0, img.width.toDouble(), img.height.toDouble()),
        Rect.fromLTWH(
          frameLeft,
          frameTop,
          math.max(4.0, frameW),
          math.max(4.0, frameH),
        ),
        Paint()..filterQuality = FilterQuality.high,
      );
      return;
    }

    final double barW = size.width * 0.9;
    final double barH = math.min(size.height * 0.48, 16.0);
    final double barLeft = (size.width - barW) * 0.5;
    final double barTop = (size.height - barH) * 0.5;
    canvas.drawRect(
      Rect.fromLTWH(barLeft, barTop, barW * 0.5, barH),
      Paint()..color = opponentColor,
    );
    canvas.drawRect(
      Rect.fromLTWH(barLeft + barW * 0.5, barTop, barW * 0.5, barH),
      Paint()..color = playerColor,
    );
    canvas.drawRect(
      Rect.fromLTWH(barLeft, barTop, barW, barH),
      Paint()
        ..color = Colors.black
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.5,
    );
  }

  @override
  bool shouldRepaint(covariant _HealthBarPreviewPainter oldDelegate) {
    return oldDelegate.opponentColor != opponentColor ||
        oldDelegate.playerColor != playerColor ||
        oldDelegate.frameImage != frameImage ||
        oldDelegate.fillInsets != fillInsets;
  }
}
