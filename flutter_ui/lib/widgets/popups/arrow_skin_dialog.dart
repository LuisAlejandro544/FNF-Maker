// Archivo: flutter_ui/lib/widgets/popups/arrow_skin_dialog.dart
// Propósito: Ventana emergente modal en Flutter 3.50 / Dart 3.14 para visualizar y
// reemplazar la skin vectorial SVG de las 4 flechas + Nota X, hojas NOTE_assets (.PNG + .XML)
// y paquetes completos de Note Splashes animados (Psych, Codename, V-Slice, Adobe Animate)
// con controles de FPS/Escala/Opacidad/Offsets y vista previa animada en vivo sobre receptor.

import 'dart:math' as math;
import 'dart:ui' as ui;
import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/popup_models.dart';
import 'popup_image_helpers.dart';

const List<String> _laneLabels = ['Izquierda', 'Abajo', 'Arriba', 'Derecha'];
const List<String> _laneShortLabels = ['Izq', 'Abj', 'Arr', 'Der'];

class ArrowSkinDialog extends StatefulWidget {
  const ArrowSkinDialog({
    super.key,
    required this.bridge,
    required this.dto,
  });

  final StudioBridge bridge;
  final ArrowSkinDialogDto dto;

  @override
  State<ArrowSkinDialog> createState() => _ArrowSkinDialogState();
}

class _ArrowSkinDialogState extends State<ArrowSkinDialog> {
  late bool _localEnabled;
  late double _localFps;
  late double _localScale;
  late double _localAlpha;
  late double _localOffsetX;
  late double _localOffsetY;
  late bool _localTintByLane;
  late bool _localAntialiasing;

  @override
  void initState() {
    super.initState();
    _syncFromSplash(widget.dto.noteSplash);
  }

  @override
  void didUpdateWidget(covariant ArrowSkinDialog oldWidget) {
    super.didUpdateWidget(oldWidget);
    final oldNs = oldWidget.dto.noteSplash;
    final newNs = widget.dto.noteSplash;
    if (oldNs.enabled != newNs.enabled ||
        oldNs.fps != newNs.fps ||
        oldNs.scale != newNs.scale ||
        oldNs.alpha != newNs.alpha ||
        oldNs.offsetX != newNs.offsetX ||
        oldNs.offsetY != newNs.offsetY ||
        oldNs.tintByLane != newNs.tintByLane ||
        oldNs.antialiasing != newNs.antialiasing) {
      _syncFromSplash(newNs);
    }
  }

  void _syncFromSplash(NoteSplashConfigDto ns) {
    _localEnabled = ns.enabled;
    _localFps = ns.fps.clamp(8.0, 60.0);
    _localScale = ns.scale.clamp(0.35, 2.5);
    _localAlpha = ns.alpha.clamp(0.1, 1.0);
    _localOffsetX = ns.offsetX.clamp(-150.0, 150.0);
    _localOffsetY = ns.offsetY.clamp(-150.0, 150.0);
    _localTintByLane = ns.tintByLane;
    _localAntialiasing = ns.antialiasing;
  }

