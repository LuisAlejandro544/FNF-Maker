// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayWorldRenderer.kt
// Propósito: Funciones de extensión sobre `DrawScope` para dibujar a 60 FPS sin recomposiciones
// las capas del gameplay: mundo con cámara Lua/shake y sprites Sparrow/Animate, popups SVG
// (`SICK!`/`GOOD!`/`BAD`/`MISS`), receptores con `strumOverrides`, notas con colas sustain,
// destellos `Note Splash` y elementos HUD dinámicos creados por scripts.

package com.funkyanvil.mobile.ui.screens.gameplay

import android.graphics.Paint
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.funkyanvil.mobile.GameplayFrameState
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.MobileControlMode
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun DrawScope.drawGameplaySceneLayer(
    frameState: GameplayFrameState,
    nowNs: Long,
    u: Float,
    compiledBitmapsByIndex: List<LoadedEntityBitmap?>,
    ratingBitmaps: Map<Int, ImageBitmap>,
    ratingPool: RatingPopupPoolHolder,
    dynamicTextPaint: Paint
) {
    val shakePhase = (frameState.songPosMs * 0.08).toFloat()
    val shakeX = sin(shakePhase) * frameState.cameraShake * u
    val shakeY = cos(shakePhase * 1.3f) * frameState.cameraShake * u
    val pivot = Offset(size.width * 0.5f, size.height * 0.5f)
    val camTransX = pivot.x - frameState.cameraX * u
    val camTransY = pivot.y - frameState.cameraY * u

    withTransform({
        translate(shakeX, shakeY)
        scale(frameState.cameraZoom, frameState.cameraZoom, pivot = pivot)
        translate(camTransX, camTransY)
    }) {
        // 1. Dibujar entidades compiladas en Z-order usando índice pre-resuelto O(1)
        val entCount = frameState.entityCount
        val inGameOver = frameState.gameOver
        val playerIdx = frameState.activePlayerIdx

        // En Game Over oscurecemos primero el escenario para dejar al jugador en foco estilo FNF
        val passLimit = if (inGameOver) 2 else 1
        for (pass in 0 until passLimit) {
            if (pass == 1) {
                drawRect(
                    color = Color.Black.copy(alpha = 0.88f),
                    topLeft = Offset(-2000f, -2000f),
                    size = Size(6000f, 6000f)
                )
            }
            for (i in 0 until entCount) {
                val ent = frameState.entitiesPool[i]
                if (ent.retired || !ent.visible || ent.opacity <= 0.01f) continue
                if (ent.roleCode == 0 && frameState.videoActive && frameState.videoPhase == 2 && frameState.videoLayer == 0) continue
                val isPlayerEnt = (i == playerIdx) || (playerIdx < 0 && ent.roleCode == 2)
                if (inGameOver) {
                    if (pass == 0 && isPlayerEnt) continue
                    if (pass == 1 && !isPlayerEnt) continue
                }

                val cx = ent.x * u
                val cy = ent.y * u
                val w = ent.width * ent.scale * u
                val h = ent.height * ent.scale * u
                val left = cx - w / 2f
                val top = cy - h / 2f
                val rawLoaded = compiledBitmapsByIndex.getOrNull(i)?.pageAt(ent.pageIndex)
                val loaded = if (rawLoaded != null && !rawLoaded.bitmap.asAndroidBitmap().isRecycled) {
                    rawLoaded
                } else {
                    null
                }

                // Foco azul/celeste bajo el jugador durante Game Over (y ligera inclinación si es DeathLoop)
                val deathTiltDeg = if (inGameOver && isPlayerEnt && !ent.hasFrame && frameState.gameOverPhase >= 2) {
                    -14f
                } else {
                    0f
                }
                if (inGameOver && isPlayerEnt) {
                    drawOval(
                        color = if (frameState.gameOverPhase == 3) {
                            StudioColors.AccentEmerald.copy(alpha = 0.25f)
                        } else {
                            Color(0xFF3B82F6).copy(alpha = 0.22f)
                        },
                        topLeft = Offset(cx - w * 0.42f, top + h * 0.80f),
                        size = Size(w * 0.84f, h * 0.16f)
                    )
                }

                val deathFilter = if (inGameOver && isPlayerEnt && !ent.hasFrame) {
                    ColorFilter.tint(Color(0xFF93C5FD), BlendMode.Modulate)
                } else {
                    null
                }

                withTransform({
                    val totalRot = ent.rotationDeg + deathTiltDeg
                    if (totalRot != 0f) {
                        rotate(totalRot, pivot = Offset(cx, cy))
                    }
                    if (ent.flipX) {
                        scale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx, cy))
                    }
                }) {
                    if (loaded != null) {
                        val bmp = loaded.bitmap
                        val scaleRatioX = bmp.width.toFloat() / loaded.origWidth.toFloat()
                        val scaleRatioY = bmp.height.toFloat() / loaded.origHeight.toFloat()

                        if (ent.hasFrame && ent.atlasW > 0 && ent.atlasH > 0) {
                            val srcX = (ent.atlasX * scaleRatioX).roundToInt().coerceIn(0, bmp.width - 1)
                            val srcY = (ent.atlasY * scaleRatioY).roundToInt().coerceIn(0, bmp.height - 1)
                            val srcW = (ent.atlasW * scaleRatioX).roundToInt().coerceIn(1, bmp.width - srcX)
                            val srcH = (ent.atlasH * scaleRatioY).roundToInt().coerceIn(1, bmp.height - srcY)

                            val visW = if (ent.frameRotated) ent.atlasH else ent.atlasW
                            val visH = if (ent.frameRotated) ent.atlasW else ent.atlasH
                            val logicalW = ent.logicalW.coerceAtLeast(visW).toFloat().coerceAtLeast(1f)
                            val logicalH = ent.logicalH.coerceAtLeast(visH).toFloat().coerceAtLeast(1f)
                            val fit = min(w / logicalW, h / logicalH)

                            val boxW = logicalW * fit
                            val boxH = logicalH * fit
                            val boxLeft = cx - boxW / 2f
                            val boxTop = (top + h) - boxH

                            val visDrawW = visW * fit
                            val visDrawH = visH * fit
                            val visLeft = boxLeft + (-ent.offX * fit)
                            val visTop = boxTop + (-ent.offY * fit)
                            val frameCenterX = visLeft + visDrawW / 2f
                            val frameCenterY = visTop + visDrawH / 2f

                            val dstW = (ent.atlasW * fit).roundToInt().coerceAtLeast(2)
                            val dstH = (ent.atlasH * fit).roundToInt().coerceAtLeast(2)
                            val dstLeft = (frameCenterX - dstW / 2f).roundToInt()
                            val dstTop = (frameCenterY - dstH / 2f).roundToInt()

                            withTransform({
                                if (ent.frameRotated) {
                                    rotate(-90f, pivot = Offset(frameCenterX, frameCenterY))
                                }
                            }) {
                                drawImage(
                                    image = bmp,
                                    srcOffset = IntOffset(srcX, srcY),
                                    srcSize = IntSize(srcW, srcH),
                                    dstOffset = IntOffset(dstLeft, dstTop),
                                    dstSize = IntSize(dstW, dstH),
                                    alpha = ent.opacity.coerceIn(0f, 1f),
                                    colorFilter = deathFilter,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        } else {
                            drawImage(
                                image = bmp,
                                srcOffset = IntOffset(0, 0),
                                srcSize = IntSize(bmp.width, bmp.height),
                                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                dstSize = IntSize(w.roundToInt().coerceAtLeast(2), h.roundToInt().coerceAtLeast(2)),
                                alpha = ent.opacity.coerceIn(0f, 1f),
                                colorFilter = deathFilter,
                                filterQuality = if (ent.roleCode == 0 || entCount <= 20) FilterQuality.High else FilterQuality.Medium
                            )
                        }
                    } else {
                        val boxColor = when (ent.roleCode) {
                            0 -> Color(0xFF172033)
                            1 -> StudioColors.AccentCoral.copy(alpha = 0.28f)
                            2 -> StudioColors.AccentCyan.copy(alpha = 0.28f)
                            else -> StudioColors.AccentIndigo.copy(alpha = 0.25f)
                        }
                        drawRect(
                            color = boxColor,
                            topLeft = Offset(left, top),
                            size = Size(w, h)
                        )
                        drawRect(
                            color = StudioColors.BorderSubtle.copy(alpha = ent.opacity),
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            style = Stroke(width = 2f)
                        )
                    }
                }
            }
        }

        // 1.5 Gráficos y textos dinámicos de mundo creados por scripts (`makeGraphic`)
        if (!inGameOver) {
            for (i in 0 until frameState.dynamicCount) {
                val item = frameState.dynamicPool[i]
                if (!item.isHud && item.visible && item.opacity > 0.01f) {
                    drawDynamicItem(item, scale = u, textPaint = dynamicTextPaint)
                }
            }
        }

        // 1.6 Popups SVG de calificación (`SICK!`, `GOOD!`, `BAD`, `MISS`) siguiendo al jugador en vivo cada frame
        var hasActiveRating = false
        for (rIdx in ratingPool.slots.indices) {
            if (ratingPool.slots[rIdx].active) {
                hasActiveRating = true
                break
            }
        }
        if (hasActiveRating && !inGameOver) {
            val anchor = ratingPool.livePlayerAnchor
            resolveLivePlayerAnchor(frameState, anchor)
            val baseOffsetX = anchor.sideSign * (anchor.width * 0.32f).coerceIn(68f, 155f)
            val baseOffsetY = -(anchor.height * 0.22f).coerceIn(48f, 118f)

            for (rIdx in ratingPool.slots.indices) {
                val slot = ratingPool.slots[rIdx]
                if (!slot.active) continue
                val ageSec = ((nowNs - slot.startNano) / 1_000_000_000.0).toFloat()
                if (ageSec >= 0.68f) {
                    slot.active = false
                    continue
                }
                val popScale = if (ageSec < 0.08f) {
                    1.28f - (ageSec / 0.08f) * 0.28f
                } else {
                    1f
                }
                val alpha = if (ageSec > 0.38f) {
                    (1f - (ageSec - 0.38f) / 0.30f).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val worldX = anchor.x + baseOffsetX + slot.jitterX + anchor.sideSign * 18f * ageSec
                val worldY = anchor.y + baseOffsetY + slot.jitterY - 115f * ageSec + 260f * ageSec * ageSec
                val curX = worldX * u
                val curY = worldY * u

                val ratingBmp = ratingBitmaps[slot.ratingCode]
                if (ratingBmp != null) {
                    val drawW = 190f * u * popScale
                    val drawH = 72f * u * popScale
                    drawImage(
                        image = ratingBmp,
                        dstOffset = IntOffset(
                            (curX - drawW / 2f).roundToInt(),
                            (curY - drawH / 2f).roundToInt()
                        ),
                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(2), drawH.roundToInt().coerceAtLeast(2)),
                        alpha = alpha,
                        filterQuality = FilterQuality.High
                    )
                } else {
                    val label = when (slot.ratingCode) {
                        1 -> "SICK!"
                        2 -> "GOOD!"
                        3 -> "BAD"
                        else -> "MISS"
                    }
                    val colorRgb = when (slot.ratingCode) {
                        1 -> 0x22D3EE
                        2 -> 0x34D399
                        3 -> 0xF59E0B
                        else -> 0xFB7185
                    }
                    val alphaInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
                    val prevAlign = dynamicTextPaint.textAlign
                    dynamicTextPaint.textAlign = Paint.Align.CENTER
                    dynamicTextPaint.color = (alphaInt shl 24) or colorRgb
                    dynamicTextPaint.textSize = (36f * u * popScale).coerceAtLeast(14f)
                    drawContext.canvas.nativeCanvas.drawText(label, curX, curY, dynamicTextPaint)
                    dynamicTextPaint.textAlign = prevAlign
                }
            }
        }
    }

    // 1.8 Flash en capa de mundo/escenario (debajo de strums y HUD)
    if (!frameState.flashOverHud && frameState.flashAlpha > 0.002f) {
        drawRect(
            color = Color(frameState.flashColorArgb).copy(alpha = frameState.flashAlpha.coerceIn(0f, 1f)),
            topLeft = Offset.Zero,
            size = size
        )
    }
}

