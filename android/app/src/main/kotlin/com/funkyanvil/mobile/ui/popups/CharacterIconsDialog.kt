// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/CharacterIconsDialog.kt
// Propósito: Ventana emergente modal para asignar los íconos normal y perdiendo (<20% vida)
// de las entidades del escenario (Jugador y Enemigo), importar marcos de barra de vida en
// PNG/WebP/SVG con ajuste proporcional e insets automáticos, y configurar los colores de
// la barra de vida globales o por personaje.

package com.funkyanvil.mobile.ui.popups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.HealthBarConfigSnapshot
import com.funkyanvil.mobile.IconSheetSliceResult
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlin.math.min
import kotlin.math.roundToInt

private val OPPONENT_COLOR_PRESETS = listOf("#E11D48", "#AF66CE", "#F97316", "#3B82F6", "#FACC15")
private val PLAYER_COLOR_PRESETS = listOf("#22C55E", "#31B0D1", "#10B981", "#EC4899", "#F59E0B")

private fun parseHexColorSafe(raw: String?, fallback: Color): Color {
    val clean = raw?.trim()?.removePrefix("#").orEmpty()
    if (clean.length != 6 && clean.length != 8) return fallback
    return try {
        val parsed = clean.toLong(16)
        if (clean.length == 6) {
            Color((0xFF000000L or parsed).toInt())
        } else {
            Color(parsed.toInt())
        }
    } catch (_: Throwable) {
        fallback
    }
}

