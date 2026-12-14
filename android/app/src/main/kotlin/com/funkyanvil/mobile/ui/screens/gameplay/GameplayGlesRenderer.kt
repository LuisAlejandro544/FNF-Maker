// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayGlesRenderer.kt
// Propósito: Renderizador GPU activo para Gameplay sobre OpenGL ES 3.0 por defecto con
// fallback automático a OpenGL ES 2.0. Replica a 60 FPS todo el pipeline visual del estudio:
// mundo con cámara/shake/zoom, entidades Sparrow/Animate y Game Over, popups de calificación,
// viñeta lateral reactiva al beat, receptores con `strumOverrides`, notas/sustain/notas X,
// Note Splashes y objetos dinámicos de scripts sin asignar objetos por frame en `GLThread`.

package com.funkyanvil.mobile.ui.screens.gameplay

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.funkyanvil.mobile.GameplayFrameState
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.MobileControlMode
import com.funkyanvil.mobile.MutableDynamicDrawable
import com.funkyanvil.mobile.MutableGameplayEntity
import com.funkyanvil.mobile.MutableStrumOverride
import com.funkyanvil.mobile.MutableVisibleNote
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.gfx.Gles2dBatch
import com.funkyanvil.mobile.gfx.GlesTextureCache
import com.funkyanvil.mobile.gfx.GlesVideoQuadDrawer
import com.funkyanvil.mobile.gfx.StudioGlTextureView
import com.funkyanvil.mobile.gfx.StudioGlesConfigChooser
import com.funkyanvil.mobile.gfx.StudioGlesContextFactory
import com.funkyanvil.mobile.gfx.parseGlMajorVersion
import com.funkyanvil.mobile.ui.theme.StudioColors
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.roundToInt

/**
 * Copia ligera y reutilizable del estado de frame tomada bajo `frameState.renderLock`
 * para dibujar en `GLThread` sin bloqueos largos ni asignaciones por frame.
 */
internal class GlRenderSnapshot {
    var drawTick: Long = -1L
    var downscroll: Boolean = false
    var gameOver: Boolean = false
    var gameOverPhase: Int = 0
    var controlMode: String = MobileControlMode.TapArrows.key
    var holdingLanesMask: Int = 0
    var opponentHoldingLanesMask: Int = 0
    var songPosMs: Double = 0.0
    var scrollSpeed: Double = 1.8
    var beatPhase: Float = 0f
    var cameraZoom: Float = 1f
    var cameraShake: Float = 0f
    var cameraX: Float = 640f
    var cameraY: Float = 360f
    var virtualWidth: Float = 1280f
    var virtualHeight: Float = 720f
    var hudVisible: Boolean = true
    var hudOpacity: Float = 1f
    var arrowsVisible: Boolean = true
    var arrowsOpacity: Float = 1f
    var flashColorArgb: Int = -1
    var flashAlpha: Float = 0f
    var flashOverHud: Boolean = false
    var vignetteColorArgb: Int = 0xFFEF4444.toInt()
    var vignetteAlpha: Float = 0f
    var vignetteWidth: Float = 0.24f
    var vignettePulse: Float = 0.35f
    var vignetteOverHud: Boolean = false
    var activePlayerIdx: Int = -1
    var activeOpponentIdx: Int = -1
    var lastRatingCode: Int = 0
    var ratingEventId: Int = 0
    var splashEventId: Int = 0
    var splashLane: Int = 0
    var splashLanesMask: Int = 0
    var videoActive: Boolean = false
    var videoPhase: Int = 0
    var videoLayer: Int = 2
    var videoFit16_9: Boolean = true
    var videoNonce: Int = 0

    var entityCount: Int = 0
    val entities = ArrayList<MutableGameplayEntity>(16)

    var visibleNoteCount: Int = 0
    val notes = ArrayList<MutableVisibleNote>(256)

    val strumOverrides = Array(8) { MutableStrumOverride() }

    var dynamicCount: Int = 0
    val dynamics = ArrayList<MutableDynamicDrawable>(16)

