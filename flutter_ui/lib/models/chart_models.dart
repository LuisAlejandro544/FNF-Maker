// Archivo: flutter_ui/lib/models/chart_models.dart
// Propósito: Modelos inmutables y enumeraciones para el Editor de Chart, Pantalla Inicio (Hub),
// Diálogos Previos, Retratos de Diálogo, Cámara de Escenario y Resúmenes de Videos .mp4.

enum MobileControlMode {
  tapArrows(
    key: 'tap_arrows',
    label: 'Tocar Flechas (Por defecto)',
    description: '4 flechas táctiles fijas abajo (notas cayendo estilo FNF Mobile)',
  ),
  classicHitbox(
    key: 'classic_hitbox',
    label: 'Hitbox Clásico (Psych Mobile)',
    description: '4 columnas táctiles verticales de pantalla completa',
  );

  const MobileControlMode({
    required this.key,
    required this.label,
    required this.description,
  });

  final String key;
  final String label;
  final String description;

  static MobileControlMode fromKey(String raw) {
    for (final mode in values) {
      if (mode.key == raw) return mode;
    }
    return MobileControlMode.tapArrows;
  }
}

enum RenderBackendKind {
  canvas2d(
    key: 'canvas2d',
    shortBadge: 'Canvas 2D',
    subtitle: 'Modo seguro de respaldo por software/Canvas Compose',
  ),
  gles2(
    key: 'gles2',
    shortBadge: 'GLES 2.0',
    subtitle: 'Renderizador GPU por lotes compatible con Android 8.0+ (32/64-bit)',
  ),
  gles3(
    key: 'gles3',
    shortBadge: 'GLES 3.0',
    subtitle: 'Renderizador GPU activo por defecto con fallback automático a GLES 2.0',
  ),
  vulkan(
    key: 'vulkan',
    shortBadge: 'Vulkan 1.1',
    subtitle: 'Renderizador Vulkan 1.1+ en Rust con respaldo automático a GLES 3.0 -> 2.0',
  );

  const RenderBackendKind({
    required this.key,
    required this.shortBadge,
    required this.subtitle,
  });

  final String key;
  final String shortBadge;
  final String subtitle;

  static RenderBackendKind fromKey(String raw) {
    final normalized = raw.trim().toLowerCase();
    for (final kind in values) {
      if (kind.key == normalized) return kind;
    }
    return RenderBackendKind.gles3;
  }
}

enum NoteSpecialType {
  normal(key: 'default', code: 0, label: 'Normal', shortTag: ''),
  hurt(key: 'hurt', code: 1, label: 'Nota X (Daño)', shortTag: 'X'),
  instakill(key: 'instakill', code: 2, label: 'Muerte X', shortTag: 'X!'),
  dodge(key: 'dodge', code: 3, label: 'Esquive', shortTag: '⚡'),
  altAnim(key: 'alt', code: 4, label: 'Alt Anim', shortTag: 'A'),
  noAnim(key: 'no_anim', code: 5, label: 'Sin Anim', shortTag: '∅');

  const NoteSpecialType({
    required this.key,
    required this.code,
    required this.label,
    required this.shortTag,
  });

  final String key;
  final int code;
  final String label;
  final String shortTag;
}

class ChartEventDto {
  const ChartEventDto({
    required this.timeMs,
    required this.name,
    required this.value1,
    required this.value2,
  });

  final double timeMs;
  final String name;
  final String value1;
  final String value2;

  factory ChartEventDto.fromJson(Map<String, dynamic> json) {
    return ChartEventDto(
      timeMs: (json['timeMs'] as num?)?.toDouble() ?? 0.0,
      name: (json['name'] as String?) ?? '',
      value1: (json['value1'] as String?) ?? '',
      value2: (json['value2'] as String?) ?? '',
    );
  }
}

class ChartSectionDto {
  const ChartSectionDto({
    required this.index,
    required this.startMs,
    required this.lengthInSteps,
    required this.mustHitSection,
    required this.bpm,
    required this.changeBpm,
    required this.altAnim,
    required this.gfSection,
    required this.cameraSlot,
  });

  final int index;
  final double startMs;
  final int lengthInSteps;
  final bool mustHitSection;
  final double bpm;
  final bool changeBpm;
  final bool altAnim;
  final bool gfSection;
  final int? cameraSlot;

