//! Archivo: engine/crates/pulse_android/src/jni/vulkan_ops.rs
//! Propósito: Puntos de entrada JNI hacia el renderizador Vulkan 1.1+ en Rust puro
//! (`pulse_android/src/vulkan/renderer.rs`): creación/destrucción de instancia, vinculación de
//! `android.view.Surface`, redimensionado, carga/actualización/borrado de texturas RGBA8 y
//! renderizado zero-copy por lotes mediante `DirectByteBuffer` de vértices.

use super::to_jstr;
use crate::vulkan::renderer::{
    BatchDrawCmd, attach_vulkan_surface, create_vulkan_renderer, delete_vulkan_texture,
    destroy_vulkan_renderer, detach_vulkan_surface, last_vulkan_error, render_vulkan_frame,
    resize_vulkan_surface, update_vulkan_texture_filter, upload_vulkan_texture_rgba8,
};
use jni::JNIEnv;
use jni::objects::{JByteBuffer, JClass, JIntArray, JObject, JString, ReleaseMode};
use jni::sys::{jboolean, jfloat, jint, jlong};

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanCreate<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    let payload = match create_vulkan_renderer() {
        Ok((handle, label, max_tex)) => serde_json::json!({
            "ok": true,
            "handle": handle,
            "label": label,
            "maxTextureSize": max_tex,
        }),
        Err(err) => serde_json::json!({
            "ok": false,
            "handle": 0_i64,
            "error": err,
        }),
    };
    to_jstr(&mut env, &payload.to_string())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanAttachSurface<
    'local,
>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    surface: JObject<'local>,
    width: jint,
    height: jint,
) -> jboolean {
    let ok = attach_vulkan_surface(
        handle,
        &mut env,
        &surface,
        width.max(1) as u32,
        height.max(1) as u32,
    )
    .is_ok();
    u8::from(ok)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanDetachSurface<
    'local,
>(
    _env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
) {
    detach_vulkan_surface(handle);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanLastError<
    'local,
>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
) -> JString<'local> {
    let err = last_vulkan_error(handle);
    to_jstr(&mut env, &err)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanResize<'local>(
    _env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    width: jint,
    height: jint,
) -> jboolean {
    let ok = resize_vulkan_surface(handle, width.max(1) as u32, height.max(1) as u32).is_ok();
    u8::from(ok)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanUploadTexture<
    'local,
>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    tex_id: jint,
    width: jint,
    height: jint,
    rgba_buffer: JByteBuffer<'local>,
    byte_len: jint,
    linear_filter: jboolean,
) -> jboolean {
    if width <= 0 || height <= 0 || byte_len <= 0 {
        return 0;
    }
    let Ok(ptr) = env.get_direct_buffer_address(&rgba_buffer) else {
        return 0;
    };
    let Ok(cap) = env.get_direct_buffer_capacity(&rgba_buffer) else {
        return 0;
    };
    let req_bytes = byte_len as usize;
    if ptr.is_null() || cap < req_bytes {
        return 0;
    }
    // SAFETY: `rgba_buffer` es un DirectByteBuffer válido proporcionado por Kotlin durante esta llamada JNI síncrona.
    let bytes = unsafe { std::slice::from_raw_parts(ptr, req_bytes) };
    let ok = upload_vulkan_texture_rgba8(
        handle,
        tex_id,
        width as u32,
        height as u32,
        bytes,
        linear_filter != 0,
    )
    .is_ok();
    u8::from(ok)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanUpdateTextureFilter<
    'local,
>(
    _env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    tex_id: jint,
    linear_filter: jboolean,
) -> jboolean {
    let ok = update_vulkan_texture_filter(handle, tex_id, linear_filter != 0).is_ok();
    u8::from(ok)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanDeleteTexture<
    'local,
>(
    _env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    tex_id: jint,
) {
    delete_vulkan_texture(handle, tex_id);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanRenderFrame<
    'local,
>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    clear_r: jfloat,
    clear_g: jfloat,
    clear_b: jfloat,
    clear_a: jfloat,
    view_w: jfloat,
    view_h: jfloat,
    vertex_buffer: JByteBuffer<'local>,
    vertex_float_count: jint,
    batch_cmds: JIntArray<'local>,
    batch_count: jint,
) -> jint {
    let vertices: &[f32] = if vertex_float_count > 0 {
        let Ok(ptr) = env.get_direct_buffer_address(&vertex_buffer) else {
            return -1;
        };
        let Ok(cap) = env.get_direct_buffer_capacity(&vertex_buffer) else {
            return -1;
        };
        let req_bytes = (vertex_float_count as usize) * std::mem::size_of::<f32>();
        if ptr.is_null() || cap < req_bytes {
            return -1;
        }
        // SAFETY: Buffer directo alineado de floats válidos para esta llamada JNI síncrona.
        unsafe { std::slice::from_raw_parts(ptr as *const f32, vertex_float_count as usize) }
    } else {
        &[]
    };

    let mut parsed_batches = Vec::with_capacity(batch_count.max(0) as usize);
    if batch_count > 0 {
        if let Ok(elems) = unsafe { env.get_array_elements(&batch_cmds, ReleaseMode::NoCopyBack) } {
            let max_ints = elems.len().min((batch_count as usize) * 3);
            let slice = unsafe { std::slice::from_raw_parts(elems.as_ptr(), max_ints) };
            for chunk in slice.chunks_exact(3) {
                parsed_batches.push(BatchDrawCmd {
                    tex_id: chunk[0],
                    first_quad: chunk[1],
                    quad_count: chunk[2],
                });
            }
        }
    }

    render_vulkan_frame(
        handle,
        [clear_r, clear_g, clear_b, clear_a],
        view_w,
        view_h,
        vertices,
        &parsed_batches,
    )
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeVulkanDestroy<'local>(
    _env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
) {
    destroy_vulkan_renderer(handle);
}
