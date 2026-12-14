// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/GameplayScreen.kt
// Propósito: Coordinador modular de la pantalla jugable a 60 FPS sobre Vulkan 1.1+ o OpenGL ES 3.0
// (con fallback automático a OpenGL ES 2.0 y respaldo Canvas 2D en modo seguro), sincronizado
// con el reloj del mezclador Rust AAudio (`nativeStepGameplayBinary`).
// Orquesta el bucle `withFrameNanos` y delega dibujo GPU/Canvas, entrada multi-touch y HUD/diálogos
// a los submódulos de `ui/screens/gameplay/`.

package com.funkyanvil.mobile.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.funkyanvil.mobile.CountdownStepSnapshot
import com.funkyanvil.mobile.DialogueBubbleSnapshot
import com.funkyanvil.mobile.DialoguePortraitSnapshot
import com.funkyanvil.mobile.GameplayFrameState
import com.funkyanvil.mobile.HealthBarConfigSnapshot
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.MobileControlMode
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.gfx.GfxCapabilities
import com.funkyanvil.mobile.gfx.RenderBackendKind
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayCanvas2dVideoHost
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayCountdownOverlay
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayDebugOverlay
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayDialogueOverlay
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayGameOverOverlay
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayGlesSurface
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayHealthBarAndStats
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayPauseButton
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayPauseDialog
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayResultsDialog
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayScriptBanner
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayTouchMaskState
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayTouchOverlay
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayVideoSkipOverlay
import com.funkyanvil.mobile.ui.screens.gameplay.GameplayVulkanSurface
import com.funkyanvil.mobile.ui.screens.gameplay.RatingPopupPoolHolder
import com.funkyanvil.mobile.ui.screens.gameplay.SplashPoolHolder
import com.funkyanvil.mobile.ui.screens.gameplay.drawCameraSideVignette
import com.funkyanvil.mobile.ui.screens.gameplay.drawClassicHitboxColumns
import com.funkyanvil.mobile.ui.screens.gameplay.drawGameplaySceneLayer
import com.funkyanvil.mobile.ui.screens.gameplay.drawStrumsNotesAndSplashes
import com.funkyanvil.mobile.ui.screens.gameplay.extractAllArrowLanePalettes
import com.funkyanvil.mobile.ui.screens.gameplay.resolveViewportOffsetX
import com.funkyanvil.mobile.ui.screens.gameplay.resolveViewportOffsetY
import com.funkyanvil.mobile.ui.screens.gameplay.resolveViewportScale
import com.funkyanvil.mobile.ui.theme.StudioColors
import com.funkyanvil.mobile.video.GameplayVideoController

