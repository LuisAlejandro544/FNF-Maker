// Archivo: flutter_ui/lib/screens/chart_screen.dart
// Propósito: Coordinador principal del Editor Manual de Chart (8 carriles) migrado a
// Flutter 3.50 / Dart 3.14. Memoiza la línea de tiempo y alturas exactas de fila (30/34 px)
// para mantener el hilo reproductor a 60 Hz sin reconstruir la lista, gestiona los diálogos
// de Diálogos Previos en Flutter y delega los popups SAF/Lua nativos al host Android.

import 'package:material_ui/material_ui.dart';
import '../bridge/studio_bridge.dart';
import '../models/chart_timeline_models.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/chart/chart_timeline_grid.dart';
import '../widgets/chart/chart_tools_panel.dart';
import '../widgets/dialogue/dialogue_editor_dialog.dart';

class ChartScreen extends StatefulWidget {
  const ChartScreen({
    super.key,
    required this.bridge,
  });

  final StudioBridge bridge;

  @override
  State<ChartScreen> createState() => _ChartScreenState();
}

class _ChartScreenState extends State<ChartScreen> {
  static const double _sectionHeaderHeight = 30.0;
  static const double _stepRowHeight = 34.0;

  late final ScrollController _scrollController;

  int _selectedSustainSteps = 0;
  NoteSpecialType _selectedNoteType = NoteSpecialType.normal;
  int _selectedSectionIdx = 0;
  bool _followThread = true;

  ChartSnapshotDto? _memoChart;
  ChartTimelineResult _timeline = ChartTimelineResult.empty;
  List<double> _rowTopOffsets = const [];
  List<double> _rowHeights = const [];

  @override
  void initState() {
    super.initState();
    _scrollController = ScrollController();
    _rebuildTimelineIfNeeded(widget.bridge.payload.chart);
    widget.bridge.chartPlayheadNotifier.addListener(_onPlayheadTick);
  }

  @override
  void dispose() {
    widget.bridge.chartPlayheadNotifier.removeListener(_onPlayheadTick);
    _scrollController.dispose();
    super.dispose();
  }

  void _rebuildTimelineIfNeeded(ChartSnapshotDto chart) {
    if (identical(_memoChart, chart)) return;
    _memoChart = chart;
    final built = buildChartTimeline(chart);
    final tops = List<double>.filled(built.rows.length, 0.0);
    final heights = List<double>.filled(built.rows.length, _stepRowHeight);
    double cursor = 0.0;
    for (int i = 0; i < built.rows.length; i++) {
      final row = built.rows[i];
      final double h =
          row is ChartSectionHeaderRow ? _sectionHeaderHeight : _stepRowHeight;
      tops[i] = cursor;
      heights[i] = h;
      cursor += h;
    }
    _timeline = built;
    _rowTopOffsets = tops;
    _rowHeights = heights;
  }

  void _onPlayheadTick() {
    if (!mounted) return;
    final payload = widget.bridge.payload;
    if (!payload.isPreviewPlaying || !_followThread) return;
    if (!_scrollController.hasClients) return;
    if (_scrollController.position.isScrollingNotifier.value) return;

    final ph = widget.bridge.chartPlayheadNotifier.value;
    final target = resolveChartPlayheadTarget(_timeline.stepLookup, ph.posMs);
    if (target == null) return;

    if (_selectedSectionIdx != target.stepRow.section.index) {
      setState(() {
        _selectedSectionIdx = target.stepRow.section.index;
      });
    }

    if (target.rowIndex < 0 || target.rowIndex >= _rowTopOffsets.length) return;
    final double threadAbsY = _rowTopOffsets[target.rowIndex] +
        target.stepFraction * _rowHeights[target.rowIndex];
    final double curOffset = _scrollController.offset;
    final double viewportH = _scrollController.position.viewportDimension;
    if (viewportH <= 1.0) return;

    final double anchorY = viewportH * 0.40;
    final double relY = threadAbsY - curOffset;
    if (relY > anchorY + 0.75 || relY < 0.0) {
      final double maxScroll = _scrollController.position.maxScrollExtent;
      final double targetScroll = (threadAbsY - anchorY).clamp(0.0, maxScroll);
      if ((targetScroll - curOffset).abs() > 0.75) {
        _scrollController.jumpTo(targetScroll);
      }
    }
  }

  void _scrollToRow(int rowIndex, {bool animate = true}) {
    if (!_scrollController.hasClients) return;
    if (rowIndex < 0 || rowIndex >= _rowTopOffsets.length) return;
    final double maxScroll = _scrollController.position.maxScrollExtent;
    final double target = _rowTopOffsets[rowIndex].clamp(0.0, maxScroll);
    if (animate) {
      _scrollController.animateTo(
        target,
        duration: const Duration(milliseconds: 220),
        curve: Curves.easeOut,
      );
    } else {
      _scrollController.jumpTo(target);
    }
  }

