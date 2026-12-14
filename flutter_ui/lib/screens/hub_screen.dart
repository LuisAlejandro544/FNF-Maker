// Archivo: flutter_ui/lib/screens/hub_screen.dart
// Propósito: Pantalla de Inicio (Hub) migrada a Flutter 3.50 / Dart 3.14 con dos columnas
// horizontales: panel izquierdo de metadatos del mod, controles táctiles, velocidad/offset,
// métricas rápidas y selector de backend gráfico (Vulkan 1.1+ / GLES / Canvas 2D);
// panel derecho con accesos directos a los editores y botones de Skin y Jugar Mod.

import 'package:material_ui/material_ui.dart';
import '../bridge/studio_bridge.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';

class HubScreen extends StatefulWidget {
  const HubScreen({
    super.key,
    required this.bridge,
  });

  final StudioBridge bridge;

  @override
  State<HubScreen> createState() => _HubScreenState();
}

class _HubScreenState extends State<HubScreen> {
  late final TextEditingController _nameController;
  late final TextEditingController _authorController;
  String _syncedProjectId = '';
  double? _draftSpeed;
  double? _draftOffsetMs;

  @override
  void initState() {
    super.initState();
    final payload = widget.bridge.payload;
    _syncedProjectId = payload.id;
    _nameController = TextEditingController(text: payload.name);
    _authorController = TextEditingController(text: payload.author);
    widget.bridge.addListener(_onBridgeUpdate);
  }

  @override
  void dispose() {
    widget.bridge.removeListener(_onBridgeUpdate);
    _nameController.dispose();
    _authorController.dispose();
    super.dispose();
  }

  void _onBridgeUpdate() {
    if (!mounted) return;
    final payload = widget.bridge.payload;
    if (_syncedProjectId != payload.id) {
      _syncedProjectId = payload.id;
      _nameController.text = payload.name;
      _authorController.text = payload.author;
    } else {
      if (_nameController.text != payload.name) {
        _nameController.text = payload.name;
      }
      if (_authorController.text != payload.author) {
        _authorController.text = payload.author;
      }
    }
    setState(() {
      _draftSpeed = null;
      _draftOffsetMs = null;
    });
  }

  void _commitMeta({
    String? name,
    String? author,
    bool? downscroll,
    String? controlMode,
    double? audioOffsetMs,
    double? scrollSpeed,
  }) {
    final p = widget.bridge.payload;
    widget.bridge.updateProjectMeta(
      name: name ?? _nameController.text,
      author: author ?? _authorController.text,
      downscroll: downscroll ?? p.downscroll,
      controlMode: controlMode ?? p.controlMode,
      audioOffsetMs: audioOffsetMs ?? (_draftOffsetMs ?? p.audioOffsetMs),
      scrollSpeed: scrollSpeed ?? (_draftSpeed ?? p.chart.speed),
    );
  }

  bool _supportsBackend(GfxCapabilitiesDto gfx, RenderBackendKind kind) {
    return switch (kind) {
      RenderBackendKind.canvas2d => true,
      RenderBackendKind.gles2 => gfx.gles2Supported,
      RenderBackendKind.gles3 => gfx.gles3Supported,
      RenderBackendKind.vulkan => gfx.vulkanSupported,
    };
  }

