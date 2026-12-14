// Archivo: flutter_ui/lib/widgets/chart/chart_step_row_painter.dart
// Propósito: Fila de paso de 34 px para la rejilla DAW del Editor de Chart en Flutter:
// incluye la celda interactiva `#` (cues de Flash/Blackout/Viñeta/Swap o seek en
// pulsación larga), el CustomPainter de 8 carriles (Oponente + Jugador) y conectores sustain.

import 'package:material_ui/material_ui.dart';
import '../../models/chart_timeline_models.dart';
import '../../theme/studio_theme.dart';

const List<String> chartLaneArrows = ['←', '↓', '↑', '→'];

const List<Color> chartLaneColors = [
  Color(0xFFD946EF),
  Color(0xFF06B6D4),
  Color(0xFF22C55E),
  Color(0xFFF43F5E),
];

class SustainConnectorStrip extends StatelessWidget {
  const SustainConnectorStrip({
    super.key,
    required this.laneIndex,
  });

  final int laneIndex;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      painter: _SustainConnectorPainter(color: chartLaneColors[laneIndex]),
      child: const SizedBox.expand(),
    );
  }
}

class _SustainConnectorPainter extends CustomPainter {
  const _SustainConnectorPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final double beamW = (size.width * 0.34).clamp(8.0, size.width);
    final double coreW = (size.width * 0.13).clamp(3.0, size.width);
    canvas.drawRect(
      Rect.fromLTWH((size.width - beamW) * 0.5, 0, beamW, size.height),
      Paint()..color = color.withValues(alpha: 0.38),
    );
    canvas.drawRect(
      Rect.fromLTWH((size.width - coreW) * 0.5, 0, coreW, size.height),
      Paint()..color = Colors.white.withValues(alpha: 0.24),
    );
  }

  @override
  bool shouldRepaint(covariant _SustainConnectorPainter oldDelegate) =>
      oldDelegate.color != color;
}

class ChartStepTimelineRow extends StatelessWidget {
  const ChartStepTimelineRow({
    super.key,
    required this.row,
    required this.onSelectSection,
    required this.onToggleChartNote,
    required this.onOpenStepCueDialog,
    required this.onSeekToStep,
  });

  final ChartStepRow row;
  final ValueChanged<int> onSelectSection;
  final void Function(int secIndex, int stepInSec, int col0To7)
      onToggleChartNote;
  final ValueChanged<ChartStepRow> onOpenStepCueDialog;
  final VoidCallback onSeekToStep;

