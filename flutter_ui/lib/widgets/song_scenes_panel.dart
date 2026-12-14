// Archivo: flutter_ui/lib/widgets/song_scenes_panel.dart
// Propósito: Panel dedicado en Flutter para crear tanto **Escenas Completas**
// (nueva canción en la Semana con su propio Chart aparte, Audio propio y Escenario 1)
// como **Sub-escenas Visuales** dentro de la canción activa para swaps en vivo (`setStageScene`).

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';

class SongScenesPanel extends StatelessWidget {
  const SongScenesPanel({
    super.key,
    required this.payload,
    required this.onAddScene,
    required this.onAddFullSongScene,
    required this.onSelectSong,
    required this.onOpenActiveAudio,
    required this.onOpenActiveChart,
    required this.onSelectScene,
    required this.onRenameScene,
    required this.onDeleteScene,
    required this.onOpenStageForScene,
  });

  final StudioProjectPayload payload;
  final void Function(String name, int copyFromIndex) onAddScene;
  final void Function(String title, bool copyStageFromActive, String? targetScreen) onAddFullSongScene;
  final ValueChanged<int> onSelectSong;
  final VoidCallback onOpenActiveAudio;
  final VoidCallback onOpenActiveChart;
  final ValueChanged<int> onSelectScene;
  final void Function(int sceneIndex, String newName) onRenameScene;
  final ValueChanged<int> onDeleteScene;
  final ValueChanged<int> onOpenStageForScene;

  @override
  Widget build(BuildContext context) {
    final activeSong = payload.activeSong;
    final activeSongTitle = activeSong?.title ?? payload.name;
    final scenes = payload.scenes;

    return ListView(
      padding: const EdgeInsets.fromLTRB(14, 10, 14, 24),
      children: [
        _buildHeaderCard(context, activeSong, activeSongTitle, scenes),
        const SizedBox(height: 12),
        for (int i = 0; i < scenes.length; i++) ...[
          _buildSceneCard(context, scenes[i], scenes.length),
          const SizedBox(height: 10),
        ],
      ],
    );
  }

