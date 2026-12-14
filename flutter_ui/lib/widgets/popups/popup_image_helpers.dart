// Archivo: flutter_ui/lib/widgets/popups/popup_image_helpers.dart
// Propósito: Utilidades compartidas de decodificación eficiente de imágenes Base64 PNG
// (tanto en memoria `Uint8List` como en `dart:ui.Image` asíncrona para `CustomPaint`)
// evitando recargas redundantes en los cuadros de diálogo de Cuenta Regresiva,
// Íconos de Personajes y Skin de Flechas / Note Splashes.

import 'dart:typed_data';
import 'dart:ui' as ui;
import 'package:material_ui/material_ui.dart';
import '../../models/popup_models.dart';

/// Muestra una vista previa PNG codificada en Base64 manteniendo caché de bytes.
class Base64ImageView extends StatefulWidget {
  const Base64ImageView({
    super.key,
    required this.base64Data,
    this.width,
    this.height,
    this.fit = BoxFit.contain,
    this.filterQuality = FilterQuality.high,
    this.placeholder,
  });

  final String? base64Data;
  final double? width;
  final double? height;
  final BoxFit fit;
  final FilterQuality filterQuality;
  final Widget? placeholder;

  @override
  State<Base64ImageView> createState() => _Base64ImageViewState();
}

class _Base64ImageViewState extends State<Base64ImageView> {
  Uint8List? _bytes;

  @override
  void initState() {
    super.initState();
    _bytes = decodeBase64Bytes(widget.base64Data);
  }

  @override
  void didUpdateWidget(covariant Base64ImageView oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.base64Data != widget.base64Data) {
      _bytes = decodeBase64Bytes(widget.base64Data);
    }
  }

  @override
  Widget build(BuildContext context) {
    final bytes = _bytes;
    if (bytes == null || bytes.isEmpty) {
      return widget.placeholder ?? const SizedBox.shrink();
    }
    return Image.memory(
      bytes,
      width: widget.width,
      height: widget.height,
      fit: widget.fit,
      filterQuality: widget.filterQuality,
      gaplessPlayback: true,
      errorBuilder: (_, _, _) => widget.placeholder ?? const SizedBox.shrink(),
    );
  }
}

/// Decodifica una cadena Base64 a `dart:ui.Image` solo cuando cambia su contenido
/// y libera automáticamente instancias obsoletas al desmontarse.
class DecodedUiImageBuilder extends StatefulWidget {
  const DecodedUiImageBuilder({
    super.key,
    required this.base64Data,
    required this.builder,
  });

  final String? base64Data;
  final Widget Function(BuildContext context, ui.Image? image) builder;

  @override
  State<DecodedUiImageBuilder> createState() => _DecodedUiImageBuilderState();
}

class _DecodedUiImageBuilderState extends State<DecodedUiImageBuilder> {
  ui.Image? _image;
  int _generation = 0;

  @override
  void initState() {
    super.initState();
    _decodeIfNeeded();
  }

  @override
  void didUpdateWidget(covariant DecodedUiImageBuilder oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.base64Data != widget.base64Data) {
      _decodeIfNeeded();
    }
  }

  void _decodeIfNeeded() {
    final int gen = ++_generation;
    final bytes = decodeBase64Bytes(widget.base64Data);
    if (bytes == null || bytes.isEmpty) {
      final previous = _image;
      _image = null;
      previous?.dispose();
      return;
    }

    ui.decodeImageFromList(bytes, (ui.Image decoded) {
      if (!mounted || gen != _generation) {
        decoded.dispose();
        return;
      }
      final previous = _image;
      setState(() {
        _image = decoded;
      });
      if (previous != null && !identical(previous, decoded)) {
        previous.dispose();
      }
    });
  }

  @override
  void dispose() {
    _generation += 1;
    _image?.dispose();
    _image = null;
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return widget.builder(context, _image);
  }
}
