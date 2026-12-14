//! Archivo: engine/crates/pulse_core/src/hot_compile/aux_textures.rs
//! Propósito: Compilación incremental en caliente y caché en disco (WebP VP8L) para
//! sprites de cuenta regresiva (`2 / Ready?`, `1 / Set?`, `¡YA! / Go`) e íconos de personaje (`Normal`/`Perdiendo`),
//! incluyendo registro PassThrough en manifiesto, escalado uniforme `Lanczos3` y ahorro de VRAM.

use super::fingerprints::{AssetFileFingerprint, DeviceResourceTier, fnv1a_64_str};
use super::manifest::{AuxTextureFingerprint, CachedAuxTextureEntry};
use crate::astc_loader::{
    WebpPixelPolicy, is_astc_path, is_webp_path, load_sprite_image, read_sprite_dimensions,
    save_compiled_webp,
};
use crate::project::ModProject;
use crate::stage::StageEntity;
use image::imageops::FilterType;
use rayon::prelude::*;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};

/// Límite máximo de lado para sprites de cuenta regresiva según perfil de dispositivo.
#[inline]
pub fn countdown_max_side_for_tier(tier: DeviceResourceTier) -> u32 {
    match tier {
        DeviceResourceTier::LowRam32Bit => 1024,
        DeviceResourceTier::Balanced | DeviceResourceTier::HighQuality => 1536,
    }
}

/// Límite máximo de lado para íconos de barra de vida según perfil y si es tira múltiple FNF (2x1 o 3x1).
#[inline]
pub fn icon_max_side_for_tier(tier: DeviceResourceTier, is_multi_strip: bool) -> u32 {
    if is_multi_strip {
        match tier {
            DeviceResourceTier::LowRam32Bit => 640,
            DeviceResourceTier::Balanced => 768,
            DeviceResourceTier::HighQuality => 960,
        }
    } else {
        match tier {
            DeviceResourceTier::LowRam32Bit => 256,
            DeviceResourceTier::Balanced => 384,
            DeviceResourceTier::HighQuality => 512,
        }
    }
}

/// Variantes de estado del ícono en la barra de vida.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum IconSlotKind {
    Normal,
    Losing,
    Winning,
}

impl IconSlotKind {
    fn key_suffix(self) -> &'static str {
        match self {
            IconSlotKind::Normal => "normal",
            IconSlotKind::Losing => "losing",
            IconSlotKind::Winning => "winning",
        }
    }
}

/// Resultado de compilar de forma incremental todos los sprites de cuenta regresiva, íconos, splashes y barra de vida.
#[derive(Debug, Default)]
pub struct AuxTexturesCompileResult {
    pub countdown_paths: HashMap<usize, PathBuf>,
    pub icon_normal_paths: HashMap<String, PathBuf>,
    pub icon_losing_paths: HashMap<String, PathBuf>,
    pub icon_winning_paths: HashMap<String, PathBuf>,
    pub splash_path: Option<PathBuf>,
    pub health_bar_path: Option<PathBuf>,
    pub next_cached_countdown: HashMap<usize, CachedAuxTextureEntry>,
    pub next_cached_icons: HashMap<String, CachedAuxTextureEntry>,
    pub next_cached_splash: Option<CachedAuxTextureEntry>,
    pub next_cached_health_bar: Option<CachedAuxTextureEntry>,
    pub compiled_countdown_count: usize,
    pub compiled_icon_count: usize,
    pub vram_saved_bytes: usize,
}

#[derive(Debug, Clone)]
enum AuxTarget {
    Countdown {
        slot_index: usize,
        src_path: PathBuf,
        has_frames: bool,
    },
    Icon {
        entity_id: String,
        slot_kind: IconSlotKind,
        src_path: PathBuf,
    },
    NoteSplash {
        src_path: PathBuf,
    },
    HealthBar {
        src_path: PathBuf,
    },
}

