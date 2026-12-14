// Archivo: flutter_ui/lib/widgets/forge_anvil_visual.dart
// Propósito: Animación personalizada en Flutter (`CustomPainter`) de un martillo
// de forja golpeando rítmicamente un yunque metálico con chispas balísticas,
// ondas de choque y brasas térmicas cuya intensidad escala con el progreso de HotCompile.

import 'dart:math' as math;
import 'package:material_ui/material_ui.dart';
import '../theme/studio_theme.dart';

/// Lienzo animado de forja para la pantalla de compilación (`HotCompileScreen`).
/// Dibuja un martillo articulado descargando golpes sobre un yunque metálico
/// con lingote incandescente, chispas y onda expansiva en cada impacto.
class ForgeHammerAnvilCanvas extends StatefulWidget {
  const ForgeHammerAnvilCanvas({
    super.key,
    required this.progress,
    this.width = 164.0,
    this.height = 104.0,
    this.active = true,
  });

  final double progress;
  final double width;
  final double height;
  final bool active;

  @override
  State<ForgeHammerAnvilCanvas> createState() => _ForgeHammerAnvilCanvasState();
}

class _ForgeHammerAnvilCanvasState extends State<ForgeHammerAnvilCanvas>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1120),
    );
    if (widget.active) {
      _controller.repeat();
    } else {
      _controller.value = 0.56;
    }
  }

  @override
  void didUpdateWidget(covariant ForgeHammerAnvilCanvas oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active != oldWidget.active) {
      if (widget.active) {
        _controller.repeat();
      } else {
        _controller.stop();
      }
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final double clampedProgress = widget.progress.clamp(0.0, 1.0);
    return RepaintBoundary(
      child: SizedBox(
        width: widget.width,
        height: widget.height,
        child: AnimatedBuilder(
          animation: _controller,
          builder: (context, _) {
            return CustomPaint(
              size: Size(widget.width, widget.height),
              painter: _ForgeHammerAnvilPainter(
                cycle: widget.active ? _controller.value : 0.56,
                progress: clampedProgress,
              ),
            );
          },
        ),
      ),
    );
  }
}

class _ForgeHammerAnvilPainter extends CustomPainter {
  const _ForgeHammerAnvilPainter({
    required this.cycle,
    required this.progress,
  });

  final double cycle;
  final double progress;

