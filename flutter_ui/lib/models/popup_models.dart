// Archivo: flutter_ui/lib/models/popup_models.dart
// Propósito: Modelos Dart inmutables y utilidades de color/decodificación Base64/Sparrow
// para los 4 diálogos modales migrados a Flutter: Bienvenida/Changelog, Cuenta Regresiva
// (2 · 1 · ¡YA!), Íconos de Personajes + Barra de Vida + Recortador de Hojas, y Skin de Flechas
// + Note Splashes animados.

import 'dart:convert';
import 'dart:math' as math;
import 'dart:typed_data';
import 'package:material_ui/material_ui.dart';

abstract final class PopupColors {
  static const Color bgDark = Color(0xFF101012);
  static const Color bgPanel = Color(0xFF18181B);
  static const Color bgCard = Color(0xFF212126);
  static const Color bgElevated = Color(0xFF2B2B32);
  static const Color borderSubtle = Color(0xFF3A3A44);

  static const Color textPrimary = Color(0xFFF4F4F5);
  static const Color textMuted = Color(0xFFA1A1AA);

  static const Color accentOrange = Color(0xFFF97316);
  static const Color accentEmerald = Color(0xFF10B981);
  static const Color accentAmberGold = Color(0xFFF59E0B);
  static const Color accentYellow = Color(0xFFEAB308);
  static const Color accentCoral = Color(0xFFEF4444);
  static const Color accentMagenta = Color(0xFFEC4899);

  static const List<Color> laneColors = [
    Color(0xFFD946EF),
    Color(0xFF06B6D4),
    Color(0xFF22C55E),
    Color(0xFFF43F5E),
  ];
}

Uint8List? decodeBase64Bytes(String? raw) {
  if (raw == null) return null;
  final trimmed = raw.trim();
  if (trimmed.isEmpty) return null;
  try {
    return base64Decode(trimmed);
  } catch (_) {
    return null;
  }
}

Color parseHexColorSafe(String? raw, Color fallback) {
  if (raw == null) return fallback;
  final clean = raw.trim().replaceFirst('#', '');
  if (clean.length != 6 && clean.length != 8) {
    return fallback;
  }
  final parsed = int.tryParse(clean, radix: 16);
  if (parsed == null) return fallback;
  if (clean.length == 6) {
    return Color(0xFF000000 | parsed);
  }
  return Color(parsed & 0xFFFFFFFF);
}

class SparrowFrameDto {
  const SparrowFrameDto({
    required this.found,
    required this.rawName,
    required this.x,
    required this.y,
    required this.width,
    required this.height,
    required this.frameX,
    required this.frameY,
    required this.frameWidth,
    required this.frameHeight,
    required this.rotated,
    required this.pageIndex,
  });

  final bool found;
  final String rawName;
  final int x;
  final int y;
  final int width;
  final int height;
  final int frameX;
  final int frameY;
  final int frameWidth;
  final int frameHeight;
  final bool rotated;
  final int pageIndex;

  factory SparrowFrameDto.fromJson(Map<String, dynamic> json) {
    return SparrowFrameDto(
      found: (json['found'] as bool?) ?? false,
      rawName: (json['rawName'] as String?) ?? '',
      x: (json['x'] as num?)?.toInt() ?? 0,
      y: (json['y'] as num?)?.toInt() ?? 0,
      width: (json['width'] as num?)?.toInt() ?? 0,
      height: (json['height'] as num?)?.toInt() ?? 0,
      frameX: (json['frameX'] as num?)?.toInt() ?? 0,
      frameY: (json['frameY'] as num?)?.toInt() ?? 0,
      frameWidth: (json['frameWidth'] as num?)?.toInt() ?? 0,
      frameHeight: (json['frameHeight'] as num?)?.toInt() ?? 0,
      rotated: (json['rotated'] as bool?) ?? false,
      pageIndex: (json['pageIndex'] as num?)?.toInt() ?? 0,
    );
  }
}

class ChangelogSectionDto {
  const ChangelogSectionDto({
    required this.title,
    required this.items,
  });

  final String title;
  final List<String> items;

  factory ChangelogSectionDto.fromJson(Map<String, dynamic> json) {
    final rawItems = json['items'] as List<dynamic>? ?? const [];
    return ChangelogSectionDto(
      title: (json['title'] as String?) ?? 'Novedades',
      items: rawItems.whereType<String>().toList(growable: false),
    );
  }
}

