// Archivo: flutter_ui/lib/models/studio_models.dart
// Propósito: Modelos Dart inmutables sincronizados con el envelope JSON emitido desde Kotlin/Rust
// para todas las pantallas embebidas en Flutter 3.50 / Dart 3.14 (Audio, Semanas, Escenas,
// Proyectos/Lobby, Carga Inicial, Apertura de Proyecto, Hot Compile y Adaptador Acústico DSP).

import 'dart:convert';
import 'chart_models.dart';
import 'popup_models.dart';

export 'chart_models.dart';
export 'popup_models.dart';

class StudioAudioTrack {
  const StudioAudioTrack({
    required this.slotIndex,
    required this.roleLabel,
    required this.fileName,
    required this.gain,
    required this.muted,
    required this.duckOnPlayerMiss,
    required this.durationMs,
    required this.waveformPeaks,
  });

  final int slotIndex;
  final String roleLabel;
  final String? fileName;
  final double gain;
  final bool muted;
  final bool duckOnPlayerMiss;
  final double durationMs;
  final List<double> waveformPeaks;

  bool get hasFile => fileName != null && fileName!.trim().isNotEmpty;

  factory StudioAudioTrack.fromJson(Map<String, dynamic> json) {
    final rawPeaks = json['waveformPeaks'] as List<dynamic>? ?? const [];
    return StudioAudioTrack(
      slotIndex: (json['slotIndex'] as num?)?.toInt() ?? 0,
      roleLabel: (json['roleLabel'] as String?) ?? 'Pista',
      fileName: json['fileName'] as String?,
      gain: (json['gain'] as num?)?.toDouble() ?? 1.0,
      muted: (json['muted'] as bool?) ?? false,
      duckOnPlayerMiss: (json['duckOnPlayerMiss'] as bool?) ?? false,
      durationMs: (json['durationMs'] as num?)?.toDouble() ?? 0.0,
      waveformPeaks: rawPeaks
          .map((e) => (e as num?)?.toDouble() ?? 0.0)
          .toList(growable: false),
    );
  }
}

class WeekSongSummary {
  const WeekSongSummary({
    required this.index,
    required this.id,
    required this.title,
    required this.bpm,
    required this.speed,
    required this.noteCount,
    required this.trackCount,
    required this.sceneCount,
    required this.activeSceneIndex,
    required this.durationMs,
    required this.isActive,
  });

  final int index;
  final String id;
  final String title;
  final double bpm;
  final double speed;
  final int noteCount;
  final int trackCount;
  final int sceneCount;
  final int activeSceneIndex;
  final double durationMs;
  final bool isActive;

  factory WeekSongSummary.fromJson(Map<String, dynamic> json) {
    return WeekSongSummary(
      index: (json['index'] as num?)?.toInt() ?? 0,
      id: (json['id'] as String?) ?? 'song_1',
      title: (json['title'] as String?) ?? 'Canción 1',
      bpm: (json['bpm'] as num?)?.toDouble() ?? 120.0,
      speed: (json['speed'] as num?)?.toDouble() ?? 1.8,
      noteCount: (json['noteCount'] as num?)?.toInt() ?? 0,
      trackCount: (json['trackCount'] as num?)?.toInt() ?? 0,
      sceneCount: (json['sceneCount'] as num?)?.toInt() ?? 1,
      activeSceneIndex: (json['activeSceneIndex'] as num?)?.toInt() ?? 0,
      durationMs: (json['durationMs'] as num?)?.toDouble() ?? 0.0,
      isActive: (json['isActive'] as bool?) ?? false,
    );
  }
}

class SongSceneSummary {
  const SongSceneSummary({
    required this.index,
    required this.id,
    required this.name,
    required this.entityCount,
    required this.isActive,
  });

  final int index;
  final String id;
  final String name;
  final int entityCount;
  final bool isActive;

  factory SongSceneSummary.fromJson(Map<String, dynamic> json) {
    return SongSceneSummary(
      index: (json['index'] as num?)?.toInt() ?? 0,
      id: (json['id'] as String?) ?? 'scene_1',
      name: (json['name'] as String?) ?? 'Escena 1',
      entityCount: (json['entityCount'] as num?)?.toInt() ?? 0,
      isActive: (json['isActive'] as bool?) ?? false,
    );
  }
}

