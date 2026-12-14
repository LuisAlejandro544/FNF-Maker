// Archivo: flutter_ui/lib/widgets/chart/chart_timeline_grid.dart
// Propósito: Rejilla vertical continua del Editor de Chart (8 carriles: 4 Oponente + 4 Jugador)
// en Flutter: barra superior de transporte, cabecera fija, filas optimizadas (`ListView.builder`),
// selector de cámara (`Auto / Cam N`) por sección, turno `Jugador / Oponente` e hilo a 60 Hz.

import 'package:flutter/foundation.dart';
import 'package:material_ui/material_ui.dart';
import '../../models/chart_models.dart';
import '../../models/chart_timeline_models.dart';
import '../../theme/studio_theme.dart';
import 'chart_playhead_overlay.dart';
import 'chart_step_row_painter.dart';

class ChartTimelineGrid extends StatelessWidget {
  const ChartTimelineGrid({
    super.key,
    required this.timeline,
    required this.rowTopOffsets,
    required this.rowHeights,
    required this.scrollController,
    required this.stageCamera,
    required this.audioPreviewPlaying,
    required this.followThread,
    required this.playheadNotifier,
    required this.onPlayOrPausePlayhead,
    required this.onRewindPlayheadToStart,
    required this.onToggleFollowPlayhead,
    required this.onScrubPlayheadMs,
    required this.onSeekPlayheadAndKeep,
    required this.onToggleSectionMustHit,
    required this.onSetSectionCameraSlot,
    required this.onSelectSection,
    required this.onToggleChartNote,
    required this.onOpenStepCueDialog,
  });

  final ChartTimelineResult timeline;
  final List<double> rowTopOffsets;
  final List<double> rowHeights;
  final ScrollController scrollController;
  final StageCameraSummaryDto stageCamera;
  final bool audioPreviewPlaying;
  final bool followThread;
  final ValueListenable<ChartPlayheadSnapshot> playheadNotifier;
  final VoidCallback onPlayOrPausePlayhead;
  final VoidCallback onRewindPlayheadToStart;
  final VoidCallback onToggleFollowPlayhead;
  final ValueChanged<double> onScrubPlayheadMs;
  final ValueChanged<double> onSeekPlayheadAndKeep;
  final ValueChanged<int> onToggleSectionMustHit;
  final void Function(int secIndex, int? cameraSlot) onSetSectionCameraSlot;
  final ValueChanged<int> onSelectSection;
  final void Function(int secIndex, int stepInSec, int col0To7)
      onToggleChartNote;
  final ValueChanged<ChartStepRow> onOpenStepCueDialog;

