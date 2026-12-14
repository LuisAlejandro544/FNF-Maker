// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayScenePainter.kt
// Propósito: Pintor compartido de escena, entidades Sparrow/Animate, calificaciones, viñeta,
// strums, notas/sustain, Note Splashes y HUD dinámico sobre cualquier backend GPU que implemente
// `BaseGpu2dBatch` + `GpuTextureCache` (OpenGL ES 2.0/3.0 y Vulkan 1.1+).

package com.funkyanvil.mobile.ui.screens.gameplay

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.MobileControlMode
import com.funkyanvil.mobile.MutableDynamicDrawable
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.gfx.BaseGpu2dBatch
import com.funkyanvil.mobile.gfx.GpuTextureCache
import com.funkyanvil.mobile.gfx.GpuTextureHandle
import com.funkyanvil.mobile.ui.theme.StudioColors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal class GameplayScenePainter(
    private val ratingPool: RatingPopupPoolHolder,
    private val splashPool: SplashPoolHolder
) {
    @Volatile var compiledBitmapsByIndex: List<LoadedEntityBitmap?> = emptyList()
    @Volatile var arrowBitmaps: Map<Int, ImageBitmap> = emptyMap()
    @Volatile var receptorBitmaps: Map<Int, ImageBitmap> = emptyMap()
    @Volatile var hurtArrowXBitmap: ImageBitmap? = null
    @Volatile var ratingBitmaps: Map<Int, ImageBitmap> = emptyMap()
    @Volatile var noteSplashBitmap: ImageBitmap? = null
    @Volatile var noteSplash: NoteSplashSnapshot = NoteSplashSnapshot()
    @Volatile var customSplashBitmap: LoadedEntityBitmap? = null
    @Volatile var lanePalettes: List<ArrowLanePalette> = emptyList()
    @Volatile var densityPx: Float = 2f

    fun warmupInitialTextures(texCache: GpuTextureCache) {
        for (bmp in arrowBitmaps.values) texCache.getOrUploadBitmap(bmp)
        for (bmp in receptorBitmaps.values) texCache.getOrUploadBitmap(bmp)
        texCache.getOrUploadBitmap(hurtArrowXBitmap)
        for (bmp in ratingBitmaps.values) texCache.getOrUploadBitmap(bmp)
        texCache.getOrUploadBitmap(noteSplashBitmap)
        texCache.getOrUploadBitmap(customSplashBitmap?.bitmap)
        for (loaded in compiledBitmapsByIndex) {
            if (loaded != null) {
                texCache.getOrUploadBitmap(loaded.bitmap)
            }
        }
    }

    fun renderSnapshot(
        snap: GlRenderSnapshot,
        batch: BaseGpu2dBatch,
        texCache: GpuTextureCache,
        viewW: Float,
        viewH: Float,
        pressedMask: Int,
        drawOesVideoPass: ((drawBlackBackdrop: Boolean) -> Unit)? = null
    ) {
        val nowNs = System.nanoTime()
        if (snap.ratingEventId == 0 && ratingPool.lastEventId != 0) {
            ratingPool.lastEventId = 0
            ratingPool.clear()
        } else if (snap.ratingEventId != ratingPool.lastEventId) {
            ratingPool.lastEventId = snap.ratingEventId
            if (snap.lastRatingCode in 1..4) {
                val slot = ratingPool.slots[ratingPool.cursor % ratingPool.slots.size]
                ratingPool.cursor += 1
                slot.active = true
                slot.ratingCode = snap.lastRatingCode
                slot.startNano = nowNs
                slot.jitterX = (((ratingPool.cursor * 19) % 28) - 14).toFloat()
                slot.jitterY = (((ratingPool.cursor * 23) % 24) - 12).toFloat()
            }
        }

        if (snap.splashEventId == 0 && splashPool.lastEventId != 0) {
            splashPool.lastEventId = 0
            splashPool.clear()
        } else if (snap.splashEventId != 0 && snap.splashEventId != splashPool.lastEventId) {
            splashPool.lastEventId = snap.splashEventId
            val mask = (snap.splashLanesMask and 0xF).let { m ->
                if (m != 0) m else (1 shl snap.splashLane.coerceIn(0, 3))
            }
            for (lane in 0..3) {
                if ((mask and (1 shl lane)) != 0) {
                    val slot = splashPool.slots[splashPool.cursor and 7]
                    slot.variantIndex = splashPool.cursor
                    splashPool.cursor += 1
                    slot.active = true
                    slot.lane = lane
                    slot.startNano = nowNs
                    slot.angleOffset = ((splashPool.cursor * 37) % 60 - 30).toFloat()
                }
            }
        }

        val vw = snap.virtualWidth.coerceAtLeast(1f)
        val vh = snap.virtualHeight.coerceAtLeast(1f)
        val u = resolveViewportScale(viewW, viewH, vw, vh)
        val offsetX = resolveViewportOffsetX(viewW, vw, u)
        val offsetY = resolveViewportOffsetY(viewH, vh, u)

        val videoActive = snap.videoActive
        val isCutsceneOverAll = videoActive && (snap.videoPhase == 1 || snap.videoPhase == 3 || snap.videoLayer == 2)
        if (isCutsceneOverAll) {
            drawOesVideoPass?.invoke(true)
            return
        }

        val drawBgVideoInScene = videoActive && snap.videoPhase == 2 && snap.videoLayer == 0
        val drawAboveStageVideo = videoActive && snap.videoPhase == 2 && snap.videoLayer == 1

        drawSceneLayer(
            snap = snap,
            batch = batch,
            texCache = texCache,
            viewW = viewW,
            viewH = viewH,
            nowNs = nowNs,
            u = u,
            drawBgVideoBehindChars = drawBgVideoInScene,
            drawOesVideoPass = drawOesVideoPass
        )
        if (drawAboveStageVideo) {
            drawOesVideoPass?.invoke(false)
        }
        if (!snap.vignetteOverHud) {
            drawCameraSideVignette(snap, batch, viewW, viewH)
        }
        drawClassicHitboxColumns(snap, batch, viewW, viewH, pressedMask)
        drawStrumsNotesAndSplashes(snap, batch, texCache, viewH, pressedMask, nowNs, u, offsetX, offsetY)
    }

    private fun drawSceneLayer(
        snap: GlRenderSnapshot,
        batch: BaseGpu2dBatch,
        texCache: GpuTextureCache,
        viewW: Float,
        viewH: Float,
        nowNs: Long,
        u: Float,
        drawBgVideoBehindChars: Boolean,
        drawOesVideoPass: ((drawBlackBackdrop: Boolean) -> Unit)?
    ) {
        val shakePhase = (snap.songPosMs * 0.08).toFloat()
        val shakeX = sin(shakePhase) * snap.cameraShake * u
        val shakeY = cos(shakePhase * 1.3f) * snap.cameraShake * u
        val pivotX = viewW * 0.5f
        val pivotY = viewH * 0.5f
        val camTransX = pivotX - snap.cameraX * u
        val camTransY = pivotY - snap.cameraY * u

        batch.pushMatrix()
        batch.translate(shakeX, shakeY)
        batch.scale(snap.cameraZoom, snap.cameraZoom, pivotX, pivotY)
        batch.translate(camTransX, camTransY)

        val entCount = snap.entityCount
        val inGameOver = snap.gameOver
        val playerIdx = snap.activePlayerIdx
        val passLimit = if (inGameOver) 2 else 1
        val curBitmaps = compiledBitmapsByIndex

        for (pass in 0 until passLimit) {
            if (pass == 1) {
                batch.drawSolidRect(-2000f, -2000f, 6000f, 6000f, 0xFF000000.toInt(), alphaScale = 0.88f)
            }
            val subPasses = if (pass == 0 && drawBgVideoBehindChars) 2 else 1
            for (subPass in 0 until subPasses) {
                if (pass == 0 && drawBgVideoBehindChars && subPass == 1 && drawOesVideoPass != null) {
                    drawOesVideoPass(true)
                }
                for (i in 0 until entCount) {
                    val ent = snap.entities[i]
                    if (ent.retired || !ent.visible || ent.opacity <= 0.01f) continue
                    if (pass == 0 && drawBgVideoBehindChars) {
                        // Cuando el video de fondo lo aporta un host detrás del renderer (Vulkan), ocultamos roleCode == 0.
                        if (drawOesVideoPass == null && ent.roleCode == 0) continue
                        if (drawOesVideoPass != null) {
                            if (subPass == 0 && ent.roleCode != 0) continue
                            if (subPass == 1 && ent.roleCode == 0) continue
                        }
                    }
                    val isPlayerEnt = (i == playerIdx) || (playerIdx < 0 && ent.roleCode == 2)
                    if (inGameOver) {
                        if (pass == 0 && isPlayerEnt) continue
                        if (pass == 1 && !isPlayerEnt) continue
                    }

                    val cx = ent.x * u
                    val cy = ent.y * u
                    val w = ent.width * ent.scale * u
                    val h = ent.height * ent.scale * u
                    val left = cx - w * 0.5f
                    val top = cy - h * 0.5f

                    val rawLoaded = curBitmaps.getOrNull(i)?.pageAt(ent.pageIndex)
                    val cachedTex = texCache.getOrUploadBitmap(rawLoaded?.bitmap)

                    val deathTiltDeg = if (inGameOver && isPlayerEnt && !ent.hasFrame && snap.gameOverPhase >= 2) {
                        -14f
                    } else {
                        0f
                    }
                    if (inGameOver && isPlayerEnt) {
                        val ovalColor = if (snap.gameOverPhase == 3) 0xFF10B981.toInt() else 0xFF3B82F6.toInt()
                        val ovalAlpha = if (snap.gameOverPhase == 3) 0.25f else 0.22f
                        batch.drawOvalFill(cx - w * 0.42f, top + h * 0.80f, w * 0.84f, h * 0.16f, ovalColor, ovalAlpha)
                    }

                    val applyDeathTint = inGameOver && isPlayerEnt && !ent.hasFrame
                    val tintR = if (applyDeathTint) 0x93 / 255f else 1f
                    val tintG = if (applyDeathTint) 0xC5 / 255f else 1f
                    val tintB = if (applyDeathTint) 0xFD / 255f else 1f

                    batch.pushMatrix()
                    val totalRot = ent.rotationDeg + deathTiltDeg
                    if (totalRot != 0f) {
                        batch.rotateDeg(totalRot, cx, cy)
                    }
                    if (ent.flipX) {
                        batch.scale(-1f, 1f, cx, cy)
                    }

                    if (cachedTex != null && rawLoaded != null) {
                        val scaleRatioX = cachedTex.width.toFloat() / rawLoaded.origWidth.coerceAtLeast(1).toFloat()
                        val scaleRatioY = cachedTex.height.toFloat() / rawLoaded.origHeight.coerceAtLeast(1).toFloat()

                        if (ent.hasFrame && ent.atlasW > 0 && ent.atlasH > 0) {
                            val srcX = (ent.atlasX * scaleRatioX).roundToInt().coerceIn(0, cachedTex.width - 1)
                            val srcY = (ent.atlasY * scaleRatioY).roundToInt().coerceIn(0, cachedTex.height - 1)
                            val srcW = (ent.atlasW * scaleRatioX).roundToInt().coerceIn(1, cachedTex.width - srcX)
                            val srcH = (ent.atlasH * scaleRatioY).roundToInt().coerceIn(1, cachedTex.height - srcY)

                            val visW = if (ent.frameRotated) ent.atlasH else ent.atlasW
                            val visH = if (ent.frameRotated) ent.atlasW else ent.atlasH
                            val logicalW = ent.logicalW.coerceAtLeast(visW).toFloat().coerceAtLeast(1f)
                            val logicalH = ent.logicalH.coerceAtLeast(visH).toFloat().coerceAtLeast(1f)
                            val fit = min(w / logicalW, h / logicalH)

                            val boxW = logicalW * fit
                            val boxH = logicalH * fit
                            val boxLeft = cx - boxW * 0.5f
                            val boxTop = (top + h) - boxH

                            val visDrawW = visW * fit
                            val visDrawH = visH * fit
                            val visLeft = boxLeft + (-ent.offX * fit)
                            val visTop = boxTop + (-ent.offY * fit)
                            val frameCenterX = visLeft + visDrawW * 0.5f
                            val frameCenterY = visTop + visDrawH * 0.5f

                            val dstW = (ent.atlasW * fit).coerceAtLeast(2f)
                            val dstH = (ent.atlasH * fit).coerceAtLeast(2f)
                            val dstLeft = frameCenterX - dstW * 0.5f
                            val dstTop = frameCenterY - dstH * 0.5f

                            val u0 = srcX.toFloat() / cachedTex.width.toFloat()
                            val v0 = srcY.toFloat() / cachedTex.height.toFloat()
                            val u1 = (srcX + srcW).toFloat() / cachedTex.width.toFloat()
                            val v1 = (srcY + srcH).toFloat() / cachedTex.height.toFloat()

                            batch.pushMatrix()
                            if (ent.frameRotated) {
                                batch.rotateDeg(-90f, frameCenterX, frameCenterY)
                            }
                            batch.drawTexturedQuad(
                                texId = cachedTex.texId,
                                left = dstLeft,
                                top = dstTop,
                                width = dstW,
                                height = dstH,
                                u0 = u0,
                                v0 = v0,
                                u1 = u1,
                                v1 = v1,
                                tintR = tintR,
                                tintG = tintG,
                                tintB = tintB,
                                alpha = ent.opacity.coerceIn(0f, 1f)
                            )
                            batch.popMatrix()
                        } else {
                            batch.drawTexturedQuad(
                                texId = cachedTex.texId,
                                left = left,
                                top = top,
                                width = w.coerceAtLeast(2f),
                                height = h.coerceAtLeast(2f),
                                tintR = tintR,
                                tintG = tintG,
                                tintB = tintB,
                                alpha = ent.opacity.coerceIn(0f, 1f)
                            )
                        }
                    } else {
                        val boxArgb = when (ent.roleCode) {
                            0 -> 0xFF172033.toInt()
                            1 -> StudioColors.AccentCoral.copy(alpha = 0.28f).toArgb()
                            2 -> StudioColors.AccentCyan.copy(alpha = 0.28f).toArgb()
                            else -> StudioColors.AccentIndigo.copy(alpha = 0.25f).toArgb()
                        }
                        batch.drawSolidRect(left, top, w, h, boxArgb)
                        batch.drawRectStroke(left, top, w, h, 2f, StudioColors.BorderSubtle.toArgb(), ent.opacity.coerceIn(0f, 1f))
                    }

                    batch.popMatrix()
                }
            }
        }

        if (!inGameOver) {
            for (i in 0 until snap.dynamicCount) {
                val item = snap.dynamics[i]
                if (!item.isHud && item.visible && item.opacity > 0.01f) {
                    drawDynamicItem(batch, texCache, item, scale = u, offsetX = 0f, offsetY = 0f, opacityScale = 1f)
                }
            }
        }

        var hasActiveRating = false
        for (rIdx in ratingPool.slots.indices) {
            if (ratingPool.slots[rIdx].active) {
                hasActiveRating = true
                break
            }
        }
        if (hasActiveRating && !inGameOver) {
            val anchor = ratingPool.livePlayerAnchor
            resolveSnapshotPlayerAnchor(snap, anchor)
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
                val popScale = if (ageSec < 0.08f) 1.28f - (ageSec / 0.08f) * 0.28f else 1f
                val alpha = if (ageSec > 0.38f) (1f - (ageSec - 0.38f) / 0.30f).coerceIn(0f, 1f) else 1f
                val worldX = anchor.x + baseOffsetX + slot.jitterX + anchor.sideSign * 18f * ageSec
                val worldY = anchor.y + baseOffsetY + slot.jitterY - 115f * ageSec + 260f * ageSec * ageSec
                val curX = worldX * u
                val curY = worldY * u

                val ratingTex = texCache.getOrUploadBitmap(ratingBitmaps[slot.ratingCode])
                if (ratingTex != null) {
                    val drawW = (190f * u * popScale).coerceAtLeast(2f)
                    val drawH = (72f * u * popScale).coerceAtLeast(2f)
                    batch.drawTexturedQuad(
                        texId = ratingTex.texId,
                        left = curX - drawW * 0.5f,
                        top = curY - drawH * 0.5f,
                        width = drawW,
                        height = drawH,
                        alpha = alpha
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
                    val fontPx = (36f * u * popScale).coerceAtLeast(14f)
                    val textTex = texCache.getOrCreateTextTexture(label, fontPx, colorRgb)
                    if (textTex != null) {
                        batch.drawTexturedQuad(
                            texId = textTex.texId,
                            left = curX - textTex.width * 0.5f,
                            top = curY - textTex.baselineYOffset,
                            width = textTex.width.toFloat(),
                            height = textTex.height.toFloat(),
                            alpha = alpha
                        )
                    }
                }
            }
        }

        batch.popMatrix()

        if (!snap.flashOverHud && snap.flashAlpha > 0.002f) {
            batch.drawSolidRect(0f, 0f, viewW, viewH, snap.flashColorArgb, alphaScale = snap.flashAlpha.coerceIn(0f, 1f))
        }
    }

    private fun drawCameraSideVignette(
        snap: GlRenderSnapshot,
        batch: BaseGpu2dBatch,
        viewW: Float,
        viewH: Float
    ) {
        val baseAlpha = snap.vignetteAlpha.coerceIn(0f, 1f)
        if (baseAlpha <= 0.004f || viewW <= 4f || viewH <= 4f) return

        val pulseAmount = snap.vignettePulse.coerceIn(0f, 1f)
        val beatCurve = (1f - snap.beatPhase.coerceIn(0f, 1f)).let { it * it }
        val shakeBoost = (snap.cameraShake / 12f).coerceIn(0f, 0.45f)

        val effAlpha = (baseAlpha * (1f + pulseAmount * (beatCurve * 0.42f + shakeBoost * 0.35f))).coerceIn(0f, 1f)
        val baseWidthFrac = snap.vignetteWidth.coerceIn(0.04f, 0.50f)
        val effEdgeW = (viewW * (baseWidthFrac * (1f + pulseAmount * beatCurve * 0.14f)).coerceIn(0.04f, 0.52f))
            .coerceAtLeast(2f)
        val topBandH = (viewH * 0.14f).coerceAtLeast(2f)
        val edgeArgb = snap.vignetteColorArgb

        batch.drawGradientRect(0f, 0f, effEdgeW, viewH, edgeArgb, effAlpha, effAlpha, 0f, 0f)
        batch.drawGradientRect(viewW - effEdgeW, 0f, effEdgeW, viewH, edgeArgb, 0f, 0f, effAlpha, effAlpha)
        batch.drawGradientRect(0f, 0f, viewW, topBandH, edgeArgb, effAlpha * 0.28f, 0f, 0f, effAlpha * 0.28f)
        batch.drawGradientRect(0f, viewH - topBandH, viewW, topBandH, edgeArgb, 0f, effAlpha * 0.28f, effAlpha * 0.28f, 0f)
    }

    private fun drawClassicHitboxColumns(
        snap: GlRenderSnapshot,
        batch: BaseGpu2dBatch,
        viewW: Float,
        viewH: Float,
        pressedMask: Int
    ) {
        if (snap.controlMode != MobileControlMode.ClassicHitbox.key) return
        val arrowsAlpha = if (snap.arrowsVisible) snap.arrowsOpacity.coerceIn(0f, 1f) else 0f
        if (arrowsAlpha <= 0.01f) return
        val colW = viewW / 4f
        val curPalettes = lanePalettes
        for (lane in 0..3) {
            val active = (pressedMask and (1 shl lane)) != 0 ||
                (snap.holdingLanesMask and (1 shl lane)) != 0
            val col = curPalettes.getOrNull(lane)?.bodyColor ?: StudioColors.LaneColors[lane]
            batch.drawSolidRect(
                left = lane * colW,
                top = 0f,
                width = colW,
                height = viewH,
                argb = col.toArgb(),
                alphaScale = (if (active) 0.22f else 0.03f) * arrowsAlpha
            )
            if (lane < 3) {
                val divX = (lane + 1) * colW
                batch.drawLine(
                    x0 = divX,
                    y0 = 0f,
                    x1 = divX,
                    y1 = viewH,
                    strokeWidth = 1f * densityPx,
                    argb = 0xFFFFFFFF.toInt(),
                    alphaScale = 0.14f * arrowsAlpha
                )
            }
        }
    }

    private fun drawStrumsNotesAndSplashes(
        snap: GlRenderSnapshot,
        batch: BaseGpu2dBatch,
        texCache: GpuTextureCache,
        viewH: Float,
        pressedMask: Int,
        nowNs: Long,
        u: Float,
        offsetX: Float,
        offsetY: Float
    ) {
        if (snap.gameOver) return
        val classicMode = snap.controlMode == MobileControlMode.ClassicHitbox.key
        val useDownscrollTactileLayout = !classicMode

        val baseOppY = offsetY + (if (useDownscrollTactileLayout) 100f else if (snap.downscroll) 575f else 118f) * u
        val basePlrY = offsetY + (if (useDownscrollTactileLayout) 595f else if (snap.downscroll) 575f else 118f) * u
        val oppDownscroll = if (useDownscrollTactileLayout) false else snap.downscroll
        val plrDownscroll = if (useDownscrollTactileLayout) true else snap.downscroll

        val oppNoteSize = (if (useDownscrollTactileLayout) 58f else 84f) * u
        val plrNoteSize = (if (useDownscrollTactileLayout) 98f else 84f) * u
        val globalArrowsAlpha = if (snap.arrowsVisible) snap.arrowsOpacity.coerceIn(0f, 1f) else 0f

        val curArrows = arrowBitmaps
        val curReceptors = receptorBitmaps
        val curPalettes = lanePalettes

        val cachedArrowTex = Array(4) { dir -> texCache.getOrUploadBitmap(curArrows[dir]) }
        val cachedReceptorTex = Array(4) { dir ->
            texCache.getOrUploadBitmap(curReceptors[dir] ?: curArrows[dir])
        }

        if (globalArrowsAlpha > 0.01f) {
            for (dir in 0..3) {
                val oppOverride = snap.strumOverrides[dir]
                val plrOverride = snap.strumOverrides[4 + dir]

                val oppX = offsetX + resolveOpponentLaneBaseX(dir, useDownscrollTactileLayout, u) + oppOverride.offsetX * u
                val oppY = baseOppY + oppOverride.offsetY * u
                val plrX = offsetX + resolvePlayerLaneBaseX(dir, useDownscrollTactileLayout, u) + plrOverride.offsetX * u
                val plrY = basePlrY + plrOverride.offsetY * u

                val coloredTex = cachedArrowTex[dir]
                val neutralTex = cachedReceptorTex[dir]
                val laneColor = curPalettes.getOrNull(dir)?.bodyColor ?: StudioColors.LaneColors[dir]

                val oppHolding = (snap.opponentHoldingLanesMask and (1 shl dir)) != 0
                val oppAlpha = ((if (oppHolding) 0.98f else 0.72f) * oppOverride.alpha * globalArrowsAlpha).coerceIn(0f, 1f)
                if (oppAlpha > 0.01f) {
                    drawReceptorQuad(
                        batch = batch,
                        cx = oppX,
                        cy = oppY,
                        sizePx = oppNoteSize * (if (oppHolding) 1.06f else 0.94f) * oppOverride.scale,
                        angleDeg = oppOverride.angle,
                        colorArgb = (if (oppHolding) laneColor else Color(0xFF94A3B8)).toArgb(),
                        tex = if (oppHolding) coloredTex else neutralTex,
                        alpha = oppAlpha
                    )
                }

                val isPressed = (pressedMask and (1 shl dir)) != 0
                val isHolding = (snap.holdingLanesMask and (1 shl dir)) != 0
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
                    drawReceptorQuad(
                        batch = batch,
                        cx = plrX,
                        cy = plrY,
                        sizePx = plrNoteSize * playerScale,
                        angleDeg = plrOverride.angle,
                        colorArgb = (if (showColoredPlayer) laneColor else Color(0xFF94A3B8)).toArgb(),
                        tex = if (showColoredPlayer) coloredTex else neutralTex,
                        alpha = plrAlpha
                    )
                }
            }

            val pxPerMs = 0.44f * snap.scrollSpeed.toFloat() * u
            val noteCount = snap.visibleNoteCount
            val curSongPosMs = snap.songPosMs
            val hurtTex = texCache.getOrUploadBitmap(hurtArrowXBitmap)

            for (i in 0 until noteCount) {
                val note = snap.notes[i]
                if (note.sustainMs <= 45.0) continue
                val dir = note.direction.coerceIn(0, 3)
                val strumOv = snap.strumOverrides[if (note.isPlayer) 4 + dir else dir]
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
                val headY = if (laneDownscroll) receptorY - headDeltaMs * pxPerMs else receptorY + headDeltaMs * pxPerMs
                val tailEndY = if (laneDownscroll) receptorY - tailEndDeltaMs * pxPerMs else receptorY + tailEndDeltaMs * pxPerMs

                val anchorY = if (note.headHit) receptorY else headY
                val minY = minOf(anchorY, tailEndY)
                val maxY = maxOf(anchorY, tailEndY)
                if (maxY < -notePxSize || minY > viewH + notePxSize) continue

                val palette = curPalettes.getOrNull(dir)
                val bodyColor = (palette?.bodyColor ?: StudioColors.LaneColors[dir]).toArgb()
                val coreColor = (palette?.coreColor ?: Color.White).toArgb()

                val tailTop = if (laneDownscroll) tailEndY else anchorY
                val tailBottom = if (laneDownscroll) anchorY else tailEndY
                val tailHeight = tailBottom - tailTop
                if (tailHeight > 2f) {
                    val bodyWidth = notePxSize * 0.30f
                    val coreWidth = notePxSize * 0.11f
                    batch.drawRoundedVerticalPill(
                        left = noteX - bodyWidth * 0.5f,
                        top = tailTop,
                        width = bodyWidth,
                        height = tailHeight,
                        argb = bodyColor,
                        alphaScale = (if (note.headHit) 0.84f else 0.64f) * noteAlpha
                    )
                    batch.drawRoundedVerticalPill(
                        left = noteX - coreWidth * 0.5f,
                        top = tailTop,
                        width = coreWidth,
                        height = tailHeight,
                        argb = coreColor,
                        alphaScale = (if (note.headHit) 0.58f else 0.36f) * noteAlpha
                    )
                }
            }

            for (i in 0 until noteCount) {
                val note = snap.notes[i]
                if (note.headHit) continue
                val dir = note.direction.coerceIn(0, 3)
                val strumOv = snap.strumOverrides[if (note.isPlayer) 4 + dir else dir]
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
                val headY = if (laneDownscroll) receptorY - headDeltaMs * pxPerMs else receptorY + headDeltaMs * pxPerMs
                if (headY < -notePxSize || headY > viewH + notePxSize) continue

                val palette = curPalettes.getOrNull(dir)
                val bodyColor = (palette?.bodyColor ?: StudioColors.LaneColors[dir]).toArgb()
                val isHazardX = note.noteKindCode == 1 || note.noteKindCode == 2
                val isInstakill = note.noteKindCode == 2
                val isDodge = note.noteKindCode == 3
                val noteTex = if (isHazardX) hurtTex else cachedArrowTex[dir]

                batch.pushMatrix()
                if (strumOv.angle != 0f) {
                    batch.rotateDeg(strumOv.angle, noteX, headY)
                }

                if (isDodge) {
                    batch.drawCircleRing(noteX, headY, notePxSize * 0.52f, StudioColors.AccentAmber.toArgb(), 0.72f * noteAlpha)
                } else if (isInstakill) {
                    batch.drawCircleRing(noteX, headY, notePxSize * 0.54f, 0xFFFF1744.toInt(), 0.65f * noteAlpha)
                }

                if (noteTex != null) {
                    val half = notePxSize * 0.5f
                    val tintR = if (isInstakill) 0x99 / 255f else 1f
                    val tintG = if (isInstakill) 0x1B / 255f else 1f
                    val tintB = if (isInstakill) 0x1B / 255f else 1f
                    batch.drawTexturedQuad(
                        texId = noteTex.texId,
                        left = noteX - half,
                        top = headY - half,
                        width = notePxSize.coerceAtLeast(2f),
                        height = notePxSize.coerceAtLeast(2f),
                        tintR = tintR,
                        tintG = tintG,
                        tintB = tintB,
                        alpha = noteAlpha
                    )
                } else if (isHazardX) {
                    val halfCross = notePxSize * 0.34f
                    val xColor = if (isInstakill) 0xFFFF1744.toInt() else StudioColors.AccentCoral.toArgb()
                    batch.drawCircleFill(noteX, headY, notePxSize * 0.43f, 0xFF1F070A.toInt(), 0.9f * noteAlpha)
                    batch.drawLine(noteX - halfCross, headY - halfCross, noteX + halfCross, headY + halfCross, 6f * densityPx, xColor, noteAlpha)
                    batch.drawLine(noteX + halfCross, headY - halfCross, noteX - halfCross, headY + halfCross, 6f * densityPx, xColor, noteAlpha)
                } else {
                    batch.drawCircleFill(noteX, headY, notePxSize * 0.4f, bodyColor, noteAlpha)
                }

                batch.popMatrix()
            }

            val curSplashConfig = noteSplash
            if (curSplashConfig.enabled) {
                val curCustomSplash = customSplashBitmap?.takeIf { !it.bitmap.asAndroidBitmap().isRecycled }
                val customSplashTex = if (curSplashConfig.hasCustomAtlas && curCustomSplash != null) {
                    texCache.getOrUploadBitmap(curCustomSplash.bitmap, antialiasing = curSplashConfig.antialiasing)
                } else {
                    null
                }
                val fallbackSplashTex = texCache.getOrUploadBitmap(noteSplashBitmap, antialiasing = curSplashConfig.antialiasing)
                val globalSplashScale = curSplashConfig.scale.coerceIn(0.2f, 4f)
                val globalSplashAlpha = curSplashConfig.alpha.coerceIn(0f, 1f)

                for (sIdx in splashPool.slots.indices) {
                    val slot = splashPool.slots[sIdx]
                    if (!slot.active) continue
                    val ageSec = ((nowNs - slot.startNano) / 1_000_000_000.0).toFloat()
                    val lane = slot.lane.coerceIn(0, 3)
                    val plrOv = snap.strumOverrides[4 + lane]
                    val baseSplashX = offsetX + resolvePlayerLaneBaseX(lane, useDownscrollTactileLayout, u) + plrOv.offsetX * u
                    val baseSplashY = basePlrY + plrOv.offsetY * u
                    val laneColor = curPalettes.getOrNull(lane)?.splashColor ?: StudioColors.LaneColors[lane]

                    val variants = curSplashConfig.laneVariants.getOrNull(lane)
                    if (curSplashConfig.hasCustomAtlas && curCustomSplash != null && customSplashTex != null && !variants.isNullOrEmpty()) {
                        val safeVarIdx = ((slot.variantIndex % variants.size) + variants.size) % variants.size
                        val variant = variants[safeVarIdx]
                        if (variant.frames.isEmpty()) {
                            slot.active = false
                            continue
                        }
                        val fps = (if (variant.fps > 1f) variant.fps else curSplashConfig.fps).coerceIn(4f, 120f)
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

                        val splashX = baseSplashX + (curSplashConfig.offsetX + variant.offsetX) * u
                        val splashY = baseSplashY + (curSplashConfig.offsetY + variant.offsetY) * u

                        val scaleRatioX = customSplashTex.width.toFloat() / curCustomSplash.origWidth.coerceAtLeast(1).toFloat()
                        val scaleRatioY = customSplashTex.height.toFloat() / curCustomSplash.origHeight.coerceAtLeast(1).toFloat()
                        val srcX = (frame.x * scaleRatioX).roundToInt().coerceIn(0, customSplashTex.width - 1)
                        val srcY = (frame.y * scaleRatioY).roundToInt().coerceIn(0, customSplashTex.height - 1)
                        val srcW = (frame.width * scaleRatioX).roundToInt().coerceIn(1, customSplashTex.width - srcX)
                        val srcH = (frame.height * scaleRatioY).roundToInt().coerceIn(1, customSplashTex.height - srcY)

                        val layout = computeSplashVariantLayout(variant)
                        val visW = (if (frame.rotated) frame.height else frame.width).toFloat()
                        val visH = (if (frame.rotated) frame.width else frame.height).toFloat()
                        val boxSize = plrNoteSize * 2.35f * globalSplashScale * plrOv.scale
                        val fit = boxSize / layout.refSpan

                        val frameCenterX = splashX + (-frame.frameX.toFloat() - layout.anchorX + visW * 0.5f) * fit
                        val frameCenterY = splashY + (-frame.frameY.toFloat() - layout.anchorY + visH * 0.5f) * fit

                        val dstW = (frame.width * fit).coerceAtLeast(2f)
                        val dstH = (frame.height * fit).coerceAtLeast(2f)
                        val dstLeft = frameCenterX - dstW * 0.5f
                        val dstTop = frameCenterY - dstH * 0.5f

                        val u0 = srcX.toFloat() / customSplashTex.width.toFloat()
                        val v0 = srcY.toFloat() / customSplashTex.height.toFloat()
                        val u1 = (srcX + srcW).toFloat() / customSplashTex.width.toFloat()
                        val v1 = (srcY + srcH).toFloat() / customSplashTex.height.toFloat()

                        val tintR = if (curSplashConfig.tintByLane) laneColor.red else 1f
                        val tintG = if (curSplashConfig.tintByLane) laneColor.green else 1f
                        val tintB = if (curSplashConfig.tintByLane) laneColor.blue else 1f

                        batch.pushMatrix()
                        if (plrOv.angle != 0f) {
                            batch.rotateDeg(plrOv.angle, splashX, splashY)
                        }
                        if (frame.rotated) {
                            batch.rotateDeg(-90f, frameCenterX, frameCenterY)
                        }
                        batch.drawTexturedQuad(
                            texId = customSplashTex.texId,
                            left = dstLeft,
                            top = dstTop,
                            width = dstW,
                            height = dstH,
                            u0 = u0,
                            v0 = v0,
                            u1 = u1,
                            v1 = v1,
                            tintR = tintR,
                            tintG = tintG,
                            tintB = tintB,
                            alpha = splashAlpha
                        )
                        batch.popMatrix()
                    } else {
                        if (ageSec >= 0.34f) {
                            slot.active = false
                            continue
                        }
                        val progress = (ageSec / 0.34f).coerceIn(0f, 1f)
                        val splashAlpha = ((1f - progress * progress) * globalSplashAlpha * plrOv.alpha * globalArrowsAlpha).coerceIn(0f, 1f)
                        val splashSize = plrNoteSize * (1.35f + progress * 0.95f) * globalSplashScale * plrOv.scale
                        val splashX = baseSplashX + curSplashConfig.offsetX * u
                        val splashY = baseSplashY + curSplashConfig.offsetY * u
                        val tintR = if (curSplashConfig.tintByLane) laneColor.red else 1f
                        val tintG = if (curSplashConfig.tintByLane) laneColor.green else 1f
                        val tintB = if (curSplashConfig.tintByLane) laneColor.blue else 1f

                        if (fallbackSplashTex != null) {
                            val halfSplash = splashSize * 0.5f
                            batch.pushMatrix()
                            batch.rotateDeg(slot.angleOffset + progress * 35f + plrOv.angle, splashX, splashY)
                            batch.drawTexturedQuad(
                                texId = fallbackSplashTex.texId,
                                left = splashX - halfSplash,
                                top = splashY - halfSplash,
                                width = splashSize.coerceAtLeast(4f),
                                height = splashSize.coerceAtLeast(4f),
                                tintR = tintR,
                                tintG = tintG,
                                tintB = tintB,
                                alpha = splashAlpha * 0.94f
                            )
                            batch.popMatrix()
                        } else {
                            batch.drawCircleRing(splashX, splashY, splashSize * 0.45f, laneColor.toArgb(), splashAlpha * 0.7f)
                        }
                    }
                }
            }
        }

        val globalHudOpacity = snap.hudOpacity.coerceIn(0f, 1f)
        if (snap.hudVisible && globalHudOpacity > 0.01f) {
            for (i in 0 until snap.dynamicCount) {
                val item = snap.dynamics[i]
                if (item.isHud && item.visible && item.opacity > 0.01f) {
                    drawDynamicItem(batch, texCache, item, scale = u, offsetX = offsetX, offsetY = offsetY, opacityScale = globalHudOpacity)
                }
            }
        }
    }

    private fun drawReceptorQuad(
        batch: BaseGpu2dBatch,
        cx: Float,
        cy: Float,
        sizePx: Float,
        angleDeg: Float,
        colorArgb: Int,
        tex: GpuTextureHandle?,
        alpha: Float
    ) {
        val half = sizePx * 0.5f
        batch.pushMatrix()
        if (angleDeg != 0f) {
            batch.rotateDeg(angleDeg, cx, cy)
        }
        if (tex != null) {
            batch.drawTexturedQuad(
                texId = tex.texId,
                left = cx - half,
                top = cy - half,
                width = sizePx.coerceAtLeast(2f),
                height = sizePx.coerceAtLeast(2f),
                alpha = alpha
            )
        } else {
            batch.drawCircleRing(cx, cy, half * 0.8f, colorArgb, alpha)
        }
        batch.popMatrix()
    }

    private fun drawDynamicItem(
        batch: BaseGpu2dBatch,
        texCache: GpuTextureCache,
        item: MutableDynamicDrawable,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        opacityScale: Float
    ) {
        val px = offsetX + item.x * scale
        val py = offsetY + item.y * scale
        val pw = (item.width * scale).coerceAtLeast(2f)
        val ph = (item.height * scale).coerceAtLeast(2f)
        val alpha = (item.opacity * opacityScale).coerceIn(0f, 1f)

        if (item.isText) {
            if (item.text.isBlank()) return
            val scaledFontPx = (item.height.coerceIn(10f, 96f) * scale).coerceAtLeast(12f)
            val baseColor = item.colorArgb
            val origAlpha = ((baseColor ushr 24) and 0xFF) / 255f
            val combinedAlpha = (origAlpha * alpha).coerceIn(0f, 1f)
            if (combinedAlpha <= 0.004f) return

            val textTex = texCache.getOrCreateTextTexture(item.text, scaledFontPx, baseColor) ?: return
            batch.pushMatrix()
            if (item.angle != 0f) {
                batch.rotateDeg(item.angle, px, py)
            }
            batch.drawTexturedQuad(
                texId = textTex.texId,
                left = px - 4f,
                top = py + scaledFontPx * 0.85f - textTex.baselineYOffset,
                width = textTex.width.toFloat(),
                height = textTex.height.toFloat(),
                alpha = combinedAlpha
            )
            batch.popMatrix()
        } else {
            batch.pushMatrix()
            if (item.angle != 0f) {
                batch.rotateDeg(item.angle, px + pw * 0.5f, py + ph * 0.5f)
            }
            batch.drawSolidRect(px, py, pw, ph, item.colorArgb, alphaScale = alpha)
            batch.popMatrix()
        }
    }

    private fun resolveSnapshotPlayerAnchor(snap: GlRenderSnapshot, out: LivePlayerAnchor) {
        val entCount = snap.entityCount
        val activePlayerIdx = snap.activePlayerIdx
        var playerEntIdx = -1

        if (activePlayerIdx in 0 until entCount && !snap.entities[activePlayerIdx].retired) {
            playerEntIdx = activePlayerIdx
        } else {
            for (i in 0 until entCount) {
                val ent = snap.entities[i]
                if (ent.roleCode == 2 && ent.visible && !ent.retired) {
                    playerEntIdx = i
                    break
                }
            }
            if (playerEntIdx < 0) {
                for (i in 0 until entCount) {
                    val ent = snap.entities[i]
                    if (ent.roleCode == 2 && !ent.retired) {
                        playerEntIdx = i
                        break
                    }
                }
            }
        }

        if (playerEntIdx >= 0) {
            val ent = snap.entities[playerEntIdx]
            out.x = ent.x
            out.y = ent.y
            out.width = (ent.width * ent.scale).coerceAtLeast(80f)
            out.height = (ent.height * ent.scale).coerceAtLeast(100f)
        } else {
            out.x = 880f
            out.y = 430f
            out.width = 240f
            out.height = 300f
        }

        val activeOppIdx = snap.activeOpponentIdx
        var oppEntIdx = -1
        if (activeOppIdx in 0 until entCount && !snap.entities[activeOppIdx].retired) {
            oppEntIdx = activeOppIdx
        } else {
            for (i in 0 until entCount) {
                val ent = snap.entities[i]
                if (ent.roleCode == 1 && ent.visible && !ent.retired) {
                    oppEntIdx = i
                    break
                }
            }
            if (oppEntIdx < 0) {
                for (i in 0 until entCount) {
                    val ent = snap.entities[i]
                    if (ent.roleCode == 1 && !ent.retired) {
                        oppEntIdx = i
                        break
                    }
                }
            }
        }

        out.sideSign = if (oppEntIdx >= 0) {
            val oppX = snap.entities[oppEntIdx].x
            if (out.x < oppX - 40f) 1f else -1f
        } else {
            if (out.x < snap.virtualWidth * 0.42f) 1f else -1f
        }
    }
}