  factory ChartSectionDto.fromJson(Map<String, dynamic> json) {
    return ChartSectionDto(
      index: (json['index'] as num?)?.toInt() ?? 0,
      startMs: (json['startMs'] as num?)?.toDouble() ?? 0.0,
      lengthInSteps: (json['lengthInSteps'] as num?)?.toInt() ?? 16,
      mustHitSection: (json['mustHitSection'] as bool?) ?? true,
      bpm: (json['bpm'] as num?)?.toDouble() ?? 120.0,
      changeBpm: (json['changeBpm'] as bool?) ?? false,
      altAnim: (json['altAnim'] as bool?) ?? false,
      gfSection: (json['gfSection'] as bool?) ?? false,
      cameraSlot: (json['cameraSlot'] as num?)?.toInt(),
    );
  }
}

class ChartIntroUiDto {
  const ChartIntroUiDto({
    required this.startBlackout,
    required this.blackoutAlpha,
    required this.hideHud,
    required this.hideArrows,
    required this.revealOnSongStart,
    required this.revealDelayMs,
    required this.fadeSec,
  });

  final bool startBlackout;
  final double blackoutAlpha;
  final bool hideHud;
  final bool hideArrows;
  final bool revealOnSongStart;
  final double revealDelayMs;
  final double fadeSec;

  factory ChartIntroUiDto.empty() {
    return const ChartIntroUiDto(
      startBlackout: false,
      blackoutAlpha: 1.0,
      hideHud: false,
      hideArrows: false,
      revealOnSongStart: true,
      revealDelayMs: 0.0,
      fadeSec: 0.65,
    );
  }

  factory ChartIntroUiDto.fromJson(Map<String, dynamic> json) {
    return ChartIntroUiDto(
      startBlackout: (json['startBlackout'] as bool?) ?? false,
      blackoutAlpha: (json['blackoutAlpha'] as num?)?.toDouble() ?? 1.0,
      hideHud: (json['hideHud'] as bool?) ?? false,
      hideArrows: (json['hideArrows'] as bool?) ?? false,
      revealOnSongStart: (json['revealOnSongStart'] as bool?) ?? true,
      revealDelayMs: (json['revealDelayMs'] as num?)?.toDouble() ?? 0.0,
      fadeSec: (json['fadeSec'] as num?)?.toDouble() ?? 0.65,
    );
  }
}

class ChartNoteDto {
  const ChartNoteDto({
    required this.id,
    required this.timeMs,
    required this.direction,
    required this.isPlayer,
    required this.sustainMs,
    required this.noteType,
    required this.noteKindCode,
  });

  final int id;
  final double timeMs;
  final int direction;
  final bool isPlayer;
  final double sustainMs;
  final String noteType;
  final int noteKindCode;

  factory ChartNoteDto.fromJson(Map<String, dynamic> json) {
    return ChartNoteDto(
      id: (json['id'] as num?)?.toInt() ?? 0,
      timeMs: (json['timeMs'] as num?)?.toDouble() ?? 0.0,
      direction: (json['direction'] as num?)?.toInt() ?? 0,
      isPlayer: (json['isPlayer'] as bool?) ?? true,
      sustainMs: (json['sustainMs'] as num?)?.toDouble() ?? 0.0,
      noteType: (json['noteType'] as String?) ?? 'default',
      noteKindCode: (json['noteKindCode'] as num?)?.toInt() ?? 0,
    );
  }
}

class ChartSnapshotDto {
  const ChartSnapshotDto({
    required this.title,
    required this.bpm,
    required this.speed,
    required this.sectionCount,
    required this.totalNotes,
    required this.playerNotes,
    required this.opponentNotes,
    required this.sustainNotes,
    required this.durationMs,
    required this.eventCount,
    required this.introUi,
    required this.sections,
    required this.notes,
    required this.events,
  });

  final String title;
  final double bpm;
  final double speed;
  final int sectionCount;
  final int totalNotes;
  final int playerNotes;
  final int opponentNotes;
  final int sustainNotes;
  final double durationMs;
  final int eventCount;
  final ChartIntroUiDto introUi;
  final List<ChartSectionDto> sections;
  final List<ChartNoteDto> notes;
  final List<ChartEventDto> events;

  factory ChartSnapshotDto.empty() {
    return ChartSnapshotDto(
      title: 'Demo Pulse',
      bpm: 120.0,
      speed: 1.8,
      sectionCount: 0,
      totalNotes: 0,
      playerNotes: 0,
      opponentNotes: 0,
      sustainNotes: 0,
      durationMs: 0.0,
      eventCount: 0,
      introUi: ChartIntroUiDto.empty(),
      sections: const [],
      notes: const [],
      events: const [],
    );
  }

