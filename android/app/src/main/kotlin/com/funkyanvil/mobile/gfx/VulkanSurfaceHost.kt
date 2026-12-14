// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/VulkanSurfaceHost.kt
// Propósito: Host `TextureView` + hilo dedicado `VulkanRenderThread` (`StudioVulkanTextureView`) y
// acumulador de quads `Vulkan2dBatch` (`DirectByteBuffer` + comandos agrupados por textura) que envía
// cada frame mediante una sola llamada JNI (`nativeVulkanRenderFrame`) hacia Vulkan 1.1 en Rust.

package com.funkyanvil.mobile.gfx

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import com.funkyanvil.mobile.NativeEngineBridge
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

private const val VK_INITIAL_QUADS_CAPACITY = 2048
private const val VK_INITIAL_BATCH_CAPACITY = 128

internal interface VulkanFrameRenderer {
    fun onVulkanDeviceReady(handle: Long, label: String, maxTextureSize: Int)
    fun onVulkanDrawFrame(handle: Long, width: Int, height: Int): Int
    fun onVulkanRelease(handle: Long)
}

internal class Vulkan2dBatch : BaseGpu2dBatch() {

    override var whiteTexId: Int = 0
        private set
    override var circleFillTexId: Int = 0
        private set
    override var circleRingTexId: Int = 0
        private set
    override var pillTexId: Int = 0
        private set

    private var quadCapacity = VK_INITIAL_QUADS_CAPACITY
    private var vertexData = FloatArray(quadCapacity * GPU_VERTICES_PER_QUAD * GPU_FLOATS_PER_VERTEX)
    private var vertexDirectByteBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(vertexData.size * 4)
        .order(ByteOrder.nativeOrder())
    private var vertexDirectFloatBuffer: FloatBuffer = vertexDirectByteBuffer.asFloatBuffer()

    private var batchCmds = IntArray(VK_INITIAL_BATCH_CAPACITY * 3)
    private var batchCount = 0
    private var totalQuads = 0
    private var activeTexId = 0
    private var activeBatchStartQuad = 0

    fun initProceduralTextures(texCache: VulkanTextureCache): Boolean {
        releaseTextures()
        whiteTexId = texCache.uploadProceduralBitmap(createWhiteProceduralBitmap())
        circleFillTexId = texCache.uploadProceduralBitmap(createCircleProceduralBitmap(ringOnly = false))
        circleRingTexId = texCache.uploadProceduralBitmap(createCircleProceduralBitmap(ringOnly = true))
        pillTexId = texCache.uploadProceduralBitmap(createPillProceduralBitmap())
        return whiteTexId != 0 && circleFillTexId != 0 && circleRingTexId != 0 && pillTexId != 0
    }

    fun releaseTextures() {
        whiteTexId = 0
        circleFillTexId = 0
        circleRingTexId = 0
        pillTexId = 0
    }

    override fun beginFrame() {
        totalQuads = 0
        batchCount = 0
        activeTexId = 0
        activeBatchStartQuad = 0
        resetMatrix()
    }

    override fun endFrame() {
        commitActiveBatch()
        resetMatrix()
    }

    override fun flush() {
        commitActiveBatch()
    }

    private fun commitActiveBatch() {
        val count = totalQuads - activeBatchStartQuad
        if (count > 0 && activeTexId != 0) {
            if (batchCount * 3 >= batchCmds.size) {
                batchCmds = batchCmds.copyOf(batchCmds.size * 2)
            }
            val off = batchCount * 3
            batchCmds[off] = activeTexId
            batchCmds[off + 1] = activeBatchStartQuad
            batchCmds[off + 2] = count
            batchCount += 1
        }
        activeBatchStartQuad = totalQuads
        activeTexId = 0
    }

    override fun emitTransformedQuad(
        texId: Int,
        x0: Float, y0: Float, u0: Float, v0: Float, r0: Float, g0: Float, b0: Float, a0: Float,
        x1: Float, y1: Float, u1: Float, v1: Float, r1: Float, g1: Float, b1: Float, a1: Float,
        x2: Float, y2: Float, u2: Float, v2: Float, r2: Float, g2: Float, b2: Float, a2: Float,
        x3: Float, y3: Float, u3: Float, v3: Float, r3: Float, g3: Float, b3: Float, a3: Float
    ) {
        if (texId == 0) return
        if (texId != activeTexId) {
            commitActiveBatch()
            activeTexId = texId
            activeBatchStartQuad = totalQuads
        }

        if (totalQuads >= quadCapacity) {
            growVertexCapacity(quadCapacity * 2)
        }

        var idx = totalQuads * GPU_VERTICES_PER_QUAD * GPU_FLOATS_PER_VERTEX
        vertexData[idx++] = x0; vertexData[idx++] = y0; vertexData[idx++] = u0; vertexData[idx++] = v0
        vertexData[idx++] = r0; vertexData[idx++] = g0; vertexData[idx++] = b0; vertexData[idx++] = a0

        vertexData[idx++] = x1; vertexData[idx++] = y1; vertexData[idx++] = u1; vertexData[idx++] = v1
        vertexData[idx++] = r1; vertexData[idx++] = g1; vertexData[idx++] = b1; vertexData[idx++] = a1

        vertexData[idx++] = x2; vertexData[idx++] = y2; vertexData[idx++] = u2; vertexData[idx++] = v2
        vertexData[idx++] = r2; vertexData[idx++] = g2; vertexData[idx++] = b2; vertexData[idx++] = a2

        vertexData[idx++] = x3; vertexData[idx++] = y3; vertexData[idx++] = u3; vertexData[idx++] = v3
        vertexData[idx++] = r3; vertexData[idx++] = g3; vertexData[idx++] = b3; vertexData[idx] = a3

        totalQuads += 1
    }

