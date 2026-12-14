// Archivo: flutter_ui/lib/screens/projects_screen.dart
// Propósito: Menú principal (Lobby) y Gestor de Proyectos guardados migrado a Flutter 3.50 /
// Dart 3.14, con insignia de capacidades GPU (Vulkan 1.1+ / GLES), acceso al Changelog,
// importación/exportación de paquetes `.mod` (Zstd) y cuadrícula de proyectos recientes.

import 'package:material_ui/material_ui.dart';
import '../bridge/studio_bridge.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';

class ProjectsScreen extends StatefulWidget {
  const ProjectsScreen({
    super.key,
    required this.bridge,
  });

  final StudioBridge bridge;

  @override
  State<ProjectsScreen> createState() => _ProjectsScreenState();
}

class _ProjectsScreenState extends State<ProjectsScreen> {
  String _formatDate(int updatedAtMs) {
    if (updatedAtMs <= 0) return 'Reciente';
    final DateTime dt = DateTime.fromMillisecondsSinceEpoch(updatedAtMs).toLocal();
    final String dd = dt.day.toString().padLeft(2, '0');
    final String mm = dt.month.toString().padLeft(2, '0');
    final String hh = dt.hour.toString().padLeft(2, '0');
    final String min = dt.minute.toString().padLeft(2, '0');
    return '$dd/$mm/${dt.year} $hh:$min';
  }

