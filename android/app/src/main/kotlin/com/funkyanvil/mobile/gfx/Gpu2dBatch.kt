// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/Gpu2dBatch.kt
// Propósito: Abstracción compartida de batching 2D y caché de texturas entre OpenGL ES 2.0/3.0
// (`Gles2dBatch` / `GlesTextureCache`) y Vulkan 1.1+ (`Vulkan2dBatch` / `VulkanTextureCache`),
// garantizando paridad visual 1:1 sin duplicar código de dibujo.

package com.funkyanvil.mobile.gfx

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal const val GPU_FLOATS_PER_VERTEX = 8 // x, y, u, v, r, g, b, a
internal const val GPU_VERTICES_PER_QUAD = 4
internal const val GPU_MATRIX_STACK_DEPTH = 16

internal interface GpuTextureHandle {
    val texId: Int
    val width: Int
    val height: Int
}

internal interface GpuTextTextureHandle {
    val texId: Int
    val width: Int
    val height: Int
    val baselineYOffset: Float
}

internal interface GpuTextureCache {
    fun beginFrame()
    fun getOrUploadBitmap(imageBitmap: ImageBitmap?, antialiasing: Boolean = true): GpuTextureHandle?
    fun getOrCreateTextTexture(text: String, fontSizePx: Float, colorRgb: Int): GpuTextTextureHandle?
    fun releaseAll()
}

internal abstract class BaseGpu2dBatch {

    abstract val whiteTexId: Int
    abstract val circleFillTexId: Int
    abstract val circleRingTexId: Int
    abstract val pillTexId: Int

    // Pila de matrices 2D: [a, b, c, d, tx, ty] sin asignaciones por frame
    protected val matStack = FloatArray(GPU_MATRIX_STACK_DEPTH * 6)
    protected var stackTop = 0

    init {
        resetMatrix()
    }

    abstract fun beginFrame()
    abstract fun endFrame()
    abstract fun flush()

    protected abstract fun emitTransformedQuad(
        texId: Int,
        x0: Float, y0: Float, u0: Float, v0: Float, r0: Float, g0: Float, b0: Float, a0: Float,
        x1: Float, y1: Float, u1: Float, v1: Float, r1: Float, g1: Float, b1: Float, a1: Float,
        x2: Float, y2: Float, u2: Float, v2: Float, r2: Float, g2: Float, b2: Float, a2: Float,
        x3: Float, y3: Float, u3: Float, v3: Float, r3: Float, g3: Float, b3: Float, a3: Float
    )

    fun resetMatrix() {
        stackTop = 0
        matStack[0] = 1f
        matStack[1] = 0f
        matStack[2] = 0f
        matStack[3] = 1f
        matStack[4] = 0f
        matStack[5] = 0f
    }

    /** Restaura únicamente la matriz superior de la pila a identidad sin perder las matrices apiladas. */
    fun setTopIdentity() {
        val off = stackTop * 6
        matStack[off] = 1f
        matStack[off + 1] = 0f
        matStack[off + 2] = 0f
        matStack[off + 3] = 1f
        matStack[off + 4] = 0f
        matStack[off + 5] = 0f
    }

    fun pushMatrix() {
        if (stackTop + 1 >= GPU_MATRIX_STACK_DEPTH) return
        val src = stackTop * 6
        val dst = (stackTop + 1) * 6
        for (k in 0..5) {
            matStack[dst + k] = matStack[src + k]
        }
        stackTop += 1
    }

    fun popMatrix() {
        if (stackTop > 0) {
            stackTop -= 1
        }
    }

    fun translate(dx: Float, dy: Float) {
        val off = stackTop * 6
        val a = matStack[off]
        val b = matStack[off + 1]
        val c = matStack[off + 2]
        val d = matStack[off + 3]
        matStack[off + 4] += a * dx + c * dy
        matStack[off + 5] += b * dx + d * dy
    }