class StudioProjectSummary {
  const StudioProjectSummary({
    required this.id,
    required this.name,
    required this.author,
    required this.chartTitle,
    required this.bpm,
    required this.noteCount,
    required this.trackCount,
    required this.songCount,
    required this.entityCount,
    required this.scriptCount,
    required this.devApiVersion,
    required this.currentDevApiVersion,
    required this.updatedAtMs,
    required this.isActive,
  });

  final String id;
  final String name;
  final String author;
  final String chartTitle;
  final double bpm;
  final int noteCount;
  final int trackCount;
  final int songCount;
  final int entityCount;
  final int scriptCount;
  final int devApiVersion;
  final int currentDevApiVersion;
  final int updatedAtMs;
  final bool isActive;

  factory StudioProjectSummary.fromJson(Map<String, dynamic> json) {
    return StudioProjectSummary(
      id: (json['id'] as String?) ?? '',
      name: (json['name'] as String?) ?? 'Mod FunkyAnvil',
      author: (json['author'] as String?) ?? 'Creador',
      chartTitle: (json['chartTitle'] as String?) ?? 'Canción',
      bpm: (json['bpm'] as num?)?.toDouble() ?? 120.0,
      noteCount: (json['noteCount'] as num?)?.toInt() ?? 0,
      trackCount: (json['trackCount'] as num?)?.toInt() ?? 0,
      songCount: (json['songCount'] as num?)?.toInt() ?? 1,
      entityCount: (json['entityCount'] as num?)?.toInt() ?? 0,
      scriptCount: (json['scriptCount'] as num?)?.toInt() ?? 0,
      devApiVersion: (json['devApiVersion'] as num?)?.toInt() ?? 1,
      currentDevApiVersion: (json['currentDevApiVersion'] as num?)?.toInt() ?? 3,
      updatedAtMs: (json['updatedAtMs'] as num?)?.toInt() ?? 0,
      isActive: (json['isActive'] as bool?) ?? false,
    );
  }
}

class GfxCapabilitiesDto {
  const GfxCapabilitiesDto({
    required this.glesVersionLabel,
    required this.vulkanSupported,
    required this.vulkanVersionLabel,
    required this.vulkanApiVersion,
    required this.activeBackend,
    required this.activeBackendBadge,
    required this.gles3Supported,
    required this.gles2Supported,
    this.detail = '',
  });

  final String glesVersionLabel;
  final bool vulkanSupported;
  final String vulkanVersionLabel;
  final int vulkanApiVersion;
  final String activeBackend;
  final String activeBackendBadge;
  final bool gles3Supported;
  final bool gles2Supported;
  final String detail;

  factory GfxCapabilitiesDto.empty() {
    return const GfxCapabilitiesDto(
      glesVersionLabel: 'GLES 3.0 / 2.0',
      vulkanSupported: false,
      vulkanVersionLabel: 'No disponible',
      vulkanApiVersion: 0,
      activeBackend: 'gles3',
      activeBackendBadge: 'GLES 3.0',
      gles3Supported: true,
      gles2Supported: true,
      detail: '',
    );
  }

  factory GfxCapabilitiesDto.fromJson(Map<String, dynamic> json) {
    return GfxCapabilitiesDto(
      glesVersionLabel: (json['glesVersionLabel'] as String?) ?? 'GLES 3.0 / 2.0',
      vulkanSupported: (json['vulkanSupported'] as bool?) ?? false,
      vulkanVersionLabel: (json['vulkanVersionLabel'] as String?) ?? 'No disponible',
      vulkanApiVersion: (json['vulkanApiVersion'] as num?)?.toInt() ?? 0,
      activeBackend: (json['activeBackend'] as String?) ?? 'gles3',
      activeBackendBadge: (json['activeBackendBadge'] as String?) ?? 'GLES 3.0',
      gles3Supported: (json['gles3Supported'] as bool?) ?? true,
      gles2Supported: (json['gles2Supported'] as bool?) ?? true,
      detail: (json['detail'] as String?) ?? '',
    );
  }

