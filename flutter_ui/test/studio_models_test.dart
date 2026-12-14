// Archivo: flutter_ui/test/studio_models_test.dart
// Propósito: Pruebas unitarias en Dart para validar el parseo JSON de Semanas Multi-Canción,
// Escenas por Canción y Pistas de Audio provenientes del motor Rust.

import 'package:flutter_test/flutter_test.dart';
import 'package:funkyanvil_studio_ui/models/studio_models.dart';

void main() {
  test('StudioProjectPayload parsea correctamente Semana, Canciones, Escenas y Pistas', () {
    const sampleJson = '''
    {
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
    expect(payload.weekName, 'Semana Neón');
    expect(payload.isPreviewPlaying, isTrue);
    expect(payload.songs.length, 2);
    expect(payload.activeSong?.title, 'Duelo Final');
    expect(payload.scenes.length, 2);
    expect(payload.scenes[1].name, 'Fase Oscura');
    expect(payload.audioTracks.single.fileName, 'Inst.ogg');
    expect(payload.audioTracks.single.hasFile, isTrue);
  });

  test('StudioProjectPayload.fromEnvelopeJson soporta cadena vacía sin lanzar excepción', () {
    final empty = StudioProjectPayload.fromEnvelopeJson('');
    expect(empty.songs, isEmpty);
    expect(empty.scenes, isEmpty);
    expect(empty.audioTracks, isEmpty);
  });
}
