// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayDialogueOverlay.kt
// Propósito: Superposición de caja de diálogo previo a la canción en `GameplayScreen`:
// muestra al hablante alineado por lado (Izquierda/Centro/Derecha), su ícono o insignia,
// estado visual de la caja (`normal`, `angry`, `thought`, `shouting`), efecto máquina de escribir,
// toque para completar o avanzar y botón opcional para saltar directo a "2, 1, ¡YA!".

package com.funkyanvil.mobile.ui.screens.gameplay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.funkyanvil.mobile.GameplayHudState
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun BoxScope.GameplayDialogueOverlay(
    hud: GameplayHudState,
    fallbackPlayerId: String?,
    fallbackOpponentId: String?,
    entityNormalIcons: Map<String, ImageBitmap>,
    defaultPlayerNormalIcon: ImageBitmap?,
    defaultOpponentNormalIcon: ImageBitmap?,
    onAdvanceDialogue: () -> Unit,
    onSkipDialogue: () -> Unit
) {
    val d = hud.dialogue
    if (!hud.dialogueActive || !d.active || d.text.isBlank() || hud.paused || hud.finished || hud.gameOver) {
        return
    }

    var revealedChars by remember(d.lineIndex, d.text) { mutableIntStateOf(0) }
    val fullText = d.text
    val isComplete = revealedChars >= fullText.length

    LaunchedEffect(d.lineIndex, fullText, d.speed) {
        val delayMs = (d.speed.coerceIn(0.01f, 0.20f) * 1000f).roundToInt().toLong().coerceAtLeast(10L)
        revealedChars = 0
        while (revealedChars < fullText.length) {
            delay(delayMs)
            revealedChars = (revealedChars + 1).coerceAtMost(fullText.length)
        }
    }

    val sideAccent = when (d.side) {
        "right" -> StudioColors.AccentEmerald
        "center" -> StudioColors.AccentAmber
        else -> StudioColors.AccentCoral
    }

    val (boxColor, boxBorderColor, cornerRadius) = when (d.boxState) {
        "angry" -> Triple(Color(0xEB220B10), StudioColors.AccentCoral, 10.dp)
        "thought" -> Triple(Color(0xEB0B1824), Color(0xFF38BDF8), 22.dp)
        "shouting" -> Triple(Color(0xEB241A08), StudioColors.AccentAmber, 8.dp)
        else -> Triple(StudioColors.BgPanel.copy(alpha = 0.93f), sideAccent, 14.dp)
    }

    val portraitBmp: ImageBitmap? = remember(
        d.portraitEntityId,
        d.side,
        fallbackPlayerId,
        fallbackOpponentId,
        entityNormalIcons,
        defaultPlayerNormalIcon,
        defaultOpponentNormalIcon
    ) {
        val explicit = d.portraitEntityId?.takeIf { it.isNotBlank() }?.let { entityNormalIcons[it] }
        val resolved = explicit ?: when (d.side) {
            "right" -> fallbackPlayerId?.let { entityNormalIcons[it] } ?: defaultPlayerNormalIcon
            "left" -> fallbackOpponentId?.let { entityNormalIcons[it] } ?: defaultOpponentNormalIcon
            else -> null
        }
        resolved?.takeIf { !it.asAndroidBitmap().isRecycled }
    }

    val speakerTitle = d.displayName.ifBlank {
        d.speaker.ifBlank {
            when (d.side) {
                "right" -> "Jugador"
                "center" -> "Cabina"
                else -> "Rival"
            }
        }
    }

    // Capa táctil transparente para completar o avanzar el diálogo tocando la caja o pantalla
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (!isComplete) {
                    revealedChars = fullText.length
                } else {
                    onAdvanceDialogue()
                }
            }
    ) {
        if (d.skipAllowed) {
            OutlinedButton(
                onClick = onSkipDialogue,
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, StudioColors.BorderSubtle),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .displayCutoutPadding()
                    .padding(top = 8.dp, end = 58.dp)
                    .height(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = null,
                    tint = StudioColors.AccentCyan,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Saltar diálogo",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .displayCutoutPadding()
                .fillMaxWidth(0.86f)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Placa del personaje hablante alineada al lado correspondiente
            val badgeAlign = when (d.side) {
                "right" -> Alignment.End
                "center" -> Alignment.CenterHorizontally
                else -> Alignment.Start
            }
            Surface(
                modifier = Modifier.align(badgeAlign),
                shape = RoundedCornerShape(8.dp),
                color = StudioColors.BgDark.copy(alpha = 0.92f),
                border = BorderStroke(1.5.dp, boxBorderColor)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = speakerTitle,
                        color = boxBorderColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (d.expression.isNotBlank() && d.expression != "normal") {
                        Text(
                            text = "(${d.expression})",
                            color = StudioColors.TextMuted,
                            fontSize = 10.5.sp
                        )
                    }
                    if (d.totalLines > 0) {
                        Text(
                            text = "${(d.lineIndex + 1).coerceAtLeast(1)}/${d.totalLines}",
                            color = StudioColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Caja principal de texto estilo visual novel / FNF
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(cornerRadius),
                color = boxColor,
                border = BorderStroke(2.dp, boxBorderColor)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (d.side != "right") {
                        DialogueSpeakerAvatar(
                            iconBitmap = portraitBmp,
                            speakerTitle = speakerTitle,
                            accent = boxBorderColor,
                            flipHorizontal = false
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = fullText.take(revealedChars.coerceIn(0, fullText.length)),
                            color = StudioColors.TextPrimary,
                            fontSize = if (d.boxState == "shouting") 16.sp else 14.5.sp,
                            fontWeight = if (d.boxState == "shouting" || d.boxState == "angry") FontWeight.Bold else FontWeight.Medium,
                            fontStyle = if (d.boxState == "thought") FontStyle.Italic else FontStyle.Normal,
                            lineHeight = 20.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = if (isComplete) "Toca para continuar ▶" else "Toca para completar...",
                                color = if (isComplete) boxBorderColor else StudioColors.TextMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (d.side == "right") {
                        DialogueSpeakerAvatar(
                            iconBitmap = portraitBmp,
                            speakerTitle = speakerTitle,
                            accent = boxBorderColor,
                            flipHorizontal = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogueSpeakerAvatar(
    iconBitmap: ImageBitmap?,
    speakerTitle: String,
    accent: Color,
    flipHorizontal: Boolean
) {
    Surface(
        modifier = Modifier.size(60.dp),
        shape = RoundedCornerShape(10.dp),
        color = StudioColors.BgDark.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
    ) {
        if (iconBitmap != null) {
            Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
                val fit = min(
                    size.width / iconBitmap.width.coerceAtLeast(1),
                    size.height / iconBitmap.height.coerceAtLeast(1)
                )
                val dstW = (iconBitmap.width * fit).roundToInt().coerceAtLeast(2)
                val dstH = (iconBitmap.height * fit).roundToInt().coerceAtLeast(2)
                val dstLeft = ((size.width - dstW) * 0.5f).roundToInt()
                val dstTop = ((size.height - dstH) * 0.5f).roundToInt()
                withTransform({
                    if (flipHorizontal) {
                        scale(scaleX = -1f, scaleY = 1f, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
                    }
                }) {
                    drawImage(
                        image = iconBitmap,
                        srcOffset = IntOffset(0, 0),
                        srcSize = IntSize(iconBitmap.width, iconBitmap.height),
                        dstOffset = IntOffset(dstLeft, dstTop),
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.High
                    )
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = speakerTitle.take(1).uppercase(),
                    color = accent,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
