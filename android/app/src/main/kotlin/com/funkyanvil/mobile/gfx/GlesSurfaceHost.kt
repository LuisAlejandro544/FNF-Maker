// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/GlesSurfaceHost.kt
// Propósito: Host modular basado en `TextureView` + `EGL10` (`StudioGlTextureView`) para
// inicializar un contexto GPU OpenGL ES 3.0 por defecto con selección estricta de
// configuración RGBA8888 (sin MSAA ni profundidad innecesaria) y fallback automático a
// OpenGL ES 2.0 sobre Compose (`AndroidView`), evitando el recorte por muesca/cámara dinámica
// que provocan las ventanas con `SurfaceView` / `GLSurfaceView`.

package com.funkyanvil.mobile.gfx

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import javax.microedition.khronos.opengles.GL10
import kotlin.concurrent.withLock

private const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
private const val EGL_OPENGL_ES2_BIT = 0x0004
private const val EGL_OPENGL_ES3_BIT_KHR = 0x0040
private const val EGL_CONTEXT_LOST_ERR = 0x300E

/**
 * Selector estricto de configuración EGL compatible con Mali / Adreno / PowerVR en ES 3.0 y 2.0:
 * evalúa todas las configuraciones candidatas y prioriza RGBA8888 exacto sin depth/stencil/MSAA.
 */
class StudioGlesConfigChooser(
    private val preferEs3: Boolean = true
) : GLSurfaceView.EGLConfigChooser {

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        if (preferEs3) {
            pickBestConfig(egl, display, EGL_OPENGL_ES3_BIT_KHR)?.let { return it }
        }
        pickBestConfig(egl, display, EGL_OPENGL_ES2_BIT)?.let { return it }
        pickFallbackConfig(egl, display)?.let { return it }
        throw IllegalStateException("No se encontró ninguna configuración EGL compatible con OpenGL ES.")
    }

    private fun pickBestConfig(
        egl: EGL10,
        display: EGLDisplay,
        renderableBit: Int
    ): EGLConfig? {
        val spec = intArrayOf(
            EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
            EGL10.EGL_RENDERABLE_TYPE, renderableBit,
            EGL10.EGL_RED_SIZE, 8,
            EGL10.EGL_GREEN_SIZE, 8,
            EGL10.EGL_BLUE_SIZE, 8,
            EGL10.EGL_NONE
        )
        val numConfigs = IntArray(1)
        if (!egl.eglChooseConfig(display, spec, null, 0, numConfigs) || numConfigs[0] <= 0) {
            return null
        }
        val count = numConfigs[0].coerceAtMost(64)
        val configs = arrayOfNulls<EGLConfig>(count)
        if (!egl.eglChooseConfig(display, spec, configs, count, numConfigs) || numConfigs[0] <= 0) {
            return null
        }

        var bestConfig: EGLConfig? = null
        var bestScore = Int.MAX_VALUE
        val value = IntArray(1)
        fun attr(cfg: EGLConfig, attribute: Int, defaultVal: Int = 0): Int {
            return if (egl.eglGetConfigAttrib(display, cfg, attribute, value)) value[0] else defaultVal
        }

        for (i in 0 until numConfigs[0].coerceAtMost(count)) {
            val cfg = configs[i] ?: continue
            val r = attr(cfg, EGL10.EGL_RED_SIZE)
            val g = attr(cfg, EGL10.EGL_GREEN_SIZE)
            val b = attr(cfg, EGL10.EGL_BLUE_SIZE)
            val a = attr(cfg, EGL10.EGL_ALPHA_SIZE)
            val depth = attr(cfg, EGL10.EGL_DEPTH_SIZE)
            val stencil = attr(cfg, EGL10.EGL_STENCIL_SIZE)
            val sampleBuffers = attr(cfg, EGL10.EGL_SAMPLE_BUFFERS)
            val samples = attr(cfg, EGL10.EGL_SAMPLES)
            val caveat = attr(cfg, EGL10.EGL_CONFIG_CAVEAT, EGL10.EGL_NONE)

            if (r < 8 || g < 8 || b < 8) continue
            var score = 0
            if (caveat == EGL10.EGL_SLOW_CONFIG) score += 10_000
            score += (r - 8) * 10 + (g - 8) * 10 + (b - 8) * 10
            if (a != 0 && a != 8) score += 200
            score += depth * 2 + stencil * 2
            score += sampleBuffers * 500 + samples * 50
            if (score < bestScore) {
                bestScore = score
                bestConfig = cfg
            }
        }
        return bestConfig ?: configs.firstOrNull { it != null }
    }

    private fun pickFallbackConfig(egl: EGL10, display: EGLDisplay): EGLConfig? {
        val spec = intArrayOf(
            EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
            EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
            EGL10.EGL_NONE
        )
        val numConfigs = IntArray(1)
        val configs = arrayOfNulls<EGLConfig>(16)
        if (egl.eglChooseConfig(display, spec, configs, configs.size, numConfigs) && numConfigs[0] > 0) {
            return configs.firstOrNull { it != null }
        }
        return null
    }
}

