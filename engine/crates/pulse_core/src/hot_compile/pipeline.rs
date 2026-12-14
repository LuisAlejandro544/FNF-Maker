//! Archivo: engine/crates/pulse_core/src/hot_compile/pipeline.rs
//! Propósito: Orquestador de la tubería paralela de compilación en caliente (`hot_compile_project*`),
//! delegando la caché de scripts (`script_cache`), la compilación de texturas (`entity_compile`),
//! auxiliares (`aux_textures`) y rasterizado de flechas SVG.

use super::analysis::{
    EntityLifecycleWindow, SceneLifecycleWindow, collect_script_referenced_ids,
    compute_project_max_camera_zoom, compute_song_scenes_lifecycle,
    compute_timeline_asset_lifecycle, is_permanently_invisible,
};
use super::aux_textures::compile_countdown_icons_and_hud_with_manifest_progress;
use super::entity_compile::{
    CompileCounters, CompiledTexOutcome, EntityCompileContext, cleanup_orphan_compiled_assets,
};
use super::fingerprints::{
    DeviceResourceTier, ScreenViewportMetrics, TextureFingerprint, fnv1a_64_bytes, fnv1a_64_str,
};
use super::manifest::{
    CachedTextureEntry, CompiledBundle, HotCompileManifest, HotCompileReport,
    MANIFEST_SCHEMA_VERSION, TexturePixelFormat,
};
use super::script_cache::optimize_scripts_with_manifest;
use crate::astc_loader::read_sprite_dimensions;
use crate::atlas_repack::collect_referenced_anim_prefixes;
use crate::project::ModProject;
use crate::sparrow::SparrowAtlas;
use crate::stage::StageEntity;
use crate::svg_skin::rasterize_arrow_skin;
use rayon::prelude::*;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::atomic::Ordering;
use std::time::Instant;

#[derive(Debug, Clone, PartialEq, Eq, Hash)]
struct SceneEntityDedupKey {
    fingerprint: TextureFingerprint,
    atlas_sig: u64,
}

#[derive(Clone)]
struct SharedCompiledAsset {
    path: Option<PathBuf>,
    extra_paths: Vec<PathBuf>,
    pixel_format: TexturePixelFormat,
    passthrough_path: Option<PathBuf>,
    repacked_atlas: Option<SparrowAtlas>,
    cached_entry: Option<CachedTextureEntry>,
}

fn compute_atlas_binding_signature(entity: &StageEntity) -> u64 {
    let Some(atlas) = entity.atlas.as_ref() else {
        return 0;
    };
    let mut hash = 0xcbf2_9ce4_8422_2325_u64;
    let mut feed = |bytes: &[u8]| {
        hash ^= fnv1a_64_bytes(bytes);
        hash = hash.wrapping_mul(0x0000_0100_0000_01B3);
    };
    let mut binding_pairs: Vec<(u8, &str)> = atlas
        .bindings
        .iter()
        .map(|(k, v)| (*k as u8, v.as_str()))
        .collect();
    binding_pairs.sort_by_key(|p| p.0);
    for (k, pref) in binding_pairs {
        feed(&[k]);
        feed(pref.as_bytes());
    }
    let mut anim_names: Vec<&str> = atlas.animations.keys().map(|s| s.as_str()).collect();
    anim_names.sort_unstable();
    for name in anim_names {
        feed(name.as_bytes());
    }
    hash
}

fn compute_dedup_key_for_entity(
    entity: &StageEntity,
    tier: DeviceResourceTier,
    referenced_anim_prefixes: &HashSet<String>,
    norm_viewport: ScreenViewportMetrics,
    max_camera_zoom: f32,
) -> Option<SceneEntityDedupKey> {
    let path = entity.image_path.as_ref()?;
    let fp = TextureFingerprint::compute_with_context(
        entity,
        path,
        tier,
        Some(referenced_anim_prefixes),
        norm_viewport,
        max_camera_zoom,
    )?;
    Some(SceneEntityDedupKey {
        fingerprint: fp,
        atlas_sig: compute_atlas_binding_signature(entity),
    })
}