class ChangelogDialogDto {
  const ChangelogDialogDto({
    required this.changelogMarkdown,
    required this.sections,
    required this.isDebugBuild,
    required this.isCheckingUpdate,
  });

  final String changelogMarkdown;
  final List<ChangelogSectionDto> sections;
  final bool isDebugBuild;
  final bool isCheckingUpdate;

  factory ChangelogDialogDto.empty() {
    return const ChangelogDialogDto(
      changelogMarkdown: '',
      sections: [],
      isDebugBuild: false,
      isCheckingUpdate: false,
    );
  }

  factory ChangelogDialogDto.fromJson(Map<String, dynamic> json) {
    final rawSections = json['sections'] as List<dynamic>? ?? const [];
    return ChangelogDialogDto(
      changelogMarkdown: (json['changelogMarkdown'] as String?) ?? '',
      sections: rawSections
          .whereType<Map<String, dynamic>>()
          .map(ChangelogSectionDto.fromJson)
          .toList(growable: false),
      isDebugBuild: (json['isDebugBuild'] as bool?) ?? false,
      isCheckingUpdate: (json['isCheckingUpdate'] as bool?) ?? false,
    );
  }
}

class CountdownStepDto {
  const CountdownStepDto({
    required this.slotIndex,
    required this.label,
    required this.imageName,
    required this.xmlName,
    required this.fps,
    required this.frameCount,
    required this.audioName,
    required this.audioDurationMs,
    required this.previewBase64,
    required this.origWidth,
    required this.origHeight,
    required this.firstFrame,
  });

  final int slotIndex;
  final String label;
  final String? imageName;
  final String? xmlName;
  final double fps;
  final int frameCount;
  final String? audioName;
  final double audioDurationMs;
  final String? previewBase64;
  final int origWidth;
  final int origHeight;
  final SparrowFrameDto? firstFrame;

  factory CountdownStepDto.fromJson(Map<String, dynamic> json) {
    final rawFirstFrame = json['firstFrame'];
    return CountdownStepDto(
      slotIndex: (json['slotIndex'] as num?)?.toInt() ?? 0,
      label: (json['label'] as String?) ?? '',
      imageName: json['imageName'] as String?,
      xmlName: json['xmlName'] as String?,
      fps: (json['fps'] as num?)?.toDouble() ?? 24.0,
      frameCount: (json['frameCount'] as num?)?.toInt() ?? 0,
      audioName: json['audioName'] as String?,
      audioDurationMs: (json['audioDurationMs'] as num?)?.toDouble() ?? 0.0,
      previewBase64: json['previewBase64'] as String?,
      origWidth: (json['origWidth'] as num?)?.toInt() ?? 0,
      origHeight: (json['origHeight'] as num?)?.toInt() ?? 0,
      firstFrame: rawFirstFrame is Map<String, dynamic>
          ? SparrowFrameDto.fromJson(rawFirstFrame)
          : null,
    );
  }
}

class CountdownDialogDto {
  const CountdownDialogDto({
    required this.steps,
  });

  final List<CountdownStepDto> steps;

  factory CountdownDialogDto.empty() {
    return const CountdownDialogDto(steps: []);
  }

  factory CountdownDialogDto.fromJson(Map<String, dynamic> json) {
    final rawSteps = json['steps'] as List<dynamic>? ?? const [];
    return CountdownDialogDto(
      steps: rawSteps
          .whereType<Map<String, dynamic>>()
          .map(CountdownStepDto.fromJson)
          .toList(growable: false),
    );
  }
}

class CharacterIconEntityDto {
  const CharacterIconEntityDto({
    required this.id,
    required this.displayName,
    required this.role,
    required this.hasCustomNormal,
    required this.hasCustomLosing,
    required this.hasCustomWinning,
    required this.normalBase64,
    required this.losingBase64,
    required this.winningBase64,
    required this.healthbarColorHex,
  });

  final String id;
  final String displayName;
  final String role;
  final bool hasCustomNormal;
  final bool hasCustomLosing;
  final bool hasCustomWinning;
  final String? normalBase64;
  final String? losingBase64;
  final String? winningBase64;
  final String? healthbarColorHex;

  bool get hasAnyCustom => hasCustomNormal || hasCustomLosing || hasCustomWinning;

