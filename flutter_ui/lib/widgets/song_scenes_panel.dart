// Archivo: flutter_ui/lib/widgets/song_scenes_panel.dart
// Propósito: Panel dedicado en Flutter para administrar las **Múltiples Escenas** de la canción
// activa: permite crear escenas desde cero, copiar/clonar cualquier escena existente, activarlas,
// renombrarlas y abrirlas directamente en el Editor de Escenarios.

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';

class SongScenesPanel extends StatelessWidget {
  const SongScenesPanel({
    super.key,
    required this.payload,
    required this.onAddScene,
    required this.onSelectScene,
    required this.onRenameScene,
    required this.onDeleteScene,
    required this.onOpenStageForScene,
  });

  final StudioProjectPayload payload;
  final void Function(String name, int copyFromIndex) onAddScene;
  final ValueChanged<int> onSelectScene;
  final void Function(int sceneIndex, String newName) onRenameScene;
  final ValueChanged<int> onDeleteScene;
  final ValueChanged<int> onOpenStageForScene;

  @override
  Widget build(BuildContext context) {
    final activeSongTitle = payload.activeSong?.title ?? payload.name;
    final scenes = payload.scenes;

    return ListView(
      padding: const EdgeInsets.fromLTRB(14, 10, 14, 24),
      children: [
        _buildHeaderCard(context, activeSongTitle, scenes),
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
                      'Alterna escenarios en mitad de la canción con el evento "Change Scene" o script setStageScene("Nombre").',
                      style: TextStyle(color: StudioColors.textSecondary, fontSize: 12),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 10,
            runSpacing: 8,
            children: [
              FilledButton.icon(
                onPressed: () => _showCreateSceneDialog(
                  context: context,
                  scenes: scenes,
                  defaultCopyIndex: -1,
                ),
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.emerald,
                  foregroundColor: const Color(0xFF041A11),
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.add_box_outlined, size: 18),
                label: const Text(
                  'Nueva Escena Desde Cero',
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13),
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
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
                icon: const Icon(Icons.content_copy_rounded, size: 17),
                label: const Text(
                  'Copiar Escena Existente',
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13),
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
                              fontSize: 15,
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
                              'EN EDICIÓN',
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
                    const SizedBox(height: 2),
                    Text(
                      '${scene.entityCount} ${scene.entityCount == 1 ? "entidad" : "entidades"} · ID: ${scene.id}',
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
              FilledButton.icon(
                onPressed: () => onOpenStageForScene(scene.index),
                style: FilledButton.styleFrom(
                  backgroundColor: StudioColors.bgWell,
                  foregroundColor: StudioColors.emeraldBright,
                  side: const BorderSide(color: StudioColors.emerald),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.layers_outlined, size: 16),
                label: const Text('Editar en Escenario', style: TextStyle(fontSize: 12)),
              ),
              if (!active)
                OutlinedButton.icon(
                  onPressed: () => onSelectScene(scene.index),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: StudioColors.orangeSoft,
                    side: const BorderSide(color: StudioColors.orange),
                    padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                  ),
                  icon: const Icon(Icons.check_rounded, size: 16),
                  label: const Text('Activar', style: TextStyle(fontSize: 12)),
                ),
              OutlinedButton.icon(
                onPressed: () => _showCreateSceneDialog(
                  context: context,
                  scenes: payload.scenes,
                  defaultCopyIndex: scene.index,
                ),
                style: OutlinedButton.styleFrom(
                  foregroundColor: StudioColors.textPrimary,
                  side: const BorderSide(color: StudioColors.borderStrong),
                  padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
                ),
                icon: const Icon(Icons.copy_all_rounded, size: 15),
                label: const Text('Clonar', style: TextStyle(fontSize: 12)),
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
          title: Text(copySource >= 0 ? 'Copiar Escena' : 'Nueva Escena Desde Cero'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              TextField(
                controller: controller,
                decoration: const InputDecoration(
                  labelText: 'Nombre de la escena',
                  border: OutlineInputBorder(),
                ),
              ),
              const SizedBox(height: 12),
              DropdownButtonFormField<int>(
                initialValue: copySource,
                decoration: const InputDecoration(
                  labelText: 'Base de creación',
                  border: OutlineInputBorder(),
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
  }

  Future<void> _showRenameDialog(BuildContext context, SongSceneSummary scene) async {
    final controller = TextEditingController(text: scene.name);
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Renombrar Escena'),
        content: TextField(
          controller: controller,
          decoration: const InputDecoration(border: OutlineInputBorder()),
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
