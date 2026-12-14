// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/GlesShaderProgram.kt
// Propósito: Motor modular de batching 2D en OpenGL ES 3.0 / 2.0 con:
// - Ruta ES 3.0: anillo triple de VBOs (`GL_DYNAMIC_DRAW` inicializados con memoria real),
//   EBO estático completo (4096 quads) y VAOs (`GLES30.glGenVertexArrays`) inmutables sin
//   reconfigurar `glVertexAttribPointer` por flush ni usar `glBufferData(null, GL_STREAM_DRAW)`.
// - Ruta ES 2.0: anillo rotativo de VBOs con `glBufferData(..., GL_DYNAMIC_DRAW)` y offset `0`
//   sin `glBufferSubData` ni desplazamientos de atributos no nulos (compatibilidad ARM Mali).
// - Compilación dual GLSL (`#version 300 es` y GLSL ES 1.00), pila de matrices 2D y texturas.

package com.funkyanvil.mobile.gfx

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val MAX_BATCH_QUADS = 512
private const val RING_BUFFER_COUNT = 3
private const val RING_QUADS_CAPACITY = 4096
private const val ES2_VBO_RING_COUNT = 16
private const val FLOATS_PER_VERTEX = 8 // x, y, u, v, r, g, b, a
private const val VERTICES_PER_QUAD = 4
private const val INDICES_PER_QUAD = 6
private const val BYTES_PER_QUAD = VERTICES_PER_QUAD * FLOATS_PER_VERTEX * 4
private const val RING_VBO_CAPACITY_BYTES = RING_QUADS_CAPACITY * BYTES_PER_QUAD
private const val MATRIX_STACK_DEPTH = 16

private const val ATTR_POS_LOC = 0
private const val ATTR_UV_LOC = 1
private const val ATTR_COLOR_LOC = 2

