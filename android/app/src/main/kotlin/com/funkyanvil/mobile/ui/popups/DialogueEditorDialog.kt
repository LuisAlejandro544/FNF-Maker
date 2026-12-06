// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/DialogueEditorDialog.kt
// Propósito: Ventana emergente modal para configurar el diálogo opcional previo a la canción.
// Permite activar/desactivar el diálogo, importar archivos de Psych Engine (.json), V-Slice (.json)
// o Codename Engine (.xml), exportar en formato compatible, y crear/editar/reordenar líneas
// de diálogo manualmente con lado de cámara, estilo de caja y personaje vinculado.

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.funkyanvil.mobile.DialogueConfigSnapshot
import com.funkyanvil.mobile.DialogueLineSnapshot
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlin.math.roundToInt

private data class SideChipOption(val key: String, val label: String, val accent: Color)
private data class BoxStateOption(val key: String, val label: String, val accent: Color)

private val SIDE_OPTIONS = listOf(
    SideChipOption("left", "Izquierda · Rival", StudioColors.AccentCoral),
    SideChipOption("center", "Centro · Cabina", StudioColors.AccentAmber),
    SideChipOption("right", "Derecha · Jugador", StudioColors.AccentEmerald)
)

private val BOX_STATE_OPTIONS = listOf(
    BoxStateOption("normal", "Normal", StudioColors.AccentCyan),
    BoxStateOption("angry", "Enojado", StudioColors.AccentCoral),
    BoxStateOption("thought", "Pensando", Color(0xFF38BDF8)),
    BoxStateOption("shouting", "Gritando", StudioColors.AccentAmber)
)

