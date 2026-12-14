// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/gfx/VulkanProbeBridge.kt
// Propósito: Combina el sondeo real Vulkan 1.1+ (`ash`) y EGL/GLES desde Rust (`nativeProbeGraphicsBackends`)
// con la verificación Android (`ActivityManager` para GLES y `FEATURE_VULKAN_HARDWARE_VERSION` >= 1.1)
// sin bloquear nunca el hilo principal.

package com.funkyanvil.mobile.gfx

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import com.funkyanvil.mobile.NativeEngineBridge

object VulkanProbeBridge {

    fun probeCombinedCapabilities(context: Context): GfxCapabilities {
        val rustCaps = try {
            GfxCapabilities.parseFromRustJson(NativeEngineBridge.nativeProbeGraphicsBackends())
        } catch (_: Throwable) {
            GfxCapabilities()
        }

        val pm = context.packageManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val glEsHex = try {
            am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0x00020000
        } catch (_: Throwable) {
            0x00020000
        }
        val majorGl = (glEsHex ushr 16) and 0xFFFF
        val minorGl = glEsHex and 0xFFFF

        val androidGles2 = majorGl >= 2
        val androidGles3 = majorGl >= 3
        val hasVulkan11Feature = try {
            pm.hasSystemFeature(
                PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,
                MIN_VULKAN_1_1_API_VERSION
            )
        } catch (_: Throwable) {
            false
        }
        val vulkanLevel = try {
            if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 1)) 1
            else if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 0)) 0
            else -1
        } catch (_: Throwable) {
            -1
        }

        val finalGles2 = rustCaps.gles2Supported || androidGles2
        val finalGles3 = rustCaps.gles3Supported || androidGles3
        // El sondeo real `ash` de Rust exige GPU Vulkan >= 1.1 con cola gráfica y swapchain;
        // si `hasVulkan11Feature` es falso pero Rust no detectó soporte, Vulkan permanece bloqueado.
        val finalVulkan = rustCaps.vulkanSupported && (hasVulkan11Feature || rustCaps.vulkanApiVersion >= MIN_VULKAN_1_1_API_VERSION)
        val glesLabel = "GLES $majorGl.$minorGl"
        val vkLabel = rustCaps.vulkanVersionLabel.ifBlank {
            if (finalVulkan) "Vulkan 1.1+" else "Requiere Vulkan 1.1+"
        }

        val combinedDetail = buildString {
            append(glesLabel)
            append(" | GLES2: ").append(if (finalGles2) "OK" else "No")
            append(" | GLES3: ").append(if (finalGles3) "OK" else "No")
            append(" | Vulkan 1.1+: ").append(
                if (finalVulkan) "$vkLabel (Nvl ${maxOf(vulkanLevel, 0)})" else vkLabel
            )
            if (rustCaps.eglAvailable) append(" | EGL nativo")
        }

        return rustCaps.copy(
            gles2Supported = finalGles2,
            gles3Supported = finalGles3,
            vulkanSupported = finalVulkan,
            vulkanVersionLabel = vkLabel,
            glesVersionLabel = glesLabel,
            vulkanHardwareLevel = vulkanLevel,
            detail = combinedDetail
        )
    }
}