fn estimate_compiled_scene_ram_kb(
    entities: &[StageEntity],
    compiled_texture_pages: &HashMap<String, Vec<PathBuf>>,
    texture_pixel_formats: &HashMap<String, TexturePixelFormat>,
) -> usize {
    let mut total_bytes: usize = 0;
    for ent in entities {
        let bpp = match texture_pixel_formats.get(&ent.id) {
            Some(TexturePixelFormat::Rgb565) => 2usize,
            _ => 4usize,
        };
        let mut ent_bytes = 0usize;
        if let Some(pages) = compiled_texture_pages.get(&ent.id) {
            for p in pages {
                if let Some((w, h)) = read_sprite_dimensions(p) {
                    ent_bytes = ent_bytes.saturating_add((w as usize).saturating_mul(h as usize).saturating_mul(bpp));
                }
            }
        }
        if ent_bytes == 0 {
            let w = ent.width.max(64.0).min(4096.0) as usize;
            let h = ent.height.max(64.0).min(4096.0) as usize;
            ent_bytes = w.saturating_mul(h).saturating_mul(bpp);
        }
        total_bytes = total_bytes.saturating_add(ent_bytes);
    }
    (total_bytes / 1024).max(1)
}

/// Ejecuta la compilación en caliente de todos los recursos y scripts del proyecto en paralelo usando `rayon`.
pub fn hot_compile_project<F>(
    project: &ModProject,
    tier: DeviceResourceTier,
    on_progress: F,
) -> CompiledBundle
where
    F: Fn(f32, &str) + Send + Sync,
{
    hot_compile_project_to_dir(project, tier, None, on_progress)
}

/// Compila en caliente hacia `out_dir` administrando su propio `manifest.json` en disco.
pub fn hot_compile_project_to_dir<F>(
    project: &ModProject,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    on_progress: F,
) -> CompiledBundle
where
    F: Fn(f32, &str) + Send + Sync,
{
    hot_compile_project_to_dir_with_viewport(
        project,
        tier,
        ScreenViewportMetrics::default(),
        out_dir,
        on_progress,
    )
}

/// Compila en caliente hacia `out_dir` usando la resolución real de pantalla (`ScreenViewportMetrics`).
pub fn hot_compile_project_to_dir_with_viewport<F>(
    project: &ModProject,
    tier: DeviceResourceTier,
    viewport: ScreenViewportMetrics,
    out_dir: Option<&Path>,
    on_progress: F,
) -> CompiledBundle
where
    F: Fn(f32, &str) + Send + Sync,
{
    let mut manifest = out_dir
        .map(|d| HotCompileManifest::load_or_default(d, &project.id))
        .unwrap_or_else(|| HotCompileManifest {
            project_id: project.id.clone(),
            ..Default::default()
        });
    let bundle = hot_compile_project_to_dir_with_manifest_viewport(
        project,
        tier,
        viewport,
        out_dir,
        &mut manifest,
        on_progress,
    );
    if let Some(dir) = out_dir {
        let _ = manifest.save_to_dir(dir);
    }
    bundle
}

/// Compila en caliente permitiendo compartir un `HotCompileManifest` externo (compatibilidad 1280x720).
pub fn hot_compile_project_to_dir_with_manifest<F>(
    project: &ModProject,
    tier: DeviceResourceTier,
    out_dir: Option<&Path>,
    manifest: &mut HotCompileManifest,
    on_progress: F,
) -> CompiledBundle
where
    F: Fn(f32, &str) + Send + Sync,
{
    hot_compile_project_to_dir_with_manifest_viewport(
        project,
        tier,
        ScreenViewportMetrics::default(),
        out_dir,
        manifest,
        on_progress,
    )
}