  void _pushSplashSettings() {
    widget.bridge.updateNoteSplashSettings(
      enabled: _localEnabled,
      fps: _localFps,
      scale: _localScale,
      alpha: _localAlpha,
      offsetX: _localOffsetX,
      offsetY: _localOffsetY,
      tintByLane: _localTintByLane,
      antialiasing: _localAntialiasing,
    );
  }

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double dialogW = (screenSize.width * 0.92).clamp(320.0, 940.0);
    final double dialogH = (screenSize.height * 0.92).clamp(320.0, 640.0);
    final dto = widget.dto;
    final ns = dto.noteSplash;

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
                    Icons.palette_rounded,
                    color: PopupColors.accentMagenta,
                    size: 22,
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Text(
                          'Skin de Flechas y Note Splashes (SVG / Mods)',
                          style: TextStyle(
                            color: PopupColors.textPrimary,
                            fontWeight: FontWeight.bold,
                            fontSize: 15,
                          ),
                        ),
                        Text(
                          'Skin actual: ${dto.skinName}${dto.hasCustomPngArrowSkin ? ' (Atlas PNG+XML activo)' : ''}',
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            color: PopupColors.textMuted,
                            fontSize: 11.5,
                          ),
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    tooltip: 'Cerrar',
                    onPressed: widget.bridge.dismissArrowSkinDialog,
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
                      final bool wideRow = constraints.maxWidth >= 520;
                      return Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          // Sección NOTE_assets (.PNG + .XML)
                          Container(
                            padding: const EdgeInsets.all(10),
                            decoration: BoxDecoration(
                              color: PopupColors.bgCard,
                              borderRadius: BorderRadius.circular(10),
                              border: Border.all(
                                color: dto.hasCustomPngArrowSkin
                                    ? PopupColors.accentEmerald
                                    : PopupColors.accentOrange
                                        .withValues(alpha: 0.45),
                              ),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                Row(
                                  children: [
                                    const Expanded(
                                      child: Column(
                                        crossAxisAlignment:
                                            CrossAxisAlignment.start,
                                        children: [
                                          Text(
                                            'Importar Skin Estándar de Mod (.PNG + .XML / NOTE_assets)',
                                            style: TextStyle(
                                              color: PopupColors.textPrimary,
                                              fontWeight: FontWeight.bold,
                                              fontSize: 12.5,
                                            ),
                                          ),
                                          SizedBox(height: 2),
                                          Text(
                                            'En mods suelen estar en: images/NOTE_assets.png + .xml, mods/images/NOTE_assets.* o assets/shared/images/',
                                            style: TextStyle(
                                              color: PopupColors.textMuted,
                                              fontSize: 10,
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                    if (dto.stagedPngReady ||
                                        dto.stagedXmlReady) ...[
                                      const SizedBox(width: 8),
                                      SizedBox(
                                        height: 26,
                                        child: OutlinedButton(
                                          onPressed: widget
                                              .bridge.clearStagedArrowAtlas,
                                          style: OutlinedButton.styleFrom(
                                            side: const BorderSide(
                                              color: PopupColors.borderSubtle,
                                            ),
                                            padding: const EdgeInsets.symmetric(
                                              horizontal: 8,
                                            ),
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
                                        onPressed:
                                            widget.bridge.importArrowAtlasPng,
                                        style: FilledButton.styleFrom(
                                          backgroundColor: dto.stagedPngReady
                                              ? PopupColors.accentEmerald
                                              : PopupColors.accentOrange,
                                          foregroundColor:
                                              const Color(0xFF1F0C00),
                                          shape: RoundedRectangleBorder(
                                            borderRadius:
                                                BorderRadius.circular(8),
                                          ),
                                          padding: const EdgeInsets.symmetric(
                                            horizontal: 10,
                                            vertical: 8,
                                          ),
                                        ),
                                        icon: const Icon(
                                          Icons.image_rounded,
                                          size: 15,
                                        ),
                                        label: Text(
                                          dto.stagedPngReady
                                              ? '1. PNG Listo ✓'
                                              : '1. Hoja .PNG',
                                          maxLines: 1,
                                          overflow: TextOverflow.ellipsis,
                                          style: const TextStyle(
                                            fontSize: 11,
                                            fontWeight: FontWeight.bold,
                                          ),
                                        ),
                                      ),
                                    ),
                                    const SizedBox(width: 8),
                                    Expanded(
                                      child: FilledButton.icon(
                                        onPressed:
                                            widget.bridge.importArrowAtlasXml,
                                        style: FilledButton.styleFrom(
                                          backgroundColor: dto.stagedXmlReady
                                              ? PopupColors.accentEmerald
                                              : PopupColors.accentAmberGold,
                                          foregroundColor: dto.stagedXmlReady
                                              ? const Color(0xFF042117)
                                              : const Color(0xFF1F1202),
                                          shape: RoundedRectangleBorder(
                                            borderRadius:
                                                BorderRadius.circular(8),
                                          ),
                                          padding: const EdgeInsets.symmetric(
                                            horizontal: 10,
                                            vertical: 8,
                                          ),
                                        ),
                                        icon: const Icon(
                                          Icons.code_rounded,
                                          size: 15,
                                        ),
                                        label: Text(
                                          dto.stagedXmlReady
                                              ? '2. XML Listo ✓'
                                              : '2. Atlas .XML',
                                          maxLines: 1,
                                          overflow: TextOverflow.ellipsis,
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
                            ),
                          ),
                          const SizedBox(height: 12),

                          // Tarjetas de 4 flechas + Nota X
                          if (wideRow)
                            Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                for (int dir = 0; dir < 4; dir++) ...[
                                  Expanded(
                                    child: _ArrowLaneCard(
                                      label: _laneLabels[dir],
                                      laneColor: PopupColors.laneColors[dir],
                                      isCustom: dto.customPaths
                                          .containsKey(dir.toString()),
                                      previewBase64: dto.arrowPreviews[dir],
                                      onImportSvg: () =>
                                          widget.bridge.importArrowSvg(dir),
                                    ),
                                  ),
                                  const SizedBox(width: 8),
                                ],
                                Expanded(
                                  child: _HurtArrowXCard(
                                    base64Data: dto.hurtArrowXBase64,
                                  ),
                                ),
                              ],
                            )
                          else
                            Wrap(
                              spacing: 8,
                              runSpacing: 8,
                              children: [
                                for (int dir = 0; dir < 4; dir++)
                                  SizedBox(
                                    width: (constraints.maxWidth - 8) * 0.5,
                                    child: _ArrowLaneCard(
                                      label: _laneLabels[dir],
                                      laneColor: PopupColors.laneColors[dir],
                                      isCustom: dto.customPaths
                                          .containsKey(dir.toString()),
                                      previewBase64: dto.arrowPreviews[dir],
                                      onImportSvg: () =>
                                          widget.bridge.importArrowSvg(dir),
                                    ),
                                  ),
                                SizedBox(
                                  width: constraints.maxWidth,
                                  child: _HurtArrowXCard(
                                    base64Data: dto.hurtArrowXBase64,
                                  ),
                                ),
                              ],
                            ),
                          const SizedBox(height: 12),

                          // Note Splashes Animados
                          Container(
                            padding: const EdgeInsets.all(10),
                            decoration: BoxDecoration(
                              color: PopupColors.bgCard,
                              borderRadius: BorderRadius.circular(10),
                              border: Border.all(
                                color: ns.hasCustomAtlas
                                    ? PopupColors.accentYellow
                                    : PopupColors.accentMagenta
                                        .withValues(alpha: 0.45),
                              ),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                Wrap(
                                  alignment: WrapAlignment.spaceBetween,
                                  crossAxisAlignment: WrapCrossAlignment.center,
                                  spacing: 8,
                                  runSpacing: 6,
                                  children: [
                                    Row(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        const Icon(
                                          Icons.auto_awesome_rounded,
                                          color: PopupColors.accentYellow,
                                          size: 18,
                                        ),
                                        const SizedBox(width: 6),
                                        ConstrainedBox(
                                          constraints: BoxConstraints(
                                            maxWidth: math.min(
                                              math.max(
                                                120.0,
                                                constraints.maxWidth - 48.0,
                                              ),
                                              math.max(
                                                180.0,
                                                constraints.maxWidth - 220.0,
                                              ),
                                            ),
                                          ),
                                          child: Column(
                                            crossAxisAlignment:
                                                CrossAxisAlignment.start,
                                            children: [
                                              const Text(
                                                'Note Splashes Animados (Psych / Codename / V-Slice / Animate)',
                                                style: TextStyle(
                                                  color:
                                                      PopupColors.textPrimary,
                                                  fontWeight: FontWeight.bold,
                                                  fontSize: 12.5,
                                                ),
                                              ),
                                              Text(
                                                ns.hasCustomAtlas
                                                    ? '${ns.skinName} · ${ns.formatLabel} · ${ns.totalVariants} variantes (${ns.totalFrames} frames)'
                                                    : 'Activo: ${ns.skinName} · Destello SVG al acertar SICK!',
                                                maxLines: 1,
                                                overflow: TextOverflow.ellipsis,
                                                style: TextStyle(
                                                  color: ns.hasCustomAtlas
                                                      ? PopupColors
                                                          .accentEmerald
                                                      : PopupColors.textMuted,
                                                  fontSize: 10.5,
                                                ),
                                              ),
                                            ],
                                          ),
                                        ),
                                      ],
                                    ),
                                    Row(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        if (ns.hasCustomAtlas) ...[
                                          SizedBox(
                                            height: 28,
                                            child: OutlinedButton(
                                              onPressed:
                                                  widget.bridge.clearNoteSplash,
                                              style: OutlinedButton.styleFrom(
                                                side: const BorderSide(
                                                  color:
                                                      PopupColors.borderSubtle,
                                                ),
                                                padding:
                                                    const EdgeInsets.symmetric(
                                                  horizontal: 8,
                                                ),
                                              ),
                                              child: const Text(
                                                'Restaurar SVG',
                                                style: TextStyle(
                                                  fontSize: 10,
                                                  color:
                                                      PopupColors.textPrimary,
                                                ),
                                              ),
                                            ),
                                          ),
                                          const SizedBox(width: 6),
                                        ],
                                        Text(
                                          _localEnabled ? 'Activos' : 'Ocultos',
                                          style: TextStyle(
                                            color: _localEnabled
                                                ? PopupColors.accentEmerald
                                                : PopupColors.textMuted,
                                            fontSize: 10.5,
                                            fontWeight: FontWeight.w600,
                                          ),
                                        ),
                                        const SizedBox(width: 4),
                                        Switch(
                                          value: _localEnabled,
                                          activeThumbColor:
                                              PopupColors.accentYellow,
                                          onChanged: (v) {
                                            setState(() => _localEnabled = v);
                                            _pushSplashSettings();
                                          },
                                        ),
                                      ],
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 6),
                                const Text(
                                  'Psych: noteSplashes.png + .xml/.json · Codename: images/game/splashes/*.png+.xml + data/splashes/*.xml · V-Slice: notestyles/*.json + .png+.xml o Animate (spritemap1.json + Animation.json)',
                                  style: TextStyle(
                                    color: PopupColors.textMuted,
                                    fontSize: 10,
                                    height: 1.3,
                                  ),
                                ),
                                const SizedBox(height: 8),
                                if (wideRow)
                                  Row(
                                    children: [
                                      Expanded(
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashImageReady
                                              ? '1. Hoja Imagen ✓'
                                              : '1. Hoja .PNG/.WEBP',
                                          ready: dto.stagedSplashImageReady,
                                          icon: Icons.image_rounded,
                                          defaultBg: PopupColors.accentOrange,
                                          defaultFg: const Color(0xFF1F0C00),
                                          onPressed: widget
                                              .bridge.importNoteSplashImage,
                                        ),
                                      ),
                                      const SizedBox(width: 6),
                                      Expanded(
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashAtlasReady
                                              ? '2. Atlas/Anim ✓'
                                              : '2. Atlas .XML/.JSON',
                                          ready: dto.stagedSplashAtlasReady,
                                          icon: Icons.code_rounded,
                                          defaultBg:
                                              PopupColors.accentAmberGold,
                                          defaultFg: const Color(0xFF1F1202),
                                          onPressed: widget
                                              .bridge.importNoteSplashAtlas,
                                        ),
                                      ),
                                      const SizedBox(width: 6),
                                      Expanded(
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashSpritemapReady
                                              ? '3. Spritemap ✓'
                                              : '3. Spritemap (Animate)',
                                          ready: dto.stagedSplashSpritemapReady,
                                          icon: Icons.data_object_rounded,
                                          defaultBg: PopupColors.bgElevated,
                                          defaultFg: PopupColors.textPrimary,
                                          onPressed: widget
                                              .bridge.importNoteSplashSpritemap,
                                        ),
                                      ),
                                      const SizedBox(width: 6),
                                      Expanded(
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashConfigReady
                                              ? '4. Config mod ✓'
                                              : '4. Config .JSON/.XML',
                                          ready: dto.stagedSplashConfigReady,
                                          icon: Icons.tune_rounded,
                                          defaultBg: PopupColors.bgElevated,
                                          defaultFg: PopupColors.textPrimary,
                                          onPressed: widget
                                              .bridge.importNoteSplashConfig,
                                        ),
                                      ),
                                    ],
                                  )
                                else
                                  Wrap(
                                    spacing: 6,
                                    runSpacing: 6,
                                    children: [
                                      SizedBox(
                                        width: (constraints.maxWidth - 26) * 0.5,
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashImageReady
                                              ? '1. Hoja Imagen ✓'
                                              : '1. Hoja .PNG/.WEBP',
                                          ready: dto.stagedSplashImageReady,
                                          icon: Icons.image_rounded,
                                          defaultBg: PopupColors.accentOrange,
                                          defaultFg: const Color(0xFF1F0C00),
                                          onPressed: widget
                                              .bridge.importNoteSplashImage,
                                        ),
                                      ),
                                      SizedBox(
                                        width: (constraints.maxWidth - 26) * 0.5,
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashAtlasReady
                                              ? '2. Atlas/Anim ✓'
                                              : '2. Atlas .XML/.JSON',
                                          ready: dto.stagedSplashAtlasReady,
                                          icon: Icons.code_rounded,
                                          defaultBg:
                                              PopupColors.accentAmberGold,
                                          defaultFg: const Color(0xFF1F1202),
                                          onPressed: widget
                                              .bridge.importNoteSplashAtlas,
                                        ),
                                      ),
                                      SizedBox(
                                        width: (constraints.maxWidth - 26) * 0.5,
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashSpritemapReady
                                              ? '3. Spritemap ✓'
                                              : '3. Spritemap (Animate)',
                                          ready: dto.stagedSplashSpritemapReady,
                                          icon: Icons.data_object_rounded,
                                          defaultBg: PopupColors.bgElevated,
                                          defaultFg: PopupColors.textPrimary,
                                          onPressed: widget
                                              .bridge.importNoteSplashSpritemap,
                                        ),
                                      ),
                                      SizedBox(
                                        width: (constraints.maxWidth - 26) * 0.5,
                                        child: _SplashImportButton(
                                          label: dto.stagedSplashConfigReady
                                              ? '4. Config mod ✓'
                                              : '4. Config .JSON/.XML',
                                          ready: dto.stagedSplashConfigReady,
                                          icon: Icons.tune_rounded,
                                          defaultBg: PopupColors.bgElevated,
                                          defaultFg: PopupColors.textPrimary,
                                          onPressed: widget
                                              .bridge.importNoteSplashConfig,
                                        ),
                                      ),
                                    ],
                                  ),
                                if (dto.hasAnyStagedSplash) ...[
                                  const SizedBox(height: 8),
                                  Wrap(
                                    crossAxisAlignment:
                                        WrapCrossAlignment.center,
                                    spacing: 8,
                                    runSpacing: 6,
                                    children: [
                                      const Text(
                                        'Archivos en espera listos para compilar el atlas de splashes:',
                                        style: TextStyle(
                                          color: PopupColors.accentYellow,
                                          fontSize: 10.5,
                                        ),
                                      ),
                                      SizedBox(
                                        height: 30,
                                        child: OutlinedButton(
                                          onPressed: widget
                                              .bridge.clearStagedNoteSplash,
                                          style: OutlinedButton.styleFrom(
                                            side: const BorderSide(
                                              color: PopupColors.borderSubtle,
                                            ),
                                            padding: const EdgeInsets.symmetric(
                                              horizontal: 10,
                                            ),
                                          ),
                                          child: const Text(
                                            'Limpiar',
                                            style: TextStyle(
                                              fontSize: 10.5,
                                              color: PopupColors.textPrimary,
                                            ),
                                          ),
                                        ),
                                      ),
                                      SizedBox(
                                        height: 30,
                                        child: FilledButton.icon(
                                          onPressed: widget
                                              .bridge.applyNoteSplashImport,
                                          style: FilledButton.styleFrom(
                                            backgroundColor:
                                                PopupColors.accentEmerald,
                                            foregroundColor:
                                                const Color(0xFF042117),
                                            padding: const EdgeInsets.symmetric(
                                              horizontal: 12,
                                            ),
                                          ),
                                          icon: const Icon(
                                            Icons.check_rounded,
                                            size: 14,
                                          ),
                                          label: const Text(
                                            'Aplicar Splash',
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
                                const SizedBox(height: 8),
                                Divider(
                                  height: 1,
                                  color: PopupColors.borderSubtle
                                      .withValues(alpha: 0.6),
                                ),
                                const SizedBox(height: 6),
                                Row(
                                  children: [
                                    Expanded(
                                      child: Row(
                                        mainAxisAlignment:
                                            MainAxisAlignment.spaceBetween,
                                        children: [
                                          const Flexible(
                                            child: Text(
                                              'Tintar color por carril',
                                              style: TextStyle(
                                                color: PopupColors.textPrimary,
                                                fontSize: 11,
                                              ),
                                            ),
                                          ),
                                          Switch(
                                            value: _localTintByLane,
                                            activeThumbColor:
                                                PopupColors.accentOrange,
                                            onChanged: (v) {
                                              setState(
                                                () => _localTintByLane = v,
                                              );
                                              _pushSplashSettings();
                                            },
                                          ),
                                        ],
                                      ),
                                    ),
                                    const SizedBox(width: 12),
                                    Expanded(
                                      child: Row(
                                        mainAxisAlignment:
                                            MainAxisAlignment.spaceBetween,
                                        children: [
                                          const Flexible(
                                            child: Text(
                                              'Antialiasing suave',
                                              style: TextStyle(
                                                color: PopupColors.textPrimary,
                                                fontSize: 11,
                                              ),
                                            ),
                                          ),
                                          Switch(
                                            value: _localAntialiasing,
                                            activeThumbColor:
                                                PopupColors.accentOrange,
                                            onChanged: (v) {
                                              setState(
                                                () => _localAntialiasing = v,
                                              );
                                              _pushSplashSettings();
                                            },
                                          ),
                                        ],
                                      ),
                                    ),
                                  ],
                                ),
                                Row(
                                  children: [
                                    Expanded(
                                      child: _SplashSliderField(
                                        label:
                                            'Velocidad: ${_localFps.round()} FPS',
                                        value: _localFps,
                                        min: 8.0,
                                        max: 60.0,
                                        onChanged: (v) =>
                                            setState(() => _localFps = v),
                                        onChangeEnd: (_) =>
                                            _pushSplashSettings(),
                                      ),
                                    ),
                                    const SizedBox(width: 10),
                                    Expanded(
                                      child: _SplashSliderField(
                                        label:
                                            'Escala: ${_localScale.toStringAsFixed(2)}x',
                                        value: _localScale,
                                        min: 0.35,
                                        max: 2.5,
                                        onChanged: (v) =>
                                            setState(() => _localScale = v),
                                        onChangeEnd: (_) =>
                                            _pushSplashSettings(),
                                      ),
                                    ),
                                    const SizedBox(width: 10),
                                    Expanded(
                                      child: _SplashSliderField(
                                        label:
                                            'Opacidad: ${(_localAlpha * 100.0).round()}%',
                                        value: _localAlpha,
                                        min: 0.1,
                                        max: 1.0,
                                        onChanged: (v) =>
                                            setState(() => _localAlpha = v),
                                        onChangeEnd: (_) =>
                                            _pushSplashSettings(),
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 4),
                                Row(
                                  children: [
                                    Expanded(
                                      child: _SplashSliderField(
                                        label:
                                            'Offset X: ${_localOffsetX.round()} px',
                                        value: _localOffsetX,
                                        min: -150.0,
                                        max: 150.0,
                                        onChanged: (v) =>
                                            setState(() => _localOffsetX = v),
                                        onChangeEnd: (_) =>
                                            _pushSplashSettings(),
                                      ),
                                    ),
                                    const SizedBox(width: 10),
                                    Expanded(
                                      child: _SplashSliderField(
                                        label:
                                            'Offset Y: ${_localOffsetY.round()} px',
                                        value: _localOffsetY,
                                        min: -150.0,
                                        max: 150.0,
                                        onChanged: (v) =>
                                            setState(() => _localOffsetY = v),
                                        onChangeEnd: (_) =>
                                            _pushSplashSettings(),
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 8),
                                Divider(
                                  height: 1,
                                  color: PopupColors.borderSubtle
                                      .withValues(alpha: 0.6),
                                ),
                                const SizedBox(height: 8),
                                _NoteSplashLivePreviewSection(
                                  dto: dto,
                                  enabled: _localEnabled,
                                  fps: _localFps,
                                  scale: _localScale,
                                  alpha: _localAlpha,
                                  offsetX: _localOffsetX,
                                  offsetY: _localOffsetY,
                                  tintByLane: _localTintByLane,
                                  antialiasing: _localAntialiasing,
                                ),
                              ],
                            ),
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
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 8,
                children: [
                  OutlinedButton.icon(
                    onPressed: widget.bridge.restoreDefaultArrowSvg,
                    style: OutlinedButton.styleFrom(
                      side: const BorderSide(color: PopupColors.borderSubtle),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 14,
                        vertical: 10,
                      ),
                    ),
                    icon: const Icon(
                      Icons.restart_alt_rounded,
                      size: 16,
                      color: PopupColors.accentOrange,
                    ),
                    label: const Text(
                      'Restaurar SVG Original',
                      style: TextStyle(
                        fontSize: 12,
                        color: PopupColors.accentOrange,
                      ),
                    ),
                  ),
                  FilledButton(
                    onPressed: widget.bridge.dismissArrowSkinDialog,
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
                      style: TextStyle(
                        fontSize: 13,
                        fontWeight: FontWeight.bold,
                      ),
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

class _ArrowLaneCard extends StatelessWidget {
  const _ArrowLaneCard({
    required this.label,
    required this.laneColor,
    required this.isCustom,
    required this.previewBase64,
    required this.onImportSvg,
  });

  final String label;
  final Color laneColor;
  final bool isCustom;
  final String? previewBase64;
  final VoidCallback onImportSvg;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        color: PopupColors.bgCard,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: isCustom ? laneColor : PopupColors.borderSubtle,
        ),
      ),
      child: Column(
        children: [
          Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              color: laneColor,
              fontWeight: FontWeight.bold,
              fontSize: 12,
            ),
          ),
          const SizedBox(height: 6),
          Container(
            width: 56,
            height: 56,
            decoration: BoxDecoration(
              color: PopupColors.bgDark,
              borderRadius: BorderRadius.circular(8),
            ),
            alignment: Alignment.center,
            child: Base64ImageView(
              base64Data: previewBase64,
              width: 44,
              height: 44,
              placeholder: const Text(
                'SVG',
                style: TextStyle(color: PopupColors.textMuted, fontSize: 11),
              ),
            ),
          ),
          const SizedBox(height: 5),
          Text(
            isCustom ? 'Personalizado' : 'Original',
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              color:
                  isCustom ? PopupColors.accentEmerald : PopupColors.textMuted,
              fontSize: 10,
            ),
          ),
          const SizedBox(height: 6),
          SizedBox(
            width: double.infinity,
            height: 30,
            child: FilledButton.icon(
              onPressed: onImportSvg,
              style: FilledButton.styleFrom(
                backgroundColor: PopupColors.bgElevated,
                foregroundColor: PopupColors.textPrimary,
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(8),
                ),
                padding: const EdgeInsets.symmetric(horizontal: 6),
              ),
              icon: const Icon(Icons.upload_file_rounded, size: 13),
              label: const Text(
                'Subir .svg',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(fontSize: 10),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _HurtArrowXCard extends StatelessWidget {
  const _HurtArrowXCard({required this.base64Data});

  final String? base64Data;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        color: PopupColors.bgCard,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: PopupColors.accentCoral.withValues(alpha: 0.70),
        ),
      ),
      child: Column(
        children: [
          const Text(
            'Nota X',
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              color: PopupColors.accentCoral,
              fontWeight: FontWeight.bold,
              fontSize: 12,
            ),
          ),
          const SizedBox(height: 6),
          Container(
            width: 56,
            height: 56,
            decoration: BoxDecoration(
              color: PopupColors.bgDark,
              borderRadius: BorderRadius.circular(8),
            ),
            alignment: Alignment.center,
            child: Base64ImageView(
              base64Data: base64Data,
              width: 44,
              height: 44,
              placeholder: const Text(
                'X',
                style: TextStyle(
                  color: PopupColors.accentCoral,
                  fontWeight: FontWeight.w900,
                  fontSize: 24,
                ),
              ),
            ),
          ),
          const SizedBox(height: 5),
          const Text(
            'Daño / Muerte',
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              color: PopupColors.accentCoral,
              fontSize: 10,
            ),
          ),
          const SizedBox(height: 6),
          const SizedBox(
            height: 30,
            child: Center(
              child: Text(
                'SVG X integrado',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  color: PopupColors.textMuted,
                  fontSize: 9.5,
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _SplashImportButton extends StatelessWidget {
  const _SplashImportButton({
    required this.label,
    required this.ready,
    required this.icon,
    required this.defaultBg,
    required this.defaultFg,
    required this.onPressed,
  });

  final String label;
  final bool ready;
  final IconData icon;
  final Color defaultBg;
  final Color defaultFg;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 32,
      child: FilledButton.icon(
        onPressed: onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: ready ? PopupColors.accentEmerald : defaultBg,
          foregroundColor: ready ? const Color(0xFF042117) : defaultFg,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(8),
          ),
          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
          minimumSize: Size.zero,
        ),
        icon: Icon(icon, size: 13),
        label: Text(
          label,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(fontSize: 10, fontWeight: FontWeight.bold),
        ),
      ),
    );
  }
}

class _SplashSliderField extends StatelessWidget {
  const _SplashSliderField({
    required this.label,
    required this.value,
    required this.min,
    required this.max,
    required this.onChanged,
    required this.onChangeEnd,
  });

  final String label;
  final double value;
  final double min;
  final double max;
  final ValueChanged<double> onChanged;
  final ValueChanged<double> onChangeEnd;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          label,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            color: PopupColors.textPrimary,
            fontSize: 10.5,
            fontWeight: FontWeight.w600,
          ),
        ),
        SizedBox(
          height: 28,
          child: SliderTheme(
            data: SliderTheme.of(context).copyWith(
              thumbColor: PopupColors.accentOrange,
              activeTrackColor: PopupColors.accentOrange,
              inactiveTrackColor: PopupColors.borderSubtle,
              overlayShape: SliderComponentShape.noOverlay,
            ),
            child: Slider(
              value: value.clamp(min, max),
              min: min,
              max: max,
              onChanged: onChanged,
              onChangeEnd: onChangeEnd,
            ),
          ),
        ),
      ],
    );
  }
}

class _NoteSplashLivePreviewSection extends StatefulWidget {
  const _NoteSplashLivePreviewSection({
    required this.dto,
    required this.enabled,
    required this.fps,
    required this.scale,
    required this.alpha,
    required this.offsetX,
    required this.offsetY,
    required this.tintByLane,
    required this.antialiasing,
  });

  final ArrowSkinDialogDto dto;
  final bool enabled;
  final double fps;
  final double scale;
  final double alpha;
  final double offsetX;
  final double offsetY;
  final bool tintByLane;
  final bool antialiasing;

  @override
  State<_NoteSplashLivePreviewSection> createState() =>
      _NoteSplashLivePreviewSectionState();
}

class _NoteSplashLivePreviewSectionState
    extends State<_NoteSplashLivePreviewSection>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  int _previewLane = 0;
  int _replayNonce = 0;

  NoteSplashVariantDto? get _activeVariant {
    final ns = widget.dto.noteSplash;
    if (!ns.hasCustomAtlas) return null;
    final list = ns.laneVariants[_previewLane.clamp(0, 3)];
    if (list.isEmpty) return null;
    return list[_replayNonce % list.length];
  }

  double get _effectiveFps {
    final v = _activeVariant;
    if (v != null && v.fps > 1.0) return v.fps;
    return widget.fps;
  }

  double get _burstDurationSec {
    final v = _activeVariant;
    if (v != null && v.frames.isNotEmpty) {
      return math.max(
        0.12,
        v.frames.length / _effectiveFps.clamp(4.0, 120.0),
      );
    }
    return 0.34;
  }

  double get _cycleSec => _burstDurationSec + 0.28;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: Duration(milliseconds: (_cycleSec * 1000).round()),
    );
    _syncTicker();
  }

  @override
  void didUpdateWidget(covariant _NoteSplashLivePreviewSection oldWidget) {
    super.didUpdateWidget(oldWidget);
    _syncTicker();
  }

  void _syncTicker() {
    final Duration nextDur =
        Duration(milliseconds: math.max(150, (_cycleSec * 1000).round()));
    if (_controller.duration != nextDur) {
      _controller.duration = nextDur;
    }
    if (widget.enabled) {
      if (!_controller.isAnimating) {
        _controller.repeat();
      }
    } else {
      _controller.stop();
      _controller.value = 0.0;
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final ns = widget.dto.noteSplash;
    final NoteSplashVariantDto? activeVariant = _activeVariant;
    final String? receptorB64 =
        widget.dto.receptorPreviews[_previewLane.clamp(0, 3)];

    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        Container(
          width: 148,
          height: 104,
          decoration: BoxDecoration(
            color: PopupColors.bgDark,
            borderRadius: BorderRadius.circular(8),
          ),
          alignment: Alignment.center,
          child: DecodedUiImageBuilder(
            base64Data: receptorB64,
            builder: (context, receptorImg) {
              return DecodedUiImageBuilder(
                base64Data: ns.splashSheetBase64,
                builder: (context, customSheetImg) {
                  return DecodedUiImageBuilder(
                    base64Data: ns.defaultSplashBase64,
                    builder: (context, defaultSplashImg) {
                      return AnimatedBuilder(
                        animation: _controller,
                        builder: (context, _) {
                          final double elapsedSec = _controller.value * _cycleSec;
                          return Stack(
                            alignment: Alignment.center,
                            children: [
                              CustomPaint(
                                size: const Size(148, 104),
                                painter: _NoteSplashPreviewPainter(
                                  previewLane: _previewLane,
                                  enabled: widget.enabled,
                                  elapsedSec: elapsedSec,
                                  burstDurationSec: _burstDurationSec,
                                  effectiveFps: _effectiveFps,
                                  scale: widget.scale,
                                  alpha: widget.alpha,
                                  offsetX: widget.offsetX,
                                  offsetY: widget.offsetY,
                                  tintByLane: widget.tintByLane,
                                  antialiasing: widget.antialiasing,
                                  noteSplash: ns,
                                  activeVariant: activeVariant,
                                  receptorImage: receptorImg,
                                  customSheetImage: customSheetImg,
                                  defaultSplashImage: defaultSplashImg,
                                ),
                              ),
                              if (!widget.enabled)
                                const Text(
                                  'Ocultos',
                                  style: TextStyle(
                                    color: PopupColors.textMuted,
                                    fontSize: 10,
                                  ),
                                ),
                            ],
                          );
                        },
                      );
                    },
                  );
                },
              );
            },
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Expanded(
                    child: Text(
                      'Vista Previa Animada (Carril ${_laneLabels[_previewLane]})',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: PopupColors.textPrimary,
                        fontSize: 11,
                        fontWeight: FontWeight.bold,
                      ),
                    ),
                  ),
                  const SizedBox(width: 6),
                  SizedBox(
                    height: 26,
                    child: OutlinedButton.icon(
                      onPressed: () {
                        setState(() => _replayNonce += 1);
                        if (widget.enabled) {
                          _controller.forward(from: 0.0);
                          _controller.repeat();
                        }
                      },
                      style: OutlinedButton.styleFrom(
                        side: const BorderSide(color: PopupColors.borderSubtle),
                        padding: const EdgeInsets.symmetric(horizontal: 8),
                        minimumSize: Size.zero,
                      ),
                      icon: const Icon(
                        Icons.play_arrow_rounded,
                        size: 13,
                        color: PopupColors.accentOrange,
                      ),
                      label: const Text(
                        'Repetir',
                        style: TextStyle(
                          fontSize: 10,
                          color: PopupColors.textPrimary,
                        ),
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 6),
              Row(
                children: [
                  for (int lane = 0; lane < 4; lane++) ...[
                    Expanded(
                      child: SizedBox(
                        height: 28,
                        child: FilledButton(
                          onPressed: () {
                            setState(() {
                              _previewLane = lane;
                              _replayNonce += 1;
                            });
                            if (widget.enabled) {
                              _controller.forward(from: 0.0);
                              _controller.repeat();
                            }
                          },
                          style: FilledButton.styleFrom(
                            backgroundColor: _previewLane == lane
                                ? PopupColors.laneColors[lane]
                                : PopupColors.bgElevated,
                            foregroundColor: _previewLane == lane
                                ? const Color(0xFF061016)
                                : PopupColors.textPrimary,
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(8),
                            ),
                            padding: const EdgeInsets.symmetric(horizontal: 4),
                            minimumSize: Size.zero,
                          ),
                          child: Text(
                            _laneShortLabels[lane],
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              fontSize: 10.5,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                        ),
                      ),
                    ),
                    if (lane < 3) const SizedBox(width: 6),
                  ],
                ],
              ),
              const SizedBox(height: 6),
              Text(
                activeVariant != null
                    ? "Variante '${activeVariant.prefix}' · ${activeVariant.frames.length} frames a ${_effectiveFps.round()} FPS"
                    : 'Destello SVG estándar · ajusta Escala, Opacidad u Offsets arriba para probar',
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  color: PopupColors.textMuted,
                  fontSize: 10,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _NoteSplashPreviewPainter extends CustomPainter {
  const _NoteSplashPreviewPainter({
    required this.previewLane,
    required this.enabled,
    required this.elapsedSec,
    required this.burstDurationSec,
    required this.effectiveFps,
    required this.scale,
    required this.alpha,
    required this.offsetX,
    required this.offsetY,
    required this.tintByLane,
    required this.antialiasing,
    required this.noteSplash,
    required this.activeVariant,
    required this.receptorImage,
    required this.customSheetImage,
    required this.defaultSplashImage,
  });

  final int previewLane;
  final bool enabled;
  final double elapsedSec;
  final double burstDurationSec;
  final double effectiveFps;
  final double scale;
  final double alpha;
  final double offsetX;
  final double offsetY;
  final bool tintByLane;
  final bool antialiasing;
  final NoteSplashConfigDto noteSplash;
  final NoteSplashVariantDto? activeVariant;
  final ui.Image? receptorImage;
  final ui.Image? customSheetImage;
  final ui.Image? defaultSplashImage;

  @override
  void paint(Canvas canvas, Size size) {
    final double cx = size.width * 0.5;
    final double cy = size.height * 0.5;
    const double receptorSize = 44.0;
    const double halfRec = receptorSize * 0.5;
    final Color laneColor =
        PopupColors.laneColors[previewLane.clamp(0, 3)];

    final ui.Image? recImg = receptorImage;
    if (recImg != null) {
      canvas.drawImageRect(
        recImg,
        Rect.fromLTWH(0, 0, recImg.width.toDouble(), recImg.height.toDouble()),
        Rect.fromLTWH(
          cx - halfRec,
          cy - halfRec,
          receptorSize,
          receptorSize,
        ),
        Paint()..color = const Color.fromRGBO(255, 255, 255, 0.78),
      );
    } else {
      canvas.drawCircle(
        Offset(cx, cy),
        halfRec * 0.78,
        Paint()
          ..color = laneColor.withValues(alpha: 0.50)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0,
      );
    }

    if (!enabled || elapsedSec >= burstDurationSec) {
      return;
    }

    const double u = receptorSize / 100.0;
    final FilterQuality quality =
        antialiasing ? FilterQuality.high : FilterQuality.none;
    final ui.Image? sheetImg = customSheetImage;
    final NoteSplashVariantDto? variant = activeVariant;

    if (noteSplash.hasCustomAtlas &&
        sheetImg != null &&
        variant != null &&
        variant.frames.isNotEmpty) {
      final int frameIdx = (elapsedSec * effectiveFps.clamp(4.0, 120.0))
          .floor()
          .clamp(0, variant.frames.length - 1);
      final SparrowFrameDto frame = variant.frames[frameIdx];
      if (!frame.found || frame.width <= 0 || frame.height <= 0) return;

      final double splashX = cx + (offsetX + variant.offsetX) * u;
      final double splashY = cy + (offsetY + variant.offsetY) * u;
      final double safeOrigW =
          math.max(1, noteSplash.splashSheetOrigWidth).toDouble();
      final double safeOrigH =
          math.max(1, noteSplash.splashSheetOrigHeight).toDouble();
      final double scaleRatioX = sheetImg.width.toDouble() / safeOrigW;
      final double scaleRatioY = sheetImg.height.toDouble() / safeOrigH;
      final double srcX = (frame.x * scaleRatioX).clamp(0.0, sheetImg.width - 1.0);
      final double srcY =
          (frame.y * scaleRatioY).clamp(0.0, sheetImg.height - 1.0);
      final double srcW = (frame.width * scaleRatioX)
          .clamp(1.0, sheetImg.width.toDouble() - srcX);
      final double srcH = (frame.height * scaleRatioY)
          .clamp(1.0, sheetImg.height.toDouble() - srcY);

      final SplashVariantLayout layout = computeSplashVariantLayout(variant);
      final double visW =
          (frame.rotated ? frame.height : frame.width).toDouble();
      final double visH =
          (frame.rotated ? frame.width : frame.height).toDouble();
      final double boxSize = receptorSize * 2.35 * scale.clamp(0.2, 4.0);
      final double fit = boxSize / layout.refSpan;

      final double frameCenterX =
          splashX + (-frame.frameX.toDouble() - layout.anchorX + visW * 0.5) * fit;
      final double frameCenterY =
          splashY + (-frame.frameY.toDouble() - layout.anchorY + visH * 0.5) * fit;
      final double dstW = math.max(2.0, frame.width * fit);
      final double dstH = math.max(2.0, frame.height * fit);

      final Paint paint = Paint()
        ..filterQuality = quality
        ..color = Color.fromRGBO(255, 255, 255, alpha.clamp(0.0, 1.0))
        ..colorFilter = tintByLane
            ? ColorFilter.mode(laneColor, BlendMode.modulate)
            : null;

      canvas.save();
      if (frame.rotated) {
        canvas.translate(frameCenterX, frameCenterY);
        canvas.rotate(-math.pi / 2.0);
        canvas.translate(-frameCenterX, -frameCenterY);
      }
      canvas.drawImageRect(
        sheetImg,
        Rect.fromLTWH(srcX, srcY, srcW, srcH),
        Rect.fromLTWH(
          frameCenterX - dstW * 0.5,
          frameCenterY - dstH * 0.5,
          dstW,
          dstH,
        ),
        paint,
      );
      canvas.restore();
      return;
    }

    final double progress = (elapsedSec / 0.34).clamp(0.0, 1.0);
    final double splashAlpha =
        ((1.0 - progress * progress) * alpha).clamp(0.0, 1.0);
    final double splashSize =
        receptorSize * (1.35 + progress * 0.95) * scale.clamp(0.2, 4.0);
    final double splashX = cx + offsetX * u;
    final double splashY = cy + offsetY * u;

    final ui.Image? defImg = defaultSplashImage;
    if (defImg != null) {
      final double halfSplash = splashSize * 0.5;
      final Paint paint = Paint()
        ..filterQuality = quality
        ..color = Color.fromRGBO(255, 255, 255, (splashAlpha * 0.94).clamp(0.0, 1.0))
        ..colorFilter = tintByLane
            ? ColorFilter.mode(laneColor, BlendMode.modulate)
            : null;

      canvas.save();
      canvas.translate(splashX, splashY);
      canvas.rotate((progress * 35.0) * math.pi / 180.0);
      canvas.translate(-splashX, -splashY);
      canvas.drawImageRect(
        defImg,
        Rect.fromLTWH(0, 0, defImg.width.toDouble(), defImg.height.toDouble()),
        Rect.fromLTWH(
          splashX - halfSplash,
          splashY - halfSplash,
          math.max(4.0, splashSize),
          math.max(4.0, splashSize),
        ),
        paint,
      );
      canvas.restore();
    } else {
      canvas.drawCircle(
        Offset(splashX, splashY),
        splashSize * 0.45,
        Paint()
          ..color = laneColor.withValues(alpha: splashAlpha * 0.75)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 4.0 * (1.0 - progress),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _NoteSplashPreviewPainter oldDelegate) {
    return oldDelegate.elapsedSec != elapsedSec ||
        oldDelegate.previewLane != previewLane ||
        oldDelegate.enabled != enabled ||
        oldDelegate.scale != scale ||
        oldDelegate.alpha != alpha ||
        oldDelegate.offsetX != offsetX ||
        oldDelegate.offsetY != offsetY ||
        oldDelegate.tintByLane != tintByLane ||
        oldDelegate.antialiasing != antialiasing ||
        oldDelegate.receptorImage != receptorImage ||
        oldDelegate.customSheetImage != customSheetImage ||
        oldDelegate.defaultSplashImage != defaultSplashImage ||
        oldDelegate.activeVariant != activeVariant;
  }
}
