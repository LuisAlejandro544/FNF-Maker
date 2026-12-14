// Archivo: flutter_ui/test/studio_models_test.dart
// Propósito: Pruebas unitarias y de widgets en Dart (`flutter test`) para validar
// el parseo JSON del envelope del estudio (Audio, Semanas, Escenas, Proyectos/Lobby,
// Vulkan 1.1+ / GPU, Carga Inicial, Carga de Proyecto, HotCompile y AudioAdapt)
// y el despacho de pantallas e interacciones `MethodChannel` en `FunkyAnvilFlutterApp`.

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:funkyanvil_studio_ui/bridge/studio_bridge.dart';
import 'package:funkyanvil_studio_ui/main.dart';
import 'package:funkyanvil_studio_ui/models/studio_models.dart';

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
        "gles2Supported": true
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
}
