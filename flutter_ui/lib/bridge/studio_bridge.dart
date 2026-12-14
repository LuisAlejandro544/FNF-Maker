// Archivo: flutter_ui/lib/bridge/studio_bridge.dart
// Propósito: Canal bidireccional `MethodChannel("com.funkyanvil.mobile/studio")` entre
// la interfaz Flutter y el host Android (`StudioFlutterHost.kt` -> `StudioViewModel` -> Rust).
// Expone comandos de Inicio (Hub), Editor de Chart (incl. hilo a 60 Hz mediante ValueNotifier),
// Diálogos Previos/Retratos, Audio/Semanas/Escenas, Proyectos/Lobby y Changelog.

import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import '../models/chart_timeline_models.dart';
import '../models/studio_models.dart';

class StudioBridge extends ChangeNotifier {
  StudioBridge({MethodChannel? channel})
      : _channel = channel ?? const MethodChannel('com.funkyanvil.mobile/studio') {
    _channel.setMethodCallHandler(_handleHostCall);
  }

  final MethodChannel _channel;
  final ValueNotifier<ChartPlayheadSnapshot> chartPlayheadNotifier =
      ValueNotifier<ChartPlayheadSnapshot>(ChartPlayheadSnapshot.zero);

  StudioProjectPayload _payload = StudioProjectPayload.empty();
  bool _loading = true;
  String? _lastError;

  StudioProjectPayload get payload => _payload;
  bool get loading => _loading;
  String? get lastError => _lastError;

