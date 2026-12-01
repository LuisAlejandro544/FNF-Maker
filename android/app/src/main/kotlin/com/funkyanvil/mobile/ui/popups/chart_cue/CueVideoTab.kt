// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/chart_cue/CueVideoTab.kt
// Propósito: Pestaña 5 de `ChartStepCueDialog` para programar eventos `"Play Video"` y
// `"Stop Video"` sobre un paso `#` o al inicio de la canción (`0:00`), eligiendo clip `.mp4`,
// capa visual (`background`, `above_stage`, `over_hud`), pausa de canción y volumen.

package com.funkyanvil.mobile.ui.popups.chart_cue

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.funkyanvil.mobile.ProjectVideosSnapshot
import com.funkyanvil.mobile.ui.screens.chart.ChartTimelineRow
import com.funkyanvil.mobile.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

private val VIDEO_ACCENT = Color(0xFFEC4899)

@Composable
internal fun CueVideoTab(
    stepRow: ChartTimelineRow.StepRow,
    secTimeText: String,
    videos: ProjectVideosSnapshot,
    state: ChartCueDialogState,
    onAddChartEvent: (timeMs: Double, name: String, value1: String, value2: String) -> Unit,
    onOpenVideosDialog: () -> Unit,
    onDismiss: () -> Unit
) {
    Text(
        text = "Dispara un video .mp4 en este paso o al inicio exacto (0:00) tras el conteo, o detén un video en reproducción.",
        color = StudioColors.TextMuted,
        fontSize = 10.sp,
        lineHeight = 13.sp
    )

    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
        ActionChip(
            label = "Reproducir Video",
            selected = state.videoAction == "play",
            color = VIDEO_ACCENT,
            onClick = { state.videoAction = "play" },
            modifier = Modifier.weight(1f)
        )
        ActionChip(
            label = "Detener Video",
            selected = state.videoAction == "stop",
            color = StudioColors.AccentCoral,
            onClick = { state.videoAction = "stop" },
            modifier = Modifier.weight(1f)
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
        ActionChip(
            label = "En Paso #${stepRow.stepInSec} ($secTimeText)",
            selected = !state.videoAtZero,
            color = StudioColors.AccentCyan,
            onClick = { state.videoAtZero = false },
            modifier = Modifier.weight(1f)
        )
        ActionChip(
            label = "Inicio 0:00 (al ¡YA!)",
            selected = state.videoAtZero,
            color = StudioColors.AccentAmber,
            onClick = { state.videoAtZero = true },
            modifier = Modifier.weight(1f)
        )
    }

    if (state.videoAction == "play") {
        if (videos.clips.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = StudioColors.BgCard,
                border = BorderStroke(1.dp, VIDEO_ACCENT.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "No hay clips .mp4 importados todavía",
                        color = StudioColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Importa al menos un clip en el gestor de Videos .mp4 para poder seleccionarlo aquí o desde scripts.",
                        color = StudioColors.TextMuted,
                        fontSize = 10.sp
                    )
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenVideosDialog()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Movie, null, tint = VIDEO_ACCENT, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Abrir Gestor de Videos .mp4", fontSize = 11.sp)
                    }
                }
            }
        } else {
            Text(
                text = "Clip .mp4 a reproducir:",
                color = StudioColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                videos.clips.forEach { clip ->
                    val selected = state.videoClipId == clip.id ||
                        (state.videoClipId.isBlank() && clip == videos.clips.first())
                    ActionChip(
                        label = clip.name.ifBlank { clip.id },
                        selected = selected,
                        color = VIDEO_ACCENT,
                        onClick = {
                            state.videoClipId = clip.id
                            state.videoLayer = clip.defaultLayer
                            state.videoPauseSong = clip.defaultPauseSong
                            state.videoMuteAudio = clip.defaultMuteAudio
                            state.videoLoop = clip.defaultLoop
                            state.videoSkipAllowed = clip.skipAllowed
                            state.videoFit16_9 = clip.fit16_9
                            state.videoVolume = clip.volume.coerceIn(0f, 1f)
                        }
                    )
                }
            }

            HorizontalDivider(color = StudioColors.BorderSubtle)

            Text(
                text = "Capa visual del video:",
                color = StudioColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "background" to "Fondo (Escena)",
                    "above_stage" to "Sobre Personajes",
                    "over_hud" to "Pantalla Completa"
                ).forEach { (layerKey, label) ->
                    ActionChip(
                        label = label,
                        selected = state.videoLayer == layerKey,
                        color = VIDEO_ACCENT,
                        onClick = { state.videoLayer = layerKey },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Pausar música y notas mientras dura el video",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.videoPauseSong, onCheckedChange = { state.videoPauseSong = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Silenciar audio del archivo .mp4",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.videoMuteAudio, onCheckedChange = { state.videoMuteAudio = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Repetir en bucle (loop) hasta Stop Video",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.videoLoop, onCheckedChange = { state.videoLoop = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Mostrar botón 'Saltar video'",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.videoSkipAllowed, onCheckedChange = { state.videoSkipAllowed = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Mantener proporción 16:9 (sin estirar)",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.videoFit16_9, onCheckedChange = { state.videoFit16_9 = it })
            }

            if (!state.videoMuteAudio) {
                Text(
                    text = "Volumen del video: ${(state.videoVolume * 100f).roundToInt()}%",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp
                )
                Slider(
                    value = state.videoVolume,
                    onValueChange = { state.videoVolume = it },
                    valueRange = 0f..1f
                )
            }
        }
    }

    Button(
        onClick = {
            val targetMs = if (state.videoAtZero) 0.0 else stepRow.stepTimeMs
            if (state.videoAction == "stop") {
                onAddChartEvent(targetMs, "Stop Video", "", "")
            } else {
                val chosenClipId = state.videoClipId.ifBlank { videos.clips.firstOrNull()?.id.orEmpty() }
                val kv = listOf(
                    "layer=${state.videoLayer}",
                    "pause=${if (state.videoPauseSong) 1 else 0}",
                    "mute=${if (state.videoMuteAudio) 1 else 0}",
                    "loop=${if (state.videoLoop) 1 else 0}",
                    "skip=${if (state.videoSkipAllowed) 1 else 0}",
                    "fit=${if (state.videoFit16_9) 1 else 0}",
                    String.format(Locale.US, "vol=%.2f", state.videoVolume.coerceIn(0f, 1f))
                ).joinToString(";")
                onAddChartEvent(targetMs, "Play Video", chosenClipId, kv)
            }
        },
        enabled = state.videoAction == "stop" || videos.clips.isNotEmpty(),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (state.videoAction == "stop") StudioColors.AccentCoral else VIDEO_ACCENT,
            contentColor = Color.White
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = if (state.videoAction == "stop") Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        val targetTag = if (state.videoAtZero) "0:00 (¡YA!)" else "Paso #${stepRow.stepInSec}"
        Text(
            text = if (state.videoAction == "stop") {
                "Guardar Detener Video en $targetTag"
            } else {
                "Guardar Reproducir Video en $targetTag"
            },
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }

    OutlinedButton(
        onClick = {
            onDismiss()
            onOpenVideosDialog()
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Movie, null, tint = VIDEO_ACCENT, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text("Importar o editar clips en Videos .mp4", fontSize = 11.sp)
    }
}
