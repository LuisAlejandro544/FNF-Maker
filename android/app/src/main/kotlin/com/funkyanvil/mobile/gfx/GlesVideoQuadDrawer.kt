// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/GlesVideoQuadDrawer.kt
// Propósito: Renderizador OpenGL ES (3.0 con fallback automático a 2.0) para videos `.mp4`
// mediante `SurfaceTexture` y `GL_TEXTURE_EXTERNAL_OES`. Soporta capas de profundidad
// (`background`, `above_stage`, `over_hud`), ajuste 16:9 sin deformación o pantalla completa,
// matriz de transformación `stMatrix` y notificación de nuevo frame a `GLSurfaceView`.

package com.funkyanvil.mobile.gfx

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.min

private const val VIDEO_VS_ES300 = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uMvp;
uniform mat4 uStMatrix;
out vec2 vUv;
void main() {
    gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
    vUv = (uStMatrix * vec4(aUv, 0.0, 1.0)).xy;
}
"""

private const val VIDEO_FS_ES300 = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision mediump float;
uniform samplerExternalOES uTex;
in vec2 vUv;
out vec4 fragColor;
void main() {
    vec4 tex = texture(uTex, vUv);
    fragColor = vec4(tex.rgb, 1.0);
}
"""

private const val VIDEO_VS_ES100 = """
uniform mat4 uMvp;
uniform mat4 uStMatrix;
attribute vec2 aPos;
attribute vec2 aUv;
varying vec2 vUv;
void main() {
    gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
    vUv = (uStMatrix * vec4(aUv, 0.0, 1.0)).xy;
}
"""

