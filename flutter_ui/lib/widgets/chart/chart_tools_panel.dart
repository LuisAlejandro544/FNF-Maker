// Archivo: flutter_ui/lib/widgets/chart/chart_tools_panel.dart
// Propósito: Panel lateral izquierdo modular del Editor Manual de Chart en Flutter:
// resumen de notas, importar/exportar JSON, Config .json / Demo, Diálogos previos,
// Videos .mp4, acceso rápido a `stage_events.lua`, controles de BPM, Sustain, Tipo
// de nota especial, tarjeta aislada del hilo reproductor y lista rápida de secciones.

import 'package:flutter/foundation.dart';
import 'package:material_ui/material_ui.dart';
import '../../models/chart_models.dart';
import '../../models/chart_timeline_models.dart';
import '../../models/studio_models.dart';
import '../../theme/studio_theme.dart';

class ChartToolsPanel extends StatelessWidget {
  const ChartToolsPanel({
    super.key,
    required this.chart,
    required this.dialogue,
    required this.videos,
    required this.activeSection,
    required this.selectedSustainSteps,
    required this.selectedNoteType,
    required this.selectedSectionIdx,
    required this.sectionPositions,
    required this.audioPreviewPlaying,
    required this.followThread,
    required this.playheadNotifier,
    required this.stepLookup,
    required this.onImportChart,
    required this.onExportChartJson,
    required this.onOpenDetailsDialog,
    required this.onOpenDialogueDialog,
    required this.onOpenVideosDialog,
    required this.onOpenStageEventsScript,
    required this.onRestoreDemoChart,
    required this.onSetChartBpm,
    required this.onSelectSustainSteps,
    required this.onSelectNoteType,
    required this.onPlayOrPausePlayhead,
    required this.onPlayFromSection,
    required this.onRewindPlayheadToStart,
    required this.onToggleFollowPlayhead,
    required this.onOpenCueAtPlayhead,
    required this.onAddSection,
    required this.onSelectSection,
    this.songs = const [],
    this.activeSongIndex = 0,
    this.onSelectSong,
    this.onCreateFullSongScene,
    this.onOpenAudio,
  });

  final ChartSnapshotDto chart;
  final DialogueConfigDto dialogue;
  final ProjectVideosSummaryDto videos;
  final ChartSectionDto? activeSection;
  final int selectedSustainSteps;
  final NoteSpecialType selectedNoteType;
  final int selectedSectionIdx;
  final Map<int, int> sectionPositions;
  final bool audioPreviewPlaying;
  final bool followThread;
  final ValueListenable<ChartPlayheadSnapshot> playheadNotifier;
  final List<ChartStepLookupEntry> stepLookup;
  final VoidCallback onImportChart;
  final VoidCallback onExportChartJson;
  final VoidCallback onOpenDetailsDialog;
  final VoidCallback onOpenDialogueDialog;
  final ValueChanged<int> onOpenVideosDialog;
  final VoidCallback onOpenStageEventsScript;
  final VoidCallback onRestoreDemoChart;
  final ValueChanged<double> onSetChartBpm;
  final ValueChanged<int> onSelectSustainSteps;
  final ValueChanged<NoteSpecialType> onSelectNoteType;
  final VoidCallback onPlayOrPausePlayhead;
  final ValueChanged<double> onPlayFromSection;
  final VoidCallback onRewindPlayheadToStart;
  final VoidCallback onToggleFollowPlayhead;
  final VoidCallback onOpenCueAtPlayhead;
  final ValueChanged<bool> onAddSection;
  final void Function(int secIndex, int rowIdx) onSelectSection;
  final List<WeekSongSummary> songs;
  final int activeSongIndex;
  final ValueChanged<int>? onSelectSong;
  final VoidCallback? onCreateFullSongScene;
  final VoidCallback? onOpenAudio;

