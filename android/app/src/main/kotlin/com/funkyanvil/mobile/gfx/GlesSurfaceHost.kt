// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/GlesSurfaceHost.kt
// Propósito: Host modular basado en `GLSurfaceView` para inicializar un contexto GPU
// OpenGL ES 3.0 por defecto con selección estricta de configuración RGBA8888 (sin MSAA
// ni profundidad innecesaria) y fallback automático a OpenGL ES 2.0 sobre Compose (`AndroidView`).

package com.funkyanvil.mobile.gfx

import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10

private const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
private const val EGL_OPENGL_ES2_BIT = 0x0004
private const val EGL_OPENGL_ES3_BIT_KHR = 0x0040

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
            EGL10.EGL_ALPHA_SIZE, 8,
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

            if (r < 8 || g < 8 || b < 8 || a < 8) continue
            var score = 0
            if (caveat == EGL10.EGL_SLOW_CONFIG) score += 10_000
            score += (r - 8) * 10 + (g - 8) * 10 + (b - 8) * 10 + (a - 8) * 10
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
    val preferEs3 = targetEsVersion >= 3
    AndroidView(
        modifier = modifier,
        factory = { context ->
            GLSurfaceView(context).apply {
                holder.setFormat(PixelFormat.RGBA_8888)
                setEGLConfigChooser(StudioGlesConfigChooser(preferEs3 = preferEs3))
                setEGLContextFactory(StudioGlesContextFactory(preferEs3 = preferEs3))
                preserveEGLContextOnPause = true
                setRenderer(StudioGlesClearRenderer())
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
        }
    )
}
