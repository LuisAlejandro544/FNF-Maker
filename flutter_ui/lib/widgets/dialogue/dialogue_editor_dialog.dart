// Archivo: flutter_ui/lib/widgets/dialogue/dialogue_editor_dialog.dart
// Propósito: Ventana emergente modular en Flutter para configurar el diálogo opcional previo
// a la canción (Psych .json/.txt, V-Slice conversations/speakers .json y Codename .xml).
// Usa barra `Wrap` adaptativa para evitar recortes en `Exportar` / `Limpiar` y paneles con
// scroll independiente en formato apaisado móvil.

import 'package:material_ui/material_ui.dart';
import '../../bridge/studio_bridge.dart';
import '../../models/chart_models.dart';
import '../../theme/studio_theme.dart';
import 'dialogue_bubble_dialog.dart';
import 'dialogue_portraits_dialog.dart';

class _SideOption {
  const _SideOption(this.key, this.label, this.accent);

  final String key;
  final String label;
  final Color accent;
}

class _BoxStateOption {
  const _BoxStateOption(this.key, this.label, this.accent);

  final String key;
  final String label;
  final Color accent;
}

const List<_SideOption> _sideOptions = [
  _SideOption('left', 'Izquierda · Rival', StudioColors.rose),
  _SideOption('center', 'Centro · Cabina', StudioColors.amber),
  _SideOption('right', 'Derecha · Jugador', StudioColors.emerald),
];

const List<_BoxStateOption> _boxStateOptions = [
  _BoxStateOption('normal', 'Normal', StudioColors.orange),
  _BoxStateOption('angry', 'Enojado', StudioColors.rose),
  _BoxStateOption('thought', 'Pensando', Color(0xFF38BDF8)),
  _BoxStateOption('shouting', 'Gritando', StudioColors.amber),
];

class DialogueEditorDialog extends StatefulWidget {
  const DialogueEditorDialog({
    super.key,
    required this.bridge,
  });

  final StudioBridge bridge;

  @override
  State<DialogueEditorDialog> createState() => _DialogueEditorDialogState();
}

class _DialogueEditorDialogState extends State<DialogueEditorDialog> {
  late final TextEditingController _displayNameController;
  late final TextEditingController _speakerController;
  late final TextEditingController _expressionController;
  late final TextEditingController _lineTextController;

  int _editingIndex = -1;
  String _side = 'left';
  String _boxState = 'normal';
  double _speed = 0.045;
  final String _sound = '';
  String _portraitEntityId = '';

  @override
  void initState() {
    super.initState();
    _displayNameController = TextEditingController();
    _speakerController = TextEditingController(text: 'opponent_main');
    _expressionController = TextEditingController(text: 'normal');
    _lineTextController = TextEditingController();
  }

  @override
  void dispose() {
    _displayNameController.dispose();
    _speakerController.dispose();
    _expressionController.dispose();
    _lineTextController.dispose();
    super.dispose();
  }

  void _loadLineIntoForm(DialogueLineDto line) {
    setState(() {
      _editingIndex = line.index;
      _speakerController.text = line.speaker;
      _displayNameController.text = line.displayName;
      _side = line.side.trim().isEmpty ? 'left' : line.side;
      _boxState = line.boxState.trim().isEmpty ? 'normal' : line.boxState;
      _expressionController.text =
          line.expression.trim().isEmpty ? 'normal' : line.expression;
      _speed = line.speed.clamp(0.015, 0.12);
      _portraitEntityId = line.portraitEntityId ?? '';
      _lineTextController.text = line.text;
    });
  }

  void _resetFormForNewLine(DialogueConfigDto dialogue) {
    setState(() {
      _editingIndex = -1;
      _lineTextController.clear();
      _expressionController.text = 'normal';
      _boxState = 'normal';
      if (dialogue.lines.isNotEmpty) {
        final lastSide = dialogue.lines.last.side;
        _side = lastSide == 'left' ? 'right' : 'left';
        _speakerController.text = _side == 'right' ? 'bf' : 'opponent_main';
        _displayNameController.text = _side == 'right' ? 'Jugador' : 'Rival';
      }
    });
  }

  Future<void> _openPortraitsDialog() async {
    await showDialog<void>(
      context: context,
      barrierDismissible: true,
      builder: (_) => DialoguePortraitsDialog(bridge: widget.bridge),
    );
  }

  Future<void> _openBubbleDialog() async {
    await showDialog<void>(
      context: context,
      barrierDismissible: true,
      builder: (_) => DialogueBubbleDialog(bridge: widget.bridge),
    );
  }

