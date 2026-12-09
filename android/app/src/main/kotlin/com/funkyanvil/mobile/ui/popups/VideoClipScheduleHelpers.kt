// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/VideoClipScheduleHelpers.kt
// Propósito: Helpers modulares y diálogo selector de Sección / Paso `#` para programar
// múltiples clips `.mp4` distintos directamente desde `VideoCutscenesDialog`, replicando
// la lógica de resolución de ID/nombre de `pulse_core::project::video::find_clip`.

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.funkyanvil.mobile.ChartEventSnapshot
import com.funkyanvil.mobile.VideoClipSnapshot
import com.funkyanvil.mobile.ui.screens.chart.ChartTimelineRow
import com.funkyanvil.mobile.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.abs

private val SCHEDULE_VIDEO_ACCENT = Color(0xFFEC4899)

internal data class ScheduledVideoCueInfo(
    val chartEventIndex: Int,
    val timeMs: Double,
    val label: String
)

internal fun isPlayVideoEventName(name: String): Boolean {
    return when (name.trim().lowercase(Locale.US)) {
        "play video", "playvideo", "play mp4", "video" -> true
        else -> false
    }
}

internal fun buildPlayVideoEventValue2(clip: VideoClipSnapshot): String {
    return listOf(
        "layer=${clip.defaultLayer}",
        "pause=${if (clip.defaultPauseSong) 1 else 0}",
        "mute=${if (clip.defaultMuteAudio) 1 else 0}",
        "loop=${if (clip.defaultLoop) 1 else 0}",
        "skip=${if (clip.skipAllowed) 1 else 0}",
        "fit=${if (clip.fit16_9) 1 else 0}",
        String.format(Locale.US, "vol=%.2f", clip.volume.coerceIn(0f, 1f))
    ).joinToString(";")
}

internal fun resolveClipForPlayVideoValue1(
    clips: List<VideoClipSnapshot>,
    query: String
): VideoClipSnapshot? {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return null
    clips.firstOrNull { it.id == trimmed }?.let { return it }
    val lower = trimmed.lowercase(Locale.US)
    clips.firstOrNull { it.id.lowercase(Locale.US) == lower }?.let { return it }
    clips.firstOrNull { it.name.lowercase(Locale.US) == lower }?.let { return it }
    return clips.firstOrNull { clip ->
        val fileName = clip.fileName?.lowercase(Locale.US)
        val stem = fileName?.substringBeforeLast('.')
        fileName == lower || stem == lower
    }
}

internal fun formatCueTimeLabel(timeMs: Double): String {
    val safeMs = timeMs.coerceAtLeast(0.0)
    val totalSec = safeMs / 1000.0
    val mins = (totalSec / 60.0).toInt()
    val remSec = totalSec - mins * 60.0
    return if (mins > 0) {
        String.format(Locale.US, "%d:%04.1f", mins, remSec)
    } else {
        String.format(Locale.US, "%.1fs", remSec)
    }
}

internal fun collectScheduledCuesForClip(
    clip: VideoClipSnapshot,
    allClips: List<VideoClipSnapshot>,
    chartEvents: List<ChartEventSnapshot>,
    stepRows: List<ChartTimelineRow.StepRow>
): List<ScheduledVideoCueInfo> {
    val out = ArrayList<ScheduledVideoCueInfo>()
    chartEvents.forEachIndexed { idx, ev ->
        if (!isPlayVideoEventName(ev.name)) return@forEachIndexed
        val matched = resolveClipForPlayVideoValue1(allClips, ev.value1)
        if (matched?.id != clip.id) return@forEachIndexed

        val label = if (ev.timeMs <= 5.0) {
            "0:00 (¡YA!)"
        } else {
            val matchingStep = stepRows.minByOrNull { abs(it.stepTimeMs - ev.timeMs) }
                ?.takeIf { abs(it.stepTimeMs - ev.timeMs) <= it.stepMs.coerceAtLeast(20.0) * 0.55 }
            if (matchingStep != null) {
                "Sec.${matchingStep.section.index + 1} · #${matchingStep.stepInSec} (${formatCueTimeLabel(ev.timeMs)})"
            } else {
                formatCueTimeLabel(ev.timeMs)
            }
        }
        out.add(ScheduledVideoCueInfo(chartEventIndex = idx, timeMs = ev.timeMs, label = label))
    }
    return out
}

@Composable
internal fun ScheduleClipStepPickerDialog(
    clip: VideoClipSnapshot,
    stepRows: List<ChartTimelineRow.StepRow>,
    onScheduleAtTimeMs: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    val sectionGroups = remember(stepRows) {
        stepRows.groupBy { it.section.index }.toSortedMap()
    }
    val sectionKeys = remember(sectionGroups) { sectionGroups.keys.toList() }
    var selectedSectionIdx by remember(sectionKeys) {
        mutableIntStateOf(sectionKeys.firstOrNull() ?: 0)
    }
    val activeSteps = sectionGroups[selectedSectionIdx].orEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .heightIn(max = 460.dp)
                .padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, SCHEDULE_VIDEO_ACCENT.copy(alpha = 0.65f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Schedule, null, tint = SCHEDULE_VIDEO_ACCENT, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Programar '${clip.name.ifBlank { clip.id }}'",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Elige en qué Sección y Paso '#' debe empezar a reproducirse este video .mp4.",
                            color = StudioColors.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted)
                    }
                }

                Button(
                    onClick = {
                        onScheduleAtTimeMs(0.0)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentAmber,
                        contentColor = Color(0xFF1A1204)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Programar al inicio exacto 0:00 (después de '¡YA!')", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                HorizontalDivider(color = StudioColors.BorderSubtle)

                if (sectionKeys.isEmpty()) {
                    Text(
                        text = "Este chart aún no tiene secciones ni pasos. Usa el botón de arriba (0:00) o agrega secciones en el Chart.",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp
                    )
                } else {
                    Text(
                        text = "1. Elige la Sección:",
                        color = StudioColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        sectionKeys.forEach { secIdx ->
                            val selected = secIdx == selectedSectionIdx
                            val firstStepMs = sectionGroups[secIdx]?.firstOrNull()?.stepTimeMs ?: 0.0
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (selected) StudioColors.AccentCyan.copy(alpha = 0.22f) else StudioColors.BgCard)
                                    .border(
                                        1.dp,
                                        if (selected) StudioColors.AccentCyan else StudioColors.BorderSubtle,
                                        RoundedCornerShape(7.dp)
                                    )
                                    .clickable { selectedSectionIdx = secIdx }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Sec. ${secIdx + 1} (${formatCueTimeLabel(firstStepMs)})",
                                    color = if (selected) StudioColors.AccentCyan else StudioColors.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Text(
                        text = "2. Toca el Paso '#' donde entra este clip:",
                        color = StudioColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeSteps.chunked(4).forEach { rowChunk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowChunk.forEach { step ->
                                    OutlinedButton(
                                        onClick = {
                                            onScheduleAtTimeMs(step.stepTimeMs)
                                            onDismiss()
                                        },
                                        border = BorderStroke(1.dp, SCHEDULE_VIDEO_ACCENT.copy(alpha = 0.5f)),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                    ) {
                                        Text(
                                            text = "#${step.stepInSec} · ${formatCueTimeLabel(step.stepTimeMs)}",
                                            color = StudioColors.TextPrimary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                repeat(4 - rowChunk.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