@Composable
fun CharacterIconsDialog(
    entities: List<StageEntitySnapshot>,
    healthBarSvgPath: String?,
    healthBarConfig: HealthBarConfigSnapshot = HealthBarConfigSnapshot(),
    healthBarBitmap: ImageBitmap?,
    entityNormalIcons: Map<String, ImageBitmap>,
    entityLosingIcons: Map<String, ImageBitmap>,
    entityWinningIcons: Map<String, ImageBitmap> = emptyMap(),
    defaultPlayerNormal: ImageBitmap?,
    defaultPlayerLosing: ImageBitmap?,
    defaultOpponentNormal: ImageBitmap?,
    defaultOpponentLosing: ImageBitmap?,
    stagedIconSheetImageName: String? = null,
    stagedIconSheetXmlName: String? = null,
    hasStagedIconSheetImage: Boolean = false,
    iconSheetSliceResult: IconSheetSliceResult? = null,
    iconSheetPreviewBitmaps: Map<String, ImageBitmap> = emptyMap(),
    isSlicingIconSheet: Boolean = false,
    onRequestImport: (ImportKind) -> Unit,
    onSliceIconSheet: (cols: Int, rows: Int) -> Unit = { _, _ -> },
    onAssignSlicedIcon: (entityId: String, slot: Int, filePath: String) -> Unit = { _, _, _ -> },
    onClearIconSheet: () -> Unit = {},
    onClearEntityIcons: (entityId: String) -> Unit,
    onRestoreDefaultHealthBar: () -> Unit,
    onSetHealthBarColorOverrides: (opponentHex: String, playerHex: String) -> Unit = { _, _ -> },
    onSetEntityHealthBarColor: (entityId: String, colorHex: String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val iconEntities = entities.filter { it.role == "player" || it.role == "opponent" }
        .ifEmpty { entities.take(2) }

    var oppHexInput by remember(healthBarConfig.opponentOverrideHex, healthBarConfig.opponentColorHex) {
        mutableStateOf(healthBarConfig.opponentOverrideHex ?: healthBarConfig.opponentColorHex)
    }
    var plrHexInput by remember(healthBarConfig.playerOverrideHex, healthBarConfig.playerColorHex) {
        mutableStateOf(healthBarConfig.playerOverrideHex ?: healthBarConfig.playerColorHex)
    }

    val oppPreviewColor = parseHexColorSafe(healthBarConfig.opponentColorHex, Color(0xFFE11D48))
    val plrPreviewColor = parseHexColorSafe(healthBarConfig.playerColorHex, Color(0xFF22C55E))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(min = 320.dp, max = 640.dp)
                .padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Face,
                        contentDescription = null,
                        tint = StudioColors.AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Íconos de Personajes y Barra de Vida (.PNG / .XML / .SVG)",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Soporta hojas iconGrid .PNG + .XML opcional, ícono bonus Ganando (>80%) y marcos healthBar",
                            color = StudioColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted)
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                // Sección de barra de vida PNG/WebP/SVG + Colores Rival / Jugador
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.BgCard,
                    border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Favorite, null, tint = StudioColors.AccentCoral, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (healthBarConfig.hasCustomFrame || healthBarSvgPath != null) {
                                        val labelName = healthBarConfig.customFrameName
                                            ?: healthBarSvgPath?.substringAfterLast('/')
                                            ?: "Personalizada"
                                        val kindTag = if (healthBarConfig.isRaster) "Imagen Raster" else "Vector SVG"
                                        "Barra personalizada ($kindTag): $labelName"
                                    } else {
                                        "Marco de Barra de Vida (Original Vector)"
                                    },
                                    color = StudioColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onRestoreDefaultHealthBar,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Original", fontSize = 11.sp)
                                }
                                Button(
                                    onClick = { onRequestImport(ImportKind.HealthBarFile) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StudioColors.AccentCyan,
                                        contentColor = Color(0xFF041C24)
                                    ),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Subir .png / .svg", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Vista previa proporcional respetando el aspect ratio e insets del marco
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .background(StudioColors.BgDark, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .height(38.dp)
                            ) {
                                val insetL = (healthBarConfig.fillInsets.getOrNull(0) ?: 0.014f).coerceIn(0f, 0.45f)
                                val insetT = (healthBarConfig.fillInsets.getOrNull(1) ?: 0.22f).coerceIn(0f, 0.45f)
                                val insetR = (healthBarConfig.fillInsets.getOrNull(2) ?: 0.014f).coerceIn(0f, 0.45f)
                                val insetB = (healthBarConfig.fillInsets.getOrNull(3) ?: 0.22f).coerceIn(0f, 0.45f)

                                if (healthBarBitmap != null) {
                                    val aspect = (healthBarBitmap.width.toFloat() / healthBarBitmap.height.coerceAtLeast(1).toFloat())
                                        .coerceIn(2f, 40f)
                                    val maxW = size.width
                                    val maxH = size.height
                                    var frameW = maxW
                                    var frameH = frameW / aspect
                                    if (frameH > maxH) {
                                        frameH = maxH
                                        frameW = frameH * aspect
                                    }
                                    val frameLeft = (size.width - frameW) * 0.5f
                                    val frameTop = (size.height - frameH) * 0.5f
                                    val barLeft = frameLeft + frameW * insetL
                                    val barTop = frameTop + frameH * insetT
                                    val barW = (frameW * (1f - insetL - insetR)).coerceAtLeast(8f)
                                    val barH = (frameH * (1f - insetT - insetB)).coerceAtLeast(4f)

                                    drawRect(oppPreviewColor, Offset(barLeft, barTop), Size(barW * 0.5f, barH))
                                    drawRect(plrPreviewColor, Offset(barLeft + barW * 0.5f, barTop), Size(barW * 0.5f, barH))
                                    drawImage(
                                        image = healthBarBitmap,
                                        dstOffset = IntOffset(frameLeft.roundToInt(), frameTop.roundToInt()),
                                        dstSize = IntSize(frameW.roundToInt().coerceAtLeast(4), frameH.roundToInt().coerceAtLeast(4)),
                                        filterQuality = FilterQuality.High
                                    )
                                } else {
                                    val barW = size.width * 0.9f
                                    val barH = min(size.height * 0.48f, 16.dp.toPx())
                                    val barLeft = (size.width - barW) * 0.5f
                                    val barTop = (size.height - barH) * 0.5f
                                    drawRect(oppPreviewColor, Offset(barLeft, barTop), Size(barW * 0.5f, barH))
                                    drawRect(plrPreviewColor, Offset(barLeft + barW * 0.5f, barTop), Size(barW * 0.5f, barH))
                                    drawRect(Color.Black, Offset(barLeft, barTop), Size(barW, barH), style = Stroke(width = 2.5.dp.toPx()))
                                }
                            }
                        }

                        HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.ColorLens, null, tint = StudioColors.AccentCyan, modifier = Modifier.size(15.dp))
                            Text(
                                text = "Colores de Barra de Vida (Project Override · prioridad sobre personaje)",
                                color = StudioColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HealthColorOverrideColumn(
                                title = "Enemigo (Izquierda)",
                                value = oppHexInput,
                                activeHex = healthBarConfig.opponentColorHex,
                                isOverrideActive = !healthBarConfig.opponentOverrideHex.isNullOrBlank(),
                                presets = OPPONENT_COLOR_PRESETS,
                                onValueChange = { oppHexInput = it },
                                onApplyHex = { hex ->
                                    oppHexInput = hex
                                    val keepPlr = healthBarConfig.playerOverrideHex.orEmpty()
                                    onSetHealthBarColorOverrides(hex, keepPlr)
                                },
                                onClearAuto = {
                                    val keepPlr = healthBarConfig.playerOverrideHex.orEmpty()
                                    onSetHealthBarColorOverrides("", keepPlr)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            HealthColorOverrideColumn(
                                title = "Jugador (Derecha)",
                                value = plrHexInput,
                                activeHex = healthBarConfig.playerColorHex,
                                isOverrideActive = !healthBarConfig.playerOverrideHex.isNullOrBlank(),
                                presets = PLAYER_COLOR_PRESETS,
                                onValueChange = { plrHexInput = it },
                                onApplyHex = { hex ->
                                    plrHexInput = hex
                                    val keepOpp = healthBarConfig.opponentOverrideHex.orEmpty()
                                    onSetHealthBarColorOverrides(keepOpp, hex)
                                },
                                onClearAuto = {
                                    val keepOpp = healthBarConfig.opponentOverrideHex.orEmpty()
                                    onSetHealthBarColorOverrides(keepOpp, "")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Tarjetas de íconos y color propio por personaje
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    iconEntities.forEach { ent ->
                        val isPlayer = ent.role == "player"
                        val normalBmp = entityNormalIcons[ent.id]
                            ?: if (isPlayer) defaultPlayerNormal else defaultOpponentNormal
                        val losingBmp = entityLosingIcons[ent.id]
                            ?: if (isPlayer) defaultPlayerLosing else defaultOpponentLosing
                        val winningBmp = entityWinningIcons[ent.id]
                        val accent = if (isPlayer) StudioColors.AccentEmerald else StudioColors.AccentCoral
                        val defaultCharHex = if (isPlayer) "#22C55E" else "#E11D48"
                        var entityColorInput by remember(ent.id, ent.healthbarColorHex) {
                            mutableStateOf(ent.healthbarColorHex ?: defaultCharHex)
                        }
                        val entitySwatchColor = parseHexColorSafe(ent.healthbarColorHex ?: entityColorInput, accent)

                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = StudioColors.BgCard,
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${ent.displayName} (${if (isPlayer) "Jugador" else "Enemigo"})",
                                        color = accent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (ent.iconNormalPath != null || ent.iconLosingPath != null || ent.iconWinningPath != null) {
                                        IconButton(
                                            onClick = { onClearEntityIcons(ent.id) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                "Restaurar íconos originales",
                                                tint = StudioColors.TextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IconSlotPreview(
                                        title = "Normal",
                                        bitmap = normalBmp,
                                        isCustom = ent.iconNormalPath != null,
                                        onUpload = {
                                            onRequestImport(ImportKind.CharacterIconSlot(ent.id, slot = 0))
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconSlotPreview(
                                        title = "Perdiendo (<20%)",
                                        bitmap = losingBmp,
                                        isCustom = ent.iconLosingPath != null,
                                        onUpload = {
                                            onRequestImport(ImportKind.CharacterIconSlot(ent.id, slot = 1))
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconSlotPreview(
                                        title = "Ganando (>80%)",
                                        bitmap = winningBmp,
                                        isCustom = ent.iconWinningPath != null,
                                        emptyText = "Opc.",
                                        onUpload = {
                                            onRequestImport(ImportKind.CharacterIconSlot(ent.id, slot = 2))
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.5f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(entitySwatchColor)
                                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                    )
                                    OutlinedTextField(
                                        value = entityColorInput,
                                        onValueChange = { entityColorInput = it },
                                        singleLine = true,
                                        label = { Text("Color personaje (Hex)", fontSize = 9.5.sp) },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = StudioColors.TextPrimary,
                                            unfocusedTextColor = StudioColors.TextPrimary,
                                            focusedBorderColor = accent,
                                            unfocusedBorderColor = StudioColors.BorderSubtle
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onSetEntityHealthBarColor(ent.id, entityColorInput) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Rounded.Check, "Guardar color del personaje", tint = StudioColors.AccentEmerald, modifier = Modifier.size(18.dp))
                                    }
                                    if (!ent.healthbarColorHex.isNullOrBlank()) {
                                        IconButton(
                                            onClick = { onSetEntityHealthBarColor(ent.id, "") },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.RestartAlt, "Auto", tint = StudioColors.TextMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Sección interactiva para cortar hojas combinadas (.PNG + .XML opcional)
                IconSheetSlicerSection(
                    iconEntities = iconEntities,
                    stagedImageName = stagedIconSheetImageName,
                    stagedXmlName = stagedIconSheetXmlName,
                    hasStagedImage = hasStagedIconSheetImage,
                    sliceResult = iconSheetSliceResult,
                    previewBitmaps = iconSheetPreviewBitmaps,
                    isSlicing = isSlicingIconSheet,
                    onPickPng = { onRequestImport(ImportKind.IconSheetPng) },
                    onPickXml = { onRequestImport(ImportKind.IconSheetXml) },
                    onSliceSheet = onSliceIconSheet,
                    onAssignSlice = onAssignSlicedIcon,
                    onClearSheet = onClearIconSheet
                )
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(onClick = onDismiss) {
                        Text("Listo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun IconSheetSlicerSection(
    iconEntities: List<StageEntitySnapshot>,
    stagedImageName: String?,
    stagedXmlName: String?,
    hasStagedImage: Boolean,
    sliceResult: IconSheetSliceResult?,
    previewBitmaps: Map<String, ImageBitmap>,
    isSlicing: Boolean,
    onPickPng: () -> Unit,
    onPickXml: () -> Unit,
    onSliceSheet: (cols: Int, rows: Int) -> Unit,
    onAssignSlice: (entityId: String, slot: Int, filePath: String) -> Unit,
    onClearSheet: () -> Unit
) {
    var manualCols by remember { mutableIntStateOf(0) }
    var manualRows by remember { mutableIntStateOf(0) }
    var selectedSliceIdx by remember(sliceResult) { mutableIntStateOf(0) }
    var targetEntityId by remember(iconEntities) {
        mutableStateOf(iconEntities.firstOrNull()?.id.orEmpty())
    }

    val items = sliceResult?.items.orEmpty()
    val selectedItem = items.getOrNull(selectedSliceIdx)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = StudioColors.BgCard,
        border = BorderStroke(
            1.dp,
            if (items.isNotEmpty()) StudioColors.AccentAmber.copy(alpha = 0.65f) else StudioColors.AccentIndigo.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesomeMosaic,
                        contentDescription = null,
                        tint = StudioColors.AccentAmber,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "Recortar Hoja de Íconos (.PNG + .XML opcional)",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Útil para iconGrid.png con varios personajes o atlas Sparrow: elige qué ícono va en Normal, Perdiendo o Ganando",
                            color = StudioColors.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }
                if (hasStagedImage || !stagedXmlName.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onClearSheet,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text("Limpiar", fontSize = 10.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPickPng,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasStagedImage) StudioColors.AccentEmerald else StudioColors.AccentCyan,
                        contentColor = Color(0xFF041C24)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Image, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stagedImageName?.let { "PNG: $it" } ?: "1. Hoja .PNG",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onPickXml,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!stagedXmlName.isNullOrBlank()) StudioColors.AccentEmerald else StudioColors.AccentIndigo,
                        contentColor = if (!stagedXmlName.isNullOrBlank()) Color(0xFF042117) else Color.White
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Code, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stagedXmlName?.let { "XML: $it" } ?: "2. Atlas .XML (Opcional)",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasStagedImage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GridCountStepper(
                        label = "Cols",
                        value = manualCols,
                        onChange = { manualCols = it }
                    )
                    GridCountStepper(
                        label = "Filas",
                        value = manualRows,
                        onChange = { manualRows = it }
                    )
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { onSliceSheet(manualCols, manualRows) },
                        enabled = !isSlicing,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioColors.AccentAmber,
                            contentColor = Color(0xFF1F1202)
                        ),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCut, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (isSlicing) "Cortando..." else "Cortar Hoja",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (sliceResult != null && sliceResult.ok && items.isNotEmpty()) {
                Text(
                    text = "${items.size} íconos detectados (${sliceResult.detectedCols}×${sliceResult.detectedRows} · ${if (sliceResult.usedXml) "Sparrow XML" else "Rejilla Auto"}) · Toca uno para asignarlo:",
                    color = StudioColors.AccentEmerald,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )

                val rowsOfItems = items.chunked(5)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowsOfItems.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { item ->
                                val isSelected = item.index == selectedItem?.index
                                val thumb = previewBitmaps[item.filePath]
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) StudioColors.AccentAmber.copy(alpha = 0.16f) else StudioColors.BgDark)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) StudioColors.AccentAmber else StudioColors.BorderSubtle,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            selectedSliceIdx = items.indexOfFirst { it.index == item.index }.coerceAtLeast(0)
                                        }
                                        .padding(5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(44.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (thumb != null) {
                                            Image(
                                                bitmap = thumb,
                                                contentDescription = item.label,
                                                filterQuality = FilterQuality.High,
                                                modifier = Modifier.size(40.dp)
                                            )
                                        } else {
                                            Text("#${item.index + 1}", color = StudioColors.TextMuted, fontSize = 10.sp)
                                        }
                                    }
                                    Text(
                                        text = item.label,
                                        color = if (isSelected) StudioColors.AccentAmber else StudioColors.TextMuted,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(5 - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (selectedItem != null && iconEntities.isNotEmpty()) {
                    HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Destino:",
                            color = StudioColors.TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        iconEntities.forEach { ent ->
                            val selectedEnt = ent.id == targetEntityId
                            val accent = if (ent.role == "player") StudioColors.AccentEmerald else StudioColors.AccentCoral
                            OutlinedButton(
                                onClick = { targetEntityId = ent.id },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                border = BorderStroke(
                                    width = if (selectedEnt) 1.5.dp else 1.dp,
                                    color = if (selectedEnt) accent else StudioColors.BorderSubtle
                                ),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Text(
                                    text = ent.displayName,
                                    color = if (selectedEnt) accent else StudioColors.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = if (selectedEnt) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { onAssignSlice(targetEntityId, 0, selectedItem.filePath) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioColors.AccentCyan,
                                contentColor = Color(0xFF041C24)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                        ) {
                            Text("Poner en Normal", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Button(
                            onClick = { onAssignSlice(targetEntityId, 1, selectedItem.filePath) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioColors.AccentCoral,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                        ) {
                            Text("Perdiendo (<20%)", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Button(
                            onClick = { onAssignSlice(targetEntityId, 2, selectedItem.filePath) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioColors.AccentEmerald,
                                contentColor = Color(0xFF042117)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                        ) {
                            Text("Ganando (>80%)", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            } else if (sliceResult != null && !sliceResult.ok) {
                Text(
                    text = sliceResult.message.ifBlank { "No se encontraron íconos visibles en la hoja." },
                    color = StudioColors.AccentCoral,
                    fontSize = 10.5.sp
                )
            }
        }
    }
}

@Composable
private fun GridCountStepper(
    label: String,
    value: Int,
    onChange: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("$label:", color = StudioColors.TextMuted, fontSize = 10.5.sp)
        OutlinedButton(
            onClick = { onChange((value - 1).coerceAtLeast(0)) },
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(24.dp)
        ) {
            Text("-", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = if (value == 0) "Auto" else value.toString(),
            color = StudioColors.TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        OutlinedButton(
            onClick = { onChange((value + 1).coerceAtMost(16)) },
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(24.dp)
        ) {
            Text("+", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HealthColorOverrideColumn(
    title: String,
    value: String,
    activeHex: String,
    isOverrideActive: Boolean,
    presets: List<String>,
    onValueChange: (String) -> Unit,
    onApplyHex: (String) -> Unit,
    onClearAuto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatch = parseHexColorSafe(value, parseHexColorSafe(activeHex, Color.Gray))
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = StudioColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (isOverrideActive) "Manual: $activeHex" else "Auto ($activeHex)",
                color = if (isOverrideActive) StudioColors.AccentAmber else StudioColors.TextMuted,
                fontSize = 9.5.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
            )
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                placeholder = { Text("#RRGGBB", fontSize = 10.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = StudioColors.TextPrimary,
                    unfocusedTextColor = StudioColors.TextPrimary,
                    focusedBorderColor = StudioColors.AccentCyan,
                    unfocusedBorderColor = StudioColors.BorderSubtle
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { onApplyHex(value) },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Rounded.Check, "Aplicar color", tint = StudioColors.AccentEmerald, modifier = Modifier.size(18.dp))
            }
            if (isOverrideActive) {
                OutlinedButton(
                    onClick = onClearAuto,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Auto", fontSize = 9.5.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { preset ->
                val c = parseHexColorSafe(preset, Color.Gray)
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(
                            width = if (activeHex.equals(preset, ignoreCase = true)) 2.dp else 1.dp,
                            color = if (activeHex.equals(preset, ignoreCase = true)) Color.White else Color.White.copy(alpha = 0.35f),
                            shape = CircleShape
                        )
                        .clickable { onApplyHex(preset) }
                )
            }
        }
    }
}

@Composable
private fun IconSlotPreview(
    title: String,
    bitmap: ImageBitmap?,
    isCustom: Boolean,
    emptyText: String = "SVG",
    onUpload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = title,
            color = StudioColors.TextMuted,
            fontSize = 9.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .size(50.dp)
                .background(StudioColors.BgDark, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = title,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.size(42.dp)
                )
            } else {
                Text(emptyText, color = StudioColors.TextMuted, fontSize = 10.sp)
            }
        }
        Button(
            onClick = onUpload,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isCustom) StudioColors.AccentIndigo else StudioColors.BgElevated,
                contentColor = StudioColors.TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(27.dp)
        ) {
            Text(
                text = if (isCustom) "Cambiar" else "Subir",
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

