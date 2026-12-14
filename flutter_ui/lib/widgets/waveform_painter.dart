// Archivo: flutter_ui/lib/widgets/waveform_painter.dart
// Propósito: Pintado personalizado en Flutter de barras segmentadas tipo hardware DAW para la
// forma de onda de cada pista de audio y el deslizador naranja de volumen del mezclador.

import 'dart:math' as math;
import 'package:material_ui/material_ui.dart';
import '../theme/studio_theme.dart';

class SegmentedWaveformBar extends StatelessWidget {
  const SegmentedWaveformBar({
    super.key,
    required this.peaks,
    required this.hasFile,
    required this.muted,
    required this.gain,
  });

  final List<double> peaks;
  final bool hasFile;
  final bool muted;
  final double gain;

  @override
  Widget build(BuildContext context) {
    return Container(
      height: 46,
      width: double.infinity,
      decoration: BoxDecoration(
        color: StudioColors.bgWell,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: hasFile
              ? (muted
                  ? StudioColors.borderSubtle
                  : StudioColors.emerald.withValues(alpha: 0.35))
              : StudioColors.borderSubtle,
        ),
      ),
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
      child: CustomPaint(
        painter: _SegmentedWaveformPainter(
          peaks: peaks,
          hasFile: hasFile,
          muted: muted,
          gain: gain,
        ),
      ),
    );
  }
}

class _SegmentedWaveformPainter extends CustomPainter {
  const _SegmentedWaveformPainter({
    required this.peaks,
    required this.hasFile,
    required this.muted,
    required this.gain,
  });

  final List<double> peaks;
  final bool hasFile;
  final bool muted;
  final double gain;

  @override
  void paint(Canvas canvas, Size size) {
    final centerY = size.height / 2;
    if (!hasFile) {
      final linePaint = Paint()
        ..color = StudioColors.borderStrong.withValues(alpha: 0.55)
        ..strokeWidth = 1.6;
      canvas.drawLine(Offset(0, centerY), Offset(size.width, centerY), linePaint);
      return;
    }

    const int segmentCount = 54;
    final double slotWidth = size.width / segmentCount;
    final double barWidth = math.max(2.0, slotWidth * 0.68);
    final double maxHalfHeight = (size.height * 0.46).clamp(4.0, 20.0);
    final double gainScale = (0.35 + gain.clamp(0.0, 1.5) * 0.65).clamp(0.25, 1.0);

    final Color activeColor = muted
        ? StudioColors.textMuted.withValues(alpha: 0.40)
        : StudioColors.emerald;
    final Paint barPaint = Paint()..color = activeColor;
    final Paint tailPaint = Paint()
      ..color = StudioColors.emerald.withValues(alpha: muted ? 0.20 : 0.45)
      ..strokeWidth = 1.6;

    for (int i = 0; i < segmentCount; i++) {
      double amp = 0.08;
      if (peaks.isNotEmpty) {
        final int peakIdx = ((i / segmentCount) * peaks.length).floor().clamp(0, peaks.length - 1);
        amp = peaks[peakIdx].clamp(0.0, 1.0);
      } else {
        // Forma envolvente sutil de respaldo cuando el archivo aún calcula picos
        amp = 0.25 + 0.35 * math.sin(i * 0.42).abs();
      }

      if (amp < 0.03) {
        final double x0 = i * slotWidth;
        canvas.drawLine(
          Offset(x0, centerY),
          Offset(x0 + barWidth, centerY),
          tailPaint,
        );
      } else {
        final double h = math.max(4.0, amp * maxHalfHeight * 2.0 * gainScale);
        final Rect rect = Rect.fromCenter(
          center: Offset(i * slotWidth + barWidth / 2, centerY),
          width: barWidth,
          height: h,
        );
        canvas.drawRRect(
          RRect.fromRectAndRadius(rect, const Radius.circular(1.5)),
          barPaint,
        );
      }
    }
  }

  @override
  bool shouldRepaint(covariant _SegmentedWaveformPainter oldDelegate) {
    return oldDelegate.hasFile != hasFile ||
        oldDelegate.muted != muted ||
        (oldDelegate.gain - gain).abs() > 0.01 ||
        oldDelegate.peaks.length != peaks.length;
  }
}

class StudioVolumeSlider extends StatelessWidget {
  const StudioVolumeSlider({
    super.key,
    required this.value,
    required this.onChanged,
    required this.onChangeEnd,
  });

  final double value;
  final ValueChanged<double> onChanged;
  final ValueChanged<double> onChangeEnd;

  @override
  Widget build(BuildContext context) {
    final clamped = value.clamp(0.0, 1.5);
    return SliderTheme(
      data: SliderTheme.of(context).copyWith(
        trackHeight: 13,
        activeTrackColor: StudioColors.orange,
        inactiveTrackColor: const Color(0xFF152A25),
        thumbColor: StudioColors.orange,
        overlayColor: StudioColors.orange.withValues(alpha: 0.18),
        thumbShape: const _NeedleThumbShape(),
        trackShape: const RoundedRectSliderTrackShape(),
      ),
      child: Slider(
        value: clamped,
        min: 0.0,
        max: 1.5,
        onChanged: onChanged,
        onChangeEnd: onChangeEnd,
      ),
    );
  }
}

class _NeedleThumbShape extends SliderComponentShape {
  const _NeedleThumbShape();

  @override
  Size getPreferredSize(bool isEnabled, bool isDiscrete) => const Size(6, 26);

  @override
  void paint(
    PaintingContext context,
    Offset center, {
    required Animation<double> activationAnimation,
    required Animation<double> enableAnimation,
    required bool isDiscrete,
    required TextPainter labelPainter,
    required RenderBox parentBox,
    required SliderThemeData sliderTheme,
    required TextDirection textDirection,
    required double value,
    required double textScaleFactor,
    required Size sizeWithOverflow,
  }) {
    final Canvas canvas = context.canvas;
    final Paint paint = Paint()..color = StudioColors.orange;
    final Rect needle = Rect.fromCenter(center: center, width: 4.5, height: 24);
    canvas.drawRRect(
      RRect.fromRectAndRadius(needle, const Radius.circular(2.5)),
      paint,
    );
  }
}