@Composable
fun DialogueEditorDialog(
    dialogue: DialogueConfigSnapshot,
    entities: List<StageEntitySnapshot>,
    onSetDialogueSettings: (enabled: Boolean, skipAllowed: Boolean, boxStyle: String) -> Unit,
    onUpsertLine: (
        index: Int,
        speaker: String,
        displayName: String,
        side: String,
        text: String,
        expression: String,
        boxState: String,
        speed: Float,
        sound: String,
        portraitEntityId: String
    ) -> Unit,
    onRemoveLine: (index: Int) -> Unit,
    onMoveLine: (fromIndex: Int, toIndex: Int) -> Unit,
    onClearDialogue: () -> Unit,
    onRemovePortrait: (portraitId: String) -> Unit,
    onRequestImportDialogue: (ImportKind) -> Unit,
    onRequestExportDialogue: () -> Unit,
    onDismiss: () -> Unit
) {
    var portraitsDialogOpen by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableIntStateOf(-1) }
    var speaker by remember { mutableStateOf("opponent_main") }
    var displayName by remember { mutableStateOf("") }
    var side by remember { mutableStateOf("left") }
    var boxState by remember { mutableStateOf("normal") }
    var expression by remember { mutableStateOf("normal") }
    var speed by remember { mutableFloatStateOf(0.045f) }
    var sound by remember { mutableStateOf("") }
    var portraitEntityId by remember { mutableStateOf("") }
    var lineText by remember { mutableStateOf("") }

    fun loadLineIntoForm(line: DialogueLineSnapshot) {
        editingIndex = line.index
        speaker = line.speaker
        displayName = line.displayName
        side = line.side.ifBlank { "left" }
        boxState = line.boxState.ifBlank { "normal" }
        expression = line.expression.ifBlank { "normal" }
        speed = line.speed.coerceIn(0.01f, 0.18f)
        sound = line.sound
        portraitEntityId = line.portraitEntityId.orEmpty()
        lineText = line.text
    }

    fun resetFormForNewLine() {
        editingIndex = -1
        lineText = ""
        expression = "normal"
        boxState = "normal"
        if (dialogue.lines.isNotEmpty()) {
            val lastSide = dialogue.lines.last().side
            side = if (lastSide == "left") "right" else "left"
            speaker = if (side == "right") "bf" else "opponent_main"
            displayName = if (side == "right") "Jugador" else "Rival"
        }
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
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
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
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = null,
                        tint = StudioColors.AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Diálogos Previos a la Canción (Opcional)",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Compatible con Psych (.json/.txt), V-Slice (conversations/speakers .json) y Codename (.xml). Si está desactivado, la canción inicia directo.",
                            color = StudioColors.TextMuted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    dialogue.sourceFormat?.takeIf { it.isNotBlank() }?.let { fmt ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = StudioColors.AccentCyan.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, StudioColors.AccentCyan.copy(alpha = 0.45f)),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = fmt.uppercase(),
                                color = StudioColors.AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted)
                    }
                }

                // Barra de configuración rápida y acciones
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.BgCard,
                    border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable {
                                onSetDialogueSettings(!dialogue.enabled, dialogue.skipAllowed, dialogue.boxStyle)
                            }
                        ) {
                            Switch(
                                checked = dialogue.enabled,
                                onCheckedChange = {
                                    onSetDialogueSettings(it, dialogue.skipAllowed, dialogue.boxStyle)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = StudioColors.AccentEmerald)
                            )
                            Text(
                                text = "Activar diálogo",
                                color = if (dialogue.enabled) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable {
                                onSetDialogueSettings(dialogue.enabled, !dialogue.skipAllowed, dialogue.boxStyle)
                            }
                        ) {
                            Switch(
                                checked = dialogue.skipAllowed,
                                onCheckedChange = {
                                    onSetDialogueSettings(dialogue.enabled, it, dialogue.boxStyle)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = StudioColors.AccentCyan)
                            )
                            Text(
                                text = "Botón Saltar",
                                color = StudioColors.TextPrimary,
                                fontSize = 11.sp
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        Button(
                            onClick = { onRequestImportDialogue(ImportKind.Dialogue) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioColors.AccentCyan,
                                contentColor = Color(0xFF1F0C00)
                            ),
                            modifier = Modifier.height(31.dp)
                        ) {
                            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Importar .json/.xml/.txt", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }

                        OutlinedButton(
                            onClick = { portraitsDialogOpen = true },
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, StudioColors.AccentEmerald.copy(alpha = 0.55f)),
                            modifier = Modifier.height(31.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Face,
                                null,
                                tint = StudioColors.AccentEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Retratos (${dialogue.portraits.size})",
                                color = StudioColors.AccentEmerald,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        OutlinedButton(
                            onClick = onRequestExportDialogue,
                            enabled = dialogue.lines.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                            modifier = Modifier.height(31.dp)
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Exportar", fontSize = 10.5.sp, maxLines = 1, softWrap = false)
                        }

                        OutlinedButton(
                            onClick = {
                                editingIndex = -1
                                resetFormForNewLine()
                                onClearDialogue()
                            },
                            enabled = dialogue.lines.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, StudioColors.AccentCoral.copy(alpha = 0.55f)),
                            modifier = Modifier.height(31.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                null,
                                tint = StudioColors.AccentCoral,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("Limpiar", color = StudioColors.AccentCoral, fontSize = 10.5.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }

                // Cuerpo dividido en 2 paneles: Lista de líneas + Formulario de línea
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Panel izquierdo: Lista de líneas
                    Surface(
                        modifier = Modifier
                            .weight(0.47f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgCard,
                        border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Líneas (${dialogue.lines.size})",
                                        color = StudioColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    dialogue.sourceName?.takeIf { it.isNotBlank() }?.let { src ->
                                        Text(
                                            text = "Origen: $src",
                                            color = StudioColors.TextMuted,
                                            fontSize = 9.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { resetFormForNewLine() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Nueva línea", fontSize = 10.sp)
                                }
                            }
                            Spacer(Modifier.height(6.dp))

                            if (dialogue.lines.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .background(StudioColors.BgDark.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                        .padding(14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Sin líneas de diálogo",
                                            color = StudioColors.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Importa dialogue.json/.txt (Psych), conversations/*.json o speakers/*.json (V-Slice), dialogue.xml (Codename) o redacta líneas manualmente en el panel derecho.",
                                            color = StudioColors.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    dialogue.lines.forEachIndexed { idx, line ->
                                        val isEditing = editingIndex == line.index
                                        val sideMeta = SIDE_OPTIONS.firstOrNull { it.key == line.side }
                                            ?: SIDE_OPTIONS.first()
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { loadLineIntoForm(line) },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isEditing) sideMeta.accent.copy(alpha = 0.14f) else StudioColors.BgPanel,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isEditing) sideMeta.accent else StudioColors.BorderSubtle
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "#${idx + 1}",
                                                        color = StudioColors.TextMuted,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = line.displayName.ifBlank { line.speaker.ifBlank { "Personaje" } },
                                                        color = sideMeta.accent,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = "${sideMeta.key.uppercase()} · ${line.boxState}",
                                                        color = StudioColors.TextMuted,
                                                        fontSize = 9.5.sp
                                                    )
                                                }
                                                Text(
                                                    text = line.text,
                                                    color = StudioColors.TextPrimary,
                                                    fontSize = 11.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    IconButton(
                                                        onClick = { onMoveLine(idx, idx - 1) },
                                                        enabled = idx > 0,
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.ArrowUpward, "Subir", modifier = Modifier.size(14.dp))
                                                    }
                                                    IconButton(
                                                        onClick = { onMoveLine(idx, idx + 1) },
                                                        enabled = idx < dialogue.lines.lastIndex,
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.ArrowDownward, "Bajar", modifier = Modifier.size(14.dp))
                                                    }
                                                    IconButton(
                                                        onClick = { loadLineIntoForm(line) },
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Edit,
                                                            "Editar",
                                                            tint = StudioColors.AccentCyan,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            if (editingIndex == line.index) {
                                                                editingIndex = -1
                                                            }
                                                            onRemoveLine(line.index)
                                                        },
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.DeleteOutline,
                                                            "Eliminar",
                                                            tint = StudioColors.AccentCoral,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Panel derecho: Editor de línea
                    Surface(
                        modifier = Modifier
                            .weight(0.53f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgCard,
                        border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (editingIndex >= 0) {
                                        "Editando línea #${editingIndex + 1}"
                                    } else {
                                        "Añadir nueva línea"
                                    },
                                    color = StudioColors.AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                if (editingIndex >= 0) {
                                    OutlinedButton(
                                        onClick = { resetFormForNewLine() },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(26.dp)
                                    ) {
                                        Text("Cancelar", fontSize = 10.sp)
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = displayName,
                                    onValueChange = { displayName = it },
                                    label = { Text("Nombre visible", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = speaker,
                                    onValueChange = { speaker = it },
                                    label = { Text("ID Personaje", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text("Lado y enfoque de cámara:", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                                SIDE_OPTIONS.forEach { opt ->
                                    val sel = side == opt.key
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(29.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (sel) opt.accent.copy(alpha = 0.22f) else StudioColors.BgPanel)
                                            .border(
                                                1.dp,
                                                if (sel) opt.accent else StudioColors.BorderSubtle,
                                                RoundedCornerShape(7.dp)
                                            )
                                            .clickable { side = opt.key },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = opt.label,
                                            color = if (sel) opt.accent else StudioColors.TextMuted,
                                            fontSize = 9.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            Text("Estilo de caja (boxState):", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                                BOX_STATE_OPTIONS.forEach { opt ->
                                    val sel = boxState == opt.key
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (sel) opt.accent.copy(alpha = 0.22f) else StudioColors.BgPanel)
                                            .border(
                                                1.dp,
                                                if (sel) opt.accent else StudioColors.BorderSubtle,
                                                RoundedCornerShape(7.dp)
                                            )
                                            .clickable { boxState = opt.key },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = opt.label,
                                            color = if (sel) opt.accent else StudioColors.TextMuted,
                                            fontSize = 9.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            if (dialogue.portraits.isNotEmpty()) {
                                Text("Retrato de diálogo (Psych / V-Slice / Codename):", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    dialogue.portraits.forEach { prt ->
                                        val sel = portraitEntityId.equals(prt.id, ignoreCase = true) ||
                                            (portraitEntityId.isBlank() && speaker.equals(prt.id, ignoreCase = true))
                                        Box(
                                            modifier = Modifier
                                                .height(26.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(if (sel) StudioColors.AccentCyan.copy(alpha = 0.22f) else StudioColors.BgPanel)
                                                .border(
                                                    1.dp,
                                                    if (sel) StudioColors.AccentCyan else StudioColors.BorderSubtle,
                                                    RoundedCornerShape(7.dp)
                                                )
                                                .clickable {
                                                    portraitEntityId = prt.id
                                                    speaker = prt.id
                                                    if (displayName.isBlank()) {
                                                        displayName = prt.displayName.ifBlank { prt.id }
                                                    }
                                                    side = prt.side.ifBlank { side }
                                                }
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = prt.displayName.ifBlank { prt.id },
                                                color = if (sel) StudioColors.AccentCyan else StudioColors.TextMuted,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }

                            if (entities.isNotEmpty()) {
                                Text("Ícono / entidad del escenario:", color = StudioColors.TextMuted, fontSize = 10.5.sp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    val autoSel = portraitEntityId.isBlank()
                                    Box(
                                        modifier = Modifier
                                            .height(26.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (autoSel) StudioColors.AccentCyan.copy(alpha = 0.2f) else StudioColors.BgPanel)
                                            .border(
                                                1.dp,
                                                if (autoSel) StudioColors.AccentCyan else StudioColors.BorderSubtle,
                                                RoundedCornerShape(7.dp)
                                            )
                                            .clickable { portraitEntityId = "" }
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Auto (por lado)",
                                            color = if (autoSel) StudioColors.AccentCyan else StudioColors.TextMuted,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    entities.filter { it.role != "background" }.forEach { ent ->
                                        val sel = portraitEntityId == ent.id
                                        Box(
                                            modifier = Modifier
                                                .height(26.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(if (sel) StudioColors.AccentEmerald.copy(alpha = 0.2f) else StudioColors.BgPanel)
                                                .border(
                                                    1.dp,
                                                    if (sel) StudioColors.AccentEmerald else StudioColors.BorderSubtle,
                                                    RoundedCornerShape(7.dp)
                                                )
                                                .clickable { portraitEntityId = ent.id }
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = ent.displayName.ifBlank { ent.id },
                                                color = if (sel) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = expression,
                                    onValueChange = { expression = it },
                                    label = { Text("Expresión", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.42f)
                                )
                                Column(modifier = Modifier.weight(0.58f)) {
                                    Text(
                                        text = "Velocidad texto: ${(speed * 1000f).roundToInt()} ms/letra",
                                        color = StudioColors.TextMuted,
                                        fontSize = 10.sp
                                    )
                                    Slider(
                                        value = speed.coerceIn(0.015f, 0.12f),
                                        onValueChange = { speed = it },
                                        valueRange = 0.015f..0.12f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = StudioColors.AccentCyan,
                                            activeTrackColor = StudioColors.AccentCyan
                                        ),
                                        modifier = Modifier.height(28.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = lineText,
                                onValueChange = { lineText = it },
                                label = { Text("Texto del diálogo", fontSize = 11.sp) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )

                            HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.5f))

                            Button(
                                onClick = {
                                    val cleanText = lineText.trim()
                                    if (cleanText.isNotEmpty()) {
                                        onUpsertLine(
                                            editingIndex,
                                            speaker.trim(),
                                            displayName.trim(),
                                            side,
                                            cleanText,
                                            expression.trim().ifBlank { "normal" },
                                            boxState,
                                            speed,
                                            sound.trim(),
                                            portraitEntityId.trim()
                                        )
                                        if (editingIndex < 0) {
                                            resetFormForNewLine()
                                        } else {
                                            editingIndex = -1
                                            lineText = ""
                                        }
                                    }
                                },
                                enabled = lineText.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioColors.AccentEmerald,
                                    contentColor = Color(0xFF042014)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (editingIndex >= 0) "Guardar cambios en línea" else "Añadir línea al diálogo",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (portraitsDialogOpen) {
        DialoguePortraitsDialog(
            portraits = dialogue.portraits,
            entities = entities,
            onRequestImport = onRequestImportDialogue,
            onRemovePortrait = onRemovePortrait,
            onDismiss = { portraitsDialogOpen = false }
        )
    }
}