/// Compila en caliente permitiendo compartir un `HotCompileManifest` externo y la resolución física
/// real de la pantalla para pre-escalado inteligente (`Lanczos3`) ajustado al zoom máximo.
pub fn hot_compile_project_to_dir_with_manifest_viewport<F>(
    project: &ModProject,
    tier: DeviceResourceTier,
    viewport: ScreenViewportMetrics,
    out_dir: Option<&Path>,
    manifest: &mut HotCompileManifest,
    on_progress: F,
) -> CompiledBundle
where
    F: Fn(f32, &str) + Send + Sync,
{
    let started = Instant::now();
    manifest.manifest_version = MANIFEST_SCHEMA_VERSION;
    manifest.project_id = project.id.clone();
    let norm_viewport = viewport.normalized();
    let max_camera_zoom = compute_project_max_camera_zoom(project);
    let viewport_scale = norm_viewport.virtual_to_pixel_scale(
        project.stage.virtual_width,
        project.stage.virtual_height,
    );

    on_progress(0.06, "Revisando eventos y efectos del mod...");
    let (optimized_scripts, discarded_heavy_loops, neutralized_unbounded_loops) =
        optimize_scripts_with_manifest(&project.scripts, manifest);

    on_progress(0.12, "Organizando apariciones y sub-escenas...");

    let timeline_windows: Vec<EntityLifecycleWindow> = compute_timeline_asset_lifecycle(project);
    let mut scene_timeline_windows: Vec<SceneLifecycleWindow> =
        compute_song_scenes_lifecycle(project);
    let scheduled_preload_entities = timeline_windows
        .iter()
        .filter(|w| w.preload_at_ms.is_some())
        .count();
    let scheduled_retire_entities = timeline_windows
        .iter()
        .filter(|w| w.retire_after_ms.is_some())
        .count();

    let script_refs = collect_script_referenced_ids(project);
    let scenes = project.active_song_scenes();
    let initial_scene_idx = project
        .active_scene_index()
        .min(scenes.len().saturating_sub(1));

    let mut prepared_scenes: Vec<(
        usize,
        String,
        String,
        crate::stage::StageScene,
        Vec<crate::stage::StageEntity>,
    )> = Vec::with_capacity(scenes.len());
    let mut discarded = Vec::new();
    let mut all_anim_entities = Vec::new();
    let mut total_entities_all_scenes = 0usize;

    for (scene_idx, scene_item) in scenes.iter().enumerate() {
        let mut active_ents = Vec::new();
        for entity in &scene_item.stage.entities {
            if is_permanently_invisible(
                entity,
                &script_refs,
                scene_item.stage.virtual_width,
                scene_item.stage.virtual_height,
            ) {
                if scene_idx == initial_scene_idx {
                    discarded.push(entity.display_name.clone());
                }
            } else {
                active_ents.push(entity.clone());
            }
        }
        active_ents.sort_by_key(|e| e.z_index);
        total_entities_all_scenes += active_ents.len();
        all_anim_entities.extend(active_ents.iter().cloned());
        prepared_scenes.push((
            scene_idx,
            scene_item.id.clone(),
            scene_item.name.clone(),
            scene_item.stage.clone(),
            active_ents,
        ));
    }

    if let Some(dir) = out_dir {
        let _ = std::fs::create_dir_all(dir);
    }

    on_progress(0.20, "Preparando personajes, fondos y escenas...");

    let referenced_anim_prefixes =
        collect_referenced_anim_prefixes(&all_anim_entities, &project.scripts, &project.chart);

    let counters = CompileCounters::default();
    let ctx = EntityCompileContext {
        tier,
        norm_viewport,
        viewport_scale,
        max_camera_zoom,
        virtual_width: project.stage.virtual_width,
        virtual_height: project.stage.virtual_height,
        out_dir,
        prev_textures: &manifest.textures,
        referenced_anim_prefixes: &referenced_anim_prefixes,
        total_entities: total_entities_all_scenes.max(1),
        counters: &counters,
        on_progress: &on_progress,
    };

    let mut textures = HashMap::new();
    let mut next_cached_textures = HashMap::new();
    let mut repacked_entity_ids: Vec<String> = Vec::new();
    let mut compiled_scenes = Vec::with_capacity(prepared_scenes.len());
    let mut shared_scene_assets: HashMap<SceneEntityDedupKey, SharedCompiledAsset> = HashMap::new();
    let mut shared_scene_textures_reused: usize = 0;

    for (scene_idx, scene_id, scene_name, stage_clone, mut scene_entities) in prepared_scenes {
        let scene_hash = (fnv1a_64_str(&scene_id) & 0xffff_ffff) as u32;

        let mut compiled_texture_paths = HashMap::new();
        let mut compiled_texture_pages: HashMap<String, Vec<PathBuf>> = HashMap::new();
        let mut texture_pixel_formats: HashMap<String, TexturePixelFormat> = HashMap::new();
        let mut passthrough_paths = HashMap::new();
        let mut repacked_atlases_map: HashMap<String, SparrowAtlas> = HashMap::new();

        let mut pending_compile: Vec<(&StageEntity, String, Option<SceneEntityDedupKey>)> =
            Vec::new();
        let mut pending_in_scene: HashMap<SceneEntityDedupKey, Vec<(String, String)>> =
            HashMap::new();

        for entity in &scene_entities {
            let cache_key = if scene_idx == 0 {
                entity.id.clone()
            } else {
                format!("sc_{:08x}__{}", scene_hash, entity.id)
            };
            let dedup_key = compute_dedup_key_for_entity(
                entity,
                tier,
                &referenced_anim_prefixes,
                norm_viewport,
                max_camera_zoom,
            );
            if let Some(dk) = dedup_key.as_ref() {
                if let Some(shared) = shared_scene_assets.get(dk) {
                    if let Some(main_path) = shared.path.as_ref() {
                        let mut pages = Vec::with_capacity(1 + shared.extra_paths.len());
                        pages.push(main_path.clone());
                        pages.extend(shared.extra_paths.iter().cloned());
                        compiled_texture_paths.insert(entity.id.clone(), main_path.clone());
                        compiled_texture_pages.insert(entity.id.clone(), pages);
                    }
                    texture_pixel_formats.insert(entity.id.clone(), shared.pixel_format);
                    if let Some(pp) = shared.passthrough_path.as_ref() {
                        passthrough_paths.insert(entity.id.clone(), pp.clone());
                    }
                    if let Some(atlas) = shared.repacked_atlas.as_ref() {
                        repacked_atlases_map.insert(entity.id.clone(), atlas.clone());
                        if !repacked_entity_ids.contains(&entity.id) {
                            repacked_entity_ids.push(entity.id.clone());
                        }
                    }
                    if let Some(mut cloned_entry) = shared.cached_entry.clone() {
                        cloned_entry.entity_id = cache_key.clone();
                        next_cached_textures.insert(cache_key, cloned_entry);
                    }
                    shared_scene_textures_reused += 1;
                    let completed = counters.done.fetch_add(1, Ordering::Relaxed) + 1;
                    let pct = 0.20 + 0.40 * ((completed as f32) / (ctx.total_entities as f32));
                    on_progress(
                        pct,
                        &format!(
                            "Textura compartida reutilizada ({}/{})",
                            completed, ctx.total_entities
                        ),
                    );
                    continue;
                }
                if let Some(dup_waiters) = pending_in_scene.get_mut(dk) {
                    dup_waiters.push((entity.id.clone(), cache_key));
                    continue;
                }
                pending_in_scene.insert(dk.clone(), Vec::new());
            }
            pending_compile.push((entity, cache_key, dedup_key));
        }

        let mut dedup_by_cache_key: HashMap<String, SceneEntityDedupKey> = HashMap::new();
        for (_, ck, dk) in &pending_compile {
            if let Some(key) = dk {
                dedup_by_cache_key.insert(ck.clone(), key.clone());
            }
        }

        let outcomes: Vec<CompiledTexOutcome> = pending_compile
            .par_iter()
            .filter_map(|(entity, cache_key, _)| {
                super::entity_compile::compile_single_entity_texture_with_key(
                    entity,
                    cache_key,
                    &ctx,
                )
            })
            .collect();

        for item in outcomes {
            let (outcome_ck, shared_record) = match item {
                CompiledTexOutcome::CacheHit {
                    cache_key,
                    entity_id,
                    entry,
                } => {
                    let mut pages = Vec::with_capacity(1 + entry.extra_page_paths.len());
                    pages.push(entry.compiled_webp_path.clone());
                    pages.extend(entry.extra_page_paths.iter().cloned());
                    compiled_texture_paths.insert(entity_id.clone(), entry.compiled_webp_path.clone());
                    compiled_texture_pages.insert(entity_id.clone(), pages);
                    texture_pixel_formats.insert(entity_id.clone(), entry.pixel_format);
                    let mut pass_path = None;
                    if let Some(dir) = out_dir {
                        if !entry.compiled_webp_path.starts_with(dir) {
                            passthrough_paths.insert(entity_id.clone(), entry.compiled_webp_path.clone());
                            pass_path = Some(entry.compiled_webp_path.clone());
                        }
                    }
                    let mut repacked_opt = None;
                    if entry.atlas_repacked {
                        if let Some(atlas) = entry.repacked_atlas.clone() {
                            repacked_atlases_map.insert(entity_id.clone(), atlas.clone());
                            if !repacked_entity_ids.contains(&entity_id) {
                                repacked_entity_ids.push(entity_id.clone());
                            }
                            repacked_opt = Some(atlas);
                        }
                    }
                    let shared_rec = SharedCompiledAsset {
                        path: Some(entry.compiled_webp_path.clone()),
                        extra_paths: entry.extra_page_paths.clone(),
                        pixel_format: entry.pixel_format,
                        passthrough_path: pass_path,
                        repacked_atlas: repacked_opt,
                        cached_entry: Some(entry.clone()),
                    };
                    next_cached_textures.insert(cache_key.clone(), entry);
                    (Some(cache_key), Some(shared_rec))
                }
                CompiledTexOutcome::DiskWebp {
                    cache_key,
                    entity_id,
                    entry,
                    path,
                    extra_paths,
                    pixel_format,
                    repacked_atlas,
                } => {
                    let mut pages = Vec::with_capacity(1 + extra_paths.len());
                    pages.push(path.clone());
                    pages.extend(extra_paths.iter().cloned());
                    compiled_texture_paths.insert(entity_id.clone(), path.clone());
                    compiled_texture_pages.insert(entity_id.clone(), pages);
                    texture_pixel_formats.insert(entity_id.clone(), pixel_format);
                    if let Some(atlas) = repacked_atlas.as_ref() {
                        repacked_atlases_map.insert(entity_id.clone(), atlas.clone());
                        if !repacked_entity_ids.contains(&entity_id) {
                            repacked_entity_ids.push(entity_id.clone());
                        }
                    }
                    let shared_rec = SharedCompiledAsset {
                        path: Some(path),
                        extra_paths,
                        pixel_format,
                        passthrough_path: None,
                        repacked_atlas,
                        cached_entry: entry.clone(),
                    };
                    if let Some(e) = entry {
                        next_cached_textures.insert(cache_key.clone(), e);
                    }
                    (Some(cache_key), Some(shared_rec))
                }
                CompiledTexOutcome::InMemory {
                    entity_id,
                    texture,
                    pixel_format,
                    repacked_atlas,
                } => {
                    texture_pixel_formats.insert(entity_id.clone(), pixel_format);
                    if let Some(atlas) = repacked_atlas {
                        repacked_atlases_map.insert(entity_id.clone(), atlas);
                        if !repacked_entity_ids.contains(&entity_id) {
                            repacked_entity_ids.push(entity_id.clone());
                        }
                    }
                    textures.insert(entity_id, texture);
                    (None, None)
                }
                CompiledTexOutcome::PassThrough {
                    cache_key,
                    entity_id,
                    path,
                    entry,
                } => {
                    compiled_texture_paths.insert(entity_id.clone(), path.clone());
                    compiled_texture_pages.insert(entity_id.clone(), vec![path.clone()]);
                    texture_pixel_formats.insert(entity_id.clone(), TexturePixelFormat::Argb8888);
                    passthrough_paths.insert(entity_id, path.clone());
                    let shared_rec = SharedCompiledAsset {
                        path: Some(path.clone()),
                        extra_paths: Vec::new(),
                        pixel_format: TexturePixelFormat::Argb8888,
                        passthrough_path: Some(path),
                        repacked_atlas: None,
                        cached_entry: entry.clone(),
                    };
                    if let Some(e) = entry {
                        next_cached_textures.insert(cache_key.clone(), e);
                    }
                    (Some(cache_key), Some(shared_rec))
                }
            };

            if let (Some(ck), Some(shared)) = (outcome_ck, shared_record) {
                if let Some(dk) = dedup_by_cache_key.remove(&ck) {
                    if let Some(waiters) = pending_in_scene.remove(&dk) {
                        for (dup_entity_id, dup_ck) in waiters {
                            if let Some(main_path) = shared.path.as_ref() {
                                let mut pages = Vec::with_capacity(1 + shared.extra_paths.len());
                                pages.push(main_path.clone());
                                pages.extend(shared.extra_paths.iter().cloned());
                                compiled_texture_paths.insert(dup_entity_id.clone(), main_path.clone());
                                compiled_texture_pages.insert(dup_entity_id.clone(), pages);
                            }
                            texture_pixel_formats.insert(dup_entity_id.clone(), shared.pixel_format);
                            if let Some(pp) = shared.passthrough_path.as_ref() {
                                passthrough_paths.insert(dup_entity_id.clone(), pp.clone());
                            }
                            if let Some(atlas) = shared.repacked_atlas.as_ref() {
                                repacked_atlases_map.insert(dup_entity_id.clone(), atlas.clone());
                                if !repacked_entity_ids.contains(&dup_entity_id) {
                                    repacked_entity_ids.push(dup_entity_id.clone());
                                }
                            }
                            if let Some(mut cloned_entry) = shared.cached_entry.clone() {
                                cloned_entry.entity_id = dup_ck.clone();
                                next_cached_textures.insert(dup_ck, cloned_entry);
                            }
                            shared_scene_textures_reused += 1;
                            let _ = counters.done.fetch_add(1, Ordering::Relaxed);
                        }
                    }
                    shared_scene_assets.insert(dk, shared);
                }
            }
        }

        for ent in &mut scene_entities {
            if let Some(repacked) = repacked_atlases_map.remove(&ent.id) {
                ent.atlas = Some(repacked);
            }
        }

        let estimated_ram_kb = estimate_compiled_scene_ram_kb(
            &scene_entities,
            &compiled_texture_pages,
            &texture_pixel_formats,
        );
        if let Some(win) = scene_timeline_windows.get_mut(scene_idx) {
            win.estimated_ram_kb = estimated_ram_kb;
        }

        compiled_scenes.push(super::manifest::CompiledSceneData {
            id: scene_id,
            name: scene_name,
            stage: stage_clone,
            active_entities: scene_entities,
            compiled_texture_paths,
            compiled_texture_pages,
            texture_pixel_formats,
            passthrough_paths,
            compiled_icon_normal_paths: HashMap::new(),
            compiled_icon_losing_paths: HashMap::new(),
            compiled_icon_winning_paths: HashMap::new(),
            estimated_ram_kb,
        });
    }

    on_progress(0.60, "Optimizando cuenta regresiva, íconos y splashes...");
    let scene0_entities = compiled_scenes
        .first()
        .map(|s| s.active_entities.clone())
        .unwrap_or_default();
    let mut aux_result = compile_countdown_icons_and_hud_with_manifest_progress(
        project,
        &scene0_entities,
        tier,
        out_dir,
        &manifest.countdown,
        &manifest.icons,
        manifest.splash.as_ref(),
        manifest.health_bar.as_ref(),
        |done, total| {
            let pct = 0.60 + 0.07 * ((done as f32) / (total.max(1) as f32));
            on_progress(
                pct,
                &format!("Optimizando recursos HUD y splashes ({}/{})...", done, total),
            );
        },
    );
    counters
        .vram_saved_bytes
        .fetch_add(aux_result.vram_saved_bytes, Ordering::Relaxed);

    if let Some(sc0) = compiled_scenes.first_mut() {
        sc0.compiled_icon_normal_paths = aux_result.icon_normal_paths.clone();
        sc0.compiled_icon_losing_paths = aux_result.icon_losing_paths.clone();
        sc0.compiled_icon_winning_paths = aux_result.icon_winning_paths.clone();
    }

    for sc in compiled_scenes.iter_mut().skip(1) {
        let prefix = format!(
            "sc_{:08x}",
            (fnv1a_64_str(&sc.id) & 0xffff_ffff) as u32
        );
        let extra_icons = super::aux_textures::compile_scene_icons_with_manifest(
            &sc.active_entities,
            &prefix,
            tier,
            out_dir,
            &manifest.icons,
        );
        counters
            .vram_saved_bytes
            .fetch_add(extra_icons.vram_saved_bytes, Ordering::Relaxed);
        aux_result.compiled_icon_count += extra_icons.compiled_icon_count;
        aux_result
            .next_cached_icons
            .extend(extra_icons.next_cached_icons);
        sc.compiled_icon_normal_paths = extra_icons.icon_normal_paths;
        sc.compiled_icon_losing_paths = extra_icons.icon_losing_paths;
        sc.compiled_icon_winning_paths = extra_icons.icon_winning_paths;
    }

    if let Some(dir) = out_dir {
        cleanup_orphan_compiled_assets(dir, manifest, &next_cached_textures, &aux_result);
    }
    manifest.textures = next_cached_textures;
    manifest.countdown = aux_result.next_cached_countdown;
    manifest.icons = aux_result.next_cached_icons;
    manifest.splash = aux_result.next_cached_splash;
    manifest.health_bar = aux_result.next_cached_health_bar;

    on_progress(0.68, "Preparando estilo de flechas...");
    let arrow_textures = rasterize_arrow_skin(&project.arrow_skin).unwrap_or_default();

    on_progress(0.72, "Imágenes y escenario preparados");

    let initial_scene = compiled_scenes.get(initial_scene_idx);
    let active_entities = initial_scene
        .map(|s| s.active_entities.clone())
        .unwrap_or_default();
    let compiled_texture_paths = initial_scene
        .map(|s| s.compiled_texture_paths.clone())
        .unwrap_or_default();
    let compiled_texture_pages = initial_scene
        .map(|s| s.compiled_texture_pages.clone())
        .unwrap_or_default();
    let texture_pixel_formats = initial_scene
        .map(|s| s.texture_pixel_formats.clone())
        .unwrap_or_default();
    let passthrough_paths = initial_scene
        .map(|s| s.passthrough_paths.clone())
        .unwrap_or_default();
    let compiled_icon_normal_paths = initial_scene
        .map(|s| s.compiled_icon_normal_paths.clone())
        .unwrap_or_default();
    let compiled_icon_losing_paths = initial_scene
        .map(|s| s.compiled_icon_losing_paths.clone())
        .unwrap_or_default();
    let compiled_icon_winning_paths = initial_scene
        .map(|s| s.compiled_icon_winning_paths.clone())
        .unwrap_or_default();

    let preloaded_subscenes = scene_timeline_windows
        .iter()
        .filter(|w| w.preload_at_ms.is_some())
        .count();
    let repacked_atlases = repacked_entity_ids.len();
    let report = HotCompileReport {
        elapsed_ms: started.elapsed().as_millis() as u64,
        kept_entities: active_entities.len(),
        discarded_invisible_entities: discarded,
        downscaled_textures: counters.downscaled.load(Ordering::Relaxed),
        skipped_optimal_textures: counters.skipped_optimal.load(Ordering::Relaxed),
        cached_textures_reused: counters.cached_reused.load(Ordering::Relaxed),
        webp_encoded_textures: counters.webp_encoded.load(Ordering::Relaxed),
        discarded_heavy_loops,
        neutralized_unbounded_loops,
        estimated_vram_saved_kb: counters.vram_saved_bytes.load(Ordering::Relaxed) / 1024,
        dead_frames_removed: counters.dead_frames.load(Ordering::Relaxed),
        duplicate_frames_merged: counters.dup_frames.load(Ordering::Relaxed),
        trimmed_frames: counters.trimmed_frames.load(Ordering::Relaxed),
        pruned_unused_anims: counters.pruned_anims.load(Ordering::Relaxed),
        repacked_atlases,
        repacked_entity_ids,
        rgb565_textures: counters.rgb565_textures.load(Ordering::Relaxed),
        quantized_textures: counters.quantized_textures.load(Ordering::Relaxed),
        split_atlas_pages_total: counters.split_atlas_pages_total.load(Ordering::Relaxed),
        scheduled_preload_entities,
        scheduled_retire_entities,
        preloaded_subscenes,
        shared_scene_textures_reused,
        compiled_countdown_count: aux_result.compiled_countdown_count,
        compiled_icon_count: aux_result.compiled_icon_count,
        merged_audio_tracks: 0,
        compiled_audio_path: None,
        estimated_audio_ram_saved_kb: 0,
        cached_audio_reused: false,
        precompiled_scripts: 0,
        cached_scripts_reused: 0,
        script_precompile_errors: Vec::new(),
    };

    CompiledBundle {
        active_entities,
        textures,
        compiled_texture_paths,
        compiled_texture_pages,
        texture_pixel_formats,
        passthrough_paths,
        compiled_countdown_paths: aux_result.countdown_paths,
        compiled_icon_normal_paths,
        compiled_icon_losing_paths,
        compiled_icon_winning_paths,
        compiled_splash_path: aux_result.splash_path,
        compiled_health_bar_path: aux_result.health_bar_path,
        compiled_scenes,
        active_scene_index: initial_scene_idx,
        timeline_windows,
        scene_timeline_windows,
        optimized_scripts,
        arrow_textures,
        report,
    }
}