  String get shortSummary {
    final vk = vulkanSupported
        ? ' + Vulkan ${vulkanVersionLabel == "No disponible" ? "1.1+" : vulkanVersionLabel}'
        : '';
    return '$activeBackendBadge · $glesVersionLabel$vk';
  }
}

class ProjectLoadingDto {
  const ProjectLoadingDto({
    required this.projectName,
    required this.phase,
    required this.progress,
  });

  final String projectName;
  final String phase;
  final double progress;

  factory ProjectLoadingDto.empty() {
    return const ProjectLoadingDto(
      projectName: 'FunkyAnvil Mod',
      phase: 'Preparando estudio...',
      progress: 0.0,
    );
  }

  factory ProjectLoadingDto.fromJson(Map<String, dynamic> json) {
    return ProjectLoadingDto(
      projectName: (json['projectName'] as String?) ?? 'FunkyAnvil Mod',
      phase: (json['phase'] as String?) ?? 'Preparando los archivos del proyecto...',
      progress: ((json['progress'] as num?)?.toDouble() ?? 0.0).clamp(0.0, 1.0),
    );
  }
}

class HotCompileDto {
  const HotCompileDto({
    required this.tierLabel,
    required this.active,
    required this.progress,
    required this.phase,
    required this.detail,
  });

  final String tierLabel;
  final bool active;
  final double progress;
  final String phase;
  final String detail;

  factory HotCompileDto.empty() {
    return const HotCompileDto(
      tierLabel: 'Equilibrado HD',
      active: false,
      progress: 0.0,
      phase: 'Preparando el escenario...',
      detail: '',
    );
  }

  factory HotCompileDto.fromJson(Map<String, dynamic> json) {
    return HotCompileDto(
      tierLabel: (json['tierLabel'] as String?) ?? 'Equilibrado HD',
      active: (json['active'] as bool?) ?? false,
      progress: ((json['progress'] as num?)?.toDouble() ?? 0.0).clamp(0.0, 1.0),
      phase: (json['phase'] as String?) ?? 'Optimizando recursos...',
      detail: (json['detail'] as String?) ?? '',
    );
  }
}

class EqBandAdjustmentDto {
  const EqBandAdjustmentDto({
    required this.freqHz,
    required this.gainDb,
  });

  final double freqHz;
  final double gainDb;