  Widget _buildHeaderCard(
    BuildContext context,
    WeekSongSummary? activeSong,
    String songTitle,
    List<SongSceneSummary> scenes,
  ) {
    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: StudioColors.orange.withValues(alpha: 0.45)),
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
                  color: StudioColors.orange.withValues(alpha: 0.16),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: const Icon(Icons.layers_rounded, color: StudioColors.orangeSoft, size: 20),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Escenas de "$songTitle"',
                      style: const TextStyle(
                        color: StudioColors.textPrimary,
                        fontSize: 15,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 2),
                    const Text(
                      'Crea una Escena Completa para generar un Chart y Canción aparte automáticamente, o añade Sub-escenas Visuales para alternar durante esta misma canción.',
                      style: TextStyle(color: StudioColors.textSecondary, fontSize: 12),
                    ),
                  ],
                ),
              ),
            ],
          ),
          if (payload.songs.length > 1) ...[
            const SizedBox(height: 10),
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: [
                  for (final s in payload.songs) ...[
                    InkWell(
                      borderRadius: BorderRadius.circular(8),
                      onTap: () => onSelectSong(s.index),
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                        decoration: BoxDecoration(
                          color: s.isActive
                              ? StudioColors.emeraldDeep.withValues(alpha: 0.7)
                              : StudioColors.bgWell,
                          borderRadius: BorderRadius.circular(8),
                          border: Border.all(
                            color: s.isActive ? StudioColors.emerald : StudioColors.borderSubtle,
                          ),
                        ),
                        child: Text(
                          '${s.index + 1}. ${s.title}',
                          style: TextStyle(
                            color: s.isActive
                                ? StudioColors.emeraldBright
                                : StudioColors.textSecondary,
                            fontSize: 11.5,
                            fontWeight: s.isActive ? FontWeight.w700 : FontWeight.w500,
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                  ],
                ],
              ),
            ),
          ],
          const SizedBox(height: 10),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
            decoration: BoxDecoration(
              color: StudioColors.bgWell,
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: StudioColors.borderSubtle),
            ),
            child: Wrap(
              spacing: 8,
              runSpacing: 6,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                Text(
                  'Activa: "$songTitle"',
                  style: const TextStyle(
                    color: StudioColors.textPrimary,
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                OutlinedButton.icon(
                  onPressed: onOpenActiveAudio,
                  style: OutlinedButton.styleFrom(
                    foregroundColor: StudioColors.emeraldBright,
                    side: BorderSide(color: StudioColors.emerald.withValues(alpha: 0.65)),
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                    visualDensity: VisualDensity.compact,
                  ),
                  icon: const Icon(Icons.graphic_eq_rounded, size: 15),
                  label: Text(
                    'Audio (${activeSong?.trackCount ?? 0}/3)',
                    style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700),
                  ),
                ),
                OutlinedButton.icon(
                  onPressed: onOpenActiveChart,
                  style: OutlinedButton.styleFrom(
                    foregroundColor: StudioColors.cyan,
                    side: BorderSide(color: StudioColors.cyan.withValues(alpha: 0.65)),
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                    visualDensity: VisualDensity.compact,
                  ),
                  icon: const Icon(Icons.tune_rounded, size: 15),
                  label: Text(
                    'Chart (${activeSong?.noteCount ?? 0} notas)',
                    style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 10,
            runSpacing: 8,
            children: [
              FilledButton.icon(
                onPressed: () => _showCreateFullSongSceneDialog(context),
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.cyan,
                  foregroundColor: const Color(0xFF041A1E),
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.library_add_rounded, size: 18),
                label: const Text(
                  'Nueva Escena (Chart + Música aparte)',
                  style: TextStyle(fontWeight: FontWeight.w800, fontSize: 13),
                ),
              ),
              FilledButton.icon(
                onPressed: () => _showCreateSceneDialog(
                  context: context,
                  scenes: scenes,
                  defaultCopyIndex: -1,
                ),
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.emerald,
                  foregroundColor: const Color(0xFF041A11),
                  padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.add_box_outlined, size: 18),
                label: const Text(
                  'Sub-escena Visual (Vacía)',
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5),
                ),
              ),
              FilledButton.icon(
                onPressed: () => _showCreateSceneDialog(
                  context: context,
                  scenes: scenes,
                  defaultCopyIndex: payload.activeSceneIndex,
                ),
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.orange,
                  foregroundColor: Colors.black,
                  padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.content_copy_rounded, size: 17),
                label: const Text(
                  'Copiar Sub-escena',
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildSceneCard(
    BuildContext context,
    SongSceneSummary scene,
    int totalScenes,
  ) {
    final bool active = scene.isActive;
    return Container(
      decoration: BoxDecoration(
        color: active ? StudioColors.bgCardElevated : StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: active ? StudioColors.orange : StudioColors.borderSubtle,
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
                padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 5),
                decoration: BoxDecoration(
                  color: active ? StudioColors.orange : StudioColors.bgWell,
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(color: StudioColors.borderStrong),
                ),
                child: Text(
                  '#${scene.index + 1}',
                  style: TextStyle(
                    color: active ? Colors.black : StudioColors.textPrimary,
                    fontWeight: FontWeight.w800,
                    fontSize: 12,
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
                            scene.name,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: StudioColors.textPrimary,
                              fontWeight: FontWeight.w700,
                              fontSize: 14.5,
                            ),
                          ),
                        ),
                        if (active) ...[
                          const SizedBox(width: 8),
                          Container(
                            padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                            decoration: BoxDecoration(
                              color: StudioColors.orange.withValues(alpha: 0.2),
                              borderRadius: BorderRadius.circular(6),
                            ),
                            child: const Text(
                              'ACTIVA',
                              style: TextStyle(
                                color: StudioColors.orangeSoft,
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
                      '${scene.entityCount} entidades · ${scene.cameraCount} cámaras · Sub-escena visual',
                      style: const TextStyle(color: StudioColors.textSecondary, fontSize: 12),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 8,
            runSpacing: 6,
            children: [
              if (!active)
                OutlinedButton.icon(
                  onPressed: () => onSelectScene(scene.index),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: StudioColors.orangeSoft,
                    side: const BorderSide(color: StudioColors.orange),
                    padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                  ),
                  icon: const Icon(Icons.check_circle_outline_rounded, size: 16),
                  label: const Text('Activar', style: TextStyle(fontSize: 12)),
                ),
              OutlinedButton.icon(
                onPressed: () => onOpenStageForScene(scene.index),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.amber,
                  side: BorderSide(color: StudioColors.amber.withValues(alpha: 0.65)),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.theater_comedy_rounded, size: 16),
                label: const Text('Editar en Escenario', style: TextStyle(fontSize: 12)),
              ),
              OutlinedButton.icon(
                onPressed: () => _showRenameDialog(context, scene),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.textPrimary,
                  side: const BorderSide(color: StudioColors.borderStrong),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.edit_rounded, size: 15),
                label: const Text('Renombrar', style: TextStyle(fontSize: 12)),
              ),
              if (totalScenes > 1)
                OutlinedButton.icon(
                  onPressed: () => _confirmDeleteScene(context, scene),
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

  Future<void> _showCreateFullSongSceneDialog(BuildContext context) async {
    final int nextNum = payload.songs.length + 1;
    final controller = TextEditingController(text: 'Escena $nextNum');
    bool copyStage = true;

    await showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setModalState) => AlertDialog(
          scrollable: true,
          insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
          title: const Text(
            'Nueva Escena Completa (Chart + Música aparte)',
            style: TextStyle(fontWeight: FontWeight.w800, fontSize: 15.5),
          ),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Se creará automáticamente una nueva canción independiente en tu Semana con su propio Chart en blanco, sus 3 ranuras de Música y su Escenario.',
                style: TextStyle(fontSize: 11.5, color: StudioColors.textSecondary),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: controller,
                decoration: const InputDecoration(
                  labelText: 'Nombre de la nueva escena / canción',
                  border: OutlineInputBorder(),
                  isDense: true,
                ),
              ),
              const SizedBox(height: 8),
              SwitchListTile.adaptive(
                contentPadding: EdgeInsets.zero,
                value: copyStage,
                activeTrackColor: StudioColors.cyan,
                onChanged: (v) => setModalState(() => copyStage = v),
                title: const Text('Heredar personajes y fondo actuales', style: TextStyle(fontSize: 13)),
                subtitle: Text(
                  copyStage
                      ? 'Mantiene los personajes/fondo visibles como base de esta nueva escena.'
                      : 'Escenario limpio desde cero junto a un Chart y Audio vacíos.',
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
                onAddFullSongScene(
                  clean.isEmpty ? 'Escena $nextNum' : clean,
                  copyStage,
                  'audio',
                );
              },
              icon: const Icon(Icons.graphic_eq_rounded, size: 15),
              label: const Text('Crear y Poner Música'),
            ),
            FilledButton.icon(
              style: FilledButton.styleFrom(
                backgroundColor: StudioColors.cyan,
                foregroundColor: const Color(0xFF041A1E),
              ),
              onPressed: () {
                final clean = controller.text.trim();
                Navigator.of(ctx).pop();
                onAddFullSongScene(
                  clean.isEmpty ? 'Escena $nextNum' : clean,
                  copyStage,
                  'chart',
                );
              },
              icon: const Icon(Icons.tune_rounded, size: 15),
              label: const Text('Crear y Abrir Chart', style: TextStyle(fontWeight: FontWeight.w800)),
            ),
          ],
        ),
      ),
    );
    controller.dispose();
  }

  Future<void> _showCreateSceneDialog({
    required BuildContext context,
    required List<SongSceneSummary> scenes,
    required int defaultCopyIndex,
  }) async {
    final controller = TextEditingController(text: 'Escena ${scenes.length + 1}');
    int copySource = defaultCopyIndex;

    await showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setModalState) => AlertDialog(
          scrollable: true,
          insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
          title: Text(copySource >= 0 ? 'Copiar Sub-escena Visual' : 'Nueva Sub-escena Visual'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              TextField(
                controller: controller,
                decoration: const InputDecoration(
                  labelText: 'Nombre de la sub-escena',
                  border: OutlineInputBorder(),
                  isDense: true,
                ),
              ),
              const SizedBox(height: 12),
              DropdownButtonFormField<int>(
                initialValue: copySource,
                decoration: const InputDecoration(
                  labelText: 'Base de creación',
                  border: OutlineInputBorder(),
                  isDense: true,
                ),
                items: [
                  const DropdownMenuItem<int>(
                    value: -1,
                    child: Text('Desde cero (escenario limpio)'),
                  ),
                  for (final sc in scenes)
                    DropdownMenuItem<int>(
                      value: sc.index,
                      child: Text('Copiar "${sc.name}" (${sc.entityCount} ent.)'),
                    ),
                ],
                onChanged: (v) {
                  if (v != null) setModalState(() => copySource = v);
                },
              ),
            ],
          ),
          actions: [
            TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancelar')),
            FilledButton(
              style: FilledButton.styleFrom(backgroundColor: StudioColors.emerald),
              onPressed: () {
                final clean = controller.text.trim();
                Navigator.of(ctx).pop();
                onAddScene(clean.isEmpty ? 'Escena ${scenes.length + 1}' : clean, copySource);
              },
              child: Text(copySource >= 0 ? 'Copiar y Activar' : 'Crear y Activar'),
            ),
          ],
        ),
      ),
    );
    controller.dispose();
  }

  Future<void> _showRenameDialog(BuildContext context, SongSceneSummary scene) async {
    final controller = TextEditingController(text: scene.name);
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        scrollable: true,
        insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
        title: const Text('Renombrar Escena'),
        content: TextField(
          controller: controller,
          decoration: const InputDecoration(border: OutlineInputBorder(), isDense: true),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(ctx).pop(), child: const Text('Cancelar')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: StudioColors.emerald),
            onPressed: () {
              final clean = controller.text.trim();
              Navigator.of(ctx).pop();
              if (clean.isNotEmpty) onRenameScene(scene.index, clean);
            },
            child: const Text('Guardar'),
          ),
        ],
      ),
    );
    controller.dispose();
  }

  Future<void> _confirmDeleteScene(BuildContext context, SongSceneSummary scene) async {
    final bool? confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Eliminar escena'),
        content: Text('¿Eliminar "${scene.name}" de la canción actual?'),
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
      onDeleteScene(scene.index);
    }
  }
}
