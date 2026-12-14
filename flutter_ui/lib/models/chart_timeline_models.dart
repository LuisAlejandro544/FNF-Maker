// Archivo: flutter_ui/lib/models/chart_timeline_models.dart
// Propósito: Constructor puro en Dart de la línea de tiempo continua del Editor de Chart:
// resuelve notas sostenidas continuas (cabeza, cuerpo y punta final incluso cruzando
// secciones), clasifica eventos en cada paso `#`, calcula spans de flash/blackout/viñeta
// y localiza en O(log N) la posición exacta del hilo reproductor a 60 Hz.

import 'dart:ui' show Color;
import 'chart_models.dart';

enum SustainSegmentKind { none, head, body, tail }

class ChartSustainPass {
  const ChartSustainPass({
    required this.direction,
    required this.kind,
    required this.isPlayer,
  });

  final int direction;
  final SustainSegmentKind kind;
  final bool isPlayer;
}

class IndexedChartEvent {
  const IndexedChartEvent({
    required this.globalIndex,
    required this.event,
  });

  final int globalIndex;
  final ChartEventDto event;
}

enum StepCueKind {
  camera,
  vignette,
  swap,
  flash,
  character,
  preload,
  uiBlackout,
  video,
  other,
}

sealed class ChartTimelineRow {
  const ChartTimelineRow();
}

class ChartSectionHeaderRow extends ChartTimelineRow {
  const ChartSectionHeaderRow({
    required this.section,
    required this.crossingCols,
    required this.sectionCueCount,
  });

  final ChartSectionDto section;
  final Set<int> crossingCols;
  final int sectionCueCount;
}

class ChartStepRow extends ChartTimelineRow {
  const ChartStepRow({
    required this.section,
    required this.globalStepIndex,
    required this.stepInSec,
    required this.stepTimeMs,
    required this.stepMs,
    required this.rowNotesByCol,
    required this.sustainPassesByCol,
    required this.rowEvents,
    required this.eventKinds,
    required this.activeFlashColor,
    required this.activeBlackoutAlpha,
    required this.activeVignetteColor,
  });

  final ChartSectionDto section;
  final int globalStepIndex;
  final int stepInSec;
  final double stepTimeMs;
  final double stepMs;
  final Map<int, ChartNoteDto> rowNotesByCol;
  final Map<int, ChartSustainPass> sustainPassesByCol;
  final List<IndexedChartEvent> rowEvents;
  final List<StepCueKind> eventKinds;
  final Color? activeFlashColor;
  final double activeBlackoutAlpha;
  final Color? activeVignetteColor;
}

class ChartPlayheadTarget {
  const ChartPlayheadTarget({
    required this.rowIndex,
    required this.stepRow,
    required this.stepFraction,
  });

  final int rowIndex;
  final ChartStepRow stepRow;
  final double stepFraction;
}

class ChartStepLookupEntry {
  const ChartStepLookupEntry({
    required this.rowIndex,
    required this.stepRow,
  });

  final int rowIndex;
  final ChartStepRow stepRow;
}

class ChartPlayheadSnapshot {
  const ChartPlayheadSnapshot({
    required this.posMs,
    required this.durationMs,
    required this.isPlaying,
  });

  final double posMs;
  final double durationMs;
  final bool isPlaying;

  static const ChartPlayheadSnapshot zero = ChartPlayheadSnapshot(
    posMs: 0.0,
    durationMs: 0.0,
    isPlaying: false,
  );
}

class ChartTimelineResult {
  const ChartTimelineResult({
    required this.rows,
    required this.sectionPositions,
    required this.stepLookup,
    required this.totalDurationMs,
  });

  final List<ChartTimelineRow> rows;
  final Map<int, int> sectionPositions;
  final List<ChartStepLookupEntry> stepLookup;
  final double totalDurationMs;

  static const ChartTimelineResult empty = ChartTimelineResult(
    rows: [],
    sectionPositions: {},
    stepLookup: [],
    totalDurationMs: 0.0,
  );
}

class _TempStepEntry {
  _TempStepEntry({
    required this.section,
    required this.globalStepIndex,
    required this.stepInSec,
    required this.stepTimeMs,
    required this.stepMs,
  });

