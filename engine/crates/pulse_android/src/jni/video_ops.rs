//! Archivo: engine/crates/pulse_android/src/jni/video_ops.rs
//! Propósito: Puntos de entrada JNI en `libpulse_android.so` para importar, configurar y eliminar
//! videos `.mp4` (Intro antes de la canción, Outro al finalizar y biblioteca de clips en canción).

use super::{read_str, to_jstr};
use crate::session;
use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jfloat};
use std::path::PathBuf;

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeImportIntroVideo<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_path: JString<'local>,
    display_name: JString<'local>,
) -> JString<'local> {
    let p = PathBuf::from(read_str(&mut env, &src_path));
    let label = read_str(&mut env, &display_name);
    let json = session().lock().import_intro_video(p, &label);
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeClearIntroVideo<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    let json = session().lock().clear_intro_video();
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeUpdateIntroVideoSettings<
    'local,
>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    enabled: jboolean,
    skip_allowed: jboolean,
    mute_audio: jboolean,
    volume: jfloat,
    fit_16_9: jboolean,
) -> JString<'local> {
    let json = session().lock().update_intro_video_settings(
        enabled != 0,
        skip_allowed != 0,
        mute_audio != 0,
        volume,
        fit_16_9 != 0,
    );
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeImportOutroVideo<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_path: JString<'local>,
    display_name: JString<'local>,
) -> JString<'local> {
    let p = PathBuf::from(read_str(&mut env, &src_path));
    let label = read_str(&mut env, &display_name);
    let json = session().lock().import_outro_video(p, &label);
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeClearOutroVideo<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    let json = session().lock().clear_outro_video();
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeUpdateOutroVideoSettings<
    'local,
>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    enabled: jboolean,
    skip_allowed: jboolean,
    mute_audio: jboolean,
    volume: jfloat,
    fit_16_9: jboolean,
) -> JString<'local> {
    let json = session().lock().update_outro_video_settings(
        enabled != 0,
        skip_allowed != 0,
        mute_audio != 0,
        volume,
        fit_16_9 != 0,
    );
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeImportVideoClip<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    clip_id: JString<'local>,
    name: JString<'local>,
    src_path: JString<'local>,
    display_name: JString<'local>,
    default_layer: JString<'local>,
    default_pause_song: jboolean,
    default_mute_audio: jboolean,
    default_loop: jboolean,
    skip_allowed: jboolean,
    volume: jfloat,
    fit_16_9: jboolean,
) -> JString<'local> {
    let cid = read_str(&mut env, &clip_id);
    let cname = read_str(&mut env, &name);
    let p = PathBuf::from(read_str(&mut env, &src_path));
    let label = read_str(&mut env, &display_name);
    let layer = read_str(&mut env, &default_layer);
    let json = session().lock().import_video_clip(
        &cid,
        &cname,
        p,
        &label,
        &layer,
        default_pause_song != 0,
        default_mute_audio != 0,
        default_loop != 0,
        skip_allowed != 0,
        volume,
        fit_16_9 != 0,
    );
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeUpdateVideoClipSettings<
    'local,
>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    clip_id: JString<'local>,
    name: JString<'local>,
    default_layer: JString<'local>,
    default_pause_song: jboolean,
    default_mute_audio: jboolean,
    default_loop: jboolean,
    skip_allowed: jboolean,
    volume: jfloat,
    fit_16_9: jboolean,
) -> JString<'local> {
    let cid = read_str(&mut env, &clip_id);
    let cname = read_str(&mut env, &name);
    let layer = read_str(&mut env, &default_layer);
    let json = session().lock().update_video_clip_settings(
        &cid,
        &cname,
        &layer,
        default_pause_song != 0,
        default_mute_audio != 0,
        default_loop != 0,
        skip_allowed != 0,
        volume,
        fit_16_9 != 0,
    );
    to_jstr(&mut env, &json)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_funkyanvil_mobile_NativeEngineBridge_nativeRemoveVideoClip<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    clip_id: JString<'local>,
) -> JString<'local> {
    let cid = read_str(&mut env, &clip_id);
    let json = session().lock().remove_video_clip(&cid);
    to_jstr(&mut env, &json)
}