#[derive(Debug)]
enum AuxOutcome {
    Countdown {
        slot_index: usize,
        out_path: PathBuf,
        entry: Option<CachedAuxTextureEntry>,
    },
    Icon {
        entity_id: String,
        slot_kind: IconSlotKind,
        key: String,
        out_path: PathBuf,
        entry: Option<CachedAuxTextureEntry>,
    },
    NoteSplash {
        out_path: PathBuf,
        entry: Option<CachedAuxTextureEntry>,
    },
    HealthBar {
        out_path: PathBuf,
        entry: Option<CachedAuxTextureEntry>,
    },
}

/// Sanea un identificador para generar nombres de archivo `.webp` seguros sin colisiones.
fn sanitize_cache_token(raw: &str) -> String {
    let mut slug: String = raw
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '_' || c == '-' {
                c
            } else {
                '_'
            }
        })
        .collect();
    if slug.is_empty() {
        slug.push_str("asset");
    }
    if slug.len() > 36 {
        slug.truncate(36);
    }
    format!("{}_{:08x}", slug, (fnv1a_64_str(raw) & 0xffff_ffff) as u32)
}

/// Compila en paralelo (`rayon`) y cachea los sprites de cuenta regresiva (`2-1-¡YA!`) y los
/// íconos de personaje presentes en `active_entities`, registrando tanto WebPs codificados como
/// entradas `PassThrough` en los mapas del manifiesto incremental.
pub fn compile_countdown_and_icons_with_manifest(
    project: &ModProject,
    active_entities: &[StageEntity],
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_countdown: &HashMap<usize, CachedAuxTextureEntry>,
    prev_icons: &HashMap<String, CachedAuxTextureEntry>,
) -> AuxTexturesCompileResult {
    compile_countdown_and_icons_with_manifest_progress(
        project,
        active_entities,
        tier,
        out_dir,
        prev_countdown,
        prev_icons,
        |_, _| {},
    )
}

/// Variante de `compile_countdown_and_icons_with_manifest` con callback de progreso incremental
/// (`(completados, total)`) invocado tras procesar cada sprite de cuenta regresiva o ícono.
pub fn compile_countdown_and_icons_with_manifest_progress<F>(
    project: &ModProject,
    active_entities: &[StageEntity],
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_countdown: &HashMap<usize, CachedAuxTextureEntry>,
    prev_icons: &HashMap<String, CachedAuxTextureEntry>,
    on_item_done: F,
) -> AuxTexturesCompileResult
where
    F: Fn(usize, usize) + Send + Sync,
{
    compile_countdown_icons_and_hud_with_manifest_progress(
        project,
        active_entities,
        tier,
        out_dir,
        prev_countdown,
        prev_icons,
        None,
        None,
        on_item_done,
    )
}

