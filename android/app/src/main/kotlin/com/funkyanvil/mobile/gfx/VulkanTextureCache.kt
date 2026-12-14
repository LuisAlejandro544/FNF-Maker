// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/VulkanTextureCache.kt
// Propósito: Caché LRU y gestor de subida/evicción de texturas RGBA8 hacia el renderizador
// Vulkan 1.1+ en Rust (`NativeEngineBridge.nativeVulkanUploadTexture`), utilizando un `DirectByteBuffer`
// reutilizable sin asignaciones por frame en el hilo de renderizado.

package com.funkyanvil.mobile.gfx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.funkyanvil.mobile.NativeEngineBridge
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

internal class VulkanCachedBitmapTexture(
    override val texId: Int,
    override val width: Int,
    override val height: Int,
    val generationId: Int,
    val bitmapRef: WeakReference<Bitmap>,
    var lastFrameUsed: Long,
    var currentLinearFilter: Boolean = true
) : GpuTextureHandle

internal class VulkanCachedTextTexture(
    override val texId: Int,
    override val width: Int,
    override val height: Int,
    override val baselineYOffset: Float
) : GpuTextTextureHandle

private data class VulkanTextTextureKey(
    val text: String,
    val fontSizeBucket: Int,
    val colorRgb: Int
)