/**
 * Factoría de contexto EGL que intenta crear OpenGL ES 3.0 primero cuando `preferEs3 = true`
 * y realiza fallback automático a OpenGL ES 2.0 si el controlador rechaza la versión 3.0.
 */
class StudioGlesContextFactory(
    private val preferEs3: Boolean = true,
    private val onContextResolved: ((actualMajor: Int, fellBackToEs2: Boolean) -> Unit)? = null
) : GLSurfaceView.EGLContextFactory {

    override fun createContext(
        egl: EGL10,
        display: EGLDisplay,
        eglConfig: EGLConfig
    ): EGLContext {
        // Limpiar cualquier error EGL previo antes de intentar ES 3.0
        egl.eglGetError()

        if (preferEs3) {
            val es3Attribs = intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL10.EGL_NONE)
            val es3Ctx = egl.eglCreateContext(display, eglConfig, EGL10.EGL_NO_CONTEXT, es3Attribs)
            val err = egl.eglGetError()
            if (es3Ctx != null && es3Ctx !== EGL10.EGL_NO_CONTEXT && err == EGL10.EGL_SUCCESS) {
                onContextResolved?.invoke(3, false)
                return es3Ctx
            }
            if (es3Ctx != null && es3Ctx !== EGL10.EGL_NO_CONTEXT) {
                egl.eglDestroyContext(display, es3Ctx)
            }
        }

        egl.eglGetError()
        val es2Attribs = intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL10.EGL_NONE)
        val es2Ctx = egl.eglCreateContext(display, eglConfig, EGL10.EGL_NO_CONTEXT, es2Attribs)
        val err2 = egl.eglGetError()
        if (es2Ctx != null && es2Ctx !== EGL10.EGL_NO_CONTEXT && err2 == EGL10.EGL_SUCCESS) {
            onContextResolved?.invoke(2, preferEs3)
            return es2Ctx
        }
        if (es2Ctx != null && es2Ctx !== EGL10.EGL_NO_CONTEXT) {
            egl.eglDestroyContext(display, es2Ctx)
        }

        throw IllegalStateException("No se pudo crear contexto OpenGL ES 3.0 ni 2.0 (EGL error=$err2).")
    }

    override fun destroyContext(egl: EGL10, display: EGLDisplay, context: EGLContext) {
        egl.eglDestroyContext(display, context)
    }
}

fun parseGlMajorVersion(versionStr: String): Int {
    val match = Regex("""OpenGL\s+ES(?:-CM)?\s+(\d+)""").find(versionStr)
    val parsed = match?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (parsed != null && parsed >= 3) 3 else 2
}

/**
 * Vista OpenGL ES 2.0/3.0 sobre `TextureView` + hilo dedicado `EGL10`:
 * se compone dentro del árbol HWUI estándar (sin `SurfaceView` ni hole-punching de `PhoneWindow`),
 * logrando pantalla completa real bajo cámaras perforadas / islas dinámicas igual que Canvas 2D.
 */