  factory ChartSnapshotDto.fromJson(Map<String, dynamic> json) {
    final rawIntro = json['introUi'];
    final rawSections = json['sections'] as List<dynamic>? ?? const [];
    final rawNotes = json['notes'] as List<dynamic>? ?? const [];
    final rawEvents = json['events'] as List<dynamic>? ?? const [];
    final parsedEvents = rawEvents
        .whereType<Map<String, dynamic>>()
        .map(ChartEventDto.fromJson)
        .toList(growable: false);

    return ChartSnapshotDto(
      title: (json['title'] as String?) ?? 'Demo Pulse',
      bpm: (json['bpm'] as num?)?.toDouble() ?? 120.0,
      speed: (json['speed'] as num?)?.toDouble() ?? 1.8,
      sectionCount: (json['sectionCount'] as num?)?.toInt() ?? rawSections.length,
      totalNotes: (json['totalNotes'] as num?)?.toInt() ?? 0,
      playerNotes: (json['playerNotes'] as num?)?.toInt() ?? 0,
      opponentNotes: (json['opponentNotes'] as num?)?.toInt() ?? 0,
      sustainNotes: (json['sustainNotes'] as num?)?.toInt() ?? 0,
      durationMs: (json['durationMs'] as num?)?.toDouble() ?? 0.0,
      eventCount: (json['eventCount'] as num?)?.toInt() ?? parsedEvents.length,
      introUi: rawIntro is Map<String, dynamic>
          ? ChartIntroUiDto.fromJson(rawIntro)
          : ChartIntroUiDto.empty(),
      sections: rawSections
          .whereType<Map<String, dynamic>>()
          .map(ChartSectionDto.fromJson)
          .toList(growable: false),
      notes: rawNotes
          .whereType<Map<String, dynamic>>()
          .map(ChartNoteDto.fromJson)
          .toList(growable: false),
      events: parsedEvents,
    );
  }
}

class DialogueLineDto {
  const DialogueLineDto({
    required this.index,
    required this.speaker,
    required this.displayName,
    required this.side,
    required this.text,
    required this.expression,
    required this.boxState,
    required this.speed,
    required this.sound,
    required this.portraitEntityId,
  });

  final int index;
  final String speaker;
  final String displayName;
  final String side;
  final String text;
  final String expression;
  final String boxState;
  final double speed;
  final String sound;
  final String? portraitEntityId;

  factory DialogueLineDto.fromJson(Map<String, dynamic> json) {
    return DialogueLineDto(
      index: (json['index'] as num?)?.toInt() ?? 0,
      speaker: (json['speaker'] as String?) ?? '',
      displayName: (json['displayName'] as String?) ?? '',
      side: (json['side'] as String?) ?? 'left',
      text: (json['text'] as String?) ?? '',
      expression: (json['expression'] as String?) ?? 'normal',
      boxState: (json['boxState'] as String?) ?? 'normal',
      speed: (json['speed'] as num?)?.toDouble() ?? 0.045,
      sound: (json['sound'] as String?) ?? '',
      portraitEntityId: json['portraitEntityId'] as String?,
    );
  }
}

class DialoguePortraitDto {
  const DialoguePortraitDto({
    required this.id,
    required this.displayName,
    required this.side,
    required this.hasImage,
    required this.xmlName,
    required this.configName,
    required this.scale,
    required this.flipX,
    required this.noAntialiasing,
    required this.sourceFormat,
    required this.animationCount,
    required this.frameCount,
  });

  final String id;
  final String displayName;
  final String side;
  final bool hasImage;
  final String? xmlName;
  final String? configName;
  final double scale;
  final bool flipX;
  final bool noAntialiasing;
  final String sourceFormat;
  final int animationCount;
  final int frameCount;

  factory DialoguePortraitDto.fromJson(Map<String, dynamic> json) {
    return DialoguePortraitDto(
      id: (json['id'] as String?) ?? '',
      displayName: (json['displayName'] as String?) ?? '',
      side: (json['side'] as String?) ?? 'left',
      hasImage: (json['hasImage'] as bool?) ?? false,
      xmlName: json['xmlName'] as String?,
      configName: json['configName'] as String?,
      scale: (json['scale'] as num?)?.toDouble() ?? 1.0,
      flipX: (json['flipX'] as bool?) ?? false,
      noAntialiasing: (json['noAntialiasing'] as bool?) ?? false,
      sourceFormat: (json['sourceFormat'] as String?) ?? 'psych_portrait',
      animationCount: (json['animationCount'] as num?)?.toInt() ?? 0,
      frameCount: (json['frameCount'] as num?)?.toInt() ?? 0,
    );
  }
}