/// Compila en paralelo countdown, íconos, hoja de Note Splashes y barra de vida rasterizada.
#[allow(clippy::too_many_arguments)]
pub fn compile_countdown_icons_and_hud_with_manifest_progress<F>(
    project: &ModProject,
    active_entities: &[StageEntity],
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_countdown: &HashMap<usize, CachedAuxTextureEntry>,
    prev_icons: &HashMap<String, CachedAuxTextureEntry>,
    prev_splash: Option<&CachedAuxTextureEntry>,
    prev_health_bar: Option<&CachedAuxTextureEntry>,
    on_item_done: F,
) -> AuxTexturesCompileResult
where
    F: Fn(usize, usize) + Send + Sync,
{
    let mut targets: Vec<AuxTarget> = Vec::new();

    for slot in &project.countdown.slots {
        if let Some(path) = slot.image_path.as_ref() {
            targets.push(AuxTarget::Countdown {
                slot_index: slot.slot_index,
                src_path: path.clone(),
                has_frames: !slot.frames.is_empty(),
            });
        }
    }

    for ent in active_entities {
        if let Some(normal) = ent.icon_normal_path.as_ref() {
            targets.push(AuxTarget::Icon {
                entity_id: ent.id.clone(),
                slot_kind: IconSlotKind::Normal,
                src_path: normal.clone(),
            });
        }
        if let Some(losing) = ent.icon_losing_path.as_ref() {
            targets.push(AuxTarget::Icon {
                entity_id: ent.id.clone(),
                slot_kind: IconSlotKind::Losing,
                src_path: losing.clone(),
            });
        }
        if let Some(winning) = ent.icon_winning_path.as_ref() {
            targets.push(AuxTarget::Icon {
                entity_id: ent.id.clone(),
                slot_kind: IconSlotKind::Winning,
                src_path: winning.clone(),
            });
        }
    }

    if project.note_splash.has_custom_atlas() {
        if let Some(splash_img) = project.note_splash.image_path.as_ref() {
            targets.push(AuxTarget::NoteSplash {
                src_path: splash_img.clone(),
            });
        }
    }

    if let Some(hb_img) = project.health_bar_image_path.as_ref() {
        targets.push(AuxTarget::HealthBar {
            src_path: hb_img.clone(),
        });
    }

    if targets.is_empty() {
        return AuxTexturesCompileResult::default();
    }

    let total_targets = targets.len();
    let done_targets = AtomicUsize::new(0);
    let total_vram_saved = Arc::new(AtomicUsize::new(0));

    let outcomes: Vec<AuxOutcome> = targets
        .into_par_iter()
        .filter_map(|target| {
            let outcome = match target {
                AuxTarget::Countdown {
                    slot_index,
                    src_path,
                    has_frames,
                } => compile_countdown_slot(
                    slot_index,
                    &src_path,
                    has_frames,
                    tier,
                    out_dir,
                    prev_countdown.get(&slot_index),
                    &total_vram_saved,
                ),
                AuxTarget::Icon {
                    entity_id,
                    slot_kind,
                    src_path,
                } => {
                    let key = format!("{}::{}", entity_id, slot_kind.key_suffix());
                    compile_character_icon(
                        &entity_id,
                        slot_kind,
                        &key,
                        &src_path,
                        tier,
                        out_dir,
                        prev_icons.get(&key),
                        &total_vram_saved,
                    )
                }
                AuxTarget::NoteSplash { src_path } => compile_note_splash_sheet(
                    &src_path,
                    tier,
                    out_dir,
                    prev_splash,
                    &total_vram_saved,
                ),
                AuxTarget::HealthBar { src_path } => compile_health_bar_raster(
                    &src_path,
                    tier,
                    out_dir,
                    prev_health_bar,
                    &total_vram_saved,
                ),
            };
            let done = done_targets.fetch_add(1, Ordering::Relaxed) + 1;
            on_item_done(done, total_targets);
            outcome
        })
        .collect();

    let mut result = AuxTexturesCompileResult {
        vram_saved_bytes: total_vram_saved.load(Ordering::Relaxed),
        ..Default::default()
    };

    for item in outcomes {
        match item {
            AuxOutcome::Countdown {
                slot_index,
                out_path,
                entry,
            } => {
                result.countdown_paths.insert(slot_index, out_path);
                result.compiled_countdown_count += 1;
                if let Some(e) = entry {
                    result.next_cached_countdown.insert(slot_index, e);
                }
            }
            AuxOutcome::Icon {
                entity_id,
                slot_kind,
                key,
                out_path,
                entry,
            } => {
                match slot_kind {
                    IconSlotKind::Normal => {
                        result.icon_normal_paths.insert(entity_id, out_path);
                    }
                    IconSlotKind::Losing => {
                        result.icon_losing_paths.insert(entity_id, out_path);
                    }
                    IconSlotKind::Winning => {
                        result.icon_winning_paths.insert(entity_id, out_path);
                    }
                }
                result.compiled_icon_count += 1;
                if let Some(e) = entry {
                    result.next_cached_icons.insert(key, e);
                }
            }
            AuxOutcome::NoteSplash { out_path, entry } => {
                result.splash_path = Some(out_path);
                result.next_cached_splash = entry;
            }
            AuxOutcome::HealthBar { out_path, entry } => {
                result.health_bar_path = Some(out_path);
                result.next_cached_health_bar = entry;
            }
        }
    }

    result
}

