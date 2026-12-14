// Archivo: flutter_ui/lib/bridge/studio_bridge.dart
// Propósito: Canal bidireccional `MethodChannel("com.funkyanvil.mobile/studio")` entre
// la interfaz Flutter y el host Android (`StudioFlutterHost.kt` -> `StudioViewModel` -> Rust).
// Expone comandos tanto del estudio de Audio/Semanas/Escenas como de Proyectos y Changelog.

import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import '../models/studio_models.dart';

class StudioBridge extends ChangeNotifier {
  StudioBridge({MethodChannel? channel})
      : _channel = channel ?? const MethodChannel('com.funkyanvil.mobile/studio') {
    _channel.setMethodCallHandler(_handleHostCall);
  }

  final MethodChannel _channel;

  StudioProjectPayload _payload = StudioProjectPayload.empty();
  bool _loading = true;
  String? _lastError;

  StudioProjectPayload get payload => _payload;
  bool get loading => _loading;
  String? get lastError => _lastError;

  Future<void> initAndFetch() async {
    try {
      final raw = await _channel.invokeMethod<String>('getInitialSnapshot');
      if (raw != null && raw.isNotEmpty) {
        _payload = StudioProjectPayload.fromEnvelopeJson(raw);
      }
      _lastError = null;
    } catch (e) {
      _lastError = e.toString();
    } finally {
      _loading = false;
      notifyListeners();
    }
  }

  Future<dynamic> _handleHostCall(MethodCall call) async {
    if (call.method == 'pushSnapshot') {
      final raw = call.arguments as String?;
      if (raw != null && raw.isNotEmpty) {
        _payload = StudioProjectPayload.fromEnvelopeJson(raw);
        _loading = false;
        _lastError = null;
        notifyListeners();
      }
    }
    return null;
  }

  Future<void> _invokeAndApply(String method, [Map<String, dynamic>? args]) async {
    try {
      final raw = await _channel.invokeMethod<String>(method, args);
      if (raw != null && raw.isNotEmpty) {
        _payload = StudioProjectPayload.fromEnvelopeJson(raw);
        _lastError = null;
        notifyListeners();
      }
    } catch (e) {
      _lastError = e.toString();
      notifyListeners();
    }
  }

  // --- Audio / Semanas / Escenas ---

  Future<void> pickAudioForTrack(int slotIndex) =>
      _invokeAndApply('pickAudioForTrack', {'slotIndex': slotIndex});

  Future<void> setTrackConfig({
    required int slotIndex,
    required double gain,
    required bool muted,
    required bool duckOnMiss,
  }) =>
      _invokeAndApply('setTrackConfig', {
        'slotIndex': slotIndex,
        'gain': gain,
        'muted': muted,
        'duckOnMiss': duckOnMiss,
      });

  Future<void> clearTrack(int slotIndex) =>
      _invokeAndApply('clearTrack', {'slotIndex': slotIndex});

  Future<void> toggleAudioAdapt(bool enabled) =>
      _invokeAndApply('setAudioAdaptEnabled', {'enabled': enabled});

  Future<void> togglePreviewMix() => _invokeAndApply('togglePreviewMix');

  Future<void> applyVocesSplit() => _invokeAndApply('applyVocesPreset');

  Future<void> renameWeek(String weekName) =>
      _invokeAndApply('renameWeek', {'weekName': weekName});

  Future<void> addWeekSong({
    required String title,
    required bool copyStageFromActive,
  }) =>
      _invokeAndApply('addWeekSong', {
        'title': title,
        'copyStageFromActive': copyStageFromActive,
      });

  Future<void> selectWeekSong(int songIndex) =>
      _invokeAndApply('selectWeekSong', {'songIndex': songIndex});

  Future<void> renameWeekSong(int songIndex, String newTitle) =>
      _invokeAndApply('renameWeekSong', {
        'songIndex': songIndex,
        'newTitle': newTitle,
      });

  Future<void> moveWeekSong(int fromIndex, int toIndex) =>
      _invokeAndApply('moveWeekSong', {
        'fromIndex': fromIndex,
        'toIndex': toIndex,
      });

  Future<void> deleteWeekSong(int songIndex) =>
      _invokeAndApply('deleteWeekSong', {'songIndex': songIndex});

  Future<void> addSongScene({
    required String name,
    required int copyFromIndex,
  }) =>
      _invokeAndApply('addSongScene', {
        'name': name,
        'copyFromIndex': copyFromIndex,
      });

  Future<void> selectSongScene(int sceneIndex) =>
      _invokeAndApply('selectSongScene', {'sceneIndex': sceneIndex});

  Future<void> renameSongScene(int sceneIndex, String newName) =>
      _invokeAndApply('renameSongScene', {
        'sceneIndex': sceneIndex,
        'newName': newName,
      });

  Future<void> deleteSongScene(int sceneIndex) =>
      _invokeAndApply('deleteSongScene', {'sceneIndex': sceneIndex});

  Future<void> openChartForActiveSong() =>
      _invokeAndApply('navigateToScreen', {'screen': 'chart'});

  Future<void> openStageForScene(int sceneIndex) => _invokeAndApply(
      'openStageForScene', {'sceneIndex': sceneIndex});

  Future<void> playActiveSong() => _invokeAndApply('playActiveSong');

  Future<void> playWholeWeek() => _invokeAndApply('playWholeWeek');

  // --- Proyectos / Lobby / Changelog ---

  Future<void> createProject({required String name, required String author}) =>
      _invokeAndApply('createProject', {'name': name, 'author': author});

  Future<void> openProject(String projectId) =>
      _invokeAndApply('openProject', {'projectId': projectId});

  Future<void> exportProjectMod(String projectId, String projectName) =>
      _invokeAndApply('exportProjectMod', {
        'projectId': projectId,
        'projectName': projectName,
      });

  Future<void> duplicateProject(String projectId) =>
      _invokeAndApply('duplicateProject', {'projectId': projectId});

  Future<void> deleteProject(String projectId) =>
      _invokeAndApply('deleteProject', {'projectId': projectId});

  Future<void> importModPackage() => _invokeAndApply('importModPackage');

  Future<void> returnToLobby() => _invokeAndApply('returnToLobby');

  Future<void> openChangelog() => _invokeAndApply('openChangelog');
}