    fun scale(sx: Float, sy: Float) {
        val off = stackTop * 6
        matStack[off] *= sx
        matStack[off + 1] *= sx
        matStack[off + 2] *= sy
        matStack[off + 3] *= sy
    }

    fun scale(sx: Float, sy: Float, pivotX: Float, pivotY: Float) {
        translate(pivotX, pivotY)
        scale(sx, sy)
        translate(-pivotX, -pivotY)
    }

    fun rotateDeg(deg: Float, pivotX: Float, pivotY: Float) {
        if (deg == 0f) return
        translate(pivotX, pivotY)
        val rad = deg * (PI.toFloat() / 180f)
        val cs = cos(rad)
        val sn = sin(rad)
        val off = stackTop * 6
        val a = matStack[off]
        val b = matStack[off + 1]
        val c = matStack[off + 2]
        val d = matStack[off + 3]
        matStack[off] = a * cs + c * sn
        matStack[off + 1] = b * cs + d * sn
        matStack[off + 2] = c * cs - a * sn
        matStack[off + 3] = d * cs - b * sn
        translate(-pivotX, -pivotY)
    }

    fun drawSolidRect(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        argb: Int,
        alphaScale: Float = 1f
    ) {
        val a = (((argb ushr 24) and 0xFF) / 255f) * alphaScale
        if (a <= 0.002f || width <= 0f || height <= 0f) return
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        drawTexturedQuad(
            texId = whiteTexId,
            left = left,
            top = top,
            width = width,
            height = height,
            u0 = 0f,
            v0 = 0f,
            u1 = 1f,
            v1 = 1f,
            tintR = r,
            tintG = g,
            tintB = b,
            alpha = a
        )
    }

    fun drawRectStroke(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        strokeWidth: Float,
        argb: Int,
        alphaScale: Float = 1f
    ) {
        if (width <= 0f || height <= 0f || strokeWidth <= 0f) return
        val sw = strokeWidth.coerceAtMost(minOf(width, height) * 0.5f)
        drawSolidRect(left, top, width, sw, argb, alphaScale)
        drawSolidRect(left, top + height - sw, width, sw, argb, alphaScale)
        drawSolidRect(left, top + sw, sw, (height - sw * 2f).coerceAtLeast(0f), argb, alphaScale)
        drawSolidRect(left + width - sw, top + sw, sw, (height - sw * 2f).coerceAtLeast(0f), argb, alphaScale)
    }

    fun drawLine(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        strokeWidth: Float,
        argb: Int,
        alphaScale: Float = 1f
    ) {
        val a = (((argb ushr 24) and 0xFF) / 255f) * alphaScale
        if (a <= 0.002f || strokeWidth <= 0f) return
        val dx = x1 - x0
        val dy = y1 - y0
        val len = hypot(dx, dy)
        if (len <= 0.001f) return
        val nx = (-dy / len) * (strokeWidth * 0.5f)
        val ny = (dx / len) * (strokeWidth * 0.5f)
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val pa = a.coerceIn(0f, 1f)
        pushTransformedQuad(
            texId = whiteTexId,
            x0 = x0 + nx, y0 = y0 + ny, u0 = 0f, v0 = 0f, r0 = r * pa, g0 = g * pa, b0 = b * pa, a0 = pa,
            x1 = x0 - nx, y1 = y0 - ny, u1 = 0f, v1 = 1f, r1 = r * pa, g1 = g * pa, b1 = b * pa, a1 = pa,
            x2 = x1 - nx, y2 = y1 - ny, u2 = 1f, v2 = 1f, r2 = r * pa, g2 = g * pa, b2 = b * pa, a2 = pa,
            x3 = x1 + nx, y3 = y1 + ny, u3 = 1f, v3 = 0f, r3 = r * pa, g3 = g * pa, b3 = b * pa, a3 = pa
        )
    }