  final ChartSectionDto section;
  final int globalStepIndex;
  final int stepInSec;
  final double stepTimeMs;
  final double stepMs;
  final Map<int, ChartNoteDto> notesByCol = {};
  final Map<int, ChartSustainPass> sustainByCol = {};
  final List<IndexedChartEvent> events = [];
  Color? activeFlashColor;
  double activeBlackoutAlpha = 0.0;
  Color? activeVignetteColor;
}

class _FlashSpan {
  const _FlashSpan({
    required this.startMs,
    required this.endMs,
    required this.color,
  });

  final double startMs;
  final double endMs;
  final Color color;
}

class _BlackoutSpan {
  const _BlackoutSpan({
    required this.startMs,
    required this.endMs,
    required this.alpha,
  });

  final double startMs;
  final double endMs;
  final double alpha;
}

class _VignetteSpan {
  const _VignetteSpan({
    required this.startMs,
    required this.endMs,
    required this.color,
  });

  final double startMs;
  final double endMs;
  final Color color;
}

StepCueKind classifyChartEvent(ChartEventDto event) {
  final lower = event.name.trim().toLowerCase();
  if (lower == 'switch camera' ||
      lower == 'camera slot' ||
      lower == 'set camera' ||
      lower == 'cambiar camara' ||
      lower == 'cambiar cámara' ||
      lower == 'focuscamera' ||
      lower == 'focus camera' ||
      lower == 'zoomcamera' ||
      lower == 'zoom camera' ||
      lower == 'camera follow pos' ||
      lower == 'camerafollowpos' ||
      lower == 'add camera zoom' ||
      lower == 'addcamera zoom' ||
      lower == 'add cam zoom' ||
      lower == 'camera movement' ||
      lower == 'cameramovement') {
    return StepCueKind.camera;
  }
  if (lower == 'camera vignette' ||
      lower == 'side glow' ||
      lower == 'vignette' ||
      lower == 'camera side glow' ||
      lower == 'brillo lateral' ||
      lower == 'viñeta camara' ||
      lower == 'viñeta cámara' ||
      lower == 'viñeta') {
    return StepCueKind.vignette;
  }
  if (lower == 'flash effect' ||
      lower == 'flash hud' ||
      lower == 'flash camera' ||
      lower == 'camera flash') {
    return StepCueKind.flash;
  }
  if (lower == 'preload sprite') return StepCueKind.preload;
  if (lower == 'change character') return StepCueKind.character;
  if (lower == 'ui blackout' ||
      lower == 'blackout' ||
      lower == 'screen fade' ||
      lower == 'camera fade' ||
      lower == 'hide ui' ||
      lower == 'show ui' ||
      lower == 'toggle ui' ||
      lower == 'fade ui' ||
      lower == 'hud fade' ||
      lower == 'hide hud' ||
      lower == 'show hud' ||
      lower == 'hide arrows' ||
      lower == 'show arrows' ||
      lower == 'toggle arrows' ||
      lower == 'fade arrows' ||
      lower == 'arrows fade' ||
      lower == 'hide strums' ||
      lower == 'show strums' ||
      lower == 'ocultar flechas' ||
      lower == 'mostrar flechas') {
    return StepCueKind.uiBlackout;
  }
  if (lower == 'play video' ||
      lower == 'playvideo' ||
      lower == 'play mp4' ||
      lower == 'video' ||
      lower == 'stop video' ||
      lower == 'stopvideo') {
    return StepCueKind.video;
  }
  if (lower == 'stage swap' || lower == 'swap stage') {
    final v1Lower = event.value1.toLowerCase();
    if (v1Lower.contains('player=') ||
        v1Lower.contains('opp=') ||
        v1Lower.contains('opponent=')) {
      return StepCueKind.character;
    }
    return StepCueKind.swap;
  }
  return StepCueKind.other;
}

Color parseHexColorOrWhite(String raw) {
  final clean = raw.trim().replaceFirst('#', '');
  try {
    if (clean.length == 6) {
      final value = int.parse(clean, radix: 16);
      return Color(0xFF000000 | value);
    }
    if (clean.length == 8) {
      final value = int.parse(clean, radix: 16);
      return Color(value);
    }
  } catch (_) {}
  return const Color(0xFFFFFFFF);
}

