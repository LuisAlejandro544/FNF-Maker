// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayDialogueOverlay.kt
// Propósito: Superposición de caja de diálogo previo a la canción en `GameplayScreen`:
// renderiza retratos animados de Psych Engine / Codename Engine / V-Slice (idle/loop,
// frames Sparrow y escala/flipX/offsets) o respaldo desde sprites compilados del escenario,
// burbuja de diálogo personalizada animada desde `.json`/`.xml` + Sparrow, placa del hablante,
// máquina de escribir y botón opcional para saltar directo a "2, 1, ¡YA!".

package com.funkyanvil.mobile.ui.screens.gameplay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.funkyanvil.mobile.DialogueBubbleAnimSnapshot
import com.funkyanvil.mobile.DialogueBubbleSnapshot
import com.funkyanvil.mobile.DialoguePortraitAnimSnapshot
import com.funkyanvil.mobile.DialoguePortraitSnapshot
import com.funkyanvil.mobile.GameplayHudState
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.SparrowFrameInfo
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

private fun normalizePortraitKey(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw.trim()
        .lowercase()
        .removeSuffix("_dialogue")
        .removeSuffix("-dialogue")
        .removeSuffix("_portrait")
        .removeSuffix("-portrait")
        .trim()
}

private fun resolveDialoguePortrait(
    portraits: List<DialoguePortraitSnapshot>,
    bitmaps: Map<String, LoadedEntityBitmap>,
    portraitEntityId: String?,
    speaker: String,
    side: String
): Pair<DialoguePortraitSnapshot, LoadedEntityBitmap>? {
    if (portraits.isEmpty() || bitmaps.isEmpty()) return null

    fun validBitmap(p: DialoguePortraitSnapshot): LoadedEntityBitmap? {
        val bmp = bitmaps[p.id] ?: return null
        return if (!bmp.bitmap.asAndroidBitmap().isRecycled) bmp else null
    }

    val candidates = portraits.mapNotNull { p -> validBitmap(p)?.let { p to it } }
    if (candidates.isEmpty()) return null

    val targets = listOfNotNull(
        portraitEntityId?.takeIf { it.isNotBlank() },
        speaker.takeIf { it.isNotBlank() }
    )
    for (t in targets) {
        candidates.firstOrNull { (p, _) -> p.id.equals(t, ignoreCase = true) }?.let { return it }
        val normT = normalizePortraitKey(t)
        if (normT.isNotEmpty()) {
            candidates.firstOrNull { (p, _) ->
                normalizePortraitKey(p.id) == normT || normalizePortraitKey(p.imageStem) == normT
            }?.let { return it }
        }
    }

    return candidates.firstOrNull { (p, _) -> p.side.equals(side, ignoreCase = true) }
}

private fun resolvePortraitAnimation(
    portrait: DialoguePortraitSnapshot,
    expression: String
): DialoguePortraitAnimSnapshot? {
    if (portrait.animations.isEmpty()) return null
    val expr = expression.trim().lowercase()
    if (expr.isNotEmpty()) {
        portrait.animations.firstOrNull { it.name.equals(expr, ignoreCase = true) }?.let { return it }
        portrait.animations.firstOrNull { it.name.lowercase().contains(expr) }?.let { return it }
    }
    return portrait.animations.firstOrNull { it.name.equals("normal", ignoreCase = true) }
        ?: portrait.animations.firstOrNull { it.name.equals("talk", ignoreCase = true) }
        ?: portrait.animations.firstOrNull { it.name.equals("idle", ignoreCase = true) }
        ?: portrait.animations.firstOrNull()
}