    fun drawGradientRect(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        rgbArgb: Int,
        alphaTopLeft: Float,
        alphaBottomLeft: Float,
        alphaBottomRight: Float,
        alphaTopRight: Float
    ) {
        if (width <= 0f || height <= 0f) return
        val r = ((rgbArgb ushr 16) and 0xFF) / 255f
        val g = ((rgbArgb ushr 8) and 0xFF) / 255f
        val b = (rgbArgb and 0xFF) / 255f
        val a0 = alphaTopLeft.coerceIn(0f, 1f)
        val a1 = alphaBottomLeft.coerceIn(0f, 1f)
        val a2 = alphaBottomRight.coerceIn(0f, 1f)
        val a3 = alphaTopRight.coerceIn(0f, 1f)
        if (a0 + a1 + a2 + a3 <= 0.002f) return
        pushTransformedQuad(
            texId = whiteTexId,
            x0 = left, y0 = top, u0 = 0f, v0 = 0f, r0 = r * a0, g0 = g * a0, b0 = b * a0, a0 = a0,
            x1 = left, y1 = top + height, u1 = 0f, v1 = 1f, r1 = r * a1, g1 = g * a1, b1 = b * a1, a1 = a1,
            x2 = left + width, y2 = top + height, u2 = 1f, v2 = 1f, r2 = r * a2, g2 = g * a2, b2 = b * a2, a2 = a2,
            x3 = left + width, y3 = top, u3 = 1f, v3 = 0f, r3 = r * a3, g3 = g * a3, b3 = b * a3, a3 = a3
        )
    }

    fun drawCircleFill(cx: Float, cy: Float, radius: Float, argb: Int, alphaScale: Float = 1f) {
        val a = (((argb ushr 24) and 0xFF) / 255f) * alphaScale
        if (a <= 0.002f || radius <= 0f) return
        val drawRadius = radius * (64f / 57.5f)
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        drawTexturedQuad(
            texId = circleFillTexId,
            left = cx - drawRadius,
            top = cy - drawRadius,
            width = drawRadius * 2f,
            height = drawRadius * 2f,
            u0 = 0f,
            v0 = 0f,
            u1 = 1f,
            v1 = 1f,
            tintR = r,
            tintG = g,
            tintB = b,
            alpha = a
        )
    }

    fun drawCircleRing(cx: Float, cy: Float, radius: Float, argb: Int, alphaScale: Float = 1f) {
        val a = (((argb ushr 24) and 0xFF) / 255f) * alphaScale
        if (a <= 0.002f || radius <= 0f) return
        val drawRadius = radius * (64f / 55f)
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        drawTexturedQuad(
            texId = circleRingTexId,
            left = cx - drawRadius,
            top = cy - drawRadius,
            width = drawRadius * 2f,
            height = drawRadius * 2f,
            u0 = 0f,
            v0 = 0f,
            u1 = 1f,
            v1 = 1f,
            tintR = r,
            tintG = g,
            tintB = b,
            alpha = a
        )
    }

    fun drawOvalFill(left: Float, top: Float, width: Float, height: Float, argb: Int, alphaScale: Float = 1f) {
        val a = (((argb ushr 24) and 0xFF) / 255f) * alphaScale
        if (a <= 0.002f || width <= 0f || height <= 0f) return
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        drawTexturedQuad(
            texId = circleFillTexId,
            left = left,
            top = top,
            width = width,
            height = height,
            u0 = 0f,
            v0 = 0f,
            u1 = 1f,
            v1 = 1f,
            tintR = r,
            tintG = g,
            tintB = b,
            alpha = a
        )
    }

