// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/RenderBackendModels.kt
// Propósito: Modelos y enumeración modular para los backends gráficos de BeatForge Studio
// (`Canvas 2D`, `OpenGL ES 2.0`, `OpenGL ES 3.x` y `Vulkan 1.1+`) con validación de versión mínima
// Vulkan 1.1 (`0x00401000`) y resolución segura hacia OpenGL ES o Canvas 2D.

package com.funkyanvil.mobile.gfx

import org.json.JSONObject

const val MIN_VULKAN_1_1_API_VERSION: Int = 0x00401000

enum class RenderBackendKind(
    val key: String,
    val label: String,
    val shortBadge: String,
    val subtitle: String
) {
    Canvas2d(
        key = "canvas2d",
        label = "Canvas 2D (Modo seguro)",
        shortBadge = "Canvas 2D",
        subtitle = "Modo seguro de respaldo por software/Canvas Compose"
    ),
    Gles2(
        key = "gles2",
        label = "OpenGL ES 2.0 (Respaldo GPU)",
        shortBadge = "GLES 2.0",
        subtitle = "Renderizador GPU por lotes compatible con Android 8.0+ (32/64-bit)"
    ),
    Gles3(
        key = "gles3",
        label = "OpenGL ES 3.0 (Por defecto)",
        shortBadge = "GLES 3.0",
        subtitle = "Renderizador GPU activo por defecto con fallback automático a GLES 2.0"
    ),
    Vulkan(
        key = "vulkan",
        label = "Vulkan 1.1+ (Render GPU nativo)",
        shortBadge = "Vulkan 1.1",
        subtitle = "Renderizador Vulkan 1.1+ en Rust con respaldo automático a GLES 3.0 -> 2.0"
    );

    companion object {
        fun fromKey(raw: String): RenderBackendKind {
            return entries.firstOrNull { it.key.equals(raw.trim(), ignoreCase = true) } ?: Gles3
        }
    }
}

data class GfxCapabilities(
    val canvas2dSupported: Boolean = true,
    val eglAvailable: Boolean = false,
    val gles2Supported: Boolean = false,
    val gles3Supported: Boolean = false,
    val vulkanSupported: Boolean = false,
    val vulkanApiVersion: Int = 0,
    val vulkanVersionLabel: String = "No disponible",
    val glesVersionLabel: String = "GLES 3.0 / 2.0",
    val vulkanHardwareLevel: Int = -1,
    val activeBackend: String = RenderBackendKind.Gles3.key,
    val recommendedBackend: String = RenderBackendKind.Gles3.key,
    val detail: String = "Sondeando capacidades gráficas..."
) {
    fun supports(kind: RenderBackendKind): Boolean {
        return when (kind) {
            RenderBackendKind.Canvas2d -> canvas2dSupported
            RenderBackendKind.Gles2 -> gles2Supported
            RenderBackendKind.Gles3 -> gles3Supported
            RenderBackendKind.Vulkan -> vulkanSupported
        }
    }

    /** Garantiza un backend seguro aunque un proyecto guardado solicite Vulkan en hardware < 1.1. */
    fun resolveEffectiveBackend(requested: RenderBackendKind): RenderBackendKind {
        if (supports(requested)) return requested
        return when {
            gles3Supported -> RenderBackendKind.Gles3
            gles2Supported -> RenderBackendKind.Gles2
            else -> RenderBackendKind.Canvas2d
        }
    }

    companion object {
        fun parseFromRustJson(rawJson: String): GfxCapabilities {
            return try {
                val obj = JSONObject(rawJson)
                GfxCapabilities(
                    canvas2dSupported = obj.optBoolean("canvas2dSupported", true),
                    eglAvailable = obj.optBoolean("eglAvailable", false),
                    gles2Supported = obj.optBoolean("gles2Supported", false),
                    gles3Supported = obj.optBoolean("gles3Supported", false),
                    vulkanSupported = obj.optBoolean("vulkanSupported", false),
                    vulkanApiVersion = obj.optInt("vulkanApiVersion", 0),
                    vulkanVersionLabel = obj.optString("vulkanVersionLabel", "No disponible"),
                    activeBackend = obj.optString("activeBackend", RenderBackendKind.Gles3.key),
                    recommendedBackend = obj.optString("recommendedBackend", RenderBackendKind.Gles3.key),
                    detail = obj.optString("detail", "")
                )
            } catch (_: Exception) {
                GfxCapabilities()
            }
        }
    }
}
