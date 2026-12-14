//! Archivo: engine/crates/pulse_android/src/vulkan/probe.rs
//! Propósito: Sondeo real de soporte Vulkan 1.1+ (`VK_API_VERSION_1_1` / `0x00401000`) mediante `ash`
//! cargado dinámicamente (`dlopen("libvulkan.so")`) en tiempo de ejecución. Verifica que tanto
//! el cargador como al menos una GPU física con cola gráfica y `VK_KHR_swapchain` soporten
//! Vulkan >= 1.1; dispositivos con solo Vulkan 1.0 o sin driver quedan bloqueados de forma segura.

use ash::{Entry, vk};
use pulse_core::gfx_backend::{
    MIN_VULKAN_API_VERSION, format_vulkan_api_version, is_vulkan_11_or_higher,
};
use std::ffi::CStr;

/// Resultado detallado del sondeo real de hardware y driver Vulkan.
#[derive(Debug, Clone)]
pub struct VulkanProbeReport {
    pub supported: bool,
    pub api_version: u32,
    pub version_label: String,
    pub device_name: String,
    pub reason: String,
}

impl Default for VulkanProbeReport {
    fn default() -> Self {
        Self {
            supported: false,
            api_version: 0,
            version_label: "No disponible".to_string(),
            device_name: String::new(),
            reason: "Sin soporte Vulkan 1.1+".to_string(),
        }
    }
}

/// Evalúa si el dispositivo y controlador cumplen los requisitos mínimos para renderizar con Vulkan 1.1+.
pub fn evaluate_vulkan_device_requirements(
    instance_version: u32,
    device_api_version: u32,
    has_graphics_queue: bool,
    has_swapchain_ext: bool,
) -> bool {
    is_vulkan_11_or_higher(instance_version)
        && is_vulkan_11_or_higher(device_api_version)
        && has_graphics_queue
        && has_swapchain_ext
}

/// Realiza el sondeo real con `ash::Entry::load()` y enumera GPUs físicas Vulkan 1.1+.
pub fn probe_vulkan_11() -> VulkanProbeReport {
    // SAFETY: `Entry::load` abre dinámicamente `libvulkan.so` en runtime sin enlazar símbolos en compile-time.
    let Ok(entry) = (unsafe { Entry::load() }) else {
        return VulkanProbeReport {
            supported: false,
            api_version: 0,
            version_label: "No disponible".to_string(),
            device_name: String::new(),
            reason: "libvulkan.so no disponible en este dispositivo".to_string(),
        };
    };

    let instance_version = match unsafe { entry.try_enumerate_instance_version() } {
        Ok(Some(ver)) => ver,
        Ok(None) => vk::API_VERSION_1_0,
        Err(_) => vk::API_VERSION_1_0,
    };

    if !is_vulkan_11_or_higher(instance_version) {
        let ver_label = format_vulkan_api_version(instance_version);
        return VulkanProbeReport {
            supported: false,
            api_version: instance_version,
            version_label: format!("{ver_label} (< 1.1 bloqueado)"),
            device_name: String::new(),
            reason: "El cargador Vulkan del sistema solo soporta 1.0 (se requiere 1.1+)".to_string(),
        };
    }

    let app_info = vk::ApplicationInfo::default()
        .application_name(c"FunkyAnvilMobileProbe")
        .application_version(1)
        .engine_name(c"PulseEngine")
        .engine_version(1)
        .api_version(MIN_VULKAN_API_VERSION);

    #[cfg(target_os = "android")]
    let required_exts = [
        c"VK_KHR_surface".as_ptr(),
        c"VK_KHR_android_surface".as_ptr(),
    ];
    #[cfg(not(target_os = "android"))]
    let required_exts = [c"VK_KHR_surface".as_ptr()];

    let instance_info = vk::InstanceCreateInfo::default()
        .application_info(&app_info)
        .enabled_extension_names(&required_exts);

    // SAFETY: instancia temporal de sondeo destruida inmediatamente al terminar la inspección.
    let Ok(instance) = (unsafe { entry.create_instance(&instance_info, None) }) else {
        return VulkanProbeReport {
            supported: false,
            api_version: instance_version,
            version_label: "Vulkan no inicializable".to_string(),
            device_name: String::new(),
            reason: "No se pudo crear VkInstance con extensiones de superficie".to_string(),
        };
    };

    let mut best_report = VulkanProbeReport {
        supported: false,
        api_version: instance_version,
        version_label: "Sin GPU compatible".to_string(),
        device_name: String::new(),
        reason: "No se detectó GPU Vulkan 1.1+ con cola gráfica y swapchain".to_string(),
    };
    let mut max_seen_device_ver: u32 = 0;

    if let Ok(phys_devices) = unsafe { instance.enumerate_physical_devices() } {
        for pdev in phys_devices {
            let props = unsafe { instance.get_physical_device_properties(pdev) };
            let dev_ver = props.api_version;
            if dev_ver > max_seen_device_ver {
                max_seen_device_ver = dev_ver;
            }
            let dev_name = unsafe {
                CStr::from_ptr(props.device_name.as_ptr())
                    .to_string_lossy()
                    .into_owned()
            };
            let queues = unsafe { instance.get_physical_device_queue_family_properties(pdev) };
            let has_graphics = queues
                .iter()
                .any(|q| q.queue_count > 0 && q.queue_flags.contains(vk::QueueFlags::GRAPHICS));
            let has_swapchain = unsafe { instance.enumerate_device_extension_properties(pdev) }
                .map(|exts| {
                    exts.iter().any(|ext| {
                        let name = unsafe { CStr::from_ptr(ext.extension_name.as_ptr()) };
                        name == c"VK_KHR_swapchain"
                    })
                })
                .unwrap_or(false);

            if evaluate_vulkan_device_requirements(
                instance_version,
                dev_ver,
                has_graphics,
                has_swapchain,
            ) {
                best_report = VulkanProbeReport {
                    supported: true,
                    api_version: dev_ver,
                    version_label: format_vulkan_api_version(dev_ver),
                    device_name: dev_name,
                    reason: "OK".to_string(),
                };
                break;
            }
        }
    }

    if !best_report.supported && max_seen_device_ver > 0 {
        let dev_label = format_vulkan_api_version(max_seen_device_ver);
        best_report.api_version = max_seen_device_ver;
        best_report.version_label = if is_vulkan_11_or_higher(max_seen_device_ver) {
            format!("{dev_label} (sin swapchain)")
        } else {
            format!("{dev_label} (< 1.1 bloqueado)")
        };
    }

    unsafe {
        instance.destroy_instance(None);
    }
    best_report
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn probe_gate_blocks_vulkan_10_and_incomplete_drivers() {
        let vk10 = vk::make_api_version(0, 1, 0, 0);
        let vk11 = vk::make_api_version(0, 1, 1, 0);
        let vk13 = vk::make_api_version(0, 1, 3, 250);

        assert!(!evaluate_vulkan_device_requirements(vk10, vk11, true, true));
        assert!(!evaluate_vulkan_device_requirements(vk11, vk10, true, true));
        assert!(!evaluate_vulkan_device_requirements(vk11, vk11, false, true));
        assert!(!evaluate_vulkan_device_requirements(vk11, vk11, true, false));
        assert!(evaluate_vulkan_device_requirements(vk11, vk11, true, true));
        assert!(evaluate_vulkan_device_requirements(vk13, vk13, true, true));
    }
}