@Composable
fun GameplayScreen(
    frameState: GameplayFrameState,
    arrowBitmaps: Map<Int, ImageBitmap>,
    receptorBitmaps: Map<Int, ImageBitmap>,
    hurtArrowXBitmap: ImageBitmap?,
    healthBarBitmap: ImageBitmap?,
    healthBarConfig: HealthBarConfigSnapshot = HealthBarConfigSnapshot(),
    ratingBitmaps: Map<Int, ImageBitmap>,
    noteSplashBitmap: ImageBitmap?,
    noteSplash: NoteSplashSnapshot = NoteSplashSnapshot(),
    customSplashBitmap: LoadedEntityBitmap? = null,
    countdownSlots: List<CountdownStepSnapshot>,
    countdownBitmaps: Map<Int, LoadedEntityBitmap>,
    fallbackPlayerId: String?,
    fallbackOpponentId: String?,
    entityNormalIcons: Map<String, ImageBitmap>,
    entityLosingIcons: Map<String, ImageBitmap>,
    entityWinningIcons: Map<String, ImageBitmap> = emptyMap(),
    defaultPlayerNormalIcon: ImageBitmap?,
    defaultPlayerLosingIcon: ImageBitmap?,
    defaultOpponentNormalIcon: ImageBitmap?,
    defaultOpponentLosingIcon: ImageBitmap?,
    dialoguePortraits: List<DialoguePortraitSnapshot> = emptyList(),
    dialoguePortraitBitmaps: Map<String, LoadedEntityBitmap> = emptyMap(),
    dialogueBubble: DialogueBubbleSnapshot? = null,
    dialogueBubbleBitmap: LoadedEntityBitmap? = null,
    stageEntities: List<StageEntitySnapshot> = emptyList(),
    compiledBitmapsByIndex: List<LoadedEntityBitmap?>,
    debugShowRam: Boolean,
    debugShowTelemetry: Boolean,
    debugBotplay: Boolean,
    debugPracticeMode: Boolean,
    debugHideHud: Boolean,
    renderBackendKey: String = RenderBackendKind.Gles3.key,
    renderBackendLabel: String,
    gfxCapabilities: GfxCapabilities = GfxCapabilities(),
    onStepFrame: suspend (dtSec: Float, pressedMask: Int, justPressedMask: Int) -> Unit,
    onChangeControlMode: (MobileControlMode) -> Unit,
    onSetPaused: (Boolean) -> Unit,
    onRestart: () -> Unit,
    onTriggerGameOver: () -> Unit,
    onConfirmGameOverRetry: () -> Unit,
    onAdvanceDialogue: () -> Unit,
    onSkipDialogue: () -> Unit,
    onFinishVideo: () -> Unit,
    onSkipVideo: () -> Unit,
    onUpdateDebug: (showRam: Boolean, showTelemetry: Boolean, botplay: Boolean, practiceMode: Boolean, hideHud: Boolean) -> Unit,
    onPlayNextWeekSong: () -> Unit = {},
    onExitToStudio: () -> Unit
) {
    val touchMaskState = remember { GameplayTouchMaskState() }
    val hud = frameState.hudState
    var liveFps by remember { mutableIntStateOf(60) }
    var liveFrameMs by remember { mutableFloatStateOf(16.6f) }

    val requestedBackend = remember(renderBackendKey) { RenderBackendKind.fromKey(renderBackendKey) }
    val resolvedStartBackend = remember(requestedBackend, gfxCapabilities) {
        gfxCapabilities.resolveEffectiveBackend(requestedBackend)
    }
    var vulkanFallbackToGles by remember(renderBackendKey, gfxCapabilities) { mutableStateOf(false) }
    var forceCanvasFallback by remember(renderBackendKey) { mutableStateOf(false) }
    val activeBackend = when {
        forceCanvasFallback -> RenderBackendKind.Canvas2d
        resolvedStartBackend == RenderBackendKind.Vulkan && vulkanFallbackToGles ->
            if (gfxCapabilities.gles3Supported) RenderBackendKind.Gles3 else RenderBackendKind.Gles2
        else -> resolvedStartBackend
    }
    val useVulkanSurface = activeBackend == RenderBackendKind.Vulkan
    val useGlesSurface = activeBackend == RenderBackendKind.Gles3 || activeBackend == RenderBackendKind.Gles2
    val useGpuSurface = useVulkanSurface || useGlesSurface

    var activeGlLabel by remember(resolvedStartBackend, renderBackendLabel) {
        mutableStateOf(
            if (resolvedStartBackend == requestedBackend) renderBackendLabel
            else resolvedStartBackend.shortBadge
        )
    }
    var waitingForInitialGpuFrame by remember(renderBackendKey) {
        mutableStateOf(useGpuSurface && hud.paused)
    }
    // Mantiene bloqueado el diálogo de pausa durante la ventana asíncrona entre el primer
    // frame GPU y la confirmación desde Rust de `paused = false` (evita parpadeos sobre el video intro).
    var pendingInitialUnpause by remember(renderBackendKey) {
        mutableStateOf(useGpuSurface && hud.paused)
    }

    var videoNaturalWidth by remember { mutableIntStateOf(16) }
    var videoNaturalHeight by remember { mutableIntStateOf(9) }
    val latestOnFinishVideo by rememberUpdatedState(onFinishVideo)
    val latestHudVideo by rememberUpdatedState(hud.video)
    val videoController = remember {
        GameplayVideoController(
            onVideoCompleted = { completedNonce ->
                val cur = latestHudVideo
                if (cur.active && cur.nonce == completedNonce) {
                    latestOnFinishVideo()
                }
            },
            onVideoSizeChanged = { w, h ->
                videoNaturalWidth = w
                videoNaturalHeight = h
            }
        )
    }

    DisposableEffect(videoController) {
        onDispose {
            videoController.release()
        }
    }

    LaunchedEffect(hud.video.preloadNonce, hud.video.preloadFilePath) {
        videoController.syncPreload(hud.video.preloadNonce, hud.video.preloadFilePath)
    }

    LaunchedEffect(hud.video, hud.paused, hud.gameOver, hud.finished) {
        videoController.syncPlayback(
            video = hud.video,
            paused = hud.paused,
            gameOver = hud.gameOver,
            finished = hud.finished
        )
    }

    LaunchedEffect(waitingForInitialGpuFrame) {
        if (waitingForInitialGpuFrame) {
            delay(3000L)
            if (waitingForInitialGpuFrame) {
                waitingForInitialGpuFrame = false
                onSetPaused(false)
            }
        }
    }

    LaunchedEffect(hud.paused, hud.active) {
        if (pendingInitialUnpause && !hud.paused) {
            pendingInitialUnpause = false
        }
    }

    LaunchedEffect(waitingForInitialGpuFrame, pendingInitialUnpause) {
        if (!waitingForInitialGpuFrame && pendingInitialUnpause) {
            delay(1200L)
            if (!waitingForInitialGpuFrame && pendingInitialUnpause && hud.paused) {
                onSetPaused(false)
                delay(600L)
            }
            pendingInitialUnpause = false
        }
    }

    val ratingPool = remember { RatingPopupPoolHolder() }
    val splashPool = remember { SplashPoolHolder() }
    val lanePalettes = remember(arrowBitmaps) { extractAllArrowLanePalettes(arrowBitmaps) }
    val dynamicTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 2f, 2f, android.graphics.Color.BLACK)
        }
    }

    LaunchedEffect(Unit) {
        var lastNs = 0L
        var accumSec = 0f
        var frameCounter = 0
        while (true) {
            var dt = 0.016f
            withFrameNanos { ns ->
                if (lastNs != 0L) {
                    val rawDt = (ns - lastNs) / 1_000_000_000f
                    dt = rawDt.coerceIn(0.001f, 0.05f)
                    accumSec += rawDt
                    frameCounter += 1
                    if (accumSec >= 0.35f) {
                        val avgDt = accumSec / frameCounter.coerceAtLeast(1)
                        liveFps = (1f / avgDt.coerceAtLeast(0.001f)).toInt().coerceIn(1, 240)
                        liveFrameMs = avgDt * 1000f
                        accumSec = 0f
                        frameCounter = 0
                    }
                }
                lastNs = ns
            }
            if (!frameState.paused && !frameState.finished) {
                val justMask = touchMaskState.pendingJustPressedMask
                touchMaskState.pendingJustPressedMask = 0
                onStepFrame(dt, touchMaskState.pressedMask, justMask)
            }
        }
    }

    val isClassicHitbox = hud.controlMode == MobileControlMode.ClassicHitbox.key
    val isCutsceneVideo = hud.video.active && (hud.video.phase == 1 || hud.video.phase == 3)
    val hostVideoActive = !useGlesSurface && hud.video.active && !hud.gameOver && !hud.finished
    val isOpaqueOverlayVideo = hud.video.active && (hud.video.phase == 1 || hud.video.phase == 3 || hud.video.layer == 2)
    val videoAspect = videoNaturalWidth.coerceAtLeast(1).toFloat() / videoNaturalHeight.coerceAtLeast(1).toFloat()

    Box(
        modifier = if (isOpaqueOverlayVideo) {
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        } else {
            Modifier
                .fillMaxSize()
                .background(StudioColors.BgDark)
        }
    ) {
        if (useVulkanSurface) {
            // Renderizador nativo Vulkan 1.1+ en Rust (`ash`) con host .mp4 y respaldo automático a GLES 3.0 -> 2.0
            val showBgVulkanVideo = hostVideoActive && hud.video.phase == 2 && hud.video.layer == 0
            val showMidVulkanVideo = hostVideoActive && hud.video.phase == 2 && hud.video.layer == 1

            if (!isOpaqueOverlayVideo) {
                if (showBgVulkanVideo) {
                    GameplayCanvas2dVideoHost(
                        visible = true,
                        fit16_9 = hud.video.fit16_9,
                        opaqueBackdrop = true,
                        videoAspectRatio = videoAspect,
                        onSurfaceReady = { surf -> videoController.attachSurface(surf) },
                        onSurfaceDestroyed = { surf -> videoController.detachSurface(surf) },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                GameplayVulkanSurface(
                    frameState = frameState,
                    touchMaskState = touchMaskState,
                    waitingForInitialFrame = waitingForInitialGpuFrame,
                    paused = hud.paused,
                    transparentBackdropForVideo = showBgVulkanVideo,
                    arrowBitmaps = arrowBitmaps,
                    receptorBitmaps = receptorBitmaps,
                    hurtArrowXBitmap = hurtArrowXBitmap,
                    ratingBitmaps = ratingBitmaps,
                    noteSplashBitmap = noteSplashBitmap,
                    noteSplash = noteSplash,
                    customSplashBitmap = customSplashBitmap,
                    compiledBitmapsByIndex = compiledBitmapsByIndex,
                    ratingPool = ratingPool,
                    splashPool = splashPool,
                    lanePalettes = lanePalettes,
                    onVulkanContextReady = { resolvedLabel ->
                        activeGlLabel = resolvedLabel
                    },
                    onFirstFrameRendered = {
                        if (waitingForInitialGpuFrame) {
                            waitingForInitialGpuFrame = false
                            onSetPaused(false)
                        }
                    },
                    onVulkanFatalFallback = { reason ->
                        android.util.Log.w("FunkyAnvilVulkan", "Fallback Vulkan -> GLES: $reason")
                        vulkanFallbackToGles = true
                        activeGlLabel = if (gfxCapabilities.gles3Supported) {
                            "GLES 3.0 (Fallback)"
                        } else {
                            "GLES 2.0 (Fallback)"
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (showMidVulkanVideo) {
                    GameplayCanvas2dVideoHost(
                        visible = true,
                        fit16_9 = hud.video.fit16_9,
                        opaqueBackdrop = false,
                        videoAspectRatio = videoAspect,
                        onSurfaceReady = { surf -> videoController.attachSurface(surf) },
                        onSurfaceDestroyed = { surf -> videoController.detachSurface(surf) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else if (useGlesSurface) {
            // Renderizador GPU OpenGL ES 3.0 con fallback automático a OpenGL ES 2.0 y video OES
            GameplayGlesSurface(
                frameState = frameState,
                touchMaskState = touchMaskState,
                preferEs3 = activeBackend != RenderBackendKind.Gles2,
                waitingForInitialFrame = waitingForInitialGpuFrame,
                paused = hud.paused,
                arrowBitmaps = arrowBitmaps,
                receptorBitmaps = receptorBitmaps,
                hurtArrowXBitmap = hurtArrowXBitmap,
                ratingBitmaps = ratingBitmaps,
                noteSplashBitmap = noteSplashBitmap,
                noteSplash = noteSplash,
                customSplashBitmap = customSplashBitmap,
                compiledBitmapsByIndex = compiledBitmapsByIndex,
                ratingPool = ratingPool,
                splashPool = splashPool,
                lanePalettes = lanePalettes,
                videoNaturalWidth = videoNaturalWidth,
                videoNaturalHeight = videoNaturalHeight,
                onVideoSurfaceReady = { surf -> videoController.attachSurface(surf) },
                onGlContextReady = { resolvedLabel ->
                    activeGlLabel = resolvedLabel
                },
                onFirstFrameRendered = {
                    if (waitingForInitialGpuFrame) {
                        waitingForInitialGpuFrame = false
                        onSetPaused(false)
                    }
                },
                onGlFatalFallback = { _ ->
                    forceCanvasFallback = true
                    activeGlLabel = "Canvas 2D (Fallback)"
                    if (waitingForInitialGpuFrame) {
                        waitingForInitialGpuFrame = false
                        onSetPaused(false)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Modo seguro / respaldo Canvas 2D con host TextureView según capa (`0=fondo`, `1=sobre escenario`, `2=sobre HUD`)
            val showBgCanvasVideo = hostVideoActive && hud.video.phase == 2 && hud.video.layer == 0
            val showMidCanvasVideo = hostVideoActive && hud.video.phase == 2 && hud.video.layer == 1

            if (!isOpaqueOverlayVideo) {
                if (showBgCanvasVideo) {
                    GameplayCanvas2dVideoHost(
                        visible = true,
                        fit16_9 = hud.video.fit16_9,
                        opaqueBackdrop = true,
                        videoAspectRatio = videoAspect,
                        onSurfaceReady = { surf -> videoController.attachSurface(surf) },
                        onSurfaceDestroyed = { surf -> videoController.detachSurface(surf) },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Capa escena/mundo
                Canvas(modifier = Modifier.fillMaxSize()) {
                if (frameState.drawTick < 0L) return@Canvas
                val nowNs = System.nanoTime()

                if (frameState.ratingEventId == 0 && ratingPool.lastEventId != 0) {
                    ratingPool.lastEventId = 0
                    ratingPool.clear()
                } else if (frameState.ratingEventId != ratingPool.lastEventId) {
                    ratingPool.lastEventId = frameState.ratingEventId
                    if (frameState.lastRatingCode in 1..4) {
                        val slot = ratingPool.slots[ratingPool.cursor % ratingPool.slots.size]
                        ratingPool.cursor += 1
                        slot.active = true
                        slot.ratingCode = frameState.lastRatingCode
                        slot.startNano = nowNs
                        slot.jitterX = (((ratingPool.cursor * 19) % 28) - 14).toFloat()
                        slot.jitterY = (((ratingPool.cursor * 23) % 24) - 12).toFloat()
                    }
                }

                if (frameState.splashEventId == 0 && splashPool.lastEventId != 0) {
                    splashPool.lastEventId = 0
                    splashPool.clear()
                } else if (frameState.splashEventId != 0 && frameState.splashEventId != splashPool.lastEventId) {
                    splashPool.lastEventId = frameState.splashEventId
                    val mask = (frameState.splashLanesMask and 0xF).let { m ->
                        if (m != 0) m else (1 shl frameState.splashLane.coerceIn(0, 3))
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

                val vw = frameState.virtualWidth.coerceAtLeast(1f)
                val vh = frameState.virtualHeight.coerceAtLeast(1f)
                val u = resolveViewportScale(size.width, size.height, vw, vh)

                drawGameplaySceneLayer(
                    frameState = frameState,
                    nowNs = nowNs,
                    u = u,
                    compiledBitmapsByIndex = compiledBitmapsByIndex,
                    ratingBitmaps = ratingBitmaps,
                    ratingPool = ratingPool,
                    dynamicTextPaint = dynamicTextPaint
                )

                if (!frameState.vignetteOverHud && !showMidCanvasVideo) {
                    drawCameraSideVignette(frameState)
                }
            }

            if (showMidCanvasVideo) {
                GameplayCanvas2dVideoHost(
                    visible = true,
                    fit16_9 = hud.video.fit16_9,
                    opaqueBackdrop = false,
                    videoAspectRatio = videoAspect,
                    onSurfaceReady = { surf -> videoController.attachSurface(surf) },
                    onSurfaceDestroyed = { surf -> videoController.detachSurface(surf) },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Capa strums, notas y splashes
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (frameState.drawTick < 0L) return@Canvas
                val nowNs = System.nanoTime()
                val vw = frameState.virtualWidth.coerceAtLeast(1f)
                val vh = frameState.virtualHeight.coerceAtLeast(1f)
                val u = resolveViewportScale(size.width, size.height, vw, vh)
                val offsetX = resolveViewportOffsetX(size.width, vw, u)
                val offsetY = resolveViewportOffsetY(size.height, vh, u)

                if (!frameState.vignetteOverHud && showMidCanvasVideo) {
                    drawCameraSideVignette(frameState)
                }

                drawClassicHitboxColumns(
                    frameState = frameState,
                    pressedMask = touchMaskState.pressedMask,
                    lanePalettes = lanePalettes
                )

                drawStrumsNotesAndSplashes(
                    frameState = frameState,
                    pressedMask = touchMaskState.pressedMask,
                    nowNs = nowNs,
                    u = u,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    arrowBitmaps = arrowBitmaps,
                    receptorBitmaps = receptorBitmaps,
                    hurtArrowXBitmap = hurtArrowXBitmap,
                    noteSplashBitmap = noteSplashBitmap,
                    noteSplash = noteSplash,
                    customSplashBitmap = customSplashBitmap,
                    splashPool = splashPool,
                    lanePalettes = lanePalettes,
                    dynamicTextPaint = dynamicTextPaint
                )
            }
            }
        }

        GameplayTouchOverlay(
            frameState = frameState,
            isClassicHitbox = isClassicHitbox,
            touchMaskState = touchMaskState
        )

        if (!debugHideHud && !hud.gameOver && !isCutsceneVideo) {
            GameplayHealthBarAndStats(
                frameState = frameState,
                hud = hud,
                healthBarBitmap = healthBarBitmap,
                healthBarConfig = healthBarConfig,
                fallbackPlayerId = fallbackPlayerId,
                fallbackOpponentId = fallbackOpponentId,
                entityNormalIcons = entityNormalIcons,
                entityLosingIcons = entityLosingIcons,
                entityWinningIcons = entityWinningIcons,
                defaultPlayerNormalIcon = defaultPlayerNormalIcon,
                defaultPlayerLosingIcon = defaultPlayerLosingIcon,
                defaultOpponentNormalIcon = defaultOpponentNormalIcon,
                defaultOpponentLosingIcon = defaultOpponentLosingIcon
            )
        }

        // Cortina de pantalla en negro (`screenBlackoutAlpha`) y destello sobre HUD:
        // cubre escenario, flechas y barra de vida, pero conserva visible el conteo "2, 1, ¡YA!" y Pausa.
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (frameState.drawTick < 0L) return@Canvas
            if (!isOpaqueOverlayVideo && frameState.vignetteOverHud) {
                drawCameraSideVignette(frameState)
            }
            val blackoutAlpha = frameState.screenBlackoutAlpha.coerceIn(0f, 1f)
            if (blackoutAlpha > 0.002f) {
                drawRect(
                    color = Color.Black.copy(alpha = blackoutAlpha),
                    topLeft = Offset.Zero,
                    size = size
                )
            }
            if (frameState.flashOverHud && frameState.flashAlpha > 0.002f) {
                drawRect(
                    color = Color(frameState.flashColorArgb).copy(alpha = frameState.flashAlpha.coerceIn(0f, 1f)),
                    topLeft = Offset.Zero,
                    size = size
                )
            }
        }

        if (hostVideoActive && (hud.video.phase == 1 || hud.video.phase == 3 || hud.video.layer == 2)) {
            GameplayCanvas2dVideoHost(
                visible = true,
                fit16_9 = hud.video.fit16_9,
                opaqueBackdrop = true,
                videoAspectRatio = videoAspect,
                onSurfaceReady = { surf -> videoController.attachSurface(surf) },
                onSurfaceDestroyed = { surf -> videoController.detachSurface(surf) },
                modifier = Modifier.fillMaxSize()
            )
        }

        GameplayDebugOverlay(
            showRam = debugShowRam,
            showTelemetry = debugShowTelemetry,
            fps = liveFps,
            frameMs = liveFrameMs,
            compiledBitmapsCount = compiledBitmapsByIndex.count { it != null },
            renderBackendLabel = if (useGpuSurface) activeGlLabel else if (forceCanvasFallback) "Canvas 2D (Fallback)" else resolvedStartBackend.shortBadge,
            frameState = frameState,
            hud = hud
        )

        if (!debugHideHud) {
            GameplayScriptBanner(hud = hud)
        }

        GameplayDialogueOverlay(
            hud = hud,
            fallbackPlayerId = fallbackPlayerId,
            fallbackOpponentId = fallbackOpponentId,
            entityNormalIcons = entityNormalIcons,
            defaultPlayerNormalIcon = defaultPlayerNormalIcon,
            defaultOpponentNormalIcon = defaultOpponentNormalIcon,
            dialoguePortraits = dialoguePortraits,
            dialoguePortraitBitmaps = dialoguePortraitBitmaps,
            dialogueBubble = dialogueBubble,
            dialogueBubbleBitmap = dialogueBubbleBitmap,
            stageEntities = stageEntities,
            compiledBitmapsByIndex = compiledBitmapsByIndex,
            onAdvanceDialogue = onAdvanceDialogue,
            onSkipDialogue = onSkipDialogue
        )

        GameplayVideoSkipOverlay(
            hud = hud,
            onSkipVideo = onSkipVideo
        )

        if (!hud.gameOver && !waitingForInitialGpuFrame && !pendingInitialUnpause) {
            GameplayPauseButton(
                discreet = debugHideHud,
                onPause = {
                    pendingInitialUnpause = false
                    onSetPaused(true)
                }
            )
        }

        GameplayCountdownOverlay(
            hud = hud,
            countdownSlots = countdownSlots,
            countdownBitmaps = countdownBitmaps
        )

        GameplayGameOverOverlay(
            hud = hud,
            onConfirmRetry = onConfirmGameOverRetry,
            onExitToStudio = onExitToStudio
        )

        if (waitingForInitialGpuFrame) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                color = StudioColors.BgPanel.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, StudioColors.AccentCyan.copy(alpha = 0.45f))
            ) {
                Text(
                    text = "Iniciando motor gráfico $activeGlLabel...",
                    color = StudioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        if (!waitingForInitialGpuFrame && !pendingInitialUnpause) {
            GameplayPauseDialog(
                hud = hud,
                debugShowRam = debugShowRam,
                debugShowTelemetry = debugShowTelemetry,
                debugBotplay = debugBotplay,
                debugPracticeMode = debugPracticeMode,
                debugHideHud = debugHideHud,
                onChangeControlMode = onChangeControlMode,
                onToggleDebugRam = { onUpdateDebug(it, debugShowTelemetry, debugBotplay, debugPracticeMode, debugHideHud) },
                onToggleDebugTelemetry = { onUpdateDebug(debugShowRam, it, debugBotplay, debugPracticeMode, debugHideHud) },
                onToggleDebugBotplay = { onUpdateDebug(debugShowRam, debugShowTelemetry, it, debugPracticeMode, debugHideHud) },
                onToggleDebugPractice = { onUpdateDebug(debugShowRam, debugShowTelemetry, debugBotplay, it, debugHideHud) },
                onToggleDebugHideHud = { onUpdateDebug(debugShowRam, debugShowTelemetry, debugBotplay, debugPracticeMode, it) },
                onTriggerGameOver = onTriggerGameOver,
                onResume = { onSetPaused(false) },
                onRestart = onRestart,
                onExitToStudio = onExitToStudio
            )
        }

        GameplayResultsDialog(
            hud = hud,
            onRestart = onRestart,
            onPlayNextWeekSong = onPlayNextWeekSong,
            onExitToStudio = onExitToStudio
        )
    }
}