private fun resolveStageFallbackSprite(
    stageEntities: List<StageEntitySnapshot>,
    compiledBitmapsByIndex: List<LoadedEntityBitmap?>,
    portraitEntityId: String?,
    speaker: String,
    side: String,
    fallbackPlayerId: String?,
    fallbackOpponentId: String?
): Pair<StageEntitySnapshot, LoadedEntityBitmap>? {
    if (stageEntities.isEmpty() || compiledBitmapsByIndex.isEmpty()) return null
    val targets = listOfNotNull(
        portraitEntityId?.takeIf { it.isNotBlank() },
        speaker.takeIf { it.isNotBlank() },
        if (side == "right") fallbackPlayerId else if (side == "left") fallbackOpponentId else null
    )
    for (t in targets) {
        val normT = normalizePortraitKey(t)
        val idx = stageEntities.indexOfFirst { ent ->
            ent.role != "background" && (
                ent.id.equals(t, ignoreCase = true) ||
                    (normT.isNotEmpty() && normalizePortraitKey(ent.id) == normT)
                )
        }
        if (idx >= 0) {
            val loaded = compiledBitmapsByIndex.getOrNull(idx)
            if (loaded != null && !loaded.bitmap.asAndroidBitmap().isRecycled) {
                return stageEntities[idx] to loaded
            }
        }
    }
    return null
}

private fun resolveBubbleAnimation(
    bubble: DialogueBubbleSnapshot,
    boxState: String
): DialogueBubbleAnimSnapshot? {
    if (bubble.animations.isEmpty()) return null
    val state = boxState.trim().lowercase()
    if (state.isNotEmpty()) {
        bubble.animations.firstOrNull { it.name.equals(state, ignoreCase = true) }?.let { return it }
        val aliases = when (state) {
            "angry" -> listOf("angry", "loud", "mad", "furious", "scream", "shout")
            "shouting" -> listOf("shouting", "loud", "scream", "angry", "spike")
            "thought" -> listOf("thought", "whisper", "quiet", "sad")
            else -> listOf("normal", "talk", "default", "idle", "open")
        }
        for (alias in aliases) {
            bubble.animations.firstOrNull { it.name.lowercase().contains(alias) }?.let { return it }
        }
    }
    return bubble.animations.firstOrNull { it.name.equals("normal", ignoreCase = true) }
        ?: bubble.animations.firstOrNull()
}