class StudioGlTextureView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    private var configChooser: GLSurfaceView.EGLConfigChooser = StudioGlesConfigChooser(preferEs3 = true)
    private var contextFactory: GLSurfaceView.EGLContextFactory = StudioGlesContextFactory(preferEs3 = true)
    private var renderer: GLSurfaceView.Renderer? = null
    private var onFatalErrorListener: ((String) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var glThread: GlRenderThread? = null
    private var detached = false
    private var currentSurfaceTexture: SurfaceTexture? = null
    private var currentSurfaceWidth: Int = 0
    private var currentSurfaceHeight: Int = 0

    @Volatile
    var preserveEGLContextOnPause: Boolean = true

    @Volatile
    var renderMode: Int = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        set(value) {
            field = value
            glThread?.setRenderMode(value)
        }

    init {
        isOpaque = true
        fitsSystemWindows = false
        surfaceTextureListener = this
    }

    fun setEGLConfigChooser(chooser: GLSurfaceView.EGLConfigChooser) {
        check(glThread == null) { "setEGLConfigChooser debe llamarse antes de setRenderer" }
        configChooser = chooser
    }

    fun setEGLContextFactory(factory: GLSurfaceView.EGLContextFactory) {
        check(glThread == null) { "setEGLContextFactory debe llamarse antes de setRenderer" }
        contextFactory = factory
    }

    fun setOnFatalErrorListener(listener: ((String) -> Unit)?) {
        onFatalErrorListener = listener
    }

    fun setRenderer(renderer: GLSurfaceView.Renderer) {
        check(this.renderer == null) { "setRenderer ya fue configurado en StudioGlTextureView" }
        this.renderer = renderer
        startThreadIfNeeded()
    }

    fun requestRender() {
        glThread?.requestRender()
    }

    fun onPause() {
        glThread?.onPause()
    }

    fun onResume() {
        glThread?.onResume()
    }

    fun queueEvent(runnable: Runnable) {
        glThread?.queueEvent(runnable)
    }

    fun releaseAndStop(cleanupOnGlThread: Runnable? = null) {
        glThread?.requestExit(cleanupOnGlThread)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (detached && renderer != null && (glThread == null || glThread?.isExited() == true)) {
            startThreadIfNeeded()
            val st = currentSurfaceTexture ?: surfaceTexture
            if (st != null && isAvailable && width > 0 && height > 0) {
                glThread?.onSurfaceAvailable(st, width, height)
            }
        }
        detached = false
    }

    override fun onDetachedFromWindow() {
        glThread?.requestExitAndWait()
        detached = true
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        currentSurfaceTexture = surface
        currentSurfaceWidth = width.coerceAtLeast(1)
        currentSurfaceHeight = height.coerceAtLeast(1)
        glThread?.onSurfaceAvailable(surface, currentSurfaceWidth, currentSurfaceHeight)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        currentSurfaceTexture = surface
        currentSurfaceWidth = width.coerceAtLeast(1)
        currentSurfaceHeight = height.coerceAtLeast(1)
        glThread?.onWindowResize(surface, currentSurfaceWidth, currentSurfaceHeight)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (currentSurfaceTexture === surface) {
            currentSurfaceTexture = null
        }
        glThread?.onSurfaceDestroyed(surface)
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startThreadIfNeeded() {
        val activeRenderer = renderer ?: return
        val thread = GlRenderThread(
            configChooser = configChooser,
            contextFactory = contextFactory,
            renderer = activeRenderer,
            initialRenderMode = renderMode,
            preserveContextProvider = { preserveEGLContextOnPause },
            onFatalError = { reason ->
                mainHandler.post { onFatalErrorListener?.invoke(reason) }
            }
        )
        glThread = thread
        thread.start()
        val st = currentSurfaceTexture ?: surfaceTexture
        if (st != null && isAvailable && width > 0 && height > 0) {
            thread.onSurfaceAvailable(st, width.coerceAtLeast(1), height.coerceAtLeast(1))
        }
    }

    private class GlRenderThread(
        private val configChooser: GLSurfaceView.EGLConfigChooser,
        private val contextFactory: GLSurfaceView.EGLContextFactory,
        private val renderer: GLSurfaceView.Renderer,
        initialRenderMode: Int,
        private val preserveContextProvider: () -> Boolean,
        private val onFatalError: (String) -> Unit
    ) : Thread("StudioGlTextureThread") {

        private val lock = ReentrantLock()
        private val condition = lock.newCondition()
        private var shouldExit = false
        private var exited = false
        private var paused = false
        private var hasSurface = false
        private var pendingSurfaceTexture: SurfaceTexture? = null
        private var activeSurfaceTexture: SurfaceTexture? = null
        private var viewWidth = 0
        private var viewHeight = 0
        private var sizeChanged = false
        private var renderRequested = true
        private var surfaceDestroyedAcknowledged = true
        private var activeRenderMode = initialRenderMode
        private val eventQueue = ArrayDeque<Runnable>()

        fun isExited(): Boolean = lock.withLock { exited }

        fun setRenderMode(mode: Int) {
            lock.withLock {
                activeRenderMode = mode
                if (mode == GLSurfaceView.RENDERMODE_CONTINUOUSLY) {
                    renderRequested = true
                }
                condition.signalAll()
            }
        }

        fun requestRender() {
            lock.withLock {
                renderRequested = true
                condition.signalAll()
            }
        }

        fun onPause() {
            lock.withLock {
                paused = true
                condition.signalAll()
            }
        }

        fun onResume() {
            lock.withLock {
                paused = false
                renderRequested = true
                condition.signalAll()
            }
        }

        fun queueEvent(runnable: Runnable) {
            lock.withLock {
                if (!exited) {
                    eventQueue.addLast(runnable)
                    condition.signalAll()
                }
            }
        }

        fun requestExit(cleanupOnGlThread: Runnable?) {
            var runDirectlyAfterExit = false
            lock.withLock {
                if (cleanupOnGlThread != null) {
                    if (!exited) {
                        eventQueue.addLast(cleanupOnGlThread)
                    } else {
                        runDirectlyAfterExit = true
                    }
                }
                shouldExit = true
                condition.signalAll()
            }
            if (runDirectlyAfterExit) {
                try {
                    cleanupOnGlThread?.run()
                } catch (_: Throwable) {
                }
            }
        }

        fun onSurfaceAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            lock.withLock {
                pendingSurfaceTexture = surface
                hasSurface = true
                viewWidth = width.coerceAtLeast(1)
                viewHeight = height.coerceAtLeast(1)
                sizeChanged = true
                renderRequested = true
                surfaceDestroyedAcknowledged = true
                condition.signalAll()
            }
        }

        fun onWindowResize(surface: SurfaceTexture, width: Int, height: Int) {
            lock.withLock {
                pendingSurfaceTexture = surface
                hasSurface = true
                viewWidth = width.coerceAtLeast(1)
                viewHeight = height.coerceAtLeast(1)
                sizeChanged = true
                renderRequested = true
                condition.signalAll()
            }
        }

        fun onSurfaceDestroyed(surface: SurfaceTexture) {
            val deadlineMs = System.currentTimeMillis() + 1500L
            lock.withLock {
                hasSurface = false
                if (pendingSurfaceTexture === surface) {
                    pendingSurfaceTexture = null
                }
                surfaceDestroyedAcknowledged = false
                condition.signalAll()
                while (!exited && !surfaceDestroyedAcknowledged) {
                    val remaining = deadlineMs - System.currentTimeMillis()
                    if (remaining <= 0L) break
                    try {
                        condition.await(remaining, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        currentThread().interrupt()
                        break
                    }
                }
            }
        }

        fun requestExitAndWait() {
            val deadlineMs = System.currentTimeMillis() + 1500L
            lock.withLock {
                shouldExit = true
                condition.signalAll()
                while (!exited) {
                    val remaining = deadlineMs - System.currentTimeMillis()
                    if (remaining <= 0L) break
                    try {
                        condition.await(remaining, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        currentThread().interrupt()
                        break
                    }
                }
            }
        }

        override fun run() {
            var egl: EGL10? = null
            var display: EGLDisplay = EGL10.EGL_NO_DISPLAY
            var config: EGLConfig? = null
            var context: EGLContext = EGL10.EGL_NO_CONTEXT
            var surface: EGLSurface = EGL10.EGL_NO_SURFACE
            var surfaceIsCurrent = false
            var createGlInterface = true
            var lostContext = false

            fun releaseSurfaceOnly() {
                val e = egl
                if (e != null && display !== EGL10.EGL_NO_DISPLAY) {
                    if (surfaceIsCurrent) {
                        e.eglMakeCurrent(
                            display,
                            EGL10.EGL_NO_SURFACE,
                            EGL10.EGL_NO_SURFACE,
                            EGL10.EGL_NO_CONTEXT
                        )
                        surfaceIsCurrent = false
                    }
                    if (surface !== EGL10.EGL_NO_SURFACE) {
                        e.eglDestroySurface(display, surface)
                    }
                }
                surface = EGL10.EGL_NO_SURFACE
                activeSurfaceTexture = null
                lock.withLock {
                    if (!hasSurface) {
                        surfaceDestroyedAcknowledged = true
                        condition.signalAll()
                    }
                }
            }

            fun releaseContextOnly() {
                val e = egl
                if (e != null && display !== EGL10.EGL_NO_DISPLAY && context !== EGL10.EGL_NO_CONTEXT) {
                    if (surfaceIsCurrent) {
                        e.eglMakeCurrent(
                            display,
                            EGL10.EGL_NO_SURFACE,
                            EGL10.EGL_NO_SURFACE,
                            EGL10.EGL_NO_CONTEXT
                        )
                        surfaceIsCurrent = false
                    }
                    contextFactory.destroyContext(e, display, context)
                }
                context = EGL10.EGL_NO_CONTEXT
                createGlInterface = true
            }

            try {
                while (true) {
                    var event: Runnable? = null
                    var doSizeChanged = false
                    var w = 0
                    var h = 0
                    var stToBind: SurfaceTexture? = null
                    var teardownSurface = false
                    var teardownContext = false
                    var exitLoop = false

                    lock.withLock {
                        while (true) {
                            if (eventQueue.isNotEmpty() &&
                                (shouldExit || (context !== EGL10.EGL_NO_CONTEXT && surface !== EGL10.EGL_NO_SURFACE))
                            ) {
                                event = eventQueue.removeFirst()
                                break
                            }

                            if (lostContext) {
                                teardownSurface = true
                                teardownContext = true
                                lostContext = false
                                break
                            }

                            if (!hasSurface || activeSurfaceTexture !== pendingSurfaceTexture) {
                                if (surface !== EGL10.EGL_NO_SURFACE) {
                                    teardownSurface = true
                                    break
                                } else if (!hasSurface && !surfaceDestroyedAcknowledged) {
                                    surfaceDestroyedAcknowledged = true
                                    condition.signalAll()
                                }
                            }

                            if ((paused || !hasSurface) && !preserveContextProvider() && context !== EGL10.EGL_NO_CONTEXT) {
                                teardownSurface = surface !== EGL10.EGL_NO_SURFACE
                                teardownContext = true
                                break
                            }

                            if (shouldExit) {
                                if (eventQueue.isNotEmpty()) {
                                    event = eventQueue.removeFirst()
                                    break
                                }
                                exitLoop = true
                                break
                            }

                            val st = pendingSurfaceTexture
                            val readyToDraw = !paused && hasSurface && st != null && viewWidth > 0 && viewHeight > 0
                            if (readyToDraw) {
                                val needsDraw =
                                    context === EGL10.EGL_NO_CONTEXT ||
                                        surface === EGL10.EGL_NO_SURFACE ||
                                        sizeChanged ||
                                        renderRequested ||
                                        activeRenderMode == GLSurfaceView.RENDERMODE_CONTINUOUSLY
                                if (needsDraw) {
                                    stToBind = st
                                    w = viewWidth
                                    h = viewHeight
                                    if (sizeChanged) {
                                        doSizeChanged = true
                                        sizeChanged = false
                                    }
                                    renderRequested = false
                                    break
                                }
                            }

                            try {
                                condition.await()
                            } catch (_: InterruptedException) {
                                currentThread().interrupt()
                                exitLoop = true
                                break
                            }
                        }
                    }

                    if (event != null) {
                        val pendingEvent = event!!
                        if (egl != null &&
                            display !== EGL10.EGL_NO_DISPLAY &&
                            context !== EGL10.EGL_NO_CONTEXT &&
                            surface !== EGL10.EGL_NO_SURFACE &&
                            !surfaceIsCurrent
                        ) {
                            surfaceIsCurrent = egl!!.eglMakeCurrent(display, surface, surface, context)
                        }
                        try {
                            pendingEvent.run()
                        } catch (_: Throwable) {
                        }
                        continue
                    }

                    if (teardownSurface) {
                        releaseSurfaceOnly()
                    }
                    if (teardownContext) {
                        releaseContextOnly()
                    }
                    if (teardownSurface || teardownContext) {
                        continue
                    }

                    if (exitLoop) {
                        break
                    }

                    val targetSt = stToBind ?: continue
                    if (targetSt.isReleased) continue

                    if (egl == null) {
                        val eglInstance = EGLContext.getEGL() as? EGL10
                        if (eglInstance == null) {
                            onFatalError("EGL10 no disponible en este dispositivo")
                            break
                        }
                        val disp = eglInstance.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
                        if (disp === EGL10.EGL_NO_DISPLAY) {
                            onFatalError("No se pudo abrir EGLDisplay")
                            break
                        }
                        val ver = IntArray(2)
                        if (!eglInstance.eglInitialize(disp, ver)) {
                            onFatalError("Fallo al inicializar EGLDisplay")
                            break
                        }
                        egl = eglInstance
                        display = disp
                    }

                    val activeEgl = egl!!

                    if (context === EGL10.EGL_NO_CONTEXT) {
                        try {
                            val chosen = configChooser.chooseConfig(activeEgl, display)
                            val created = contextFactory.createContext(activeEgl, display, chosen)
                            if (created === EGL10.EGL_NO_CONTEXT) {
                                onFatalError("No se pudo crear el contexto EGL")
                                break
                            }
                            config = chosen
                            context = created
                            createGlInterface = true
                        } catch (t: Throwable) {
                            onFatalError(t.message ?: "Error creando contexto OpenGL ES")
                            break
                        }
                    }

                    val activeCfg = config ?: continue

                    if (surface === EGL10.EGL_NO_SURFACE) {
                        activeEgl.eglGetError()
                        val createdSurface = try {
                            activeEgl.eglCreateWindowSurface(display, activeCfg, targetSt, null)
                        } catch (_: Throwable) {
                            EGL10.EGL_NO_SURFACE
                        }
                        val surfErr = activeEgl.eglGetError()
                        if (createdSurface == null ||
                            createdSurface === EGL10.EGL_NO_SURFACE ||
                            surfErr != EGL10.EGL_SUCCESS
                        ) {
                            if (createdSurface != null && createdSurface !== EGL10.EGL_NO_SURFACE) {
                                activeEgl.eglDestroySurface(display, createdSurface)
                            }
                            val surfaceStillValid = lock.withLock { hasSurface && pendingSurfaceTexture === targetSt }
                            if (!surfaceStillValid || targetSt.isReleased) {
                                continue
                            }
                            onFatalError("No se pudo crear EGLSurface en TextureView (error=$surfErr)")
                            break
                        }
                        surface = createdSurface
                        activeSurfaceTexture = targetSt
                        surfaceIsCurrent = false
                        doSizeChanged = true
                    }

                    if (!surfaceIsCurrent) {
                        activeEgl.eglGetError()
                        if (!activeEgl.eglMakeCurrent(display, surface, surface, context)) {
                            val mcErr = activeEgl.eglGetError()
                            if (mcErr == EGL_CONTEXT_LOST_ERR) {
                                lostContext = true
                            } else {
                                releaseSurfaceOnly()
                            }
                            continue
                        }
                        surfaceIsCurrent = true
                    }

                    val gl10 = context.getGL() as? GL10
                    if (createGlInterface) {
                        renderer.onSurfaceCreated(gl10, activeCfg)
                        createGlInterface = false
                        doSizeChanged = true
                    }
                    if (doSizeChanged) {
                        renderer.onSurfaceChanged(gl10, w, h)
                    }

                    renderer.onDrawFrame(gl10)

                    if (!activeEgl.eglSwapBuffers(display, surface)) {
                        val swapErr = activeEgl.eglGetError()
                        if (swapErr == EGL_CONTEXT_LOST_ERR) {
                            lostContext = true
                        } else if (swapErr == EGL10.EGL_BAD_SURFACE || swapErr == EGL10.EGL_BAD_NATIVE_WINDOW) {
                            releaseSurfaceOnly()
                        }
                    }
                }
            } finally {
                val remainingEvents = ArrayList<Runnable>()
                lock.withLock {
                    while (eventQueue.isNotEmpty()) {
                        remainingEvents.add(eventQueue.removeFirst())
                    }
                }
                if (remainingEvents.isNotEmpty()) {
                    val activeEgl = egl
                    if (activeEgl != null &&
                        display !== EGL10.EGL_NO_DISPLAY &&
                        context !== EGL10.EGL_NO_CONTEXT &&
                        surface !== EGL10.EGL_NO_SURFACE &&
                        !surfaceIsCurrent
                    ) {
                        try {
                            surfaceIsCurrent = activeEgl.eglMakeCurrent(display, surface, surface, context)
                        } catch (_: Throwable) {
                        }
                    }
                    for (pending in remainingEvents) {
                        try {
                            pending.run()
                        } catch (_: Throwable) {
                        }
                    }
                }

                releaseSurfaceOnly()
                releaseContextOnly()

                val activeEgl = egl
                if (activeEgl != null && display !== EGL10.EGL_NO_DISPLAY) {
                    try {
                        activeEgl.eglTerminate(display)
                    } catch (_: Throwable) {
                    }
                    display = EGL10.EGL_NO_DISPLAY
                }

                lock.withLock {
                    exited = true
                    surfaceDestroyedAcknowledged = true
                    condition.signalAll()
                }
            }
        }
    }
}

class StudioGlesClearRenderer(
    private val red: Float = 0.063f,
    private val green: Float = 0.063f,
    private val blue: Float = 0.071f
) : GLSurfaceView.Renderer {

    @Volatile
    var glVendorInfo: String = ""
        private set

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(red, green, blue, 1.0f)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFuncSeparate(
            GLES20.GL_ONE,
            GLES20.GL_ONE_MINUS_SRC_ALPHA,
            GLES20.GL_ZERO,
            GLES20.GL_ONE
        )
        val version = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
        glVendorInfo = "$renderer ($version)"
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }
}

@Composable
fun GlesSurfaceHost(
    targetEsVersion: Int = 3,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val preferEs3 = targetEsVersion >= 3
    val glTextureView = remember(context, preferEs3) {
        StudioGlTextureView(context).apply {
            setEGLConfigChooser(StudioGlesConfigChooser(preferEs3 = preferEs3))
            setEGLContextFactory(StudioGlesContextFactory(preferEs3 = preferEs3))
            preserveEGLContextOnPause = true
            setRenderer(StudioGlesClearRenderer())
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
    }

    DisposableEffect(glTextureView) {
        onDispose {
            glTextureView.releaseAndStop()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { glTextureView }
    )
}
