// Archivo: flutter_ui/lib/screens/audio_music_screen.dart
// Propósito: Pantalla principal en Flutter 3.50 / Dart 3.14 para el estudio de Música, Semanas y
// Escenas de FunkyAnvil Mobile. Preserva el mezclador hardware DAW de 1 a 3 pistas con DSP Rust
// e integra pestañas dedicadas para gestionar las Canciones de la Semana y sus Escenas.

import 'package:material_ui/material_ui.dart';
import '../bridge/studio_bridge.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/song_scenes_panel.dart';
import '../widgets/waveform_painter.dart';
import '../widgets/week_songs_panel.dart';

enum _AudioWorkspaceTab { mixer, weekSongs, songScenes }

class AudioMusicScreen extends StatefulWidget {
  const AudioMusicScreen({super.key, required this.bridge});

  final StudioBridge bridge;

  @override
  State<AudioMusicScreen> createState() => _AudioMusicScreenState();
}

class _AudioMusicScreenState extends State<AudioMusicScreen> {
  _AudioWorkspaceTab _tab = _AudioWorkspaceTab.mixer;
  final Map<int, double> _localGainDrafts = {};

  @override
  void initState() {
    super.initState();
    widget.bridge.addListener(_onBridgeUpdate);
  }

  @override
  void dispose() {
    widget.bridge.removeListener(_onBridgeUpdate);
    super.dispose();
  }

  void _onBridgeUpdate() {
    if (!mounted) return;
    setState(() {
      _localGainDrafts.clear();
    });
  }