@Composable
internal fun BoxScope.GameplayDialogueOverlay(
    hud: GameplayHudState,
    fallbackPlayerId: String?,
    fallbackOpponentId: String?,
    entityNormalIcons: Map<String, ImageBitmap>,
    defaultPlayerNormalIcon: ImageBitmap?,
    defaultOpponentNormalIcon: ImageBitmap?,
    dialoguePortraits: List<DialoguePortraitSnapshot> = emptyList(),
    dialoguePortraitBitmaps: Map<String, LoadedEntityBitmap> = emptyMap(),
    dialogueBubble: DialogueBubbleSnapshot? = null,
    dialogueBubbleBitmap: LoadedEntityBitmap? = null,
    stageEntities: List<StageEntitySnapshot> = emptyList(),
    compiledBitmapsByIndex: List<LoadedEntityBitmap?> = emptyList(),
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

    val resolvedPortrait = remember(
        d.portraitEntityId,
        d.speaker,
        d.side,
        dialoguePortraits,
        dialoguePortraitBitmaps
    ) {
        resolveDialoguePortrait(
            portraits = dialoguePortraits,
            bitmaps = dialoguePortraitBitmaps,
            portraitEntityId = d.portraitEntityId,
            speaker = d.speaker,
            side = d.side
        )
    }

    val resolvedAnim = remember(resolvedPortrait?.first?.id, d.expression) {
        resolvedPortrait?.first?.let { resolvePortraitAnimation(it, d.expression) }
    }

    val stageFallback = remember(
        resolvedPortrait?.first?.id,
        d.portraitEntityId,
        d.speaker,
        d.side,
        fallbackPlayerId,
        fallbackOpponentId,
        stageEntities,
        compiledBitmapsByIndex
    ) {
        if (resolvedPortrait != null) {
            null
        } else {
            resolveStageFallbackSprite(
                stageEntities = stageEntities,
                compiledBitmapsByIndex = compiledBitmapsByIndex,
                portraitEntityId = d.portraitEntityId,
                speaker = d.speaker,
                side = d.side,
                fallbackPlayerId = fallbackPlayerId,
                fallbackOpponentId = fallbackOpponentId
            )
        }
    }

    val talkingNow = !isComplete
    val activeFrames = remember(resolvedAnim, talkingNow, resolvedPortrait?.first?.defaultFrame) {
        if (resolvedAnim != null) {
            val preferred = if (talkingNow) {
                resolvedAnim.loopFrames.ifEmpty { resolvedAnim.idleFrames }
            } else {
                resolvedAnim.idleFrames.ifEmpty { resolvedAnim.loopFrames }
            }
            if (preferred.isNotEmpty()) preferred else listOfNotNull(resolvedPortrait?.first?.defaultFrame)
        } else {
            listOfNotNull(resolvedPortrait?.first?.defaultFrame)
        }
    }

    var portraitFrameIndex by remember(d.lineIndex, resolvedPortrait?.first?.id, resolvedAnim?.name, talkingNow) {
        mutableIntStateOf(0)
    }

    LaunchedEffect(d.lineIndex, resolvedPortrait?.first?.id, resolvedAnim?.name, talkingNow, activeFrames.size) {
        portraitFrameIndex = 0
        if (activeFrames.size <= 1) return@LaunchedEffect
        val fps = (resolvedAnim?.fps ?: 24f).coerceIn(1f, 60f)
        val shouldLoop = talkingNow || (resolvedAnim?.looped == true)
        var startNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (startNs == 0L) startNs = ns
                val elapsedSec = (ns - startNs) / 1_000_000_000f
                val rawIdx = (elapsedSec * fps).toInt().coerceAtLeast(0)
                portraitFrameIndex = if (shouldLoop) {
                    rawIdx % activeFrames.size
                } else {
                    rawIdx.coerceAtMost(activeFrames.lastIndex)
                }
            }
            if (!shouldLoop && portraitFrameIndex >= activeFrames.lastIndex) break
        }
    }

    val entranceProgress = remember { Animatable(0f) }
    LaunchedEffect(d.lineIndex, resolvedPortrait?.first?.id) {
        entranceProgress.snapTo(0f)
        entranceProgress.animateTo(1f, animationSpec = tween(durationMillis = 190))
    }

    val validBubbleBitmap = remember(dialogueBubble, dialogueBubbleBitmap) {
        if (dialogueBubble != null &&
            dialogueBubbleBitmap != null &&
            !dialogueBubbleBitmap.bitmap.asAndroidBitmap().isRecycled
        ) {
            dialogueBubbleBitmap
        } else {
            null
        }
    }
    val resolvedBubbleAnim = remember(dialogueBubble, d.boxState) {
        dialogueBubble?.let { resolveBubbleAnimation(it, d.boxState) }
    }
    val bubbleOpenFrames = remember(resolvedBubbleAnim, dialogueBubble?.defaultFrame) {
        val list = resolvedBubbleAnim?.idleFrames.orEmpty()
        if (list.isNotEmpty()) list else emptyList()
    }
    val bubbleLoopFrames = remember(resolvedBubbleAnim, dialogueBubble?.defaultFrame) {
        val list = resolvedBubbleAnim?.loopFrames.orEmpty()
        when {
            list.isNotEmpty() -> list
            resolvedBubbleAnim?.idleFrames?.isNotEmpty() == true -> resolvedBubbleAnim.idleFrames
            else -> listOfNotNull(dialogueBubble?.defaultFrame)
        }
    }
    var bubbleFrameInfo by remember(d.lineIndex, d.boxState, dialogueBubble?.imageStem) {
        androidx.compose.runtime.mutableStateOf<SparrowFrameInfo?>(
            bubbleOpenFrames.firstOrNull() ?: bubbleLoopFrames.firstOrNull() ?: dialogueBubble?.defaultFrame
        )
    }
    LaunchedEffect(
        d.lineIndex,
        d.boxState,
        dialogueBubble,
        validBubbleBitmap,
        bubbleOpenFrames.size,
        bubbleLoopFrames.size
    ) {
        if (validBubbleBitmap == null || dialogueBubble == null) {
            bubbleFrameInfo = null
            return@LaunchedEffect
        }
        val fps = (resolvedBubbleAnim?.fps ?: 24f).coerceIn(1f, 60f)
        val openDurSec = if (bubbleOpenFrames.size > 1) bubbleOpenFrames.size / fps else 0f
        var startNs = 0L
        while (true) {
            var shouldStop = false
            withFrameNanos { ns ->
                if (startNs == 0L) startNs = ns
                val elapsedSec = (ns - startNs) / 1_000_000_000f
                if (openDurSec > 0f && elapsedSec < openDurSec) {
                    val idx = (elapsedSec * fps).toInt().coerceIn(0, bubbleOpenFrames.lastIndex)
                    bubbleFrameInfo = bubbleOpenFrames[idx]
                } else if (bubbleLoopFrames.isNotEmpty()) {
                    val loopElapsed = (elapsedSec - openDurSec).coerceAtLeast(0f)
                    val rawIdx = (loopElapsed * fps).toInt().coerceAtLeast(0)
                    val idx = if (resolvedBubbleAnim?.looped != false) {
                        rawIdx % bubbleLoopFrames.size
                    } else {
                        rawIdx.coerceAtMost(bubbleLoopFrames.lastIndex)
                    }
                    bubbleFrameInfo = bubbleLoopFrames[idx]
                    if (bubbleLoopFrames.size <= 1 && resolvedBubbleAnim?.looped == false) {
                        shouldStop = true
                    }
                } else if (bubbleOpenFrames.isNotEmpty()) {
                    bubbleFrameInfo = bubbleOpenFrames.last()
                    shouldStop = true
                } else {
                    bubbleFrameInfo = dialogueBubble.defaultFrame
                    shouldStop = true
                }
            }
            if (shouldStop) break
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

    val iconBmp: ImageBitmap? = remember(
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
        resolvedPortrait?.first?.displayName?.takeIf { it.isNotBlank() }
            ?: d.speaker.ifBlank {
                when (d.side) {
                    "right" -> "Jugador"
                    "center" -> "Cabina"
                    else -> "Rival"
                }
            }
    }

    // Capa táctil transparente + escenario del retrato detrás de la caja de diálogo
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
        // Retrato animado (Psych/Codename) o respaldo de sprite del escenario sobre la caja
        if (resolvedPortrait != null || stageFallback != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val enter = entranceProgress.value.coerceIn(0f, 1f)
                val uiScale = min(size.width / 1280f, size.height / 720f).coerceAtLeast(0.35f)
                val slideOffsetPx = when (d.side) {
                    "right" -> (1f - enter) * 46f * uiScale
                    "left" -> -(1f - enter) * 46f * uiScale
                    else -> 0f
                }

                if (resolvedPortrait != null) {
                    val (portrait, loaded) = resolvedPortrait
                    val frame = activeFrames.getOrNull(portraitFrameIndex) ?: portrait.defaultFrame
                    val usesLoopOffset = talkingNow && (resolvedAnim?.loopFrames?.isNotEmpty() == true)
                    val animOffX = if (usesLoopOffset) (resolvedAnim?.loopOffsetX ?: 0f) else (resolvedAnim?.idleOffsetX ?: 0f)
                    val animOffY = if (usesLoopOffset) (resolvedAnim?.loopOffsetY ?: 0f) else (resolvedAnim?.idleOffsetY ?: 0f)

                    val baseAnchorX = when (d.side) {
                        "right" -> (size.width * 0.78f - portrait.positionX * 0.35f * uiScale)
                            .coerceIn(size.width * 0.56f, size.width * 0.88f)
                        "center" -> (size.width * 0.50f + portrait.positionX * 0.35f * uiScale)
                            .coerceIn(size.width * 0.25f, size.width * 0.75f)
                        else -> (size.width * 0.22f + portrait.positionX * 0.35f * uiScale)
                            .coerceIn(size.width * 0.12f, size.width * 0.44f)
                    }
                    val anchorBottomY = (size.height * 0.72f + portrait.positionY * 0.30f * uiScale)
                        .coerceIn(size.height * 0.56f, size.height * 0.84f)

                    val targetH = (size.height * 0.46f * portrait.scale.coerceIn(0.45f, 2.2f))
                        .coerceIn(size.height * 0.24f, size.height * 0.68f)

                    drawDialoguePortraitSprite(
                        loaded = loaded,
                        frame = frame,
                        centerX = baseAnchorX + slideOffsetPx + animOffX * 0.55f * uiScale,
                        bottomY = anchorBottomY + animOffY * 0.55f * uiScale,
                        targetHeight = targetH,
                        flipX = portrait.flipX,
                        alpha = enter,
                        filterQuality = if (portrait.noAntialiasing) FilterQuality.None else FilterQuality.High
                    )
                } else if (stageFallback != null) {
                    val (ent, loaded) = stageFallback
                    val baseAnchorX = when (d.side) {
                        "right" -> size.width * 0.78f
                        "center" -> size.width * 0.50f
                        else -> size.width * 0.22f
                    }
                    drawDialoguePortraitSprite(
                        loaded = loaded,
                        frame = ent.previewFrame,
                        centerX = baseAnchorX + slideOffsetPx,
                        bottomY = size.height * 0.72f,
                        targetHeight = size.height * 0.44f,
                        flipX = ent.flipX,
                        alpha = enter,
                        filterQuality = FilterQuality.High
                    )
                }
            }
        }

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

            // Caja principal de texto: burbuja personalizada Sparrow (si existe) o cuadro nativo
            val hasCustomBubble = dialogueBubble != null && validBubbleBitmap != null
            val customPadX = if (hasCustomBubble && dialogueBubble != null) {
                (18f + (dialogueBubble.textOffsetX * 0.14f)).coerceIn(14f, 44f).dp
            } else {
                14.dp
            }
            val customPadY = if (hasCustomBubble && dialogueBubble != null) {
                (14f + (dialogueBubble.textOffsetY * 0.12f)).coerceIn(12f, 32f).dp
            } else {
                12.dp
            }

            if (hasCustomBubble && dialogueBubble != null && validBubbleBitmap != null) {
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawDialogueBubbleFrame(
                            loaded = validBubbleBitmap,
                            frame = bubbleFrameInfo ?: dialogueBubble.defaultFrame,
                            flipX = dialogueBubble.flipX xor (d.side == "right"),
                            filterQuality = if (dialogueBubble.noAntialiasing) FilterQuality.None else FilterQuality.High
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = customPadX, vertical = customPadY),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (d.side != "right") {
                            DialogueSpeakerAvatar(
                                iconBitmap = iconBmp,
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
                                iconBitmap = iconBmp,
                                speakerTitle = speakerTitle,
                                accent = boxBorderColor,
                                flipHorizontal = true
                            )
                        }
                    }
                }
            } else {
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
                                iconBitmap = iconBmp,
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
                                iconBitmap = iconBmp,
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
}