class DialogueBubbleAnimDto {
  const DialogueBubbleAnimDto({
    required this.name,
    required this.idleName,
    required this.loopName,
    required this.fps,
    required this.looped,
    required this.idleFrames,
    required this.loopFrames,
  });

  final String name;
  final String idleName;
  final String? loopName;
  final double fps;
  final bool looped;
  final int idleFrames;
  final int loopFrames;

  factory DialogueBubbleAnimDto.fromJson(Map<String, dynamic> json) {
    return DialogueBubbleAnimDto(
      name: (json['name'] as String?) ?? 'normal',
      idleName: (json['idleName'] as String?) ?? '',
      loopName: json['loopName'] as String?,
      fps: (json['fps'] as num?)?.toDouble() ?? 24.0,
      looped: (json['looped'] as bool?) ?? true,
      idleFrames: (json['idleFrames'] as num?)?.toInt() ?? 0,
      loopFrames: (json['loopFrames'] as num?)?.toInt() ?? 0,
    );
  }
}

class DialogueBubbleDto {
  const DialogueBubbleDto({
    required this.imageStem,
    required this.hasImage,
    required this.xmlName,
    required this.configName,
    required this.positionX,
    required this.positionY,
    required this.textOffsetX,
    required this.textOffsetY,
    required this.scale,
    required this.flipX,
    required this.noAntialiasing,
    required this.sourceFormat,
    required this.animationCount,
    required this.frameCount,
    required this.animations,
  });

  final String? imageStem;
  final bool hasImage;
  final String? xmlName;
  final String? configName;
  final double positionX;
  final double positionY;
  final double textOffsetX;
  final double textOffsetY;
  final double scale;
  final bool flipX;
  final bool noAntialiasing;
  final String sourceFormat;
  final int animationCount;
  final int frameCount;
  final List<DialogueBubbleAnimDto> animations;

  factory DialogueBubbleDto.fromJson(Map<String, dynamic> json) {
    final rawAnims = json['animations'] as List<dynamic>? ?? const [];
    final parsedAnims = rawAnims
        .whereType<Map<String, dynamic>>()
        .map(DialogueBubbleAnimDto.fromJson)
        .toList(growable: false);
    return DialogueBubbleDto(
      imageStem: json['imageStem'] as String?,
      hasImage: (json['hasImage'] as bool?) ?? false,
      xmlName: json['xmlName'] as String?,
      configName: json['configName'] as String?,
      positionX: (json['positionX'] as num?)?.toDouble() ?? 0.0,
      positionY: (json['positionY'] as num?)?.toDouble() ?? 0.0,
      textOffsetX: (json['textOffsetX'] as num?)?.toDouble() ?? 0.0,
      textOffsetY: (json['textOffsetY'] as num?)?.toDouble() ?? 0.0,
      scale: (json['scale'] as num?)?.toDouble() ?? 1.0,
      flipX: (json['flipX'] as bool?) ?? false,
      noAntialiasing: (json['noAntialiasing'] as bool?) ?? false,
      sourceFormat: (json['sourceFormat'] as String?) ?? 'psych_bubble',
      animationCount:
          (json['animationCount'] as num?)?.toInt() ?? parsedAnims.length,
      frameCount: (json['frameCount'] as num?)?.toInt() ?? 0,
      animations: parsedAnims,
    );
  }
}

class DialogueConfigDto {
  const DialogueConfigDto({
    required this.enabled,
    required this.skipAllowed,
    required this.boxStyle,
    required this.sourceFormat,
    required this.sourceName,
    required this.activeAtStart,
    required this.lines,
    required this.portraits,
    this.bubble,
  });

  final bool enabled;
  final bool skipAllowed;
  final String boxStyle;
  final String? sourceFormat;
  final String? sourceName;
  final bool activeAtStart;
  final List<DialogueLineDto> lines;
  final List<DialoguePortraitDto> portraits;
  final DialogueBubbleDto? bubble;

  factory DialogueConfigDto.empty() {
    return const DialogueConfigDto(
      enabled: false,
      skipAllowed: true,
      boxStyle: 'normal',
      sourceFormat: null,
      sourceName: null,
      activeAtStart: false,
      lines: [],
      portraits: [],
      bubble: null,
    );
  }