/// Compila únicamente los íconos de una escena específica separando las claves en disco y manifiesto
/// con `scene_cache_prefix` para que escenas con mismos IDs de entidad no colisionen.
pub(super) fn compile_scene_icons_with_manifest(
    active_entities: &[StageEntity],
    scene_cache_prefix: &str,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_icons: &HashMap<String, CachedAuxTextureEntry>,
) -> AuxTexturesCompileResult {
    let mut targets: Vec<(String, IconSlotKind, PathBuf)> = Vec::new();
    for ent in active_entities {
        if let Some(normal) = ent.icon_normal_path.as_ref() {
            targets.push((ent.id.clone(), IconSlotKind::Normal, normal.clone()));
        }
        if let Some(losing) = ent.icon_losing_path.as_ref() {
            targets.push((ent.id.clone(), IconSlotKind::Losing, losing.clone()));
        }
        if let Some(winning) = ent.icon_winning_path.as_ref() {
            targets.push((ent.id.clone(), IconSlotKind::Winning, winning.clone()));
        }
    }
    if targets.is_empty() {
        return AuxTexturesCompileResult::default();
    }

    let total_vram_saved = Arc::new(AtomicUsize::new(0));
    let outcomes: Vec<AuxOutcome> = targets
        .into_par_iter()
        .filter_map(|(entity_id, slot_kind, src_path)| {
            let scoped_id = if scene_cache_prefix.is_empty() {
                entity_id.clone()
            } else {
                format!("{}__{}", scene_cache_prefix, entity_id)
            };
            let manifest_key = format!("{}::{}", scoped_id, slot_kind.key_suffix());
            compile_character_icon(
                &entity_id,
                slot_kind,
                &manifest_key,
                &src_path,
                tier,
                out_dir,
                prev_icons.get(&manifest_key),
                &total_vram_saved,
            )
        })
        .collect();

    let mut result = AuxTexturesCompileResult {
        vram_saved_bytes: total_vram_saved.load(Ordering::Relaxed),
        ..Default::default()
    };
    for item in outcomes {
        if let AuxOutcome::Icon {
            entity_id,
            slot_kind,
            key,
            out_path,
            entry,
        } = item
        {
            match slot_kind {
                IconSlotKind::Normal => {
                    result.icon_normal_paths.insert(entity_id, out_path);
                }
                IconSlotKind::Losing => {
                    result.icon_losing_paths.insert(entity_id, out_path);
                }
                IconSlotKind::Winning => {
                    result.icon_winning_paths.insert(entity_id, out_path);
                }
            }
            result.compiled_icon_count += 1;
            if let Some(e) = entry {
                result.next_cached_icons.insert(key, e);
            }
        }
    }
    result
}