  @override
  Widget build(BuildContext context) {
    final StudioProjectPayload payload = widget.bridge.payload;
    if (widget.bridge.loading && payload.audioTracks.isEmpty) {
      return const Scaffold(
        body: Center(
          child: CircularProgressIndicator(color: StudioColors.emerald),
        ),
      );
    }

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        left: false,
        right: false,
        child: Column(
          children: [
            _buildTopWorkspaceStrip(payload),
            Expanded(
              child: switch (_tab) {
                _AudioWorkspaceTab.mixer => _buildMixerView(payload),
                _AudioWorkspaceTab.weekSongs => WeekSongsPanel(
                    payload: payload,
                    onRenameWeek: widget.bridge.renameWeek,
                    onAddSong: (title, copyStage, targetScreen) => widget.bridge.addWeekSong(
                      title: title,
                      copyStageFromActive: copyStage,
                      targetScreen: targetScreen,
                    ),
                    onSelectSong: widget.bridge.selectWeekSong,
                    onRenameSong: widget.bridge.renameWeekSong,
                    onMoveSong: widget.bridge.moveWeekSong,
                    onDeleteSong: widget.bridge.deleteWeekSong,
                    onOpenChartForSong: (idx) => widget.bridge.selectWeekSong(
                      idx,
                      targetScreen: 'chart',
                    ),
                    onOpenAudioForSong: (idx) async {
                      if (idx != payload.activeSongIndex) {
                        await widget.bridge.selectWeekSong(idx);
                      }
                      if (mounted) {
                        setState(() => _tab = _AudioWorkspaceTab.mixer);
                      }
                    },
                    onOpenStageForSong: (idx) => widget.bridge.selectWeekSong(
                      idx,
                      targetScreen: 'stage',
                    ),
                    onPlaySong: (idx) async {
                      if (idx != payload.activeSongIndex) {
                        await widget.bridge.selectWeekSong(idx);
                      }
                      await widget.bridge.playActiveSong();
                    },
                    onPlayWeek: widget.bridge.playWholeWeek,
                  ),
                _AudioWorkspaceTab.songScenes => SongScenesPanel(
                    payload: payload,
                    onAddScene: (name, copyFrom) => widget.bridge.addSongScene(
                      name: name,
                      copyFromIndex: copyFrom,
                    ),
                    onAddFullSongScene: (title, copyStage, targetScreen) =>
                        widget.bridge.addWeekSong(
                      title: title,
                      copyStageFromActive: copyStage,
                      targetScreen: targetScreen,
                    ),
                    onSelectSong: widget.bridge.selectWeekSong,
                    onOpenActiveAudio: () =>
                        setState(() => _tab = _AudioWorkspaceTab.mixer),
                    onOpenActiveChart: widget.bridge.openChartForActiveSong,
                    onSelectScene: widget.bridge.selectSongScene,
                    onRenameScene: widget.bridge.renameSongScene,
                    onDeleteScene: widget.bridge.deleteSongScene,
                    onOpenStageForScene: widget.bridge.openStageForScene,
                  ),
              },
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildTopWorkspaceStrip(StudioProjectPayload payload) {
    final activeSong = payload.activeSong;
    final activeScene = payload.activeScene;
    final int songCount = payload.songs.length;
    final int sceneCount = payload.scenes.length;

    return Container(
      margin: const EdgeInsets.fromLTRB(14, 10, 14, 4),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      child: Row(
        children: [
          Expanded(
            child: SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: [
                  _TabSegmentButton(
                    icon: Icons.graphic_eq_rounded,
                    label: 'Mezclador',
                    selected: _tab == _AudioWorkspaceTab.mixer,
                    accent: StudioColors.emerald,
                    onTap: () => setState(() => _tab = _AudioWorkspaceTab.mixer),
                  ),
                  const SizedBox(width: 8),
                  _TabSegmentButton(
                    icon: Icons.queue_music_rounded,
                    label: 'Semana ($songCount)',
                    selected: _tab == _AudioWorkspaceTab.weekSongs,
                    accent: StudioColors.emerald,
                    onTap: () => setState(() => _tab = _AudioWorkspaceTab.weekSongs),
                  ),
                  const SizedBox(width: 8),
                  _TabSegmentButton(
                    icon: Icons.layers_rounded,
                    label: 'Escenas ($sceneCount)',
                    selected: _tab == _AudioWorkspaceTab.songScenes,
                    accent: StudioColors.orange,
                    onTap: () => setState(() => _tab = _AudioWorkspaceTab.songScenes),
                  ),
                  const SizedBox(width: 12),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                    decoration: BoxDecoration(
                      color: StudioColors.bgWell,
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: StudioColors.borderSubtle),
                    ),
                    child: Text(
                      '${payload.weekName} · ${activeSong?.title ?? payload.name} · ${activeScene?.name ?? "Escena 1"}',
                      style: const TextStyle(
                        color: StudioColors.textSecondary,
                        fontSize: 11.5,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(width: 8),
          if (songCount > 1) ...[
            FilledButton.icon(
              onPressed: widget.bridge.playWholeWeek,
              style: FilledButton.styleFrom(
                backgroundColor: StudioColors.emerald,
                foregroundColor: const Color(0xFF041A11),
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
              ),
              icon: const Icon(Icons.playlist_play_rounded, size: 18),
              label: const Text(
                'Jugar Semana',
                style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
              ),
            ),
            const SizedBox(width: 6),
          ],
          OutlinedButton.icon(
            onPressed: widget.bridge.playActiveSong,
            style: OutlinedButton.styleFrom(
              foregroundColor: StudioColors.emeraldBright,
              side: const BorderSide(color: StudioColors.emerald),
              padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 9),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
            ),
            icon: const Icon(Icons.play_arrow_rounded, size: 17),
            label: const Text(
              'Jugar Canción',
              style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildMixerView(StudioProjectPayload payload) {
    final tracks = payload.audioTracks;
    return ListView(
      padding: const EdgeInsets.fromLTRB(14, 8, 14, 24),
      children: [
        _buildMixerHeaderCard(payload),
        const SizedBox(height: 10),
        _buildAdaptiveDspCard(payload),
        if (payload.songs.length > 1) ...[
          const SizedBox(height: 10),
          _buildQuickSongSelectorCard(payload),
        ],
        const SizedBox(height: 12),
        for (final track in tracks) ...[
          _buildTrackCard(track),
          const SizedBox(height: 12),
        ],
      ],
    );
  }

  Widget _buildMixerHeaderCard(StudioProjectPayload payload) {
    final bool playing = payload.isPreviewPlaying;
    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 13),
      child: Row(
        children: [
          const Icon(Icons.graphic_eq_rounded, color: StudioColors.emerald, size: 22),
          const SizedBox(width: 12),
          const Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Mezclador de Audio (1 a 3 Pistas)',
                  style: TextStyle(
                    color: StudioColors.textPrimary,
                    fontSize: 16.5,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                SizedBox(height: 2),
                Text(
                  'Soporta .ogg, .wav y .mp3 sincronizados en tiempo real',
                  style: TextStyle(color: StudioColors.textSecondary, fontSize: 12.5),
                ),
              ],
            ),
          ),
          const SizedBox(width: 10),
          OutlinedButton.icon(
            onPressed: widget.bridge.applyVocesSplit,
            style: OutlinedButton.styleFrom(
              foregroundColor: StudioColors.textPrimary,
              backgroundColor: const Color(0xFF1A1812),
              side: const BorderSide(color: StudioColors.amber, width: 1.15),
              padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 10),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
            ),
            icon: const Icon(Icons.timer_outlined, color: StudioColors.amber, size: 17),
            label: const Text(
              'Voces 2-1',
              style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700),
            ),
          ),
          const SizedBox(width: 10),
          FilledButton.icon(
            onPressed: widget.bridge.togglePreviewMix,
            style: FilledButton.styleFrom(
              backgroundColor: playing ? StudioColors.rose : StudioColors.emerald,
              foregroundColor: playing ? Colors.white : const Color(0xFF041A11),
              padding: const EdgeInsets.symmetric(horizontal: 15, vertical: 11),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
            ),
            icon: Icon(playing ? Icons.stop_rounded : Icons.play_arrow_rounded, size: 19),
            label: Text(
              playing ? 'Detener' : 'Probar Mezcla',
              style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildAdaptiveDspCard(StudioProjectPayload payload) {
    final bool enabled = payload.audioAdaptEnabled;
    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: enabled
              ? StudioColors.emerald.withValues(alpha: 0.72)
              : StudioColors.borderSubtle,
        ),
      ),
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 11),
      child: Row(
        children: [
          const Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Adaptador Acústico Adaptativo (Rust DSP)',
                  style: TextStyle(
                    color: StudioColors.textPrimary,
                    fontSize: 14.5,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                SizedBox(height: 2),
                Text(
                  'Sondea AudioManager + AAudio, mide LUFS/FFT por canción y ajusta Biquad/Rubato antes de jugar',
                  style: TextStyle(
                    color: StudioColors.emeraldBright,
                    fontSize: 11.8,
                    fontWeight: FontWeight.w500,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 12),
          Transform.scale(
            scale: 1.05,
            child: Switch(
              value: enabled,
              activeThumbColor: StudioColors.bgCanvas,
              activeTrackColor: StudioColors.emerald,
              inactiveThumbColor: StudioColors.textSecondary,
              inactiveTrackColor: StudioColors.bgWell,
              onChanged: widget.bridge.toggleAudioAdapt,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildQuickSongSelectorCard(StudioProjectPayload payload) {
    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(
          children: [
            const Text(
              'Canciones:',
              style: TextStyle(
                color: StudioColors.textSecondary,
                fontSize: 12,
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(width: 8),
            for (final song in payload.songs) ...[
              InkWell(
                borderRadius: BorderRadius.circular(8),
                onTap: () => widget.bridge.selectWeekSong(song.index),
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                  decoration: BoxDecoration(
                    color: song.isActive
                        ? StudioColors.emeraldDeep.withValues(alpha: 0.75)
                        : StudioColors.bgWell,
                    borderRadius: BorderRadius.circular(8),
                    border: Border.all(
                      color: song.isActive ? StudioColors.emerald : StudioColors.borderSubtle,
                    ),
                  ),
                  child: Text(
                    '${song.index + 1}. ${song.title}',
                    style: TextStyle(
                      color: song.isActive
                          ? StudioColors.emeraldBright
                          : StudioColors.textPrimary,
                      fontSize: 12,
                      fontWeight: song.isActive ? FontWeight.w700 : FontWeight.w500,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 6),
            ],
            const SizedBox(width: 4),
            OutlinedButton.icon(
              onPressed: () => widget.bridge.addWeekSong(
                title: 'Canción ${payload.songs.length + 1}',
                copyStageFromActive: true,
              ),
              style: OutlinedButton.styleFrom(
                foregroundColor: StudioColors.cyan,
                side: BorderSide(color: StudioColors.cyan.withValues(alpha: 0.6)),
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                visualDensity: VisualDensity.compact,
              ),
              icon: const Icon(Icons.add_rounded, size: 15),
              label: const Text('+ Nueva Canción', style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700)),
            ),
            const SizedBox(width: 6),
            OutlinedButton.icon(
              onPressed: widget.bridge.openChartForActiveSong,
              style: OutlinedButton.styleFrom(
                foregroundColor: StudioColors.amber,
                side: BorderSide(color: StudioColors.amber.withValues(alpha: 0.6)),
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                visualDensity: VisualDensity.compact,
              ),
              icon: const Icon(Icons.tune_rounded, size: 15),
              label: const Text('Ir al Chart', style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700)),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildTrackCard(StudioAudioTrack track) {
    final double effectiveGain = (_localGainDrafts[track.slotIndex] ?? track.gain).clamp(0.0, 1.5);
    final int pct = (effectiveGain * 100.0).round();

    return Container(
      decoration: BoxDecoration(
        color: StudioColors.bgCard,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      padding: const EdgeInsets.fromLTRB(16, 14, 16, 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      track.roleLabel,
                      style: const TextStyle(
                        color: StudioColors.textPrimary,
                        fontSize: 15.5,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      track.hasFile ? track.fileName! : 'Sin archivo cargado',
                      style: TextStyle(
                        color: track.hasFile
                            ? StudioColors.emeraldBright
                            : StudioColors.textMuted,
                        fontSize: 12.2,
                        fontWeight: track.hasFile ? FontWeight.w600 : FontWeight.w400,
                        fontStyle: track.hasFile ? FontStyle.normal : FontStyle.italic,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: track.muted ? 'Activar pista' : 'Silenciar pista',
                onPressed: () => widget.bridge.setTrackConfig(
                  slotIndex: track.slotIndex,
                  gain: effectiveGain,
                  muted: !track.muted,
                  duckOnMiss: track.duckOnPlayerMiss,
                ),
                icon: Icon(
                  track.muted ? Icons.volume_off_rounded : Icons.volume_up_rounded,
                  color: track.muted ? StudioColors.textMuted : StudioColors.orange,
                  size: 22,
                ),
              ),
              IconButton(
                tooltip: 'Quitar archivo',
                onPressed:
                    track.hasFile ? () => widget.bridge.clearTrack(track.slotIndex) : null,
                icon: Icon(
                  Icons.delete_outline_rounded,
                  color: track.hasFile ? StudioColors.textSecondary : StudioColors.textMuted,
                  size: 21,
                ),
              ),
              const SizedBox(width: 4),
              FilledButton.icon(
                onPressed: () => widget.bridge.pickAudioForTrack(track.slotIndex),
                style: FilledButton.styleFrom(
                  backgroundColor: const Color(0xFF1F2533),
                  foregroundColor: StudioColors.textPrimary,
                  side: const BorderSide(color: StudioColors.borderStrong),
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22)),
                ),
                icon: const Icon(Icons.audio_file_rounded, size: 17),
                label: const Text(
                  'Cargar Audio',
                  style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700),
                ),
              ),
            ],
          ),
          const SizedBox(height: 11),
          SegmentedWaveformBar(
            peaks: track.waveformPeaks,
            hasFile: track.hasFile,
            muted: track.muted,
            gain: effectiveGain,
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              SizedBox(
                width: 68,
                child: Text(
                  'Vol: $pct%',
                  style: const TextStyle(
                    color: StudioColors.textSecondary,
                    fontSize: 12.5,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              Expanded(
                child: StudioVolumeSlider(
                  value: effectiveGain,
                  onChanged: (v) {
                    setState(() => _localGainDrafts[track.slotIndex] = v);
                  },
                  onChangeEnd: (v) {
                    widget.bridge.setTrackConfig(
                      slotIndex: track.slotIndex,
                      gain: v,
                      muted: track.muted,
                      duckOnMiss: track.duckOnPlayerMiss,
                    );
                  },
                ),
              ),
              const SizedBox(width: 8),
              InkWell(
                borderRadius: BorderRadius.circular(8),
                onTap: () => widget.bridge.setTrackConfig(
                  slotIndex: track.slotIndex,
                  gain: effectiveGain,
                  muted: track.muted,
                  duckOnMiss: !track.duckOnPlayerMiss,
                ),
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 2),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Checkbox(
                        value: track.duckOnPlayerMiss,
                        activeColor: StudioColors.emerald,
                        side: const BorderSide(color: StudioColors.textSecondary, width: 1.5),
                        visualDensity: VisualDensity.compact,
                        onChanged: (v) => widget.bridge.setTrackConfig(
                          slotIndex: track.slotIndex,
                          gain: effectiveGain,
                          muted: track.muted,
                          duckOnMiss: v ?? false,
                        ),
                      ),
                      const Text(
                        'Bajar al fallar',
                        style: TextStyle(color: StudioColors.textSecondary, fontSize: 12.5),
                      ),
                    ],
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

class _TabSegmentButton extends StatelessWidget {
  const _TabSegmentButton({
    required this.icon,
    required this.label,
    required this.selected,
    required this.accent,
    required this.onTap,
  });

  final IconData icon;
  final String label;
  final bool selected;
  final Color accent;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(10),
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 7),
        decoration: BoxDecoration(
          color: selected ? accent.withValues(alpha: 0.16) : StudioColors.bgWell,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(
            color: selected ? accent : StudioColors.borderSubtle,
            width: selected ? 1.2 : 1.0,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              icon,
              size: 16,
              color: selected ? accent : StudioColors.textSecondary,
            ),
            const SizedBox(width: 6),
            Text(
              label,
              style: TextStyle(
                color: selected ? StudioColors.textPrimary : StudioColors.textSecondary,
                fontSize: 12.5,
                fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