  @override
  Widget build(BuildContext context) {
    final List<String> videoSummary = [
      if (videos.introEnabled) 'Intro',
      if (videos.clipCount > 0) '${videos.clipCount} clips',
      if (videos.outroEnabled) 'Outro',
    ];
    final bool hasAnyVideo = videoSummary.isNotEmpty;
    const Color videoColor = Color(0xFFEC4899);
    const Color purpleAccent = Color(0xFFA855F7);

    final String dialogueLabel;
    if (dialogue.activeAtStart) {
      dialogueLabel = 'Diálogos (${dialogue.lines.length}) · Activo';
    } else if (dialogue.lines.isNotEmpty) {
      dialogueLabel = 'Diálogos (${dialogue.lines.length}) · Inactivo';
    } else {
      dialogueLabel = 'Diálogos previos (Opcional)';
    }

    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(10),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // Tarjeta resumen de la pista
            Container(
              padding: const EdgeInsets.all(9),
              decoration: BoxDecoration(
                color: StudioColors.bgCardElevated,
                borderRadius: BorderRadius.circular(9),
                border: Border.all(color: StudioColors.borderSubtle),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    chart.title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: StudioColors.textPrimary,
                      fontWeight: FontWeight.w800,
                      fontSize: 14,
                    ),
                  ),
                  const SizedBox(height: 3),
                  Text(
                    '${chart.totalNotes} notas (${chart.opponentNotes} Rival · ${chart.playerNotes} Jugador · ${chart.sustainNotes} largas)',
                    style: const TextStyle(
                      color: StudioColors.textSecondary,
                      fontSize: 10.5,
                    ),
                  ),
                  if (songs.isNotEmpty) ...[
                    const SizedBox(height: 6),
                    SingleChildScrollView(
                      scrollDirection: Axis.horizontal,
                      child: Row(
                        children: [
                          for (final s in songs) ...[
                            InkWell(
                              borderRadius: BorderRadius.circular(6),
                              onTap: s.index != activeSongIndex
                                  ? () => onSelectSong?.call(s.index)
                                  : null,
                              child: Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 7,
                                  vertical: 3,
                                ),
                                decoration: BoxDecoration(
                                  color: s.index == activeSongIndex
                                      ? StudioColors.emeraldDeep.withValues(alpha: 0.75)
                                      : StudioColors.bgWell,
                                  borderRadius: BorderRadius.circular(6),
                                  border: Border.all(
                                    color: s.index == activeSongIndex
                                        ? StudioColors.emerald
                                        : StudioColors.borderSubtle,
                                  ),
                                ),
                                child: Text(
                                  '${s.index + 1}. ${s.title}',
                                  style: TextStyle(
                                    color: s.index == activeSongIndex
                                        ? StudioColors.emeraldBright
                                        : StudioColors.textSecondary,
                                    fontSize: 10,
                                    fontWeight: s.index == activeSongIndex
                                        ? FontWeight.w800
                                        : FontWeight.w600,
                                  ),
                                ),
                              ),
                            ),
                            const SizedBox(width: 4),
                          ],
                          if (onCreateFullSongScene != null) ...[
                            InkWell(
                              borderRadius: BorderRadius.circular(6),
                              onTap: onCreateFullSongScene,
                              child: Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 7,
                                  vertical: 3,
                                ),
                                decoration: BoxDecoration(
                                  color: StudioColors.cyan.withValues(alpha: 0.14),
                                  borderRadius: BorderRadius.circular(6),
                                  border: Border.all(
                                    color: StudioColors.cyan.withValues(alpha: 0.55),
                                  ),
                                ),
                                child: const Text(
                                  '+ Canción',
                                  style: TextStyle(
                                    color: StudioColors.cyan,
                                    fontSize: 10,
                                    fontWeight: FontWeight.w800,
                                  ),
                                ),
                              ),
                            ),
                            const SizedBox(width: 4),
                          ],
                          if (onOpenAudio != null)
                            InkWell(
                              borderRadius: BorderRadius.circular(6),
                              onTap: onOpenAudio,
                              child: Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 7,
                                  vertical: 3,
                                ),
                                decoration: BoxDecoration(
                                  color: StudioColors.bgWell,
                                  borderRadius: BorderRadius.circular(6),
                                  border: Border.all(color: StudioColors.borderStrong),
                                ),
                                child: const Text(
                                  'Audio',
                                  style: TextStyle(
                                    color: StudioColors.amber,
                                    fontSize: 10,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: 8),

            // Importar / Exportar JSON
            Row(
              children: [
                Expanded(
                  child: SizedBox(
                    height: 33,
                    child: FilledButton.icon(
                      onPressed: onImportChart,
                      style: FilledButton.styleFrom(
                        backgroundColor: StudioColors.orange,
                        foregroundColor: const Color(0xFF1F0C00),
                        padding: const EdgeInsets.symmetric(horizontal: 6),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(18),
                        ),
                      ),
                      icon: const Icon(Icons.upload_file_rounded, size: 14),
                      label: const Text(
                        'Importar',
                        maxLines: 1,
                        softWrap: false,
                        style: TextStyle(
                          fontSize: 10.5,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 5),
                Expanded(
                  child: SizedBox(
                    height: 33,
                    child: FilledButton.icon(
                      onPressed: onExportChartJson,
                      style: FilledButton.styleFrom(
                        backgroundColor: StudioColors.amber,
                        foregroundColor: const Color(0xFF1F1200),
                        padding: const EdgeInsets.symmetric(horizontal: 6),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(18),
                        ),
                      ),
                      icon: const Icon(Icons.download_rounded, size: 14),
                      label: const Text(
                        'Exportar',
                        maxLines: 1,
                        softWrap: false,
                        style: TextStyle(
                          fontSize: 10.5,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),

            // Config .json (N) / Demo
            Row(
              children: [
                Expanded(
                  flex: 11,
                  child: SizedBox(
                    height: 32,
                    child: OutlinedButton.icon(
                      onPressed: onOpenDetailsDialog,
                      style: OutlinedButton.styleFrom(
                        foregroundColor: StudioColors.textPrimary,
                        side: const BorderSide(color: StudioColors.borderStrong),
                        padding: const EdgeInsets.symmetric(horizontal: 8),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(18),
                        ),
                      ),
                      icon: const Icon(Icons.tune_rounded, size: 14),
                      label: Text(
                        'Config .json (${chart.events.length})',
                        maxLines: 1,
                        softWrap: false,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 10),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 5),
                Expanded(
                  flex: 7,
                  child: SizedBox(
                    height: 32,
                    child: OutlinedButton.icon(
                      onPressed: onRestoreDemoChart,
                      style: OutlinedButton.styleFrom(
                        foregroundColor: StudioColors.textPrimary,
                        side: const BorderSide(color: StudioColors.borderStrong),
                        padding: const EdgeInsets.symmetric(horizontal: 6),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(18),
                        ),
                      ),
                      icon: const Icon(Icons.restart_alt_rounded, size: 14),
                      label: const Text(
                        'Demo',
                        maxLines: 1,
                        softWrap: false,
                        style: TextStyle(fontSize: 10),
                      ),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),

            // Diálogos previos (Opcional)
            SizedBox(
              height: 32,
              child: OutlinedButton.icon(
                onPressed: onOpenDialogueDialog,
                style: OutlinedButton.styleFrom(
                  foregroundColor: dialogue.activeAtStart
                      ? StudioColors.emerald
                      : StudioColors.textPrimary,
                  side: BorderSide(
                    color: dialogue.activeAtStart
                        ? StudioColors.emerald.withValues(alpha: 0.7)
                        : StudioColors.borderStrong,
                  ),
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(18),
                  ),
                ),
                icon: Icon(
                  Icons.chat_bubble_outline_rounded,
                  size: 14,
                  color: dialogue.activeAtStart
                      ? StudioColors.emerald
                      : StudioColors.orange,
                ),
                label: Text(
                  dialogueLabel,
                  maxLines: 1,
                  softWrap: false,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 10,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ),
            const SizedBox(height: 6),

            // Videos .mp4
            SizedBox(
              height: 32,
              child: OutlinedButton.icon(
                onPressed: () =>
                    onOpenVideosDialog(videos.clipCount > 0 ? 1 : 0),
                style: OutlinedButton.styleFrom(
                  foregroundColor: videoColor,
                  side: BorderSide(
                    color: hasAnyVideo
                        ? videoColor.withValues(alpha: 0.72)
                        : videoColor.withValues(alpha: 0.48),
                  ),
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(18),
                  ),
                ),
                icon: const Icon(
                  Icons.movie_rounded,
                  size: 14,
                  color: videoColor,
                ),
                label: Text(
                  hasAnyVideo
                      ? 'Videos .mp4 (${videoSummary.join(' · ')})'
                      : 'Videos .mp4 (${videos.clipCount} clips)',
                  maxLines: 1,
                  softWrap: false,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 10,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ),
            const SizedBox(height: 8),

            // Tarjeta stage_events.lua y columna '#'
            InkWell(
              borderRadius: BorderRadius.circular(9),
              onTap: onOpenStageEventsScript,
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 7),
                decoration: BoxDecoration(
                  color: purpleAccent.withValues(alpha: 0.11),
                  borderRadius: BorderRadius.circular(9),
                  border: Border.all(
                    color: purpleAccent.withValues(alpha: 0.45),
                  ),
                ),
                child: const Row(
                  children: [
                    Icon(
                      Icons.auto_awesome_rounded,
                      color: purpleAccent,
                      size: 15,
                    ),
                    SizedBox(width: 6),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            "Toca '#' en la rejilla: Flashes y Swaps",
                            style: TextStyle(
                              color: StudioColors.textPrimary,
                              fontSize: 10,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                          SizedBox(height: 2),
                          Text(
                            'Sincronizado con stage_events.lua',
                            style: TextStyle(
                              color: purpleAccent,
                              fontSize: 9.5,
                            ),
                          ),
                        ],
                      ),
                    ),
                    SizedBox(width: 4),
                    Icon(Icons.code_rounded, color: purpleAccent, size: 14),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 8),

            // Control de BPM
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
              decoration: BoxDecoration(
                color: StudioColors.bgCardElevated,
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: StudioColors.borderSubtle),
              ),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(
                    'BPM: ${chart.bpm.round()}',
                    style: const TextStyle(
                      color: StudioColors.amber,
                      fontWeight: FontWeight.w800,
                      fontSize: 13,
                    ),
                  ),
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      _MiniStepButton(
                        label: '-5',
                        onTap: () => onSetChartBpm(
                          (chart.bpm - 5.0).clamp(40.0, 320.0),
                        ),
                      ),
                      const SizedBox(width: 4),
                      _MiniStepButton(
                        label: '+5',
                        onTap: () => onSetChartBpm(
                          (chart.bpm + 5.0).clamp(40.0, 320.0),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const SizedBox(height: 8),

            // Duración Sustain
            const Text(
              'Sustain al colocar (pasos):',
              style: TextStyle(color: StudioColors.textSecondary, fontSize: 11),
            ),
            const SizedBox(height: 5),
            Row(
              children: [
                for (int i = 0; i < _sustainOptions.length; i++) ...[
                  if (i > 0) const SizedBox(width: 4),
                  Expanded(
                    child: _SustainChip(
                      label: _sustainOptions[i] == 0
                          ? '1x'
                          : '${_sustainOptions[i]}p',
                      selected: selectedSustainSteps == _sustainOptions[i],
                      onTap: () => onSelectSustainSteps(_sustainOptions[i]),
                    ),
                  ),
                ],
              ],
            ),
            const SizedBox(height: 8),

            // Tipo de Nota Especial (2 filas de 3)
            const Text(
              'Tipo de nota al colocar:',
              style: TextStyle(color: StudioColors.textSecondary, fontSize: 11),
            ),
            const SizedBox(height: 5),
            _buildNoteTypesRow(NoteSpecialType.values.sublist(0, 3)),
            const SizedBox(height: 4),
            _buildNoteTypesRow(NoteSpecialType.values.sublist(3, 6)),
            const SizedBox(height: 8),

            // Tarjeta Hilo y Audio (aislada con ValueListenableBuilder a 60 Hz)
            _ChartPlayheadToolCard(
              activeSectionIndex: activeSection?.index ?? 0,
              activeSectionStartMs: activeSection?.startMs ?? 0.0,
              audioPreviewPlaying: audioPreviewPlaying,
              followThread: followThread,
              playheadNotifier: playheadNotifier,
              stepLookup: stepLookup,
              onPlayOrPause: onPlayOrPausePlayhead,
              onPlayFromSection: onPlayFromSection,
              onRewindToStart: onRewindPlayheadToStart,
              onToggleFollow: onToggleFollowPlayhead,
              onOpenCueAtPlayhead: onOpenCueAtPlayhead,
            ),
            const SizedBox(height: 8),

            const Divider(height: 1, color: StudioColors.borderSubtle),
            const SizedBox(height: 8),

            // Secciones
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  'Secciones (${chart.sections.length})',
                  style: const TextStyle(
                    color: StudioColors.textPrimary,
                    fontWeight: FontWeight.w800,
                    fontSize: 12,
                  ),
                ),
                SizedBox(
                  height: 28,
                  child: FilledButton.icon(
                    onPressed: () => onAddSection(true),
                    style: FilledButton.styleFrom(
                      backgroundColor: StudioColors.bgCardElevated,
                      foregroundColor: StudioColors.orange,
                      padding: const EdgeInsets.symmetric(horizontal: 8),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                    icon: const Icon(Icons.add_rounded, size: 14),
                    label: const Text(
                      'Sección',
                      maxLines: 1,
                      softWrap: false,
                      style: TextStyle(fontSize: 10, fontWeight: FontWeight.w700),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),

            for (int i = 0; i < chart.sections.length; i++) ...[
              if (i > 0) const SizedBox(height: 4),
              _SectionJumpTile(
                section: chart.sections[i],
                selected: chart.sections[i].index == selectedSectionIdx,
                onTap: () {
                  final rowIdx = sectionPositions[chart.sections[i].index] ?? 0;
                  onSelectSection(chart.sections[i].index, rowIdx);
                },
              ),
            ],
          ],
        ),
      ),
    );
  }

  static const List<int> _sustainOptions = [0, 2, 4, 8, 16];

  Widget _buildNoteTypesRow(List<NoteSpecialType> types) {
    return Row(
      children: [
        for (int i = 0; i < types.length; i++) ...[
          if (i > 0) const SizedBox(width: 4),
          Expanded(
            child: _NoteTypeChip(
              noteType: types[i],
              selected: selectedNoteType == types[i],
              onTap: () => onSelectNoteType(types[i]),
            ),
          ),
        ],
      ],
    );
  }
}

class _MiniStepButton extends StatelessWidget {
  const _MiniStepButton({
    required this.label,
    required this.onTap,
  });

  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(15),
      onTap: onTap,
      child: Container(
        width: 32,
        height: 28,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(15),
          border: Border.all(color: StudioColors.borderStrong),
        ),
        child: Text(
          label,
          style: const TextStyle(
            color: StudioColors.textPrimary,
            fontSize: 11,
            fontWeight: FontWeight.w700,
          ),
        ),
      ),
    );
  }
}

class _SustainChip extends StatelessWidget {
  const _SustainChip({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(8),
      onTap: onTap,
      child: Container(
        height: 29,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: selected
              ? StudioColors.amber.withValues(alpha: 0.22)
              : StudioColors.bgCardElevated,
          borderRadius: BorderRadius.circular(8),
          border: Border.all(
            color: selected ? StudioColors.amber : StudioColors.borderSubtle,
          ),
        ),
        child: Text(
          label,
          maxLines: 1,
          softWrap: false,
          style: TextStyle(
            color: selected ? StudioColors.amber : StudioColors.textSecondary,
            fontSize: 10,
            fontWeight: selected ? FontWeight.w800 : FontWeight.w500,
          ),
        ),
      ),
    );
  }
}

class _NoteTypeChip extends StatelessWidget {
  const _NoteTypeChip({
    required this.noteType,
    required this.selected,
    required this.onTap,
  });

  final NoteSpecialType noteType;
  final bool selected;
  final VoidCallback onTap;

  Color get _chipColor {
    return switch (noteType) {
      NoteSpecialType.normal => StudioColors.orange,
      NoteSpecialType.hurt => StudioColors.rose,
      NoteSpecialType.instakill => const Color(0xFFFF1744),
      NoteSpecialType.dodge => StudioColors.amber,
      NoteSpecialType.altAnim => const Color(0xFFA855F7),
      NoteSpecialType.noAnim => StudioColors.textSecondary,
    };
  }

  @override
  Widget build(BuildContext context) {
    final accent = _chipColor;
    return InkWell(
      borderRadius: BorderRadius.circular(7),
      onTap: onTap,
      child: Container(
        height: 28,
        alignment: Alignment.center,
        padding: const EdgeInsets.symmetric(horizontal: 3),
        decoration: BoxDecoration(
          color: selected
              ? accent.withValues(alpha: 0.22)
              : StudioColors.bgCardElevated,
          borderRadius: BorderRadius.circular(7),
          border: Border.all(
            color: selected ? accent : StudioColors.borderSubtle,
          ),
        ),
        child: Text(
          noteType.label,
          maxLines: 1,
          softWrap: false,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            color: selected ? accent : StudioColors.textSecondary,
            fontSize: 9,
            fontWeight: selected ? FontWeight.w800 : FontWeight.w500,
          ),
        ),
      ),
    );
  }
}

class _ChartPlayheadToolCard extends StatelessWidget {
  const _ChartPlayheadToolCard({
    required this.activeSectionIndex,
    required this.activeSectionStartMs,
    required this.audioPreviewPlaying,
    required this.followThread,
    required this.playheadNotifier,
    required this.stepLookup,
    required this.onPlayOrPause,
    required this.onPlayFromSection,
    required this.onRewindToStart,
    required this.onToggleFollow,
    required this.onOpenCueAtPlayhead,
  });

  final int activeSectionIndex;
  final double activeSectionStartMs;
  final bool audioPreviewPlaying;
  final bool followThread;
  final ValueListenable<ChartPlayheadSnapshot> playheadNotifier;
  final List<ChartStepLookupEntry> stepLookup;
  final VoidCallback onPlayOrPause;
  final ValueChanged<double> onPlayFromSection;
  final VoidCallback onRewindToStart;
  final VoidCallback onToggleFollow;
  final VoidCallback onOpenCueAtPlayhead;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        color: StudioColors.bgCardElevated,
        borderRadius: BorderRadius.circular(8),
        border: Border.all(
          color: audioPreviewPlaying
              ? StudioColors.emerald.withValues(alpha: 0.65)
              : StudioColors.borderSubtle,
        ),
      ),
      child: Column(
        children: [
          ValueListenableBuilder<ChartPlayheadSnapshot>(
            valueListenable: playheadNotifier,
            builder: (context, ph, _) {
              final target = resolveChartPlayheadTarget(stepLookup, ph.posMs);
              final int stepInSec = target?.stepRow.stepInSec ?? 0;
              return Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(
                    'Hilo y Audio',
                    style: TextStyle(
                      color: audioPreviewPlaying
                          ? StudioColors.emerald
                          : StudioColors.textPrimary,
                      fontSize: 11,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  Text(
                    '${formatChartTimeMs(ph.posMs)} · Paso #$stepInSec',
                    maxLines: 1,
                    softWrap: false,
                    style: const TextStyle(
                      color: StudioColors.orange,
                      fontSize: 10,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ],
              );
            },
          ),
          const SizedBox(height: 6),
          Row(
            children: [
              Expanded(
                flex: 12,
                child: SizedBox(
                  height: 31,
                  child: FilledButton.icon(
                    onPressed: onPlayOrPause,
                    style: FilledButton.styleFrom(
                      backgroundColor: audioPreviewPlaying
                          ? StudioColors.amber
                          : StudioColors.emerald,
                      foregroundColor: const Color(0xFF0A1410),
                      padding: const EdgeInsets.symmetric(horizontal: 8),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(16),
                      ),
                    ),
                    icon: Icon(
                      audioPreviewPlaying
                          ? Icons.pause_rounded
                          : Icons.play_arrow_rounded,
                      size: 15,
                    ),
                    label: Text(
                      audioPreviewPlaying ? 'Pausar' : 'Reproducir',
                      maxLines: 1,
                      softWrap: false,
                      style: const TextStyle(
                        fontSize: 10,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 5),
              InkWell(
                borderRadius: BorderRadius.circular(15),
                onTap: onRewindToStart,
                child: Container(
                  width: 31,
                  height: 31,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    border: Border.all(color: StudioColors.borderStrong),
                  ),
                  child: const Icon(
                    Icons.skip_previous_rounded,
                    color: StudioColors.textSecondary,
                    size: 15,
                  ),
                ),
              ),
              const SizedBox(width: 5),
              InkWell(
                borderRadius: BorderRadius.circular(8),
                onTap: onToggleFollow,
                child: Container(
                  height: 31,
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                  decoration: BoxDecoration(
                    color: followThread
                        ? StudioColors.orange.withValues(alpha: 0.18)
                        : StudioColors.bgCard,
                    borderRadius: BorderRadius.circular(8),
                    border: Border.all(
                      color: followThread
                          ? StudioColors.orange
                          : StudioColors.borderSubtle,
                    ),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(
                        followThread
                            ? Icons.gps_fixed_rounded
                            : Icons.gps_off_rounded,
                        size: 13,
                        color: followThread
                            ? StudioColors.orange
                            : StudioColors.textSecondary,
                      ),
                      const SizedBox(width: 3),
                      Text(
                        followThread ? 'Seguir' : 'Libre',
                        maxLines: 1,
                        softWrap: false,
                        style: TextStyle(
                          color: followThread
                              ? StudioColors.orange
                              : StudioColors.textSecondary,
                          fontSize: 9.5,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 5),
          Row(
            children: [
              Expanded(
                child: SizedBox(
                  height: 27,
                  child: OutlinedButton(
                    onPressed: () => onPlayFromSection(activeSectionStartMs),
                    style: OutlinedButton.styleFrom(
                      foregroundColor: StudioColors.textPrimary,
                      side: const BorderSide(color: StudioColors.borderStrong),
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                    child: Text(
                      'Desde Sec ${activeSectionIndex + 1}',
                      maxLines: 1,
                      softWrap: false,
                      style: const TextStyle(fontSize: 9),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 5),
              Expanded(
                child: SizedBox(
                  height: 27,
                  child: OutlinedButton(
                    onPressed: onOpenCueAtPlayhead,
                    style: OutlinedButton.styleFrom(
                      foregroundColor: StudioColors.textPrimary,
                      side: const BorderSide(color: StudioColors.borderStrong),
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                    child: const Text(
                      '+ Evento en hilo',
                      maxLines: 1,
                      softWrap: false,
                      style: TextStyle(fontSize: 9),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _SectionJumpTile extends StatelessWidget {
  const _SectionJumpTile({
    required this.section,
    required this.selected,
    required this.onTap,
  });

  final ChartSectionDto section;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final String turnLabel = section.mustHitSection ? 'Jugador' : 'Oponente';
    final String camTag =
        section.cameraSlot != null ? ' · Cam ${section.cameraSlot}' : '';
    final Color turnColor = section.cameraSlot != null
        ? StudioColors.orange
        : section.mustHitSection
            ? StudioColors.emerald
            : const Color(0xFFEF4444);

    return InkWell(
      borderRadius: BorderRadius.circular(7),
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
        decoration: BoxDecoration(
          color: selected
              ? StudioColors.orange.withValues(alpha: 0.16)
              : StudioColors.bgCardElevated,
          borderRadius: BorderRadius.circular(7),
          border: Border.all(
            color: selected ? StudioColors.orange : StudioColors.borderSubtle,
          ),
        ),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(
              'Sec ${section.index + 1} · ${(section.startMs / 1000.0).toStringAsFixed(1)}s',
              style: const TextStyle(
                color: StudioColors.textPrimary,
                fontSize: 11,
                fontWeight: FontWeight.w600,
              ),
            ),
            Text(
              '$turnLabel$camTag',
              style: TextStyle(
                color: turnColor,
                fontSize: 10,
                fontWeight: FontWeight.w800,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