  @override
  Widget build(BuildContext context) {
    final bool isBeat = row.stepInSec % 4 == 0;
    final bool isMeasureStart = row.stepInSec == 0;
    final Color rowBg = isMeasureStart
        ? StudioColors.bgCardElevated.withValues(alpha: 0.55)
        : isBeat
            ? StudioColors.bgCard.withValues(alpha: 0.85)
            : StudioColors.bgCanvas;
    final Color dividerColor =
        StudioColors.borderSubtle.withValues(alpha: isBeat ? 0.65 : 0.24);

    return Container(
      height: 34,
      decoration: BoxDecoration(
        color: rowBg,
        border: Border(
          top: BorderSide(color: dividerColor, width: isBeat ? 1.2 : 0.6),
        ),
      ),
      padding: const EdgeInsets.symmetric(horizontal: 8),
      child: Row(
        children: [
          _StepNumberCueCell(
            row: row,
            isBeat: isBeat,
            onTap: () {
              onSelectSection(row.section.index);
              onOpenStepCueDialog(row);
            },
            onLongPress: () {
              onSelectSection(row.section.index);
              onSeekToStep();
            },
          ),
          Expanded(
            child: LayoutBuilder(
              builder: (context, constraints) {
                return GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTapUp: (details) {
                    final double w = constraints.maxWidth;
                    if (w <= 0) return;
                    const double gapPx = 8.0;
                    const double laneGapPx = 3.0;
                    final double sideW = ((w - gapPx) / 2.0).clamp(16.0, w);
                    final double laneW =
                        ((sideW - laneGapPx * 3.0) / 4.0).clamp(4.0, sideW);
                    final double laneStride = laneW + laneGapPx;
                    final double x = details.localPosition.dx;
                    final int? col;
                    if (x < sideW) {
                      col = (x / laneStride).floor().clamp(0, 3);
                    } else if (x >= sideW + gapPx) {
                      col = 4 +
                          ((x - sideW - gapPx) / laneStride)
                              .floor()
                              .clamp(0, 3);
                    } else {
                      col = null;
                    }
                    if (col != null) {
                      onSelectSection(row.section.index);
                      onToggleChartNote(row.section.index, row.stepInSec, col);
                    }
                  },
                  child: CustomPaint(
                    painter: _ChartStepLanesPainter(row: row, isBeat: isBeat),
                    child: const SizedBox.expand(),
                  ),
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}

class _StepNumberCueCell extends StatelessWidget {
  const _StepNumberCueCell({
    required this.row,
    required this.isBeat,
    required this.onTap,
    required this.onLongPress,
  });

  final ChartStepRow row;
  final bool isBeat;
  final VoidCallback onTap;
  final VoidCallback onLongPress;

  Color _dotColor(StepCueKind kind) {
    return switch (kind) {
      StepCueKind.camera => StudioColors.orange,
      StepCueKind.vignette => StudioColors.rose,
      StepCueKind.flash => StudioColors.amber,
      StepCueKind.swap => StudioColors.emerald,
      StepCueKind.character => const Color(0xFFEC4899),
      StepCueKind.preload => StudioColors.cyan,
      StepCueKind.uiBlackout => const Color(0xFFEF4444),
      StepCueKind.video => const Color(0xFFEC4899),
      StepCueKind.other => StudioColors.textSecondary,
    };
  }

  @override
  Widget build(BuildContext context) {
    final bool hasEvents = row.rowEvents.isNotEmpty;
    final Color? flashColor = row.activeFlashColor;
    final bool blackoutActive = row.activeBlackoutAlpha > 0.04;
    final Color? vignetteColor = row.activeVignetteColor;

    final Color bgColor;
    if (hasEvents) {
      bgColor = StudioColors.orange.withValues(alpha: 0.16);
    } else if (flashColor != null) {
      bgColor = flashColor.withValues(alpha: 0.10);
    } else if (blackoutActive) {
      bgColor = Colors.black.withValues(
        alpha: 0.42 * row.activeBlackoutAlpha.clamp(0.25, 1.0),
      );
    } else if (vignetteColor != null) {
      bgColor = vignetteColor.withValues(alpha: 0.08);
    } else {
      bgColor = Colors.transparent;
    }

    return SizedBox(
      width: 52,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 2, horizontal: 1),
        child: Material(
          color: bgColor,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(5),
            side: hasEvents
                ? BorderSide(color: StudioColors.orange.withValues(alpha: 0.7))
                : BorderSide.none,
          ),
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            onTap: onTap,
            onLongPress: onLongPress,
            child: Stack(
              children: [
                if (flashColor != null)
                  Positioned(
                    left: 0,
                    top: 0,
                    bottom: 0,
                    width: 3,
                    child: ColoredBox(color: flashColor.withValues(alpha: 0.85)),
                  )
                else if (blackoutActive)
                  Positioned(
                    left: 0,
                    top: 0,
                    bottom: 0,
                    width: 3,
                    child: ColoredBox(
                      color: StudioColors.rose.withValues(alpha: 0.72),
                    ),
                  ),
                if (vignetteColor != null)
                  Positioned(
                    right: 0,
                    top: 0,
                    bottom: 0,
                    width: 2.5,
                    child: ColoredBox(
                      color: vignetteColor.withValues(alpha: 0.85),
                    ),
                  ),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 5),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text(
                        '${row.stepInSec}',
                        style: TextStyle(
                          color: hasEvents
                              ? StudioColors.orange
                              : isBeat
                                  ? StudioColors.amber
                                  : StudioColors.textSecondary
                                      .withValues(alpha: 0.75),
                          fontSize: 10,
                          fontWeight: (isBeat || hasEvents)
                              ? FontWeight.w800
                              : FontWeight.w500,
                        ),
                      ),
                      if (hasEvents)
                        Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            for (int i = 0;
                                i < row.eventKinds.length && i < 3;
                                i++) ...[
                              if (i > 0) const SizedBox(width: 2),
                              Container(
                                width: 6,
                                height: 6,
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: _dotColor(row.eventKinds[i]),
                                ),
                              ),
                            ],
                          ],
                        )
                      else if (isBeat)
                        Icon(
                          Icons.auto_awesome_rounded,
                          size: 9,
                          color: StudioColors.textMuted.withValues(alpha: 0.45),
                        ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _ChartStepLanesPainter extends CustomPainter {
  const _ChartStepLanesPainter({
    required this.row,
    required this.isBeat,
  });

  final ChartStepRow row;
  final bool isBeat;

  @override
  void paint(Canvas canvas, Size size) {
    final double w = size.width;
    final double h = size.height;
    const double gapPx = 8.0;
    const double laneGapPx = 3.0;
    final double sideW = ((w - gapPx) / 2.0).clamp(16.0, w);
    final double laneW = ((sideW - laneGapPx * 3.0) / 4.0).clamp(4.0, sideW);
    const double padX = 1.0;
    const double padY = 3.0;
    final double slotW = (laneW - padX * 2.0).clamp(4.0, laneW);
    final double slotH = (h - padY * 2.0).clamp(4.0, h);
    final Color slotColor =
        StudioColors.bgCardElevated.withValues(alpha: isBeat ? 0.72 : 0.42);

    final double beamW = (laneW * 0.36).clamp(9.0, laneW);
    final double coreW = (laneW * 0.14).clamp(3.5, laneW);
    final double noteH = 28.0.clamp(8.0, (h - 2.0).clamp(8.0, h));
    final double noteTop = (h - noteH) * 0.5;

    final slotPaint = Paint()..color = slotColor;

    for (int c = 0; c < 8; c++) {
      final bool isPlayer = c >= 4;
      final int laneIndex = isPlayer ? c - 4 : c;
      final double sideOriginX = isPlayer ? sideW + gapPx : 0.0;
      final double laneX = sideOriginX + laneIndex * (laneW + laneGapPx);
      final Color laneColor = chartLaneColors[laneIndex];
      final note = row.rowNotesByCol[c];
      final segKind =
          row.sustainPassesByCol[c]?.kind ?? SustainSegmentKind.none;

      if (note == null) {
        canvas.drawRRect(
          RRect.fromRectAndRadius(
            Rect.fromLTWH(laneX + padX, padY, slotW, slotH),
            const Radius.circular(5),
          ),
          slotPaint,
        );
      }

      if (segKind != SustainSegmentKind.none) {
        final double beamLeft = laneX + (laneW - beamW) * 0.5;
        final double coreLeft = laneX + (laneW - coreW) * 0.5;
        final beamPaint = Paint()..color = laneColor.withValues(alpha: 0.76);
        final corePaint = Paint()..color = Colors.white.withValues(alpha: 0.45);
        switch (segKind) {
          case SustainSegmentKind.head:
            final double startY = h * 0.5;
            canvas.drawRect(
              Rect.fromLTWH(beamLeft, startY, beamW, h - startY),
              beamPaint,
            );
            canvas.drawRect(
              Rect.fromLTWH(coreLeft, startY, coreW, h - startY),
              corePaint,
            );
          case SustainSegmentKind.body:
            canvas.drawRect(
              Rect.fromLTWH(beamLeft, 0, beamW, h),
              beamPaint,
            );
            canvas.drawRect(
              Rect.fromLTWH(coreLeft, 0, coreW, h),
              corePaint,
            );
          case SustainSegmentKind.tail:
            final double endY = h * 0.74;
            final double capR = beamW * 0.5;
            canvas.drawRRect(
              RRect.fromRectAndRadius(
                Rect.fromLTWH(beamLeft, -capR, beamW, endY + capR),
                Radius.circular(capR),
              ),
              beamPaint,
            );
            final double coreCapR = coreW * 0.5;
            canvas.drawRRect(
              RRect.fromRectAndRadius(
                Rect.fromLTWH(
                  coreLeft,
                  -coreCapR,
                  coreW,
                  ((endY - 2.0) < 4.0 ? 4.0 : (endY - 2.0)) + coreCapR,
                ),
                Radius.circular(coreCapR),
              ),
              corePaint,
            );
          case SustainSegmentKind.none:
            break;
        }
      }

      if (note != null) {
        final lowerType = note.noteType.toLowerCase();
        final bool isHurt = note.noteKindCode == 1 || lowerType == 'hurt';
        final bool isInstakill =
            note.noteKindCode == 2 || lowerType == 'instakill';
        final bool isDodge = note.noteKindCode == 3 || lowerType == 'dodge';
        final bool isAlt = note.noteKindCode == 4 || lowerType == 'alt';
        final bool isNoAnim = note.noteKindCode == 5 || lowerType == 'no_anim';

        final Color noteBgColor;
        if (isInstakill) {
          noteBgColor = const Color(0xFFB71C1C);
        } else if (isHurt) {
          noteBgColor = const Color(0xFFEF4444);
        } else if (isDodge) {
          noteBgColor = StudioColors.amber;
        } else if (isAlt) {
          noteBgColor = const Color(0xFFEC4899);
        } else if (isNoAnim) {
          noteBgColor = StudioColors.bgCardElevated;
        } else {
          noteBgColor = laneColor.withValues(alpha: 0.94);
        }

        final Color noteBorderColor;
        if (isInstakill) {
          noteBorderColor = const Color(0xFFFF8A80);
        } else if (isHurt) {
          noteBorderColor = Colors.white;
        } else if (isDodge) {
          noteBorderColor = const Color(0xFFFFF59D);
        } else {
          noteBorderColor = Colors.white.withValues(alpha: 0.75);
        }

        final String symbolText;
        if (isInstakill) {
          symbolText = 'X!';
        } else if (isHurt) {
          symbolText = 'X';
        } else if (isDodge) {
          symbolText = '⚡';
        } else if (isAlt) {
          symbolText = '${chartLaneArrows[laneIndex]}A';
        } else if (isNoAnim) {
          symbolText = '${chartLaneArrows[laneIndex]}∅';
        } else {
          symbolText = chartLaneArrows[laneIndex];
        }

        final int sustainSteps = note.sustainMs > row.stepMs * 0.4
            ? (note.sustainMs / row.stepMs).round().clamp(1, 999)
            : 0;

        final double noteLeft = laneX + padX;
        final noteRRect = RRect.fromRectAndRadius(
          Rect.fromLTWH(noteLeft, noteTop, slotW, noteH),
          const Radius.circular(6),
        );
        canvas.drawRRect(noteRRect, Paint()..color = noteBgColor);
        canvas.drawRRect(
          noteRRect,
          Paint()
            ..color = noteBorderColor
            ..style = PaintingStyle.stroke
            ..strokeWidth = (isHurt || isInstakill) ? 1.5 : 1.0,
        );

        final Color contentColor =
            isDodge ? const Color(0xFF1F1200) : Colors.white;
        final symPainter = TextPainter(
          text: TextSpan(
            text: symbolText,
            style: TextStyle(
              color: contentColor,
              fontSize: 11.5,
              fontWeight: FontWeight.w800,
            ),
          ),
          textDirection: TextDirection.ltr,
          maxLines: 1,
        )..layout();

        if (sustainSteps > 0) {
          final susPainter = TextPainter(
            text: TextSpan(
              text: '${sustainSteps}p',
              style: TextStyle(
                color: contentColor.withValues(alpha: 0.90),
                fontSize: 9.0,
                fontWeight: FontWeight.w700,
              ),
            ),
            textDirection: TextDirection.ltr,
            maxLines: 1,
          )..layout();
          const double innerGap = 2.0;
          final double totalTextW =
              symPainter.width + innerGap + susPainter.width;
          final double startX =
              noteLeft + ((slotW - totalTextW) * 0.5).clamp(2.0, slotW);
          symPainter.paint(
            canvas,
            Offset(startX, noteTop + (noteH - symPainter.height) * 0.5),
          );
          susPainter.paint(
            canvas,
            Offset(
              startX + symPainter.width + innerGap,
              noteTop + (noteH - susPainter.height) * 0.5,
            ),
          );
        } else {
          symPainter.paint(
            canvas,
            Offset(
              noteLeft + (slotW - symPainter.width) * 0.5,
              noteTop + (noteH - symPainter.height) * 0.5,
            ),
          );
        }
      }
    }
  }

  @override
  bool shouldRepaint(covariant _ChartStepLanesPainter oldDelegate) {
    return oldDelegate.row != row || oldDelegate.isBeat != isBeat;
  }
}