  void _updateLocalPlayhead(double posMs, {required bool isPlaying}) {
    final current = widget.bridge.chartPlayheadNotifier.value;
    final double dur = current.durationMs > _timeline.totalDurationMs
        ? current.durationMs
        : _timeline.totalDurationMs;
    widget.bridge.chartPlayheadNotifier.value = ChartPlayheadSnapshot(
      posMs: posMs < 0.0 ? 0.0 : posMs,
      durationMs: dur,
      isPlaying: isPlaying,
    );
  }

  void _playOrPausePlayhead() {
    final payload = widget.bridge.payload;
    final ph = widget.bridge.chartPlayheadNotifier.value;
    final double dur = ph.durationMs > _timeline.totalDurationMs
        ? ph.durationMs
        : _timeline.totalDurationMs;

    if (payload.isPreviewPlaying) {
      widget.bridge.setAudioPreviewTransport(play: false, seekMs: -1.0);
    } else if (dur > 0.0 && ph.posMs >= dur - 25.0) {
      _updateLocalPlayhead(0.0, isPlaying: true);
      setState(() => _selectedSectionIdx = 0);
      if (_followThread) _scrollToRow(0, animate: false);
      widget.bridge.setAudioPreviewTransport(play: true, seekMs: 0.0);
    } else {
      widget.bridge.setAudioPreviewTransport(play: true, seekMs: -1.0);
    }
  }

  void _playFromSection(double startMs) {
    _updateLocalPlayhead(startMs, isPlaying: true);
    final target = resolveChartPlayheadTarget(_timeline.stepLookup, startMs);
    if (target != null) {
      setState(() => _selectedSectionIdx = target.stepRow.section.index);
      if (_followThread) {
        _scrollToRow((target.rowIndex - 2).clamp(0, _rowTopOffsets.length - 1));
      }
    }
    widget.bridge.setAudioPreviewTransport(play: true, seekMs: startMs);
  }

  void _rewindToStart() {
    final bool wasPlaying = widget.bridge.payload.isPreviewPlaying;
    _updateLocalPlayhead(0.0, isPlaying: wasPlaying);
    setState(() => _selectedSectionIdx = 0);
    if (_followThread) _scrollToRow(0);
    widget.bridge.setAudioPreviewTransport(play: wasPlaying, seekMs: 0.0);
  }

  void _toggleFollowPlayhead() {
    final bool next = !_followThread;
    setState(() => _followThread = next);
    if (next) {
      final ph = widget.bridge.chartPlayheadNotifier.value;
      final target = resolveChartPlayheadTarget(_timeline.stepLookup, ph.posMs);
      if (target != null) {
        setState(() => _selectedSectionIdx = target.stepRow.section.index);
        _scrollToRow(
          (target.rowIndex - 3).clamp(0, _rowTopOffsets.length - 1),
        );
      }
    }
  }

  void _scrubPlayheadMs(double targetMs) {
    final bool playing = widget.bridge.payload.isPreviewPlaying;
    _updateLocalPlayhead(targetMs, isPlaying: playing);
    final target = resolveChartPlayheadTarget(_timeline.stepLookup, targetMs);
    if (target != null) {
      setState(() => _selectedSectionIdx = target.stepRow.section.index);
      if (_followThread) {
        _scrollToRow(
          (target.rowIndex - 3).clamp(0, _rowTopOffsets.length - 1),
          animate: false,
        );
      }
    }
    widget.bridge.setAudioPreviewTransport(play: playing, seekMs: targetMs);
  }

  void _seekPlayheadToStepMs(double stepTimeMs) {
    final bool playing = widget.bridge.payload.isPreviewPlaying;
    _updateLocalPlayhead(stepTimeMs, isPlaying: playing);
    final target = resolveChartPlayheadTarget(_timeline.stepLookup, stepTimeMs);
    if (target != null) {
      setState(() => _selectedSectionIdx = target.stepRow.section.index);
    }
    widget.bridge.setAudioPreviewTransport(play: playing, seekMs: stepTimeMs);
  }

  Future<void> _openDialogueDialog() async {
    await showDialog<void>(
      context: context,
      barrierDismissible: true,
      builder: (ctx) => DialogueEditorDialog(bridge: widget.bridge),
    );
  }