/**
 * Dibuja la viñeta / brillo lateral que sigue el encuadre de la cámara durante gameplay,
 * modulando intensidad y anchura con el pulso del beat (`beatPhase`) y el `cameraShake`.
 */
internal fun DrawScope.drawCameraSideVignette(frameState: GameplayFrameState) {
    val baseAlpha = frameState.vignetteAlpha.coerceIn(0f, 1f)
    if (baseAlpha <= 0.004f || size.width <= 4f || size.height <= 4f) return

    val pulseAmount = frameState.vignettePulse.coerceIn(0f, 1f)
    val beatCurve = (1f - frameState.beatPhase.coerceIn(0f, 1f)).let { it * it }
    val shakeBoost = (frameState.cameraShake / 12f).coerceIn(0f, 0.45f)

    val effAlpha = (baseAlpha * (1f + pulseAmount * (beatCurve * 0.42f + shakeBoost * 0.35f))).coerceIn(0f, 1f)
    val baseWidthFrac = frameState.vignetteWidth.coerceIn(0.04f, 0.50f)
    val effEdgeW = (size.width * (baseWidthFrac * (1f + pulseAmount * beatCurve * 0.14f)).coerceIn(0.04f, 0.52f))
        .coerceAtLeast(2f)
    val topBandH = (size.height * 0.14f).coerceAtLeast(2f)
    val edgeColor = Color(frameState.vignetteColorArgb)

    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(edgeColor.copy(alpha = effAlpha), Color.Transparent),
            startX = 0f,
            endX = effEdgeW
        ),
        topLeft = Offset.Zero,
        size = Size(effEdgeW, size.height)
    )
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, edgeColor.copy(alpha = effAlpha)),
            startX = size.width - effEdgeW,
            endX = size.width
        ),
        topLeft = Offset(size.width - effEdgeW, 0f),
        size = Size(effEdgeW, size.height)
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(edgeColor.copy(alpha = effAlpha * 0.28f), Color.Transparent),
            startY = 0f,
            endY = topBandH
        ),
        topLeft = Offset.Zero,
        size = Size(size.width, topBandH)
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, edgeColor.copy(alpha = effAlpha * 0.28f)),
            startY = size.height - topBandH,
            endY = size.height
        ),
        topLeft = Offset(0f, size.height - topBandH),
        size = Size(size.width, topBandH)
    )
}

