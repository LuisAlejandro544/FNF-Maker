// Archivo: flutter_ui/lib/widgets/week_songs_panel.dart
// Propósito: Panel dedicado en Flutter para administrar la lista de canciones de la Semana
// (`WeekSong`): renombrar Semana, crear canciones (con su propio Chart, Audio y Escena 1),
// abrir directamente su Música/Chart/Escenario en 1 toque, reordenar y lanzar la Semana.

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';

class WeekSongsPanel extends StatelessWidget {
  const WeekSongsPanel({
    super.key,
    required this.payload,
    required this.onRenameWeek,
    required this.onAddSong,
    required this.onSelectSong,
    required this.onRenameSong,
    required this.onMoveSong,
    required this.onDeleteSong,
    required this.onOpenChartForSong,
    required this.onOpenAudioForSong,
    required this.onOpenStageForSong,
    required this.onPlaySong,
    required this.onPlayWeek,
  });

  final StudioProjectPayload payload;
  final ValueChanged<String> onRenameWeek;
  final void Function(String title, bool copyStageFromActive, String? targetScreen) onAddSong;
  final ValueChanged<int> onSelectSong;
  final void Function(int index, String newTitle) onRenameSong;
  final void Function(int fromIndex, int toIndex) onMoveSong;
  final ValueChanged<int> onDeleteSong;
  final ValueChanged<int> onOpenChartForSong;
  final ValueChanged<int> onOpenAudioForSong;
  final ValueChanged<int> onOpenStageForSong;
  final ValueChanged<int> onPlaySong;
  final VoidCallback onPlayWeek;

  @override
  Widget build(BuildContext context) {
    final songs = payload.songs;
    return ListView(
      padding: const EdgeInsets.fromLTRB(14, 10, 14, 24),
      children: [
        _buildWeekHeaderCard(context, songs.length),
        const SizedBox(height: 12),
        if (songs.isEmpty)
          const _EmptyCard(text: 'Sin canciones registradas en esta Semana todavía.')
        else
          for (int i = 0; i < songs.length; i++) ...[
            _buildSongCard(context, songs[i], songs.length),
            const SizedBox(height: 10),
          ],
      ],
    );
  }