  factory CharacterIconEntityDto.fromJson(Map<String, dynamic> json) {
    return CharacterIconEntityDto(
      id: (json['id'] as String?) ?? '',
      displayName: (json['displayName'] as String?) ?? 'Personaje',
      role: (json['role'] as String?) ?? 'opponent',
      hasCustomNormal: (json['hasCustomNormal'] as bool?) ?? false,
      hasCustomLosing: (json['hasCustomLosing'] as bool?) ?? false,
      hasCustomWinning: (json['hasCustomWinning'] as bool?) ?? false,
      normalBase64: json['normalBase64'] as String?,
      losingBase64: json['losingBase64'] as String?,
      winningBase64: json['winningBase64'] as String?,
      healthbarColorHex: json['healthbarColorHex'] as String?,
    );
  }
}

class HealthBarPreviewDto {
  const HealthBarPreviewDto({
    required this.hasCustomFrame,
    required this.isRaster,
    required this.customFrameName,
    required this.fillInsets,
    required this.opponentColorHex,
    required this.playerColorHex,
    required this.opponentOverrideHex,
    required this.playerOverrideHex,
    required this.bitmapBase64,
  });

  final bool hasCustomFrame;
  final bool isRaster;
  final String? customFrameName;
  final List<double> fillInsets;
  final String opponentColorHex;
  final String playerColorHex;
  final String? opponentOverrideHex;
  final String? playerOverrideHex;
  final String? bitmapBase64;

  factory HealthBarPreviewDto.empty() {
    return const HealthBarPreviewDto(
      hasCustomFrame: false,
      isRaster: false,
      customFrameName: null,
      fillInsets: [0.014, 0.22, 0.014, 0.22],
      opponentColorHex: '#E11D48',
      playerColorHex: '#22C55E',
      opponentOverrideHex: null,
      playerOverrideHex: null,
      bitmapBase64: null,
    );
  }

  factory HealthBarPreviewDto.fromJson(Map<String, dynamic> json) {
    final rawInsets = json['fillInsets'] as List<dynamic>? ?? const [];
    final parsedInsets = rawInsets
        .map((e) => (e as num?)?.toDouble() ?? 0.0)
        .toList(growable: false);
    return HealthBarPreviewDto(
      hasCustomFrame: (json['hasCustomFrame'] as bool?) ?? false,
      isRaster: (json['isRaster'] as bool?) ?? false,
      customFrameName: json['customFrameName'] as String?,
      fillInsets: parsedInsets.length >= 4
          ? parsedInsets
          : const [0.014, 0.22, 0.014, 0.22],
      opponentColorHex: (json['opponentColorHex'] as String?) ?? '#E11D48',
      playerColorHex: (json['playerColorHex'] as String?) ?? '#22C55E',
      opponentOverrideHex: json['opponentOverrideHex'] as String?,
      playerOverrideHex: json['playerOverrideHex'] as String?,
      bitmapBase64: json['bitmapBase64'] as String?,
    );
  }
}

class IconSheetItemDto {
  const IconSheetItemDto({
    required this.index,
    required this.label,
    required this.filePath,
    required this.thumbBase64,
  });

  final int index;
  final String label;
  final String filePath;
  final String? thumbBase64;

  factory IconSheetItemDto.fromJson(Map<String, dynamic> json) {
    return IconSheetItemDto(
      index: (json['index'] as num?)?.toInt() ?? 0,
      label: (json['label'] as String?) ?? '',
      filePath: (json['filePath'] as String?) ?? '',
      thumbBase64: json['thumbBase64'] as String?,
    );
  }
}

class IconSheetSliceResultDto {
  const IconSheetSliceResultDto({
    required this.ok,
    required this.message,
    required this.detectedCols,
    required this.detectedRows,
    required this.usedXml,
    required this.items,
  });

  final bool ok;
  final String message;
  final int detectedCols;
  final int detectedRows;
  final bool usedXml;
  final List<IconSheetItemDto> items;

  factory IconSheetSliceResultDto.fromJson(Map<String, dynamic> json) {
    final rawItems = json['items'] as List<dynamic>? ?? const [];
    return IconSheetSliceResultDto(
      ok: (json['ok'] as bool?) ?? false,
      message: (json['message'] as String?) ?? '',
      detectedCols: (json['detectedCols'] as num?)?.toInt() ?? 0,
      detectedRows: (json['detectedRows'] as num?)?.toInt() ?? 0,
      usedXml: (json['usedXml'] as bool?) ?? false,
      items: rawItems
          .whereType<Map<String, dynamic>>()
          .map(IconSheetItemDto.fromJson)
          .toList(growable: false),
    );
  }
}