  factory EqBandAdjustmentDto.fromJson(Map<String, dynamic> json) {
    return EqBandAdjustmentDto(
      freqHz: (json['freqHz'] as num?)?.toDouble() ?? 0.0,
      gainDb: (json['gainDb'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class AudioAdaptReportDto {
  const AudioAdaptReportDto({
    required this.bypassed,
    required this.cacheReused,
    required this.route,
    required this.routeLabel,
    required this.manufacturer,
    required this.model,
    required this.effectiveSampleRate,
    required this.effectiveChannelCount,
    required this.isMonoSpeaker,
    required this.lowLatencyActive,
    required this.aaudioMatched,
    required this.aaudioDeviceId,
    required this.recommendedAudioOffsetMs,
    required this.hasSongAnalysis,
    required this.integratedLufs,
    required this.loudnessRangeLu,
    required this.subBass,
    required this.bass,
    required this.lowMid,
    required this.presence,
    required this.air,
    required this.hasDspPlan,
    required this.profileName,
    required this.highpassHz,
    required this.resampleNeeded,
    required this.targetSampleRate,
    required this.monoFoldEnabled,
    required this.stereoWidth,
    required this.crossfeedStrength,
    required this.limiterLookaheadMs,
    required this.ceilingDbtp,
    required this.highPrecisionF32Path,
    required this.eqBands,
  });

  final bool bypassed;
  final bool cacheReused;
  final String route;
  final String routeLabel;
  final String manufacturer;
  final String model;
  final int effectiveSampleRate;
  final int effectiveChannelCount;
  final bool isMonoSpeaker;
  final bool lowLatencyActive;
  final bool aaudioMatched;
  final int aaudioDeviceId;
  final double recommendedAudioOffsetMs;
  final bool hasSongAnalysis;
  final double integratedLufs;
  final double loudnessRangeLu;
  final double subBass;
  final double bass;
  final double lowMid;
  final double presence;
  final double air;
  final bool hasDspPlan;
  final String profileName;
  final double highpassHz;
  final bool resampleNeeded;
  final int targetSampleRate;
  final bool monoFoldEnabled;
  final double stereoWidth;
  final double crossfeedStrength;
  final double limiterLookaheadMs;
  final double ceilingDbtp;
  final bool highPrecisionF32Path;
  final List<EqBandAdjustmentDto> eqBands;

  factory AudioAdaptReportDto.fromJson(Map<String, dynamic> json) {
    final device = json['device'] as Map<String, dynamic>? ?? const {};
    final analysis = json['songAnalysis'] as Map<String, dynamic>?;
    final bands = analysis?['bands'] as Map<String, dynamic>? ?? const {};
    final plan = json['dspPlan'] as Map<String, dynamic>?;
    final rawEq = plan?['eqBands'] as List<dynamic>? ?? const [];

    return AudioAdaptReportDto(
      bypassed: (json['bypassed'] as bool?) ?? false,
      cacheReused: (json['cacheReused'] as bool?) ?? false,
      route: (device['route'] as String?) ?? 'builtin_speaker',
      routeLabel: (device['routeLabel'] as String?) ?? 'Altavoz del Teléfono',
      manufacturer: (device['manufacturer'] as String?) ?? 'Android',
      model: (device['model'] as String?) ?? 'Device',
      effectiveSampleRate: (device['effectiveSampleRate'] as num?)?.toInt() ?? 48000,
      effectiveChannelCount: (device['effectiveChannelCount'] as num?)?.toInt() ?? 2,
      isMonoSpeaker: (device['isMonoSpeaker'] as bool?) ?? false,
      lowLatencyActive: (device['lowLatencyActive'] as bool?) ?? false,
      aaudioMatched: (device['aaudioMatched'] as bool?) ?? false,
      aaudioDeviceId: (device['aaudioDeviceId'] as num?)?.toInt() ?? 0,
      recommendedAudioOffsetMs:
          (device['recommendedAudioOffsetMs'] as num?)?.toDouble() ?? 0.0,
      hasSongAnalysis: analysis != null,
      integratedLufs: (analysis?['integratedLufs'] as num?)?.toDouble() ?? -14.0,
      loudnessRangeLu: (analysis?['loudnessRangeLu'] as num?)?.toDouble() ?? 0.0,
      subBass: (bands['subBass'] as num?)?.toDouble() ?? 0.1,
      bass: (bands['bass'] as num?)?.toDouble() ?? 0.1,
      lowMid: (bands['lowMid'] as num?)?.toDouble() ?? 0.1,
      presence: (bands['presence'] as num?)?.toDouble() ?? 0.1,
      air: (bands['air'] as num?)?.toDouble() ?? 0.1,
      hasDspPlan: plan != null,
      profileName: (plan?['profileName'] as String?) ?? 'Ajuste Aplicado',
      highpassHz: (plan?['highpassHz'] as num?)?.toDouble() ?? 30.0,
      resampleNeeded: (plan?['resampleNeeded'] as bool?) ?? false,
      targetSampleRate: (plan?['targetSampleRate'] as num?)?.toInt() ?? 48000,
      monoFoldEnabled: (plan?['monoFoldEnabled'] as bool?) ?? false,
      stereoWidth: (plan?['stereoWidth'] as num?)?.toDouble() ?? 1.0,
      crossfeedStrength: (plan?['crossfeedStrength'] as num?)?.toDouble() ?? 0.0,
      limiterLookaheadMs: (plan?['limiterLookaheadMs'] as num?)?.toDouble() ?? 4.0,
      ceilingDbtp: (plan?['ceilingDbtp'] as num?)?.toDouble() ?? -1.0,
      highPrecisionF32Path: (plan?['highPrecisionF32Path'] as bool?) ?? false,
      eqBands: rawEq
          .whereType<Map<String, dynamic>>()
          .map(EqBandAdjustmentDto.fromJson)
          .toList(growable: false),
    );
  }
}

class AudioAdaptDto {
  const AudioAdaptDto({
    required this.active,
    required this.progress,
    required this.phase,
    required this.detail,
    required this.report,
  });

  final bool active;
  final double progress;
  final String phase;
  final String detail;
  final AudioAdaptReportDto? report;

  factory AudioAdaptDto.empty() {
    return const AudioAdaptDto(
      active: false,
      progress: 0.0,
      phase: 'Calibrando el sonido...',
      detail: '',
      report: null,
    );
  }

  factory AudioAdaptDto.fromJson(Map<String, dynamic> json) {
    final rawReport = json['report'];
    return AudioAdaptDto(
      active: (json['active'] as bool?) ?? false,
      progress: ((json['progress'] as num?)?.toDouble() ?? 0.0).clamp(0.0, 1.0),
      phase: (json['phase'] as String?) ?? 'Optimizando el sonido para tu salida de audio...',
      detail: (json['detail'] as String?) ?? '',
      report: rawReport is Map<String, dynamic>
          ? AudioAdaptReportDto.fromJson(rawReport)
          : null,
    );
  }
}

class StudioProjectPayload {
  const StudioProjectPayload({
    required this.activeRoute,
    required this.appVersion,
    required this.isLobbyMode,
    required this.id,
    required this.name,
    required this.author,
    required this.weekName,
    required this.activeSongIndex,
    required this.activeSceneIndex,
    required this.devApiVersion,
    required this.currentDevApiVersion,
    required this.devApiLabel,
    required this.downscroll,
    required this.controlMode,
    required this.audioOffsetMs,
    required this.preferredRenderBackend,
    required this.audioAdaptEnabled,
    required this.stageEntityCount,
    required this.enabledScriptCount,
    required this.totalScriptCount,
    required this.isPreviewPlaying,
    required this.songs,
    required this.scenes,
    required this.audioTracks,
    required this.projects,
    required this.gfxCapabilities,
    required this.projectLoading,
    required this.hotCompile,
    required this.audioAdapt,
    required this.chart,
    required this.dialogue,
    required this.videos,
    required this.stageCamera,
    required this.stageEntities,
    required this.statusMessage,
    this.activePopup,
    this.changelogDialog,
    this.countdownDialog,
    this.characterIconsDialog,
    this.arrowSkinDialog,
  });

  final String activeRoute;
  final String appVersion;
  final bool isLobbyMode;
  final String id;
  final String name;
  final String author;
  final String weekName;
  final int activeSongIndex;
  final int activeSceneIndex;
  final int devApiVersion;
  final int currentDevApiVersion;
  final String devApiLabel;
  final bool downscroll;
  final String controlMode;
  final double audioOffsetMs;
  final String preferredRenderBackend;
  final bool audioAdaptEnabled;
  final int stageEntityCount;
  final int enabledScriptCount;
  final int totalScriptCount;
  final bool isPreviewPlaying;
  final List<WeekSongSummary> songs;
  final List<SongSceneSummary> scenes;
  final List<StudioAudioTrack> audioTracks;
  final List<StudioProjectSummary> projects;
  final GfxCapabilitiesDto gfxCapabilities;
  final ProjectLoadingDto projectLoading;
  final HotCompileDto hotCompile;
  final AudioAdaptDto audioAdapt;
  final ChartSnapshotDto chart;
  final DialogueConfigDto dialogue;
  final ProjectVideosSummaryDto videos;
  final StageCameraSummaryDto stageCamera;
  final List<StageEntitySummaryDto> stageEntities;
  final String? statusMessage;
  final String? activePopup;
  final ChangelogDialogDto? changelogDialog;
  final CountdownDialogDto? countdownDialog;
  final CharacterIconsDialogDto? characterIconsDialog;
  final ArrowSkinDialogDto? arrowSkinDialog;

  factory StudioProjectPayload.empty() {
    return StudioProjectPayload(
      activeRoute: 'audio',
      appVersion: '1.1.0',
      isLobbyMode: false,
      id: '',
      name: 'FunkyAnvil Mod',
      author: 'Creador',
      weekName: 'Semana 1',
      activeSongIndex: 0,
      activeSceneIndex: 0,
      devApiVersion: 3,
      currentDevApiVersion: 3,
      devApiLabel: 'v3 · Semanas, Escenas y Eventos',
      downscroll: false,
      controlMode: 'tap_arrows',
      audioOffsetMs: 0.0,
      preferredRenderBackend: 'gles3',
      audioAdaptEnabled: true,
      stageEntityCount: 0,
      enabledScriptCount: 0,
      totalScriptCount: 0,
      isPreviewPlaying: false,
      songs: const [],
      scenes: const [],
      audioTracks: const [],
      projects: const [],
      gfxCapabilities: GfxCapabilitiesDto.empty(),
      projectLoading: ProjectLoadingDto.empty(),
      hotCompile: HotCompileDto.empty(),
      audioAdapt: AudioAdaptDto.empty(),
      chart: ChartSnapshotDto.empty(),
      dialogue: DialogueConfigDto.empty(),
      videos: ProjectVideosSummaryDto.empty(),
      stageCamera: StageCameraSummaryDto.empty(),
      stageEntities: const [],
      statusMessage: null,
    );
  }

  WeekSongSummary? get activeSong {
    if (songs.isEmpty) return null;
    if (activeSongIndex >= 0 && activeSongIndex < songs.length) {
      return songs[activeSongIndex];
    }
    return songs.first;
  }

  SongSceneSummary? get activeScene {
    if (scenes.isEmpty) return null;
    if (activeSceneIndex >= 0 && activeSceneIndex < scenes.length) {
      return scenes[activeSceneIndex];
    }
    return scenes.first;
  }

  static StudioProjectPayload fromEnvelopeJson(String rawJson) {
    if (rawJson.trim().isEmpty) {
      return StudioProjectPayload.empty();
    }
    final decoded = jsonDecode(rawJson) as Map<String, dynamic>;
    final snap = decoded['snapshot'] is Map<String, dynamic>
        ? decoded['snapshot'] as Map<String, dynamic>
        : decoded;
    final rawSongs = snap['songs'] as List<dynamic>? ?? const [];
    final rawScenes = snap['scenes'] as List<dynamic>? ?? const [];
    final rawTracks = snap['audioTracks'] as List<dynamic>? ?? const [];
    final rawProjects = decoded['projects'] as List<dynamic>? ?? const [];
    final rawGfx = decoded['gfxCapabilities'] as Map<String, dynamic>?;
    final rawProjLoad = decoded['projectLoading'] as Map<String, dynamic>?;
    final rawHotCompile = decoded['hotCompile'] as Map<String, dynamic>?;
    final rawAudioAdapt = decoded['audioAdapt'] as Map<String, dynamic>?;
    final rawChart = snap['chart'] as Map<String, dynamic>?;
    final rawDialogue = snap['dialogue'] as Map<String, dynamic>?;
    final rawVideos = snap['videos'] as Map<String, dynamic>?;
    final rawStageCamera = snap['stageCamera'] as Map<String, dynamic>?;
    final rawEntities = snap['stageEntities'] as List<dynamic>? ?? const [];
    final rawChangelog = decoded['changelogDialog'] as Map<String, dynamic>?;
    final rawCountdown = decoded['countdownDialog'] as Map<String, dynamic>?;
    final rawCharIcons = decoded['characterIconsDialog'] as Map<String, dynamic>?;
    final rawArrowSkin = decoded['arrowSkinDialog'] as Map<String, dynamic>?;

    return StudioProjectPayload(
      activeRoute: (decoded['activeRoute'] as String?) ?? 'audio',
      appVersion: (decoded['appVersion'] as String?) ?? '1.1.0',
      isLobbyMode: (decoded['isLobbyMode'] as bool?) ?? false,
      id: (snap['id'] as String?) ?? '',
      name: (snap['name'] as String?) ?? 'Mod',
      author: (snap['author'] as String?) ?? 'Creador',
      weekName: (snap['weekName'] as String?) ?? (snap['name'] as String? ?? 'Semana 1'),
      activeSongIndex: (snap['activeSongIndex'] as num?)?.toInt() ?? 0,
      activeSceneIndex: (snap['activeSceneIndex'] as num?)?.toInt() ?? 0,
      devApiVersion: (snap['devApiVersion'] as num?)?.toInt() ?? 3,
      currentDevApiVersion: (snap['currentDevApiVersion'] as num?)?.toInt() ?? 3,
      devApiLabel: (snap['devApiLabel'] as String?) ?? 'v3',
      downscroll: (snap['downscroll'] as bool?) ?? false,
      controlMode: (snap['controlMode'] as String?) ?? 'tap_arrows',
      audioOffsetMs: (snap['audioOffsetMs'] as num?)?.toDouble() ?? 0.0,
      preferredRenderBackend: (snap['preferredRenderBackend'] as String?) ?? 'gles3',
      audioAdaptEnabled: (snap['audioAdaptEnabled'] as bool?) ?? true,
      stageEntityCount: (snap['stageEntityCount'] as num?)?.toInt() ?? rawEntities.length,
      enabledScriptCount: (snap['enabledScriptCount'] as num?)?.toInt() ?? 0,
      totalScriptCount: (snap['totalScriptCount'] as num?)?.toInt() ?? 0,
      isPreviewPlaying: (decoded['isPreviewPlaying'] as bool?) ?? false,
      songs: rawSongs
          .whereType<Map<String, dynamic>>()
          .map(WeekSongSummary.fromJson)
          .toList(growable: false),
      scenes: rawScenes
          .whereType<Map<String, dynamic>>()
          .map(SongSceneSummary.fromJson)
          .toList(growable: false),
      audioTracks: rawTracks
          .whereType<Map<String, dynamic>>()
          .map(StudioAudioTrack.fromJson)
          .toList(growable: false),
      projects: rawProjects
          .whereType<Map<String, dynamic>>()
          .map(StudioProjectSummary.fromJson)
          .toList(growable: false),
      gfxCapabilities: rawGfx != null
          ? GfxCapabilitiesDto.fromJson(rawGfx)
          : GfxCapabilitiesDto.empty(),
      projectLoading: rawProjLoad != null
          ? ProjectLoadingDto.fromJson(rawProjLoad)
          : ProjectLoadingDto.empty(),
      hotCompile: rawHotCompile != null
          ? HotCompileDto.fromJson(rawHotCompile)
          : HotCompileDto.empty(),
      audioAdapt: rawAudioAdapt != null
          ? AudioAdaptDto.fromJson(rawAudioAdapt)
          : AudioAdaptDto.empty(),
      chart: rawChart != null
          ? ChartSnapshotDto.fromJson(rawChart)
          : ChartSnapshotDto.empty(),
      dialogue: rawDialogue != null
          ? DialogueConfigDto.fromJson(rawDialogue)
          : DialogueConfigDto.empty(),
      videos: rawVideos != null
          ? ProjectVideosSummaryDto.fromJson(rawVideos)
          : ProjectVideosSummaryDto.empty(),
      stageCamera: rawStageCamera != null
          ? StageCameraSummaryDto.fromJson(rawStageCamera)
          : StageCameraSummaryDto.empty(),
      stageEntities: rawEntities
          .whereType<Map<String, dynamic>>()
          .map(StageEntitySummaryDto.fromJson)
          .toList(growable: false),
      statusMessage: decoded['statusMessage'] as String?,
      activePopup: decoded['activePopup'] as String?,
      changelogDialog: rawChangelog != null
          ? ChangelogDialogDto.fromJson(rawChangelog)
          : null,
      countdownDialog: rawCountdown != null
          ? CountdownDialogDto.fromJson(rawCountdown)
          : null,
      characterIconsDialog: rawCharIcons != null
          ? CharacterIconsDialogDto.fromJson(rawCharIcons)
          : null,
      arrowSkinDialog: rawArrowSkin != null
          ? ArrowSkinDialogDto.fromJson(rawArrowSkin)
          : null,
    );
  }
}