  @override
  Widget build(BuildContext context) {
    final StudioProjectPayload payload = widget.bridge.payload;
    final GfxCapabilitiesDto gfx = payload.gfxCapabilities;
    final double effectiveSpeed =
        (_draftSpeed ?? payload.chart.speed).clamp(0.8, 4.2);
    final double effectiveOffsetMs =
        (_draftOffsetMs ?? payload.audioOffsetMs).clamp(-250.0, 250.0);

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        left: false,
        right: false,
        child: Padding(
          padding: const EdgeInsets.all(10),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // Columna izquierda: Configuración del proyecto, métricas y backend gráfico
              Expanded(
                flex: 47,
                child: SingleChildScrollView(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      _buildModConfigCard(
                        payload,
                        effectiveSpeed,
                        effectiveOffsetMs,
                      ),
                      const SizedBox(height: 8),
                      _buildStatsCard(payload),
                      const SizedBox(height: 8),
                      _buildGraphicsBackendCard(payload, gfx),
                    ],
                  ),
                ),
              ),
              const SizedBox(width: 10),
              // Columna derecha: Accesos directos a editores + Skin y Jugar Mod
              Expanded(
                flex: 53,
                child: SingleChildScrollView(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Row(
                        children: [
                          Expanded(
                            child: _ModuleShortcutCard(
                              title: 'Editor de Chart',
                              subtitle:
                                  'Chartea manualmente paso a paso o importa archivos .json',
                              icon: Icons.tune_rounded,
                              accent: StudioColors.orange,
                              onTap: () =>
                                  widget.bridge.navigateToScreen('chart'),
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: _ModuleShortcutCard(
                              title: 'Mezclador Audio',
                              subtitle:
                                  'Hasta 3 pistas (.ogg/.wav/.mp3) y prueba en vivo',
                              icon: Icons.graphic_eq_rounded,
                              accent: StudioColors.emerald,
                              onTap: () =>
                                  widget.bridge.navigateToScreen('audio'),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      Row(
                        children: [
                          Expanded(
                            child: _ModuleShortcutCard(
                              title: 'Sprite Lab',
                              subtitle:
                                  'Hojas .png + XML Sparrow automático a 24 FPS',
                              icon: Icons.animation_rounded,
                              accent: const Color(0xFFEAB308),
                              onTap: () =>
                                  widget.bridge.navigateToScreen('sprite_lab'),
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: _ModuleShortcutCard(
                              title: 'Escenario & Capas',
                              subtitle:
                                  'Capas Z-order, arrastre táctil y cruceta de precisión',
                              icon: Icons.layers_rounded,
                              accent: StudioColors.amber,
                              onTap: () =>
                                  widget.bridge.navigateToScreen('stage'),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      _ModuleShortcutCard(
                        title: 'Script Studio (Lua / TypeScript / JavaScript)',
                        subtitle:
                            'Eventos onBeatHit, cámaras y animaciones personalizadas para tu mod',
                        icon: Icons.code_rounded,
                        accent: const Color(0xFFEC4899),
                        onTap: () => widget.bridge.navigateToScreen('scripts'),
                      ),
                      const SizedBox(height: 12),
                      Row(
                        children: [
                          Expanded(
                            flex: 9,
                            child: OutlinedButton.icon(
                              onPressed: widget.bridge.openArrowSkinDialog,
                              style: OutlinedButton.styleFrom(
                                foregroundColor: StudioColors.textPrimary,
                                side: const BorderSide(
                                  color: StudioColors.borderStrong,
                                ),
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 10,
                                  vertical: 13,
                                ),
                                shape: RoundedRectangleBorder(
                                  borderRadius: BorderRadius.circular(10),
                                ),
                              ),
                              icon: const Icon(
                                Icons.palette_rounded,
                                color: Color(0xFFEC4899),
                                size: 18,
                              ),
                              label: const Text(
                                'Skin de Flechas',
                                maxLines: 1,
                                softWrap: false,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(fontSize: 13),
                              ),
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            flex: 11,
                            child: FilledButton.icon(
                              onPressed: widget.bridge.playActiveSong,
                              style: FilledButton.styleFrom(
                                backgroundColor: StudioColors.emerald,
                                foregroundColor: const Color(0xFF042117),
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 12,
                                  vertical: 13,
                                ),
                                shape: RoundedRectangleBorder(
                                  borderRadius: BorderRadius.circular(10),
                                ),
                              ),
                              icon: const Icon(
                                Icons.play_arrow_rounded,
                                size: 20,
                              ),
                              label: const Text(
                                'Jugar Mod',
                                maxLines: 1,
                                softWrap: false,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(
                                  fontSize: 13,
                                  fontWeight: FontWeight.w800,
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildModConfigCard(
    StudioProjectPayload payload,
    double effectiveSpeed,
    double effectiveOffsetMs,
  ) {
    final bool apiOutdated =
        payload.devApiVersion < payload.currentDevApiVersion;
    final Color apiColor =
        apiOutdated ? const Color(0xFFEAB308) : StudioColors.emerald;
    final bool isClassicHitbox =
        payload.controlMode == MobileControlMode.classicHitbox.key;
    final String roundedSpeed =
        ((effectiveSpeed * 10.0).round() / 10.0).toStringAsFixed(1);

    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      padding: const EdgeInsets.all(12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const Icon(
                Icons.tune_rounded,
                color: StudioColors.orange,
                size: 18,
              ),
              const SizedBox(width: 6),
              const Expanded(
                child: Text(
                  'Configuración del Mod',
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: StudioColors.textPrimary,
                    fontWeight: FontWeight.w700,
                    fontSize: 14,
                  ),
                ),
              ),
              InkWell(
                borderRadius: BorderRadius.circular(8),
                onTap: widget.bridge.openDevApiDialog,
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 8,
                    vertical: 5,
                  ),
                  decoration: BoxDecoration(
                    color: apiColor.withValues(alpha: 0.14),
                    borderRadius: BorderRadius.circular(8),
                    border: Border.all(color: apiColor.withValues(alpha: 0.70)),
                  ),
                  child: Text(
                    apiOutdated
                        ? 'API v${payload.devApiVersion} → v${payload.currentDevApiVersion}'
                        : 'API v${payload.devApiVersion}',
                    style: TextStyle(
                      color: apiColor,
                      fontSize: 10,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 6),
              SizedBox(
                height: 28,
                child: OutlinedButton.icon(
                  onPressed: () => widget.bridge.navigateToScreen('projects'),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: StudioColors.textPrimary,
                    side: const BorderSide(color: StudioColors.borderStrong),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 2,
                    ),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(8),
                    ),
                  ),
                  icon: const Icon(
                    Icons.folder_open_rounded,
                    color: StudioColors.orange,
                    size: 14,
                  ),
                  label: const Text(
                    'Proyectos',
                    style: TextStyle(fontSize: 11),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                flex: 10,
                child: TextField(
                  controller: _nameController,
                  onChanged: (v) => _commitMeta(name: v),
                  style: const TextStyle(
                    color: StudioColors.textPrimary,
                    fontSize: 13,
                  ),
                  decoration: const InputDecoration(
                    labelText: 'Nombre del Mod',
                    labelStyle: TextStyle(fontSize: 11),
                    isDense: true,
                    border: OutlineInputBorder(),
                    contentPadding: EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 10,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                flex: 8,
                child: TextField(
                  controller: _authorController,
                  onChanged: (v) => _commitMeta(author: v),
                  style: const TextStyle(
                    color: StudioColors.textPrimary,
                    fontSize: 13,
                  ),
                  decoration: const InputDecoration(
                    labelText: 'Autor',
                    labelStyle: TextStyle(fontSize: 11),
                    isDense: true,
                    border: OutlineInputBorder(),
                    contentPadding: EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 10,
                    ),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          if (isClassicHitbox)
            Row(
              children: [
                const Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Modo Downscroll',
                        style: TextStyle(
                          color: StudioColors.textPrimary,
                          fontSize: 13,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      Text(
                        'Las flechas caen de arriba hacia abajo',
                        style: TextStyle(
                          color: StudioColors.textSecondary,
                          fontSize: 11,
                        ),
                      ),
                    ],
                  ),
                ),
                Switch(
                  value: payload.downscroll,
                  activeThumbColor: StudioColors.bgCanvas,
                  activeTrackColor: StudioColors.orange,
                  onChanged: (v) => _commitMeta(downscroll: v),
                ),
              ],
            )
          else
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
              decoration: BoxDecoration(
                color: StudioColors.bgCardElevated,
                borderRadius: BorderRadius.circular(10),
                border: Border.all(color: StudioColors.borderSubtle),
              ),
              child: const Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Dirección de Notas',
                          style: TextStyle(
                            color: StudioColors.textPrimary,
                            fontSize: 12,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        Text(
                          'Fijo abajo estilo FNF Mobile (notas cayendo hacia las 4 flechas)',
                          style: TextStyle(
                            color: StudioColors.textSecondary,
                            fontSize: 10.5,
                          ),
                        ),
                      ],
                    ),
                  ),
                  SizedBox(width: 8),
                  Text(
                    'Abajo (Fijo)',
                    style: TextStyle(
                      color: StudioColors.orange,
                      fontSize: 11,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ],
              ),
            ),
          const SizedBox(height: 8),
          const Text(
            'Controles Táctiles en Partida',
            style: TextStyle(
              color: StudioColors.textPrimary,
              fontSize: 13,
              fontWeight: FontWeight.w600,
            ),
          ),
          const SizedBox(height: 6),
          Row(
            children: [
              for (int i = 0; i < MobileControlMode.values.length; i++) ...[
                if (i > 0) const SizedBox(width: 8),
                Expanded(
                  child: _buildControlModeOption(
                    mode: MobileControlMode.values[i],
                    selected:
                        payload.controlMode == MobileControlMode.values[i].key,
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              const Expanded(
                child: Text(
                  'Velocidad de Notas',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: StudioColors.textSecondary,
                    fontSize: 12,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Text(
                '${roundedSpeed}x',
                style: const TextStyle(
                  color: StudioColors.orange,
                  fontSize: 12,
                  fontWeight: FontWeight.w800,
                ),
              ),
            ],
          ),
          Slider(
            value: effectiveSpeed,
            min: 0.8,
            max: 4.2,
            activeColor: StudioColors.orange,
            inactiveColor: StudioColors.borderStrong,
            onChanged: (v) => setState(() => _draftSpeed = v),
            onChangeEnd: (v) => _commitMeta(scrollSpeed: v),
          ),
          Row(
            children: [
              const Expanded(
                child: Text(
                  'Offset de Audio (latencia)',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: StudioColors.textSecondary,
                    fontSize: 12,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Text(
                '${effectiveOffsetMs.round()} ms',
                style: const TextStyle(
                  color: StudioColors.emerald,
                  fontSize: 12,
                  fontWeight: FontWeight.w800,
                ),
              ),
            ],
          ),
          Slider(
            value: effectiveOffsetMs,
            min: -250.0,
            max: 250.0,
            activeColor: StudioColors.emerald,
            inactiveColor: StudioColors.borderStrong,
            onChanged: (v) => setState(() => _draftOffsetMs = v),
            onChangeEnd: (v) => _commitMeta(audioOffsetMs: v),
          ),
        ],
      ),
    );
  }

  Widget _buildControlModeOption({
    required MobileControlMode mode,
    required bool selected,
  }) {
    return InkWell(
      borderRadius: BorderRadius.circular(10),
      onTap: () => _commitMeta(controlMode: mode.key),
      child: Container(
        padding: const EdgeInsets.all(8),
        decoration: BoxDecoration(
          color: selected
              ? StudioColors.orange.withValues(alpha: 0.14)
              : StudioColors.bgCardElevated,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(
            color: selected ? StudioColors.orange : StudioColors.borderSubtle,
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              mode.label,
              style: TextStyle(
                color: selected ? StudioColors.orange : StudioColors.textPrimary,
                fontSize: 11,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: 2),
            Text(
              mode.description,
              style: const TextStyle(
                color: StudioColors.textSecondary,
                fontSize: 10,
                height: 1.3,
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildStatsCard(StudioProjectPayload payload) {
    final int activeTracks = payload.audioTracks.where((t) => t.hasFile).length;
    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      padding: const EdgeInsets.all(10),
      child: Row(
        children: [
          Expanded(
            child: _StatBadge(
              label: 'Notas',
              value: payload.chart.totalNotes.toString(),
              color: StudioColors.orange,
            ),
          ),
          Expanded(
            child: _StatBadge(
              label: 'BPM',
              value: payload.chart.bpm.round().toString(),
              color: const Color(0xFFEAB308),
            ),
          ),
          Expanded(
            child: _StatBadge(
              label: 'Pistas',
              value: '$activeTracks/3',
              color: StudioColors.emerald,
            ),
          ),
          Expanded(
            child: _StatBadge(
              label: 'Capas',
              value: payload.stageEntityCount.toString(),
              color: StudioColors.amber,
            ),
          ),
          Expanded(
            child: _StatBadge(
              label: 'Scripts',
              value: '${payload.enabledScriptCount}/${payload.totalScriptCount}',
              color: const Color(0xFFEC4899),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildGraphicsBackendCard(
    StudioProjectPayload payload,
    GfxCapabilitiesDto gfx,
  ) {
    final RenderBackendKind activeBackend =
        RenderBackendKind.fromKey(payload.preferredRenderBackend);

    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      padding: const EdgeInsets.all(10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const Icon(
                Icons.memory_rounded,
                color: Color(0xFFEAB308),
                size: 16,
              ),
              const SizedBox(width: 6),
              const Expanded(
                child: Text(
                  'Rendimiento Gráfico',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: StudioColors.textPrimary,
                    fontWeight: FontWeight.w700,
                    fontSize: 12,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 165),
                child: Text(
                  gfx.vulkanSupported
                      ? '${gfx.vulkanVersionLabel} listo'
                      : gfx.glesVersionLabel,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    color: gfx.vulkanSupported
                        ? StudioColors.orange
                        : StudioColors.emerald,
                    fontSize: 10,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Row(
            children: [
              for (int i = 0; i < RenderBackendKind.values.length; i++) ...[
                if (i > 0) const SizedBox(width: 6),
                Expanded(
                  child: _buildBackendOption(
                    kind: RenderBackendKind.values[i],
                    selected: activeBackend == RenderBackendKind.values[i],
                    supported:
                        _supportsBackend(gfx, RenderBackendKind.values[i]),
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 6),
          Text(
            '${activeBackend.subtitle}${gfx.detail.isNotEmpty ? ' · ${gfx.detail}' : ''}',
            style: const TextStyle(
              color: StudioColors.textSecondary,
              fontSize: 10,
              height: 1.3,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildBackendOption({
    required RenderBackendKind kind,
    required bool selected,
    required bool supported,
  }) {
    final bool interactive = supported || selected;
    final String statusText;
    if (selected && supported) {
      statusText = 'Activo';
    } else if (selected && !supported) {
      statusText = 'Fallback';
    } else if (supported) {
      statusText = 'Compatible';
    } else if (kind == RenderBackendKind.vulkan) {
      statusText = 'Req. Vk 1.1';
    } else {
      statusText = 'No disp.';
    }

    return InkWell(
      borderRadius: BorderRadius.circular(8),
      onTap: supported
          ? () => widget.bridge.setPreferredRenderBackend(kind.key)
          : null,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 6),
        decoration: BoxDecoration(
          color: selected
              ? const Color(0xFFEAB308).withValues(alpha: 0.18)
              : supported
                  ? StudioColors.bgCardElevated
                  : StudioColors.bgWell,
          borderRadius: BorderRadius.circular(8),
          border: Border.all(
            color: selected
                ? const Color(0xFFEAB308)
                : supported
                    ? StudioColors.borderSubtle
                    : StudioColors.borderSubtle.withValues(alpha: 0.45),
          ),
        ),
        child: Column(
          children: [
            Text(
              kind.shortBadge,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                color: selected
                    ? const Color(0xFFEAB308)
                    : interactive
                        ? StudioColors.textPrimary
                        : StudioColors.textMuted.withValues(alpha: 0.65),
                fontWeight: FontWeight.w800,
                fontSize: 10,
              ),
            ),
            Text(
              statusText,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                color: selected && supported
                    ? const Color(0xFFEAB308)
                    : supported
                        ? StudioColors.emerald
                        : StudioColors.textMuted.withValues(alpha: 0.70),
                fontSize: 9,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _StatBadge extends StatelessWidget {
  const _StatBadge({
    required this.label,
    required this.value,
    required this.color,
  });

  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(
          value,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            color: color,
            fontWeight: FontWeight.w800,
            fontSize: 15,
          ),
        ),
        Text(
          label,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            color: StudioColors.textSecondary,
            fontSize: 11,
          ),
        ),
      ],
    );
  }
}

class _ModuleShortcutCard extends StatelessWidget {
  const _ModuleShortcutCard({
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.accent,
    required this.onTap,
  });

  final String title;
  final String subtitle;
  final IconData icon;
  final Color accent;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(12),
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.all(11),
        decoration: BoxDecoration(
          color: StudioColors.bgCardElevated,
          borderRadius: BorderRadius.circular(12),
          border: Border.all(color: accent.withValues(alpha: 0.42)),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(icon, color: accent, size: 19),
                const SizedBox(width: 7),
                Expanded(
                  child: Text(
                    title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: StudioColors.textPrimary,
                      fontWeight: FontWeight.w700,
                      fontSize: 13,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 4),
            Text(
              subtitle,
              style: const TextStyle(
                color: StudioColors.textSecondary,
                fontSize: 11,
                height: 1.3,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
