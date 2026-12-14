// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayVulkanRenderer.kt
// Propósito: Renderizador GPU de Gameplay sobre Vulkan 1.1+ (`StudioVulkanTextureView`) con respaldo
// automático a OpenGL ES 3.0 -> 2.0 en caso de error de driver. Usa `GameplayScenePainter` compartido
// para garantizar paridad visual exacta con OpenGL ES y Canvas 2D.

package com.funkyanvil.mobile.ui.screens.gameplay

import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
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
import com.funkyanvil.mobile.NoteSplashSnapshot
import com.funkyanvil.mobile.gfx.StudioVulkanTextureView
import com.funkyanvil.mobile.gfx.Vulkan2dBatch
import com.funkyanvil.mobile.gfx.VulkanFrameRenderer
import com.funkyanvil.mobile.gfx.VulkanTextureCache
import com.funkyanvil.mobile.ui.theme.StudioColors

internal class GameplayVulkanRenderer(
    private val frameState: GameplayFrameState,
    private val touchMaskState: GameplayTouchMaskState,
    ratingPool: RatingPopupPoolHolder,
    splashPool: SplashPoolHolder,
    private val onVulkanReady: (resolvedLabel: String) -> Unit,
    private val onFirstFrameRendered: () -> Unit,
    private val onVulkanFatalFallback: (reason: String) -> Unit
) : VulkanFrameRenderer {

    val painter = GameplayScenePainter(ratingPool, splashPool)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val snap = GlRenderSnapshot()
    private val batch = Vulkan2dBatch()
    private val texCache = VulkanTextureCache()

    private var firstFrameNotified = false
    private var proceduralReady = false

    override fun onVulkanDeviceReady(handle: Long, label: String, maxTextureSize: Int) {
        texCache.vulkanHandle = handle
        texCache.maxTextureSize = maxTextureSize
        proceduralReady = batch.initProceduralTextures(texCache)
        if (!proceduralReady) {
            mainHandler.post { onVulkanFatalFallback("No se pudieron subir texturas base Vulkan 1.1") }
            return
        }
        painter.warmupInitialTextures(texCache)
        mainHandler.post { onVulkanReady(label) }
    }

    override fun onVulkanDrawFrame(handle: Long, width: Int, height: Int): Int {
        if (!proceduralReady || width <= 1 || height <= 1) return 1

        snap.copyFrom(frameState)
        if (snap.drawTick < 0L) {
            return batch.submitFrameToRust(
                vulkanHandle = handle,
                clearR = StudioColors.BgDark.red,
                clearG = StudioColors.BgDark.green,
                clearB = StudioColors.BgDark.blue,
                clearA = 1.0f,
                viewW = width,
                viewH = height
            )
        }

        val isCutsceneOverAll = snap.videoActive && (snap.videoPhase == 1 || snap.videoPhase == 3 || snap.videoLayer == 2)
        val transparentForHostVideo = snap.videoActive && !isCutsceneOverAll && (snap.videoPhase == 2 && snap.videoLayer == 0)

        val clearR = if (isCutsceneOverAll || transparentForHostVideo) 0f else StudioColors.BgDark.red
        val clearG = if (isCutsceneOverAll || transparentForHostVideo) 0f else StudioColors.BgDark.green
        val clearB = if (isCutsceneOverAll || transparentForHostVideo) 0f else StudioColors.BgDark.blue
        val clearA = if (transparentForHostVideo) 0f else 1f

        texCache.beginFrame()
        batch.beginFrame()
        if (!isCutsceneOverAll) {
            painter.renderSnapshot(
                snap = snap,
                batch = batch,
                texCache = texCache,
                viewW = width.toFloat(),
                viewH = height.toFloat(),
                pressedMask = touchMaskState.pressedMask,
                drawOesVideoPass = null
            )
        }
        batch.endFrame()

        val res = batch.submitFrameToRust(
            vulkanHandle = handle,
            clearR = clearR,
            clearG = clearG,
            clearB = clearB,
            clearA = clearA,
            viewW = width,
            viewH = height
        )

        if (res >= 0 && !firstFrameNotified) {
            firstFrameNotified = true
            mainHandler.post { onFirstFrameRendered() }
        }
        return res
    }

    override fun onVulkanRelease(handle: Long) {
        proceduralReady = false
        texCache.releaseAll()
        batch.releaseTextures()
        texCache.vulkanHandle = 0L
    }
}

