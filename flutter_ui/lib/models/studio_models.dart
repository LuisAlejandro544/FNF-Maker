// Archivo: flutter_ui/lib/models/studio_models.dart
// Propósito: Modelos Dart inmutables (`StudioAudioTrack`, `WeekSongSummary`, `SongSceneSummary`,
// `StudioProjectPayload`) sincronizados con el JSON emitido por `EngineSession::build_snapshot()` en Rust.

import 'dart:convert';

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

class StudioProjectPayload {
  const StudioProjectPayload({
    required this.id,
    required this.name,
    required this.weekName,
    required this.activeSongIndex,
    required this.activeSceneIndex,
    required this.audioAdaptEnabled,
    required this.isPreviewPlaying,
    required this.songs,
    required this.scenes,
    required this.audioTracks,
    required this.statusMessage,
  });

  final String id;
  final String name;
  final String weekName;
  final int activeSongIndex;
  final int activeSceneIndex;
  final bool audioAdaptEnabled;
  final bool isPreviewPlaying;
  final List<WeekSongSummary> songs;
  final List<SongSceneSummary> scenes;
  final List<StudioAudioTrack> audioTracks;
  final String? statusMessage;

  factory StudioProjectPayload.empty() {
    return const StudioProjectPayload(
      id: '',
      name: 'FunkyAnvil Mod',
      weekName: 'Semana 1',
      activeSongIndex: 0,
      activeSceneIndex: 0,
      audioAdaptEnabled: true,
      isPreviewPlaying: false,
      songs: [],
      scenes: [],
      audioTracks: [],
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

    return StudioProjectPayload(
      id: (snap['id'] as String?) ?? '',
      name: (snap['name'] as String?) ?? 'Mod',
      weekName: (snap['weekName'] as String?) ?? (snap['name'] as String? ?? 'Semana 1'),
      activeSongIndex: (snap['activeSongIndex'] as num?)?.toInt() ?? 0,
      activeSceneIndex: (snap['activeSceneIndex'] as num?)?.toInt() ?? 0,
      audioAdaptEnabled: (snap['audioAdaptEnabled'] as bool?) ?? true,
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
      statusMessage: decoded['statusMessage'] as String?,
    );
  }
}