private fun DrawScope.drawDialogueBubbleFrame(
    loaded: LoadedEntityBitmap,
    frame: SparrowFrameInfo?,
    flipX: Boolean,
    filterQuality: FilterQuality
) {
    val bmp = loaded.bitmap
    if (bmp.asAndroidBitmap().isRecycled) return
    val scaleRatioX = bmp.width.toFloat() / loaded.origWidth.coerceAtLeast(1).toFloat()
    val scaleRatioY = bmp.height.toFloat() / loaded.origHeight.coerceAtLeast(1).toFloat()

    if (frame != null && frame.found && frame.width > 0 && frame.height > 0) {
        val srcX = (frame.x * scaleRatioX).roundToInt().coerceIn(0, bmp.width - 1)
        val srcY = (frame.y * scaleRatioY).roundToInt().coerceIn(0, bmp.height - 1)
        val srcW = (frame.width * scaleRatioX).roundToInt().coerceIn(1, bmp.width - srcX)
        val srcH = (frame.height * scaleRatioY).roundToInt().coerceIn(1, bmp.height - srcY)
        val dstW = size.width.roundToInt().coerceAtLeast(2)
        val dstH = size.height.roundToInt().coerceAtLeast(2)

        withTransform({
            if (flipX) {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
            }
            if (frame.rotated) {
                rotate(-90f, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
            }
        }) {
            drawImage(
                image = bmp,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset(0, 0),
                dstSize = IntSize(dstW, dstH),
                alpha = 0.96f,
                filterQuality = filterQuality
            )
        }
    } else {
        val dstW = size.width.roundToInt().coerceAtLeast(2)
        val dstH = size.height.roundToInt().coerceAtLeast(2)
        withTransform({
            if (flipX) {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
            }
        }) {
            drawImage(
                image = bmp,
                srcOffset = IntOffset(0, 0),
                srcSize = IntSize(bmp.width, bmp.height),
                dstOffset = IntOffset(0, 0),
                dstSize = IntSize(dstW, dstH),
                alpha = 0.96f,
                filterQuality = filterQuality
            )
        }
    }
}

private fun DrawScope.drawDialoguePortraitSprite(
    loaded: LoadedEntityBitmap,
    frame: SparrowFrameInfo?,
    centerX: Float,
    bottomY: Float,
    targetHeight: Float,
    flipX: Boolean,
    alpha: Float,
    filterQuality: FilterQuality
) {
    val bmp = loaded.bitmap
    if (bmp.asAndroidBitmap().isRecycled) return
    val scaleRatioX = bmp.width.toFloat() / loaded.origWidth.coerceAtLeast(1).toFloat()
    val scaleRatioY = bmp.height.toFloat() / loaded.origHeight.coerceAtLeast(1).toFloat()

    if (frame != null && frame.found && frame.width > 0 && frame.height > 0) {
        val srcX = (frame.x * scaleRatioX).roundToInt().coerceIn(0, bmp.width - 1)
        val srcY = (frame.y * scaleRatioY).roundToInt().coerceIn(0, bmp.height - 1)
        val srcW = (frame.width * scaleRatioX).roundToInt().coerceIn(1, bmp.width - srcX)
        val srcH = (frame.height * scaleRatioY).roundToInt().coerceIn(1, bmp.height - srcY)

        val visW = if (frame.rotated) frame.height else frame.width
        val visH = if (frame.rotated) frame.width else frame.height
        val logicalW = frame.frameWidth.coerceAtLeast(visW).toFloat().coerceAtLeast(1f)
        val logicalH = frame.frameHeight.coerceAtLeast(visH).toFloat().coerceAtLeast(1f)
        val fit = targetHeight / logicalH

        val boxW = logicalW * fit
        val boxH = logicalH * fit
        val boxLeft = centerX - boxW * 0.5f
        val boxTop = bottomY - boxH

        val visDrawW = visW * fit
        val visDrawH = visH * fit
        val visLeft = boxLeft + (-frame.frameX * fit)
        val visTop = boxTop + (-frame.frameY * fit)
        val frameCenterX = visLeft + visDrawW * 0.5f
        val frameCenterY = visTop + visDrawH * 0.5f

        val dstW = (frame.width * fit).roundToInt().coerceAtLeast(2)
        val dstH = (frame.height * fit).roundToInt().coerceAtLeast(2)
        val dstLeft = (frameCenterX - dstW * 0.5f).roundToInt()
        val dstTop = (frameCenterY - dstH * 0.5f).roundToInt()

        withTransform({
            if (flipX) {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(centerX, bottomY - boxH * 0.5f))
            }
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
                filterQuality = filterQuality
            )
        }
    } else {
        val fit = targetHeight / bmp.height.coerceAtLeast(1).toFloat()
        val dstW = (bmp.width * fit).roundToInt().coerceAtLeast(2)
        val dstH = (bmp.height * fit).roundToInt().coerceAtLeast(2)
        val dstLeft = (centerX - dstW * 0.5f).roundToInt()
        val dstTop = (bottomY - dstH).roundToInt()
        withTransform({
            if (flipX) {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(centerX, bottomY - dstH * 0.5f))
            }
        }) {
            drawImage(
                image = bmp,
                srcOffset = IntOffset(0, 0),
                srcSize = IntSize(bmp.width, bmp.height),
                dstOffset = IntOffset(dstLeft, dstTop),
                dstSize = IntSize(dstW, dstH),
                alpha = alpha.coerceIn(0f, 1f),
                filterQuality = filterQuality
            )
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