    fun copyFrom(src: GameplayFrameState) {
        synchronized(src.renderLock) {
            drawTick = src.drawTick
            if (drawTick < 0L) return
            downscroll = src.downscroll
            gameOver = src.gameOver
            gameOverPhase = src.gameOverPhase
            controlMode = src.controlMode
            holdingLanesMask = src.holdingLanesMask
            opponentHoldingLanesMask = src.opponentHoldingLanesMask
            songPosMs = src.songPosMs
            scrollSpeed = src.scrollSpeed
            beatPhase = src.beatPhase
            cameraZoom = src.cameraZoom
            cameraShake = src.cameraShake
            cameraX = src.cameraX
            cameraY = src.cameraY
            virtualWidth = src.virtualWidth
            virtualHeight = src.virtualHeight
            hudVisible = src.hudVisible
            hudOpacity = src.hudOpacity
            arrowsVisible = src.arrowsVisible
            arrowsOpacity = src.arrowsOpacity
            flashColorArgb = src.flashColorArgb
            flashAlpha = src.flashAlpha
            flashOverHud = src.flashOverHud
            vignetteColorArgb = src.vignetteColorArgb
            vignetteAlpha = src.vignetteAlpha
            vignetteWidth = src.vignetteWidth
            vignettePulse = src.vignettePulse
            vignetteOverHud = src.vignetteOverHud
            activePlayerIdx = src.activePlayerIdx
            activeOpponentIdx = src.activeOpponentIdx
            lastRatingCode = src.lastRatingCode
            ratingEventId = src.ratingEventId
            splashEventId = src.splashEventId
            splashLane = src.splashLane
            splashLanesMask = src.splashLanesMask
            videoActive = src.videoActive
            videoPhase = src.videoPhase
            videoLayer = src.videoLayer
            videoFit16_9 = src.videoFit16_9
            videoNonce = src.videoNonce

            entityCount = src.entityCount
            while (entities.size < entityCount) entities.add(MutableGameplayEntity())
            for (i in 0 until entityCount) {
                val s = src.entitiesPool[i]
                val d = entities[i]
                d.x = s.x
                d.y = s.y
                d.width = s.width
                d.height = s.height
                d.scale = s.scale
                d.opacity = s.opacity
                d.rotationDeg = s.rotationDeg
                d.visible = s.visible
                d.flipX = s.flipX
                d.preloadRequested = s.preloadRequested
                d.retired = s.retired
                d.roleCode = s.roleCode
                d.hasFrame = s.hasFrame
                d.frameRotated = s.frameRotated
                d.atlasX = s.atlasX
                d.atlasY = s.atlasY
                d.atlasW = s.atlasW
                d.atlasH = s.atlasH
                d.offX = s.offX
                d.offY = s.offY
                d.logicalW = s.logicalW
                d.logicalH = s.logicalH
                d.pageIndex = s.pageIndex
            }

            visibleNoteCount = src.visibleNoteCount
            while (notes.size < visibleNoteCount) notes.add(MutableVisibleNote())
            for (i in 0 until visibleNoteCount) {
                val s = src.notesPool[i]
                val d = notes[i]
                d.id = s.id
                d.timeMs = s.timeMs
                d.sustainMs = s.sustainMs
                d.direction = s.direction
                d.isPlayer = s.isPlayer
                d.headHit = s.headHit
                d.noteKindCode = s.noteKindCode
            }

            for (i in 0 until 8) {
                val s = src.strumOverrides[i]
                val d = strumOverrides[i]
                d.offsetX = s.offsetX
                d.offsetY = s.offsetY
                d.angle = s.angle
                d.scale = s.scale
                d.alpha = s.alpha
            }

            dynamicCount = src.dynamicCount
            while (dynamics.size < dynamicCount) dynamics.add(MutableDynamicDrawable())
            for (i in 0 until dynamicCount) {
                val s = src.dynamicPool[i]
                val d = dynamics[i]
                d.isText = s.isText
                d.isHud = s.isHud
                d.visible = s.visible
                d.x = s.x
                d.y = s.y
                d.width = s.width
                d.height = s.height
                d.opacity = s.opacity
                d.angle = s.angle
                d.colorArgb = s.colorArgb
                d.text = s.text
            }
        }
    }
}