  @override
  void dispose() {
    chartPlayheadNotifier.dispose();
    super.dispose();
  }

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
    } else if (call.method == 'pushChartPlayhead') {
      final args = call.arguments;
      if (args is Map) {
        final posMs = (args['posMs'] as num?)?.toDouble() ?? 0.0;
        final durationMs = (args['durationMs'] as num?)?.toDouble() ?? 0.0;
        final isPlaying = (args['isPlaying'] as bool?) ?? false;
        chartPlayheadNotifier.value = ChartPlayheadSnapshot(
          posMs: posMs < 0.0 ? 0.0 : posMs,
          durationMs: durationMs < 0.0 ? 0.0 : durationMs,
          isPlaying: isPlaying,
        );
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

  // --- Inicio / Hub ---

  Future<void> updateProjectMeta({
    required String name,
    required String author,
    required bool downscroll,
    required String controlMode,
    required double audioOffsetMs,
    required double scrollSpeed,
  }) =>
      _invokeAndApply('updateProjectMeta', {
        'name': name,
        'author': author,
        'downscroll': downscroll,
        'controlMode': controlMode,
        'audioOffsetMs': audioOffsetMs,
        'scrollSpeed': scrollSpeed,
      });

  Future<void> setPreferredRenderBackend(String backendKey) =>
      _invokeAndApply('setPreferredRenderBackend', {'backendKey': backendKey});

  Future<void> navigateToScreen(String screen) =>
      _invokeAndApply('navigateToScreen', {'screen': screen});

  Future<void> openDevApiDialog() => _invokeAndApply('openDevApiDialog');

  Future<void> openArrowSkinDialog() => _invokeAndApply('openArrowSkinDialog');

  // --- Editor de Chart ---

  Future<void> importChart() => _invokeAndApply('importChart');

  Future<void> exportChartJson() => _invokeAndApply('exportChartJson');

  Future<void> openChartDetailsDialog() => _invokeAndApply('openChartDetailsDialog');

  Future<void> openChartStepCueDialog(int globalStepIndex) =>
      _invokeAndApply('openChartStepCueDialog', {'globalStepIndex': globalStepIndex});

  Future<void> openVideosDialog(int initialTab) =>
      _invokeAndApply('openVideosDialog', {'initialTab': initialTab});

  Future<void> openStageEventsScript() => _invokeAndApply('openStageEventsScript');

  Future<void> restoreDemoChart() => _invokeAndApply('restoreDemoChart');

  Future<void> setChartBpm(double bpm) => _invokeAndApply('setChartBpm', {'bpm': bpm});

  Future<void> addChartSection({required bool mustHit}) =>
      _invokeAndApply('addChartSection', {'mustHit': mustHit});

  Future<void> toggleSectionMustHit(int secIndex) =>
      _invokeAndApply('toggleSectionMustHit', {'secIndex': secIndex});

  Future<void> setSectionCameraSlot(int secIndex, int? cameraSlot) =>
      _invokeAndApply('setSectionCameraSlot', {
        'secIndex': secIndex,
        'cameraSlot': cameraSlot,
      });

  Future<void> toggleChartNote({
    required int secIndex,
    required int stepInSec,
    required int col0To7,
    required int sustainSteps,
    required String noteType,
  }) =>
      _invokeAndApply('toggleChartNote', {
        'secIndex': secIndex,
        'stepInSec': stepInSec,
        'col0To7': col0To7,
        'sustainSteps': sustainSteps,
        'noteType': noteType,
      });

  Future<void> setAudioPreviewTransport({
    required bool play,
    double seekMs = -1.0,
  }) =>
      _invokeAndApply('setAudioPreviewTransport', {
        'play': play,
        'seekMs': seekMs,
      });

  // --- Diálogos Previos y Retratos ---

  Future<void> setDialogueSettings({
    required bool enabled,
    required bool skipAllowed,
    required String boxStyle,
  }) =>
      _invokeAndApply('setDialogueSettings', {
        'enabled': enabled,
        'skipAllowed': skipAllowed,
        'boxStyle': boxStyle,
      });

  Future<void> upsertDialogueLine({
    required int index,
    required String speaker,
    required String displayName,
    required String side,
    required String text,
    required String expression,
    required String boxState,
    required double speed,
    required String sound,
    required String portraitEntityId,
  }) =>
      _invokeAndApply('upsertDialogueLine', {
        'index': index,
        'speaker': speaker,
        'displayName': displayName,
        'side': side,
        'text': text,
        'expression': expression,
        'boxState': boxState,
        'speed': speed,
        'sound': sound,
        'portraitEntityId': portraitEntityId,
      });

  Future<void> removeDialogueLine(int index) =>
      _invokeAndApply('removeDialogueLine', {'index': index});

  Future<void> moveDialogueLine(int fromIndex, int toIndex) =>
      _invokeAndApply('moveDialogueLine', {
        'fromIndex': fromIndex,
        'toIndex': toIndex,
      });

  Future<void> clearDialogue() => _invokeAndApply('clearDialogue');

  Future<void> removeDialoguePortrait(String portraitId) =>
      _invokeAndApply('removeDialoguePortrait', {'portraitId': portraitId});

  Future<void> importDialogue() => _invokeAndApply('importDialogue');

  Future<void> exportDialogueJson() => _invokeAndApply('exportDialogueJson');

  Future<void> importDialoguePortraitConfig(String portraitId) =>
      _invokeAndApply('importDialoguePortraitConfig', {'portraitId': portraitId});

  Future<void> importDialoguePortraitPng(String portraitId) =>
      _invokeAndApply('importDialoguePortraitPng', {'portraitId': portraitId});

  Future<void> importDialoguePortraitXml(String portraitId) =>
      _invokeAndApply('importDialoguePortraitXml', {'portraitId': portraitId});

  Future<void> importDialogueBubbleConfig() =>
      _invokeAndApply('importDialogueBubbleConfig');

  Future<void> importDialogueBubblePng() =>
      _invokeAndApply('importDialogueBubblePng');

  Future<void> importDialogueBubbleXml() =>
      _invokeAndApply('importDialogueBubbleXml');

  Future<void> clearDialogueBubble() =>
      _invokeAndApply('clearDialogueBubble');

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
    String? targetScreen,
  }) =>
      _invokeAndApply('addWeekSong', {
        'title': title,
        'copyStageFromActive': copyStageFromActive,
        if (targetScreen != null) 'targetScreen': targetScreen,
      });

  Future<void> selectWeekSong(int songIndex, {String? targetScreen}) =>
      _invokeAndApply('selectWeekSong', {
        'songIndex': songIndex,
        if (targetScreen != null) 'targetScreen': targetScreen,
      });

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

  Future<void> openStageForScene(int sceneIndex) =>
      _invokeAndApply('openStageForScene', {'sceneIndex': sceneIndex});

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

  Future<void> dismissChangelogDialog() =>
      _invokeAndApply('dismissChangelogDialog');

  Future<void> checkForAppUpdatesNow() =>
      _invokeAndApply('checkForAppUpdatesNow');

  // --- Cuenta Regresiva (2 · 1 · ¡YA!) ---

  Future<void> importCountdownImage(int slot) =>
      _invokeAndApply('importCountdownImage', {'slot': slot});

  Future<void> importCountdownXml(int slot) =>
      _invokeAndApply('importCountdownXml', {'slot': slot});

  Future<void> importCountdownAudio(int slot) =>
      _invokeAndApply('importCountdownAudio', {'slot': slot});

  Future<void> clearCountdownSprite(int slot) =>
      _invokeAndApply('clearCountdownSprite', {'slot': slot});

  Future<void> clearCountdownAudio(int slot) =>
      _invokeAndApply('clearCountdownAudio', {'slot': slot});

  Future<void> previewCountdownAudio(int slot) =>
      _invokeAndApply('previewCountdownAudio', {'slot': slot});

  Future<void> restoreDefaultCountdownAssets() =>
      _invokeAndApply('restoreDefaultCountdownAssets');

  Future<void> dismissCountdownAssetsDialog() =>
      _invokeAndApply('dismissCountdownAssetsDialog');

  // --- Íconos de Personajes y Barra de Vida ---

  Future<void> importHealthBarFile() => _invokeAndApply('importHealthBarFile');

  Future<void> restoreDefaultHealthBar() =>
      _invokeAndApply('restoreDefaultHealthBar');

  Future<void> setHealthBarColorOverrides({
    required String opponentHex,
    required String playerHex,
  }) =>
      _invokeAndApply('setHealthBarColorOverrides', {
        'opponentHex': opponentHex,
        'playerHex': playerHex,
      });

  Future<void> setEntityHealthBarColor({
    required String entityId,
    required String colorHex,
  }) =>
      _invokeAndApply('setEntityHealthBarColor', {
        'entityId': entityId,
        'colorHex': colorHex,
      });

  Future<void> importCharacterIconSlot({
    required String entityId,
    required int slot,
  }) =>
      _invokeAndApply('importCharacterIconSlot', {
        'entityId': entityId,
        'slot': slot,
      });

  Future<void> clearCharacterIcons(String entityId) =>
      _invokeAndApply('clearCharacterIcons', {'entityId': entityId});

  Future<void> importIconSheetPng() => _invokeAndApply('importIconSheetPng');

  Future<void> importIconSheetXml() => _invokeAndApply('importIconSheetXml');

  Future<void> sliceIconSheet({required int cols, required int rows}) =>
      _invokeAndApply('sliceIconSheet', {'cols': cols, 'rows': rows});

  Future<void> assignSlicedIcon({
    required String entityId,
    required int slot,
    required String filePath,
  }) =>
      _invokeAndApply('assignSlicedIcon', {
        'entityId': entityId,
        'slot': slot,
        'filePath': filePath,
      });

  Future<void> clearIconSheetState() => _invokeAndApply('clearIconSheetState');

  Future<void> dismissCharacterIconsDialog() =>
      _invokeAndApply('dismissCharacterIconsDialog');

  // --- Skin de Flechas y Note Splashes ---

  Future<void> importArrowSvg(int direction) =>
      _invokeAndApply('importArrowSvg', {'direction': direction});

  Future<void> importArrowAtlasPng() => _invokeAndApply('importArrowAtlasPng');

  Future<void> importArrowAtlasXml() => _invokeAndApply('importArrowAtlasXml');

  Future<void> clearStagedArrowAtlas() =>
      _invokeAndApply('clearStagedArrowAtlas');

  Future<void> restoreDefaultArrowSvg() =>
      _invokeAndApply('restoreDefaultArrowSvg');

  Future<void> importNoteSplashImage() =>
      _invokeAndApply('importNoteSplashImage');

  Future<void> importNoteSplashAtlas() =>
      _invokeAndApply('importNoteSplashAtlas');

  Future<void> importNoteSplashSpritemap() =>
      _invokeAndApply('importNoteSplashSpritemap');

  Future<void> importNoteSplashConfig() =>
      _invokeAndApply('importNoteSplashConfig');

  Future<void> applyNoteSplashImport() =>
      _invokeAndApply('applyNoteSplashImport');

  Future<void> clearStagedNoteSplash() =>
      _invokeAndApply('clearStagedNoteSplash');

  Future<void> updateNoteSplashSettings({
    required bool enabled,
    required double fps,
    required double scale,
    required double alpha,
    required double offsetX,
    required double offsetY,
    required bool tintByLane,
    required bool antialiasing,
  }) =>
      _invokeAndApply('updateNoteSplashSettings', {
        'enabled': enabled,
        'fps': fps,
        'scale': scale,
        'alpha': alpha,
        'offsetX': offsetX,
        'offsetY': offsetY,
        'tintByLane': tintByLane,
        'antialiasing': antialiasing,
      });

  Future<void> clearNoteSplash() => _invokeAndApply('clearNoteSplash');

  Future<void> dismissArrowSkinDialog() =>
      _invokeAndApply('dismissArrowSkinDialog');

  Future<void> dismissActivePopup(String? activePopup) => switch (activePopup) {
        'changelog' => dismissChangelogDialog(),
        'countdown' => dismissCountdownAssetsDialog(),
        'character_icons' => dismissCharacterIconsDialog(),
        'arrow_skin' => dismissArrowSkinDialog(),
        _ => Future<void>.value(),
      };
}