  Widget _buildWeekHeaderCard(BuildContext context, int count) {
    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: StudioColors.emerald.withValues(alpha: 0.45)),
      ),
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(9),
                decoration: BoxDecoration(
                  color: StudioColors.emeraldDeep.withValues(alpha: 0.55),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: const Icon(
                  Icons.queue_music_rounded,
                  color: StudioColors.emeraldBright,
                  size: 20,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      payload.weekName,
                      style: const TextStyle(
                        color: StudioColors.textPrimary,
                        fontSize: 16,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '$count ${count == 1 ? "canción" : "canciones"} en la Semana · Cada canción tiene su propio Chart, pistas de Audio y múltiples Escenas',
                      style: const TextStyle(
                        color: StudioColors.textSecondary,
                        fontSize: 12,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: 'Renombrar Semana',
                onPressed: () => _showTextDialog(
                  context: context,
                  title: 'Renombrar Semana',
                  initialValue: payload.weekName,
                  hint: 'Ej: Semana 1 - Neón',
                  confirmLabel: 'Guardar',
                  onConfirm: onRenameWeek,
                ),
                icon: const Icon(Icons.edit_outlined, color: StudioColors.textSecondary, size: 20),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 10,
            runSpacing: 8,
            children: [
              FilledButton.icon(
                onPressed: () => _showAddSongDialog(context),
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.orange,
                  foregroundColor: Colors.black,
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.add_rounded, size: 18),
                label: const Text(
                  'Agregar Canción / Escena Completa',
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13),
                ),
              ),
              FilledButton.icon(
                onPressed: onPlayWeek,
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.emerald,
                  foregroundColor: const Color(0xFF041A11),
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.playlist_play_rounded, size: 20),
                label: const Text(
                  'Jugar Semana Completa',
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildSongCard(BuildContext context, WeekSongSummary song, int totalSongs) {
    final bool active = song.isActive;
    final int secs = (song.durationMs / 1000.0).round();
    final String durLabel = '${secs ~/ 60}:${(secs % 60).toString().padLeft(2, '0')}';

    return Container(
      decoration: BoxDecoration(
        color: active ? StudioColors.bgCardElevated : StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: active ? StudioColors.emerald : StudioColors.borderSubtle,
          width: active ? 1.4 : 1.0,
        ),
      ),
      padding: const EdgeInsets.all(12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 30,
                height: 30,
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  color: active ? StudioColors.emerald : StudioColors.bgWell,
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(color: StudioColors.borderStrong),
                ),
                child: Text(
                  '${song.index + 1}',
                  style: TextStyle(
                    color: active ? const Color(0xFF03170F) : StudioColors.textPrimary,
                    fontWeight: FontWeight.w800,
                    fontSize: 13,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Flexible(
                          child: Text(
                            song.title,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: StudioColors.textPrimary,
                              fontWeight: FontWeight.w700,
                              fontSize: 15,
                            ),
                          ),
                        ),
                        if (active) ...[
                          const SizedBox(width: 8),
                          Container(
                            padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                            decoration: BoxDecoration(
                              color: StudioColors.emeraldDeep,
                              borderRadius: BorderRadius.circular(6),
                            ),
                            child: const Text(
                              'ACTIVA',
                              style: TextStyle(
                                color: StudioColors.emeraldBright,
                                fontSize: 10,
                                fontWeight: FontWeight.w800,
                              ),
                            ),
                          ),
                        ],
                      ],
                    ),
                    const SizedBox(height: 3),
                    Text(
                      '${song.bpm.toStringAsFixed(0)} BPM · ${song.trackCount}/3 pistas · ${song.sceneCount} ${song.sceneCount == 1 ? "escena" : "escenas"} · ${song.noteCount} notas · $durLabel',
                      style: const TextStyle(color: StudioColors.textSecondary, fontSize: 12),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: 'Subir posición',
                onPressed: song.index > 0 ? () => onMoveSong(song.index, song.index - 1) : null,
                icon: const Icon(Icons.keyboard_arrow_up_rounded, size: 20),
              ),
              IconButton(
                tooltip: 'Bajar posición',
                onPressed:
                    song.index + 1 < totalSongs ? () => onMoveSong(song.index, song.index + 1) : null,
                icon: const Icon(Icons.keyboard_arrow_down_rounded, size: 20),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 8,
            runSpacing: 6,
            children: [
              OutlinedButton.icon(
                onPressed: () => onOpenAudioForSong(song.index),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.emeraldBright,
                  side: BorderSide(
                    color: active ? StudioColors.emerald : StudioColors.emerald.withValues(alpha: 0.6),
                  ),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.graphic_eq_rounded, size: 16),
                label: Text('Música (${song.trackCount}/3)', style: const TextStyle(fontSize: 12)),
              ),
              OutlinedButton.icon(
                onPressed: () => onOpenChartForSong(song.index),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.cyan,
                  side: BorderSide(color: StudioColors.cyan.withValues(alpha: 0.7)),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.tune_rounded, size: 16),
                label: Text('Chart (${song.noteCount})', style: const TextStyle(fontSize: 12)),
              ),
              OutlinedButton.icon(
                onPressed: () => onOpenStageForSong(song.index),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.amber,
                  side: BorderSide(color: StudioColors.amber.withValues(alpha: 0.65)),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.layers_rounded, size: 15),
                label: Text('Escenario (${song.sceneCount})', style: const TextStyle(fontSize: 12)),
              ),
              OutlinedButton.icon(
                onPressed: () => onPlaySong(song.index),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.emeraldBright,
                  side: BorderSide(color: StudioColors.emerald.withValues(alpha: 0.65)),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.play_arrow_rounded, size: 16),
                label: const Text('Jugar', style: TextStyle(fontSize: 12)),
              ),
              OutlinedButton.icon(
                onPressed: () => _showTextDialog(
                  context: context,
                  title: 'Renombrar Canción',
                  initialValue: song.title,
                  hint: 'Título de la canción',
                  confirmLabel: 'Renombrar',
                  onConfirm: (val) => onRenameSong(song.index, val),
                ),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.textPrimary,
                  side: const BorderSide(color: StudioColors.borderStrong),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.edit_rounded, size: 15),
                label: const Text('Renombrar', style: TextStyle(fontSize: 12)),
              ),
              if (totalSongs > 1)
                OutlinedButton.icon(
                  onPressed: () => _confirmDeleteSong(context, song),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: StudioColors.rose,
                    side: BorderSide(color: StudioColors.rose.withValues(alpha: 0.55)),
                    padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                  ),
                  icon: const Icon(Icons.delete_outline_rounded, size: 15),
                  label: const Text('Eliminar', style: TextStyle(fontSize: 12)),
                ),
            ],
          ),
        ],
      ),
    );
  }

  Future<void> _showAddSongDialog(BuildContext context) async {
    final controller = TextEditingController(text: 'Canción ${payload.songs.length + 1}');
    bool copyStage = true;
    await showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setModalState) => AlertDialog(
          scrollable: true,
          insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
          title: const Text(
            'Nueva Canción (Chart + Audio + Escena)',
            style: TextStyle(fontWeight: FontWeight.w800, fontSize: 15.5),
          ),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              TextField(
                controller: controller,
                decoration: const InputDecoration(
                  labelText: 'Título de la canción',
                  border: OutlineInputBorder(),
                  isDense: true,
                ),
              ),
              const SizedBox(height: 10),
              SwitchListTile.adaptive(
                contentPadding: EdgeInsets.zero,
                value: copyStage,
                activeTrackColor: StudioColors.emerald,
                onChanged: (v) => setModalState(() => copyStage = v),
                title: const Text('Heredar escenario actual', style: TextStyle(fontSize: 13)),
                subtitle: Text(
                  copyStage
                      ? 'Copia personajes y fondo actuales como Escena 1 con Chart y Audio nuevos.'
                      : 'Inicia desde cero con Chart vacío, Audio limpio y Escena 1 en blanco.',
                  style: const TextStyle(fontSize: 11, color: StudioColors.textSecondary),
                ),
              ),
            ],
          ),
          actions: [
            TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancelar')),
            OutlinedButton.icon(
              onPressed: () {
                final clean = controller.text.trim();
                Navigator.of(ctx).pop();
                onAddSong(
                  clean.isEmpty ? 'Canción ${payload.songs.length + 1}' : clean,
                  copyStage,
                  'chart',
                );
              },
              icon: const Icon(Icons.tune_rounded, size: 15),
              label: const Text('Crear y Abrir Chart'),
            ),
            FilledButton.icon(
              style: FilledButton.styleFrom(
                backgroundColor: StudioColors.emerald,
                foregroundColor: const Color(0xFF041A11),
              ),
              onPressed: () {
                final clean = controller.text.trim();
                Navigator.of(ctx).pop();
                onAddSong(
                  clean.isEmpty ? 'Canción ${payload.songs.length + 1}' : clean,
                  copyStage,
                  null,
                );
              },
              icon: const Icon(Icons.graphic_eq_rounded, size: 15),
              label: const Text('Crear y Poner Música', style: TextStyle(fontWeight: FontWeight.w800)),
            ),
          ],
        ),
      ),
    );
    controller.dispose();
  }

  Future<void> _confirmDeleteSong(BuildContext context, WeekSongSummary song) async {
    final bool? confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Eliminar canción'),
        content: Text('¿Seguro que quieres quitar "${song.title}" de la Semana?'),
        actions: [
          TextButton(onPressed: () => Navigator.of(ctx).pop(false), child: const Text('Cancelar')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: StudioColors.rose),
            onPressed: () => Navigator.of(ctx).pop(true),
            child: const Text('Eliminar'),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      onDeleteSong(song.index);
    }
  }
}

Future<void> _showTextDialog({
  required BuildContext context,
  required String title,
  required String initialValue,
  required String hint,
  required String confirmLabel,
  required ValueChanged<String> onConfirm,
}) async {
  final controller = TextEditingController(text: initialValue);
  await showDialog<void>(
    context: context,
    builder: (ctx) => AlertDialog(
      scrollable: true,
      insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
      title: Text(title),
      content: TextField(
        controller: controller,
        decoration: InputDecoration(
          hintText: hint,
          border: const OutlineInputBorder(),
          isDense: true,
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancelar')),
        FilledButton(
          style: FilledButton.styleFrom(backgroundColor: StudioColors.emerald),
          onPressed: () {
            final val = controller.text.trim();
            Navigator.of(ctx).pop();
            if (val.isNotEmpty) onConfirm(val);
          },
          child: Text(confirmLabel),
        ),
      ],
    ),
  );
  controller.dispose();
}

class _EmptyCard extends StatelessWidget {
  const _EmptyCard({required this.text});
  final String text;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      child: Text(text, style: const TextStyle(color: StudioColors.textSecondary)),
    );
  }
}