  @override
  Widget build(BuildContext context) {
    final StudioProjectPayload payload = widget.bridge.payload;
    final ChartSnapshotDto chart = payload.chart;
    _rebuildTimelineIfNeeded(chart);

    ChartSectionDto? activeSection;
    if (chart.sections.isNotEmpty) {
      if (_selectedSectionIdx >= 0 &&
          _selectedSectionIdx < chart.sections.length) {
        activeSection = chart.sections[_selectedSectionIdx];
      } else {
        activeSection = chart.sections.first;
      }
    }

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        left: false,
        right: false,
        child: Padding(
          padding: const EdgeInsets.all(10),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                flex: 31,
                child: ChartToolsPanel(
                  chart: chart,
                  dialogue: payload.dialogue,
                  videos: payload.videos,
                  activeSection: activeSection,
                  selectedSustainSteps: _selectedSustainSteps,
                  selectedNoteType: _selectedNoteType,
                  selectedSectionIdx: _selectedSectionIdx,
                  sectionPositions: _timeline.sectionPositions,
                  audioPreviewPlaying: payload.isPreviewPlaying,
                  followThread: _followThread,
                  playheadNotifier: widget.bridge.chartPlayheadNotifier,
                  stepLookup: _timeline.stepLookup,
                  onImportChart: widget.bridge.importChart,
                  onExportChartJson: widget.bridge.exportChartJson,
                  onOpenDetailsDialog: widget.bridge.openChartDetailsDialog,
                  onOpenDialogueDialog: _openDialogueDialog,
                  onOpenVideosDialog: widget.bridge.openVideosDialog,
                  onOpenStageEventsScript: widget.bridge.openStageEventsScript,
                  onRestoreDemoChart: widget.bridge.restoreDemoChart,
                  onSetChartBpm: widget.bridge.setChartBpm,
                  onSelectSustainSteps: (steps) =>
                      setState(() => _selectedSustainSteps = steps),
                  onSelectNoteType: (nType) =>
                      setState(() => _selectedNoteType = nType),
                  onPlayOrPausePlayhead: _playOrPausePlayhead,
                  onPlayFromSection: _playFromSection,
                  onRewindPlayheadToStart: _rewindToStart,
                  onToggleFollowPlayhead: _toggleFollowPlayhead,
                  onOpenCueAtPlayhead: () {
                    final ph = widget.bridge.chartPlayheadNotifier.value;
                    final target =
                        resolveChartPlayheadTarget(_timeline.stepLookup, ph.posMs);
                    if (target != null) {
                      widget.bridge.openChartStepCueDialog(
                        target.stepRow.globalStepIndex,
                      );
                    }
                  },
                  onAddSection: (mustHit) {
                    setState(() => _selectedSectionIdx = chart.sections.length);
                    widget.bridge.addChartSection(mustHit: mustHit);
                  },
                  onSelectSection: (secIndex, rowIdx) {
                    setState(() => _selectedSectionIdx = secIndex);
                    _scrollToRow(rowIdx);
                  },
                  songs: payload.songs,
                  activeSongIndex: payload.activeSongIndex,
                  onSelectSong: (songIdx) {
                    setState(() => _selectedSectionIdx = 0);
                    widget.bridge.selectWeekSong(songIdx);
                  },
                  onCreateFullSongScene: () {
                    setState(() => _selectedSectionIdx = 0);
                    widget.bridge.addWeekSong(
                      title: 'Canción ${payload.songs.length + 1}',
                      copyStageFromActive: true,
                    );
                  },
                  onOpenAudio: () => widget.bridge.navigateToScreen('audio'),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                flex: 69,
                child: ChartTimelineGrid(
                  timeline: _timeline,
                  rowTopOffsets: _rowTopOffsets,
                  rowHeights: _rowHeights,
                  scrollController: _scrollController,
                  stageCamera: payload.stageCamera,
                  audioPreviewPlaying: payload.isPreviewPlaying,
                  followThread: _followThread,
                  playheadNotifier: widget.bridge.chartPlayheadNotifier,
                  onPlayOrPausePlayhead: _playOrPausePlayhead,
                  onRewindPlayheadToStart: _rewindToStart,
                  onToggleFollowPlayhead: _toggleFollowPlayhead,
                  onScrubPlayheadMs: _scrubPlayheadMs,
                  onSeekPlayheadAndKeep: _seekPlayheadToStepMs,
                  onToggleSectionMustHit: widget.bridge.toggleSectionMustHit,
                  onSetSectionCameraSlot: widget.bridge.setSectionCameraSlot,
                  onSelectSection: (secIdx) {
                    if (_selectedSectionIdx != secIdx) {
                      setState(() => _selectedSectionIdx = secIdx);
                    }
                  },
                  onToggleChartNote: (sec, step, col) {
                    widget.bridge.toggleChartNote(
                      secIndex: sec,
                      stepInSec: step,
                      col0To7: col,
                      sustainSteps: _selectedSustainSteps,
                      noteType: _selectedNoteType.key,
                    );
                  },
                  onOpenStepCueDialog: (row) {
                    widget.bridge.openChartStepCueDialog(row.globalStepIndex);
                  },
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
