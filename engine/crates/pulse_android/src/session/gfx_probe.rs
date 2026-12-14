//! Archivo: engine/crates/pulse_android/src/session/gfx_probe.rs
//! Propósito: Sondeo dinámico de drivers nativos (`libEGL.so`, `libGLESv2.so`, `libGLESv3.so` y
//! `libvulkan.so` con verificación estricta Vulkan >= 1.1 via `ash`) sin enlazar símbolos C en compile-time.
//! Bloquea la selección de Vulkan en dispositivos con Vulkan 1.0 o sin soporte y conserva
//! OpenGL ES 3.0 -> OpenGL ES 2.0 -> Canvas 2D siempre operativos en 32 y 64 bits.

use super::EngineSession;
#[cfg(target_os = "android")]
use crate::vulkan::probe::probe_vulkan_11;
use crate::vulkan::probe::VulkanProbeReport;
use pulse_core::gfx_backend::{GfxCapabilities, RenderBackendKind};
use std::sync::OnceLock;

static CACHED_VULKAN_PROBE: OnceLock<VulkanProbeReport> = OnceLock::new();

#[cfg(target_os = "android")]
fn can_dlopen(soname: &std::ffi::CStr) -> bool {
    // SAFETY: `soname` es una cadena C terminada en NUL válida y estática; cerramos inmediatamente el handle si abre.
    unsafe {
        let handle = libc::dlopen(soname.as_ptr(), libc::RTLD_LAZY);
        if !handle.is_null() {
            libc::dlclose(handle);
            true
        } else {
            false
        }
    }
}

fn cached_vulkan_probe() -> &'static VulkanProbeReport {
    #[cfg(target_os = "android")]
    {
        CACHED_VULKAN_PROBE.get_or_init(probe_vulkan_11)
    }
    #[cfg(not(target_os = "android"))]
    {
        CACHED_VULKAN_PROBE.get_or_init(VulkanProbeReport::default)
    }
}

/// Resuelve el backend efectivo permitido según las capacidades reales del dispositivo.
pub fn resolve_effective_backend(
    requested: RenderBackendKind,
    gles2_ok: bool,
    gles3_ok: bool,
    vulkan_11_ok: bool,
) -> RenderBackendKind {
    match requested {
        RenderBackendKind::Vulkan => {
            if vulkan_11_ok {
                RenderBackendKind::Vulkan
            } else if gles3_ok {
                RenderBackendKind::Gles3
            } else if gles2_ok {
                RenderBackendKind::Gles2
            } else {
                RenderBackendKind::Canvas2d
            }
        }
        RenderBackendKind::Gles3 => {
            if gles3_ok {
                RenderBackendKind::Gles3
            } else if gles2_ok {
                RenderBackendKind::Gles2
            } else {
                RenderBackendKind::Canvas2d
            }
        }
        RenderBackendKind::Gles2 => {
            if gles2_ok {
                RenderBackendKind::Gles2
            } else {
                RenderBackendKind::Canvas2d
            }
        }
        RenderBackendKind::Canvas2d => RenderBackendKind::Canvas2d,
    }
}

/// Consulta las capacidades gráficas del dispositivo Android para Canvas2D, OpenGL ES 2/3 y Vulkan 1.1+.
pub fn probe_graphics_capabilities(active_backend: RenderBackendKind) -> GfxCapabilities {
    #[cfg(target_os = "android")]
    let (egl_ok, gles2_ok, gles3_ok) = {
        let egl = can_dlopen(c"libEGL.so");
        let g2 = can_dlopen(c"libGLESv2.so");
        let g3 = can_dlopen(c"libGLESv3.so") || g2;
        (egl, g2, g3)
    };

    #[cfg(not(target_os = "android"))]
    let (egl_ok, gles2_ok, gles3_ok) = (false, false, false);

    let vk_probe = cached_vulkan_probe();
    let vk_ok = vk_probe.supported;
    let effective = resolve_effective_backend(active_backend, gles2_ok, gles3_ok, vk_ok);

    let recommended = if gles3_ok {
        RenderBackendKind::Gles3
    } else if gles2_ok {
        RenderBackendKind::Gles2
    } else if vk_ok {
        RenderBackendKind::Vulkan
    } else {
        RenderBackendKind::Canvas2d
    };

    let detail = format!(
        "EGL: {} | GLES2: {} | GLES3: {} | {}: {} (Activo: {})",
        if egl_ok { "Sí" } else { "No" },
        if gles2_ok { "Sí" } else { "No" },
        if gles3_ok { "Sí" } else { "No" },
        if vk_ok { "Vulkan" } else { "Vulkan 1.1+" },
        vk_probe.version_label,
        effective.label_es()
    );

    GfxCapabilities {
        canvas2d_supported: true,
        egl_available: egl_ok,
        gles2_supported: gles2_ok,
        gles3_supported: gles3_ok,
        vulkan_supported: vk_ok,
        vulkan_api_version: vk_probe.api_version,
        vulkan_version_label: vk_probe.version_label.clone(),
        active_backend: effective.as_key().to_string(),
        recommended_backend: recommended.as_key().to_string(),
        detail,
    }
}

impl EngineSession {
    pub fn probe_graphics_backends_json(&self) -> String {
        let caps = probe_graphics_capabilities(self.project.preferred_render_backend);
        serde_json::to_string(&caps).unwrap_or_else(|_| "{}".to_string())
    }

    pub fn set_preferred_render_backend(&mut self, backend_key: &str) -> String {
        let requested = RenderBackendKind::from_key(backend_key);
        #[cfg(target_os = "android")]
        let (g2, g3) = {
            let g2 = can_dlopen(c"libGLESv2.so");
            let g3 = can_dlopen(c"libGLESv3.so") || g2;
            (g2, g3)
        };
        #[cfg(not(target_os = "android"))]
        let (g2, g3) = (true, true);

        let vk_probe = cached_vulkan_probe();
        if requested == RenderBackendKind::Vulkan && !vk_probe.supported {
            let fallback = if g3 {
                RenderBackendKind::Gles3
            } else if g2 {
                RenderBackendKind::Gles2
            } else {
                RenderBackendKind::Canvas2d
            };
            self.project.preferred_render_backend = fallback;
            self.project.render_backend_user_selected = true;
            self.save_active_project_now();
            return self.ok_response(format!(
                "Vulkan bloqueado (requiere Vulkan 1.1+; detectado: {}). Usando {}.",
                vk_probe.version_label,
                fallback.label_es()
            ));
        }

        self.project.preferred_render_backend = requested;
        self.project.render_backend_user_selected = true;
        self.save_active_project_now();
        self.ok_response(format!("Backend gráfico activo: {}", requested.label_es()))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn vulkan_falls_back_to_gles_or_canvas_when_below_11() {
        assert_eq!(
            resolve_effective_backend(RenderBackendKind::Vulkan, true, true, false),
            RenderBackendKind::Gles3
        );
        assert_eq!(
            resolve_effective_backend(RenderBackendKind::Vulkan, true, false, false),
            RenderBackendKind::Gles2
        );
        assert_eq!(
            resolve_effective_backend(RenderBackendKind::Vulkan, false, false, false),
            RenderBackendKind::Canvas2d
        );
        assert_eq!(
            resolve_effective_backend(RenderBackendKind::Vulkan, true, true, true),
            RenderBackendKind::Vulkan
        );
    }
}
