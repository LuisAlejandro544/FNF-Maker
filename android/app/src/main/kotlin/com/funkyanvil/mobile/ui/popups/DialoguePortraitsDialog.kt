// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/DialoguePortraitsDialog.kt
// Propósito: Ventana emergente modular para gestionar los retratos de diálogo importados en formato
// Psych Engine (`characters/*.json` con `animations`, `position`, `scale`, `flip_x`, `image`),
// V-Slice (`data/dialogue/speakers/*.json` con `assetPath`, `offsets`, `prefix`) o
// Codename Engine (`<character>` `.xml`) junto con su hoja `.png`/`.webp` y atlas Sparrow `.xml`.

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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.DialoguePortraitSnapshot
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.ui.theme.StudioColors
import java.util.Locale

@Composable
fun DialoguePortraitsDialog(
    portraits: List<DialoguePortraitSnapshot>,
    entities: List<StageEntitySnapshot>,
    onRequestImport: (ImportKind) -> Unit,
    onRemovePortrait: (portraitId: String) -> Unit,
    onDismiss: () -> Unit
) {
    val quickIds = remember(entities, portraits) {
        val out = linkedSetOf("dad", "bf", "gf")
        entities.filter { it.role != "background" }.forEach { ent ->
            if (ent.id.isNotBlank()) out.add(ent.id)
        }
        portraits.forEach { p ->
            if (p.id.isNotBlank()) out.add(p.id)
        }
        out.toList()
    }

    var targetPortraitId by remember {
        mutableStateOf(portraits.firstOrNull()?.id?.ifBlank { "dad" } ?: "dad")
    }
    val cleanId = targetPortraitId.trim().ifBlank { "dad" }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .fillMaxHeight(0.86f)
                .padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Face,
                        contentDescription = null,
                        tint = StudioColors.AccentEmerald,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Retratos de Personaje en Diálogo",
                            color = StudioColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Importa el .json/.xml de retrato (Psych, V-Slice speakers/*.json o Codename <character>.xml) junto con su .png/.webp y atlas Sparrow .xml.",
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

                // Selector de ID destino + botones de importación en 3 pasos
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = targetPortraitId,
                                onValueChange = { targetPortraitId = it },
                                label = { Text("ID del retrato (debe coincidir con 'portrait' del diálogo)", fontSize = 10.5.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "IDs rápidos:",
                                color = StudioColors.TextMuted,
                                fontSize = 10.sp
                            )
                            quickIds.forEach { qid ->
                                val selected = targetPortraitId.trim().equals(qid, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (selected) StudioColors.AccentCyan.copy(alpha = 0.22f) else StudioColors.BgPanel)
                                        .border(
                                            1.dp,
                                            if (selected) StudioColors.AccentCyan else StudioColors.BorderSubtle,
                                            RoundedCornerShape(7.dp)
                                        )
                                        .clickable { targetPortraitId = qid }
                                        .padding(horizontal = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = qid,
                                        color = if (selected) StudioColors.AccentCyan else StudioColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onRequestImport(ImportKind.DialoguePortraitConfig(cleanId)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioColors.AccentCyan,
                                    contentColor = Color(0xFF1F0C00)
                                ),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Icon(Icons.Rounded.SettingsApplications, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Config .json/.xml", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }

                            Button(
                                onClick = { onRequestImport(ImportKind.DialoguePortraitPng(cleanId)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioColors.AccentEmerald,
                                    contentColor = Color(0xFF042014)
                                ),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Icon(Icons.Rounded.Image, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Imagen .png/.webp", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }

                            OutlinedButton(
                                onClick = { onRequestImport(ImportKind.DialoguePortraitXml(cleanId)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Icon(Icons.Rounded.ViewInAr, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Atlas Sparrow .xml", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                // Lista de retratos configurados
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.BgCard,
                    border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                ) {
                    if (portraits.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Sin retratos de diálogo importados",
                                    color = StudioColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Elige un ID arriba (por ejemplo 'dad', 'bf', 'senpai') e importa su archivo de retrato .json/.xml, su spritesheet .png y su atlas .xml.",
                                    color = StudioColors.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            portraits.forEach { p ->
                                val totalFrames = p.animations.sumOf { it.idleFrames.size + it.loopFrames.size }
                                val hasPng = !p.imagePath.isNullOrBlank()
                                val hasXml = !p.xmlName.isNullOrBlank()
                                val hasCfg = !p.configName.isNullOrBlank()
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { targetPortraitId = p.id },
                                    shape = RoundedCornerShape(9.dp),
                                    color = StudioColors.BgPanel,
                                    border = BorderStroke(
                                        1.dp,
                                        if (targetPortraitId.trim().equals(p.id, ignoreCase = true)) {
                                            StudioColors.AccentEmerald
                                        } else {
                                            StudioColors.BorderSubtle
                                        }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = p.id,
                                                color = StudioColors.AccentEmerald,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 13.sp
                                            )
                                            if (p.displayName.isNotBlank() && p.displayName != p.id) {
                                                Text(
                                                    text = "(${p.displayName})",
                                                    color = StudioColors.TextPrimary,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = StudioColors.AccentCyan.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, StudioColors.AccentCyan.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = p.sourceFormat.uppercase(Locale.US),
                                                    color = StudioColors.AccentCyan,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                text = "Lado: ${p.side} · Escala: ${String.format(Locale.US, "%.2f", p.scale)}${if (p.flipX) " · FlipX" else ""}${if (p.noAntialiasing) " · Pixel" else ""}",
                                                color = StudioColors.TextMuted,
                                                fontSize = 10.sp
                                            )
                                            IconButton(
                                                onClick = { onRemovePortrait(p.id) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Eliminar retrato",
                                                    tint = StudioColors.AccentCoral,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Config: ${p.configName ?: (if (hasCfg) "OK" else "Falta")}",
                                                color = if (hasCfg) StudioColors.TextPrimary else StudioColors.TextMuted,
                                                fontSize = 10.sp
                                            )
                                            Text(
                                                text = "PNG: ${if (hasPng) "Listo" else "Falta (.png)"}",
                                                color = if (hasPng) StudioColors.AccentEmerald else StudioColors.AccentAmber,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "XML: ${p.xmlName ?: (if (hasXml) "OK" else "Opcional (.xml)")}",
                                                color = if (hasXml) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                                fontSize = 10.sp
                                            )
                                            Text(
                                                text = "${p.animations.size} anims · $totalFrames frames",
                                                color = StudioColors.TextMuted,
                                                fontSize = 10.sp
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
    }
}