private const val VERTEX_SHADER_ES300 = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in vec4 aColor;
uniform mat4 uMvp;
out vec2 vUv;
out vec4 vColor;
void main() {
    gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
    vUv = aUv;
    vColor = aColor;
}
"""

private const val FRAGMENT_SHADER_ES300 = """#version 300 es
precision mediump float;
uniform sampler2D uTex;
in vec2 vUv;
in vec4 vColor;
out vec4 fragColor;
void main() {
    fragColor = texture(uTex, vUv) * vColor;
}
"""

private const val VERTEX_SHADER_ES100 = """
uniform mat4 uMvp;
attribute vec2 aPos;
attribute vec2 aUv;
attribute vec4 aColor;
varying vec2 vUv;
varying vec4 vColor;
void main() {
    gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
    vUv = aUv;
    vColor = aColor;
}
"""

private const val FRAGMENT_SHADER_ES100 = """
precision mediump float;
uniform sampler2D uTex;
varying vec2 vUv;
varying vec4 vColor;
void main() {
    gl_FragColor = texture2D(uTex, vUv) * vColor;
}
"""

internal class Gles2dBatch : BaseGpu2dBatch() {
    private var programId: Int = 0
    private var uMvpLoc: Int = -1
    private var uTexLoc: Int = -1
    private var aPosLoc: Int = ATTR_POS_LOC
    private var aUvLoc: Int = ATTR_UV_LOC
    private var aColorLoc: Int = ATTR_COLOR_LOC

    private val vaoIds = IntArray(RING_BUFFER_COUNT)
    private val vboIds = IntArray(RING_BUFFER_COUNT)
    private val es2VboIds = IntArray(ES2_VBO_RING_COUNT)
    private var eboId: Int = 0
    private var ringIndex: Int = 0
    private var ringQuadCursor: Int = 0
    private var es2VboCursor: Int = 0
    private var frameShaderBound: Boolean = false

    var usingEs3Shader: Boolean = false
        private set

    override var whiteTexId: Int = 0
        private set
    override var circleFillTexId: Int = 0
        private set
    override var circleRingTexId: Int = 0
        private set
    override var pillTexId: Int = 0
        private set

    private val projMatrix = FloatArray(16)
    private val vertexData = FloatArray(MAX_BATCH_QUADS * VERTICES_PER_QUAD * FLOATS_PER_VERTEX)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertexData.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private val indexBuffer: ShortBuffer = ByteBuffer
        .allocateDirect(RING_QUADS_CAPACITY * INDICES_PER_QUAD * 2)
        .order(ByteOrder.nativeOrder())
        .asShortBuffer()
        .apply {
            for (q in 0 until RING_QUADS_CAPACITY) {
                val base = (q * 4).toShort()
                put(base)
                put((base + 1).toShort())
                put((base + 2).toShort())
                put(base)
                put((base + 2).toShort())
                put((base + 3).toShort())
            }
            position(0)
        }

    private var quadCount = 0
    private var currentTextureId = 0
    private var viewportW = 1280f
    private var viewportH = 720f

    fun initGl(glMajorVersion: Int): Boolean {
        if (glMajorVersion >= 3) {
            if (initGlInternal(tryEs3 = true)) {
                return true
            }
        }
        return initGlInternal(tryEs3 = false)
    }

    private fun initGlInternal(tryEs3: Boolean): Boolean {
        releaseGl()
        drainGlErrors()

        val prog = if (tryEs3) {
            createProgram(VERTEX_SHADER_ES300, FRAGMENT_SHADER_ES300, bindExplicitAttribs = true)
        } else {
            createProgram(VERTEX_SHADER_ES100, FRAGMENT_SHADER_ES100, bindExplicitAttribs = true)
        }
        if (prog == 0) return false

        programId = prog
        usingEs3Shader = tryEs3

        uMvpLoc = GLES20.glGetUniformLocation(programId, "uMvp")
        uTexLoc = GLES20.glGetUniformLocation(programId, "uTex")
        aPosLoc = GLES20.glGetAttribLocation(programId, "aPos")
        aUvLoc = GLES20.glGetAttribLocation(programId, "aUv")
        aColorLoc = GLES20.glGetAttribLocation(programId, "aColor")

        if (uMvpLoc < 0 || uTexLoc < 0 || aPosLoc < 0 || aUvLoc < 0 || aColorLoc < 0) {
            releaseGl()
            return false
        }

        val eboArr = IntArray(1)
        GLES20.glGenBuffers(1, eboArr, 0)
        eboId = eboArr[0]
        if (eboId == 0) {
            releaseGl()
            return false
        }
        indexBuffer.clear()
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, eboId)
        GLES20.glBufferData(
            GLES20.GL_ELEMENT_ARRAY_BUFFER,
            RING_QUADS_CAPACITY * INDICES_PER_QUAD * 2,
            indexBuffer,
            GLES20.GL_STATIC_DRAW
        )

        if (tryEs3) {
            GLES20.glGenBuffers(RING_BUFFER_COUNT, vboIds, 0)
            // Inicializar almacenamiento real (no null) con GL_DYNAMIC_DRAW para controladores Mali estrictos
            val zeroBacking = ByteBuffer.allocateDirect(RING_VBO_CAPACITY_BYTES)
            for (r in 0 until RING_BUFFER_COUNT) {
                if (vboIds[r] == 0) {
                    releaseGl()
                    return false
                }
                zeroBacking.position(0)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboIds[r])
                GLES20.glBufferData(
                    GLES20.GL_ARRAY_BUFFER,
                    RING_VBO_CAPACITY_BYTES,
                    zeroBacking,
                    GLES20.GL_DYNAMIC_DRAW
                )
            }

            GLES30.glGenVertexArrays(RING_BUFFER_COUNT, vaoIds, 0)
            if (drainGlErrors() != GLES20.GL_NO_ERROR || vaoIds.any { it == 0 }) {
                releaseGl()
                return false
            }
            val strideBytes = FLOATS_PER_VERTEX * 4
            for (r in 0 until RING_BUFFER_COUNT) {
                GLES30.glBindVertexArray(vaoIds[r])
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboIds[r])
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, eboId)
                GLES20.glEnableVertexAttribArray(aPosLoc)
                GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, strideBytes, 0)
                GLES20.glEnableVertexAttribArray(aUvLoc)
                GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, strideBytes, 2 * 4)
                GLES20.glEnableVertexAttribArray(aColorLoc)
                GLES20.glVertexAttribPointer(aColorLoc, 4, GLES20.GL_FLOAT, false, strideBytes, 4 * 4)
            }
            // Desvincular VAOs primero para preservar el EBO dentro de cada VAO
            GLES30.glBindVertexArray(0)
        } else {
            GLES20.glGenBuffers(ES2_VBO_RING_COUNT, es2VboIds, 0)
            if (es2VboIds.any { it == 0 }) {
                releaseGl()
                return false
            }
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)

        whiteTexId = createWhiteTexture()
        circleFillTexId = createCircleTexture(ringOnly = false)
        circleRingTexId = createCircleTexture(ringOnly = true)
        pillTexId = createPillTexture()

        if (whiteTexId == 0 || drainGlErrors() != GLES20.GL_NO_ERROR) {
            releaseGl()
            return false
        }
        ringIndex = 0
        ringQuadCursor = 0
        es2VboCursor = 0
        frameShaderBound = false
        Matrix.orthoM(projMatrix, 0, 0f, viewportW, viewportH, 0f, -1f, 1f)
        return true
    }

    fun setViewport(width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1).toFloat()
        viewportH = height.coerceAtLeast(1).toFloat()
        Matrix.orthoM(projMatrix, 0, 0f, viewportW, viewportH, 0f, -1f, 1f)
    }

    override fun beginFrame() {
        ringIndex = (ringIndex + 1) % RING_BUFFER_COUNT
        ringQuadCursor = 0
        quadCount = 0
        currentTextureId = 0
        frameShaderBound = false
        resetMatrix()
    }

    override fun endFrame() {
        flush()
        frameShaderBound = false
        resetMatrix()
    }

    fun invalidateShaderState() {
        frameShaderBound = false
        currentTextureId = 0
    }

    override fun emitTransformedQuad(
        texId: Int,
        x0: Float, y0: Float, u0: Float, v0: Float, r0: Float, g0: Float, b0: Float, a0: Float,
        x1: Float, y1: Float, u1: Float, v1: Float, r1: Float, g1: Float, b1: Float, a1: Float,
        x2: Float, y2: Float, u2: Float, v2: Float, r2: Float, g2: Float, b2: Float, a2: Float,
        x3: Float, y3: Float, u3: Float, v3: Float, r3: Float, g3: Float, b3: Float, a3: Float
    ) {
        if (texId != currentTextureId || quadCount >= MAX_BATCH_QUADS) {
            flush()
            currentTextureId = texId
        }

        var idx = quadCount * VERTICES_PER_QUAD * FLOATS_PER_VERTEX
        // V0 (top-left)
        vertexData[idx++] = x0
        vertexData[idx++] = y0
        vertexData[idx++] = u0
        vertexData[idx++] = v0
        vertexData[idx++] = r0
        vertexData[idx++] = g0
        vertexData[idx++] = b0
        vertexData[idx++] = a0

        // V1 (bottom-left)
        vertexData[idx++] = x1
        vertexData[idx++] = y1
        vertexData[idx++] = u1
        vertexData[idx++] = v1
        vertexData[idx++] = r1
        vertexData[idx++] = g1
        vertexData[idx++] = b1
        vertexData[idx++] = a1

        // V2 (bottom-right)
        vertexData[idx++] = x2
        vertexData[idx++] = y2
        vertexData[idx++] = u2
        vertexData[idx++] = v2
        vertexData[idx++] = r2
        vertexData[idx++] = g2
        vertexData[idx++] = b2
        vertexData[idx++] = a2

        // V3 (top-right)
        vertexData[idx++] = x3
        vertexData[idx++] = y3
        vertexData[idx++] = u3
        vertexData[idx++] = v3
        vertexData[idx++] = r3
        vertexData[idx++] = g3
        vertexData[idx++] = b3
        vertexData[idx] = a3

        quadCount += 1
    }

    override fun flush() {
        if (quadCount <= 0 || programId == 0 || currentTextureId == 0 || eboId == 0) {
            quadCount = 0
            return
        }

        val floatCount = quadCount * VERTICES_PER_QUAD * FLOATS_PER_VERTEX
        val byteSize = floatCount * 4

        if (!frameShaderBound) {
            GLES20.glUseProgram(programId)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, projMatrix, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glUniform1i(uTexLoc, 0)
            frameShaderBound = true
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, currentTextureId)

        if (usingEs3Shader && vaoIds[ringIndex] != 0) {
            if (ringQuadCursor + quadCount > RING_QUADS_CAPACITY) {
                ringIndex = (ringIndex + 1) % RING_BUFFER_COUNT
                ringQuadCursor = 0
            }
            val activeVbo = vboIds[ringIndex]
            val activeVao = vaoIds[ringIndex]
            if (activeVbo == 0 || activeVao == 0) {
                quadCount = 0
                return
            }
            val byteOffset = ringQuadCursor * BYTES_PER_QUAD
            val indexByteOffset = ringQuadCursor * INDICES_PER_QUAD * 2

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, activeVbo)
            var mappedOk = false
            val mapped = GLES30.glMapBufferRange(
                GLES20.GL_ARRAY_BUFFER,
                byteOffset,
                byteSize,
                GLES30.GL_MAP_WRITE_BIT or GLES30.GL_MAP_UNSYNCHRONIZED_BIT
            )
            if (mapped is ByteBuffer) {
                mapped.order(ByteOrder.nativeOrder())
                mapped.asFloatBuffer().put(vertexData, 0, floatCount)
                mappedOk = GLES30.glUnmapBuffer(GLES20.GL_ARRAY_BUFFER)
            } else if (mapped != null) {
                GLES30.glUnmapBuffer(GLES20.GL_ARRAY_BUFFER)
            }
            if (!mappedOk) {
                drainGlErrors()
                vertexBuffer.clear()
                vertexBuffer.put(vertexData, 0, floatCount)
                vertexBuffer.flip()
                GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, byteOffset, byteSize, vertexBuffer)
            }
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            // El VAO ya mantiene vinculados VBO (offset 0), EBO completo y atributos sin mutarlos por flush
            GLES30.glBindVertexArray(activeVao)
            GLES20.glDrawElements(
                GLES20.GL_TRIANGLES,
                quadCount * INDICES_PER_QUAD,
                GLES20.GL_UNSIGNED_SHORT,
                indexByteOffset
            )
            GLES30.glBindVertexArray(0)

            ringQuadCursor += quadCount
            quadCount = 0
            return
        }

        // Ruta universal OpenGL ES 2.0: VBO dedicado por lote con glBufferData non-null y offset 0
        val activeEs2Vbo = es2VboIds[es2VboCursor]
        es2VboCursor = (es2VboCursor + 1) % ES2_VBO_RING_COUNT
        if (activeEs2Vbo == 0) {
            quadCount = 0
            return
        }

        vertexBuffer.clear()
        vertexBuffer.put(vertexData, 0, floatCount)
        vertexBuffer.flip()

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, activeEs2Vbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, byteSize, vertexBuffer, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, eboId)

        val strideBytes = FLOATS_PER_VERTEX * 4
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, strideBytes, 0)
        GLES20.glEnableVertexAttribArray(aUvLoc)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, strideBytes, 2 * 4)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glVertexAttribPointer(aColorLoc, 4, GLES20.GL_FLOAT, false, strideBytes, 4 * 4)

        GLES20.glDrawElements(
            GLES20.GL_TRIANGLES,
            quadCount * INDICES_PER_QUAD,
            GLES20.GL_UNSIGNED_SHORT,
            0
        )

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aUvLoc)
        GLES20.glDisableVertexAttribArray(aColorLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)

        quadCount = 0
    }

    fun consumeFirstError(): Int {
        return drainGlErrors()
    }

    fun releaseGl() {
        val texIds = intArrayOf(whiteTexId, circleFillTexId, circleRingTexId, pillTexId)
        val toDelete = texIds.filter { it != 0 }.toIntArray()
        if (toDelete.isNotEmpty()) {
            GLES20.glDeleteTextures(toDelete.size, toDelete, 0)
        }
        whiteTexId = 0
        circleFillTexId = 0
        circleRingTexId = 0
        pillTexId = 0

        val nonZeroVaos = vaoIds.filter { it != 0 }.toIntArray()
        if (nonZeroVaos.isNotEmpty()) {
            GLES30.glDeleteVertexArrays(nonZeroVaos.size, nonZeroVaos, 0)
        }
        vaoIds.fill(0)

        val bufs = (vboIds.toList() + es2VboIds.toList() + listOf(eboId)).filter { it != 0 }.toIntArray()
        if (bufs.isNotEmpty()) {
            GLES20.glDeleteBuffers(bufs.size, bufs, 0)
        }
        vboIds.fill(0)
        es2VboIds.fill(0)
        eboId = 0
        ringIndex = 0
        ringQuadCursor = 0
        es2VboCursor = 0
        frameShaderBound = false

        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
        usingEs3Shader = false
    }

    private fun drainGlErrors(): Int {
        var firstErr = GLES20.GL_NO_ERROR
        while (true) {
            val err = GLES20.glGetError()
            if (err == GLES20.GL_NO_ERROR) break
            if (firstErr == GLES20.GL_NO_ERROR) firstErr = err
        }
        return firstErr
    }

    private fun createProgram(
        vsSource: String,
        fsSource: String,
        bindExplicitAttribs: Boolean
    ): Int {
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
        if (bindExplicitAttribs) {
            GLES20.glBindAttribLocation(prog, ATTR_POS_LOC, "aPos")
            GLES20.glBindAttribLocation(prog, ATTR_UV_LOC, "aUv")
            GLES20.glBindAttribLocation(prog, ATTR_COLOR_LOC, "aColor")
        }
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

    private fun createWhiteTexture(): Int {
        val bmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        return uploadProceduralBitmap(bmp)
    }

    private fun createCircleTexture(ringOnly: Boolean): Int {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val half = (size - 1) * 0.5f
        val outerR = 57.5f
        val innerR = 45.5f
        for (y in 0 until size) {
            val dy = y - half
            for (x in 0 until size) {
                val dx = x - half
                val dist = hypot(dx, dy)
                val alpha = if (!ringOnly) {
                    (outerR + 1.2f - dist).coerceIn(0f, 1f)
                } else {
                    val outerA = (outerR + 1.2f - dist).coerceIn(0f, 1f)
                    val innerA = (dist - (innerR - 1.2f)).coerceIn(0f, 1f)
                    minOf(outerA, innerA)
                }
                val aInt = (alpha * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = (aInt shl 24) or (aInt shl 16) or (aInt shl 8) or aInt
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return uploadProceduralBitmap(bmp)
    }

    private fun createPillTexture(): Int {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val halfW = (size - 1) * 0.5f
        val capCenterTop = 28.5f
        val capCenterBottom = size - 1 - 28.5f
        val radius = 27.5f
        for (y in 0 until size) {
            val cy = when {
                y < capCenterTop -> capCenterTop
                y > capCenterBottom -> capCenterBottom
                else -> y.toFloat()
            }
            val dy = y - cy
            for (x in 0 until size) {
                val dx = x - halfW
                val dist = hypot(dx, dy)
                val alpha = (radius + 1.0f - dist).coerceIn(0f, 1f)
                val aInt = (alpha * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = (aInt shl 24) or (aInt shl 16) or (aInt shl 8) or aInt
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return uploadProceduralBitmap(bmp)
    }

    private fun uploadProceduralBitmap(bmp: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId != 0) {
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        }
        bmp.recycle()
        return texId
    }
}