    fun drawRoundedVerticalPill(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        argb: Int,
        alphaScale: Float = 1f
    ) {
        val a = (((argb ushr 24) and 0xFF) / 255f) * alphaScale
        if (a <= 0.002f || width <= 0f || height <= 0f) return
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        if (height <= width) {
            drawTexturedQuad(pillTexId, left, top, width, height, 0f, 0f, 1f, 1f, r, g, b, a)
            return
        }
        val capH = width * 0.48f
        val midH = (height - capH * 2f).coerceAtLeast(0f)
        drawTexturedQuad(pillTexId, left, top, width, capH, 0f, 0f, 1f, 0.46f, r, g, b, a)
        if (midH > 0.5f) {
            drawTexturedQuad(pillTexId, left, top + capH, width, midH, 0f, 0.48f, 1f, 0.52f, r, g, b, a)
        }
        drawTexturedQuad(pillTexId, left, top + height - capH, width, capH, 0f, 0.54f, 1f, 1f, r, g, b, a)
    }

    fun drawTexturedQuad(
        texId: Int,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        u0: Float = 0f,
        v0: Float = 0f,
        u1: Float = 1f,
        v1: Float = 1f,
        tintR: Float = 1f,
        tintG: Float = 1f,
        tintB: Float = 1f,
        alpha: Float = 1f
    ) {
        if (texId == 0 || width <= 0f || height <= 0f) return
        val a = alpha.coerceIn(0f, 1f)
        if (a <= 0.002f) return
        val pr = tintR * a
        val pg = tintG * a
        val pb = tintB * a
        pushTransformedQuad(
            texId = texId,
            x0 = left, y0 = top, u0 = u0, v0 = v0, r0 = pr, g0 = pg, b0 = pb, a0 = a,
            x1 = left, y1 = top + height, u1 = u0, v1 = v1, r1 = pr, g1 = pg, b1 = pb, a1 = a,
            x2 = left + width, y2 = top + height, u2 = u1, v2 = v1, r2 = pr, g2 = pg, b2 = pb, a2 = a,
            x3 = left + width, y3 = top, u3 = u1, v3 = v0, r3 = pr, g3 = pg, b3 = pb, a3 = a
        )
    }

    private fun pushTransformedQuad(
        texId: Int,
        x0: Float, y0: Float, u0: Float, v0: Float, r0: Float, g0: Float, b0: Float, a0: Float,
        x1: Float, y1: Float, u1: Float, v1: Float, r1: Float, g1: Float, b1: Float, a1: Float,
        x2: Float, y2: Float, u2: Float, v2: Float, r2: Float, g2: Float, b2: Float, a2: Float,
        x3: Float, y3: Float, u3: Float, v3: Float, r3: Float, g3: Float, b3: Float, a3: Float
    ) {
        val mOff = stackTop * 6
        val ma = matStack[mOff]
        val mb = matStack[mOff + 1]
        val mc = matStack[mOff + 2]
        val md = matStack[mOff + 3]
        val mtx = matStack[mOff + 4]
        val mty = matStack[mOff + 5]

        emitTransformedQuad(
            texId = texId,
            x0 = ma * x0 + mc * y0 + mtx, y0 = mb * x0 + md * y0 + mty, u0 = u0, v0 = v0, r0 = r0, g0 = g0, b0 = b0, a0 = a0,
            x1 = ma * x1 + mc * y1 + mtx, y1 = mb * x1 + md * y1 + mty, u1 = u1, v1 = v1, r1 = r1, g1 = g1, b1 = b1, a1 = a1,
            x2 = ma * x2 + mc * y2 + mtx, y2 = mb * x2 + md * y2 + mty, u2 = u2, v2 = v2, r2 = r2, g2 = g2, b2 = b2, a2 = a2,
            x3 = ma * x3 + mc * y3 + mtx, y3 = mb * x3 + md * y3 + mty, u3 = u3, v3 = v3, r3 = r3, g3 = g3, b3 = b3, a3 = a3
        )
    }

    companion object {
        fun createWhiteProceduralBitmap(): Bitmap {
            return Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.WHITE)
            }
        }

        fun createCircleProceduralBitmap(ringOnly: Boolean): Bitmap {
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
            return bmp
        }

        fun createPillProceduralBitmap(): Bitmap {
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
            return bmp
        }
    }
}
