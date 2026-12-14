// Archivo: flutter_ui/lib/widgets/popups/countdown_assets_dialog.dart
// Propósito: Diálogo modal en Flutter 3.50 / Dart 3.14 para configurar independientemente
// los 3 pasos de la cuenta regresiva estilo FNF ("2 / Ready?", "1 / Set?", "¡YA! / Go"):
// miniatura recortada desde Sparrow .xml o imagen única, selector de imagen/.xml/voz,
// prueba de audio en vivo y restauración de valores por defecto.

import 'dart:math' as math;
import 'dart:ui' as ui;
import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/popup_models.dart';
import 'popup_image_helpers.dart';

class _CountdownSlotMeta {
  const _CountdownSlotMeta({
    required this.slotIndex,
    required this.title,
    required this.badgeText,
    required this.typicalFiles,
    required this.accent,
  });

  final int slotIndex;
  final String title;
  final String badgeText;
  final String typicalFiles;
  final Color accent;
}

const List<_CountdownSlotMeta> _countdownSlotsMeta = [
  _CountdownSlotMeta(
    slotIndex: 0,
    title: 'Paso 1 · 2 (Ready?)',
    badgeText: '2',
    typicalFiles: 'Sprite: ready.png (+ .xml opcional) · Voz: intro2.ogg',
    accent: PopupColors.accentYellow,
  ),
  _CountdownSlotMeta(
    slotIndex: 1,
    title: 'Paso 2 · 1 (Set?)',
    badgeText: '1',
    typicalFiles: 'Sprite: set.png (+ .xml opcional) · Voz: intro1.ogg',
    accent: PopupColors.accentOrange,
  ),
  _CountdownSlotMeta(
    slotIndex: 2,
    title: 'Paso 3 · ¡YA! (Go)',
    badgeText: '¡YA!',
    typicalFiles: 'Sprite: go.png (+ .xml opcional) · Voz: introGo.ogg',
    accent: PopupColors.accentEmerald,
  ),
];

class CountdownAssetsDialog extends StatelessWidget {
  const CountdownAssetsDialog({
    super.key,
    required this.bridge,
    required this.dto,
  });

  final StudioBridge bridge;
  final CountdownDialogDto dto;