  factory DialogueConfigDto.fromJson(Map<String, dynamic> json) {
    final rawLines = json['lines'] as List<dynamic>? ?? const [];
    final rawPortraits = json['portraits'] as List<dynamic>? ?? const [];
    final rawBubble = json['bubble'];
    return DialogueConfigDto(
      enabled: (json['enabled'] as bool?) ?? false,
      skipAllowed: (json['skipAllowed'] as bool?) ?? true,
      boxStyle: (json['boxStyle'] as String?) ?? 'normal',
      sourceFormat: json['sourceFormat'] as String?,
      sourceName: json['sourceName'] as String?,
      activeAtStart: (json['activeAtStart'] as bool?) ?? false,
      lines: rawLines
          .whereType<Map<String, dynamic>>()
          .map(DialogueLineDto.fromJson)
          .toList(growable: false),
      portraits: rawPortraits
          .whereType<Map<String, dynamic>>()
          .map(DialoguePortraitDto.fromJson)
          .toList(growable: false),
      bubble: rawBubble is Map<String, dynamic>
          ? DialogueBubbleDto.fromJson(rawBubble)
          : null,
    );
  }
}

class StageCameraSlotDto {
  const StageCameraSlotDto({
    required this.index,
    required this.name,
    required this.targetKind,
  });

  final int index;
  final String name;
  final String targetKind;

  factory StageCameraSlotDto.fromJson(Map<String, dynamic> json) {
    return StageCameraSlotDto(
      index: (json['index'] as num?)?.toInt() ?? 0,
      name: (json['name'] as String?) ?? 'Cam 0',
      targetKind: (json['targetKind'] as String?) ?? 'fixed',
    );
  }
}

class StageCameraSummaryDto {
  const StageCameraSummaryDto({
    required this.activeCameraIndex,
    required this.cameras,
  });

  final int activeCameraIndex;
  final List<StageCameraSlotDto> cameras;

  static const List<StageCameraSlotDto> defaultSlots = [
    StageCameraSlotDto(index: 0, name: 'Cam 0 · Inicial Fija', targetKind: 'fixed'),
    StageCameraSlotDto(index: 1, name: 'Cam 1 · Player', targetKind: 'player'),
    StageCameraSlotDto(index: 2, name: 'Cam 2 · Enemigo', targetKind: 'opponent'),
  ];

  List<StageCameraSlotDto> get resolvedCameras =>
      cameras.isEmpty ? defaultSlots : cameras;

  factory StageCameraSummaryDto.empty() {
    return const StageCameraSummaryDto(
      activeCameraIndex: 0,
      cameras: defaultSlots,
    );
  }

  factory StageCameraSummaryDto.fromJson(Map<String, dynamic> json) {
    final rawCams = json['cameras'] as List<dynamic>? ?? const [];
    final parsed = rawCams
        .whereType<Map<String, dynamic>>()
        .map(StageCameraSlotDto.fromJson)
        .toList(growable: false);
    return StageCameraSummaryDto(
      activeCameraIndex: (json['activeCameraIndex'] as num?)?.toInt() ?? 0,
      cameras: parsed.isEmpty ? defaultSlots : parsed,
    );
  }
}

class StageEntitySummaryDto {
  const StageEntitySummaryDto({
    required this.id,
    required this.displayName,
    required this.role,
  });

  final String id;
  final String displayName;
  final String role;

  factory StageEntitySummaryDto.fromJson(Map<String, dynamic> json) {
    return StageEntitySummaryDto(
      id: (json['id'] as String?) ?? '',
      displayName: (json['displayName'] as String?) ?? '',
      role: (json['role'] as String?) ?? 'decoration',
    );
  }
}

class ProjectVideosSummaryDto {
  const ProjectVideosSummaryDto({
    required this.introEnabled,
    required this.outroEnabled,
    required this.clipCount,
  });

  final bool introEnabled;
  final bool outroEnabled;
  final int clipCount;

  factory ProjectVideosSummaryDto.empty() {
    return const ProjectVideosSummaryDto(
      introEnabled: false,
      outroEnabled: false,
      clipCount: 0,
    );
  }

  factory ProjectVideosSummaryDto.fromJson(Map<String, dynamic> json) {
    return ProjectVideosSummaryDto(
      introEnabled: (json['introEnabled'] as bool?) ?? false,
      outroEnabled: (json['outroEnabled'] as bool?) ?? false,
      clipCount: (json['clipCount'] as num?)?.toInt() ?? 0,
    );
  }
}
