// Archivo: flutter_ui/lib/widgets/studio_loading_visuals.dart
// Propósito: Componentes visuales animados en Flutter (`StudioOrbitProgressRing`,
// `StudioGlowingProgressBar`, `StudioEqualizerBars` y `StudioMilestoneStepper`) para las
// pantallas de carga del motor Rust, apertura de proyecto, Hot Compile y Calibración DSP.

import 'dart:math' as math;
import 'package:material_ui/material_ui.dart';
import '../theme/studio_theme.dart';

/// Barras animadas de ecualizador rítmico estilo consola hardware para pantallas de espera.
class StudioEqualizerBars extends StatefulWidget {
  const StudioEqualizerBars({
    super.key,
    this.barCount = 4,
    this.primaryColor = StudioColors.cyan,
    this.secondaryColor = StudioColors.emerald,
    this.maxHeight = 20.0,
    this.barWidth = 4.0,
    this.active = true,
  });

  final int barCount;
  final Color primaryColor;
  final Color secondaryColor;
  final double maxHeight;
  final double barWidth;
  final bool active;

  @override
  State<StudioEqualizerBars> createState() => _StudioEqualizerBarsState();
}

class _StudioEqualizerBarsState extends State<StudioEqualizerBars>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1250),
    )..repeat();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: widget.maxHeight,
      child: AnimatedBuilder(
        animation: _controller,
        builder: (context, _) {
          final double phase = _controller.value * 2.0 * math.pi;
          return Row(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.end,
            children: List.generate(widget.barCount, (index) {
              final double wave = widget.active
                  ? 0.30 + 0.70 * ((math.sin(phase + index * 0.85) + 1.0) * 0.5)
                  : 0.35;
              final Color barColor =
                  index.isEven ? widget.primaryColor : widget.secondaryColor;
              return Container(
                width: widget.barWidth,
                height: (widget.maxHeight * wave).clamp(3.0, widget.maxHeight),
                margin: EdgeInsets.only(
                  right: index == widget.barCount - 1 ? 0.0 : 4.0,
                ),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(widget.barWidth),
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [
                      barColor,
                      barColor.withValues(alpha: 0.55),
                    ],
                  ),
                ),
              );
            }),
          );
        },
      ),
    );
  }
}

/// Anillo orbital de progreso determinado o indeterminado con halo ambiental y punto luminoso.
class StudioOrbitProgressRing extends StatefulWidget {
  const StudioOrbitProgressRing({
    super.key,
    required this.progress,
    this.indeterminate = false,
    this.primaryColor = StudioColors.cyan,
    this.secondaryColor = StudioColors.emerald,
    this.size = 66.0,
    this.strokeWidth = 4.5,
    this.child,
  });

  final double progress;
  final bool indeterminate;
  final Color primaryColor;
  final Color secondaryColor;
  final double size;
  final double strokeWidth;
  final Widget? child;

  @override
  State<StudioOrbitProgressRing> createState() =>
      _StudioOrbitProgressRingState();
}

class _StudioOrbitProgressRingState extends State<StudioOrbitProgressRing>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1600),
    )..repeat();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: widget.size,
      height: widget.size,
      child: AnimatedBuilder(
        animation: _controller,
        builder: (context, child) {
          final double spinRad = _controller.value * 2.0 * math.pi;
          final double pulse =
              0.75 + 0.25 * (0.5 + 0.5 * math.sin(spinRad * 2.0));
          return CustomPaint(
            painter: _OrbitRingPainter(
              progress: widget.progress.clamp(0.0, 1.0),
              indeterminate: widget.indeterminate,
              spinRad: spinRad,
              pulse: pulse,
              primaryColor: widget.primaryColor,
              secondaryColor: widget.secondaryColor,
              strokeWidth: widget.strokeWidth,
            ),
            child: Center(child: child),
          );
        },
        child: widget.child,
      ),
    );
  }
}

class _OrbitRingPainter extends CustomPainter {
  const _OrbitRingPainter({
    required this.progress,
    required this.indeterminate,
    required this.spinRad,
    required this.pulse,
    required this.primaryColor,
    required this.secondaryColor,
    required this.strokeWidth,
  });

  final double progress;
  final bool indeterminate;
  final double spinRad;
  final double pulse;
  final Color primaryColor;
  final Color secondaryColor;
  final double strokeWidth;