  Future<void> _showCreateProjectDialog() async {
    final nameController = TextEditingController(text: 'Nuevo Mod FunkyAnvil');
    final authorController = TextEditingController(text: 'Creador');

    final bool? confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) {
        final Size size = MediaQuery.sizeOf(ctx);
        final double kb = MediaQuery.viewInsetsOf(ctx).bottom;
        final double availH = size.height - kb;
        final bool compactHeight = availH < 360 || size.height < 480;

        final Widget nameField = TextField(
          controller: nameController,
          decoration: const InputDecoration(
            labelText: 'Nombre del Mod',
            border: OutlineInputBorder(),
            isDense: true,
          ),
        );
        final Widget authorField = TextField(
          controller: authorController,
          decoration: const InputDecoration(
            labelText: 'Autor',
            border: OutlineInputBorder(),
            isDense: true,
          ),
        );

        return AlertDialog(
          scrollable: true,
          insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
          titlePadding: EdgeInsets.fromLTRB(
            20,
            compactHeight ? 12 : 18,
            20,
            compactHeight ? 6 : 10,
          ),
          contentPadding: EdgeInsets.fromLTRB(
            20,
            compactHeight ? 4 : 8,
            20,
            compactHeight ? 6 : 12,
          ),
          actionsPadding: EdgeInsets.fromLTRB(
            16,
            0,
            16,
            compactHeight ? 8 : 12,
          ),
          title: const Text(
            'Crear Nuevo Proyecto',
            style: TextStyle(fontWeight: FontWeight.w800, fontSize: 16),
          ),
          content: SizedBox(
            width: compactHeight ? 480 : 360,
            child: compactHeight
                ? Row(
                    children: [
                      Expanded(flex: 3, child: nameField),
                      const SizedBox(width: 10),
                      Expanded(flex: 2, child: authorField),
                    ],
                  )
                : Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      nameField,
                      const SizedBox(height: 10),
                      authorField,
                    ],
                  ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(ctx).pop(false),
              child: const Text('Cancelar'),
            ),
            FilledButton(
              onPressed: () => Navigator.of(ctx).pop(true),
              style: FilledButton.styleFrom(
                backgroundColor: StudioColors.cyan,
                foregroundColor: const Color(0xFF041A1E),
              ),
              child: const Text('Crear', style: TextStyle(fontWeight: FontWeight.w800)),
            ),
          ],
        );
      },
    );

    if (confirmed == true) {
      final String cleanName = nameController.text.trim().isEmpty
          ? 'Nuevo Mod FunkyAnvil'
          : nameController.text.trim();
      final String cleanAuthor = authorController.text.trim().isEmpty
          ? 'Creador'
          : authorController.text.trim();
      await widget.bridge.createProject(name: cleanName, author: cleanAuthor);
    }

    nameController.dispose();
    authorController.dispose();
  }

  Future<void> _confirmDeleteProject(StudioProjectSummary project) async {
    final bool? confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text(
          'Eliminar proyecto',
          style: TextStyle(fontWeight: FontWeight.w800, fontSize: 16),
        ),
        content: Text(
          '¿Seguro que quieres eliminar "${project.name}"? Se borrarán su chart, capas y texturas guardadas de forma permanente.',
          style: const TextStyle(color: StudioColors.textSecondary, fontSize: 13),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(false),
            child: const Text('Cancelar'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(true),
            style: FilledButton.styleFrom(
              backgroundColor: StudioColors.rose,
              foregroundColor: Colors.white,
            ),
            child: const Text('Eliminar', style: TextStyle(fontWeight: FontWeight.w800)),
          ),
        ],
      ),
    );

    if (confirmed == true) {
      await widget.bridge.deleteProject(project.id);
    }
  }

  @override
  Widget build(BuildContext context) {
    final StudioProjectPayload payload = widget.bridge.payload;
    final List<StudioProjectSummary> projects = payload.projects;
    final bool isLobby = payload.isLobbyMode;
    final GfxCapabilitiesDto gfx = payload.gfxCapabilities;

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        left: false,
        right: false,
        child: Padding(
          padding: const EdgeInsets.all(12),
          child: Column(
            children: [
              _buildHeaderCard(payload, projects.length, isLobby, gfx),
              const SizedBox(height: 10),
              Expanded(
                child: projects.isEmpty
                    ? const Center(
                        child: Text(
                          'No hay proyectos guardados todavía.',
                          style: TextStyle(
                            color: StudioColors.textSecondary,
                            fontSize: 13.5,
                          ),
                        ),
                      )
                    : _buildProjectsGrid(projects, isLobby),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildHeaderCard(
    StudioProjectPayload payload,
    int count,
    bool isLobby,
    GfxCapabilitiesDto gfx,
  ) {
    final Widget titleBlock = Row(
      children: [
        const Icon(Icons.folder_open_rounded, color: StudioColors.cyan, size: 22),
        const SizedBox(width: 10),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                isLobby
                    ? 'FunkyAnvil Mobile · Menú Principal ($count)'
                    : 'Proyectos Guardados ($count)',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  color: StudioColors.textPrimary,
                  fontWeight: FontWeight.w800,
                  fontSize: 15,
                ),
              ),
              Text(
                isLobby
                    ? 'Elige un proyecto para cargarlo y empezar a editar tu mod'
                    : 'Activo: ${payload.name} · Guardado instantáneo en memoria interna',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  color: StudioColors.textSecondary,
                  fontSize: 11.5,
                ),
              ),
            ],
          ),
        ),
      ],
    );

    final Widget gfxBadge = Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
      decoration: BoxDecoration(
        color: StudioColors.bgCardElevated,
        borderRadius: BorderRadius.circular(8),
        border: Border.all(
          color: gfx.vulkanSupported
              ? StudioColors.emerald.withValues(alpha: 0.5)
              : StudioColors.borderSubtle,
        ),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(
            Icons.memory_rounded,
            size: 14,
            color: gfx.vulkanSupported
                ? StudioColors.emeraldBright
                : StudioColors.amber,
          ),
          const SizedBox(width: 5),
          Text(
            gfx.shortSummary,
            style: const TextStyle(
              color: StudioColors.textSecondary,
              fontSize: 10.5,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );

    final Widget versionButton = OutlinedButton.icon(
      onPressed: widget.bridge.openChangelog,
      style: OutlinedButton.styleFrom(
        foregroundColor: StudioColors.textPrimary,
        side: BorderSide(color: StudioColors.amber.withValues(alpha: 0.65)),
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
      ),
      icon: const Icon(Icons.new_releases_rounded,
          color: StudioColors.amber, size: 16),
      label: Text(
        'v${payload.appVersion}',
        style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
      ),
    );

    final Widget? lobbyButton = !isLobby
        ? OutlinedButton(
            onPressed: widget.bridge.returnToLobby,
            style: OutlinedButton.styleFrom(
              foregroundColor: StudioColors.textPrimary,
              side: const BorderSide(color: StudioColors.borderSubtle),
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
              shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(10)),
            ),
            child: const Text(
              'Menú Principal',
              style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
            ),
          )
        : null;

    final Widget importButton = OutlinedButton.icon(
      onPressed: widget.bridge.importModPackage,
      style: OutlinedButton.styleFrom(
        foregroundColor: StudioColors.textPrimary,
        side: BorderSide(color: StudioColors.emerald.withValues(alpha: 0.7)),
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 8),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
      ),
      icon: const Icon(Icons.upload_file_rounded,
          color: StudioColors.emerald, size: 17),
      label: const Text(
        'Importar .mod',
        style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
      ),
    );

    final Widget newProjectButton = FilledButton.icon(
      onPressed: _showCreateProjectDialog,
      style: FilledButton.styleFrom(
        backgroundColor: StudioColors.cyan,
        foregroundColor: const Color(0xFF041A1E),
        padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 9),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
      ),
      icon: const Icon(Icons.add_rounded, size: 18),
      label: const Text(
        'Nuevo Proyecto',
        style: TextStyle(fontSize: 12, fontWeight: FontWeight.w800),
      ),
    );

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: isLobby
              ? StudioColors.cyan.withValues(alpha: 0.45)
              : StudioColors.borderSubtle,
        ),
      ),
      child: LayoutBuilder(
        builder: (context, constraints) {
          if (constraints.maxWidth >= 1060) {
            return Row(
              children: [
                Expanded(child: titleBlock),
                const SizedBox(width: 8),
                gfxBadge,
                const SizedBox(width: 8),
                versionButton,
                if (lobbyButton != null) ...[
                  const SizedBox(width: 8),
                  lobbyButton,
                ],
                const SizedBox(width: 8),
                importButton,
                const SizedBox(width: 8),
                newProjectButton,
              ],
            );
          }

          return Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              titleBlock,
              const SizedBox(height: 8),
              Wrap(
                alignment: WrapAlignment.end,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 6,
                children: [
                  gfxBadge,
                  versionButton,
                  if (lobbyButton != null) lobbyButton,
                  importButton,
                  newProjectButton,
                ],
              ),
            ],
          );
        },
      ),
    );
  }

  Widget _buildProjectsGrid(List<StudioProjectSummary> projects, bool isLobby) {
    final bool canDelete = projects.length > 1;
    final List<Widget> rows = [];
    for (int i = 0; i < projects.length; i += 2) {
      final StudioProjectSummary left = projects[i];
      final StudioProjectSummary? right =
          (i + 1 < projects.length) ? projects[i + 1] : null;
      rows.add(
        Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: _ProjectCard(
                  project: left,
                  isLobby: isLobby,
                  formattedDate: _formatDate(left.updatedAtMs),
                  canDelete: canDelete,
                  onOpen: () => widget.bridge.openProject(left.id),
                  onExportMod: () =>
                      widget.bridge.exportProjectMod(left.id, left.name),
                  onDuplicate: () => widget.bridge.duplicateProject(left.id),
                  onRequestDelete: () => _confirmDeleteProject(left),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: right != null
                    ? _ProjectCard(
                        project: right,
                        isLobby: isLobby,
                        formattedDate: _formatDate(right.updatedAtMs),
                        canDelete: canDelete,
                        onOpen: () => widget.bridge.openProject(right.id),
                        onExportMod: () => widget.bridge
                            .exportProjectMod(right.id, right.name),
                        onDuplicate: () =>
                            widget.bridge.duplicateProject(right.id),
                        onRequestDelete: () => _confirmDeleteProject(right),
                      )
                    : const SizedBox.shrink(),
              ),
            ],
          ),
        ),
      );
    }
    return ListView(children: rows);
  }
}