class CharacterIconsDialogDto {
  const CharacterIconsDialogDto({
    required this.entities,
    required this.healthBarSvgPath,
    required this.healthBar,
    required this.stagedIconSheetImageName,
    required this.stagedIconSheetXmlName,
    required this.hasStagedIconSheetImage,
    required this.isSlicingIconSheet,
    required this.iconSheetSliceResult,
  });

  final List<CharacterIconEntityDto> entities;
  final String? healthBarSvgPath;
  final HealthBarPreviewDto healthBar;
  final String? stagedIconSheetImageName;
  final String? stagedIconSheetXmlName;
  final bool hasStagedIconSheetImage;
  final bool isSlicingIconSheet;
  final IconSheetSliceResultDto? iconSheetSliceResult;

  factory CharacterIconsDialogDto.empty() {
    return CharacterIconsDialogDto(
      entities: const [],
      healthBarSvgPath: null,
      healthBar: HealthBarPreviewDto.empty(),
      stagedIconSheetImageName: null,
      stagedIconSheetXmlName: null,
      hasStagedIconSheetImage: false,
      isSlicingIconSheet: false,
      iconSheetSliceResult: null,
    );
  }

  factory CharacterIconsDialogDto.fromJson(Map<String, dynamic> json) {
    final rawEntities = json['entities'] as List<dynamic>? ?? const [];
    final rawHb = json['healthBar'];
    final rawSlice = json['iconSheetSliceResult'];
    return CharacterIconsDialogDto(
      entities: rawEntities
          .whereType<Map<String, dynamic>>()
          .map(CharacterIconEntityDto.fromJson)
          .toList(growable: false),
      healthBarSvgPath: json['healthBarSvgPath'] as String?,
      healthBar: rawHb is Map<String, dynamic>
          ? HealthBarPreviewDto.fromJson(rawHb)
          : HealthBarPreviewDto.empty(),
      stagedIconSheetImageName: json['stagedIconSheetImageName'] as String?,
      stagedIconSheetXmlName: json['stagedIconSheetXmlName'] as String?,
      hasStagedIconSheetImage: (json['hasStagedIconSheetImage'] as bool?) ?? false,
      isSlicingIconSheet: (json['isSlicingIconSheet'] as bool?) ?? false,
      iconSheetSliceResult: rawSlice is Map<String, dynamic>
          ? IconSheetSliceResultDto.fromJson(rawSlice)
          : null,
    );
  }
}

class NoteSplashVariantDto {
  const NoteSplashVariantDto({
    required this.name,
    required this.prefix,
    required this.fps,
    required this.offsetX,
    required this.offsetY,
    required this.frames,
  });

  final String name;
  final String prefix;
  final double fps;
  final double offsetX;
  final double offsetY;
  final List<SparrowFrameDto> frames;

  factory NoteSplashVariantDto.fromJson(Map<String, dynamic> json) {
    final rawFrames = json['frames'] as List<dynamic>? ?? const [];
    return NoteSplashVariantDto(
      name: (json['name'] as String?) ?? '',
      prefix: (json['prefix'] as String?) ?? '',
      fps: (json['fps'] as num?)?.toDouble() ?? 24.0,
      offsetX: (json['offsetX'] as num?)?.toDouble() ?? 0.0,
      offsetY: (json['offsetY'] as num?)?.toDouble() ?? 0.0,
      frames: rawFrames
          .whereType<Map<String, dynamic>>()
          .map(SparrowFrameDto.fromJson)
          .toList(growable: false),
    );
  }
}

class NoteSplashConfigDto {
  const NoteSplashConfigDto({
    required this.enabled,
    required this.hasCustomAtlas,
    required this.skinName,
    required this.formatLabel,
    required this.fps,
    required this.scale,
    required this.alpha,
    required this.offsetX,
    required this.offsetY,
    required this.tintByLane,
    required this.antialiasing,
    required this.totalVariants,
    required this.totalFrames,
    required this.defaultSplashBase64,
    required this.splashSheetBase64,
    required this.splashSheetOrigWidth,
    required this.splashSheetOrigHeight,
    required this.laneVariants,
  });