Map<String, String> _parseSemiKv(String raw) {
  if (raw.trim().isEmpty) return const {};
  final out = <String, String>{};
  for (final part in raw.split(';')) {
    final trimmed = part.trim();
    final idx = trimmed.indexOf('=');
    if (idx > 0) {
      final k = trimmed.substring(0, idx).trim().toLowerCase();
      final v = trimmed.substring(idx + 1).trim();
      out[k] = v;
    }
  }
  return out;
}

double computeChartTotalDurationMs(ChartSnapshotDto chart) {
  if (chart.sections.isEmpty) return chart.durationMs;
  final last = chart.sections.last;
  final safeBpm = last.bpm < 40.0 ? 40.0 : last.bpm;
  final stepMs = (60000.0 / safeBpm) / 4.0;
  return last.startMs + last.lengthInSteps * stepMs;
}

ChartTimelineResult buildChartTimeline(ChartSnapshotDto chart) {
  final steps = <_TempStepEntry>[];
  final sectionFirstStepIdx = <int, int>{};

  var globalStep = 0;
  for (final sec in chart.sections) {
    sectionFirstStepIdx[sec.index] = globalStep;
    final safeBpm = sec.bpm < 40.0 ? 40.0 : sec.bpm;
    final stepMs = (60000.0 / safeBpm) / 4.0;
    for (var s = 0; s < sec.lengthInSteps; s++) {
      steps.add(
        _TempStepEntry(
          section: sec,
          globalStepIndex: globalStep,
          stepInSec: s,
          stepTimeMs: sec.startMs + s * stepMs,
          stepMs: stepMs,
        ),
      );
      globalStep += 1;
    }
  }

  if (steps.isEmpty) {
    return ChartTimelineResult.empty;
  }

  int findClosestStepIndex(double timeMs) {
    var lo = 0;
    var hi = steps.length - 1;
    while (lo < hi) {
      final mid = (lo + hi) >> 1;
      if (steps[mid].stepTimeMs < timeMs) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    if (lo > 0 &&
        (steps[lo - 1].stepTimeMs - timeMs).abs() <=
            (steps[lo].stepTimeMs - timeMs).abs()) {
      return lo - 1;
    }
    return lo;
  }

  // 1. Asignar notas y propagar colas sustain entre secciones
  for (final note in chart.notes) {
    final originIdx = findClosestStepIndex(note.timeMs);
    final origin = steps[originIdx];
    final dir = note.direction.clamp(0, 3);
    final col = (note.isPlayer ? 4 : 0) + dir;

    origin.notesByCol[col] = note;

    if (note.sustainMs > origin.stepMs * 0.40) {
      final targetEndMs = note.timeMs + note.sustainMs;
      var endIdx = findClosestStepIndex(targetEndMs);
      if (endIdx <= originIdx) {
        final spanSteps = (note.sustainMs / origin.stepMs).round();
        endIdx = (originIdx + (spanSteps < 1 ? 1 : spanSteps))
            .clamp(0, steps.length - 1);
      }
      if (endIdx > originIdx) {
        origin.sustainByCol[col] = ChartSustainPass(
          direction: dir,
          kind: SustainSegmentKind.head,
          isPlayer: note.isPlayer,
        );
        for (var k = originIdx + 1; k <= endIdx; k++) {
          final kind = k == endIdx
              ? SustainSegmentKind.tail
              : SustainSegmentKind.body;
          steps[k].sustainByCol[col] = ChartSustainPass(
            direction: dir,
            kind: kind,
            isPlayer: note.isPlayer,
          );
        }
      }
    }
  }

  // 2. Mapear eventos a sus pasos `#` y spans visuales (Flash / Blackout / Viñeta)
  final flashSpans = <_FlashSpan>[];
  final blackoutSpans = <_BlackoutSpan>[];
  final vignetteSpans = <_VignetteSpan>[];
  final timelineEndMs = steps.last.stepTimeMs + steps.last.stepMs;

  double? activeBlackStartMs =
      (chart.introUi.startBlackout && chart.introUi.blackoutAlpha > 0.04)
          ? 0.0
          : null;
  var activeBlackAlpha = activeBlackStartMs != null
      ? chart.introUi.blackoutAlpha.clamp(0.0, 1.0)
      : 0.0;
  if (activeBlackStartMs != null && chart.introUi.revealOnSongStart) {
    final endMs =
        chart.introUi.revealDelayMs < 10.0 ? 10.0 : chart.introUi.revealDelayMs;
    blackoutSpans.add(
      _BlackoutSpan(startMs: 0.0, endMs: endMs, alpha: activeBlackAlpha),
    );
    activeBlackStartMs = null;
    activeBlackAlpha = 0.0;
  }

  double? activeVigStartMs;
  var activeVigColor = const Color(0xFFEF4444);

  for (var globalIdx = 0; globalIdx < chart.events.length; globalIdx++) {
    final ev = chart.events[globalIdx];
    final stepIdx = findClosestStepIndex(ev.timeMs);
    steps[stepIdx].events.add(IndexedChartEvent(globalIndex: globalIdx, event: ev));
    final kind = classifyChartEvent(ev);
    if (kind == StepCueKind.flash) {
      final params = _parseSemiKv(ev.value2);
      final durSec = double.tryParse(params['dur'] ?? '') ??
          double.tryParse(params['duration'] ?? '') ??
          double.tryParse(ev.value2.trim()) ??
          0.65;
      final endMs = double.tryParse(params['endms'] ?? '') ??
          double.tryParse(params['end_ms'] ?? '') ??
          (ev.timeMs + (durSec < 0.05 ? 0.05 : durSec) * 1000.0);
      flashSpans.add(
        _FlashSpan(
          startMs: ev.timeMs,
          endMs: endMs < ev.timeMs + 40.0 ? ev.timeMs + 40.0 : endMs,
          color: parseHexColorOrWhite(ev.value1),
        ),
      );
    }
  }

  final sortedEvents = [...chart.events]
    ..sort((a, b) => a.timeMs.compareTo(b.timeMs));
  for (final ev in sortedEvents) {
    final kind = classifyChartEvent(ev);
    if (kind == StepCueKind.uiBlackout) {
      final params = _parseSemiKv(ev.value2);
      final lower = ev.name.trim().toLowerCase();
      final v1Lower = ev.value1.trim().toLowerCase();
      final action = params['action']?.toLowerCase() ??
          ((lower == 'hide arrows' ||
                  lower == 'hide strums' ||
                  lower == 'ocultar flechas')
              ? 'hide_arrows'
              : (lower == 'show arrows' ||
                      lower == 'show strums' ||
                      lower == 'mostrar flechas')
                  ? 'show_arrows'
                  : (v1Lower.isEmpty ? lower : v1Lower));

      final blackParsed = double.tryParse(params['black'] ?? '');
      if (action == 'show' ||
          action == 'reveal' ||
          action == 'show ui' ||
          action == 'show hud' ||
          (blackParsed != null && blackParsed <= 0.04 && action != 'intro')) {
        if (activeBlackStartMs != null && ev.timeMs >= activeBlackStartMs) {
          blackoutSpans.add(
            _BlackoutSpan(
              startMs: activeBlackStartMs,
              endMs: ev.timeMs,
              alpha: activeBlackAlpha,
            ),
          );
          activeBlackStartMs = null;
          activeBlackAlpha = 0.0;
        }
      } else if (action != 'hide_arrows' &&
          action != 'show_arrows' &&
          action != 'toggle_arrows') {
        final blackVal =
            blackParsed ?? ((action == 'hide' || action == 'intro') ? 1.0 : 0.0);
        if (blackVal > 0.04) {
          final onStart = params['onstart'] == '1' ||
              params['onstart'] == 'true' ||
              action == 'intro';
          final explicitEnd = double.tryParse(params['endms'] ?? '') ??
              double.tryParse(params['end_ms'] ?? '');
          final startMs = action == 'intro' ? 0.0 : ev.timeMs;
          final revealAt = double.tryParse(params['revealms'] ?? '') ?? 0.0;
          if (explicitEnd != null && explicitEnd > startMs) {
            blackoutSpans.add(
              _BlackoutSpan(
                startMs: startMs,
                endMs: explicitEnd,
                alpha: blackVal.clamp(0.0, 1.0),
              ),
            );
            activeBlackStartMs = null;
          } else if (onStart && revealAt > 0.0) {
            blackoutSpans.add(
              _BlackoutSpan(
                startMs: 0.0,
                endMs: revealAt,
                alpha: blackVal.clamp(0.0, 1.0),
              ),
            );
            activeBlackStartMs = null;
          } else {
            if (activeBlackStartMs != null && ev.timeMs > activeBlackStartMs) {
              blackoutSpans.add(
                _BlackoutSpan(
                  startMs: activeBlackStartMs,
                  endMs: ev.timeMs,
                  alpha: activeBlackAlpha,
                ),
              );
            }
            activeBlackStartMs = startMs;
            activeBlackAlpha = blackVal.clamp(0.0, 1.0);
          }
        }
      }
    } else if (kind == StepCueKind.vignette) {
      final params = _parseSemiKv(ev.value2);
      final v1Lower = ev.value1.trim().toLowerCase();
      final action = params['action']?.toLowerCase() ?? v1Lower;
      final alphaVal = double.tryParse(params['alpha'] ?? '');
      final off = action == 'off' ||
          action == 'hide' ||
          action == 'clear' ||
          action == 'none' ||
          params['enabled'] == '0' ||
          params['enabled'] == 'false' ||
          (alphaVal != null && alphaVal <= 0.01);
      if (off) {
        if (activeVigStartMs != null && ev.timeMs >= activeVigStartMs) {
          vignetteSpans.add(
            _VignetteSpan(
              startMs: activeVigStartMs,
              endMs: ev.timeMs,
              color: activeVigColor,
            ),
          );
          activeVigStartMs = null;
        }
      } else {
        final trimmed = ev.value1.trim();
        final rawCol =
            params['color'] ?? (trimmed.startsWith('#') ? trimmed : '#EF4444');
        final col = parseHexColorOrWhite(rawCol);
        final explicitEnd = double.tryParse(params['endms'] ?? '') ??
            double.tryParse(params['end_ms'] ?? '');
        if (explicitEnd != null && explicitEnd > ev.timeMs) {
          vignetteSpans.add(
            _VignetteSpan(startMs: ev.timeMs, endMs: explicitEnd, color: col),
          );
          activeVigStartMs = null;
        } else {
          if (activeVigStartMs != null && ev.timeMs > activeVigStartMs) {
            vignetteSpans.add(
              _VignetteSpan(
                startMs: activeVigStartMs,
                endMs: ev.timeMs,
                color: activeVigColor,
              ),
            );
          }
          activeVigStartMs = ev.timeMs;
          activeVigColor = col;
        }
      }
    }
  }

  if (activeBlackStartMs != null) {
    blackoutSpans.add(
      _BlackoutSpan(
        startMs: activeBlackStartMs,
        endMs: timelineEndMs,
        alpha: activeBlackAlpha,
      ),
    );
  }
  if (activeVigStartMs != null) {
    vignetteSpans.add(
      _VignetteSpan(
        startMs: activeVigStartMs,
        endMs: timelineEndMs,
        color: activeVigColor,
      ),
    );
  }

  if (flashSpans.isNotEmpty ||
      blackoutSpans.isNotEmpty ||
      vignetteSpans.isNotEmpty) {
    for (final entry in steps) {
      for (final sp in flashSpans.reversed) {
        if (entry.stepTimeMs >= sp.startMs - entry.stepMs * 0.45 &&
            entry.stepTimeMs <= sp.endMs + entry.stepMs * 0.25) {
          entry.activeFlashColor = sp.color;
          break;
        }
      }
      for (final sp in blackoutSpans.reversed) {
        if (entry.stepTimeMs >= sp.startMs - entry.stepMs * 0.45 &&
            entry.stepTimeMs < sp.endMs - entry.stepMs * 0.20) {
          entry.activeBlackoutAlpha = sp.alpha;
          break;
        }
      }
      for (final sp in vignetteSpans.reversed) {
        if (entry.stepTimeMs >= sp.startMs - entry.stepMs * 0.45 &&
            entry.stepTimeMs < sp.endMs - entry.stepMs * 0.20) {
          entry.activeVignetteColor = sp.color;
          break;
        }
      }
    }
  }

  // 3. Emitir filas finales con SectionHeader y conectores de sustain entre secciones
  final rows = <ChartTimelineRow>[];
  final sectionPositions = <int, int>{};
  final stepLookup = <ChartStepLookupEntry>[];

  for (var idx = 0; idx < chart.sections.length; idx++) {
    final sec = chart.sections[idx];
    final firstStepIdx = sectionFirstStepIdx[sec.index] ?? 0;
    final nextFirstStepIdx = idx + 1 < chart.sections.length
        ? (sectionFirstStepIdx[chart.sections[idx + 1].index] ?? steps.length)
        : steps.length;

    final crossingCols = <int>{};
    if (firstStepIdx > 0 && firstStepIdx < steps.length) {
      final firstStep = steps[firstStepIdx];
      firstStep.sustainByCol.forEach((col, pass) {
        if (pass.kind == SustainSegmentKind.body ||
            pass.kind == SustainSegmentKind.tail) {
          crossingCols.add(col);
        }
      });
    }

    var cueCount = 0;
    for (var sIdx = firstStepIdx; sIdx < nextFirstStepIdx; sIdx++) {
      cueCount += steps[sIdx].events.length;
    }

    sectionPositions[sec.index] = rows.length;
    rows.add(
      ChartSectionHeaderRow(
        section: sec,
        crossingCols: crossingCols,
        sectionCueCount: cueCount,
      ),
    );

    for (var sIdx = firstStepIdx; sIdx < nextFirstStepIdx; sIdx++) {
      final st = steps[sIdx];
      final kinds = <StepCueKind>[];
      for (final indexed in st.events) {
        final kind = classifyChartEvent(indexed.event);
        if (!kinds.contains(kind)) kinds.add(kind);
      }
      final stepRow = ChartStepRow(
        section: st.section,
        globalStepIndex: st.globalStepIndex,
        stepInSec: st.stepInSec,
        stepTimeMs: st.stepTimeMs,
        stepMs: st.stepMs,
        rowNotesByCol: st.notesByCol,
        sustainPassesByCol: st.sustainByCol,
        rowEvents: st.events,
        eventKinds: kinds,
        activeFlashColor: st.activeFlashColor,
        activeBlackoutAlpha: st.activeBlackoutAlpha,
        activeVignetteColor: st.activeVignetteColor,
      );
      stepLookup.add(
        ChartStepLookupEntry(rowIndex: rows.length, stepRow: stepRow),
      );
      rows.add(stepRow);
    }
  }

  return ChartTimelineResult(
    rows: rows,
    sectionPositions: sectionPositions,
    stepLookup: stepLookup,
    totalDurationMs: computeChartTotalDurationMs(chart),
  );
}

ChartPlayheadTarget? resolveChartPlayheadTarget(
  List<ChartStepLookupEntry> stepLookup,
  double songPosMs,
) {
  if (stepLookup.isEmpty) return null;
  final clampedMs = songPosMs < 0.0 ? 0.0 : songPosMs;
  var lo = 0;
  var hi = stepLookup.length - 1;
  while (lo < hi) {
    final mid = (lo + hi + 1) >> 1;
    if (stepLookup[mid].stepRow.stepTimeMs <= clampedMs) {
      lo = mid;
    } else {
      hi = mid - 1;
    }
  }
  final entry = stepLookup[lo];
  final row = entry.stepRow;
  final stepMs = row.stepMs < 1.0 ? 1.0 : row.stepMs;
  final frac = ((clampedMs - row.stepTimeMs) / stepMs).clamp(0.0, 1.0);
  return ChartPlayheadTarget(
    rowIndex: entry.rowIndex,
    stepRow: row,
    stepFraction: frac,
  );
}

String formatChartTimeMs(double ms) {
  final safeMs = ms < 0.0 ? 0.0 : ms;
  final totalSec = safeMs ~/ 1000;
  final min = (totalSec ~/ 60).toString().padLeft(2, '0');
  final sec = (totalSec % 60).toString().padLeft(2, '0');
  final centi = ((safeMs % 1000.0) ~/ 10).clamp(0, 99).toString().padLeft(2, '0');
  return '$min:$sec.$centi';
}