  CountdownStepDto? _stepForSlot(int slotIndex) {
    for (final s in dto.steps) {
      if (s.slotIndex == slotIndex) return s;
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double dialogW = (screenSize.width * 0.88).clamp(320.0, 880.0);
    final double dialogH = (screenSize.height * 0.90).clamp(320.0, 580.0);

    return Dialog(
      backgroundColor: PopupColors.bgPanel,
      insetPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(14),
        side: const BorderSide(color: PopupColors.borderSubtle),
      ),
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: dialogW,
          maxHeight: dialogH,
        ),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  const Icon(
                    Icons.timer_rounded,
                    color: PopupColors.accentYellow,
                    size: 22,
                  ),
                  const SizedBox(width: 8),
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Sprites y Voces de Cuenta Regresiva (2 · 1 · ¡YA!)',
                          style: TextStyle(
                            color: PopupColors.textPrimary,
                            fontWeight: FontWeight.bold,
                            fontSize: 15,
                          ),
                        ),
                        Text(
                          'Carga imágenes PNG/ASTC + .xml opcional y audios separados (.ogg, .wav, .mp3) por cada paso',
                          style: TextStyle(
                            color: PopupColors.textMuted,
                            fontSize: 11,
                          ),
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    tooltip: 'Cerrar',
                    onPressed: bridge.dismissCountdownAssetsDialog,
                    icon: const Icon(
                      Icons.close_rounded,
                      color: PopupColors.textMuted,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              Expanded(
                child: SingleChildScrollView(
                  child: Column(
                    children: [
                      for (int i = 0; i < _countdownSlotsMeta.length; i++) ...[
                        _CountdownSlotCard(
                          meta: _countdownSlotsMeta[i],
                          step: _stepForSlot(_countdownSlotsMeta[i].slotIndex),
                          onImportImage: () => bridge.importCountdownImage(
                            _countdownSlotsMeta[i].slotIndex,
                          ),
                          onImportXml: () => bridge.importCountdownXml(
                            _countdownSlotsMeta[i].slotIndex,
                          ),
                          onClearSprite: () => bridge.clearCountdownSprite(
                            _countdownSlotsMeta[i].slotIndex,
                          ),
                          onImportAudio: () => bridge.importCountdownAudio(
                            _countdownSlotsMeta[i].slotIndex,
                          ),
                          onPreviewAudio: () => bridge.previewCountdownAudio(
                            _countdownSlotsMeta[i].slotIndex,
                          ),
                          onClearAudio: () => bridge.clearCountdownAudio(
                            _countdownSlotsMeta[i].slotIndex,
                          ),
                        ),
                        if (i + 1 < _countdownSlotsMeta.length)
                          const SizedBox(height: 8),
                      ],
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 10),
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 8,
                children: [
                  OutlinedButton.icon(
                    onPressed: bridge.restoreDefaultCountdownAssets,
                    style: OutlinedButton.styleFrom(
                      side: const BorderSide(color: PopupColors.borderSubtle),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 8,
                      ),
                    ),
                    icon: const Icon(
                      Icons.restart_alt_rounded,
                      color: PopupColors.accentYellow,
                      size: 16,
                    ),
                    label: const Text(
                      'Restaurar 2-1-¡YA! por defecto',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        color: PopupColors.accentYellow,
                        fontSize: 11.5,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                  FilledButton(
                    onPressed: bridge.dismissCountdownAssetsDialog,
                    style: FilledButton.styleFrom(
                      backgroundColor: PopupColors.accentOrange,
                      foregroundColor: const Color(0xFF1F0C00),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 18,
                        vertical: 8,
                      ),
                    ),
                    child: const Text(
                      'Listo',
                      style: TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.bold,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _CountdownSlotCard extends StatelessWidget {
  const _CountdownSlotCard({
    required this.meta,
    required this.step,
    required this.onImportImage,
    required this.onImportXml,
    required this.onClearSprite,
    required this.onImportAudio,
    required this.onPreviewAudio,
    required this.onClearAudio,
  });

  final _CountdownSlotMeta meta;
  final CountdownStepDto? step;
  final VoidCallback onImportImage;
  final VoidCallback onImportXml;
  final VoidCallback onClearSprite;
  final VoidCallback onImportAudio;
  final VoidCallback onPreviewAudio;
  final VoidCallback onClearAudio;

  @override
  Widget build(BuildContext context) {
    final bool hasBitmap =
        step?.previewBase64 != null && step!.previewBase64!.isNotEmpty;
    final bool hasSprite = step?.imageName != null || hasBitmap;
    final bool hasXml = step?.xmlName != null;
    final bool hasAudio = step?.audioName != null;
    final SparrowFrameDto? firstFrame = step?.firstFrame;

    final StringBuffer spriteSummaryBuf = StringBuffer(
      step?.imageName ?? 'Sprite vectorial por defecto',
    );
    if (step?.xmlName != null) {
      spriteSummaryBuf.write(' · ${step!.xmlName} (${step!.frameCount}f)');
    }
    final String spriteSummary = spriteSummaryBuf.toString();

    final String audioSummary = step?.audioName != null
        ? (step!.audioDurationMs > 0.0
            ? '${step!.audioName} (${(step!.audioDurationMs / 1000.0).toStringAsFixed(2)}s)'
            : step!.audioName!)
        : 'Voz/SFX: Tono sintetizado por defecto';

    return Container(
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: PopupColors.bgCard,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: (hasSprite || hasAudio)
              ? meta.accent.withValues(alpha: 0.55)
              : PopupColors.borderSubtle,
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          Container(
            width: 64,
            height: 64,
            decoration: BoxDecoration(
              color: PopupColors.bgDark,
              borderRadius: BorderRadius.circular(8),
            ),
            alignment: Alignment.center,
            child: hasBitmap
                ? DecodedUiImageBuilder(
                    base64Data: step!.previewBase64,
                    builder: (context, uiImg) {
                      if (uiImg == null) {
                        return Text(
                          meta.badgeText,
                          style: TextStyle(
                            color: meta.accent,
                            fontWeight: FontWeight.w800,
                            fontSize: meta.slotIndex == 2 ? 17 : 24,
                          ),
                        );
                      }
                      return CustomPaint(
                        size: const Size(56, 56),
                        painter: _CountdownThumbPainter(
                          image: uiImg,
                          origWidth: step!.origWidth,
                          origHeight: step!.origHeight,
                          firstFrame: firstFrame,
                        ),
                      );
                    },
                  )
                : Text(
                    meta.badgeText,
                    style: TextStyle(
                      color: meta.accent,
                      fontWeight: FontWeight.w800,
                      fontSize: meta.slotIndex == 2 ? 17 : 24,
                    ),
                  ),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Expanded(
                      child: Text(
                        meta.title,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: meta.accent,
                          fontWeight: FontWeight.bold,
                          fontSize: 13,
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    Flexible(
                      child: Text(
                        meta.typicalFiles,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          color: PopupColors.textMuted,
                          fontSize: 9.5,
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 5),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        spriteSummary,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: hasSprite
                              ? PopupColors.textPrimary
                              : PopupColors.textMuted,
                          fontSize: 11,
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    _SmallOutlinedChipButton(
                      icon: Icons.image_rounded,
                      iconColor: meta.accent,
                      label: 'Imagen',
                      labelColor: PopupColors.textPrimary,
                      onPressed: onImportImage,
                    ),
                    const SizedBox(width: 6),
                    _SmallOutlinedChipButton(
                      icon: Icons.code_rounded,
                      iconColor: PopupColors.accentAmberGold,
                      label: hasXml ? '.XML ✓' : '+ .XML',
                      labelColor: hasXml
                          ? PopupColors.accentEmerald
                          : PopupColors.textPrimary,
                      onPressed: onImportXml,
                    ),
                    if (hasSprite || hasXml) ...[
                      const SizedBox(width: 4),
                      SizedBox(
                        width: 28,
                        height: 28,
                        child: IconButton(
                          padding: EdgeInsets.zero,
                          tooltip: 'Quitar sprite',
                          onPressed: onClearSprite,
                          icon: const Icon(
                            Icons.delete_outline_rounded,
                            color: PopupColors.accentCoral,
                            size: 16,
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
                const SizedBox(height: 5),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        audioSummary,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: hasAudio
                              ? PopupColors.accentEmerald
                              : PopupColors.textMuted,
                          fontSize: 11,
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    _SmallOutlinedChipButton(
                      icon: Icons.audio_file_rounded,
                      iconColor: PopupColors.accentEmerald,
                      label: 'Voz/SFX',
                      labelColor: PopupColors.textPrimary,
                      onPressed: onImportAudio,
                    ),
                    const SizedBox(width: 6),
                    _SmallOutlinedChipButton(
                      icon: Icons.play_arrow_rounded,
                      iconColor: PopupColors.accentOrange,
                      label: 'Probar',
                      labelColor: PopupColors.accentOrange,
                      onPressed: onPreviewAudio,
                    ),
                    if (hasAudio) ...[
                      const SizedBox(width: 4),
                      SizedBox(
                        width: 28,
                        height: 28,
                        child: IconButton(
                          padding: EdgeInsets.zero,
                          tooltip: 'Quitar audio',
                          onPressed: onClearAudio,
                          icon: const Icon(
                            Icons.delete_outline_rounded,
                            color: PopupColors.accentCoral,
                            size: 16,
                          ),
                        ),
                      ),
                    ],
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

class _SmallOutlinedChipButton extends StatelessWidget {
  const _SmallOutlinedChipButton({
    required this.icon,
    required this.iconColor,
    required this.label,
    required this.labelColor,
    required this.onPressed,
  });

  final IconData icon;
  final Color iconColor;
  final String label;
  final Color labelColor;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 28,
      child: OutlinedButton(
        onPressed: onPressed,
        style: OutlinedButton.styleFrom(
          side: const BorderSide(color: PopupColors.borderSubtle),
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
          minimumSize: Size.zero,
          tapTargetSize: MaterialTapTargetSize.shrinkWrap,
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, color: iconColor, size: 13),
            const SizedBox(width: 4),
            Text(
              label,
              maxLines: 1,
              softWrap: false,
              style: TextStyle(
                color: labelColor,
                fontSize: 10.5,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _CountdownThumbPainter extends CustomPainter {
  const _CountdownThumbPainter({
    required this.image,
    required this.origWidth,
    required this.origHeight,
    required this.firstFrame,
  });

  final ui.Image image;
  final int origWidth;
  final int origHeight;
  final SparrowFrameDto? firstFrame;

  @override
  void paint(Canvas canvas, Size size) {
    final Paint paint = Paint()..filterQuality = FilterQuality.medium;
    final SparrowFrameDto? frame = firstFrame;
    if (frame != null && frame.found && frame.width > 0 && frame.height > 0) {
      final double safeOrigW = math.max(1, origWidth).toDouble();
      final double safeOrigH = math.max(1, origHeight).toDouble();
      final double scaleX = image.width.toDouble() / safeOrigW;
      final double scaleY = image.height.toDouble() / safeOrigH;
      final double srcX = (frame.x * scaleX).clamp(0.0, image.width - 1.0);
      final double srcY = (frame.y * scaleY).clamp(0.0, image.height - 1.0);
      final double srcW =
          (frame.width * scaleX).clamp(1.0, image.width.toDouble() - srcX);
      final double srcH =
          (frame.height * scaleY).clamp(1.0, image.height.toDouble() - srcY);

      final double visW =
          math.max(1, frame.rotated ? frame.height : frame.width).toDouble();
      final double visH =
          math.max(1, frame.rotated ? frame.width : frame.height).toDouble();
      final double fit = math.min(size.width / visW, size.height / visH);
      final double dstW = math.max(1.0, frame.width * fit);
      final double dstH = math.max(1.0, frame.height * fit);
      final double cx = size.width * 0.5;
      final double cy = size.height * 0.5;

      canvas.save();
      if (frame.rotated) {
        canvas.translate(cx, cy);
        canvas.rotate(-math.pi / 2.0);
        canvas.translate(-cx, -cy);
      }
      canvas.drawImageRect(
        image,
        Rect.fromLTWH(srcX, srcY, srcW, srcH),
        Rect.fromLTWH(cx - dstW * 0.5, cy - dstH * 0.5, dstW, dstH),
        paint,
      );
      canvas.restore();
      return;
    }

    final double fit = math.min(
      size.width / math.max(1, image.width),
      size.height / math.max(1, image.height),
    );
    final double dstW = math.max(1.0, image.width * fit);
    final double dstH = math.max(1.0, image.height * fit);
    canvas.drawImageRect(
      image,
      Rect.fromLTWH(0, 0, image.width.toDouble(), image.height.toDouble()),
      Rect.fromLTWH(
        (size.width - dstW) * 0.5,
        (size.height - dstH) * 0.5,
        dstW,
        dstH,
      ),
      paint,
    );
  }

  @override
  bool shouldRepaint(covariant _CountdownThumbPainter oldDelegate) {
    return oldDelegate.image != image ||
        oldDelegate.origWidth != origWidth ||
        oldDelegate.origHeight != origHeight ||
        oldDelegate.firstFrame != firstFrame;
  }
}
