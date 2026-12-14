// Archivo: flutter_ui/lib/widgets/chart/chart_playhead_overlay.dart
// Propósito: Capa CustomPainter a 60 Hz sobre la rejilla del Editor de Chart que dibuja
// el hilo horizontal luminoso del reproductor, resalta la fila activa y traza el puntero lateral `#`.

import 'package:flutter/foundation.dart';
import 'package:material_ui/material_ui.dart';
import '../../models/chart_timeline_models.dart';
import '../../theme/studio_theme.dart';

class ChartPlayheadThreadOverlay extends StatelessWidget {
  const ChartPlayheadThreadOverlay({
    super.key,
    required this.scrollController,
    required this.playheadNotifier,
    required this.stepLookup,
    required this.rowTopOffsets,
    required this.rowHeights,
    required this.audioPreviewPlaying,
  });

  final ScrollController scrollController;
  final ValueListenable<ChartPlayheadSnapshot> playheadNotifier;
  final List<ChartStepLookupEntry> stepLookup;
  final List<double> rowTopOffsets;
  final List<double> rowHeights;
  final bool audioPreviewPlaying;

  @override
  Widget build(BuildContext context) {
    return IgnorePointer(
      child: CustomPaint(
        painter: _ChartPlayheadOverlayPainter(
          repaint: Listenable.merge([playheadNotifier, scrollController]),
          playheadNotifier: playheadNotifier,
          scrollController: scrollController,
          stepLookup: stepLookup,
          rowTopOffsets: rowTopOffsets,
          rowHeights: rowHeights,
          audioPreviewPlaying: audioPreviewPlaying,
        ),
        child: const SizedBox.expand(),
      ),
    );
  }
}

class _ChartPlayheadOverlayPainter extends CustomPainter {
  _ChartPlayheadOverlayPainter({
    required super.repaint,
    required this.playheadNotifier,
    required this.scrollController,
    required this.stepLookup,
    required this.rowTopOffsets,
    required this.rowHeights,
    required this.audioPreviewPlaying,
  });

  final ValueListenable<ChartPlayheadSnapshot> playheadNotifier;
  final ScrollController scrollController;
  final List<ChartStepLookupEntry> stepLookup;
  final List<double> rowTopOffsets;
  final List<double> rowHeights;
  final bool audioPreviewPlaying;

  @override
  void paint(Canvas canvas, Size size) {
    final target = resolveChartPlayheadTarget(
      stepLookup,
      playheadNotifier.value.posMs,
    );
    if (target == null) return;
    if (target.rowIndex < 0 ||
        target.rowIndex >= rowTopOffsets.length ||
        target.rowIndex >= rowHeights.length) {
      return;
    }

    final double scrollOffset =
        scrollController.hasClients ? scrollController.offset : 0.0;
    final double rowTop = rowTopOffsets[target.rowIndex] - scrollOffset;
    final double rowH = rowHeights[target.rowIndex];
    final double lineY = rowTop + target.stepFraction * rowH;

    if (lineY < -12.0 || lineY > size.height + 12.0) return;

    final Color threadColor =
        audioPreviewPlaying ? StudioColors.emerald : StudioColors.orange;
    const double padPx = 8.0;

    // Resalte sutil de la fila activa
    canvas.drawRect(
      Rect.fromLTWH(0, rowTop, size.width, rowH),
      Paint()..color = threadColor.withValues(alpha: 0.09),
    );

    // Halo y línea principal del hilo reproductor
    canvas.drawRect(
      Rect.fromLTWH(
        padPx,
        lineY - 3.0,
        (size.width - padPx * 2.0).clamp(10.0, size.width),
        6.0,
      ),
      Paint()..color = threadColor.withValues(alpha: 0.28),
    );
    canvas.drawLine(
      Offset(padPx, lineY),
      Offset(size.width - padPx, lineY),
      Paint()
        ..color = threadColor
        ..strokeWidth = 2.2,
    );

    // Puntero triangular izquierdo junto a '#'
    const double tipX = padPx + 8.0;
    const double halfH = 5.0;
    final arrowPath = Path()
      ..moveTo(padPx, lineY - halfH)
      ..lineTo(tipX, lineY)
      ..lineTo(padPx, lineY + halfH)
      ..close();
    canvas.drawPath(arrowPath, Paint()..color = threadColor);
  }

  @override
  bool shouldRepaint(covariant _ChartPlayheadOverlayPainter oldDelegate) {
    return oldDelegate.stepLookup != stepLookup ||
        oldDelegate.rowTopOffsets != rowTopOffsets ||
        oldDelegate.audioPreviewPlaying != audioPreviewPlaying;
  }
}
