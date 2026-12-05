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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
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
    defaultPlayerNormal: ImageBitmap?,
    defaultPlayerLosing: ImageBitmap?,
    defaultOpponentNormal: ImageBitmap?,
    defaultOpponentLosing: ImageBitmap?,
    onRequestImport: (ImportKind) -> Unit,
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
                .fillMaxWidth(0.86f)
                .heightIn(max = 580.dp)
                .padding(14.dp),
            shape = RoundedCornerShape(14.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                            text = "Íconos de Personajes y Barra de Vida (.PNG / .SVG)",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Soporta marcos healthBar.png/.svg proporcionales, colores por personaje y comandos Lua/TS",
                            color = StudioColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted)
                    }
                }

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
                                    if (ent.iconNormalPath != null || ent.iconLosingPath != null) {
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IconSlotPreview(
                                        title = "Normal",
                                        bitmap = normalBmp,
                                        isCustom = ent.iconNormalPath != null,
                                        onUpload = {
                                            onRequestImport(ImportKind.CharacterIcon(ent.id, isLosing = false))
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconSlotPreview(
                                        title = "Perdiendo (<20%)",
                                        bitmap = losingBmp,
                                        isCustom = ent.iconLosingPath != null,
                                        onUpload = {
                                            onRequestImport(ImportKind.CharacterIcon(ent.id, isLosing = true))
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
    onUpload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(title, color = StudioColors.TextMuted, fontSize = 10.sp, maxLines = 1)
        Box(
            modifier = Modifier
                .size(54.dp)
                .background(StudioColors.BgDark, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = title,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.size(46.dp)
                )
            } else {
                Text("SVG", color = StudioColors.TextMuted, fontSize = 10.sp)
            }
        }
        Button(
            onClick = onUpload,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isCustom) StudioColors.AccentIndigo else StudioColors.BgElevated,
                contentColor = StudioColors.TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        ) {
            Text(if (isCustom) "Cambiar PNG" else "Subir PNG", fontSize = 10.sp, maxLines = 1)
        }
    }
}