  @override
  Widget build(BuildContext context) {
    final Size screenSize = MediaQuery.sizeOf(context);
    final double viewBottom = MediaQuery.viewInsetsOf(context).bottom;
    final double safeAvailW = (screenSize.width - 28).clamp(280.0, 980.0);
    final double safeAvailH = (screenSize.height - viewBottom - 20).clamp(180.0, 660.0);
    final double dialogW = (screenSize.width * 0.94).clamp(280.0, safeAvailW);
    final double dialogH = (screenSize.height * 0.92).clamp(180.0, safeAvailH);

    return AnimatedBuilder(
      animation: widget.bridge,
      builder: (context, _) {
        final payload = widget.bridge.payload;
        final dialogue = payload.dialogue;
        final entities = payload.stageEntities;

        return Dialog(
          backgroundColor: StudioColors.bgCard,
          insetPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
            side: const BorderSide(color: StudioColors.borderStrong),
          ),
          child: SizedBox(
            width: dialogW,
            height: dialogH,
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  // Cabecera
                  Row(
                    children: [
                      const Icon(
                        Icons.chat_bubble_outline_rounded,
                        color: StudioColors.orange,
                        size: 20,
                      ),
                      const SizedBox(width: 8),
                      const Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Diálogos Previos a la Canción (Opcional)',
                              style: TextStyle(
                                color: StudioColors.textPrimary,
                                fontWeight: FontWeight.w800,
                                fontSize: 15,
                              ),
                            ),
                            Text(
                              'Compatible con Psych (.json/.txt), V-Slice (conversations/speakers .json) y Codename (.xml). Si está desactivado, la canción inicia directo.',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: StudioColors.textSecondary,
                                fontSize: 10.5,
                              ),
                            ),
                          ],
                        ),
                      ),
                      if (dialogue.sourceFormat != null &&
                          dialogue.sourceFormat!.trim().isNotEmpty) ...[
                        Container(
                          margin: const EdgeInsets.only(right: 6),
                          padding: const EdgeInsets.symmetric(
                            horizontal: 7,
                            vertical: 3,
                          ),
                          decoration: BoxDecoration(
                            color: StudioColors.orange.withValues(alpha: 0.16),
                            borderRadius: BorderRadius.circular(6),
                            border: Border.all(
                              color: StudioColors.orange.withValues(alpha: 0.45),
                            ),
                          ),
                          child: Text(
                            dialogue.sourceFormat!.toUpperCase(),
                            style: const TextStyle(
                              color: StudioColors.orange,
                              fontSize: 10,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                        ),
                      ],
                      IconButton(
                        onPressed: () => Navigator.of(context).pop(),
                        icon: const Icon(
                          Icons.close_rounded,
                          color: StudioColors.textSecondary,
                        ),
                        visualDensity: VisualDensity.compact,
                      ),
                    ],
                  ),
                  const SizedBox(height: 8),

                  // Barra de configuración rápida adaptativa (Wrap para evitar recorte horizontal)
                  Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 6,
                    ),
                    decoration: BoxDecoration(
                      color: StudioColors.bgCardElevated,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: StudioColors.borderSubtle),
                    ),
                    child: Wrap(
                      spacing: 8,
                      runSpacing: 6,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      alignment: WrapAlignment.spaceBetween,
                      children: [
                        Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            InkWell(
                              borderRadius: BorderRadius.circular(8),
                              onTap: () => widget.bridge.setDialogueSettings(
                                enabled: !dialogue.enabled,
                                skipAllowed: dialogue.skipAllowed,
                                boxStyle: dialogue.boxStyle,
                              ),
                              child: Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  SizedBox(
                                    height: 28,
                                    child: FittedBox(
                                      fit: BoxFit.contain,
                                      child: Switch(
                                        value: dialogue.enabled,
                                        activeThumbColor: StudioColors.emerald,
                                        activeTrackColor: StudioColors.emerald
                                            .withValues(alpha: 0.42),
                                        materialTapTargetSize:
                                            MaterialTapTargetSize.shrinkWrap,
                                        onChanged: (val) =>
                                            widget.bridge.setDialogueSettings(
                                          enabled: val,
                                          skipAllowed: dialogue.skipAllowed,
                                          boxStyle: dialogue.boxStyle,
                                        ),
                                      ),
                                    ),
                                  ),
                                  const SizedBox(width: 4),
                                  Text(
                                    'Activar diálogo',
                                    style: TextStyle(
                                      color: dialogue.enabled
                                          ? StudioColors.emerald
                                          : StudioColors.textSecondary,
                                      fontSize: 11.5,
                                      fontWeight: FontWeight.w800,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                            const SizedBox(width: 10),
                            InkWell(
                              borderRadius: BorderRadius.circular(8),
                              onTap: () => widget.bridge.setDialogueSettings(
                                enabled: dialogue.enabled,
                                skipAllowed: !dialogue.skipAllowed,
                                boxStyle: dialogue.boxStyle,
                              ),
                              child: Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  SizedBox(
                                    height: 28,
                                    child: FittedBox(
                                      fit: BoxFit.contain,
                                      child: Switch(
                                        value: dialogue.skipAllowed,
                                        activeThumbColor: StudioColors.orange,
                                        activeTrackColor: StudioColors.orange
                                            .withValues(alpha: 0.42),
                                        materialTapTargetSize:
                                            MaterialTapTargetSize.shrinkWrap,
                                        onChanged: (val) =>
                                            widget.bridge.setDialogueSettings(
                                          enabled: dialogue.enabled,
                                          skipAllowed: val,
                                          boxStyle: dialogue.boxStyle,
                                        ),
                                      ),
                                    ),
                                  ),
                                  const SizedBox(width: 4),
                                  const Text(
                                    'Botón Saltar',
                                    style: TextStyle(
                                      color: StudioColors.textPrimary,
                                      fontSize: 11,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ],
                        ),
                        Wrap(
                          spacing: 6,
                          runSpacing: 6,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            SizedBox(
                              height: 30,
                              child: FilledButton.icon(
                                onPressed: widget.bridge.importDialogue,
                                style: FilledButton.styleFrom(
                                  backgroundColor: StudioColors.orange,
                                  foregroundColor: const Color(0xFF1F0C00),
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 10,
                                  ),
                                ),
                                icon: const Icon(Icons.upload_file_rounded,
                                    size: 14),
                                label: const Text(
                                  'Importar .json/.xml/.txt',
                                  maxLines: 1,
                                  softWrap: false,
                                  style: TextStyle(
                                    fontSize: 10.5,
                                    fontWeight: FontWeight.w800,
                                  ),
                                ),
                              ),
                            ),
                            SizedBox(
                              height: 30,
                              child: OutlinedButton.icon(
                                onPressed: _openPortraitsDialog,
                                style: OutlinedButton.styleFrom(
                                  foregroundColor: StudioColors.emerald,
                                  side: BorderSide(
                                    color: StudioColors.emerald
                                        .withValues(alpha: 0.6),
                                  ),
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 9,
                                  ),
                                ),
                                icon: const Icon(Icons.face_rounded, size: 14),
                                label: Text(
                                  'Retratos (${dialogue.portraits.length})',
                                  maxLines: 1,
                                  softWrap: false,
                                  style: const TextStyle(
                                    fontSize: 10.5,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                              ),
                            ),
                            SizedBox(
                              height: 30,
                              child: OutlinedButton.icon(
                                onPressed: _openBubbleDialog,
                                style: OutlinedButton.styleFrom(
                                  foregroundColor: dialogue.bubble != null
                                      ? StudioColors.orange
                                      : StudioColors.textPrimary,
                                  side: BorderSide(
                                    color: dialogue.bubble != null
                                        ? StudioColors.orange
                                            .withValues(alpha: 0.7)
                                        : StudioColors.borderStrong,
                                  ),
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 9,
                                  ),
                                ),
                                icon: const Icon(
                                  Icons.chat_bubble_rounded,
                                  size: 14,
                                ),
                                label: Text(
                                  dialogue.bubble != null
                                      ? 'Burbuja ✓'
                                      : 'Burbuja',
                                  maxLines: 1,
                                  softWrap: false,
                                  style: const TextStyle(
                                    fontSize: 10.5,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                              ),
                            ),
                            SizedBox(
                              height: 30,
                              child: OutlinedButton.icon(
                                onPressed: dialogue.lines.isNotEmpty
                                    ? widget.bridge.exportDialogueJson
                                    : null,
                                style: OutlinedButton.styleFrom(
                                  foregroundColor: StudioColors.textPrimary,
                                  side: const BorderSide(
                                    color: StudioColors.borderStrong,
                                  ),
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 9,
                                  ),
                                ),
                                icon: const Icon(Icons.download_rounded,
                                    size: 14),
                                label: const Text(
                                  'Exportar',
                                  maxLines: 1,
                                  softWrap: false,
                                  style: TextStyle(fontSize: 10.5),
                                ),
                              ),
                            ),
                            SizedBox(
                              height: 30,
                              child: OutlinedButton.icon(
                                onPressed: dialogue.lines.isNotEmpty
                                    ? () {
                                        _resetFormForNewLine(dialogue);
                                        widget.bridge.clearDialogue();
                                      }
                                    : null,
                                style: OutlinedButton.styleFrom(
                                  foregroundColor: StudioColors.rose,
                                  side: BorderSide(
                                    color:
                                        StudioColors.rose.withValues(alpha: 0.6),
                                  ),
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 9,
                                  ),
                                ),
                                icon: const Icon(Icons.delete_outline_rounded,
                                    size: 14),
                                label: const Text(
                                  'Limpiar',
                                  maxLines: 1,
                                  softWrap: false,
                                  style: TextStyle(fontSize: 10.5),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 8),

                  // Cuerpo dividido: Líneas + Formulario
                  Expanded(
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        // Panel izquierdo: Lista de líneas
                        Expanded(
                          flex: 46,
                          child: Container(
                            padding: const EdgeInsets.all(10),
                            decoration: BoxDecoration(
                              color: StudioColors.bgCardElevated,
                              borderRadius: BorderRadius.circular(10),
                              border:
                                  Border.all(color: StudioColors.borderSubtle),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                Row(
                                  children: [
                                    Expanded(
                                      child: Column(
                                        crossAxisAlignment:
                                            CrossAxisAlignment.start,
                                        children: [
                                          Text(
                                            'Líneas (${dialogue.lines.length})',
                                            style: const TextStyle(
                                              color: StudioColors.textPrimary,
                                              fontWeight: FontWeight.w800,
                                              fontSize: 13,
                                            ),
                                          ),
                                          if (dialogue.sourceName != null &&
                                              dialogue.sourceName!
                                                  .trim()
                                                  .isNotEmpty)
                                            Text(
                                              'Origen: ${dialogue.sourceName}',
                                              maxLines: 1,
                                              overflow: TextOverflow.ellipsis,
                                              style: const TextStyle(
                                                color:
                                                    StudioColors.textSecondary,
                                                fontSize: 9.5,
                                              ),
                                            ),
                                        ],
                                      ),
                                    ),
                                    SizedBox(
                                      height: 28,
                                      child: OutlinedButton.icon(
                                        onPressed: () =>
                                            _resetFormForNewLine(dialogue),
                                        style: OutlinedButton.styleFrom(
                                          foregroundColor:
                                              StudioColors.textPrimary,
                                          side: const BorderSide(
                                            color: StudioColors.borderStrong,
                                          ),
                                          padding: const EdgeInsets.symmetric(
                                            horizontal: 8,
                                          ),
                                        ),
                                        icon: const Icon(Icons.add_rounded,
                                            size: 14),
                                        label: const Text(
                                          'Nueva línea',
                                          style: TextStyle(fontSize: 10),
                                        ),
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 8),
                                Expanded(
                                  child: dialogue.lines.isEmpty
                                      ? Container(
                                          padding: const EdgeInsets.all(14),
                                          decoration: BoxDecoration(
                                            color: StudioColors.bgWell,
                                            borderRadius:
                                                BorderRadius.circular(8),
                                          ),
                                          alignment: Alignment.center,
                                          child: const Column(
                                            mainAxisSize: MainAxisSize.min,
                                            children: [
                                              Text(
                                                'Sin líneas de diálogo',
                                                style: TextStyle(
                                                  color:
                                                      StudioColors.textPrimary,
                                                  fontWeight: FontWeight.w800,
                                                  fontSize: 13,
                                                ),
                                              ),
                                              SizedBox(height: 6),
                                              Text(
                                                'Importa dialogue.json/.txt (Psych), conversations/*.json o speakers/*.json (V-Slice), dialogue.xml (Codename) o redacta líneas manualmente en el panel derecho.',
                                                textAlign: TextAlign.center,
                                                style: TextStyle(
                                                  color: StudioColors
                                                      .textSecondary,
                                                  fontSize: 11,
                                                ),
                                              ),
                                            ],
                                          ),
                                        )
                                      : ListView.separated(
                                          itemCount: dialogue.lines.length,
                                          separatorBuilder: (_, __) =>
                                              const SizedBox(height: 6),
                                          itemBuilder: (context, idx) {
                                            final line = dialogue.lines[idx];
                                            final bool isEditing =
                                                _editingIndex == line.index;
                                            final _SideOption sideMeta =
                                                _sideOptions.firstWhere(
                                              (o) => o.key == line.side,
                                              orElse: () => _sideOptions.first,
                                            );
                                            final String titleText =
                                                line.displayName
                                                        .trim()
                                                        .isNotEmpty
                                                    ? line.displayName
                                                    : line.speaker
                                                            .trim()
                                                            .isNotEmpty
                                                        ? line.speaker
                                                        : 'Personaje';

                                            return InkWell(
                                              borderRadius:
                                                  BorderRadius.circular(8),
                                              onTap: () =>
                                                  _loadLineIntoForm(line),
                                              child: Container(
                                                padding:
                                                    const EdgeInsets.all(8),
                                                decoration: BoxDecoration(
                                                  color: isEditing
                                                      ? sideMeta.accent
                                                          .withValues(
                                                              alpha: 0.14)
                                                      : StudioColors.bgCard,
                                                  borderRadius:
                                                      BorderRadius.circular(8),
                                                  border: Border.all(
                                                    color: isEditing
                                                        ? sideMeta.accent
                                                        : StudioColors
                                                            .borderSubtle,
                                                  ),
                                                ),
                                                child: Column(
                                                  crossAxisAlignment:
                                                      CrossAxisAlignment.start,
                                                  children: [
                                                    Row(
                                                      children: [
                                                        Text(
                                                          '#${idx + 1}',
                                                          style:
                                                              const TextStyle(
                                                            color: StudioColors
                                                                .textSecondary,
                                                            fontSize: 10,
                                                            fontWeight:
                                                                FontWeight.w800,
                                                          ),
                                                        ),
                                                        const SizedBox(
                                                            width: 6),
                                                        Expanded(
                                                          child: Text(
                                                            titleText,
                                                            maxLines: 1,
                                                            overflow:
                                                                TextOverflow
                                                                    .ellipsis,
                                                            style: TextStyle(
                                                              color: sideMeta
                                                                  .accent,
                                                              fontSize: 11.5,
                                                              fontWeight:
                                                                  FontWeight
                                                                      .w800,
                                                            ),
                                                          ),
                                                        ),
                                                        Text(
                                                          '${sideMeta.key.toUpperCase()} · ${line.boxState}',
                                                          style:
                                                              const TextStyle(
                                                            color: StudioColors
                                                                .textSecondary,
                                                            fontSize: 9.5,
                                                          ),
                                                        ),
                                                      ],
                                                    ),
                                                    const SizedBox(height: 3),
                                                    Text(
                                                      line.text,
                                                      maxLines: 2,
                                                      overflow:
                                                          TextOverflow.ellipsis,
                                                      style: const TextStyle(
                                                        color: StudioColors
                                                            .textPrimary,
                                                        fontSize: 11,
                                                      ),
                                                    ),
                                                    Row(
                                                      mainAxisAlignment:
                                                          MainAxisAlignment.end,
                                                      children: [
                                                        IconButton(
                                                          onPressed: idx > 0
                                                              ? () => widget
                                                                  .bridge
                                                                  .moveDialogueLine(
                                                                  idx,
                                                                  idx - 1,
                                                                )
                                                              : null,
                                                          icon: const Icon(
                                                            Icons
                                                                .arrow_upward_rounded,
                                                            size: 14,
                                                          ),
                                                          visualDensity:
                                                              VisualDensity
                                                                  .compact,
                                                        ),
                                                        IconButton(
                                                          onPressed: idx <
                                                                  dialogue.lines
                                                                          .length -
                                                                      1
                                                              ? () => widget
                                                                  .bridge
                                                                  .moveDialogueLine(
                                                                  idx,
                                                                  idx + 1,
                                                                )
                                                              : null,
                                                          icon: const Icon(
                                                            Icons
                                                                .arrow_downward_rounded,
                                                            size: 14,
                                                          ),
                                                          visualDensity:
                                                              VisualDensity
                                                                  .compact,
                                                        ),
                                                        IconButton(
                                                          onPressed: () =>
                                                              _loadLineIntoForm(
                                                                  line),
                                                          icon: const Icon(
                                                            Icons.edit_rounded,
                                                            size: 14,
                                                            color: StudioColors
                                                                .orange,
                                                          ),
                                                          visualDensity:
                                                              VisualDensity
                                                                  .compact,
                                                        ),
                                                        IconButton(
                                                          onPressed: () {
                                                            if (_editingIndex ==
                                                                line.index) {
                                                              setState(() =>
                                                                  _editingIndex =
                                                                      -1);
                                                            }
                                                            widget.bridge
                                                                .removeDialogueLine(
                                                                    line.index);
                                                          },
                                                          icon: const Icon(
                                                            Icons
                                                                .delete_outline_rounded,
                                                            size: 14,
                                                            color: StudioColors
                                                                .rose,
                                                          ),
                                                          visualDensity:
                                                              VisualDensity
                                                                  .compact,
                                                        ),
                                                      ],
                                                    ),
                                                  ],
                                                ),
                                              ),
                                            );
                                          },
                                        ),
                                ),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(width: 10),

                        // Panel derecho: Formulario de línea con scroll fluido
                        Expanded(
                          flex: 54,
                          child: Container(
                            decoration: BoxDecoration(
                              color: StudioColors.bgCardElevated,
                              borderRadius: BorderRadius.circular(10),
                              border:
                                  Border.all(color: StudioColors.borderSubtle),
                            ),
                            child: SingleChildScrollView(
                              padding: const EdgeInsets.all(10),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  Row(
                                    mainAxisAlignment:
                                        MainAxisAlignment.spaceBetween,
                                    children: [
                                      Text(
                                        _editingIndex >= 0
                                            ? 'Editando línea #${_editingIndex + 1}'
                                            : 'Añadir nueva línea',
                                        style: const TextStyle(
                                          color: StudioColors.orange,
                                          fontWeight: FontWeight.w800,
                                          fontSize: 13,
                                        ),
                                      ),
                                      if (_editingIndex >= 0)
                                        SizedBox(
                                          height: 26,
                                          child: OutlinedButton(
                                            onPressed: () =>
                                                _resetFormForNewLine(dialogue),
                                            style: OutlinedButton.styleFrom(
                                              padding:
                                                  const EdgeInsets.symmetric(
                                                horizontal: 8,
                                              ),
                                            ),
                                            child: const Text(
                                              'Cancelar',
                                              style: TextStyle(fontSize: 10),
                                            ),
                                          ),
                                        ),
                                    ],
                                  ),
                                  const SizedBox(height: 8),
                                  Row(
                                    children: [
                                      Expanded(
                                        child: TextField(
                                          controller: _displayNameController,
                                          style: const TextStyle(
                                            color: StudioColors.textPrimary,
                                            fontSize: 12.5,
                                          ),
                                          decoration: const InputDecoration(
                                            labelText: 'Nombre visible',
                                            labelStyle: TextStyle(fontSize: 11),
                                            isDense: true,
                                            border: OutlineInputBorder(),
                                            contentPadding: EdgeInsets.symmetric(
                                              horizontal: 10,
                                              vertical: 9,
                                            ),
                                          ),
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      Expanded(
                                        child: TextField(
                                          controller: _speakerController,
                                          style: const TextStyle(
                                            color: StudioColors.textPrimary,
                                            fontSize: 12.5,
                                          ),
                                          decoration: const InputDecoration(
                                            labelText: 'ID Personaje',
                                            labelStyle: TextStyle(fontSize: 11),
                                            isDense: true,
                                            border: OutlineInputBorder(),
                                            contentPadding: EdgeInsets.symmetric(
                                              horizontal: 10,
                                              vertical: 9,
                                            ),
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: 8),
                                  const Text(
                                    'Lado y enfoque de cámara:',
                                    style: TextStyle(
                                      color: StudioColors.textSecondary,
                                      fontSize: 10.5,
                                    ),
                                  ),
                                  const SizedBox(height: 4),
                                  Row(
                                    children: [
                                      for (int i = 0;
                                          i < _sideOptions.length;
                                          i++) ...[
                                        if (i > 0) const SizedBox(width: 5),
                                        Expanded(
                                          child: _SelectableOptionChip(
                                            label: _sideOptions[i].label,
                                            accent: _sideOptions[i].accent,
                                            selected:
                                                _side == _sideOptions[i].key,
                                            onTap: () => setState(
                                              () => _side = _sideOptions[i].key,
                                            ),
                                          ),
                                        ),
                                      ],
                                    ],
                                  ),
                                  const SizedBox(height: 8),
                                  const Text(
                                    'Estilo de caja (boxState):',
                                    style: TextStyle(
                                      color: StudioColors.textSecondary,
                                      fontSize: 10.5,
                                    ),
                                  ),
                                  const SizedBox(height: 4),
                                  Row(
                                    children: [
                                      for (int i = 0;
                                          i < _boxStateOptions.length;
                                          i++) ...[
                                        if (i > 0) const SizedBox(width: 5),
                                        Expanded(
                                          child: _SelectableOptionChip(
                                            label: _boxStateOptions[i].label,
                                            accent: _boxStateOptions[i].accent,
                                            selected: _boxState ==
                                                _boxStateOptions[i].key,
                                            onTap: () => setState(
                                              () => _boxState =
                                                  _boxStateOptions[i].key,
                                            ),
                                          ),
                                        ),
                                      ],
                                    ],
                                  ),
                                  if (dialogue.portraits.isNotEmpty) ...[
                                    const SizedBox(height: 8),
                                    const Text(
                                      'Retrato de diálogo (Psych / V-Slice / Codename):',
                                      style: TextStyle(
                                        color: StudioColors.textSecondary,
                                        fontSize: 10.5,
                                      ),
                                    ),
                                    const SizedBox(height: 4),
                                    SingleChildScrollView(
                                      scrollDirection: Axis.horizontal,
                                      child: Row(
                                        children: [
                                          for (int i = 0;
                                              i < dialogue.portraits.length;
                                              i++) ...[
                                            if (i > 0) const SizedBox(width: 5),
                                            _TagBadgeChip(
                                              label: dialogue.portraits[i]
                                                      .displayName
                                                      .trim()
                                                      .isNotEmpty
                                                  ? dialogue
                                                      .portraits[i].displayName
                                                  : dialogue.portraits[i].id,
                                              accent: StudioColors.orange,
                                              selected: _portraitEntityId
                                                          .toLowerCase() ==
                                                      dialogue.portraits[i].id
                                                          .toLowerCase() ||
                                                  (_portraitEntityId
                                                          .trim()
                                                          .isEmpty &&
                                                      _speakerController.text
                                                              .trim()
                                                              .toLowerCase() ==
                                                          dialogue
                                                              .portraits[i].id
                                                              .toLowerCase()),
                                              onTap: () => setState(() {
                                                final prt =
                                                    dialogue.portraits[i];
                                                _portraitEntityId = prt.id;
                                                _speakerController.text = prt.id;
                                                if (_displayNameController.text
                                                    .trim()
                                                    .isEmpty) {
                                                  _displayNameController.text =
                                                      prt.displayName
                                                              .trim()
                                                              .isNotEmpty
                                                          ? prt.displayName
                                                          : prt.id;
                                                }
                                                if (prt.side.trim().isNotEmpty) {
                                                  _side = prt.side;
                                                }
                                              }),
                                            ),
                                          ],
                                        ],
                                      ),
                                    ),
                                  ],
                                  if (entities.isNotEmpty) ...[
                                    const SizedBox(height: 8),
                                    const Text(
                                      'Ícono / entidad del escenario:',
                                      style: TextStyle(
                                        color: StudioColors.textSecondary,
                                        fontSize: 10.5,
                                      ),
                                    ),
                                    const SizedBox(height: 4),
                                    SingleChildScrollView(
                                      scrollDirection: Axis.horizontal,
                                      child: Row(
                                        children: [
                                          _TagBadgeChip(
                                            label: 'Auto (por lado)',
                                            accent: StudioColors.orange,
                                            selected:
                                                _portraitEntityId.trim().isEmpty,
                                            onTap: () => setState(
                                              () => _portraitEntityId = '',
                                            ),
                                          ),
                                          for (final ent in entities.where(
                                              (e) => e.role != 'background')) ...[
                                            const SizedBox(width: 5),
                                            _TagBadgeChip(
                                              label: ent.displayName
                                                      .trim()
                                                      .isNotEmpty
                                                  ? ent.displayName
                                                  : ent.id,
                                              accent: StudioColors.emerald,
                                              selected:
                                                  _portraitEntityId == ent.id,
                                              onTap: () => setState(
                                                () => _portraitEntityId = ent.id,
                                              ),
                                            ),
                                          ],
                                        ],
                                      ),
                                    ),
                                  ],
                                  const SizedBox(height: 8),
                                  Row(
                                    children: [
                                      Expanded(
                                        flex: 42,
                                        child: TextField(
                                          controller: _expressionController,
                                          style: const TextStyle(
                                            color: StudioColors.textPrimary,
                                            fontSize: 12.5,
                                          ),
                                          decoration: const InputDecoration(
                                            labelText: 'Expresión',
                                            labelStyle: TextStyle(fontSize: 11),
                                            isDense: true,
                                            border: OutlineInputBorder(),
                                            contentPadding: EdgeInsets.symmetric(
                                              horizontal: 10,
                                              vertical: 9,
                                            ),
                                          ),
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      Expanded(
                                        flex: 58,
                                        child: Column(
                                          crossAxisAlignment:
                                              CrossAxisAlignment.start,
                                          children: [
                                            Text(
                                              'Velocidad texto: ${(_speed * 1000).round()} ms/letra',
                                              style: const TextStyle(
                                                color:
                                                    StudioColors.textSecondary,
                                                fontSize: 10,
                                              ),
                                            ),
                                            SizedBox(
                                              height: 28,
                                              child: Slider(
                                                value: _speed.clamp(0.015, 0.12),
                                                min: 0.015,
                                                max: 0.12,
                                                activeColor:
                                                    StudioColors.orange,
                                                inactiveColor:
                                                    StudioColors.borderStrong,
                                                onChanged: (v) =>
                                                    setState(() => _speed = v),
                                              ),
                                            ),
                                          ],
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: 8),
                                  TextField(
                                    controller: _lineTextController,
                                    minLines: 2,
                                    maxLines: 4,
                                    onChanged: (_) => setState(() {}),
                                    style: const TextStyle(
                                      color: StudioColors.textPrimary,
                                      fontSize: 12.5,
                                    ),
                                    decoration: const InputDecoration(
                                      labelText: 'Texto del diálogo',
                                      labelStyle: TextStyle(fontSize: 11),
                                      isDense: true,
                                      border: OutlineInputBorder(),
                                    ),
                                  ),
                                  const SizedBox(height: 8),
                                  const Divider(
                                    height: 1,
                                    color: StudioColors.borderSubtle,
                                  ),
                                  const SizedBox(height: 8),
                                  FilledButton(
                                    onPressed: _lineTextController.text
                                            .trim()
                                            .isNotEmpty
                                        ? () {
                                            final cleanText =
                                                _lineTextController.text.trim();
                                            final cleanExpr =
                                                _expressionController.text
                                                        .trim()
                                                        .isEmpty
                                                    ? 'normal'
                                                    : _expressionController.text
                                                        .trim();
                                            widget.bridge.upsertDialogueLine(
                                              index: _editingIndex,
                                              speaker:
                                                  _speakerController.text.trim(),
                                              displayName: _displayNameController
                                                  .text
                                                  .trim(),
                                              side: _side,
                                              text: cleanText,
                                              expression: cleanExpr,
                                              boxState: _boxState,
                                              speed: _speed,
                                              sound: _sound,
                                              portraitEntityId:
                                                  _portraitEntityId.trim(),
                                            );
                                            if (_editingIndex < 0) {
                                              _resetFormForNewLine(dialogue);
                                            } else {
                                              setState(() {
                                                _editingIndex = -1;
                                                _lineTextController.clear();
                                              });
                                            }
                                          }
                                        : null,
                                    style: FilledButton.styleFrom(
                                      backgroundColor: StudioColors.emerald,
                                      foregroundColor: const Color(0xFF042014),
                                      padding: const EdgeInsets.symmetric(
                                        vertical: 11,
                                      ),
                                    ),
                                    child: Text(
                                      _editingIndex >= 0
                                          ? 'Guardar cambios en línea'
                                          : 'Añadir línea al diálogo',
                                      style: const TextStyle(
                                        fontWeight: FontWeight.w800,
                                        fontSize: 12,
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

class _SelectableOptionChip extends StatelessWidget {
  const _SelectableOptionChip({
    required this.label,
    required this.accent,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final Color accent;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(7),
      onTap: onTap,
      child: Container(
        height: 29,
        padding: const EdgeInsets.symmetric(horizontal: 4),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: selected
              ? accent.withValues(alpha: 0.22)
              : StudioColors.bgCard,
          borderRadius: BorderRadius.circular(7),
          border: Border.all(
            color: selected ? accent : StudioColors.borderSubtle,
          ),
        ),
        child: Text(
          label,
          maxLines: 1,
          softWrap: false,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            color: selected ? accent : StudioColors.textSecondary,
            fontSize: 9.5,
            fontWeight: selected ? FontWeight.w800 : FontWeight.w500,
          ),
        ),
      ),
    );
  }
}

class _TagBadgeChip extends StatelessWidget {
  const _TagBadgeChip({
    required this.label,
    required this.accent,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final Color accent;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(7),
      onTap: onTap,
      child: Container(
        height: 26,
        padding: const EdgeInsets.symmetric(horizontal: 8),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: selected
              ? accent.withValues(alpha: 0.22)
              : StudioColors.bgCard,
          borderRadius: BorderRadius.circular(7),
          border: Border.all(
            color: selected ? accent : StudioColors.borderSubtle,
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            color: selected ? accent : StudioColors.textSecondary,
            fontSize: 10,
            fontWeight: FontWeight.w700,
          ),
        ),
      ),
    );
  }
}