internal class VulkanTextureCache(
    private val maxTextEntries: Int = 48
) : GpuTextureCache {

    var vulkanHandle: Long = 0L
    var maxTextureSize: Int = 4096

    private var nextTexId: Int = 100
    private var frameCounter: Long = 0L

    private var stagingBuffer: ByteBuffer = ByteBuffer.allocateDirect(512 * 512 * 4).order(ByteOrder.nativeOrder())

    private val bitmapTextures = HashMap<Int, VulkanCachedBitmapTexture>(64)
    private val proceduralIds = ArrayList<Int>(8)
    private val textTextures = object : LinkedHashMap<VulkanTextTextureKey, VulkanCachedTextTexture>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<VulkanTextTextureKey, VulkanCachedTextTexture>?): Boolean {
            if (size <= maxTextEntries) return false
            val removed = eldest?.value ?: return false
            if (removed.texId != 0 && vulkanHandle != 0L) {
                NativeEngineBridge.nativeVulkanDeleteTexture(vulkanHandle, removed.texId)
            }
            return true
        }
    }

    private val scratchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(4f, 2f, 2f, android.graphics.Color.BLACK)
    }

    override fun beginFrame() {
        frameCounter += 1L
        if ((frameCounter % 60L) == 0L) {
            pruneRecycledBitmaps()
        }
    }

    fun uploadProceduralBitmap(bmp: Bitmap, linearFilter: Boolean = true): Int {
        val id = uploadBitmapInternal(bmp, linearFilter)
        bmp.recycle()
        if (id != 0) {
            proceduralIds.add(id)
        }
        return id
    }

    override fun getOrUploadBitmap(imageBitmap: ImageBitmap?, antialiasing: Boolean): GpuTextureHandle? {
        if (imageBitmap == null || vulkanHandle == 0L) return null
        val androidBmp = try {
            imageBitmap.asAndroidBitmap()
        } catch (_: Throwable) {
            return null
        }
        if (androidBmp.isRecycled || androidBmp.width <= 0 || androidBmp.height <= 0) {
            return null
        }

        val identityKey = System.identityHashCode(androidBmp)
        val genId = androidBmp.generationId
        val existing = bitmapTextures[identityKey]
        if (existing != null) {
            val tracked = existing.bitmapRef.get()
            if (tracked === androidBmp &&
                !tracked.isRecycled &&
                existing.generationId == genId
            ) {
                if (existing.currentLinearFilter != antialiasing) {
                    NativeEngineBridge.nativeVulkanUpdateTextureFilter(
                        vulkanHandle,
                        existing.texId,
                        antialiasing
                    )
                    existing.currentLinearFilter = antialiasing
                }
                existing.lastFrameUsed = frameCounter
                return existing
            }
            NativeEngineBridge.nativeVulkanDeleteTexture(vulkanHandle, existing.texId)
            bitmapTextures.remove(identityKey)
        }

        val texId = uploadBitmapInternal(androidBmp, antialiasing)
        if (texId == 0) return null
        val entry = VulkanCachedBitmapTexture(
            texId = texId,
            width = androidBmp.width,
            height = androidBmp.height,
            generationId = genId,
            bitmapRef = WeakReference(androidBmp),
            lastFrameUsed = frameCounter,
            currentLinearFilter = antialiasing
        )
        bitmapTextures[identityKey] = entry
        return entry
    }

    override fun getOrCreateTextTexture(
        text: String,
        fontSizePx: Float,
        colorRgb: Int
    ): GpuTextTextureHandle? {
        if (text.isBlank() || vulkanHandle == 0L) return null
        val bucketSize = fontSizePx.roundToInt().coerceIn(10, 128)
        val cleanRgb = colorRgb and 0x00FFFFFF
        val key = VulkanTextTextureKey(text = text, fontSizeBucket = bucketSize, colorRgb = cleanRgb)
        textTextures[key]?.let { return it }

        scratchPaint.textSize = bucketSize.toFloat()
        scratchPaint.color = (0xFF shl 24) or cleanRgb
        val fm = scratchPaint.fontMetrics
        val textW = ceil(scratchPaint.measureText(text) + 10f).toInt().coerceIn(8, 2048)
        val textH = ceil((fm.bottom - fm.top) + 10f).toInt().coerceIn(8, 512)
        val baselineY = -fm.top + 3f

        val bmp = Bitmap.createBitmap(textW, textH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawText(text, 4f, baselineY, scratchPaint)
        val texId = uploadBitmapInternal(bmp, linearFilter = true)
        bmp.recycle()
        if (texId == 0) return null

        val entry = VulkanCachedTextTexture(
            texId = texId,
            width = textW,
            height = textH,
            baselineYOffset = baselineY
        )
        textTextures[key] = entry
        return entry
    }

    private fun pruneRecycledBitmaps() {
        val handle = vulkanHandle
        val iter = bitmapTextures.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next().value
            val bmp = entry.bitmapRef.get()
            if (bmp == null || bmp.isRecycled) {
                if (handle != 0L && entry.texId != 0) {
                    NativeEngineBridge.nativeVulkanDeleteTexture(handle, entry.texId)
                }
                iter.remove()
            }
        }
    }

    override fun releaseAll() {
        val handle = vulkanHandle
        if (handle != 0L) {
            for (pid in proceduralIds) {
                NativeEngineBridge.nativeVulkanDeleteTexture(handle, pid)
            }
            for (entry in bitmapTextures.values) {
                if (entry.texId != 0) NativeEngineBridge.nativeVulkanDeleteTexture(handle, entry.texId)
            }
            for (entry in textTextures.values) {
                if (entry.texId != 0) NativeEngineBridge.nativeVulkanDeleteTexture(handle, entry.texId)
            }
        }
        proceduralIds.clear()
        bitmapTextures.clear()
        textTextures.clear()
    }

    private fun uploadBitmapInternal(bmp: Bitmap, linearFilter: Boolean): Int {
        val handle = vulkanHandle
        if (handle == 0L || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return 0

        val limit = maxTextureSize.coerceAtLeast(1024)
        val maxSide = max(bmp.width, bmp.height)
        var workingBmp = bmp
        var tempScaled: Bitmap? = null
        if (maxSide > limit) {
            val ratio = limit.toFloat() / maxSide.toFloat()
            val targetW = (bmp.width * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (bmp.height * ratio).roundToInt().coerceAtLeast(1)
            tempScaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            workingBmp = tempScaled
        }

        var tempArgbCopy: Bitmap? = null
        if (workingBmp.config != Bitmap.Config.ARGB_8888) {
            tempArgbCopy = workingBmp.copy(Bitmap.Config.ARGB_8888, false)
            if (tempArgbCopy == null) {
                tempScaled?.recycle()
                return 0
            }
            workingBmp = tempArgbCopy
        }

        val w = workingBmp.width
        val h = workingBmp.height
        val byteLen = w * h * 4
        if (stagingBuffer.capacity() < byteLen) {
            stagingBuffer = ByteBuffer.allocateDirect(byteLen).order(ByteOrder.nativeOrder())
        }
        stagingBuffer.clear()
        workingBmp.copyPixelsToBuffer(stagingBuffer)
        stagingBuffer.flip()

        val texId = nextTexId++
        val ok = NativeEngineBridge.nativeVulkanUploadTexture(
            handle = handle,
            texId = texId,
            width = w,
            height = h,
            rgbaBuffer = stagingBuffer,
            byteLen = byteLen,
            linearFilter = linearFilter
        )

        tempArgbCopy?.recycle()
        tempScaled?.recycle()
        return if (ok) texId else 0
    }
}
