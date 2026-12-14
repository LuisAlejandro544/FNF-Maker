//! Archivo: engine/crates/pulse_core/src/gfx_backend.rs
//! Propósito: Define los tipos de backend gráfico soportados a nivel de arquitectura
//! (`Canvas2D`, `OpenGL ES 2.0`, `OpenGL ES 3.x` y `Vulkan`) y el reporte de capacidades
//! detectadas en tiempo de ejecución en Android 32 y 64 bits (sin enlazar símbolos C en compile-time).

use serde::{Deserialize, Serialize};

/// Backend de renderizado preferido por el proyecto (GLES 3.0 activo por defecto con respaldo a 2.0).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum RenderBackendKind {
    Canvas2d,
    Gles2,
    #[default]
    Gles3,
    Vulkan,
}

/// Versión mínima oficial de Vulkan requerida para habilitar el backend nativo (1.1.0 = `0x00401000`).
pub const MIN_VULKAN_API_VERSION: u32 = (1 << 22) | (1 << 12);

/// Comprueba si una versión empaquetada de Vulkan (`VK_MAKE_API_VERSION`) cumple con Vulkan 1.1 o superior.
pub fn is_vulkan_11_or_higher(api_version: u32) -> bool {
    let major = (api_version >> 22) & 0x7F;
    let minor = (api_version >> 12) & 0x3FF;
    major > 1 || (major == 1 && minor >= 1)
}

/// Formatea un entero de versión Vulkan (`major.minor`) para reportes de capacidades.
pub fn format_vulkan_api_version(api_version: u32) -> String {
    if api_version == 0 {
        return "No disponible".to_string();
    }
    let major = (api_version >> 22) & 0x7F;
    let minor = (api_version >> 12) & 0x3FF;
    format!("Vulkan {major}.{minor}")
}

impl RenderBackendKind {
    pub fn as_key(self) -> &'static str {
        match self {
            RenderBackendKind::Canvas2d => "canvas2d",
            RenderBackendKind::Gles2 => "gles2",
            RenderBackendKind::Gles3 => "gles3",
            RenderBackendKind::Vulkan => "vulkan",
        }
    }

    pub fn from_key(raw: &str) -> Self {
        match raw.trim().to_ascii_lowercase().as_str() {
            "canvas2d" | "canvas" => RenderBackendKind::Canvas2d,
            "gles2" | "opengl_es2" | "opengles2" => RenderBackendKind::Gles2,
            "gles3" | "gles" | "opengl_es3" | "opengles3" => RenderBackendKind::Gles3,
            "vulkan" | "vk" => RenderBackendKind::Vulkan,
            _ => RenderBackendKind::Gles3,
        }
    }

    pub fn label_es(self) -> &'static str {
        match self {
            RenderBackendKind::Canvas2d => "Canvas 2D (Modo seguro)",
            RenderBackendKind::Gles2 => "OpenGL ES 2.0 (Respaldo GPU)",
            RenderBackendKind::Gles3 => "OpenGL ES 3.0 (Por defecto)",
            RenderBackendKind::Vulkan => "Vulkan 1.1+ (Render GPU nativo)",
        }
    }
}

/// Capacidades de drivers gráficos detectadas dinámicamente por el motor nativo.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GfxCapabilities {
    pub canvas2d_supported: bool,
    pub egl_available: bool,
    pub gles2_supported: bool,
    pub gles3_supported: bool,
    pub vulkan_supported: bool,
    #[serde(default)]
    pub vulkan_api_version: u32,
    #[serde(default)]
    pub vulkan_version_label: String,
    pub active_backend: String,
    pub recommended_backend: String,
    pub detail: String,
}

impl Default for GfxCapabilities {
    fn default() -> Self {
        Self {
            canvas2d_supported: true,
            egl_available: false,
            gles2_supported: false,
            gles3_supported: false,
            vulkan_supported: false,
            vulkan_api_version: 0,
            vulkan_version_label: "No disponible".to_string(),
            active_backend: RenderBackendKind::Gles3.as_key().to_string(),
            recommended_backend: RenderBackendKind::Gles3.as_key().to_string(),
            detail: "Renderizador GPU OpenGL ES 3.0 por defecto con respaldo automático a ES 2.0.".to_string(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn vulkan_version_gate_requires_1_1_or_higher() {
        let vk10 = (1 << 22) | (0 << 12);
        let vk11 = MIN_VULKAN_API_VERSION;
        let vk13 = (1 << 22) | (3 << 12);
        let vk20 = 2 << 22;

        assert!(!is_vulkan_11_or_higher(0));
        assert!(!is_vulkan_11_or_higher(vk10));
        assert!(is_vulkan_11_or_higher(vk11));
        assert!(is_vulkan_11_or_higher(vk13));
        assert!(is_vulkan_11_or_higher(vk20));
        assert_eq!(format_vulkan_api_version(0), "No disponible");
        assert_eq!(format_vulkan_api_version(vk10), "Vulkan 1.0");
        assert_eq!(format_vulkan_api_version(vk11), "Vulkan 1.1");
        assert_eq!(format_vulkan_api_version(vk13), "Vulkan 1.3");
    }
}