internal class GameplayGlesRenderer(
    private val frameState: GameplayFrameState,
    private val touchMaskState: GameplayTouchMaskState,
    ratingPool: RatingPopupPoolHolder,
    splashPool: SplashPoolHolder,
    private val onGlContextReady: (resolvedLabel: String) -> Unit,
    private val onFirstFrameRendered: () -> Unit,
    private val onGlFatalFallback: (reason: String) -> Unit,
    private val onVideoSurfaceReady: (Surface?) -> Unit,
    private val onVideoFrameAvailable: () -> Unit
) : GLSurfaceView.Renderer {

    private val painter = GameplayScenePainter(ratingPool, splashPool)

    var compiledBitmapsByIndex: List<LoadedEntityBitmap?>
        get() = painter.compiledBitmapsByIndex
        set(value) { painter.compiledBitmapsByIndex = value }
    var arrowBitmaps: Map<Int, ImageBitmap>
        get() = painter.arrowBitmaps
        set(value) { painter.arrowBitmaps = value }
    var receptorBitmaps: Map<Int, ImageBitmap>
        get() = painter.receptorBitmaps
        set(value) { painter.receptorBitmaps = value }
    var hurtArrowXBitmap: ImageBitmap?
        get() = painter.hurtArrowXBitmap
        set(value) { painter.hurtArrowXBitmap = value }
    var ratingBitmaps: Map<Int, ImageBitmap>
        get() = painter.ratingBitmaps
        set(value) { painter.ratingBitmaps = value }
    var noteSplashBitmap: ImageBitmap?
        get() = painter.noteSplashBitmap
        set(value) { painter.noteSplashBitmap = value }
    var noteSplash: NoteSplashSnapshot
        get() = painter.noteSplash
        set(value) { painter.noteSplash = value }
    var customSplashBitmap: LoadedEntityBitmap?
        get() = painter.customSplashBitmap
        set(value) { painter.customSplashBitmap = value }
    var lanePalettes: List<ArrowLanePalette>
        get() = painter.lanePalettes
        set(value) { painter.lanePalettes = value }
    var densityPx: Float
        get() = painter.densityPx
        set(value) { painter.densityPx = value }

    @Volatile var eglRequestedMajor: Int = 3
    @Volatile var eglFellBackToEs2: Boolean = false
    @Volatile var videoNaturalW: Int = 16
    @Volatile var videoNaturalH: Int = 9

    private val mainHandler = Handler(Looper.getMainLooper())
    private val snap = GlRenderSnapshot()
    private val batch = Gles2dBatch()
    private val texCache = GlesTextureCache()
    private val videoDrawer = GlesVideoQuadDrawer(
        onSurfaceCreatedForVideo = { surf ->
            mainHandler.post { onVideoSurfaceReady(surf) }
        },
        onVideoFrameAvailable = onVideoFrameAvailable
    )

    private var viewW: Float = 1280f
    private var viewH: Float = 720f
    private var glInitializedOk: Boolean = false
    private var firstDrawVerified: Boolean = false
    private var firstFrameNotified: Boolean = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(
            StudioColors.BgDark.red,
            StudioColors.BgDark.green,
            StudioColors.BgDark.blue,
            1.0f
        )
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        // Mantener el canal alfa del framebuffer en 1.0 para que el SurfaceView nunca trasluzca negro
        GLES20.glBlendFuncSeparate(
            GLES20.GL_ONE,
            GLES20.GL_ONE_MINUS_SRC_ALPHA,
            GLES20.GL_ZERO,
            GLES20.GL_ONE
        )

        val versionStr = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        val parsedMajor = parseGlMajorVersion(versionStr)
        val effectiveMajor = minOf(parsedMajor, eglRequestedMajor.coerceAtLeast(2))

        firstDrawVerified = false
        texCache.releaseAll()
        texCache.refreshGlLimits()

        glInitializedOk = batch.initGl(effectiveMajor)
        if (!glInitializedOk) {
            mainHandler.post {
                onGlFatalFallback("Error compilando shaders/buffers OpenGL ES")
            }
            return
        }

        videoDrawer.initGl(effectiveMajor)
        painter.warmupInitialTextures(texCache)

        val fellBackInShader = effectiveMajor >= 3 && !batch.usingEs3Shader
        val resolvedLabel = when {
            effectiveMajor >= 3 && batch.usingEs3Shader -> "GLES 3.0"
            eglFellBackToEs2 || fellBackInShader -> "GLES 2.0 (Fallback)"
            else -> "GLES 2.0"
        }
        mainHandler.post {
            onGlContextReady(resolvedLabel)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        viewW = safeW.toFloat()
        viewH = safeH.toFloat()
        GLES20.glViewport(0, 0, safeW, safeH)
        batch.setViewport(safeW, safeH)
        videoDrawer.setViewport(safeW, safeH)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!glInitializedOk || viewW <= 1f || viewH <= 1f) {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }

        snap.copyFrom(frameState)
        val isCutsceneClearBlack = snap.drawTick < 0L ||
            (snap.videoActive && (snap.videoPhase == 1 || snap.videoPhase == 3 || snap.videoLayer == 2))
        if (isCutsceneClearBlack) {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
        } else {
            GLES20.glClearColor(
                StudioColors.BgDark.red,
                StudioColors.BgDark.green,
                StudioColors.BgDark.blue,
                1.0f
            )
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (snap.drawTick < 0L) return

        renderCurrentSnapshot()

        if (!firstDrawVerified) {
            val drawErr = batch.consumeFirstError()
            if (drawErr != GLES20.GL_NO_ERROR) {
                if (batch.usingEs3Shader) {
                    // Fallback automático en caliente a GLES 2.0 sin VAO si el driver rechazó el draw ES 3.0
                    if (batch.initGl(2)) {
                        batch.setViewport(viewW.roundToInt(), viewH.roundToInt())
                        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                        renderCurrentSnapshot()
                        val retryErr = batch.consumeFirstError()
                        if (retryErr == GLES20.GL_NO_ERROR) {
                            firstDrawVerified = true
                            mainHandler.post { onGlContextReady("GLES 2.0 (Fallback)") }
                        } else {
                            glInitializedOk = false
                            mainHandler.post { onGlFatalFallback("Error OpenGL ES ($retryErr)") }
                            return
                        }
                    } else {
                        glInitializedOk = false
                        mainHandler.post { onGlFatalFallback("Error inicializando fallback GLES 2.0") }
                        return
                    }
                } else {
                    glInitializedOk = false
                    mainHandler.post { onGlFatalFallback("Error OpenGL ES ($drawErr)") }
                    return
                }
            } else {
                firstDrawVerified = true
            }
        }

        if (!firstFrameNotified) {
            firstFrameNotified = true
            mainHandler.post { onFirstFrameRendered() }
        }
    }

    private fun renderCurrentSnapshot() {
        texCache.beginFrame()
        batch.beginFrame()

        val videoActive = snap.videoActive
        videoDrawer.notifyVideoNonce(if (videoActive) snap.videoNonce else 0)
        if (videoActive) {
            videoDrawer.updateTexImageIfNeeded()
        }

        painter.renderSnapshot(
            snap = snap,
            batch = batch,
            texCache = texCache,
            viewW = viewW,
            viewH = viewH,
            pressedMask = touchMaskState.pressedMask,
            drawOesVideoPass = { drawBlackBackdrop ->
                drawOesVideoPass(drawBlackBackdrop)
            }
        )

        batch.endFrame()
    }

    private fun drawOesVideoPass(drawBlackBackdrop: Boolean) {
        if (drawBlackBackdrop) {
            batch.pushMatrix()
            batch.setTopIdentity()
            batch.drawSolidRect(-4f, -4f, viewW + 8f, viewH + 8f, 0xFF000000.toInt(), alphaScale = 1f)
            batch.popMatrix()
        }
        batch.flush()
        videoDrawer.drawQuad(
            fit16_9 = snap.videoFit16_9,
            videoNaturalW = videoNaturalW,
            videoNaturalH = videoNaturalH
        )
        batch.invalidateShaderState()
    }

    fun releaseGl() {
        glInitializedOk = false
        firstDrawVerified = false
        videoDrawer.releaseGl()
        texCache.releaseAll()
        batch.releaseGl()
    }
}