  @override
  Widget build(BuildContext context) {
    final rows = timeline.rows;

    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      clipBehavior: Clip.antiAlias,
      child: Column(
        children: [
          _ChartPlayheadTransportBar(
            audioPreviewPlaying: audioPreviewPlaying,
            followThread: followThread,
            chartDurationMs: timeline.totalDurationMs,
            stepLookup: timeline.stepLookup,
            playheadNotifier: playheadNotifier,
            onPlayOrPause: onPlayOrPausePlayhead,
            onRewindToStart: onRewindPlayheadToStart,
            onToggleFollow: onToggleFollowPlayhead,
            onScrubMs: onScrubPlayheadMs,
          ),
          const Divider(height: 1, thickness: 1, color: StudioColors.borderSubtle),
          // Cabecera fija de carriles y columna # / Eventos
          Container(
            color: StudioColors.bgCardElevated,
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
            child: Row(
              children: [
                const SizedBox(
                  width: 52,
                  child: Column(
                    children: [
                      Text(
                        '# Ev.',
                        style: TextStyle(
                          color: StudioColors.orange,
                          fontSize: 10,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                      Text(
                        'mantener=hilo',
                        maxLines: 1,
                        softWrap: false,
                        overflow: TextOverflow.clip,
                        style: TextStyle(
                          color: StudioColors.textSecondary,
                          fontSize: 7,
                        ),
                      ),
                    ],
                  ),
                ),
                const Expanded(
                  child: _LaneGroupHeader(
                    title: 'OPONENTE',
                    titleColor: Color(0xFFEF4444),
                  ),
                ),
                const SizedBox(width: 8),
                const Expanded(
                  child: _LaneGroupHeader(
                    title: 'JUGADOR',
                    titleColor: StudioColors.emerald,
                  ),
                ),
              ],
            ),
          ),
          const Divider(height: 1, thickness: 1, color: StudioColors.borderSubtle),
          Expanded(
            child: ColoredBox(
              color: StudioColors.bgCanvas,
              child: Stack(
                children: [
                  ListView.builder(
                    controller: scrollController,
                    itemCount: rows.length,
                    itemBuilder: (context, index) {
                      final row = rows[index];
                      return switch (row) {
                        ChartSectionHeaderRow() => _ChartSectionHeaderWidget(
                            key: ValueKey('sec_${row.section.index}'),
                            row: row,
                            stageCamera: stageCamera,
                            onToggleSectionMustHit: () =>
                                onToggleSectionMustHit(row.section.index),
                            onSetSectionCameraSlot: (camSlot) =>
                                onSetSectionCameraSlot(
                              row.section.index,
                              camSlot,
                            ),
                          ),
                        ChartStepRow() => ChartStepTimelineRow(
                            key: ValueKey('step_${row.globalStepIndex}'),
                            row: row,
                            onSelectSection: onSelectSection,
                            onToggleChartNote: onToggleChartNote,
                            onOpenStepCueDialog: onOpenStepCueDialog,
                            onSeekToStep: () =>
                                onSeekPlayheadAndKeep(row.stepTimeMs),
                          ),
                      };
                    },
                  ),
                  ChartPlayheadThreadOverlay(
                    scrollController: scrollController,
                    playheadNotifier: playheadNotifier,
                    stepLookup: timeline.stepLookup,
                    rowTopOffsets: rowTopOffsets,
                    rowHeights: rowHeights,
                    audioPreviewPlaying: audioPreviewPlaying,
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _LaneGroupHeader extends StatelessWidget {
  const _LaneGroupHeader({
    required this.title,
    required this.titleColor,
  });

  final String title;
  final Color titleColor;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Text(
          title,
          style: TextStyle(
            color: titleColor,
            fontSize: 10,
            fontWeight: FontWeight.w800,
          ),
        ),
        Row(
          children: [
            for (int i = 0; i < 4; i++)
              Expanded(
                child: Center(
                  child: Text(
                    chartLaneArrows[i],
                    style: TextStyle(
                      color: chartLaneColors[i],
                      fontSize: 12,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ),
              ),
          ],
        ),
      ],
    );
  }
}

class _ChartPlayheadTransportBar extends StatelessWidget {
  const _ChartPlayheadTransportBar({
    required this.audioPreviewPlaying,
    required this.followThread,
    required this.chartDurationMs,
    required this.stepLookup,
    required this.playheadNotifier,
    required this.onPlayOrPause,
    required this.onRewindToStart,
    required this.onToggleFollow,
    required this.onScrubMs,
  });

  final bool audioPreviewPlaying;
  final bool followThread;
  final double chartDurationMs;
  final List<ChartStepLookupEntry> stepLookup;
  final ValueListenable<ChartPlayheadSnapshot> playheadNotifier;
  final VoidCallback onPlayOrPause;
  final VoidCallback onRewindToStart;
  final VoidCallback onToggleFollow;
  final ValueChanged<double> onScrubMs;

  @override
  Widget build(BuildContext context) {
    return Container(
      color: StudioColors.bgCardElevated.withValues(alpha: 0.72),
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      child: Row(
        children: [
          InkWell(
            borderRadius: BorderRadius.circular(7),
            onTap: onPlayOrPause,
            child: Container(
              width: 28,
              height: 28,
              decoration: BoxDecoration(
                color: audioPreviewPlaying
                    ? StudioColors.amber
                    : StudioColors.emerald,
                borderRadius: BorderRadius.circular(7),
              ),
              child: Icon(
                audioPreviewPlaying
                    ? Icons.pause_rounded
                    : Icons.play_arrow_rounded,
                color: const Color(0xFF0A1410),
                size: 16,
              ),
            ),
          ),
          const SizedBox(width: 5),
          InkWell(
            borderRadius: BorderRadius.circular(6),
            onTap: onRewindToStart,
            child: const SizedBox(
              width: 26,
              height: 26,
              child: Icon(
                Icons.skip_previous_rounded,
                color: StudioColors.textSecondary,
                size: 16,
              ),
            ),
          ),
          const SizedBox(width: 5),
          InkWell(
            borderRadius: BorderRadius.circular(7),
            onTap: onToggleFollow,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 4),
              decoration: BoxDecoration(
                color: followThread
                    ? StudioColors.orange.withValues(alpha: 0.16)
                    : StudioColors.bgCard,
                borderRadius: BorderRadius.circular(7),
                border: Border.all(
                  color: followThread
                      ? StudioColors.orange
                      : StudioColors.borderSubtle,
                ),
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Icon(
                    followThread
                        ? Icons.gps_fixed_rounded
                        : Icons.gps_off_rounded,
                    size: 12,
                    color: followThread
                        ? StudioColors.orange
                        : StudioColors.textSecondary,
                  ),
                  const SizedBox(width: 3),
                  Text(
                    followThread ? 'Seguir' : 'Libre',
                    maxLines: 1,
                    softWrap: false,
                    style: TextStyle(
                      color: followThread
                          ? StudioColors.orange
                          : StudioColors.textSecondary,
                      fontSize: 10,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(width: 5),
          Expanded(
            child: ValueListenableBuilder<ChartPlayheadSnapshot>(
              valueListenable: playheadNotifier,
              builder: (context, ph, _) {
                final double effectiveDur =
                    (ph.durationMs > chartDurationMs
                            ? ph.durationMs
                            : chartDurationMs)
                        .clamp(1.0, double.infinity);
                final double frac = (ph.posMs / effectiveDur).clamp(0.0, 1.0);
                final target = resolveChartPlayheadTarget(stepLookup, ph.posMs);
                final int stepInSec = target?.stepRow.stepInSec ?? 0;
                final Color accent = audioPreviewPlaying
                    ? StudioColors.emerald
                    : StudioColors.orange;

                return Row(
                  children: [
                    Expanded(
                      child: SliderTheme(
                        data: SliderTheme.of(context).copyWith(
                          trackHeight: 4,
                          thumbShape: const RoundSliderThumbShape(
                            enabledThumbRadius: 6,
                          ),
                          overlayShape: const RoundSliderOverlayShape(
                            overlayRadius: 12,
                          ),
                        ),
                        child: SizedBox(
                          height: 24,
                          child: Slider(
                            value: frac,
                            activeColor: accent,
                            inactiveColor: StudioColors.borderSubtle,
                            onChanged: (nextFrac) =>
                                onScrubMs(nextFrac * effectiveDur),
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    Text(
                      '${formatChartTimeMs(ph.posMs)} / #$stepInSec',
                      maxLines: 1,
                      softWrap: false,
                      style: const TextStyle(
                        color: StudioColors.textPrimary,
                        fontSize: 10,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}

class _ChartSectionHeaderWidget extends StatelessWidget {
  const _ChartSectionHeaderWidget({
    super.key,
    required this.row,
    required this.stageCamera,
    required this.onToggleSectionMustHit,
    required this.onSetSectionCameraSlot,
  });

  final ChartSectionHeaderRow row;
  final StageCameraSummaryDto stageCamera;
  final VoidCallback onToggleSectionMustHit;
  final ValueChanged<int?> onSetSectionCameraSlot;

  @override
  Widget build(BuildContext context) {
    final sec = row.section;
    final slots = stageCamera.resolvedCameras;
    final int? slotIdx = sec.cameraSlot;
    final String slotLabel = slotIdx == null ? 'Auto' : 'Cam $slotIdx';

    return Container(
      height: 30,
      color: StudioColors.bgCardElevated.withValues(alpha: 0.92),
      child: Stack(
        children: [
          if (row.crossingCols.isNotEmpty)
            Positioned.fill(
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 8),
                child: Row(
                  children: [
                    const SizedBox(width: 52),
                    Expanded(
                      child: Row(
                        children: [
                          for (int c = 0; c < 4; c++) ...[
                            if (c > 0) const SizedBox(width: 3),
                            Expanded(
                              child: row.crossingCols.contains(c)
                                  ? SustainConnectorStrip(laneIndex: c)
                                  : const SizedBox.shrink(),
                            ),
                          ],
                        ],
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Row(
                        children: [
                          for (int c = 4; c < 8; c++) ...[
                            if (c > 4) const SizedBox(width: 3),
                            Expanded(
                              child: row.crossingCols.contains(c)
                                  ? SustainConnectorStrip(laneIndex: c - 4)
                                  : const SizedBox.shrink(),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 10),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Row(
                  children: [
                    Text(
                      'Sec ${sec.index + 1} · ${(sec.startMs / 1000.0).toStringAsFixed(2)}s · ${sec.bpm.round()} BPM',
                      style: const TextStyle(
                        color: StudioColors.textPrimary,
                        fontSize: 11,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    if (row.sectionCueCount > 0) ...[
                      const SizedBox(width: 6),
                      Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 5,
                          vertical: 1,
                        ),
                        decoration: BoxDecoration(
                          color: StudioColors.orange.withValues(alpha: 0.20),
                          borderRadius: BorderRadius.circular(4),
                        ),
                        child: Text(
                          '${row.sectionCueCount} ev.',
                          style: const TextStyle(
                            color: StudioColors.orange,
                            fontSize: 9,
                            fontWeight: FontWeight.w800,
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
                Row(
                  children: [
                    PopupMenuButton<int>(
                      tooltip: 'Cámara de la sección',
                      padding: EdgeInsets.zero,
                      onSelected: (selected) {
                        onSetSectionCameraSlot(selected < 0 ? null : selected);
                      },
                      itemBuilder: (_) => [
                        const PopupMenuItem<int>(
                          value: -1,
                          child: Text(
                            'Auto (mustHit / GF)',
                            style: TextStyle(fontSize: 12),
                          ),
                        ),
                        for (final slot in slots)
                          PopupMenuItem<int>(
                            value: slot.index,
                            child: Text(
                              slot.name,
                              style: const TextStyle(fontSize: 12),
                            ),
                          ),
                      ],
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 7,
                          vertical: 3,
                        ),
                        decoration: BoxDecoration(
                          color: slotIdx != null
                              ? StudioColors.orange.withValues(alpha: 0.18)
                              : StudioColors.bgCard.withValues(alpha: 0.92),
                          borderRadius: BorderRadius.circular(6),
                          border: Border.all(
                            color: slotIdx != null
                                ? StudioColors.orange
                                : StudioColors.borderSubtle,
                          ),
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(
                              Icons.videocam_rounded,
                              size: 12,
                              color: slotIdx != null
                                  ? StudioColors.orange
                                  : StudioColors.textSecondary,
                            ),
                            const SizedBox(width: 3),
                            Text(
                              slotLabel,
                              style: TextStyle(
                                color: slotIdx != null
                                    ? StudioColors.orange
                                    : StudioColors.textPrimary,
                                fontSize: 10,
                                fontWeight: FontWeight.w800,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                    const SizedBox(width: 5),
                    InkWell(
                      borderRadius: BorderRadius.circular(6),
                      onTap: onToggleSectionMustHit,
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 7,
                          vertical: 3,
                        ),
                        decoration: BoxDecoration(
                          color: StudioColors.bgCard.withValues(alpha: 0.92),
                          borderRadius: BorderRadius.circular(6),
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            const Icon(
                              Icons.swap_horiz_rounded,
                              size: 13,
                              color: StudioColors.amber,
                            ),
                            const SizedBox(width: 3),
                            Text(
                              sec.mustHitSection ? 'Jugador' : 'Oponente',
                              style: TextStyle(
                                color: sec.mustHitSection
                                    ? StudioColors.emerald
                                    : const Color(0xFFEF4444),
                                fontSize: 10,
                                fontWeight: FontWeight.w800,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