  @override
  void paint(Canvas canvas, Size size) {
    final double w = size.width;
    final double h = size.height;

    // Fases del ciclo del martillo:
    // 0.00..0.42: impulso atrás (wind-up)
    // 0.42..0.56: descenso acelerado hacia la cara del yunque
    // 0.56..0.76: impacto, compresión, destello y chispas
    // 0.76..1.00: rebote elástico hacia posición de espera
    const double impactT = 0.56;
    double hammerAngleDeg;
    double impactEnergy = 0.0;

    if (cycle < 0.42) {
      final double u = Curves.easeInOutCubic.transform(cycle / 0.42);
      hammerAngleDeg = -18.0 - 28.0 * u; // -18° -> -46°
    } else if (cycle < impactT) {
      final double u = Curves.easeInExpo.transform((cycle - 0.42) / (impactT - 0.42));
      hammerAngleDeg = -46.0 + 48.0 * u; // -46° -> +2°
    } else if (cycle < 0.76) {
      final double u = (cycle - impactT) / 0.20;
      impactEnergy = 1.0 - u;
      final double bounce = math.sin(u * math.pi) * 6.0;
      hammerAngleDeg = 2.0 - 11.0 * Curves.easeOut.transform(u) - bounce;
    } else {
      final double u = Curves.easeInOut.transform((cycle - 0.76) / 0.24);
      hammerAngleDeg = -9.0 - 9.0 * u; // -9° -> -18°
    }

    // Calor de forja: evoluciona de ámbar intenso a cian/esmeralda energético al avanzar.
    final Color heatPrimary = Color.lerp(
      StudioColors.orange,
      StudioColors.cyan,
      (0.25 + progress * 0.75).clamp(0.0, 1.0),
    )!;
    final Color heatSecondary = Color.lerp(
      StudioColors.amber,
      StudioColors.emeraldBright,
      progress,
    )!;

    final double anvilCx = w * 0.48;
    final double baseY = h * 0.87;
    final double anvilCompression = impactEnergy > 0.0
        ? math.sin(impactEnergy * math.pi) * (h * 0.024)
        : 0.0;
    final double anvilFaceY = h * 0.58 + anvilCompression;

    // 1. Halo térmico ambiental debajo del yunque.
    final Rect glowRect = Rect.fromCenter(
      center: Offset(anvilCx, baseY - h * 0.04),
      width: w * 0.78,
      height: h * 0.28,
    );
    final Paint baseGlow = Paint()
      ..shader = RadialGradient(
        colors: [
          heatPrimary.withValues(alpha: 0.24 + impactEnergy * 0.26),
          heatSecondary.withValues(alpha: 0.08 + progress * 0.08),
          Colors.transparent,
        ],
      ).createShader(glowRect);
    canvas.drawOval(glowRect, baseGlow);

    // 2. Pedestal / bloque oscuro de la forja.
    final RRect blockRRect = RRect.fromRectAndRadius(
      Rect.fromCenter(
        center: Offset(anvilCx, baseY + h * 0.045),
        width: w * 0.52,
        height: h * 0.13,
      ),
      const Radius.circular(5),
    );
    canvas.drawRRect(
      blockRRect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [Color(0xFF1F2A3A), Color(0xFF0E141E)],
        ).createShader(blockRRect.outerRect),
    );
    canvas.drawRRect(
      blockRRect,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.0
        ..color = StudioColors.borderStrong.withValues(alpha: 0.65),
    );

    // 3. Silueta metálica detallada del yunque (cuerno, escalón, cara templada, cintura, base).
    final Path anvilPath = Path()
      ..moveTo(anvilCx - w * 0.30, anvilFaceY + h * 0.025)
      // Cuerno cónico izquierdo
      ..quadraticBezierTo(
        anvilCx - w * 0.23,
        anvilFaceY - h * 0.005,
        anvilCx - w * 0.15,
        anvilFaceY,
      )
      // Escalón hacia la cara plana
      ..lineTo(anvilCx - w * 0.13, anvilFaceY - h * 0.03)
      // Cara superior plana donde golpea el martillo
      ..lineTo(anvilCx + w * 0.19, anvilFaceY - h * 0.03)
      // Talón derecho
      ..quadraticBezierTo(
        anvilCx + w * 0.24,
        anvilFaceY - h * 0.025,
        anvilCx + w * 0.22,
        anvilFaceY + h * 0.045,
      )
      ..lineTo(anvilCx + w * 0.12, anvilFaceY + h * 0.07)
      // Cintura curva derecha
      ..quadraticBezierTo(
        anvilCx + w * 0.09,
        anvilFaceY + h * 0.145,
        anvilCx + w * 0.17,
        baseY - h * 0.02,
      )
      // Pie derecho
      ..lineTo(anvilCx + w * 0.20, baseY)
      ..lineTo(anvilCx - w * 0.19, baseY)
      // Pie izquierdo y cintura izquierda
      ..lineTo(anvilCx - w * 0.16, baseY - h * 0.02)
      ..quadraticBezierTo(
        anvilCx - w * 0.09,
        anvilFaceY + h * 0.145,
        anvilCx - w * 0.12,
        anvilFaceY + h * 0.075,
      )
      ..quadraticBezierTo(
        anvilCx - w * 0.21,
        anvilFaceY + h * 0.055,
        anvilCx - w * 0.30,
        anvilFaceY + h * 0.025,
      )
      ..close();