  @override
  void paint(Canvas canvas, Size size) {
    final Offset center = Offset(size.width * 0.5, size.height * 0.5);
    final double inset = strokeWidth + 4.0;
    final Rect rect = Rect.fromLTWH(
      inset,
      inset,
      math.max(4.0, size.width - inset * 2.0),
      math.max(4.0, size.height - inset * 2.0),
    );
    final double radius = rect.width * 0.5;

    canvas.drawCircle(
      center,
      radius + strokeWidth * 0.85,
      Paint()..color = primaryColor.withValues(alpha: 0.09 * pulse),
    );

    canvas.drawArc(
      rect,
      0.0,
      2.0 * math.pi,
      false,
      Paint()
        ..color = StudioColors.bgCanvas
        ..style = PaintingStyle.stroke
        ..strokeWidth = strokeWidth
        ..strokeCap = StrokeCap.round,
    );

    final double startAngle =
        indeterminate ? spinRad - (math.pi * 0.5) : -(math.pi * 0.5);
    final double sweepAngle = indeterminate
        ? (115.0 * math.pi / 180.0)
        : (progress * 2.0 * math.pi)
            .clamp(progress > 0.005 ? 0.14 : 0.0, 2.0 * math.pi);

    if (sweepAngle > 0.01) {
      final Paint arcPaint = Paint()
        ..shader = SweepGradient(
          colors: [primaryColor, secondaryColor, primaryColor],
        ).createShader(rect)
        ..style = PaintingStyle.stroke
        ..strokeWidth = strokeWidth
        ..strokeCap = StrokeCap.round;

      canvas.drawArc(rect, startAngle, sweepAngle, false, arcPaint);

      final double tipAngle = startAngle + sweepAngle;
      final Offset tip = Offset(
        center.dx + math.cos(tipAngle) * radius,
        center.dy + math.sin(tipAngle) * radius,
      );
      canvas.drawCircle(
        tip,
        strokeWidth * 1.35,
        Paint()..color = secondaryColor.withValues(alpha: 0.36 * pulse),
      );
      canvas.drawCircle(
        tip,
        strokeWidth * 0.55,
        Paint()..color = Colors.white.withValues(alpha: 0.92),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _OrbitRingPainter oldDelegate) {
    return oldDelegate.progress != progress ||
        oldDelegate.indeterminate != indeterminate ||
        oldDelegate.spinRad != spinRad ||
        oldDelegate.pulse != pulse;
  }
}

/// Barra horizontal luminosa con gradiente cálido y destello deslizante continuo.
class StudioGlowingProgressBar extends StatefulWidget {
  const StudioGlowingProgressBar({
    super.key,
    required this.progress,
    this.indeterminate = false,
    this.primaryColor = StudioColors.cyan,
    this.secondaryColor = StudioColors.emerald,
    this.height = 8.0,
  });

  final double progress;
  final bool indeterminate;
  final Color primaryColor;
  final Color secondaryColor;
  final double height;

  @override
  State<StudioGlowingProgressBar> createState() =>
      _StudioGlowingProgressBarState();
}

class _StudioGlowingProgressBarState extends State<StudioGlowingProgressBar>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1400),
    )..repeat();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: double.infinity,
      height: widget.height,
      child: ClipRRect(
        borderRadius: BorderRadius.circular(widget.height),
        child: AnimatedBuilder(
          animation: _controller,
          builder: (context, _) {
            final double shimmer = -0.35 + _controller.value * 1.7;
            return CustomPaint(
              painter: _GlowingBarPainter(
                progress: widget.progress.clamp(0.0, 1.0),
                indeterminate: widget.indeterminate,
                shimmer: shimmer,
                primaryColor: widget.primaryColor,
                secondaryColor: widget.secondaryColor,
              ),
            );
          },
        ),
      ),
    );
  }
}

class _GlowingBarPainter extends CustomPainter {
  const _GlowingBarPainter({
    required this.progress,
    required this.indeterminate,
    required this.shimmer,
    required this.primaryColor,
    required this.secondaryColor,
  });

  final double progress;
  final bool indeterminate;
  final double shimmer;
  final Color primaryColor;
  final Color secondaryColor;