@Composable
internal fun GameplayGlesSurface(
    frameState: GameplayFrameState,
    touchMaskState: GameplayTouchMaskState,
    preferEs3: Boolean,
    waitingForInitialFrame: Boolean,
    paused: Boolean,
    arrowBitmaps: Map<Int, ImageBitmap>,
    receptorBitmaps: Map<Int, ImageBitmap>,
    hurtArrowXBitmap: ImageBitmap?,
    ratingBitmaps: Map<Int, ImageBitmap>,
    noteSplashBitmap: ImageBitmap?,
    noteSplash: NoteSplashSnapshot = NoteSplashSnapshot(),
    customSplashBitmap: LoadedEntityBitmap? = null,
    compiledBitmapsByIndex: List<LoadedEntityBitmap?>,
    ratingPool: RatingPopupPoolHolder,
    splashPool: SplashPoolHolder,
    lanePalettes: List<ArrowLanePalette>,
    videoNaturalWidth: Int,
    videoNaturalHeight: Int,
    onVideoSurfaceReady: (Surface?) -> Unit,
    onGlContextReady: (resolvedLabel: String) -> Unit,
    onFirstFrameRendered: () -> Unit,
    onGlFatalFallback: (reason: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnContextReady by rememberUpdatedState(onGlContextReady)
    val currentOnFirstFrame by rememberUpdatedState(onFirstFrameRendered)
    val currentOnFatalFallback by rememberUpdatedState(onGlFatalFallback)
    val currentOnVideoSurfaceReady by rememberUpdatedState(onVideoSurfaceReady)

    key(preferEs3) {
        val glViewRef = remember(preferEs3) { arrayOfNulls<StudioGlTextureView>(1) }
        val renderer = remember(frameState, touchMaskState, ratingPool, splashPool, preferEs3) {
            GameplayGlesRenderer(
                frameState = frameState,
                touchMaskState = touchMaskState,
                ratingPool = ratingPool,
                splashPool = splashPool,
                onGlContextReady = { label -> currentOnContextReady(label) },
                onFirstFrameRendered = { currentOnFirstFrame() },
                onGlFatalFallback = { reason -> currentOnFatalFallback(reason) },
                onVideoSurfaceReady = { surf -> currentOnVideoSurfaceReady(surf) },
                onVideoFrameAvailable = { glViewRef[0]?.requestRender() }
            )
        }

        val glView = remember(context, renderer, preferEs3) {
            renderer.densityPx = context.resources.displayMetrics.density.coerceAtLeast(1f)
            renderer.compiledBitmapsByIndex = compiledBitmapsByIndex
            renderer.arrowBitmaps = arrowBitmaps
            renderer.receptorBitmaps = receptorBitmaps
            renderer.hurtArrowXBitmap = hurtArrowXBitmap
            renderer.ratingBitmaps = ratingBitmaps
            renderer.noteSplashBitmap = noteSplashBitmap
            renderer.noteSplash = noteSplash
            renderer.customSplashBitmap = customSplashBitmap
            renderer.lanePalettes = lanePalettes
            renderer.videoNaturalW = videoNaturalWidth
            renderer.videoNaturalH = videoNaturalHeight
            try {
                StudioGlTextureView(context).apply {
                    // TextureView opaca compuesta en HWUI sin hole-punching de SurfaceView ni recorte por muesca
                    setEGLConfigChooser(StudioGlesConfigChooser(preferEs3 = preferEs3))
                    setEGLContextFactory(
                        StudioGlesContextFactory(preferEs3 = preferEs3) { actualMajor, fellBack ->
                            renderer.eglRequestedMajor = actualMajor
                            renderer.eglFellBackToEs2 = fellBack
                        }
                    )
                    setOnFatalErrorListener { reason -> currentOnFatalFallback(reason) }
                    preserveEGLContextOnPause = true
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    glViewRef[0] = this
                }
            } catch (err: Throwable) {
                currentOnFatalFallback(err.message ?: "Error creando StudioGlTextureView")
                null
            }
        }

        SideEffect {
            val bitmapsChanged = renderer.compiledBitmapsByIndex !== compiledBitmapsByIndex ||
                renderer.customSplashBitmap !== customSplashBitmap
            renderer.compiledBitmapsByIndex = compiledBitmapsByIndex
            renderer.arrowBitmaps = arrowBitmaps
            renderer.receptorBitmaps = receptorBitmaps
            renderer.hurtArrowXBitmap = hurtArrowXBitmap
            renderer.ratingBitmaps = ratingBitmaps
            renderer.noteSplashBitmap = noteSplashBitmap
            renderer.noteSplash = noteSplash
            renderer.customSplashBitmap = customSplashBitmap
            renderer.lanePalettes = lanePalettes
            renderer.videoNaturalW = videoNaturalWidth
            renderer.videoNaturalH = videoNaturalHeight
            if (bitmapsChanged) {
                glView?.requestRender()
            }
        }

        // Sincronización 1:1 con `withFrameNanos` / `onDrawTickCommitted` evita el desfase de
        // BufferQueue entre GLThread y el hilo principal que provocaba caídas cíclicas de FPS.
        val desiredMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY

        LaunchedEffect(glView, waitingForInitialFrame, paused) {
            val view = glView ?: return@LaunchedEffect
            if (view.renderMode != desiredMode) {
                view.renderMode = desiredMode
            }
            view.requestRender()
        }

        DisposableEffect(lifecycleOwner, glView, frameState) {
            val view = glView
            val commitCallback: () -> Unit = {
                view?.requestRender()
            }
            if (view != null) {
                frameState.onDrawTickCommitted = commitCallback
                view.requestRender()
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        view?.onResume()
                        view?.requestRender()
                    }
                    Lifecycle.Event.ON_PAUSE -> view?.onPause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                if (frameState.onDrawTickCommitted === commitCallback) {
                    frameState.onDrawTickCommitted = null
                }
                lifecycleOwner.lifecycle.removeObserver(observer)
                glViewRef[0] = null
                view?.releaseAndStop(Runnable {
                    renderer.releaseGl()
                })
            }
        }

        AndroidView(
            modifier = modifier,
            factory = { ctx -> glView ?: View(ctx) },
            update = { view ->
                val activeGlView = view as? StudioGlTextureView ?: return@AndroidView
                if (activeGlView.renderMode != desiredMode) {
                    activeGlView.renderMode = desiredMode
                }
                activeGlView.requestRender()
            }
        )
    }
}
