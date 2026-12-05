// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/ArrowSkinDialog.kt
// Propósito: Ventana emergente modal para visualizar y reemplazar la skin vectorial SVG
// de las 4 flechas (Izquierda, Abajo, Arriba, Derecha), hojas .PNG + .XML de flechas de mods,
// y paquetes completos de Note Splashes animados (Psych Engine, Codename Engine, V-Slice y
// Adobe Animate) con controles de FPS, escala, opacidad, offsets y tinte por carril.

package com.funkyanvil.mobile.ui.popups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

private val LANE_LABELS = listOf("Izquierda", "Abajo", "Arriba", "Derecha")

@Composable
fun ArrowSkinDialog(
    skinName: String,
    customPaths: Map<String, String>,
    hasCustomPngArrowSkin: Boolean,
    stagedPngPath: String?,
    stagedXmlPath: String?,
    arrowBitmaps: Map<Int, ImageBitmap>,
    hurtArrowXBitmap: ImageBitmap?,
    noteSplash: NoteSplashSnapshot = NoteSplashSnapshot(),
    stagedSplashImagePath: String? = null,
    stagedSplashAtlasPath: String? = null,
    stagedSplashSpritemapPath: String? = null,
    stagedSplashConfigPath: String? = null,
    onImportSvg: (Int) -> Unit,
    onImportArrowAtlasPng: () -> Unit,
    onImportArrowAtlasXml: () -> Unit,
    onClearStagedArrowAtlas: () -> Unit,
    onRestoreDefault: () -> Unit,
    onImportSplashImage: () -> Unit = {},
    onImportSplashAtlas: () -> Unit = {},
    onImportSplashSpritemap: () -> Unit = {},
    onImportSplashConfig: () -> Unit = {},
    onApplyNoteSplashImport: () -> Unit = {},
    onClearStagedNoteSplash: () -> Unit = {},
    onUpdateNoteSplashSettings: (
        enabled: Boolean,
        fps: Float,
        scale: Float,
        alpha: Float,
        offsetX: Float,
        offsetY: Float,
        tintByLane: Boolean,
        antialiasing: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onClearNoteSplash: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var localEnabled by remember(noteSplash.enabled) { mutableStateOf(noteSplash.enabled) }
    var localFps by remember(noteSplash.fps) { mutableFloatStateOf(noteSplash.fps.coerceIn(8f, 60f)) }
    var localScale by remember(noteSplash.scale) { mutableFloatStateOf(noteSplash.scale.coerceIn(0.35f, 2.5f)) }
    var localAlpha by remember(noteSplash.alpha) { mutableFloatStateOf(noteSplash.alpha.coerceIn(0.1f, 1.0f)) }
    var localOffsetX by remember(noteSplash.offsetX) { mutableFloatStateOf(noteSplash.offsetX.coerceIn(-150f, 150f)) }
    var localOffsetY by remember(noteSplash.offsetY) { mutableFloatStateOf(noteSplash.offsetY.coerceIn(-150f, 150f)) }
    var localTintByLane by remember(noteSplash.tintByLane) { mutableStateOf(noteSplash.tintByLane) }
    var localAntialiasing by remember(noteSplash.antialiasing) { mutableStateOf(noteSplash.antialiasing) }

    fun pushSplashSettings() {
        onUpdateNoteSplashSettings(
            localEnabled,
            localFps,
            localScale,
            localAlpha,
            localOffsetX,
            localOffsetY,
            localTintByLane,
            localAntialiasing
        )
    }

    val hasAnyStagedSplash = stagedSplashImagePath != null ||
        stagedSplashAtlasPath != null ||
        stagedSplashSpritemapPath != null ||
        stagedSplashConfigPath != null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .heightIn(max = 580.dp)
                .padding(12.dp),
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
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = StudioColors.AccentPurple,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Skin de Flechas y Note Splashes (SVG / Mods)",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Skin actual: $skinName${if (hasCustomPngArrowSkin) " (Atlas PNG+XML activo)" else ""}",
                            color = StudioColors.TextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cerrar",
                            tint = StudioColors.TextMuted
                        )
                    }
                }

                // Sección para importar skins estándar de mods (.png + .xml / NOTE_assets)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.BgCard,
                    border = BorderStroke(
                        1.dp,
                        if (hasCustomPngArrowSkin) StudioColors.AccentEmerald else StudioColors.AccentCyan.copy(alpha = 0.45f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Importar Skin Estándar de Mod (.PNG + .XML / NOTE_assets)",
                                    color = StudioColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                                Text(
                                    text = "En mods suelen estar en: images/NOTE_assets.png + .xml, mods/images/NOTE_assets.* o assets/shared/images/",
                                    color = StudioColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                            if (stagedPngPath != null || stagedXmlPath != null) {
                                OutlinedButton(
                                    onClick = onClearStagedArrowAtlas,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text("Limpiar", fontSize = 10.sp)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onImportArrowAtlasPng,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (stagedPngPath != null) StudioColors.AccentEmerald else StudioColors.AccentCyan,
                                    contentColor = Color(0xFF041C24)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (stagedPngPath != null) "1. PNG Listo ✓" else "1. Hoja .PNG",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = onImportArrowAtlasXml,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (stagedXmlPath != null) StudioColors.AccentEmerald else StudioColors.AccentIndigo,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (stagedXmlPath != null) "2. XML Listo ✓" else "2. Atlas .XML",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Vista previa de las 4 flechas + Nota Especial "X"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (dir in 0..3) {
                        val isCustom = customPaths.containsKey(dir.toString())
                        val bmp = arrowBitmaps[dir]
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = StudioColors.BgCard,
                            border = BorderStroke(
                                1.dp,
                                if (isCustom) StudioColors.LaneColors[dir] else StudioColors.BorderSubtle
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = LANE_LABELS[dir],
                                    color = StudioColors.LaneColors[dir],
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .background(StudioColors.BgDark, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = LANE_LABELS[dir],
                                            modifier = Modifier.size(44.dp)
                                        )
                                    } else {
                                        Text("SVG", color = StudioColors.TextMuted, fontSize = 11.sp)
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = if (isCustom) "Personalizado" else "Original",
                                    color = if (isCustom) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                    fontSize = 10.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = { onImportSvg(dir) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StudioColors.BgElevated,
                                        contentColor = StudioColors.TextPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.UploadFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Subir .svg", fontSize = 10.sp)
                                }
                            }
                        }
                    }

                    // 5ta tarjeta: Nota Especial Peligrosa "X" (hurt / instakill)
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgCard,
                        border = BorderStroke(1.dp, StudioColors.AccentCoral.copy(alpha = 0.7f))
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Nota X",
                                color = StudioColors.AccentCoral,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .background(StudioColors.BgDark, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (hurtArrowXBitmap != null) {
                                    Image(
                                        bitmap = hurtArrowXBitmap,
                                        contentDescription = "Nota Especial X",
                                        modifier = Modifier.size(44.dp)
                                    )
                                } else {
                                    Text(
                                        text = "X",
                                        color = StudioColors.AccentCoral,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 24.sp
                                    )
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = "Daño / Muerte",
                                color = StudioColors.AccentCoral,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "SVG X integrado",
                                color = StudioColors.TextMuted,
                                fontSize = 9.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Sección dedicada de Note Splashes Animados (Psych / Codename / V-Slice / Animate)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.BgCard,
                    border = BorderStroke(
                        1.dp,
                        if (noteSplash.hasCustomAtlas) StudioColors.AccentAmber else StudioColors.AccentPurple.copy(alpha = 0.45f)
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
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = StudioColors.AccentAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = "Note Splashes Animados (Psych / Codename / V-Slice / Animate)",
                                        color = StudioColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                    Text(
                                        text = if (noteSplash.hasCustomAtlas) {
                                            "${noteSplash.skinName} · ${noteSplash.formatLabel} · ${noteSplash.totalVariants} variantes (${noteSplash.totalFrames} frames)"
                                        } else {
                                            "Activo: ${noteSplash.skinName} · Destello SVG al acertar SICK!"
                                        },
                                        color = if (noteSplash.hasCustomAtlas) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (noteSplash.hasCustomAtlas) {
                                    OutlinedButton(
                                        onClick = onClearNoteSplash,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("Restaurar SVG", fontSize = 10.sp)
                                    }
                                }
                                Text(
                                    text = if (localEnabled) "Activos" else "Ocultos",
                                    color = if (localEnabled) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Switch(
                                    checked = localEnabled,
                                    onCheckedChange = {
                                        localEnabled = it
                                        pushSplashSettings()
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = StudioColors.AccentAmber)
                                )
                            }
                        }

                        Text(
                            text = "Psych: noteSplashes.png + .xml/.json · Codename: images/game/splashes/*.png+.xml + data/splashes/*.xml · V-Slice: notestyles/*.json + .png+.xml o Animate (spritemap1.json + Animation.json)",
                            color = StudioColors.TextMuted,
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SplashImportButton(
                                label = if (stagedSplashImagePath != null) "1. Hoja Imagen ✓" else "1. Hoja .PNG/.WEBP",
                                ready = stagedSplashImagePath != null,
                                icon = Icons.Rounded.Image,
                                defaultColor = StudioColors.AccentCyan,
                                defaultTextColor = Color(0xFF041C24),
                                onClick = onImportSplashImage,
                                modifier = Modifier.weight(1f)
                            )
                            SplashImportButton(
                                label = if (stagedSplashAtlasPath != null) "2. Atlas/Anim ✓" else "2. Atlas .XML/.JSON",
                                ready = stagedSplashAtlasPath != null,
                                icon = Icons.Rounded.Code,
                                defaultColor = StudioColors.AccentIndigo,
                                defaultTextColor = Color.White,
                                onClick = onImportSplashAtlas,
                                modifier = Modifier.weight(1f)
                            )
                            SplashImportButton(
                                label = if (stagedSplashSpritemapPath != null) "3. Spritemap ✓" else "3. Spritemap (Animate)",
                                ready = stagedSplashSpritemapPath != null,
                                icon = Icons.Rounded.DataObject,
                                defaultColor = StudioColors.BgElevated,
                                defaultTextColor = StudioColors.TextPrimary,
                                onClick = onImportSplashSpritemap,
                                modifier = Modifier.weight(1f)
                            )
                            SplashImportButton(
                                label = if (stagedSplashConfigPath != null) "4. Config mod ✓" else "4. Config .JSON/.XML",
                                ready = stagedSplashConfigPath != null,
                                icon = Icons.Rounded.Tune,
                                defaultColor = StudioColors.BgElevated,
                                defaultTextColor = StudioColors.TextPrimary,
                                onClick = onImportSplashConfig,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (hasAnyStagedSplash) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Archivos en espera listos para compilar el atlas de splashes:",
                                    color = StudioColors.AccentAmber,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = onClearStagedNoteSplash,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("Limpiar", fontSize = 10.5.sp)
                                }
                                Button(
                                    onClick = onApplyNoteSplashImport,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StudioColors.AccentEmerald,
                                        contentColor = Color(0xFF042117)
                                    ),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Aplicar Splash", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Tintar color por carril", color = StudioColors.TextPrimary, fontSize = 11.sp)
                                Switch(
                                    checked = localTintByLane,
                                    onCheckedChange = {
                                        localTintByLane = it
                                        pushSplashSettings()
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = StudioColors.AccentCyan)
                                )
                            }
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Antialiasing suave", color = StudioColors.TextPrimary, fontSize = 11.sp)
                                Switch(
                                    checked = localAntialiasing,
                                    onCheckedChange = {
                                        localAntialiasing = it
                                        pushSplashSettings()
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = StudioColors.AccentCyan)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SplashSliderField(
                                label = "Velocidad: ${localFps.roundToInt()} FPS",
                                value = localFps,
                                range = 8f..60f,
                                onValueChange = { localFps = it },
                                onFinished = { pushSplashSettings() },
                                modifier = Modifier.weight(1f)
                            )
                            SplashSliderField(
                                label = String.format(Locale.US, "Escala: %.2fx", localScale),
                                value = localScale,
                                range = 0.35f..2.5f,
                                onValueChange = { localScale = it },
                                onFinished = { pushSplashSettings() },
                                modifier = Modifier.weight(1f)
                            )
                            SplashSliderField(
                                label = "Opacidad: ${(localAlpha * 100f).roundToInt()}%",
                                value = localAlpha,
                                range = 0.1f..1.0f,
                                onValueChange = { localAlpha = it },
                                onFinished = { pushSplashSettings() },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SplashSliderField(
                                label = "Offset X: ${localOffsetX.roundToInt()} px",
                                value = localOffsetX,
                                range = -150f..150f,
                                onValueChange = { localOffsetX = it },
                                onFinished = { pushSplashSettings() },
                                modifier = Modifier.weight(1f)
                            )
                            SplashSliderField(
                                label = "Offset Y: ${localOffsetY.roundToInt()} px",
                                value = localOffsetY,
                                range = -150f..150f,
                                onValueChange = { localOffsetY = it },
                                onFinished = { pushSplashSettings() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onRestoreDefault) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Restaurar SVG Original", fontSize = 12.sp)
                    }

                    Button(onClick = onDismiss) {
                        Text("Listo", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SplashImportButton(
    label: String,
    ready: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    defaultColor: Color,
    defaultTextColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (ready) StudioColors.AccentEmerald else defaultColor,
            contentColor = if (ready) Color(0xFF042117) else defaultTextColor
        ),
        modifier = modifier.height(32.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SplashSliderField(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            color = StudioColors.TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.AccentCyan,
                activeTrackColor = StudioColors.AccentCyan
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

