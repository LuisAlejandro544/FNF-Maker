//! Archivo: engine/crates/pulse_android/src/vulkan/mod.rs
//! Propósito: Submódulo modular Vulkan 1.1+ para `pulse_android`.
//! Agrupa el sondeo estricto de hardware (`probe`), la generación de shaders SPIR-V 1.0 (`spirv`)
//! y el renderizador 2D acelerado por hardware (`renderer`) con registro seguro de instancias.

pub mod probe;
#[cfg(target_os = "android")]
pub mod renderer;
pub mod spirv;