fn compile_countdown_slot(
    slot_index: usize,
    src_path: &Path,
    has_frames: bool,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_entry: Option<&CachedAuxTextureEntry>,
    total_vram_saved: &AtomicUsize,
) -> Option<AuxOutcome> {
    let max_side = countdown_max_side_for_tier(tier);
    let file_fp = AssetFileFingerprint::from_path(src_path);
    let fp_opt = file_fp.map(|file| AuxTextureFingerprint {
        file,
        tier_code: tier.as_code(),
        max_side,
        has_frames,
    });

    if out_dir.is_some() {
        if let (Some(fp), Some(cached)) = (fp_opt.as_ref(), prev_entry) {
            if &cached.fingerprint == fp
                && cached.compiled_webp_path.exists()
                && is_webp_path(&cached.compiled_webp_path)
            {
                total_vram_saved.fetch_add(cached.vram_saved_bytes, Ordering::Relaxed);
                return Some(AuxOutcome::Countdown {
                    slot_index,
                    out_path: cached.compiled_webp_path.clone(),
                    entry: Some(cached.clone()),
                });
            }
        }
    }

    let is_astc = is_astc_path(src_path);
    if !is_astc && is_webp_path(src_path) {
        if let Some((w, h)) = read_sprite_dimensions(src_path) {
            if w.max(h) <= max_side {
                let entry = if out_dir.is_some() {
                    fp_opt.map(|fingerprint| CachedAuxTextureEntry {
                        key: format!("countdown::{}", slot_index),
                        fingerprint,
                        compiled_webp_path: src_path.to_path_buf(),
                        downscaled: false,
                        vram_saved_bytes: 0,
                    })
                } else {
                    None
                };
                return Some(AuxOutcome::Countdown {
                    slot_index,
                    out_path: src_path.to_path_buf(),
                    entry,
                });
            }
        }
    }

    let img = load_sprite_image(src_path).ok()?;
    let orig_w = img.width().max(1);
    let orig_h = img.height().max(1);
    let orig_max = orig_w.max(orig_h);
    let (final_img, downscaled, saved) = if orig_max > max_side {
        let scale = (max_side as f32) / (orig_max as f32);
        let new_w = ((orig_w as f32) * scale).round().max(1.0) as u32;
        let new_h = ((orig_h as f32) * scale).round().max(1.0) as u32;
        let saved = (orig_w as usize * orig_h as usize * 4)
            .saturating_sub(new_w as usize * new_h as usize * 4);
        (
            img.resize_exact(new_w, new_h, FilterType::Lanczos3),
            true,
            saved,
        )
    } else {
        (img, false, 0)
    };

    let dir = out_dir?;
    let target_webp = dir.join(format!("countdown_slot_{}.webp", slot_index));
    save_compiled_webp(&final_img, &target_webp, WebpPixelPolicy::LosslessRgba).ok()?;
    total_vram_saved.fetch_add(saved, Ordering::Relaxed);
    let entry = fp_opt.map(|fingerprint| CachedAuxTextureEntry {
        key: format!("countdown::{}", slot_index),
        fingerprint,
        compiled_webp_path: target_webp.clone(),
        downscaled,
        vram_saved_bytes: saved,
    });
    Some(AuxOutcome::Countdown {
        slot_index,
        out_path: target_webp,
        entry,
    })
}