  @override
  void paint(Canvas canvas, Size size) {
    final Radius radius = Radius.circular(size.height * 0.5);
    final RRect bgRRect = RRect.fromRectAndRadius(Offset.zero & size, radius);
    canvas.drawRRect(bgRRect, Paint()..color = StudioColors.bgCanvas);

    if (indeterminate) {
      final double segW = size.width * 0.34;
      final double startX = (shimmer * size.width) - segW * 0.5;
      final double clippedLeft = startX.clamp(0.0, size.width);
      final double clippedW = math.min(segW, size.width - clippedLeft);
      if (clippedW > 1.0) {
        final Rect segRect = Rect.fromLTWH(clippedLeft, 0.0, clippedW, size.height);
        canvas.drawRRect(
          RRect.fromRectAndRadius(segRect, radius),
          Paint()
            ..shader = LinearGradient(
              colors: [
                primaryColor.withValues(alpha: 0.12),
                primaryColor,
                secondaryColor,
                secondaryColor.withValues(alpha: 0.12),
              ],
            ).createShader(segRect),
        );
      }
      return;
    }

    if (progress > 0.005) {
      final double fillW = math.max(size.height, size.width * progress);
      final Rect fillRect = Rect.fromLTWH(0.0, 0.0, fillW, size.height);
      final RRect fillRRect = RRect.fromRectAndRadius(fillRect, radius);
      canvas.drawRRect(
        fillRRect,
        Paint()
          ..shader = LinearGradient(
            colors: [primaryColor, secondaryColor],
          ).createShader(fillRect),
      );

      final double glowCenter = fillW * shimmer;
      final double glowHalf = math.max(24.0, fillW * 0.28);
      final Rect glowRect = Rect.fromLTWH(
        glowCenter - glowHalf,
        0.0,
        glowHalf * 2.0,
        size.height,
      );
      canvas.drawRRect(
        fillRRect,
        Paint()
          ..shader = LinearGradient(
            colors: [
              Colors.transparent,
              Colors.white.withValues(alpha: 0.34),
              Colors.transparent,
            ],
          ).createShader(glowRect),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _GlowingBarPainter oldDelegate) {
    return oldDelegate.progress != progress ||
        oldDelegate.indeterminate != indeterminate ||
        oldDelegate.shimmer != shimmer;
  }
}

/// Stepper horizontal compacto con hitos de progreso claros sin tecnicismos.
class StudioMilestoneStepper extends StatelessWidget {
  const StudioMilestoneStepper({
    super.key,
    required this.steps,
    required this.activeIndex,
    this.accentColor = StudioColors.emerald,
  });

  final List<String> steps;
  final int activeIndex;
  final Color accentColor;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: List.generate(steps.length, (idx) {
        final bool completed = idx < activeIndex;
        final bool active = idx == activeIndex;
        final Color borderColor = completed
            ? accentColor.withValues(alpha: 0.6)
            : (active
                ? StudioColors.cyan.withValues(alpha: 0.85)
                : StudioColors.borderSubtle);
        final Color dotColor = completed
            ? accentColor
            : (active
                ? StudioColors.cyan
                : StudioColors.textSecondary.withValues(alpha: 0.4));
        final Color bgColor = active
            ? StudioColors.cyan.withValues(alpha: 0.12)
            : (completed ? accentColor.withValues(alpha: 0.08) : StudioColors.bgCardElevated);

        return Expanded(
          child: Container(
            margin: EdgeInsets.only(right: idx == steps.length - 1 ? 0.0 : 8.0),
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
            decoration: BoxDecoration(
              color: bgColor,
              borderRadius: BorderRadius.circular(9),
              border: Border.all(color: borderColor),
            ),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Container(
                  width: 7,
                  height: 7,
                  decoration: BoxDecoration(
                    color: dotColor,
                    shape: BoxShape.circle,
                  ),
                ),
                const SizedBox(width: 6),
                Flexible(
                  child: Text(
                    steps[idx],
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      color: (active || completed)
                          ? StudioColors.textPrimary
                          : StudioColors.textSecondary,
                      fontSize: 11,
                      fontWeight: active ? FontWeight.w700 : FontWeight.w500,
                    ),
                  ),
                ),
              ],
            ),
          ),
        );
      }),
    );
  }
}