    private fun growVertexCapacity(newQuadCapacity: Int) {
        quadCapacity = newQuadCapacity
        vertexData = vertexData.copyOf(newQuadCapacity * GPU_VERTICES_PER_QUAD * GPU_FLOATS_PER_VERTEX)
        vertexDirectByteBuffer = ByteBuffer
            .allocateDirect(vertexData.size * 4)
            .order(ByteOrder.nativeOrder())
        vertexDirectFloatBuffer = vertexDirectByteBuffer.asFloatBuffer()
    }

    fun submitFrameToRust(
        vulkanHandle: Long,
        clearR: Float,
        clearG: Float,
        clearB: Float,
        clearA: Float,
        viewW: Int,
        viewH: Int
    ): Int {
        commitActiveBatch()
        val floatCount = totalQuads * GPU_VERTICES_PER_QUAD * GPU_FLOATS_PER_VERTEX
        if (floatCount > 0) {
            vertexDirectFloatBuffer.clear()
            vertexDirectFloatBuffer.put(vertexData, 0, floatCount)
        }
        return NativeEngineBridge.nativeVulkanRenderFrame(
            handle = vulkanHandle,
            clearR = clearR,
            clearG = clearG,
            clearB = clearB,
            clearA = clearA,
            viewW = viewW.coerceAtLeast(1).toFloat(),
            viewH = viewH.coerceAtLeast(1).toFloat(),
            vertexBuffer = vertexDirectByteBuffer,
            vertexFloatCount = floatCount,
            batchCmds = batchCmds,
            batchCount = batchCount
        )
    }
}