#[allow(clippy::too_many_arguments)]
fn compile_character_icon(
    entity_id: &str,
    slot_kind: IconSlotKind,
    key: &str,
    src_path: &Path,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_entry: Option<&CachedAuxTextureEntry>,
    total_vram_saved: &AtomicUsize,
) -> Option<AuxOutcome> {
    let file_fp = AssetFileFingerprint::from_path(src_path);

    if out_dir.is_some() {
        if let (Some(fp), Some(cached)) = (file_fp.as_ref(), prev_entry) {
            if &cached.fingerprint.file == fp
                && cached.fingerprint.tier_code == tier.as_code()
                && cached.compiled_webp_path.exists()
                && is_webp_path(&cached.compiled_webp_path)
            {
                total_vram_saved.fetch_add(cached.vram_saved_bytes, Ordering::Relaxed);
                return Some(AuxOutcome::Icon {
                    entity_id: entity_id.to_string(),
                    slot_kind,
                    key: key.to_string(),
                    out_path: cached.compiled_webp_path.clone(),
                    entry: Some(cached.clone()),
                });
            }
        }
    }

    let is_astc = is_astc_path(src_path);
    if !is_astc && is_webp_path(src_path) {
        if let Some((w, h)) = read_sprite_dimensions(src_path) {
            let is_multi_strip = (w as f32) >= (h as f32) * 1.85;
            let max_side = icon_max_side_for_tier(tier, is_multi_strip);
            if w.max(h) <= max_side {
                let entry = if out_dir.is_some() {
                    file_fp.map(|file| CachedAuxTextureEntry {
                        key: key.to_string(),
                        fingerprint: AuxTextureFingerprint {
                            file,
                            tier_code: tier.as_code(),
                            max_side,
                            has_frames: is_multi_strip,
                        },
                        compiled_webp_path: src_path.to_path_buf(),
                        downscaled: false,
                        vram_saved_bytes: 0,
                    })
                } else {
                    None
                };
                return Some(AuxOutcome::Icon {
                    entity_id: entity_id.to_string(),
                    slot_kind,
                    key: key.to_string(),
                    out_path: src_path.to_path_buf(),
                    entry,
                });
            }
        }
    }

    let img = load_sprite_image(src_path).ok()?;
    let orig_w = img.width().max(1);
    let orig_h = img.height().max(1);
    let is_multi_strip = (orig_w as f32) >= (orig_h as f32) * 1.85;
    let max_side = icon_max_side_for_tier(tier, is_multi_strip);
    let orig_max = orig_w.max(orig_h);

    let (final_img, downscaled, saved) = if orig_max > max_side {
        let scale = (max_side as f32) / (orig_max as f32);
        let new_w = ((orig_w as f32) * scale).round().max(1.0) as u32;
        let new_h = ((orig_h as f32) * scale).round().max(1.0) as u32;
        let saved = (orig_w as usize * orig_h as usize * 4)
            .saturating_sub(new_w as usize * new_h as usize * 4);
        (
            img.resize_exact(new_w, new_h, FilterType::Lanczos3),
            true,
            saved,
        )
    } else {
        (img, false, 0)
    };

    let dir = out_dir?;
    let suffix = slot_kind.key_suffix();
    let target_webp = dir.join(format!("icon_{}_{}.webp", sanitize_cache_token(entity_id), suffix));
    save_compiled_webp(&final_img, &target_webp, WebpPixelPolicy::LosslessRgba).ok()?;
    total_vram_saved.fetch_add(saved, Ordering::Relaxed);
    let entry = file_fp.map(|file| CachedAuxTextureEntry {
        key: key.to_string(),
        fingerprint: AuxTextureFingerprint {
            file,
            tier_code: tier.as_code(),
            max_side,
            has_frames: is_multi_strip,
        },
        compiled_webp_path: target_webp.clone(),
        downscaled,
        vram_saved_bytes: saved,
    });
    Some(AuxOutcome::Icon {
        entity_id: entity_id.to_string(),
        slot_kind,
        key: key.to_string(),
        out_path: target_webp,
        entry,
    })
}

/// Convierte la hoja de Note Splashes a WebP VP8L 1:1 sin cambiar dimensiones (conservando rects Sparrow).
fn compile_note_splash_sheet(
    src_path: &Path,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_entry: Option<&CachedAuxTextureEntry>,
    total_vram_saved: &AtomicUsize,
) -> Option<AuxOutcome> {
    let file_fp = AssetFileFingerprint::from_path(src_path);
    let fp_opt = file_fp.map(|file| AuxTextureFingerprint {
        file,
        tier_code: tier.as_code(),
        max_side: 8192,
        has_frames: true,
    });

    if out_dir.is_some() {
        if let (Some(fp), Some(cached)) = (fp_opt.as_ref(), prev_entry) {
            if &cached.fingerprint == fp
                && cached.compiled_webp_path.exists()
                && is_webp_path(&cached.compiled_webp_path)
            {
                total_vram_saved.fetch_add(cached.vram_saved_bytes, Ordering::Relaxed);
                return Some(AuxOutcome::NoteSplash {
                    out_path: cached.compiled_webp_path.clone(),
                    entry: Some(cached.clone()),
                });
            }
        }
    }

    let is_astc = is_astc_path(src_path);
    if !is_astc && is_webp_path(src_path) {
        let entry = if out_dir.is_some() {
            fp_opt.map(|fingerprint| CachedAuxTextureEntry {
                key: "note_splash".to_string(),
                fingerprint,
                compiled_webp_path: src_path.to_path_buf(),
                downscaled: false,
                vram_saved_bytes: 0,
            })
        } else {
            None
        };
        return Some(AuxOutcome::NoteSplash {
            out_path: src_path.to_path_buf(),
            entry,
        });
    }

    let dir = out_dir?;
    let img = load_sprite_image(src_path).ok()?;
    let target_webp = dir.join("note_splash_sheet.webp");
    save_compiled_webp(&img, &target_webp, WebpPixelPolicy::LosslessRgba).ok()?;
    let entry = fp_opt.map(|fingerprint| CachedAuxTextureEntry {
        key: "note_splash".to_string(),
        fingerprint,
        compiled_webp_path: target_webp.clone(),
        downscaled: false,
        vram_saved_bytes: 0,
    });
    Some(AuxOutcome::NoteSplash {
        out_path: target_webp,
        entry,
    })
}

