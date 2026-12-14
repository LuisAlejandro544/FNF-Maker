// Archivo: flutter_ui/lib/screens/audio_adapt_screen.dart
// Propósito: Pantalla independiente del Calibrador de Sonido DSP en Rust (`AudioAdapt`),
// mostrando la ruta AAudio detectada, el análisis espectral FFT de 5 bandas y el plan Biquad.

import 'package:material_ui/material_ui.dart';
import '../models/studio_models.dart';
import '../theme/studio_theme.dart';
import '../widgets/studio_loading_visuals.dart';

class AudioAdaptScreen extends StatelessWidget {
  const AudioAdaptScreen({
    super.key,
    required this.payload,
  });

  final StudioProjectPayload payload;

  @override
  Widget build(BuildContext context) {
    final AudioAdaptDto adapt = payload.audioAdapt;
    final AudioAdaptReportDto? report = adapt.report;
    final double clamped = adapt.progress.clamp(0.0, 1.0);
    final int pctInt = (clamped * 100).round().clamp(0, 100);
    final IconData routeIcon = switch (report?.route) {
      'usb_audio' => Icons.usb_rounded,
      'wired_headphones' => Icons.headphones_rounded,
      'bluetooth_a2dp' || 'bluetooth_le' => Icons.bluetooth_audio_rounded,
      'builtin_speaker' => Icons.speaker_rounded,
      _ => Icons.graphic_eq_rounded,
    };

    return Scaffold(
      backgroundColor: StudioColors.bgCanvas,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 760),
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(14),
              child: Container(
                padding: const EdgeInsets.all(20),
                decoration: BoxDecoration(
                  color: StudioColors.bgCard,
                  borderRadius: BorderRadius.circular(18),
                  border: Border.all(
                    color: StudioColors.emerald.withValues(alpha: 0.45),
                  ),
                ),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        StudioOrbitProgressRing(
                          progress: clamped,
                          primaryColor: StudioColors.emerald,
                          secondaryColor: StudioColors.cyan,
                          size: 56,
                          strokeWidth: 4,
                          child: Icon(
                            routeIcon,
                            color: StudioColors.emerald,
                            size: 22,
                          ),
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const Text(
                                'Calibrando Sonido...',
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(
                                  color: StudioColors.textPrimary,
                                  fontWeight: FontWeight.w800,
                                  fontSize: 17.5,
                                ),
                              ),
                              Text(
                                report != null
                                    ? '${report.manufacturer} ${report.model} · ${report.routeLabel}'
                                    : 'Ajustando volumen y claridad para tu dispositivo',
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
                        const SizedBox(width: 10),
                        const StudioEqualizerBars(
                          barCount: 4,
                          primaryColor: StudioColors.emerald,
                          secondaryColor: StudioColors.cyan,
                          maxHeight: 20,
                          barWidth: 4,
                        ),
                        const SizedBox(width: 10),
                        Container(
                          padding: const EdgeInsets.symmetric(
                              horizontal: 9, vertical: 5),
                          decoration: BoxDecoration(
                            color: StudioColors.bgCardElevated,
                            borderRadius: BorderRadius.circular(8),
                            border: Border.all(
                              color: StudioColors.emerald.withValues(alpha: 0.35),
                            ),
                          ),
                          child: Text(
                            '$pctInt%',
                            style: const TextStyle(
                              color: StudioColors.textPrimary,
                              fontWeight: FontWeight.w800,
                              fontSize: 12,
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            adapt.phase.trim().isEmpty
                                ? 'Optimizando el sonido para tu salida de audio...'
                                : adapt.phase,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: StudioColors.emeraldBright,
                              fontWeight: FontWeight.w600,
                              fontSize: 12.5,
                            ),
                          ),
                        ),
                        if (report != null && report.cacheReused) ...[
                          const SizedBox(width: 8),
                          const Text(
                            'Listo al instante',
                            style: TextStyle(
                              color: StudioColors.cyan,
                              fontSize: 11.5,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                        ],
                      ],
                    ),
                    const SizedBox(height: 8),
                    StudioGlowingProgressBar(
                      progress: clamped,
                      primaryColor: StudioColors.emerald,
                      secondaryColor: StudioColors.cyan,
                      height: 8,
                    ),
                    if (adapt.detail.trim().isNotEmpty) ...[
                      const SizedBox(height: 6),
                      Text(
                        adapt.detail,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          color: StudioColors.textSecondary,
                          fontSize: 11.5,
                        ),
                      ),
                    ],
                    if (report != null && !report.bypassed) ...[
                      const SizedBox(height: 12),
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Expanded(child: _buildOutputCard(report)),
                          const SizedBox(width: 10),
                          Expanded(child: _buildFrequencyCard(report)),
                          const SizedBox(width: 10),
                          Expanded(child: _buildDspPlanCard(report)),
                        ],
                      ),
                    ],
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildOutputCard(AudioAdaptReportDto report) {
    final String channelText = report.isMonoSpeaker
        ? '1 canal (Mono)'
        : '${report.effectiveChannelCount} canales Estéreo';
    final String latencyText = report.recommendedAudioOffsetMs >= 1.0
        ? 'Sync +${report.recommendedAudioOffsetMs.round()} ms'
        : (report.lowLatencyActive ? 'Respuesta rápida' : 'Estándar');
    final String routeTag = report.aaudioMatched && report.aaudioDeviceId > 0
        ? ' · AAudio #${report.aaudioDeviceId}'
        : '';

    return _ReportCardContainer(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'Salida de Audio',
            style: TextStyle(
              color: StudioColors.cyan,
              fontWeight: FontWeight.w700,
              fontSize: 11.5,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            '${report.routeLabel} · ${report.effectiveSampleRate} Hz',
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              color: StudioColors.textPrimary,
              fontWeight: FontWeight.w600,
              fontSize: 12,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            '$channelText · $latencyText$routeTag',
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              color: StudioColors.textSecondary,
              fontSize: 10.5,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildFrequencyCard(AudioAdaptReportDto report) {
    final bands = [
      ('Graves', report.subBass),
      ('Cuerpo', report.bass),
      ('Medios', report.lowMid),
      ('Voz', report.presence),
      ('Brillo', report.air),
    ];

    return _ReportCardContainer(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'Balance de Frecuencias',
            style: TextStyle(
              color: StudioColors.amber,
              fontWeight: FontWeight.w700,
              fontSize: 11.5,
            ),
          ),
          const SizedBox(height: 4),
          if (report.hasSongAnalysis) ...[
            Text(
              'Nivel ${report.integratedLufs.toStringAsFixed(1)} · Dinámica ${report.loudnessRangeLu.toStringAsFixed(1)}',
              style: const TextStyle(
                color: StudioColors.textPrimary,
                fontWeight: FontWeight.w600,
                fontSize: 11.5,
              ),
            ),
            const SizedBox(height: 6),
            SizedBox(
              height: 30,
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: List.generate(bands.length, (i) {
                  final (label, ratio) = bands[i];
                  final double fill = ratio.clamp(0.08, 1.0);
                  return Expanded(
                    child: Padding(
                      padding: EdgeInsets.only(right: i == bands.length - 1 ? 0 : 5),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.end,
                        children: [
                          Container(
                            height: 15,
                            width: double.infinity,
                            decoration: BoxDecoration(
                              color: StudioColors.bgCanvas,
                              borderRadius: BorderRadius.circular(3),
                            ),
                            alignment: Alignment.bottomCenter,
                            child: FractionallySizedBox(
                              heightFactor: fill,
                              widthFactor: 1.0,
                              child: Container(
                                decoration: BoxDecoration(
                                  color: StudioColors.emerald,
                                  borderRadius: BorderRadius.circular(3),
                                ),
                              ),
                            ),
                          ),
                          const SizedBox(height: 2),
                          Text(
                            label,
                            maxLines: 1,
                            style: const TextStyle(
                              color: StudioColors.textSecondary,
                              fontSize: 8.5,
                            ),
                          ),
                        ],
                      ),
                    ),
                  );
                }),
              ),
            ),
          ],
        ],
      ),
    );
  }

  Widget _buildDspPlanCard(AudioAdaptReportDto report) {
    final String bandsSummary = report.eqBands.take(3).map((b) {
      final sign = b.gainDb >= 0 ? '+' : '';
      return '${b.freqHz.round()}Hz $sign${b.gainDb.toStringAsFixed(1)}dB';
    }).join(' · ');

    final extras = <String>[
      if (report.highPrecisionF32Path) 'Ruta 32f',
      'Filtro ${report.highpassHz.round()}Hz',
      if (report.resampleNeeded) 'Adaptado a ${report.targetSampleRate}Hz',
      if (report.monoFoldEnabled)
        'Mezcla Mono'
      else ...[
        if (report.stereoWidth > 1.02)
          'Amplitud ${(report.stereoWidth * 100).round()}%',
        if (report.crossfeedStrength > 0.01)
          'Crossfeed ${(report.crossfeedStrength * 100).round()}%',
      ],
      'Lookahead ${report.limiterLookaheadMs.toStringAsFixed(0)}ms',
      'Límite ${report.ceilingDbtp.toStringAsFixed(1)} dB',
    ];

    return _ReportCardContainer(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.equalizer_rounded,
                  color: StudioColors.emerald, size: 14),
              const SizedBox(width: 4),
              Expanded(
                child: Text(
                  report.profileName.trim().isEmpty
                      ? 'Ajuste Aplicado'
                      : report.profileName,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: StudioColors.emeraldBright,
                    fontWeight: FontWeight.w700,
                    fontSize: 11.5,
                  ),
                ),
              ),
            ],
          ),
          if (report.hasDspPlan) ...[
            const SizedBox(height: 4),
            Text(
              bandsSummary.isEmpty ? 'Sin cambios necesarios' : bandsSummary,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                color: StudioColors.textPrimary,
                fontWeight: FontWeight.w600,
                fontSize: 11,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              extras.join(' · '),
              maxLines: 3,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                color: Color(0xFFA7F3D0),
                fontSize: 10,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _ReportCardContainer extends StatelessWidget {
  const _ReportCardContainer({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: StudioColors.bgCardElevated,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: StudioColors.borderSubtle),
      ),
      child: child,
    );
  }
}