    final Rect anvilBounds = anvilPath.getBounds();
    canvas.drawPath(
      anvilPath,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            Color(0xFF536985),
            Color(0xFF33445A),
            Color(0xFF1A2535),
          ],
          stops: [0.0, 0.45, 1.0],
        ).createShader(anvilBounds),
    );

    // Bisel superior iluminado del yunque.
    canvas.drawPath(
      anvilPath,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4
        ..color = Color.lerp(
          const Color(0xFF7B95B5),
          heatPrimary,
          impactEnergy * 0.65,
        )!,
    );

    // Vena energética en el yunque (representa la carga compilada).
    final double barW = (w * 0.24) * (0.18 + 0.82 * progress);
    final RRect ingotGlow = RRect.fromRectAndRadius(
      Rect.fromLTWH(
        anvilCx - w * 0.09,
        anvilFaceY - h * 0.048,
        barW,
        h * 0.032,
      ),
      const Radius.circular(3),
    );
    canvas.drawRRect(
      ingotGlow,
      Paint()
        ..color = Color.lerp(
          heatSecondary,
          Colors.white,
          impactEnergy * 0.55,
        )!,
    );

    // 4. Ondas de choque y destello de impacto sobre el yunque.
    final Offset strikePoint = Offset(anvilCx + w * 0.02, anvilFaceY - h * 0.035);
    if (impactEnergy > 0.01) {
      final double ringProgress = 1.0 - impactEnergy;
      final double ringR = w * (0.04 + ringProgress * 0.25);
      canvas.drawOval(
        Rect.fromCenter(
          center: strikePoint,
          width: ringR * 2.1,
          height: ringR * 0.55,
        ),
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0 * impactEnergy
          ..color = heatPrimary.withValues(alpha: 0.85 * impactEnergy),
      );

      final double flashR = w * (0.14 * impactEnergy + 0.03);
      canvas.drawCircle(
        strikePoint,
        flashR,
        Paint()
          ..shader = RadialGradient(
            colors: [
              Colors.white.withValues(alpha: 0.92 * impactEnergy),
              heatPrimary.withValues(alpha: 0.60 * impactEnergy),
              Colors.transparent,
            ],
          ).createShader(Rect.fromCircle(center: strikePoint, radius: flashR)),
      );
    }

    // 5. Chispas balísticas lanzadas al golpear el yunque + brasas ascendentes.
    _paintSparks(canvas, size, strikePoint, impactEnergy, heatPrimary, heatSecondary);

    // 6. Martillo articulado rotando alrededor del pivote derecho.
    final Offset pivot = Offset(anvilCx + w * 0.28, anvilFaceY - h * 0.02);
    canvas.save();
    canvas.translate(pivot.dx, pivot.dy);
    canvas.rotate(hammerAngleDeg * math.pi / 180.0);

    // Longitud del mango desde el pivote hasta la cabeza del martillo en el punto de impacto.
    final double handleLen = w * 0.27;
    final Offset headCenter = Offset(-handleLen, -h * 0.055);

    // Mango ergonómico de fibra/madera reforzada
    final RRect handleRect = RRect.fromRectAndRadius(
      Rect.fromLTWH(-handleLen - w * 0.02, -h * 0.08, handleLen + w * 0.045, h * 0.055),
      const Radius.circular(4),
    );
    canvas.drawRRect(
      handleRect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [Color(0xFF9E6B43), Color(0xFF5D3A21)],
        ).createShader(handleRect.outerRect),
    );
    canvas.drawRRect(
      handleRect,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.0
        ..color = const Color(0xFFD69F71).withValues(alpha: 0.55),
    );

    // Cabeza maciza del martillo con doble bisel y núcleo luminoso
    final double headW = w * 0.145;
    final double headH = h * 0.185;
    final RRect headRect = RRect.fromRectAndRadius(
      Rect.fromCenter(
        center: Offset(headCenter.dx - w * 0.015, headCenter.dy - h * 0.03),
        width: headW,
        height: headH,
      ),
      const Radius.circular(4.5),
    );
    canvas.drawRRect(
      headRect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF95B0CF),
            Color(0xFF475B73),
            Color(0xFF212E40),
          ],
        ).createShader(headRect.outerRect),
    );
    canvas.drawRRect(
      headRect,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4
        ..color = Color.lerp(
          const Color(0xFFB7D1EC),
          heatPrimary,
          0.35 + impactEnergy * 0.6,
        )!,
    );

    // Detalle luminoso incrustado en el costado del martillo
    final RRect hammerCore = RRect.fromRectAndRadius(
      Rect.fromCenter(
        center: Offset(headCenter.dx - w * 0.015, headCenter.dy - h * 0.03),
        width: headW * 0.42,
        height: headH * 0.34,
      ),
      const Radius.circular(2),
    );
    canvas.drawRRect(
      hammerCore,
      Paint()..color = heatPrimary.withValues(alpha: 0.78 + impactEnergy * 0.22),
    );

    // Perno de pivote decorativo en el puño
    canvas.drawCircle(
      Offset(0, -h * 0.052),
      h * 0.025,
      Paint()..color = const Color(0xFF607793),
    );

    canvas.restore();
  }

  void _paintSparks(
    Canvas canvas,
    Size size,
    Offset origin,
    double impactEnergy,
    Color heatPrimary,
    Color heatSecondary,
  ) {
    // 12 chispas radiales lanzadas justo tras el impacto (cycle en 0.56..0.95).
    final double sinceImpact = (cycle >= 0.56) ? (cycle - 0.56) / 0.40 : (cycle + 0.44) / 0.40;
    if (sinceImpact >= 0.0 && sinceImpact <= 1.0) {
      final double alpha = (1.0 - sinceImpact).clamp(0.0, 1.0);
      for (int i = 0; i < 12; i++) {
        // Ángulos hacia arriba-izquierda y arriba-derecha en abanico
        final double frac = i / 11.0;
        final double angle = -math.pi * 0.92 + frac * math.pi * 0.84;
        final double speed = (0.55 + (i % 3) * 0.25) * size.width * 0.34;
        final double dx = math.cos(angle) * speed * sinceImpact;
        final double dy =
            math.sin(angle) * speed * sinceImpact + (sinceImpact * sinceImpact * size.height * 0.22);
        final Offset tip = Offset(origin.dx + dx, origin.dy + dy);
        final Offset tail = Offset(
          origin.dx + dx * 0.78,
          origin.dy + dy * 0.78,
        );
        final Color c = i % 3 == 0
            ? Colors.white
            : (i.isEven ? heatSecondary : heatPrimary);
        canvas.drawLine(
          tail,
          tip,
          Paint()
            ..strokeCap = StrokeCap.round
            ..strokeWidth = (1.8 - sinceImpact * 1.1).clamp(0.6, 2.0)
            ..color = c.withValues(alpha: alpha * (0.75 + 0.25 * impactEnergy)),
        );
      }
    }

    // 6 brasas suaves ascendentes continuas mientras forja.
    for (int e = 0; e < 6; e++) {
      final double t = (cycle + e * 0.17) % 1.0;
      final double sway = math.sin((t * 2.0 + e) * math.pi) * size.width * 0.04;
      final double ex = origin.dx + ((e - 2.5) * size.width * 0.075) + sway;
      final double ey = origin.dy - t * size.height * 0.48;
      final double eAlpha = math.sin(t * math.pi).clamp(0.0, 1.0) * (0.40 + 0.45 * progress);
      canvas.drawCircle(
        Offset(ex, ey),
        1.2 + (e % 2) * 0.7,
        Paint()..color = (e.isEven ? heatSecondary : heatPrimary).withValues(alpha: eAlpha),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _ForgeHammerAnvilPainter oldDelegate) {
    return oldDelegate.cycle != cycle || oldDelegate.progress != progress;
  }
}
