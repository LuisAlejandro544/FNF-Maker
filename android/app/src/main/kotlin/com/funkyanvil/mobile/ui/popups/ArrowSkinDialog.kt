// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/ArrowSkinDialog.kt
// Propósito: Ventana emergente modal para visualizar y reemplazar la skin vectorial SVG
// de las 4 flechas (Izquierda, Abajo, Arriba, Derecha), hojas .PNG + .XML de flechas de mods,
// y paquetes completos de Note Splashes animados (Psych Engine, Codename Engine, V-Slice y
// Adobe Animate) con controles de FPS, escala, opacidad, offsets y tinte por carril.

package com.funkyanvil.mobile.ui.popups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.ui.screens.gameplay.computeSplashVariantLayout
import com.funkyanvil.mobile.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

private val LANE_LABELS = listOf("Izquierda", "Abajo", "Arriba", "Derecha")
private val LANE_SHORT_LABELS = listOf("Izq", "Abj", "Arr", "Der")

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
    noteSplashBitmap: ImageBitmap? = null,
    customSplashBitmap: LoadedEntityBitmap? = null,
    receptorBitmaps: Map<Int, ImageBitmap> = emptyMap(),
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
                .fillMaxWidth(0.92f)
                .heightIn(min = 300.dp, max = 640.dp)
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

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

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

                        HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))

                        NoteSplashLivePreviewSection(
                            noteSplash = noteSplash,
                            noteSplashBitmap = noteSplashBitmap,
                            customSplashBitmap = customSplashBitmap,
                            receptorBitmaps = receptorBitmaps,
                            enabled = localEnabled,
                            fps = localFps,
                            scale = localScale,
                            alpha = localAlpha,
                            offsetX = localOffsetX,
                            offsetY = localOffsetY,
                            tintByLane = localTintByLane,
                            antialiasing = localAntialiasing
                        )
                    }
                }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = StudioColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))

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
private fun NoteSplashLivePreviewSection(
    noteSplash: NoteSplashSnapshot,
    noteSplashBitmap: ImageBitmap?,
    customSplashBitmap: LoadedEntityBitmap?,
    receptorBitmaps: Map<Int, ImageBitmap>,
    enabled: Boolean,
    fps: Float,
    scale: Float,
    alpha: Float,
    offsetX: Float,
    offsetY: Float,
    tintByLane: Boolean,
    antialiasing: Boolean
) {
    var previewLane by remember { mutableIntStateOf(0) }
    var replayNonce by remember { mutableIntStateOf(0) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    val activeVariants = noteSplash.laneVariants.getOrNull(previewLane).orEmpty()
    val activeVariant = if (noteSplash.hasCustomAtlas && activeVariants.isNotEmpty()) {
        activeVariants[replayNonce % activeVariants.size]
    } else {
        null
    }
    val effectiveFps = if (activeVariant != null && activeVariant.fps > 1f) activeVariant.fps else fps
    val burstDurationSec = if (activeVariant != null && activeVariant.frames.isNotEmpty()) {
        (activeVariant.frames.size.toFloat() / effectiveFps.coerceIn(4f, 120f)).coerceAtLeast(0.12f)
    } else {
        0.34f
    }

    LaunchedEffect(enabled, previewLane, replayNonce, burstDurationSec) {
        if (!enabled) {
            elapsedSec = 0f
            return@LaunchedEffect
        }
        var lastNs = 0L
        var clock = 0f
        val cycleSec = burstDurationSec + 0.28f
        while (true) {
            withFrameNanos { ns ->
                if (lastNs != 0L) {
                    val dt = ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    clock = (clock + dt) % cycleSec
                    elapsedSec = clock
                }
                lastNs = ns
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 148.dp, height = 104.dp)
                .background(StudioColors.BgDark, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val receptorSize = 44.dp.toPx()
                val halfRec = receptorSize * 0.5f
                val laneColor = StudioColors.LaneColors[previewLane.coerceIn(0, 3)]

                val receptorBmp = receptorBitmaps[previewLane]
                if (receptorBmp != null) {
                    drawImage(
                        image = receptorBmp,
                        dstOffset = IntOffset((cx - halfRec).roundToInt(), (cy - halfRec).roundToInt()),
                        dstSize = IntSize(receptorSize.roundToInt(), receptorSize.roundToInt()),
                        alpha = 0.78f
                    )
                } else {
                    drawCircle(
                        color = laneColor.copy(alpha = 0.5f),
                        radius = halfRec * 0.78f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                if (enabled && elapsedSec < burstDurationSec) {
                    val u = receptorSize / 100f
                    val splashQuality = if (antialiasing) FilterQuality.High else FilterQuality.None
                    val validCustom = customSplashBitmap?.takeIf { !it.bitmap.asAndroidBitmap().isRecycled }

                    if (noteSplash.hasCustomAtlas && validCustom != null && activeVariant != null && activeVariant.frames.isNotEmpty()) {
                        val frameIdx = (elapsedSec * effectiveFps.coerceIn(4f, 120f))
                            .toInt()
                            .coerceIn(0, activeVariant.frames.lastIndex)
                        val frame = activeVariant.frames[frameIdx]
                        if (frame.found && frame.width > 0 && frame.height > 0) {
                            val splashX = cx + (offsetX + activeVariant.offsetX) * u
                            val splashY = cy + (offsetY + activeVariant.offsetY) * u
                            val bmp = validCustom.bitmap
                            val scaleRatioX = bmp.width.toFloat() / validCustom.origWidth.coerceAtLeast(1).toFloat()
                            val scaleRatioY = bmp.height.toFloat() / validCustom.origHeight.coerceAtLeast(1).toFloat()
                            val srcX = (frame.x * scaleRatioX).roundToInt().coerceIn(0, bmp.width - 1)
                            val srcY = (frame.y * scaleRatioY).roundToInt().coerceIn(0, bmp.height - 1)
                            val srcW = (frame.width * scaleRatioX).roundToInt().coerceIn(1, bmp.width - srcX)
                            val srcH = (frame.height * scaleRatioY).roundToInt().coerceIn(1, bmp.height - srcY)

                            val layout = computeSplashVariantLayout(activeVariant)
                            val visW = (if (frame.rotated) frame.height else frame.width).toFloat()
                            val visH = (if (frame.rotated) frame.width else frame.height).toFloat()
                            val boxSize = receptorSize * 2.35f * scale.coerceIn(0.2f, 4f)
                            val fit = boxSize / layout.refSpan

                            val frameCenterX = splashX + (-frame.frameX.toFloat() - layout.anchorX + visW * 0.5f) * fit
                            val frameCenterY = splashY + (-frame.frameY.toFloat() - layout.anchorY + visH * 0.5f) * fit
                            val dstW = (frame.width * fit).roundToInt().coerceAtLeast(2)
                            val dstH = (frame.height * fit).roundToInt().coerceAtLeast(2)
                            val dstLeft = (frameCenterX - dstW * 0.5f).roundToInt()
                            val dstTop = (frameCenterY - dstH * 0.5f).roundToInt()

                            withTransform({
                                if (frame.rotated) {
                                    rotate(-90f, pivot = Offset(frameCenterX, frameCenterY))
                                }
                            }) {
                                drawImage(
                                    image = bmp,
                                    srcOffset = IntOffset(srcX, srcY),
                                    srcSize = IntSize(srcW, srcH),
                                    dstOffset = IntOffset(dstLeft, dstTop),
                                    dstSize = IntSize(dstW, dstH),
                                    alpha = alpha.coerceIn(0f, 1f),
                                    colorFilter = if (tintByLane) {
                                        ColorFilter.tint(laneColor, BlendMode.Modulate)
                                    } else {
                                        null
                                    },
                                    filterQuality = splashQuality
                                )
                            }
                        }
                    } else {
                        val progress = (elapsedSec / 0.34f).coerceIn(0f, 1f)
                        val splashAlpha = ((1f - progress * progress) * alpha).coerceIn(0f, 1f)
                        val splashSize = receptorSize * (1.35f + progress * 0.95f) * scale.coerceIn(0.2f, 4f)
                        val splashX = cx + offsetX * u
                        val splashY = cy + offsetY * u
                        if (noteSplashBitmap != null) {
                            val halfSplash = splashSize * 0.5f
                            withTransform({
                                rotate(progress * 35f, pivot = Offset(splashX, splashY))
                            }) {
                                drawImage(
                                    image = noteSplashBitmap,
                                    dstOffset = IntOffset((splashX - halfSplash).roundToInt(), (splashY - halfSplash).roundToInt()),
                                    dstSize = IntSize(splashSize.roundToInt().coerceAtLeast(4), splashSize.roundToInt().coerceAtLeast(4)),
                                    alpha = splashAlpha * 0.94f,
                                    colorFilter = if (tintByLane) {
                                        ColorFilter.tint(laneColor, BlendMode.Modulate)
                                    } else {
                                        null
                                    },
                                    filterQuality = splashQuality
                                )
                            }
                        } else {
                            drawCircle(
                                color = laneColor.copy(alpha = splashAlpha * 0.75f),
                                radius = splashSize * 0.45f,
                                center = Offset(splashX, splashY),
                                style = Stroke(width = 4.dp.toPx() * (1f - progress))
                            )
                        }
                    }
                }
            }
            if (!enabled) {
                Text("Ocultos", color = StudioColors.TextMuted, fontSize = 10.sp)
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Vista Previa Animada (Carril ${LANE_LABELS[previewLane]})",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = { replayNonce += 1 },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Repetir", fontSize = 10.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (lane in 0..3) {
                    val selected = previewLane == lane
                    val laneColor = StudioColors.LaneColors[lane]
                    Button(
                        onClick = {
                            previewLane = lane
                            replayNonce += 1
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) laneColor else StudioColors.BgElevated,
                            contentColor = if (selected) Color(0xFF061016) else StudioColors.TextPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    ) {
                        Text(LANE_SHORT_LABELS[lane], fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text(
                text = if (activeVariant != null) {
                    "Variante '${activeVariant.prefix}' · ${activeVariant.frames.size} frames a ${effectiveFps.roundToInt()} FPS"
                } else {
                    "Destello SVG estándar · ajusta Escala, Opacidad u Offsets arriba para probar"
                },
                color = StudioColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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

