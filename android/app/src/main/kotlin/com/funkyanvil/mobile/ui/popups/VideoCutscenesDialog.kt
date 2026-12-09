// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/VideoCutscenesDialog.kt
// Propósito: Ventana emergente modal con 3 pestañas (`Intro .mp4`, `Clips en Canción`, `Outro .mp4`)
// para importar video animaciones `.mp4` mediante Android SAF. Permite añadir múltiples clips
// distintos sin sobrescribir los existentes, programarlos en `0:00` o cualquier Sección/Paso `#`,
// quitar eventos programados y ajustar capa visual, mezcla de audio, pausa de canción y relación 16:9.

package com.funkyanvil.mobile.ui.popups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.ChartSnapshot
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.ProjectVideosSnapshot
import com.funkyanvil.mobile.VideoClipSnapshot
import com.funkyanvil.mobile.VideoSlotSnapshot
import com.funkyanvil.mobile.ui.screens.chart.ChartTimelineRow
import com.funkyanvil.mobile.ui.screens.chart.buildChartTimeline
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlin.math.roundToInt

private val VIDEO_ACCENT = Color(0xFFEC4899)

@Composable
fun VideoCutscenesDialog(
    videos: ProjectVideosSnapshot,
    chart: ChartSnapshot = ChartSnapshot(),
    initialTab: Int = 0,
    onRequestImport: (ImportKind) -> Unit,
    onClearIntroVideo: () -> Unit,
    onUpdateIntroVideoSettings: (
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) -> Unit,
    onClearOutroVideo: () -> Unit,
    onUpdateOutroVideoSettings: (
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) -> Unit,
    onUpdateVideoClipSettings: (
        clipId: String,
        name: String,
        defaultLayer: String,
        defaultPauseSong: Boolean,
        defaultMuteAudio: Boolean,
        defaultLoop: Boolean,
        skipAllowed: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) -> Unit,
    onRemoveVideoClip: (clipId: String) -> Unit,
    onAddChartEvent: (timeMs: Double, name: String, value1: String, value2: String) -> Unit,
    onRemoveChartEvent: (index: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    val stepRows = remember(chart.sections, chart.notes, chart.events, chart.bpm) {
        buildChartTimeline(chart).first.filterIsInstance<ChartTimelineRow.StepRow>()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.90f)
                .padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, VIDEO_ACCENT.copy(alpha = 0.55f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Cabecera
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = VIDEO_ACCENT,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Videos y Cinemáticas (.mp4)",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Usa 1 Intro (antes del conteo), todos los clips distintos que quieras dentro de la canción y 1 Outro final.",
                            color = StudioColors.TextMuted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted)
                    }
                }

                // Selector de pestañas
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VideoTabChip(
                        label = if (videos.intro.enabled) "1. Intro · Activo" else "1. Intro (Antes)",
                        selected = selectedTab == 0,
                        accent = StudioColors.AccentCyan,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    VideoTabChip(
                        label = "2. Clips en Canción (${videos.clips.size})",
                        selected = selectedTab == 1,
                        accent = VIDEO_ACCENT,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1.35f)
                    )
                    VideoTabChip(
                        label = if (videos.outro.enabled) "3. Outro · Activo" else "3. Outro (Final)",
                        selected = selectedTab == 2,
                        accent = StudioColors.AccentEmerald,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = StudioColors.BorderSubtle)

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        0 -> CutsceneSlotTab(
                            title = "Cinemática Intro (1 video antes de iniciar la canción)",
                            description = "Se reproduce a pantalla completa antes del diálogo y de '2 · 1 · ¡YA!'. Si quieres añadir MÁS videos durante la canción, usa la pestaña '2. Clips en Canción'.",
                            slot = videos.intro,
                            accent = StudioColors.AccentCyan,
                            clipsCount = videos.clips.size,
                            onGoToClipsTab = { selectedTab = 1 },
                            onImport = { onRequestImport(ImportKind.VideoIntro) },
                            onClear = onClearIntroVideo,
                            onUpdateSettings = onUpdateIntroVideoSettings
                        )

                        1 -> InSongVideoClipsTab(
                            clips = videos.clips,
                            chart = chart,
                            stepRows = stepRows,
                            onRequestImportClip = { kind -> onRequestImport(kind) },
                            onUpdateClip = onUpdateVideoClipSettings,
                            onRemoveClip = onRemoveVideoClip,
                            onAddChartEvent = onAddChartEvent,
                            onRemoveChartEvent = onRemoveChartEvent
                        )

                        else -> CutsceneSlotTab(
                            title = "Cinemática Outro (1 video al finalizar la canción)",
                            description = "Se reproduce automáticamente al terminar todas las notas/pistas, justo antes de mostrar resultados.",
                            slot = videos.outro,
                            accent = StudioColors.AccentEmerald,
                            clipsCount = videos.clips.size,
                            onGoToClipsTab = { selectedTab = 1 },
                            onImport = { onRequestImport(ImportKind.VideoOutro) },
                            onClear = onClearOutroVideo,
                            onUpdateSettings = onUpdateOutroVideoSettings
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoTabChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(33.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else StudioColors.BgCard)
            .border(1.dp, if (selected) accent else StudioColors.BorderSubtle, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) accent else StudioColors.TextMuted,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CutsceneSlotTab(
    title: String,
    description: String,
    slot: VideoSlotSnapshot,
    accent: Color,
    clipsCount: Int,
    onGoToClipsTab: () -> Unit,
    onImport: () -> Unit,
    onClear: () -> Unit,
    onUpdateSettings: (
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) -> Unit
) {
    val hasFile = !slot.filePath.isNullOrBlank()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = VIDEO_ACCENT.copy(alpha = 0.09f),
            border = BorderStroke(1.dp, VIDEO_ACCENT.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "¿Quieres poner varios videos distintos dentro del mod/canción? Agrégalos en 'Clips en Canción' (${clipsCount} guardados).",
                    color = StudioColors.TextPrimary,
                    fontSize = 10.5.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onGoToClipsTab,
                    border = BorderStroke(1.dp, VIDEO_ACCENT),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Ir a Clips (${clipsCount})", color = VIDEO_ACCENT, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioColors.BgCard,
            border = BorderStroke(1.dp, if (slot.enabled && hasFile) accent else StudioColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, color = StudioColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(description, color = StudioColors.TextMuted, fontSize = 11.sp, lineHeight = 14.sp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = StudioColors.BgPanel,
                        border = BorderStroke(1.dp, StudioColors.BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (hasFile) "Archivo: ${slot.fileName ?: "video.mp4"}" else "Ningún .mp4 seleccionado",
                            color = if (hasFile) accent else StudioColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }

                    Button(
                        onClick = onImport,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF06161B)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (hasFile) "Reemplazar este .mp4" else "Importar .mp4",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (hasFile) {
                        OutlinedButton(
                            onClick = onClear,
                            border = BorderStroke(1.dp, StudioColors.AccentCoral.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = StudioColors.AccentCoral, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Quitar", color = StudioColors.AccentCoral, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioColors.BgCard,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Activar esta cinemática al jugar",
                        color = StudioColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = slot.enabled && hasFile,
                        enabled = hasFile,
                        onCheckedChange = {
                            onUpdateSettings(it, slot.skipAllowed, slot.muteAudio, slot.volume, slot.fit16_9)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = accent)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Permitir saltar con el botón 'Saltar video'",
                        color = StudioColors.TextPrimary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = slot.skipAllowed,
                        enabled = hasFile,
                        onCheckedChange = {
                            onUpdateSettings(slot.enabled, it, slot.muteAudio, slot.volume, slot.fit16_9)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Silenciar audio del archivo .mp4",
                        color = StudioColors.TextPrimary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = slot.muteAudio,
                        enabled = hasFile,
                        onCheckedChange = {
                            onUpdateSettings(slot.enabled, slot.skipAllowed, it, slot.volume, slot.fit16_9)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Mantener relación de aspecto (sin deformar en 16:9 / ancho)",
                        color = StudioColors.TextPrimary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = slot.fit16_9,
                        enabled = hasFile,
                        onCheckedChange = {
                            onUpdateSettings(slot.enabled, slot.skipAllowed, slot.muteAudio, slot.volume, it)
                        }
                    )
                }

                if (!slot.muteAudio) {
                    Text(
                        text = "Volumen del video: ${(slot.volume.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        color = StudioColors.TextPrimary,
                        fontSize = 11.5.sp
                    )
                    Slider(
                        value = slot.volume.coerceIn(0f, 1f),
                        enabled = hasFile,
                        onValueChange = {
                            onUpdateSettings(slot.enabled, slot.skipAllowed, slot.muteAudio, it, slot.fit16_9)
                        },
                        valueRange = 0f..1f
                    )
                }
            }
        }
    }
}

@Composable
private fun InSongVideoClipsTab(
    clips: List<VideoClipSnapshot>,
    chart: ChartSnapshot,
    stepRows: List<ChartTimelineRow.StepRow>,
    onRequestImportClip: (ImportKind.VideoClip) -> Unit,
    onUpdateClip: (
        clipId: String,
        name: String,
        defaultLayer: String,
        defaultPauseSong: Boolean,
        defaultMuteAudio: Boolean,
        defaultLoop: Boolean,
        skipAllowed: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) -> Unit,
    onRemoveClip: (clipId: String) -> Unit,
    onAddChartEvent: (timeMs: Double, name: String, value1: String, value2: String) -> Unit,
    onRemoveChartEvent: (index: Int) -> Unit
) {
    var newClipName by remember { mutableStateOf("") }
    var newClipLayer by remember { mutableStateOf("above_stage") }
    var newClipPause by remember { mutableStateOf(false) }
    var newClipMute by remember { mutableStateOf(false) }
    var newClipLoop by remember { mutableStateOf(false) }
    var newClipSkip by remember { mutableStateOf(false) }
    var newClipFit by remember { mutableStateOf(true) }
    var newClipVol by remember { mutableFloatStateOf(1.0f) }
    var stepPickerTargetClip by remember { mutableStateOf<VideoClipSnapshot?>(null) }

    Row(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Panel izquierdo: importar nuevo clip independiente (botón principal siempre visible arriba)
        Surface(
            modifier = Modifier
                .weight(0.44f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(10.dp),
            color = StudioColors.BgCard,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "Agregar Nuevo Clip .mp4",
                    color = VIDEO_ACCENT,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Button(
                    onClick = {
                        onRequestImportClip(
                            ImportKind.VideoClip(
                                clipId = "",
                                clipName = newClipName.trim(),
                                defaultLayer = newClipLayer,
                                defaultPauseSong = newClipPause,
                                defaultMuteAudio = newClipMute,
                                defaultLoop = newClipLoop,
                                skipAllowed = newClipSkip,
                                volume = newClipVol,
                                fit16_9 = newClipFit
                            )
                        )
                        newClipName = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VIDEO_ACCENT, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Importar Nuevo Clip .mp4", fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                }
                Text(
                    text = "Cada .mp4 que importes aquí se suma como un clip distinto (${clips.size} actuales). No reemplaza tu Intro ni clips anteriores.",
                    color = StudioColors.TextMuted,
                    fontSize = 9.5.sp,
                    lineHeight = 12.5.sp
                )

                HorizontalDivider(color = StudioColors.BorderSubtle)

                OutlinedTextField(
                    value = newClipName,
                    onValueChange = { newClipName = it },
                    label = { Text("Nombre antes de importar (opcional)", fontSize = 10.5.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Capa al reproducir:", color = StudioColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("background" to "Fondo", "above_stage" to "Escena", "over_hud" to "HUD").forEach { (k, lbl) ->
                        val sel = newClipLayer == k
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (sel) VIDEO_ACCENT.copy(alpha = 0.22f) else StudioColors.BgPanel)
                                .border(1.dp, if (sel) VIDEO_ACCENT else StudioColors.BorderSubtle, RoundedCornerShape(6.dp))
                                .clickable { newClipLayer = k }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (sel) VIDEO_ACCENT else StudioColors.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                CompactClipSwitch("Pausar canción y notas", newClipPause) { newClipPause = it }
                CompactClipSwitch("Silenciar audio .mp4", newClipMute) { newClipMute = it }
                CompactClipSwitch("Repetir en bucle (loop)", newClipLoop) { newClipLoop = it }
                CompactClipSwitch("Permitir botón Saltar", newClipSkip) { newClipSkip = it }
                CompactClipSwitch("Ajustar proporción 16:9", newClipFit) { newClipFit = it }

                if (!newClipMute) {
                    Text("Volumen: ${(newClipVol * 100f).roundToInt()}%", color = StudioColors.TextPrimary, fontSize = 10.5.sp)
                    Slider(value = newClipVol, onValueChange = { newClipVol = it }, valueRange = 0f..1f)
                }
            }
        }

        // Panel derecho: lista de clips distintos + en qué momento de la canción suena cada uno
        Surface(
            modifier = Modifier
                .weight(0.56f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(10.dp),
            color = StudioColors.BgCard,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Clips Distintos en Canción (${clips.size})",
                    color = StudioColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                if (clips.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(StudioColors.BgDark.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aún no tienes clips dentro de la canción. Pulsa 'Importar Nuevo Clip .mp4' arriba a la izquierda para agregar el primero y luego prográmalo en 0:00 o en cualquier Paso '#'.",
                            color = StudioColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        clips.forEachIndexed { idx, clip ->
                            val scheduledCues = remember(clip, clips, chart.events, stepRows) {
                                collectScheduledCuesForClip(
                                    clip = clip,
                                    allClips = clips,
                                    chartEvents = chart.events,
                                    stepRows = stepRows
                                )
                            }
                            VideoClipCard(
                                indexNumber = idx + 1,
                                clip = clip,
                                scheduledCues = scheduledCues,
                                onReplaceFile = {
                                    onRequestImportClip(
                                        ImportKind.VideoClip(
                                            clipId = clip.id,
                                            clipName = clip.name,
                                            defaultLayer = clip.defaultLayer,
                                            defaultPauseSong = clip.defaultPauseSong,
                                            defaultMuteAudio = clip.defaultMuteAudio,
                                            defaultLoop = clip.defaultLoop,
                                            skipAllowed = clip.skipAllowed,
                                            volume = clip.volume,
                                            fit16_9 = clip.fit16_9
                                        )
                                    )
                                },
                                onUpdateClip = onUpdateClip,
                                onRemoveClip = { onRemoveClip(clip.id) },
                                onScheduleAtZero = {
                                    onAddChartEvent(
                                        0.0,
                                        "Play Video",
                                        clip.id,
                                        buildPlayVideoEventValue2(clip)
                                    )
                                },
                                onOpenStepPicker = { stepPickerTargetClip = clip },
                                onRemoveCue = onRemoveChartEvent
                            )
                        }
                    }
                }
            }
        }
    }

    val targetClip = stepPickerTargetClip
    if (targetClip != null) {
        ScheduleClipStepPickerDialog(
            clip = targetClip,
            stepRows = stepRows,
            onScheduleAtTimeMs = { targetMs ->
                onAddChartEvent(
                    targetMs,
                    "Play Video",
                    targetClip.id,
                    buildPlayVideoEventValue2(targetClip)
                )
            },
            onDismiss = { stepPickerTargetClip = null }
        )
    }
}

@Composable
private fun CompactClipSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = StudioColors.TextPrimary, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun VideoClipCard(
    indexNumber: Int,
    clip: VideoClipSnapshot,
    scheduledCues: List<ScheduledVideoCueInfo>,
    onReplaceFile: () -> Unit,
    onUpdateClip: (
        clipId: String,
        name: String,
        defaultLayer: String,
        defaultPauseSong: Boolean,
        defaultMuteAudio: Boolean,
        defaultLoop: Boolean,
        skipAllowed: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) -> Unit,
    onRemoveClip: () -> Unit,
    onScheduleAtZero: () -> Unit,
    onOpenStepPicker: () -> Unit,
    onRemoveCue: (chartEventIndex: Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = StudioColors.BgPanel,
        border = BorderStroke(1.dp, if (scheduledCues.isNotEmpty()) VIDEO_ACCENT.copy(alpha = 0.55f) else StudioColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Clip #$indexNumber: ${clip.name.ifBlank { clip.id }}",
                        color = StudioColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "ID: \"${clip.id}\" · Archivo: ${clip.fileName ?: "archivo.mp4"}",
                        color = VIDEO_ACCENT,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = onReplaceFile,
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                        modifier = Modifier.height(27.dp)
                    ) {
                        Text("Reemplazar", fontSize = 9.5.sp)
                    }
                    IconButton(onClick = onRemoveClip, modifier = Modifier.size(27.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, "Eliminar", tint = StudioColors.AccentCoral, modifier = Modifier.size(15.dp))
                    }
                }
            }

            // Programación rápida de este clip en 0:00 o cualquier Paso '#'
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                OutlinedButton(
                    onClick = onScheduleAtZero,
                    border = BorderStroke(1.dp, StudioColors.AccentAmber.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f).height(27.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = StudioColors.AccentAmber, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("+ En 0:00", fontSize = 9.5.sp, color = StudioColors.AccentAmber, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenStepPicker,
                    border = BorderStroke(1.dp, StudioColors.AccentCyan.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1.25f).height(27.dp)
                ) {
                    Icon(Icons.Rounded.Schedule, null, tint = StudioColors.AccentCyan, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("+ En Paso #...", fontSize = 9.5.sp, color = StudioColors.AccentCyan, fontWeight = FontWeight.Bold)
                }
            }

            if (scheduledCues.isEmpty()) {
                Text(
                    text = "Sin programar en el chart (usa '+ En 0:00' o '+ En Paso #...' para colocarlo).",
                    color = StudioColors.TextMuted,
                    fontSize = 9.5.sp
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Suena en:",
                        color = StudioColors.AccentEmerald,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    scheduledCues.forEach { cue ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(StudioColors.AccentEmerald.copy(alpha = 0.14f))
                                .border(1.dp, StudioColors.AccentEmerald.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = cue.label,
                                color = StudioColors.TextPrimary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Quitar evento",
                                tint = StudioColors.AccentCoral,
                                modifier = Modifier
                                    .size(12.dp)
                                    .clickable { onRemoveCue(cue.chartEventIndex) }
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("background" to "Fondo", "above_stage" to "Sobre Escena", "over_hud" to "Sobre HUD").forEach { (k, lbl) ->
                    val sel = clip.defaultLayer == k
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) VIDEO_ACCENT.copy(alpha = 0.22f) else StudioColors.BgCard)
                            .border(1.dp, if (sel) VIDEO_ACCENT else StudioColors.BorderSubtle, RoundedCornerShape(6.dp))
                            .clickable {
                                onUpdateClip(
                                    clip.id,
                                    clip.name,
                                    k,
                                    clip.defaultPauseSong,
                                    clip.defaultMuteAudio,
                                    clip.defaultLoop,
                                    clip.skipAllowed,
                                    clip.volume,
                                    clip.fit16_9
                                )
                            }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(lbl, color = if (sel) VIDEO_ACCENT else StudioColors.TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                ClipToggleChip("Pausa", clip.defaultPauseSong, StudioColors.AccentAmber, Modifier.weight(1f)) {
                    onUpdateClip(clip.id, clip.name, clip.defaultLayer, !clip.defaultPauseSong, clip.defaultMuteAudio, clip.defaultLoop, clip.skipAllowed, clip.volume, clip.fit16_9)
                }
                ClipToggleChip("Mute", clip.defaultMuteAudio, StudioColors.AccentCoral, Modifier.weight(1f)) {
                    onUpdateClip(clip.id, clip.name, clip.defaultLayer, clip.defaultPauseSong, !clip.defaultMuteAudio, clip.defaultLoop, clip.skipAllowed, clip.volume, clip.fit16_9)
                }
                ClipToggleChip("Loop", clip.defaultLoop, StudioColors.AccentPurple, Modifier.weight(1f)) {
                    onUpdateClip(clip.id, clip.name, clip.defaultLayer, clip.defaultPauseSong, clip.defaultMuteAudio, !clip.defaultLoop, clip.skipAllowed, clip.volume, clip.fit16_9)
                }
                ClipToggleChip("Saltar", clip.skipAllowed, StudioColors.AccentEmerald, Modifier.weight(1f)) {
                    onUpdateClip(clip.id, clip.name, clip.defaultLayer, clip.defaultPauseSong, clip.defaultMuteAudio, clip.defaultLoop, !clip.skipAllowed, clip.volume, clip.fit16_9)
                }
                ClipToggleChip("16:9", clip.fit16_9, StudioColors.AccentCyan, Modifier.weight(1f)) {
                    onUpdateClip(clip.id, clip.name, clip.defaultLayer, clip.defaultPauseSong, clip.defaultMuteAudio, clip.defaultLoop, clip.skipAllowed, clip.volume, !clip.fit16_9)
                }
            }
        }
    }
}

@Composable
private fun ClipToggleChip(
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else StudioColors.BgCard)
            .border(1.dp, if (active) accent else StudioColors.BorderSubtle, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) accent else StudioColors.TextMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