  final bool enabled;
  final bool hasCustomAtlas;
  final String skinName;
  final String formatLabel;
  final double fps;
  final double scale;
  final double alpha;
  final double offsetX;
  final double offsetY;
  final bool tintByLane;
  final bool antialiasing;
  final int totalVariants;
  final int totalFrames;
  final String? defaultSplashBase64;
  final String? splashSheetBase64;
  final int splashSheetOrigWidth;
  final int splashSheetOrigHeight;
  final List<List<NoteSplashVariantDto>> laneVariants;

  factory NoteSplashConfigDto.empty() {
    return const NoteSplashConfigDto(
      enabled: true,
      hasCustomAtlas: false,
      skinName: 'Original SVG',
      formatLabel: 'SVG',
      fps: 24.0,
      scale: 1.0,
      alpha: 0.85,
      offsetX: 0.0,
      offsetY: 0.0,
      tintByLane: true,
      antialiasing: true,
      totalVariants: 0,
      totalFrames: 0,
      defaultSplashBase64: null,
      splashSheetBase64: null,
      splashSheetOrigWidth: 0,
      splashSheetOrigHeight: 0,
      laneVariants: [[], [], [], []],
    );
  }

  factory NoteSplashConfigDto.fromJson(Map<String, dynamic> json) {
    final rawLaneVariants = json['laneVariants'] as List<dynamic>? ?? const [];
    final lanes = List<List<NoteSplashVariantDto>>.generate(4, (laneIdx) {
      if (laneIdx >= rawLaneVariants.length) return const [];
      final inner = rawLaneVariants[laneIdx];
      if (inner is! List<dynamic>) return const [];
      return inner
          .whereType<Map<String, dynamic>>()
          .map(NoteSplashVariantDto.fromJson)
          .toList(growable: false);
    }, growable: false);

    return NoteSplashConfigDto(
      enabled: (json['enabled'] as bool?) ?? true,
      hasCustomAtlas: (json['hasCustomAtlas'] as bool?) ?? false,
      skinName: (json['skinName'] as String?) ?? 'Original SVG',
      formatLabel: (json['formatLabel'] as String?) ?? 'SVG',
      fps: (json['fps'] as num?)?.toDouble() ?? 24.0,
      scale: (json['scale'] as num?)?.toDouble() ?? 1.0,
      alpha: (json['alpha'] as num?)?.toDouble() ?? 0.85,
      offsetX: (json['offsetX'] as num?)?.toDouble() ?? 0.0,
      offsetY: (json['offsetY'] as num?)?.toDouble() ?? 0.0,
      tintByLane: (json['tintByLane'] as bool?) ?? true,
      antialiasing: (json['antialiasing'] as bool?) ?? true,
      totalVariants: (json['totalVariants'] as num?)?.toInt() ?? 0,
      totalFrames: (json['totalFrames'] as num?)?.toInt() ?? 0,
      defaultSplashBase64: json['defaultSplashBase64'] as String?,
      splashSheetBase64: json['splashSheetBase64'] as String?,
      splashSheetOrigWidth: (json['splashSheetOrigWidth'] as num?)?.toInt() ?? 0,
      splashSheetOrigHeight: (json['splashSheetOrigHeight'] as num?)?.toInt() ?? 0,
      laneVariants: lanes,
    );
  }
}

class ArrowSkinDialogDto {
  const ArrowSkinDialogDto({
    required this.skinName,
    required this.customPaths,
    required this.hasCustomPngArrowSkin,
    required this.stagedPngReady,
    required this.stagedXmlReady,
    required this.arrowPreviews,
    required this.hurtArrowXBase64,
    required this.receptorPreviews,
    required this.stagedSplashImageReady,
    required this.stagedSplashAtlasReady,
    required this.stagedSplashSpritemapReady,
    required this.stagedSplashConfigReady,
    required this.noteSplash,
  });

  final String skinName;
  final Map<String, String> customPaths;
  final bool hasCustomPngArrowSkin;
  final bool stagedPngReady;
  final bool stagedXmlReady;
  final List<String?> arrowPreviews;
  final String? hurtArrowXBase64;
  final List<String?> receptorPreviews;
  final bool stagedSplashImageReady;
  final bool stagedSplashAtlasReady;
  final bool stagedSplashSpritemapReady;
  final bool stagedSplashConfigReady;
  final NoteSplashConfigDto noteSplash;

  bool get hasAnyStagedSplash =>
      stagedSplashImageReady ||
      stagedSplashAtlasReady ||
      stagedSplashSpritemapReady ||
      stagedSplashConfigReady;

