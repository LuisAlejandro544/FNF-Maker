// Archivo: flutter_ui/test/studio_models_test.dart
// Propósito: Pruebas unitarias y de widgets en Dart (`flutter test`) para validar
// el parseo JSON del envelope del estudio (Audio, Semanas, Escenas, Proyectos/Lobby,
// Vulkan 1.1+ / GPU, Carga Inicial, Carga de Proyecto, HotCompile y AudioAdapt)
// y el despacho de pantallas e interacciones `MethodChannel` en `FunkyAnvilFlutterApp`.

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:funkyanvil_studio_ui/bridge/studio_bridge.dart';
import 'package:funkyanvil_studio_ui/main.dart';
import 'package:funkyanvil_studio_ui/models/chart_timeline_models.dart';
import 'package:funkyanvil_studio_ui/models/studio_models.dart';
import 'package:funkyanvil_studio_ui/widgets/dialogue/dialogue_bubble_dialog.dart';
import 'package:funkyanvil_studio_ui/widgets/dialogue/dialogue_editor_dialog.dart';
import 'package:funkyanvil_studio_ui/widgets/forge_anvil_visual.dart';

void main() {
  test('StudioProjectPayload parsea correctamente Semana, Canciones, Escenas y Pistas', () {
    const sampleJson = '''
    {
      "activeRoute": "audio",
      "appVersion": "1.1.0",
      "isLobbyMode": false,
      "isPreviewPlaying": true,
      "statusMessage": "Ok",
      "snapshot": {
        "id": "proj_1",
        "name": "Mod Neón",
        "weekName": "Semana Neón",
        "activeSongIndex": 1,
        "activeSceneIndex": 0,
        "audioAdaptEnabled": true,
        "songs": [
          {
            "index": 0,
            "id": "song_1",
            "title": "Calentamiento",
            "bpm": 120.0,
            "speed": 1.8,
            "noteCount": 140,
            "trackCount": 2,
            "sceneCount": 1,
            "activeSceneIndex": 0,
            "durationMs": 95000.0,
            "isActive": false
          },
          {
            "index": 1,
            "id": "song_2",
            "title": "Duelo Final",
            "bpm": 168.0,
            "speed": 2.4,
            "noteCount": 320,
            "trackCount": 3,
            "sceneCount": 2,
            "activeSceneIndex": 0,
            "durationMs": 142000.0,
            "isActive": true
          }
        ],
        "scenes": [
          { "index": 0, "id": "scene_1", "name": "Escena 1", "entityCount": 4, "isActive": true },
          { "index": 1, "id": "scene_2", "name": "Fase Oscura", "entityCount": 2, "isActive": false }
        ],
        "audioTracks": [
          {
            "slotIndex": 0,
            "roleLabel": "Pista 1: Mix Único o Instrumental",
            "fileName": "Inst.ogg",
            "gain": 1.0,
            "muted": false,
            "duckOnPlayerMiss": false,
            "durationMs": 142000.0,
            "waveformPeaks": [0.4, 0.8, 0.6]
          }
        ]
      }
    }
    ''';

    final payload = StudioProjectPayload.fromEnvelopeJson(sampleJson);
    expect(payload.activeRoute, 'audio');
    expect(payload.appVersion, '1.1.0');
    expect(payload.weekName, 'Semana Neón');
    expect(payload.isPreviewPlaying, isTrue);
    expect(payload.songs.length, 2);
    expect(payload.activeSong?.title, 'Duelo Final');
    expect(payload.scenes.length, 2);
    expect(payload.scenes[1].name, 'Fase Oscura');
    expect(payload.audioTracks.single.fileName, 'Inst.ogg');
    expect(payload.audioTracks.single.hasFile, isTrue);
  });

  test('StudioProjectPayload parsea Proyectos, Vulkan 1.1+, Carga, HotCompile y AudioAdapt', () {
    const richJson = '''
    {
      "activeRoute": "audio_adapt",
      "appVersion": "1.1.0",
      "isLobbyMode": true,
      "projects": [
        {
          "id": "proj_1",
          "name": "Semana Cyber",
          "author": "Creador",
          "chartTitle": "Neon Beat",
          "bpm": 155.0,
          "noteCount": 420,
          "trackCount": 2,
          "songCount": 2,
          "entityCount": 5,
          "scriptCount": 3,
          "devApiVersion": 3,
          "currentDevApiVersion": 3,
          "updatedAtMs": 1730000000000,
          "isActive": true
        }
      ],
      "gfxCapabilities": {
        "glesVersionLabel": "GLES 3.2",
        "vulkanSupported": true,
        "vulkanVersionLabel": "Vulkan 1.3",
        "vulkanApiVersion": 4206592,
        "activeBackend": "vulkan",
        "activeBackendBadge": "Vulkan 1.1",
        "gles3Supported": true,
        "gles2Supported": true,
        "detail": "Driver nativo Vulkan 1.3"
      },
      "projectLoading": {
        "projectName": "Semana Cyber",
        "phase": "Decodificando spritesheets...",
        "progress": 0.68
      },
      "hotCompile": {
        "tierLabel": "Equilibrado HD",
        "active": true,
        "progress": 0.84,
        "phase": "Fusionando audio del estudio...",
        "detail": "3 sprites WebP optimizados"
      },
      "audioAdapt": {
        "active": true,
        "progress": 0.92,
        "phase": "Aplicando perfil IIR Biquad + Lookahead...",
        "detail": "Bluetooth A2DP · Sync +180 ms",
        "report": {
          "bypassed": false,
          "cacheReused": true,
          "device": {
            "route": "bluetooth_a2dp",
            "routeLabel": "Bluetooth A2DP",
            "manufacturer": "Android",
            "model": "TestPhone",
            "effectiveSampleRate": 48000,
            "effectiveChannelCount": 2,
            "isMonoSpeaker": false,
            "lowLatencyActive": false,
            "aaudioMatched": true,
            "aaudioDeviceId": 7,
            "recommendedAudioOffsetMs": 180.0
          },
          "songAnalysis": {
            "integratedLufs": -13.2,
            "loudnessRangeLu": 5.4,
            "bands": {
              "subBass": 0.72,
              "bass": 0.85,
              "lowMid": 0.55,
              "presence": 0.68,
              "air": 0.44
            }
          },
          "dspPlan": {
            "profileName": "Audífonos Inalámbricos",
            "highpassHz": 32.0,
            "resampleNeeded": false,
            "targetSampleRate": 48000,
            "monoFoldEnabled": false,
            "stereoWidth": 1.10,
            "crossfeedStrength": 0.12,
            "limiterLookaheadMs": 4.0,
            "ceilingDbtp": -1.0,
            "highPrecisionF32Path": true,
            "eqBands": [
              { "freqHz": 120.0, "gainDb": 1.5 },
              { "freqHz": 3200.0, "gainDb": 2.0 }
            ]
          }
        }
      },
      "snapshot": {
        "id": "proj_1",
        "name": "Semana Cyber"
      }
    }
    ''';

    final payload = StudioProjectPayload.fromEnvelopeJson(richJson);
    expect(payload.activeRoute, 'audio_adapt');
    expect(payload.isLobbyMode, isTrue);
    expect(payload.projects.single.name, 'Semana Cyber');
    expect(payload.projects.single.devApiVersion, 3);
    expect(payload.gfxCapabilities.vulkanSupported, isTrue);
    expect(payload.gfxCapabilities.activeBackend, 'vulkan');
    expect(payload.gfxCapabilities.detail, 'Driver nativo Vulkan 1.3');
    expect(payload.gfxCapabilities.shortSummary, contains('Vulkan 1.3'));
    expect(payload.projectLoading.progress, closeTo(0.68, 0.001));
    expect(payload.hotCompile.tierLabel, 'Equilibrado HD');
    expect(payload.hotCompile.progress, closeTo(0.84, 0.001));
    expect(payload.audioAdapt.report, isNotNull);
    expect(payload.audioAdapt.report!.aaudioDeviceId, 7);
    expect(payload.audioAdapt.report!.eqBands.length, 2);
    expect(payload.audioAdapt.report!.highPrecisionF32Path, isTrue);
  });

  test('StudioProjectPayload.fromEnvelopeJson soporta cadena vacía sin lanzar excepción', () {
    final empty = StudioProjectPayload.fromEnvelopeJson('');
    expect(empty.songs, isEmpty);
    expect(empty.scenes, isEmpty);
    expect(empty.audioTracks, isEmpty);
    expect(empty.projects, isEmpty);
    expect(empty.activeRoute, 'audio');
  });

  test('StudioProjectPayload parsea Chart, Dialogue, Videos, StageCamera y StageEntities', () {
    const hubChartJson = '''
    {
      "activeRoute": "chart",
      "snapshot": {
        "id": "proj_chart",
        "name": "Pista Demo",
        "author": "Estudio",
        "preferredRenderBackend": "vulkan",
        "downscroll": true,
        "controlMode": "classic_hitbox",
        "audioOffsetMs": 15.0,
        "stageEntityCount": 3,
        "enabledScriptCount": 2,
        "totalScriptCount": 3,
        "chart": {
          "title": "Duelo Eléctrico",
          "bpm": 150.0,
          "speed": 2.4,
          "sectionCount": 2,
          "totalNotes": 2,
          "playerNotes": 1,
          "opponentNotes": 1,
          "sustainNotes": 1,
          "durationMs": 3600.0,
          "eventCount": 2,
          "introUi": {
            "startBlackout": true,
            "blackoutAlpha": 0.9,
            "hideHud": true,
            "hideArrows": false,
            "revealOnSongStart": false,
            "revealDelayMs": 0.0,
            "fadeSec": 0.5
          },
          "sections": [
            { "index": 0, "startMs": 0.0, "lengthInSteps": 16, "mustHitSection": false, "bpm": 120.0, "cameraSlot": 2 },
            { "index": 1, "startMs": 2000.0, "lengthInSteps": 16, "mustHitSection": true, "bpm": 150.0 }
          ],
          "notes": [
            { "id": 1, "timeMs": 1750.0, "direction": 0, "isPlayer": true, "sustainMs": 750.0, "noteType": "default", "noteKindCode": 0 },
            { "id": 2, "timeMs": 2200.0, "direction": 2, "isPlayer": false, "sustainMs": 0.0, "noteType": "hurt", "noteKindCode": 1 }
          ],
          "events": [
            { "timeMs": 2000.0, "name": "Flash Effect", "value1": "#FFFFFF", "value2": "dur=0.45" },
            { "timeMs": 2100.0, "name": "Switch Camera", "value1": "1", "value2": "" }
          ]
        },
        "dialogue": {
          "enabled": true,
          "skipAllowed": true,
          "boxStyle": "normal",
          "sourceFormat": "psych_json",
          "sourceName": "dialogue.json",
          "activeAtStart": true,
          "lines": [
            {
              "index": 0,
              "speaker": "dad",
              "displayName": "Rival",
              "side": "left",
              "text": "¿Listo para el pulso?",
              "expression": "normal",
              "boxState": "angry",
              "speed": 0.04,
              "sound": "",
              "portraitEntityId": "dad"
            }
          ],
          "portraits": [
            {
              "id": "dad",
              "displayName": "Rival",
              "side": "left",
              "hasImage": true,
              "xmlName": "dad.xml",
              "configName": "dad.json",
              "scale": 1.0,
              "flipX": false,
              "noAntialiasing": false,
              "sourceFormat": "psych_portrait",
              "animationCount": 4,
              "frameCount": 16
            }
          ]
        },
        "videos": { "introEnabled": true, "outroEnabled": false, "clipCount": 2 },
        "stageCamera": {
          "activeCameraIndex": 1,
          "cameras": [
            { "index": 0, "name": "Cam 0 · Fija", "targetKind": "fixed" },
            { "index": 1, "name": "Cam 1 · Jugador", "targetKind": "player" }
          ]
        },
        "stageEntities": [
          { "id": "player_main", "displayName": "Jugador", "role": "player" }
        ]
      }
    }
    ''';

    final payload = StudioProjectPayload.fromEnvelopeJson(hubChartJson);
    expect(payload.activeRoute, 'chart');
    expect(payload.chart.title, 'Duelo Eléctrico');
    expect(payload.chart.sections.length, 2);
    expect(payload.chart.sections.first.cameraSlot, 2);
    expect(payload.chart.notes.last.noteKindCode, 1);
    expect(payload.dialogue.enabled, isTrue);
    expect(payload.dialogue.lines.single.text, '¿Listo para el pulso?');
    expect(payload.dialogue.portraits.single.hasImage, isTrue);
    expect(payload.videos.introEnabled, isTrue);
    expect(payload.videos.clipCount, 2);
    expect(payload.stageCamera.cameras.length, 2);
    expect(payload.stageEntities.single.id, 'player_main');
  });

  test('buildChartTimeline enlaza sustain entre secciones, eventos y resolveChartPlayheadTarget', () {
    const chart = ChartSnapshotDto(
      title: 'Timeline Test',
      bpm: 120.0,
      speed: 2.0,
      sectionCount: 2,
      totalNotes: 1,
      playerNotes: 1,
      opponentNotes: 0,
      sustainNotes: 1,
      durationMs: 3600.0,
      eventCount: 2,
      introUi: ChartIntroUiDto(
        startBlackout: false,
        blackoutAlpha: 1.0,
        hideHud: false,
        hideArrows: false,
        revealOnSongStart: true,
        revealDelayMs: 0.0,
        fadeSec: 0.65,
      ),
      sections: [
        ChartSectionDto(
          index: 0,
          startMs: 0.0,
          lengthInSteps: 16,
          mustHitSection: false,
          bpm: 120.0,
          changeBpm: false,
          altAnim: false,
          gfSection: false,
          cameraSlot: null,
        ),
        ChartSectionDto(
          index: 1,
          startMs: 2000.0,
          lengthInSteps: 16,
          mustHitSection: true,
          bpm: 150.0,
          changeBpm: true,
          altAnim: false,
          gfSection: false,
          cameraSlot: 1,
        ),
      ],
      notes: [
        ChartNoteDto(
          id: 1,
          timeMs: 1750.0,
          direction: 0,
          isPlayer: true,
          sustainMs: 750.0,
          noteType: 'default',
          noteKindCode: 0,
        ),
      ],
      events: [
        ChartEventDto(
          timeMs: 2000.0,
          name: 'Flash Effect',
          value1: '#22C55E',
          value2: 'dur=0.40',
        ),
        ChartEventDto(
          timeMs: 2000.0,
          name: 'Camera Vignette',
          value1: '#EF4444',
          value2: 'alpha=0.55;endMs=2500',
        ),
      ],
    );

    final timeline = buildChartTimeline(chart);
    expect(timeline.rows.length, 34); // 2 cabeceras + 32 pasos
    expect(timeline.sectionPositions[0], 0);
    expect(timeline.sectionPositions[1], 17);

    final sec1Header = timeline.rows[17] as ChartSectionHeaderRow;
    expect(sec1Header.crossingCols.contains(4), isTrue);
    expect(sec1Header.sectionCueCount, 2);

    final originStep = timeline.rows[15] as ChartStepRow; // stepInSec 14 -> 1750 ms
    expect(originStep.sustainPassesByCol[4]?.kind, SustainSegmentKind.head);

    final firstStepSec1 = timeline.rows[18] as ChartStepRow; // 2000 ms
    expect(firstStepSec1.sustainPassesByCol[4]?.kind, SustainSegmentKind.body);
    expect(firstStepSec1.eventKinds, contains(StepCueKind.flash));
    expect(firstStepSec1.eventKinds, contains(StepCueKind.vignette));
    expect(firstStepSec1.activeFlashColor, isNotNull);
    expect(firstStepSec1.activeVignetteColor, isNotNull);

    final tailTarget = resolveChartPlayheadTarget(timeline.stepLookup, 2550.0);
    expect(tailTarget, isNotNull);
    expect(tailTarget!.stepRow.section.index, 1);
    expect(tailTarget.stepFraction, inInclusiveRange(0.49, 0.51));
    expect(formatChartTimeMs(61250.0), '01:01.25');
    expect(computeChartTotalDurationMs(chart), closeTo(3600.0, 0.01));
  });

  testWidgets('FunkyAnvilFlutterApp renderiza boot_loading, project_loading, hot_compile, audio_adapt y projects', (tester) async {
    tester.view.physicalSize = const Size(1280, 720);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final recordedCalls = <MethodCall>[];
    const channel = MethodChannel('com.funkyanvil.mobile/studio');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      recordedCalls.add(call);
      return null;
    });
    addTearDown(() {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    });

    final bridge = StudioBridge(channel: channel);
    addTearDown(bridge.dispose);

    Future<void> pushRouteJson(String routeJson) async {
      await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall('pushSnapshot', routeJson)),
        (_) {},
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));
    }

    await tester.pumpWidget(FunkyAnvilFlutterApp(bridge: bridge));

    await pushRouteJson('''
    {
      "activeRoute": "boot_loading",
      "gfxCapabilities": {
        "glesVersionLabel": "GLES 3.2",
        "vulkanSupported": true,
        "vulkanVersionLabel": "Vulkan 1.1",
        "activeBackend": "vulkan",
        "activeBackendBadge": "Vulkan 1.1"
      }
    }
    ''');
    expect(find.text('FunkyAnvil Mobile'), findsOneWidget);
    expect(find.textContaining('Núcleo Rust + AAudio'), findsOneWidget);

    await pushRouteJson('''
    {
      "activeRoute": "project_loading",
      "projectLoading": {
        "projectName": "Mod Galaxia",
        "phase": "Cargando pistas de audio...",
        "progress": 0.48
      },
      "gfxCapabilities": {
        "activeBackend": "vulkan",
        "activeBackendBadge": "Vulkan 1.1"
      }
    }
    ''');
    expect(find.text('Abriendo Proyecto'), findsOneWidget);
    expect(find.text('Mod Galaxia'), findsOneWidget);
    expect(find.text('48%'), findsOneWidget);
    expect(find.text('Gráficos (Vulkan 1.1)'), findsOneWidget);

    await pushRouteJson('''
    {
      "activeRoute": "hot_compile",
      "hotCompile": {
        "tierLabel": "64-bit Pro",
        "active": true,
        "progress": 0.75,
        "phase": "Preparando eventos de escena...",
        "detail": "4 sprites compilados"
      }
    }
    ''');
    expect(find.text('Preparando el Escenario...'), findsOneWidget);
    expect(find.text('75%'), findsOneWidget);
    expect(find.text('4 sprites compilados'), findsOneWidget);

    await pushRouteJson('''
    {
      "activeRoute": "audio_adapt",
      "audioAdapt": {
        "active": true,
        "progress": 0.90,
        "phase": "Calibrando limitador Lookahead...",
        "report": {
          "bypassed": false,
          "cacheReused": true,
          "device": {
            "route": "wired_headphones",
            "routeLabel": "Audífonos Cableados",
            "manufacturer": "Android",
            "model": "StudioPhone",
            "effectiveSampleRate": 48000,
            "effectiveChannelCount": 2,
            "isMonoSpeaker": false,
            "lowLatencyActive": true,
            "aaudioMatched": true,
            "aaudioDeviceId": 4,
            "recommendedAudioOffsetMs": 0.0
          },
          "songAnalysis": {
            "integratedLufs": -14.0,
            "loudnessRangeLu": 4.2,
            "bands": {
              "subBass": 0.5,
              "bass": 0.6,
              "lowMid": 0.4,
              "presence": 0.7,
              "air": 0.5
            }
          },
          "dspPlan": {
            "profileName": "Audífonos Estudio",
            "highpassHz": 30.0,
            "resampleNeeded": false,
            "targetSampleRate": 48000,
            "monoFoldEnabled": false,
            "stereoWidth": 1.0,
            "crossfeedStrength": 0.22,
            "limiterLookaheadMs": 4.0,
            "ceilingDbtp": -1.0,
            "highPrecisionF32Path": true,
            "eqBands": [{ "freqHz": 100.0, "gainDb": 1.2 }]
          }
        }
      }
    }
    ''');
    expect(find.text('Calibrando Sonido...'), findsOneWidget);
    expect(find.text('90%'), findsOneWidget);
    expect(find.text('Audífonos Estudio'), findsOneWidget);
    expect(find.text('Listo al instante'), findsOneWidget);

    await pushRouteJson('''
    {
      "activeRoute": "projects",
      "appVersion": "1.1.0",
      "isLobbyMode": true,
      "gfxCapabilities": {
        "glesVersionLabel": "GLES 3.2",
        "vulkanSupported": true,
        "vulkanVersionLabel": "Vulkan 1.2",
        "activeBackend": "vulkan",
        "activeBackendBadge": "Vulkan 1.1"
      },
      "projects": [
        {
          "id": "p1",
          "name": "Proyecto Alfa",
          "author": "Alex",
          "chartTitle": "Ritmo Inicial",
          "bpm": 130.0,
          "noteCount": 210,
          "trackCount": 2,
          "songCount": 1,
          "entityCount": 3,
          "scriptCount": 1,
          "devApiVersion": 3,
          "currentDevApiVersion": 3,
          "updatedAtMs": 0,
          "isActive": true
        }
      ]
    }
    ''');
    expect(find.text('FunkyAnvil Mobile · Menú Principal (1)'), findsOneWidget);
    expect(find.text('Proyecto Alfa'), findsOneWidget);

    await tester.tap(find.text('Editar Mod'));
    await tester.pump();
    expect(
      recordedCalls.any((c) => c.method == 'openProject' && (c.arguments as Map)['projectId'] == 'p1'),
      isTrue,
    );

    await tester.tap(find.text('v1.1.0'));
    await tester.pump();
    expect(recordedCalls.any((c) => c.method == 'openChangelog'), isTrue);
  });

  testWidgets('FunkyAnvilFlutterApp renderiza HubScreen, ChartScreen, hilo 60 Hz y diálogos de Diálogo sin recortes', (tester) async {
    tester.view.physicalSize = const Size(1280, 720);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final recordedCalls = <MethodCall>[];
    const channel = MethodChannel('com.funkyanvil.mobile/studio');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      recordedCalls.add(call);
      return null;
    });
    addTearDown(() {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    });

    final bridge = StudioBridge(channel: channel);
    addTearDown(bridge.dispose);

    Future<void> pushSnapshotJson(String jsonStr) async {
      await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall('pushSnapshot', jsonStr)),
        (_) {},
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));
    }

    await tester.pumpWidget(FunkyAnvilFlutterApp(bridge: bridge));

    await pushSnapshotJson('''
    {
      "activeRoute": "hub",
      "gfxCapabilities": {
        "glesVersionLabel": "GLES 3.2",
        "vulkanSupported": true,
        "vulkanVersionLabel": "Vulkan 1.3",
        "activeBackend": "gles3",
        "activeBackendBadge": "GLES 3.0",
        "gles3Supported": true,
        "gles2Supported": true,
        "detail": "Driver nativo listo"
      },
      "snapshot": {
        "id": "proj_hub",
        "name": "Mod Neón",
        "author": "Creador",
        "devApiVersion": 3,
        "currentDevApiVersion": 3,
        "preferredRenderBackend": "gles3",
        "stageEntityCount": 4,
        "enabledScriptCount": 2,
        "totalScriptCount": 3,
        "chart": {
          "title": "Tema Principal",
          "bpm": 140.0,
          "speed": 2.2,
          "totalNotes": 180
        }
      }
    }
    ''');

    expect(find.text('Configuración del Mod'), findsOneWidget);
    expect(find.text('Editor de Chart'), findsOneWidget);
    expect(find.text('Rendimiento Gráfico'), findsOneWidget);

    await tester.tap(find.text('Vulkan 1.1'));
    await tester.pump();
    expect(
      recordedCalls.any((c) => c.method == 'setPreferredRenderBackend' && (c.arguments as Map)['backendKey'] == 'vulkan'),
      isTrue,
    );

    await tester.tap(find.text('Editor de Chart'));
    await tester.pump();
    expect(
      recordedCalls.any((c) => c.method == 'navigateToScreen' && (c.arguments as Map)['screen'] == 'chart'),
      isTrue,
    );

    await pushSnapshotJson('''
    {
      "activeRoute": "chart",
      "snapshot": {
        "id": "proj_hub",
        "name": "Mod Neón",
        "chart": {
          "title": "Pista Demo",
          "bpm": 120.0,
          "speed": 2.0,
          "sectionCount": 2,
          "totalNotes": 1,
          "playerNotes": 1,
          "opponentNotes": 0,
          "sustainNotes": 0,
          "durationMs": 4000.0,
          "eventCount": 1,
          "sections": [
            { "index": 0, "startMs": 0.0, "lengthInSteps": 16, "mustHitSection": false, "bpm": 120.0 },
            { "index": 1, "startMs": 2000.0, "lengthInSteps": 16, "mustHitSection": true, "bpm": 120.0 }
          ],
          "notes": [
            { "id": 1, "timeMs": 0.0, "direction": 0, "isPlayer": true, "sustainMs": 0.0, "noteType": "default", "noteKindCode": 0 }
          ],
          "events": [
            { "timeMs": 0.0, "name": "Switch Camera", "value1": "1", "value2": "" }
          ]
        },
        "dialogue": {
          "enabled": false,
          "skipAllowed": true,
          "boxStyle": "normal",
          "activeAtStart": false,
          "lines": [],
          "portraits": []
        },
        "videos": { "introEnabled": false, "outroEnabled": false, "clipCount": 0 },
        "stageCamera": {
          "activeCameraIndex": 0,
          "cameras": [
            { "index": 0, "name": "Cam 0 · Fija", "targetKind": "fixed" }
          ]
        },
        "stageEntities": []
      }
    }
    ''');

    expect(find.text('Pista Demo'), findsOneWidget);
    expect(find.text('OPONENTE'), findsOneWidget);
    expect(find.text('JUGADOR'), findsOneWidget);

    await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .handlePlatformMessage(
      channel.name,
      channel.codec.encodeMethodCall(
        const MethodCall('pushChartPlayhead', {
          'posMs': 1000.0,
          'durationMs': 4000.0,
          'isPlaying': true,
        }),
      ),
      (_) {},
    );
    await tester.pump();
    expect(find.textContaining('00:01.00'), findsWidgets);

    await tester.tap(find.text('Diálogos previos (Opcional)'));
    await tester.pumpAndSettle();

    final dialogueDialog = find.byType(DialogueEditorDialog);
    expect(dialogueDialog, findsOneWidget);
    expect(find.text('Diálogos Previos a la Canción (Opcional)'), findsOneWidget);
    expect(find.text('Activar diálogo'), findsOneWidget);
    expect(find.text('Botón Saltar'), findsOneWidget);
    expect(find.text('Importar .json/.xml/.txt'), findsOneWidget);
    expect(find.text('Retratos (0)'), findsOneWidget);
    expect(
      find.descendant(of: dialogueDialog, matching: find.text('Exportar')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: dialogueDialog, matching: find.text('Limpiar')),
      findsOneWidget,
    );

    final limpiarRect = tester.getRect(
      find.descendant(of: dialogueDialog, matching: find.text('Limpiar')),
    );
    expect(limpiarRect.left, greaterThanOrEqualTo(0.0));
    expect(limpiarRect.right, lessThanOrEqualTo(1280.0));

    await tester.tap(find.text('Activar diálogo'));
    await tester.pump();
    expect(
      recordedCalls.any((c) => c.method == 'setDialogueSettings' && (c.arguments as Map)['enabled'] == true),
      isTrue,
    );

    await tester.tap(find.text('Retratos (0)'));
    await tester.pumpAndSettle();
    expect(find.text('Retratos de Personaje en Diálogo'), findsOneWidget);
    expect(find.text('Config .json/.xml'), findsOneWidget);
    expect(find.text('Imagen .png/.webp'), findsOneWidget);
    expect(find.text('Atlas Sparrow .xml'), findsOneWidget);
  });

  test('StudioProjectPayload parsea los 4 diálogos modales y computeSplashVariantLayout calcula anclaje', () {
    const sample1x1Png =
        'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';
    const popupsJson = '''
    {
      "activeRoute": "modal_only",
      "appVersion": "1.1.0",
      "activePopup": "arrow_skin",
      "changelogDialog": {
        "changelogMarkdown": "# Changelog",
        "sections": [
          { "title": "Note Splashes", "items": ["Soporte Psych y Animate"] }
        ],
        "isDebugBuild": false,
        "isCheckingUpdate": false
      },
      "countdownDialog": {
        "steps": [
          {
            "slotIndex": 0,
            "label": "2",
            "imageName": "ready.png",
            "xmlName": "ready.xml",
            "fps": 24.0,
            "frameCount": 1,
            "audioName": "intro2.ogg",
            "audioDurationMs": 850.0,
            "previewBase64": "$sample1x1Png",
            "origWidth": 100,
            "origHeight": 100,
            "firstFrame": {
              "found": true,
              "rawName": "ready0000",
              "x": 0,
              "y": 0,
              "width": 80,
              "height": 60,
              "frameX": -10,
              "frameY": -5,
              "frameWidth": 100,
              "frameHeight": 80,
              "rotated": false,
              "pageIndex": 0
            }
          }
        ]
      },
      "characterIconsDialog": {
        "entities": [
          {
            "id": "opponent_main",
            "displayName": "Rival",
            "role": "opponent",
            "hasCustomNormal": true,
            "hasCustomLosing": false,
            "hasCustomWinning": false,
            "normalBase64": "$sample1x1Png",
            "healthbarColorHex": "#AF66CE"
          },
          {
            "id": "player_main",
            "displayName": "Jugador",
            "role": "player",
            "hasCustomNormal": false,
            "hasCustomLosing": false,
            "hasCustomWinning": false
          }
        ],
        "healthBar": {
          "hasCustomFrame": true,
          "isRaster": true,
          "customFrameName": "health_bar_raw.png",
          "fillInsets": [0.02, 0.20, 0.02, 0.20],
          "opponentColorHex": "#E11D48",
          "playerColorHex": "#22C55E",
          "opponentOverrideHex": "#E11D48",
          "bitmapBase64": "$sample1x1Png"
        },
        "stagedIconSheetImageName": "iconGrid.png",
        "hasStagedIconSheetImage": true,
        "isSlicingIconSheet": false,
        "iconSheetSliceResult": {
          "ok": true,
          "message": "Ok",
          "detectedCols": 2,
          "detectedRows": 1,
          "usedXml": false,
          "items": [
            { "index": 0, "label": "bf-0", "filePath": "/tmp/bf0.png", "thumbBase64": "$sample1x1Png" }
          ]
        }
      },
      "arrowSkinDialog": {
        "skinName": "NOTE_cup.png",
        "customPaths": { "0": "/tmp/left.svg" },
        "hasCustomPngArrowSkin": true,
        "stagedPngReady": true,
        "stagedXmlReady": true,
        "arrowPreviews": ["$sample1x1Png", null, null, null],
        "hurtArrowXBase64": "$sample1x1Png",
        "receptorPreviews": ["$sample1x1Png", null, null, null],
        "stagedSplashImageReady": true,
        "stagedSplashAtlasReady": false,
        "stagedSplashSpritemapReady": false,
        "stagedSplashConfigReady": false,
        "noteSplash": {
          "enabled": true,
          "hasCustomAtlas": true,
          "skinName": "Psych Splash",
          "formatLabel": "Sparrow XML",
          "fps": 24.0,
          "scale": 1.15,
          "alpha": 0.9,
          "offsetX": 4.0,
          "offsetY": -6.0,
          "tintByLane": true,
          "antialiasing": true,
          "totalVariants": 1,
          "totalFrames": 2,
          "splashSheetBase64": "$sample1x1Png",
          "splashSheetOrigWidth": 256,
          "splashSheetOrigHeight": 256,
          "laneVariants": [
            [
              {
                "name": "splash purple 1",
                "prefix": "note splash purple 1",
                "fps": 24.0,
                "offsetX": 2.0,
                "offsetY": -3.0,
                "frames": [
                  {
                    "found": true,
                    "rawName": "note splash purple 10000",
                    "x": 0,
                    "y": 0,
                    "width": 100,
                    "height": 120,
                    "frameX": -10,
                    "frameY": -15,
                    "frameWidth": 140,
                    "frameHeight": 150,
                    "rotated": false,
                    "pageIndex": 0
                  }
                ]
              }
            ],
            [],
            [],
            []
          ]
        }
      }
    }
    ''';

    final payload = StudioProjectPayload.fromEnvelopeJson(popupsJson);
    expect(payload.activeRoute, 'modal_only');
    expect(payload.activePopup, 'arrow_skin');
    expect(payload.changelogDialog?.sections.single.title, 'Note Splashes');
    expect(payload.countdownDialog?.steps.single.firstFrame?.found, isTrue);
    expect(payload.characterIconsDialog?.entities.length, 2);
    expect(payload.characterIconsDialog?.healthBar.customFrameName, 'health_bar_raw.png');
    expect(payload.characterIconsDialog?.iconSheetSliceResult?.items.single.label, 'bf-0');
    expect(payload.arrowSkinDialog?.hasCustomPngArrowSkin, isTrue);
    expect(payload.arrowSkinDialog?.hasAnyStagedSplash, isTrue);

    final variant = payload.arrowSkinDialog!.noteSplash.laneVariants.first.single;
    final layout = computeSplashVariantLayout(variant);
    expect(layout.refSpan, closeTo(150.0, 0.01));
    expect(layout.anchorX, closeTo(60.0, 0.01));
    expect(layout.anchorY, closeTo(75.0, 0.01));
  });

  testWidgets('FunkyAnvilFlutterApp renderiza e interactúa con los 4 diálogos modales sin recortes ni overflow', (tester) async {
    tester.view.physicalSize = const Size(800, 420);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final recordedCalls = <MethodCall>[];
    const channel = MethodChannel('com.funkyanvil.mobile/studio');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      recordedCalls.add(call);
      return null;
    });
    addTearDown(() {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    });

    final bridge = StudioBridge(channel: channel);
    addTearDown(bridge.dispose);

    Future<void> pushPopupJson(String jsonStr) async {
      await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall('pushSnapshot', jsonStr)),
        (_) {},
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));
    }

    await tester.pumpWidget(FunkyAnvilFlutterApp(bridge: bridge));

    // 1. ChangelogWelcomeDialog
    await pushPopupJson('''
    {
      "activeRoute": "projects",
      "appVersion": "1.1.0",
      "activePopup": "changelog",
      "changelogDialog": {
        "changelogMarkdown": "",
        "sections": [
          {
            "title": "Note Splashes Animados",
            "items": ["Compatibilidad multi-motor Psych y Animate"]
          }
        ],
        "isDebugBuild": false,
        "isCheckingUpdate": false
      }
    }
    ''');
    expect(find.text('Bienvenido a FunkyAnvil Mobile v1.1.0'), findsOneWidget);
    expect(find.text('Buscar actualización'), findsOneWidget);
    expect(find.text('¡Empezar!'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await tester.tap(find.text('Buscar actualización'));
    await tester.pump();
    await tester.tap(find.text('¡Empezar!'));
    await tester.pump();
    expect(recordedCalls.any((c) => c.method == 'checkForAppUpdatesNow'), isTrue);
    expect(recordedCalls.any((c) => c.method == 'dismissChangelogDialog'), isTrue);

    // 2. CountdownAssetsDialog
    await pushPopupJson('''
    {
      "activeRoute": "audio",
      "activePopup": "countdown",
      "countdownDialog": {
        "steps": [
          {
            "slotIndex": 0,
            "label": "2",
            "imageName": "ready.png",
            "xmlName": "ready.xml",
            "fps": 24.0,
            "frameCount": 4,
            "audioName": "intro2.ogg",
            "audioDurationMs": 950.0,
            "previewBase64": null,
            "origWidth": 0,
            "origHeight": 0
          },
          { "slotIndex": 1, "label": "1", "fps": 24.0, "frameCount": 0, "audioDurationMs": 0.0 },
          { "slotIndex": 2, "label": "¡YA!", "fps": 24.0, "frameCount": 0, "audioDurationMs": 0.0 }
        ]
      }
    }
    ''');
    expect(find.text('Sprites y Voces de Cuenta Regresiva (2 · 1 · ¡YA!)'), findsOneWidget);
    expect(find.text('Paso 1 · 2 (Ready?)'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await tester.tap(find.text('Probar').first);
    await tester.pump();
    await tester.tap(find.text('Restaurar 2-1-¡YA! por defecto'));
    await tester.pump();
    await tester.tap(find.text('Listo'));
    await tester.pump();
    expect(recordedCalls.any((c) => c.method == 'previewCountdownAudio' && (c.arguments as Map)['slot'] == 0), isTrue);
    expect(recordedCalls.any((c) => c.method == 'restoreDefaultCountdownAssets'), isTrue);
    expect(recordedCalls.any((c) => c.method == 'dismissCountdownAssetsDialog'), isTrue);

    // 3. CharacterIconsDialog sobre ruta modal_only
    await pushPopupJson('''
    {
      "activeRoute": "modal_only",
      "activePopup": "character_icons",
      "characterIconsDialog": {
        "entities": [
          {
            "id": "opponent_main",
            "displayName": "Rival",
            "role": "opponent",
            "hasCustomNormal": false,
            "hasCustomLosing": false,
            "hasCustomWinning": false
          },
          {
            "id": "player_main",
            "displayName": "Jugador",
            "role": "player",
            "hasCustomNormal": false,
            "hasCustomLosing": false,
            "hasCustomWinning": false
          }
        ],
        "healthBar": {
          "hasCustomFrame": false,
          "isRaster": false,
          "fillInsets": [0.014, 0.22, 0.014, 0.22],
          "opponentColorHex": "#E11D48",
          "playerColorHex": "#22C55E"
        },
        "stagedIconSheetImageName": "iconGrid.png",
        "hasStagedIconSheetImage": true,
        "isSlicingIconSheet": false,
        "iconSheetSliceResult": {
          "ok": true,
          "message": "Ok",
          "detectedCols": 2,
          "detectedRows": 1,
          "usedXml": false,
          "items": [
            { "index": 0, "label": "tile_0", "filePath": "/tmp/tile0.png", "thumbBase64": null }
          ]
        }
      }
    }
    ''');
    expect(find.text('Íconos de Personajes y Barra de Vida (.PNG / .XML / .SVG)'), findsOneWidget);
    expect(find.text('Subir .png / .svg'), findsOneWidget);
    expect(find.text('Cortar Hoja'), findsOneWidget);
    expect(find.text('Poner en Normal'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await tester.ensureVisible(find.text('Cortar Hoja'));
    await tester.tap(find.text('Cortar Hoja'));
    await tester.pump();
    await tester.ensureVisible(find.text('Poner en Normal'));
    await tester.tap(find.text('Poner en Normal'));
    await tester.pump();
    await tester.tap(find.text('Listo'));
    await tester.pump();
    expect(recordedCalls.any((c) => c.method == 'sliceIconSheet'), isTrue);
    expect(recordedCalls.any((c) => c.method == 'assignSlicedIcon' && (c.arguments as Map)['slot'] == 0), isTrue);
    expect(recordedCalls.any((c) => c.method == 'dismissCharacterIconsDialog'), isTrue);

    // 4. ArrowSkinDialog (usa pump con duración en vez de pumpAndSettle porque la vista previa animada repite)
    await pushPopupJson('''
    {
      "activeRoute": "hub",
      "activePopup": "arrow_skin",
      "arrowSkinDialog": {
        "skinName": "NOTE_cup.png",
        "customPaths": {},
        "hasCustomPngArrowSkin": true,
        "stagedPngReady": true,
        "stagedXmlReady": false,
        "arrowPreviews": [null, null, null, null],
        "receptorPreviews": [null, null, null, null],
        "stagedSplashImageReady": true,
        "stagedSplashAtlasReady": false,
        "stagedSplashSpritemapReady": false,
        "stagedSplashConfigReady": false,
        "noteSplash": {
          "enabled": true,
          "hasCustomAtlas": false,
          "skinName": "Original SVG",
          "formatLabel": "SVG",
          "fps": 24.0,
          "scale": 1.0,
          "alpha": 0.85,
          "offsetX": 0.0,
          "offsetY": 0.0,
          "tintByLane": true,
          "antialiasing": true,
          "totalVariants": 0,
          "totalFrames": 0,
          "laneVariants": [[], [], [], []]
        }
      }
    }
    ''');
    expect(find.text('Skin de Flechas y Note Splashes (SVG / Mods)'), findsOneWidget);
    expect(find.text('1. PNG Listo ✓'), findsOneWidget);
    expect(find.text('Aplicar Splash'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await tester.ensureVisible(find.text('Aplicar Splash'));
    await tester.tap(find.text('Aplicar Splash'));
    await tester.pump(const Duration(milliseconds: 40));
    await tester.ensureVisible(find.text('Der'));
    await tester.tap(find.text('Der'));
    await tester.pump(const Duration(milliseconds: 40));
    expect(find.text('Vista Previa Animada (Carril Derecha)'), findsOneWidget);
    await tester.tap(find.text('Listo'));
    await tester.pump(const Duration(milliseconds: 40));
    expect(recordedCalls.any((c) => c.method == 'applyNoteSplashImport'), isTrue);
    expect(recordedCalls.any((c) => c.method == 'dismissArrowSkinDialog'), isTrue);
  });

  test('DialogueConfigDto parsea burbujas personalizadas y estados open/loop', () {
    const bubbleJson = '''
    {
      "activeRoute": "chart",
      "snapshot": {
        "id": "proj_bubble",
        "name": "Mod Burbuja",
        "dialogue": {
          "enabled": true,
          "skipAllowed": true,
          "boxStyle": "angry",
          "activeAtStart": true,
          "lines": [],
          "portraits": [],
          "bubble": {
            "imageStem": "speech_bubble",
            "hasImage": true,
            "xmlName": "speech_bubble.xml",
            "configName": "speech_bubble.json",
            "positionX": 50.0,
            "positionY": 430.0,
            "textOffsetX": 90.0,
            "textOffsetY": 42.0,
            "scale": 1.1,
            "flipX": false,
            "noAntialiasing": true,
            "sourceFormat": "psych_bubble",
            "animationCount": 2,
            "frameCount": 12,
            "animations": [
              {
                "name": "normal",
                "idleName": "Speech Bubble Normal Open",
                "loopName": "speech bubble normal",
                "fps": 24.0,
                "looped": true,
                "idleFrames": 4,
                "loopFrames": 2
              },
              {
                "name": "angry",
                "idleName": "speech bubble loud open",
                "loopName": "AHH speech bubble",
                "fps": 24.0,
                "looped": true,
                "idleFrames": 4,
                "loopFrames": 2
              }
            ]
          }
        }
      }
    }
    ''';

    final payload = StudioProjectPayload.fromEnvelopeJson(bubbleJson);
    final bubble = payload.dialogue.bubble;
    expect(bubble, isNotNull);
    expect(bubble!.imageStem, 'speech_bubble');
    expect(bubble.hasImage, isTrue);
    expect(bubble.sourceFormat, 'psych_bubble');
    expect(bubble.noAntialiasing, isTrue);
    expect(bubble.textOffsetX, closeTo(90.0, 0.01));
    expect(bubble.animations.length, 2);
    expect(bubble.animations.last.name, 'angry');
    expect(bubble.animations.last.loopFrames, 2);
  });

  testWidgets('ProjectsScreen sin overflow en landscape con teclado, HotCompile animado, Burbujas y Semana/Escenas', (tester) async {
    tester.view.physicalSize = const Size(800, 460);
    tester.view.devicePixelRatio = 1.0;
    tester.view.viewInsets = const FakeViewPadding(bottom: 220.0);
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetViewInsets);

    final recordedCalls = <MethodCall>[];
    const channel = MethodChannel('com.funkyanvil.mobile/studio');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      recordedCalls.add(call);
      return null;
    });
    addTearDown(() {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    });

    final bridge = StudioBridge(channel: channel);
    addTearDown(bridge.dispose);

    Future<void> pushSnapshotJson(String jsonStr) async {
      await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall('pushSnapshot', jsonStr)),
        (_) {},
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));
    }

    await tester.pumpWidget(FunkyAnvilFlutterApp(bridge: bridge));

    // 1. ProjectsScreen en landscape con viewInsets (simulando teclado abierto)
    await pushSnapshotJson('''
    {
      "activeRoute": "projects",
      "appVersion": "1.1.0",
      "isLobbyMode": true,
      "projects": []
    }
    ''');
    await tester.tap(find.text('Nuevo Proyecto'));
    await tester.pumpAndSettle();
    expect(find.text('Crear Nuevo Proyecto'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.tap(find.text('Cancelar'));
    await tester.pumpAndSettle();

    // 2. HotCompileScreen con animación martillo y yunque
    tester.view.resetViewInsets();
    await pushSnapshotJson('''
    {
      "activeRoute": "hot_compile",
      "hotCompile": {
        "tierLabel": "64-bit Pro",
        "active": true,
        "progress": 0.55,
        "phase": "Forjando texturas...",
        "detail": "2 sprites optimizados"
      }
    }
    ''');
    expect(find.byType(ForgeHammerAnvilCanvas), findsOneWidget);
    await tester.pump(const Duration(milliseconds: 120));
    expect(find.text('55%'), findsOneWidget);
    expect(tester.takeException(), isNull);

    // 3. ChartScreen -> Diálogos -> Burbuja personalizada
    await pushSnapshotJson('''
    {
      "activeRoute": "chart",
      "snapshot": {
        "id": "proj_b",
        "name": "Mod Burbuja",
        "chart": { "title": "Tema 1", "bpm": 120.0, "speed": 2.0 },
        "dialogue": {
          "enabled": true,
          "skipAllowed": true,
          "boxStyle": "normal",
          "activeAtStart": true,
          "lines": [],
          "portraits": [],
          "bubble": {
            "imageStem": "speech_bubble",
            "hasImage": true,
            "xmlName": "speech_bubble.xml",
            "configName": "speech_bubble.json",
            "positionX": 50.0,
            "positionY": 430.0,
            "textOffsetX": 90.0,
            "textOffsetY": 42.0,
            "scale": 1.0,
            "flipX": false,
            "noAntialiasing": false,
            "sourceFormat": "psych_bubble",
            "animationCount": 1,
            "frameCount": 6,
            "animations": [
              {
                "name": "normal",
                "idleName": "Speech Bubble Normal Open",
                "loopName": "speech bubble normal",
                "fps": 24.0,
                "looped": true,
                "idleFrames": 4,
                "loopFrames": 2
              }
            ]
          }
        },
        "videos": { "introEnabled": false, "outroEnabled": false, "clipCount": 0 },
        "stageCamera": { "activeCameraIndex": 0, "cameras": [] },
        "stageEntities": []
      }
    }
    ''');
    await tester.tap(find.text('Diálogos previos (Opcional)'));
    await tester.pumpAndSettle();
    expect(find.text('Burbuja ✓'), findsOneWidget);
    await tester.tap(find.text('Burbuja ✓'));
    await tester.pumpAndSettle();
    expect(find.byType(DialogueBubbleDialog), findsOneWidget);
    expect(find.text('Burbuja de Diálogo Personalizada'), findsOneWidget);
    expect(find.text('PSYCH ENGINE (.JSON)'), findsOneWidget);
    await tester.tap(find.text('Quitar burbuja'));
    await tester.pump();
    expect(recordedCalls.any((c) => c.method == 'clearDialogueBubble'), isTrue);
    expect(tester.takeException(), isNull);

    // 4. AudioMusicScreen -> pestañas Semana y Escenas
    await pushSnapshotJson('''
    {
      "activeRoute": "audio",
      "snapshot": {
        "id": "proj_b",
        "name": "Mod Burbuja",
        "weekName": "Semana 1",
        "activeSongIndex": 0,
        "activeSceneIndex": 0,
        "songs": [
          {
            "index": 0,
            "id": "song_1",
            "title": "Tema 1",
            "bpm": 120.0,
            "speed": 2.0,
            "noteCount": 24,
            "trackCount": 1,
            "sceneCount": 1,
            "activeSceneIndex": 0,
            "durationMs": 60000.0,
            "isActive": true
          }
        ],
        "scenes": [
          { "index": 0, "id": "scene_1", "name": "Escena 1", "entityCount": 2, "isActive": true }
        ],
        "audioTracks": []
      }
    }
    ''');
    await tester.tap(find.text('Escenas (1)'));
    await tester.pumpAndSettle();
    expect(find.text('Nueva Escena (Chart + Música aparte)'), findsOneWidget);
    await tester.tap(find.text('Semana (1)'));
    await tester.pumpAndSettle();
    expect(find.text('Agregar Canción / Escena Completa'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}