/// Optimiza el marco rasterizado de barra de vida manteniendo su proporción de aspecto.
fn compile_health_bar_raster(
    src_path: &Path,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    prev_entry: Option<&CachedAuxTextureEntry>,
    total_vram_saved: &AtomicUsize,
) -> Option<AuxOutcome> {
    let max_side = 1024u32;
    let file_fp = AssetFileFingerprint::from_path(src_path);
    let fp_opt = file_fp.map(|file| AuxTextureFingerprint {
        file,
        tier_code: tier.as_code(),
        max_side,
        has_frames: false,
    });

    if out_dir.is_some() {
        if let (Some(fp), Some(cached)) = (fp_opt.as_ref(), prev_entry) {
            if &cached.fingerprint == fp
                && cached.compiled_webp_path.exists()
                && is_webp_path(&cached.compiled_webp_path)
            {
                total_vram_saved.fetch_add(cached.vram_saved_bytes, Ordering::Relaxed);
                return Some(AuxOutcome::HealthBar {
                    out_path: cached.compiled_webp_path.clone(),
                    entry: Some(cached.clone()),
                });
            }
        }
    }

    let is_astc = is_astc_path(src_path);
    if !is_astc && is_webp_path(src_path) {
        if let Some((w, h)) = read_sprite_dimensions(src_path) {
            if w.max(h) <= max_side {
                let entry = if out_dir.is_some() {
                    fp_opt.map(|fingerprint| CachedAuxTextureEntry {
                        key: "health_bar".to_string(),
                        fingerprint,
                        compiled_webp_path: src_path.to_path_buf(),
                        downscaled: false,
                        vram_saved_bytes: 0,
                    })
                } else {
                    None
                };
                return Some(AuxOutcome::HealthBar {
                    out_path: src_path.to_path_buf(),
                    entry,
                });
            }
        }
    }

    let dir = out_dir?;
    let img = load_sprite_image(src_path).ok()?;
    let orig_w = img.width().max(1);
    let orig_h = img.height().max(1);
    let orig_max = orig_w.max(orig_h);
    let (final_img, downscaled, saved) = if orig_max > max_side {
        let scale = (max_side as f32) / (orig_max as f32);
        let new_w = ((orig_w as f32) * scale).round().max(1.0) as u32;
        let new_h = ((orig_h as f32) * scale).round().max(1.0) as u32;
        let saved = (orig_w as usize * orig_h as usize * 4)
            .saturating_sub(new_w as usize * new_h as usize * 4);
        (
            img.resize_exact(new_w, new_h, FilterType::Lanczos3),
            true,
            saved,
        )
    } else {
        (img, false, 0)
    };

    let target_webp = dir.join("health_bar_frame.webp");
    save_compiled_webp(&final_img, &target_webp, WebpPixelPolicy::LosslessRgba).ok()?;
    total_vram_saved.fetch_add(saved, Ordering::Relaxed);
    let entry = fp_opt.map(|fingerprint| CachedAuxTextureEntry {
        key: "health_bar".to_string(),
        fingerprint,
        compiled_webp_path: target_webp.clone(),
        downscaled,
        vram_saved_bytes: saved,
    });
    Some(AuxOutcome::HealthBar {
        out_path: target_webp,
        entry,
    })
}