class _ProjectCard extends StatelessWidget {
  const _ProjectCard({
    required this.project,
    required this.isLobby,
    required this.formattedDate,
    required this.canDelete,
    required this.onOpen,
    required this.onExportMod,
    required this.onDuplicate,
    required this.onRequestDelete,
  });

  final StudioProjectSummary project;
  final bool isLobby;
  final String formattedDate;
  final bool canDelete;
  final VoidCallback onOpen;
  final VoidCallback onExportMod;
  final VoidCallback onDuplicate;
  final VoidCallback onRequestDelete;

  @override
  Widget build(BuildContext context) {
    final bool highlight = project.isActive;
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: StudioColors.bgCardElevated,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: highlight ? StudioColors.emerald : StudioColors.borderSubtle,
          width: highlight ? 1.5 : 1.0,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      project.name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: StudioColors.textPrimary,
                        fontWeight: FontWeight.w800,
                        fontSize: 14,
                      ),
                    ),
                    Text(
                      'Por ${project.author} · ${project.chartTitle} (${project.bpm.round()} BPM)',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: StudioColors.textSecondary,
                        fontSize: 11,
                      ),
                    ),
                  ],
                ),
              ),
              if (highlight) ...[
                const SizedBox(width: 8),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
                  decoration: BoxDecoration(
                    color: StudioColors.emerald.withValues(alpha: 0.18),
                    borderRadius: BorderRadius.circular(6),
                    border: Border.all(color: StudioColors.emerald),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const Icon(
                        Icons.check_circle_rounded,
                        color: StudioColors.emerald,
                        size: 12,
                      ),
                      const SizedBox(width: 4),
                      Text(
                        isLobby ? 'RECIENTE' : 'ACTIVO',
                        style: const TextStyle(
                          color: StudioColors.emerald,
                          fontSize: 10,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 6,
            runSpacing: 6,
            children: [
              _MiniStatBadge(
                  label: 'Notas',
                  value: '${project.noteCount}',
                  color: StudioColors.cyan),
              _MiniStatBadge(
                  label: 'Pistas',
                  value: '${project.trackCount}/3',
                  color: StudioColors.emerald),
              _MiniStatBadge(
                  label: 'Capas',
                  value: '${project.entityCount}',
                  color: StudioColors.orangeSoft),
              _MiniStatBadge(
                  label: 'Scripts',
                  value: '${project.scriptCount}',
                  color: StudioColors.amber),
              _MiniStatBadge(
                label: 'API',
                value: 'v${project.devApiVersion}',
                color: project.devApiVersion >= project.currentDevApiVersion
                    ? StudioColors.emerald
                    : StudioColors.amber,
              ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Icon(
                    Icons.schedule_rounded,
                    color: StudioColors.textSecondary,
                    size: 13,
                  ),
                  const SizedBox(width: 4),
                  Text(
                    formattedDate,
                    style: const TextStyle(
                      color: StudioColors.textSecondary,
                      fontSize: 11,
                    ),
                  ),
                ],
              ),
              const Text(
                'Contenedor Vanilla (.mod)',
                style: TextStyle(
                  color: StudioColors.textMuted,
                  fontSize: 10,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Expanded(
                child: Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    if (isLobby || !project.isActive)
                      FilledButton(
                        onPressed: onOpen,
                        style: FilledButton.styleFrom(
                          backgroundColor: StudioColors.emerald,
                          foregroundColor: const Color(0xFF042117),
                          minimumSize: const Size(0, 30),
                          padding: const EdgeInsets.symmetric(
                              horizontal: 10, vertical: 4),
                          shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(8)),
                        ),
                        child: Text(
                          isLobby ? 'Editar Mod' : 'Abrir',
                          style: const TextStyle(
                              fontSize: 11, fontWeight: FontWeight.w800),
                        ),
                      ),
                    OutlinedButton.icon(
                      onPressed: onExportMod,
                      style: OutlinedButton.styleFrom(
                        foregroundColor: StudioColors.textPrimary,
                        side: BorderSide(
                            color: StudioColors.cyan.withValues(alpha: 0.65)),
                        minimumSize: const Size(0, 30),
                        padding: const EdgeInsets.symmetric(
                            horizontal: 8, vertical: 4),
                        shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(8)),
                      ),
                      icon: const Icon(Icons.download_rounded,
                          color: StudioColors.cyan, size: 13),
                      label: const Text(
                        'Exportar .mod',
                        style: TextStyle(fontSize: 11),
                      ),
                    ),
                    OutlinedButton.icon(
                      onPressed: onDuplicate,
                      style: OutlinedButton.styleFrom(
                        foregroundColor: StudioColors.textPrimary,
                        side: const BorderSide(color: StudioColors.borderSubtle),
                        minimumSize: const Size(0, 30),
                        padding: const EdgeInsets.symmetric(
                            horizontal: 8, vertical: 4),
                        shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(8)),
                      ),
                      icon: const Icon(Icons.content_copy_rounded,
                          color: StudioColors.textPrimary, size: 13),
                      label: const Text(
                        'Duplicar',
                        style: TextStyle(fontSize: 11),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 4),
              IconButton(
                onPressed: canDelete ? onRequestDelete : null,
                tooltip: 'Eliminar',
                padding: EdgeInsets.zero,
                constraints:
                    const BoxConstraints.tightFor(width: 30, height: 30),
                icon: Icon(
                  Icons.delete_outline_rounded,
                  size: 18,
                  color: canDelete
                      ? StudioColors.rose
                      : StudioColors.borderSubtle,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _MiniStatBadge extends StatelessWidget {
  const _MiniStatBadge({
    required this.label,
    required this.value,
    required this.color,
  });

  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(6),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            label,
            style: const TextStyle(
              color: StudioColors.textSecondary,
              fontSize: 10,
            ),
          ),
          const SizedBox(width: 4),
          Text(
            value,
            style: TextStyle(
              color: color,
              fontSize: 10,
              fontWeight: FontWeight.w800,
            ),
          ),
        ],
      ),
    );
  }
}