internal fun DrawScope.drawClassicHitboxColumns(
    frameState: GameplayFrameState,
    pressedMask: Int,
    lanePalettes: List<ArrowLanePalette>
) {
    if (frameState.controlMode != MobileControlMode.ClassicHitbox.key) return
    val arrowsAlpha = if (frameState.arrowsVisible) frameState.arrowsOpacity.coerceIn(0f, 1f) else 0f
    if (arrowsAlpha <= 0.01f) return
    val colW = size.width / 4f
    for (lane in 0..3) {
        val active = (pressedMask and (1 shl lane)) != 0 ||
            (frameState.holdingLanesMask and (1 shl lane)) != 0
        val col = lanePalettes.getOrNull(lane)?.bodyColor ?: StudioColors.LaneColors[lane]
        drawRect(
            color = col.copy(alpha = (if (active) 0.22f else 0.03f) * arrowsAlpha),
            topLeft = Offset(lane * colW, 0f),
            size = Size(colW, size.height)
        )
        if (lane < 3) {
            val divX = (lane + 1) * colW
            drawLine(
                color = Color.White.copy(alpha = 0.14f * arrowsAlpha),
                start = Offset(divX, 0f),
                end = Offset(divX, size.height),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

internal fun DrawScope.drawStrumsNotesAndSplashes(
    frameState: GameplayFrameState,
    pressedMask: Int,
    nowNs: Long,
    u: Float,
    offsetX: Float,
    offsetY: Float,
    arrowBitmaps: Map<Int, ImageBitmap>,
    receptorBitmaps: Map<Int, ImageBitmap>,
    hurtArrowXBitmap: ImageBitmap?,
    noteSplashBitmap: ImageBitmap?,
    noteSplash: NoteSplashSnapshot = NoteSplashSnapshot(),
    customSplashBitmap: LoadedEntityBitmap? = null,
    splashPool: SplashPoolHolder,
    lanePalettes: List<ArrowLanePalette>,
    dynamicTextPaint: Paint
) {
    if (frameState.gameOver) return
    val classicMode = frameState.controlMode == MobileControlMode.ClassicHitbox.key
    val useDownscrollTactileLayout = !classicMode

    val baseOppY = offsetY + (if (useDownscrollTactileLayout) 100f else if (frameState.downscroll) 575f else 118f) * u
    val basePlrY = offsetY + (if (useDownscrollTactileLayout) 595f else if (frameState.downscroll) 575f else 118f) * u
    val oppDownscroll = if (useDownscrollTactileLayout) false else frameState.downscroll
    val plrDownscroll = if (useDownscrollTactileLayout) true else frameState.downscroll

    val oppNoteSize = (if (useDownscrollTactileLayout) 58f else 84f) * u
    val plrNoteSize = (if (useDownscrollTactileLayout) 98f else 84f) * u
    val globalArrowsAlpha = if (frameState.arrowsVisible) frameState.arrowsOpacity.coerceIn(0f, 1f) else 0f

    // 2. Carriles y receptores (aplica strumOverrides modchart 0..7 y visibilidad/opacidad global de flechas)
    if (globalArrowsAlpha > 0.01f) {
        for (dir in 0..3) {
            val oppOverride = frameState.strumOverrides[dir]
            val plrOverride = frameState.strumOverrides[4 + dir]

            val oppX = offsetX + resolveOpponentLaneBaseX(dir, useDownscrollTactileLayout, u) + oppOverride.offsetX * u
            val oppY = baseOppY + oppOverride.offsetY * u
            val plrX = offsetX + resolvePlayerLaneBaseX(dir, useDownscrollTactileLayout, u) + plrOverride.offsetX * u
            val plrY = basePlrY + plrOverride.offsetY * u

            val coloredBmp = arrowBitmaps[dir]
            val neutralBmp = receptorBitmaps[dir] ?: coloredBmp
            val laneColor = lanePalettes.getOrNull(dir)?.bodyColor ?: StudioColors.LaneColors[dir]

            val oppHolding = (frameState.opponentHoldingLanesMask and (1 shl dir)) != 0
            val oppAlpha = ((if (oppHolding) 0.98f else 0.72f) * oppOverride.alpha * globalArrowsAlpha).coerceIn(0f, 1f)
            if (oppAlpha > 0.01f) {
                drawReceptor(
                    center = Offset(oppX, oppY),
                    sizePx = oppNoteSize * (if (oppHolding) 1.06f else 0.94f) * oppOverride.scale,
                    angleDeg = oppOverride.angle,
                    color = if (oppHolding) laneColor else Color(0xFF94A3B8),
                    bitmap = if (oppHolding) coloredBmp else neutralBmp,
                    alpha = oppAlpha
                )
            }

            val isPressed = (pressedMask and (1 shl dir)) != 0
            val isHolding = (frameState.holdingLanesMask and (1 shl dir)) != 0
            val showColoredPlayer = isPressed || isHolding
            val playerScale = when {
                isHolding -> 1.08f
                isPressed -> 0.92f
                else -> 1f
            } * plrOverride.scale
            val plrAlpha = (when {
                isHolding -> 1f
                isPressed -> 0.96f
                else -> 0.86f
            } * plrOverride.alpha * globalArrowsAlpha).coerceIn(0f, 1f)

            if (plrAlpha > 0.01f) {
                drawReceptor(
                    center = Offset(plrX, plrY),
                    sizePx = plrNoteSize * playerScale,
                    angleDeg = plrOverride.angle,
                    color = if (showColoredPlayer) laneColor else Color(0xFF94A3B8),
                    bitmap = if (showColoredPlayer) coloredBmp else neutralBmp,
                    alpha = plrAlpha
                )
            }
        }

        // 3. Notas visibles y colas sustain desplazándose hasta consumirse en el receptor
        val pxPerMs = 0.44f * frameState.scrollSpeed.toFloat() * u
        val noteCount = frameState.visibleNoteCount
        val curSongPosMs = frameState.songPosMs
        for (i in 0 until noteCount) {
            val note = frameState.notesPool[i]
            val dir = note.direction.coerceIn(0, 3)
            val strumOv = frameState.strumOverrides[if (note.isPlayer) 4 + dir else dir]
            val noteAlpha = (strumOv.alpha * globalArrowsAlpha).coerceIn(0f, 1f)
            if (noteAlpha <= 0.01f) continue

            val baseNoteX = if (note.isPlayer) {
                resolvePlayerLaneBaseX(dir, useDownscrollTactileLayout, u)
            } else {
                resolveOpponentLaneBaseX(dir, useDownscrollTactileLayout, u)
            }
            val noteX = offsetX + baseNoteX + strumOv.offsetX * u
            val receptorY = (if (note.isPlayer) basePlrY else baseOppY) + strumOv.offsetY * u
            val laneDownscroll = if (note.isPlayer) plrDownscroll else oppDownscroll
            val notePxSize = (if (note.isPlayer) plrNoteSize else oppNoteSize) * strumOv.scale

            val headDeltaMs = (note.timeMs - curSongPosMs).toFloat()
            val tailEndDeltaMs = (note.timeMs + note.sustainMs - curSongPosMs).toFloat()
            val headY = if (laneDownscroll) {
                receptorY - headDeltaMs * pxPerMs
            } else {
                receptorY + headDeltaMs * pxPerMs
            }
            val tailEndY = if (laneDownscroll) {
                receptorY - tailEndDeltaMs * pxPerMs
            } else {
                receptorY + tailEndDeltaMs * pxPerMs
            }

            val anchorY = if (note.headHit) receptorY else headY
            val minY = minOf(anchorY, tailEndY)
            val maxY = maxOf(anchorY, tailEndY)
            if (maxY < -notePxSize || minY > size.height + notePxSize) continue

            val palette = lanePalettes.getOrNull(dir)
            val bodyColor = palette?.bodyColor ?: StudioColors.LaneColors[dir]
            val coreColor = palette?.coreColor ?: Color.White

            if (note.sustainMs > 45.0) {
                val tailTop = if (laneDownscroll) tailEndY else anchorY
                val tailBottom = if (laneDownscroll) anchorY else tailEndY
                val tailHeight = tailBottom - tailTop
                if (tailHeight > 2f) {
                    val bodyWidth = notePxSize * 0.30f
                    val coreWidth = notePxSize * 0.11f
                    drawRoundRect(
                        color = bodyColor.copy(alpha = (if (note.headHit) 0.84f else 0.64f) * noteAlpha),
                        topLeft = Offset(noteX - bodyWidth / 2f, tailTop),
                        size = Size(bodyWidth, tailHeight),
                        cornerRadius = CornerRadius(bodyWidth * 0.45f, bodyWidth * 0.45f)
                    )
                    drawRoundRect(
                        color = coreColor.copy(alpha = (if (note.headHit) 0.58f else 0.36f) * noteAlpha),
                        topLeft = Offset(noteX - coreWidth / 2f, tailTop),
                        size = Size(coreWidth, tailHeight),
                        cornerRadius = CornerRadius(coreWidth * 0.5f, coreWidth * 0.5f)
                    )
                }
            }

            if (!note.headHit) {
                val isHazardX = note.noteKindCode == 1 || note.noteKindCode == 2
                val isInstakill = note.noteKindCode == 2
                val isDodge = note.noteKindCode == 3
                val bmp = if (isHazardX) hurtArrowXBitmap else arrowBitmaps[dir]
                withTransform({
                    if (strumOv.angle != 0f) {
                        rotate(strumOv.angle, pivot = Offset(noteX, headY))
                    }
                }) {
                    if (isDodge) {
                        drawCircle(
                            color = StudioColors.AccentAmber.copy(alpha = 0.72f * noteAlpha),
                            radius = notePxSize * 0.52f,
                            center = Offset(noteX, headY),
                            style = Stroke(width = 4.dp.toPx())
                        )
                    } else if (isInstakill) {
                        drawCircle(
                            color = Color(0xFFFF1744).copy(alpha = 0.65f * noteAlpha),
                            radius = notePxSize * 0.54f,
                            center = Offset(noteX, headY),
                            style = Stroke(width = 4.5.dp.toPx())
                        )
                    }

                    if (bmp != null) {
                        val half = notePxSize / 2f
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset((noteX - half).roundToInt(), (headY - half).roundToInt()),
                            dstSize = IntSize(notePxSize.roundToInt().coerceAtLeast(2), notePxSize.roundToInt().coerceAtLeast(2)),
                            alpha = noteAlpha,
                            colorFilter = if (isInstakill) {
                                ColorFilter.tint(Color(0xFF991B1B), BlendMode.Modulate)
                            } else {
                                null
                            }
                        )
                    } else if (isHazardX) {
                        val halfCross = notePxSize * 0.34f
                        val xColor = (if (isInstakill) Color(0xFFFF1744) else StudioColors.AccentCoral).copy(alpha = noteAlpha)
                        drawCircle(
                            color = Color(0xFF1F070A).copy(alpha = 0.9f * noteAlpha),
                            radius = notePxSize * 0.43f,
                            center = Offset(noteX, headY)
                        )
                        drawLine(
                            color = xColor,
                            start = Offset(noteX - halfCross, headY - halfCross),
                            end = Offset(noteX + halfCross, headY + halfCross),
                            strokeWidth = 6.dp.toPx()
                        )
                        drawLine(
                            color = xColor,
                            start = Offset(noteX + halfCross, headY - halfCross),
                            end = Offset(noteX - halfCross, headY + halfCross),
                            strokeWidth = 6.dp.toPx()
                        )
                    } else {
                        drawCircle(
                            color = bodyColor.copy(alpha = noteAlpha),
                            radius = notePxSize * 0.4f,
                            center = Offset(noteX, headY)
                        )
                    }
                }
            }
        }

        // 4. Destellos de chispas (`Note Splash`) animados (Sparrow/Animate/V-Slice/Codename) o SVG fallback
        if (noteSplash.enabled) {
            val validCustomSplash = customSplashBitmap?.takeIf { !it.bitmap.asAndroidBitmap().isRecycled }
            val splashQuality = if (noteSplash.antialiasing) FilterQuality.High else FilterQuality.None
            val globalSplashScale = noteSplash.scale.coerceIn(0.2f, 4f)
            val globalSplashAlpha = noteSplash.alpha.coerceIn(0f, 1f)

            for (sIdx in splashPool.slots.indices) {
                val slot = splashPool.slots[sIdx]
                if (!slot.active) continue
                val ageSec = ((nowNs - slot.startNano) / 1_000_000_000.0).toFloat()
                val lane = slot.lane.coerceIn(0, 3)
                val plrOv = frameState.strumOverrides[4 + lane]
                val baseSplashX = offsetX + resolvePlayerLaneBaseX(lane, useDownscrollTactileLayout, u) + plrOv.offsetX * u
                val baseSplashY = basePlrY + plrOv.offsetY * u
                val laneColor = lanePalettes.getOrNull(lane)?.splashColor ?: StudioColors.LaneColors[lane]

                val variants = noteSplash.laneVariants.getOrNull(lane)
                if (noteSplash.hasCustomAtlas && validCustomSplash != null && !variants.isNullOrEmpty()) {
                    val safeVarIdx = ((slot.variantIndex % variants.size) + variants.size) % variants.size
                    val variant = variants[safeVarIdx]
                    if (variant.frames.isEmpty()) {
                        slot.active = false
                        continue
                    }
                    val fps = (if (variant.fps > 1f) variant.fps else noteSplash.fps).coerceIn(4f, 120f)
                    val durationSec = variant.frames.size.toFloat() / fps
                    if (ageSec >= durationSec) {
                        slot.active = false
                        continue
                    }
                    val frameIdx = (ageSec * fps).toInt().coerceIn(0, variant.frames.lastIndex)
                    val frame = variant.frames[frameIdx]
                    if (!frame.found || frame.width <= 0 || frame.height <= 0) continue

                    val splashAlpha = (globalSplashAlpha * plrOv.alpha * globalArrowsAlpha).coerceIn(0f, 1f)
                    if (splashAlpha <= 0.005f) continue

                    val splashX = baseSplashX + (noteSplash.offsetX + variant.offsetX) * u
                    val splashY = baseSplashY + (noteSplash.offsetY + variant.offsetY) * u

                    val bmp = validCustomSplash.bitmap
                    val scaleRatioX = bmp.width.toFloat() / validCustomSplash.origWidth.coerceAtLeast(1).toFloat()
                    val scaleRatioY = bmp.height.toFloat() / validCustomSplash.origHeight.coerceAtLeast(1).toFloat()
                    val srcX = (frame.x * scaleRatioX).roundToInt().coerceIn(0, bmp.width - 1)
                    val srcY = (frame.y * scaleRatioY).roundToInt().coerceIn(0, bmp.height - 1)
                    val srcW = (frame.width * scaleRatioX).roundToInt().coerceIn(1, bmp.width - srcX)
                    val srcH = (frame.height * scaleRatioY).roundToInt().coerceIn(1, bmp.height - srcY)

                    val visW = if (frame.rotated) frame.height else frame.width
                    val visH = if (frame.rotated) frame.width else frame.height
                    val logicalW = frame.frameWidth.coerceAtLeast(visW).toFloat().coerceAtLeast(1f)
                    val logicalH = frame.frameHeight.coerceAtLeast(visH).toFloat().coerceAtLeast(1f)
                    val boxSize = plrNoteSize * 2.15f * globalSplashScale * plrOv.scale
                    val fit = boxSize / maxOf(logicalW, logicalH)

                    val boxW = logicalW * fit
                    val boxH = logicalH * fit
                    val boxLeft = splashX - boxW * 0.5f
                    val boxTop = splashY - boxH * 0.5f
                    val visLeft = boxLeft + (-frame.frameX * fit)
                    val visTop = boxTop + (-frame.frameY * fit)
                    val frameCenterX = visLeft + (visW * fit) * 0.5f
                    val frameCenterY = visTop + (visH * fit) * 0.5f

                    val dstW = (frame.width * fit).roundToInt().coerceAtLeast(2)
                    val dstH = (frame.height * fit).roundToInt().coerceAtLeast(2)
                    val dstLeft = (frameCenterX - dstW * 0.5f).roundToInt()
                    val dstTop = (frameCenterY - dstH * 0.5f).roundToInt()

                    withTransform({
                        if (plrOv.angle != 0f) {
                            rotate(plrOv.angle, pivot = Offset(splashX, splashY))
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
                            alpha = splashAlpha,
                            colorFilter = if (noteSplash.tintByLane) {
                                ColorFilter.tint(laneColor, BlendMode.Modulate)
                            } else {
                                null
                            },
                            filterQuality = splashQuality
                        )
                    }
                } else {
                    if (ageSec >= 0.28f) {
                        slot.active = false
                        continue
                    }
                    val progress = (ageSec / 0.28f).coerceIn(0f, 1f)
                    val splashAlpha = ((1f - progress * progress) * globalSplashAlpha * plrOv.alpha * globalArrowsAlpha).coerceIn(0f, 1f)
                    val splashSize = plrNoteSize * (1.25f + progress * 0.85f) * globalSplashScale * plrOv.scale
                    val splashX = baseSplashX + noteSplash.offsetX * u
                    val splashY = baseSplashY + noteSplash.offsetY * u

                    if (noteSplashBitmap != null) {
                        val halfSplash = splashSize / 2f
                        withTransform({
                            rotate(slot.angleOffset + progress * 35f + plrOv.angle, pivot = Offset(splashX, splashY))
                        }) {
                            drawImage(
                                image = noteSplashBitmap,
                                dstOffset = IntOffset((splashX - halfSplash).roundToInt(), (splashY - halfSplash).roundToInt()),
                                dstSize = IntSize(splashSize.roundToInt().coerceAtLeast(4), splashSize.roundToInt().coerceAtLeast(4)),
                                alpha = splashAlpha * 0.94f,
                                colorFilter = if (noteSplash.tintByLane) {
                                    ColorFilter.tint(laneColor, BlendMode.Modulate)
                                } else {
                                    null
                                },
                                filterQuality = splashQuality
                            )
                        }
                    } else {
                        drawCircle(
                            color = laneColor.copy(alpha = splashAlpha * 0.7f),
                            radius = splashSize * 0.45f,
                            center = Offset(splashX, splashY),
                            style = Stroke(width = 6f * (1f - progress))
                        )
                    }
                }
            }
        }
    }

    // 5. Gráficos y textos HUD creados dinámicamente desde scripts (`makeHudGraphic`, `makeText`)
    val globalHudOpacity = frameState.hudOpacity.coerceIn(0f, 1f)
    if (frameState.hudVisible && globalHudOpacity > 0.01f) {
        for (i in 0 until frameState.dynamicCount) {
            val item = frameState.dynamicPool[i]
            if (item.isHud && item.visible && item.opacity > 0.01f) {
                drawDynamicItem(
                    item = item,
                    scale = u,
                    textPaint = dynamicTextPaint,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    opacityScale = globalHudOpacity
                )
            }
        }
    }
}