private const val VIDEO_FS_ES100 = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
uniform samplerExternalOES uTex;
varying vec2 vUv;
void main() {
    vec4 tex = texture2D(uTex, vUv);
    gl_FragColor = vec4(tex.rgb, 1.0);
}
"""

internal class GlesVideoQuadDrawer(
    private val onSurfaceCreatedForVideo: (Surface?) -> Unit,
    private val onVideoFrameAvailable: () -> Unit
) {
    private var programId: Int = 0
    private var uMvpLoc: Int = -1
    private var uStMatrixLoc: Int = -1
    private var uTexLoc: Int = -1
    private var aPosLoc: Int = 0
    private var aUvLoc: Int = 1
    private var usingEs3: Boolean = false

    private var vaoId: Int = 0
    private var vboId: Int = 0
    private var oesTexId: Int = 0

    private var surfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null

    @Volatile
    private var frameAvailable: Boolean = false
    private var hasDecodedFrame: Boolean = false
    private var lastDrawnNonce: Int = 0

    private var viewportW: Float = 1280f
    private var viewportH: Float = 720f

    private val projMatrix = FloatArray(16)
    private val stMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val quadData = FloatArray(16)
    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    fun initGl(glMajorVersion: Int): Boolean {
        releaseGl()
        drainErrors()

        val tryEs3 = glMajorVersion >= 3
        var prog = if (tryEs3) {
            createProgram(VIDEO_VS_ES300, VIDEO_FS_ES300)
        } else {
            createProgram(VIDEO_VS_ES100, VIDEO_FS_ES100)
        }
        var activeEs3 = tryEs3
        if (prog == 0 && tryEs3) {
            prog = createProgram(VIDEO_VS_ES100, VIDEO_FS_ES100)
            activeEs3 = false
        }
        if (prog == 0) return false

        programId = prog
        usingEs3 = activeEs3

        uMvpLoc = GLES20.glGetUniformLocation(programId, "uMvp")
        uStMatrixLoc = GLES20.glGetUniformLocation(programId, "uStMatrix")
        uTexLoc = GLES20.glGetUniformLocation(programId, "uTex")
        aPosLoc = GLES20.glGetAttribLocation(programId, "aPos")
        aUvLoc = GLES20.glGetAttribLocation(programId, "aUv")

        if (uMvpLoc < 0 || uStMatrixLoc < 0 || uTexLoc < 0 || aPosLoc < 0 || aUvLoc < 0) {
            releaseGl()
            return false
        }

        val texArr = IntArray(1)
        GLES20.glGenTextures(1, texArr, 0)
        oesTexId = texArr[0]
        if (oesTexId == 0) {
            releaseGl()
            return false
        }
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MIN_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MAG_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_S,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_T,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        val bufArr = IntArray(1)
        GLES20.glGenBuffers(1, bufArr, 0)
        vboId = bufArr[0]
        if (vboId == 0) {
            releaseGl()
            return false
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        quadBuffer.clear()
        quadBuffer.put(quadData)
        quadBuffer.flip()
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 16 * 4, quadBuffer, GLES20.GL_DYNAMIC_DRAW)

        if (usingEs3) {
            val vaoArr = IntArray(1)
            GLES30.glGenVertexArrays(1, vaoArr, 0)
            vaoId = vaoArr[0]
            if (vaoId != 0) {
                GLES30.glBindVertexArray(vaoId)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
                val stride = 4 * 4
                GLES20.glEnableVertexAttribArray(aPosLoc)
                GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, stride, 0)
                GLES20.glEnableVertexAttribArray(aUvLoc)
                GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, stride, 2 * 4)
                GLES30.glBindVertexArray(0)
            }
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        val st = SurfaceTexture(oesTexId).apply {
            setOnFrameAvailableListener {
                frameAvailable = true
                onVideoFrameAvailable()
            }
        }
        val surf = Surface(st)
        surfaceTexture = st
        videoSurface = surf
        frameAvailable = false
        hasDecodedFrame = false
        lastDrawnNonce = 0
        Matrix.orthoM(projMatrix, 0, 0f, viewportW, viewportH, 0f, -1f, 1f)
        onSurfaceCreatedForVideo(surf)
        return drainErrors() == GLES20.GL_NO_ERROR
    }

    fun setViewport(width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1).toFloat()
        viewportH = height.coerceAtLeast(1).toFloat()
        Matrix.orthoM(projMatrix, 0, 0f, viewportW, viewportH, 0f, -1f, 1f)
    }

    fun notifyVideoNonce(nonce: Int) {
        if (nonce != lastDrawnNonce) {
            lastDrawnNonce = nonce
            hasDecodedFrame = false
            if (frameAvailable) {
                frameAvailable = false
                try {
                    surfaceTexture?.updateTexImage()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun updateTexImageIfNeeded() {
        val st = surfaceTexture ?: return
        if (frameAvailable) {
            frameAvailable = false
            try {
                st.updateTexImage()
                st.getTransformMatrix(stMatrix)
                hasDecodedFrame = true
            } catch (_: Throwable) {
                // Evita romper el ciclo GL si SurfaceTexture cerró justo al liberar
            }
        }
    }

    fun drawQuad(
        fit16_9: Boolean,
        videoNaturalW: Int,
        videoNaturalH: Int
    ) {
        if (programId == 0 || oesTexId == 0 || vboId == 0 || !hasDecodedFrame) return

        val left: Float
        val top: Float
        val drawW: Float
        val drawH: Float

        if (fit16_9) {
            val targetAspect = if (videoNaturalW > 0 && videoNaturalH > 0) {
                videoNaturalW.toFloat() / videoNaturalH.toFloat()
            } else {
                16f / 9f
            }
            val scale = min(viewportW / targetAspect, viewportH)
            drawW = (targetAspect * scale).coerceAtLeast(2f)
            drawH = scale.coerceAtLeast(2f)
            left = (viewportW - drawW) * 0.5f
            top = (viewportH - drawH) * 0.5f
        } else {
            left = 0f
            top = 0f
            drawW = viewportW
            drawH = viewportH
        }

        val right = left + drawW
        val bottom = top + drawH

        // GL_TRIANGLE_STRIP con coordenadas UV de OpenGL para stMatrix (origen abajo-izquierda)
        quadData[0] = left;  quadData[1] = top;    quadData[2] = 0f; quadData[3] = 1f
        quadData[4] = left;  quadData[5] = bottom; quadData[6] = 0f; quadData[7] = 0f
        quadData[8] = right; quadData[9] = top;    quadData[10] = 1f; quadData[11] = 1f
        quadData[12] = right; quadData[13] = bottom; quadData[14] = 1f; quadData[15] = 0f

        quadBuffer.clear()
        quadBuffer.put(quadData)
        quadBuffer.flip()

        GLES20.glUseProgram(programId)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, projMatrix, 0)
        GLES20.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(uTexLoc, 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, 0, 16 * 4, quadBuffer)

        if (usingEs3 && vaoId != 0) {
            GLES30.glBindVertexArray(vaoId)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glBindVertexArray(0)
        } else {
            val stride = 4 * 4
            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, stride, 0)
            GLES20.glEnableVertexAttribArray(aUvLoc)
            GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, stride, 2 * 4)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(aPosLoc)
            GLES20.glDisableVertexAttribArray(aUvLoc)
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        GLES20.glUseProgram(0)
    }

    fun releaseGl() {
        val oldSurface = videoSurface
        val oldSt = surfaceTexture
        videoSurface = null
        surfaceTexture = null
        frameAvailable = false
        hasDecodedFrame = false

        onSurfaceCreatedForVideo(null)
        try {
            oldSurface?.release()
        } catch (_: Throwable) {
        }
        try {
            oldSt?.setOnFrameAvailableListener(null)
            oldSt?.release()
        } catch (_: Throwable) {
        }

        if (vaoId != 0) {
            GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
            vaoId = 0
        }
        if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
            vboId = 0
        }
        if (oesTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0)
            oesTexId = 0
        }
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
        usingEs3 = false
    }

    private fun drainErrors(): Int {
        var first = GLES20.GL_NO_ERROR
        while (true) {
            val err = GLES20.glGetError()
            if (err == GLES20.GL_NO_ERROR) break
            if (first == GLES20.GL_NO_ERROR) first = err
        }
        return first
    }

    private fun createProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        if (prog == 0) {
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return 0
        }
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glBindAttribLocation(prog, 0, "aPos")
        GLES20.glBindAttribLocation(prog, 1, "aUv")
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