  factory ArrowSkinDialogDto.empty() {
    return ArrowSkinDialogDto(
      skinName: 'Original Vectorial',
      customPaths: const {},
      hasCustomPngArrowSkin: false,
      stagedPngReady: false,
      stagedXmlReady: false,
      arrowPreviews: const [null, null, null, null],
      hurtArrowXBase64: null,
      receptorPreviews: const [null, null, null, null],
      stagedSplashImageReady: false,
      stagedSplashAtlasReady: false,
      stagedSplashSpritemapReady: false,
      stagedSplashConfigReady: false,
      noteSplash: NoteSplashConfigDto.empty(),
    );
  }

  factory ArrowSkinDialogDto.fromJson(Map<String, dynamic> json) {
    final rawCustom = json['customPaths'] as Map<String, dynamic>? ?? const {};
    final customMap = <String, String>{};
    rawCustom.forEach((k, v) {
      if (v is String) customMap[k] = v;
    });

    final rawArrows = json['arrowPreviews'] as List<dynamic>? ?? const [];
    final rawReceptors = json['receptorPreviews'] as List<dynamic>? ?? const [];
    final rawSplash = json['noteSplash'];

    return ArrowSkinDialogDto(
      skinName: (json['skinName'] as String?) ?? 'Original Vectorial',
      customPaths: customMap,
      hasCustomPngArrowSkin: (json['hasCustomPngArrowSkin'] as bool?) ?? false,
      stagedPngReady: (json['stagedPngReady'] as bool?) ?? false,
      stagedXmlReady: (json['stagedXmlReady'] as bool?) ?? false,
      arrowPreviews: List<String?>.generate(
        4,
        (i) => i < rawArrows.length ? rawArrows[i] as String? : null,
        growable: false,
      ),
      hurtArrowXBase64: json['hurtArrowXBase64'] as String?,
      receptorPreviews: List<String?>.generate(
        4,
        (i) => i < rawReceptors.length ? rawReceptors[i] as String? : null,
        growable: false,
      ),
      stagedSplashImageReady: (json['stagedSplashImageReady'] as bool?) ?? false,
      stagedSplashAtlasReady: (json['stagedSplashAtlasReady'] as bool?) ?? false,
      stagedSplashSpritemapReady:
          (json['stagedSplashSpritemapReady'] as bool?) ?? false,
      stagedSplashConfigReady: (json['stagedSplashConfigReady'] as bool?) ?? false,
      noteSplash: rawSplash is Map<String, dynamic>
          ? NoteSplashConfigDto.fromJson(rawSplash)
          : NoteSplashConfigDto.empty(),
    );
  }
}

class SplashVariantLayout {
  const SplashVariantLayout({
    required this.refSpan,
    required this.anchorX,
    required this.anchorY,
  });

  final double refSpan;
  final double anchorX;
  final double anchorY;
}

/// Calcula el marco de referencia normalizado y centroide promedio de una variante
/// de Note Splash para alinear fotogramas Sparrow con distinto recorte/padding.
SplashVariantLayout computeSplashVariantLayout(NoteSplashVariantDto variant) {
  double peakVis = 1.0;
  double maxLogical = 1.0;
  double sumCenterX = 0.0;
  double sumCenterY = 0.0;
  int count = 0;

  for (final frame in variant.frames) {
    if (!frame.found || frame.width <= 0 || frame.height <= 0) continue;
    final double visW =
        (frame.rotated ? frame.height : frame.width).toDouble();
    final double visH =
        (frame.rotated ? frame.width : frame.height).toDouble();
    peakVis = math.max(peakVis, math.max(visW, visH));
    final double lw =
        math.max(frame.frameWidth, visW.toInt()).toDouble();
    final double lh =
        math.max(frame.frameHeight, visH.toInt()).toDouble();
    maxLogical = math.max(maxLogical, math.max(lw, lh));
    sumCenterX += (-frame.frameX.toDouble() + visW * 0.5);
    sumCenterY += (-frame.frameY.toDouble() + visH * 0.5);
    count += 1;
  }

  final double refSpan = math.max(
    1.0,
    math.max(peakVis, math.min(maxLogical, peakVis * 1.45)),
  );
  final double anchorX = count > 0 ? sumCenterX / count : refSpan * 0.5;
  final double anchorY = count > 0 ? sumCenterY / count : refSpan * 0.5;
  return SplashVariantLayout(
    refSpan: refSpan,
    anchorX: anchorX,
    anchorY: anchorY,
  );
}