internal class StudioVulkanTextureView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    private var renderer: VulkanFrameRenderer? = null
    private var onFatalErrorListener: ((String) -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var vkThread: VulkanRenderThread? = null
    private var detached = false
    private var currentSurfaceTexture: SurfaceTexture? = null

    init {
        isOpaque = true
        fitsSystemWindows = false
        surfaceTextureListener = this
    }

    fun setOnFatalErrorListener(listener: ((String) -> Unit)?) {
        onFatalErrorListener = listener
    }

    fun setRenderer(renderer: VulkanFrameRenderer) {
        check(this.renderer == null) { "setRenderer ya fue configurado en StudioVulkanTextureView" }
        this.renderer = renderer
        startThreadIfNeeded()
    }

    fun requestRender() {
        vkThread?.requestRender()
    }

    fun onPause() {
        vkThread?.onPause()
    }

    fun onResume() {
        vkThread?.onResume()
    }

    fun releaseAndStop() {
        vkThread?.requestExit()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (detached && renderer != null && (vkThread == null || vkThread?.isExited() == true)) {
            startThreadIfNeeded()
            val st = currentSurfaceTexture ?: surfaceTexture
            if (st != null && isAvailable && width > 0 && height > 0) {
                vkThread?.onSurfaceAvailable(st, width, height)
            }
        }
        detached = false
    }

    override fun onDetachedFromWindow() {
        vkThread?.requestExitAndWait()
        detached = true
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        currentSurfaceTexture = surface
        vkThread?.onSurfaceAvailable(surface, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        currentSurfaceTexture = surface
        vkThread?.onWindowResize(surface, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (currentSurfaceTexture === surface) {
            currentSurfaceTexture = null
        }
        vkThread?.onSurfaceDestroyed(surface)
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startThreadIfNeeded() {
        val activeRenderer = renderer ?: return
        val thread = VulkanRenderThread(
            renderer = activeRenderer,
            onFatalError = { reason ->
                mainHandler.post { onFatalErrorListener?.invoke(reason) }
            }
        )
        vkThread = thread
        thread.start()
        val st = currentSurfaceTexture ?: surfaceTexture
        if (st != null && isAvailable && width > 0 && height > 0) {
            thread.onSurfaceAvailable(st, width.coerceAtLeast(1), height.coerceAtLeast(1))
        }
    }

    private class VulkanRenderThread(
        private val renderer: VulkanFrameRenderer,
        private val onFatalError: (String) -> Unit
    ) : Thread("StudioVulkanThread") {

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

        fun isExited(): Boolean = lock.withLock { exited }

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

        fun requestExit() {
            lock.withLock {
                shouldExit = true
                condition.signalAll()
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
            var vkHandle = 0L
            var androidSurface: Surface? = null

            fun releaseSurfaceOnly() {
                if (vkHandle != 0L && androidSurface != null) {
                    try {
                        NativeEngineBridge.nativeVulkanDetachSurface(vkHandle)
                    } catch (_: Throwable) {
                    }
                }
                try {
                    androidSurface?.release()
                } catch (_: Throwable) {
                }
                androidSurface = null
                activeSurfaceTexture = null
                lock.withLock {
                    if (!hasSurface) {
                        surfaceDestroyedAcknowledged = true
                        condition.signalAll()
                    }
                }
            }

            try {
                val createRaw = NativeEngineBridge.nativeVulkanCreate()
                val createObj = JSONObject(createRaw)
                if (!createObj.optBoolean("ok", false)) {
                    onFatalError(createObj.optString("error", "Fallo al inicializar Vulkan 1.1"))
                    return
                }
                vkHandle = createObj.optLong("handle", 0L)
                if (vkHandle == 0L) {
                    onFatalError("Handle Vulkan inválido")
                    return
                }
                val label = createObj.optString("label", "Vulkan 1.1")
                val maxTex = createObj.optInt("maxTextureSize", 4096)
                renderer.onVulkanDeviceReady(vkHandle, label, maxTex)

                while (true) {
                    var doSizeChanged = false
                    var w = 0
                    var h = 0
                    var stToBind: SurfaceTexture? = null
                    var teardownSurface = false
                    var exitLoop = false

                    lock.withLock {
                        while (true) {
                            if (!hasSurface || activeSurfaceTexture !== pendingSurfaceTexture) {
                                if (androidSurface != null) {
                                    teardownSurface = true
                                    break
                                } else if (!hasSurface && !surfaceDestroyedAcknowledged) {
                                    surfaceDestroyedAcknowledged = true
                                    condition.signalAll()
                                }
                            }
                            if (shouldExit) {
                                exitLoop = true
                                break
                            }
                            val st = pendingSurfaceTexture
                            val ready = !paused && hasSurface && st != null && viewWidth > 0 && viewHeight > 0
                            if (ready && (androidSurface == null || sizeChanged || renderRequested)) {
                                stToBind = st
                                w = viewWidth
                                h = viewHeight
                                doSizeChanged = sizeChanged
                                sizeChanged = false
                                renderRequested = false
                                break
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

                    if (teardownSurface) {
                        releaseSurfaceOnly()
                        continue
                    }
                    if (exitLoop) break

                    val targetSt = stToBind ?: continue
                    if (targetSt.isReleased) continue

                    if (androidSurface == null) {
                        val surf = try {
                            Surface(targetSt)
                        } catch (_: Throwable) {
                            null
                        }
                        if (surf == null || !surf.isValid) {
                            surf?.release()
                            continue
                        }
                        val attached = NativeEngineBridge.nativeVulkanAttachSurface(vkHandle, surf, w, h)
                        if (!attached) {
                            surf.release()
                            val detail = try {
                                NativeEngineBridge.nativeVulkanLastError(vkHandle)
                            } catch (_: Throwable) {
                                ""
                            }
                            onFatalError(
                                detail.ifBlank { "vkCreateAndroidSurfaceKHR / Swapchain falló" }
                            )
                            break
                        }
                        androidSurface = surf
                        activeSurfaceTexture = targetSt
                        doSizeChanged = false
                    } else if (doSizeChanged) {
                        NativeEngineBridge.nativeVulkanResize(vkHandle, w, h)
                    }

                    val status = renderer.onVulkanDrawFrame(vkHandle, w, h)
                    if (status == 2) {
                        // Superficie perdida transitoriamente (p. ej. cambio de orientación/ventana): re-adjuntar sin caer a GLES
                        releaseSurfaceOnly()
                        lock.withLock {
                            if (hasSurface) {
                                renderRequested = true
                            }
                        }
                        continue
                    } else if (status < 0) {
                        val detail = try {
                            NativeEngineBridge.nativeVulkanLastError(vkHandle)
                        } catch (_: Throwable) {
                            ""
                        }
                        onFatalError(
                            detail.ifBlank { "Error crítico durante renderizado Vulkan 1.1" }
                        )
                        break
                    }
                }
            } catch (t: Throwable) {
                onFatalError(t.message ?: "Excepción inesperada en hilo Vulkan 1.1")
            } finally {
                releaseSurfaceOnly()
                if (vkHandle != 0L) {
                    try {
                        renderer.onVulkanRelease(vkHandle)
                    } catch (_: Throwable) {
                    }
                    try {
                        NativeEngineBridge.nativeVulkanDestroy(vkHandle)
                    } catch (_: Throwable) {
                    }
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