@Composable
internal fun GameplayVulkanSurface(
    frameState: GameplayFrameState,
    touchMaskState: GameplayTouchMaskState,
    waitingForInitialFrame: Boolean,
    paused: Boolean,
    transparentBackdropForVideo: Boolean,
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
    onVulkanContextReady: (resolvedLabel: String) -> Unit,
    onFirstFrameRendered: () -> Unit,
    onVulkanFatalFallback: (reason: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnReady by rememberUpdatedState(onVulkanContextReady)
    val currentOnFirstFrame by rememberUpdatedState(onFirstFrameRendered)
    val currentOnFatalFallback by rememberUpdatedState(onVulkanFatalFallback)

    val renderer = remember(frameState, touchMaskState, ratingPool, splashPool) {
        GameplayVulkanRenderer(
            frameState = frameState,
            touchMaskState = touchMaskState,
            ratingPool = ratingPool,
            splashPool = splashPool,
            onVulkanReady = { label -> currentOnReady(label) },
            onFirstFrameRendered = { currentOnFirstFrame() },
            onVulkanFatalFallback = { reason -> currentOnFatalFallback(reason) }
        )
    }

    val vkView = remember(context, renderer) {
        renderer.painter.densityPx = context.resources.displayMetrics.density.coerceAtLeast(1f)
        renderer.painter.compiledBitmapsByIndex = compiledBitmapsByIndex
        renderer.painter.arrowBitmaps = arrowBitmaps
        renderer.painter.receptorBitmaps = receptorBitmaps
        renderer.painter.hurtArrowXBitmap = hurtArrowXBitmap
        renderer.painter.ratingBitmaps = ratingBitmaps
        renderer.painter.noteSplashBitmap = noteSplashBitmap
        renderer.painter.noteSplash = noteSplash
        renderer.painter.customSplashBitmap = customSplashBitmap
        renderer.painter.lanePalettes = lanePalettes
        try {
            StudioVulkanTextureView(context).apply {
                isOpaque = !transparentBackdropForVideo
                setOnFatalErrorListener { reason -> currentOnFatalFallback(reason) }
                setRenderer(renderer)
            }
        } catch (err: Throwable) {
            currentOnFatalFallback(err.message ?: "Error creando StudioVulkanTextureView")
            null
        }
    }

    SideEffect {
        val bitmapsChanged = renderer.painter.compiledBitmapsByIndex !== compiledBitmapsByIndex ||
            renderer.painter.customSplashBitmap !== customSplashBitmap
        renderer.painter.compiledBitmapsByIndex = compiledBitmapsByIndex
        renderer.painter.arrowBitmaps = arrowBitmaps
        renderer.painter.receptorBitmaps = receptorBitmaps
        renderer.painter.hurtArrowXBitmap = hurtArrowXBitmap
        renderer.painter.ratingBitmaps = ratingBitmaps
        renderer.painter.noteSplashBitmap = noteSplashBitmap
        renderer.painter.noteSplash = noteSplash
        renderer.painter.customSplashBitmap = customSplashBitmap
        renderer.painter.lanePalettes = lanePalettes
        if (vkView != null && vkView.isOpaque == transparentBackdropForVideo) {
            vkView.isOpaque = !transparentBackdropForVideo
            vkView.requestRender()
        } else if (bitmapsChanged) {
            vkView?.requestRender()
        }
    }

    LaunchedEffect(vkView, waitingForInitialFrame, paused) {
        vkView?.requestRender()
    }

    DisposableEffect(lifecycleOwner, vkView, frameState) {
        val view = vkView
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
            view?.releaseAndStop()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx -> vkView ?: View(ctx) },
        update = { view ->
            (view as? StudioVulkanTextureView)?.requestRender()
        }
    )
}
