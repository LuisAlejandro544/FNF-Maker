//! Archivo: engine/crates/pulse_core/src/lib.rs
//! Propósito: Punto de entrada del módulo núcleo `pulse_core`.
//! Expone toda la lógica independiente de la UI y del hardware:
//! - `astc_loader`: Decodificador puro en Rust de texturas comprimidas `.astc` y cargador de imágenes.
//! - `atlas_json`: Parsers y ensambladores para `spritemap1.json`, `Animation.json` y TexturePacker `.json`.
//! - `chart`: Lectura, edición y exportación completa de archivos `chart.json` (con eventos, personajes y BPM por sección).
//! - `sparrow`: Lectura de `.xml` + `.png` y armado automático de animaciones (Idle, Arriba, Abajo, Izquierda, Derecha).
//! - `stage`: Grafo de escenario horizontal, identificadores (Fondo, Player, Enemigo, Decoración), Z-order y transformaciones.
//! - `svg_skin`: Carga y rasterización de flechas en `.svg` personalizadas o por defecto libres de derechos.
//! - `project`: Estructura completa de un proyecto mod (incluyendo límite de 1 a 3 pistas de audio).
//! - `hot_compile`: Compilador en caliente paralelo con descarte de objetos invisibles, análisis inteligente de bucles en scripts y escalado adaptativo sin pérdida visible.
//! - `frame_memory`: Arena temporal por frame (`FrameBumpArena`), ventana deslizante de notas (`NoteSlidingWindow`) y caché LRU (`LruCache`).
//! - `mod_descriptors`: Lectura de descriptores `.json` y `.xml` de mods (`characters/*`, `stages/*`) con posición en escenario, cámara y offsets por animación.
//! - `script_optimizer`: Analizador inteligente de bucles pesados/infinitos en Lua, JS y TypeScript.
//! - `gfx_backend`: Enumeración de backends gráficos (`Canvas2D`, `OpenGL ES 2/3`, `Vulkan`) y capacidades detectadas.
//! - `vanilla`: Empaquetador e importador de contenedores Vanilla (`.mod`) apoyado en Zstandard (`zstd`), optimización WebP sin pérdida y verificación FNV-1a.

pub mod astc_loader;
pub mod atlas_json;
pub mod atlas_repack;
pub mod chart;
pub mod disk_cache;
pub mod frame_memory;
pub mod gfx_backend;
pub mod hot_compile;
pub mod icon_sheet;
pub mod mod_descriptors;
pub mod project;
pub mod script_optimizer;
pub mod sparrow;
pub mod splash_skin;
pub mod stage;
pub mod svg_skin;
pub mod vanilla;

pub use astc_loader::{
    WebpPixelPolicy, WebpSaveInfo, decode_astc_file_bytes, dither_image_to_rgb565_grid,
    is_astc_path, is_webp_path, load_sprite_image, quantize_rgba_with_exoquant,
    read_sprite_dimensions, save_compiled_webp, save_lossless_webp,
};
pub use atlas_json::{AnimateDocument, AnimateSpritemap, DetectedSpriteJson, bake_animate_atlas, parse_sprite_json_str};
pub use atlas_repack::{
    AtlasExtraPage, AtlasRepackResult, collect_referenced_anim_prefixes,
    optimize_and_repack_sparrow_atlas, optimize_and_repack_sparrow_atlas_for_viewport,
};
pub use chart::{
    ChartData, ChartEvent, ChartIntroUiConfig, ChartNote, ChartSection, ChartStats,
    NoteDirection, NoteSpecialKind, ParsedChartCameraAction, parse_chart_camera_event,
};
pub use gfx_backend::{GfxCapabilities, RenderBackendKind};
pub use disk_cache::{
    CacheBudgetSplit, DEFAULT_TOTAL_CACHE_QUOTA_BYTES, LruEvictionReport, MAX_CACHE_QUOTA_BYTES,
    MIN_CACHE_QUOTA_BYTES, cleanup_legacy_flat_compiled_cache, compute_cache_budget_split,
    dir_size_bytes, evict_lru_files, evict_lru_subdirs, touch_dir_last_used,
    touch_file_last_used,
};
pub use frame_memory::{ArenaSpan, FrameBumpArena, FrameVisibleNote, LruCache, NotePlayState, NoteSlidingWindow};
pub use hot_compile::{
    AssetFileFingerprint, AudioMergeFingerprint, AudioSlotFingerprint, AuxTextureFingerprint,
    CachedAudioEntry, CachedAuxTextureEntry, CachedScriptEntry, CachedTextureEntry,
    CompiledBundle, CompiledSceneData, DeviceResourceTier, EntityLifecycleWindow,
    HotCompileManifest, HotCompileReport, SCRIPT_OPTIMIZER_CACHE_VERSION, SceneLifecycleWindow,
    ScreenViewportMetrics, TextureFingerprint, TexturePixelFormat,
    compute_project_max_camera_zoom, compute_smart_texture_scale,
    compute_smart_texture_scale_for_viewport, compute_song_scenes_lifecycle,
    compute_timeline_asset_lifecycle, fnv1a_64_bytes, fnv1a_64_str, hot_compile_project,
    hot_compile_project_to_dir, hot_compile_project_to_dir_with_manifest,
    hot_compile_project_to_dir_with_manifest_viewport, hot_compile_project_to_dir_with_viewport,
    resolve_scene_target_index,
};
pub use icon_sheet::{IconSheetSliceItem, IconSheetSliceResult, slice_icon_sheet_to_dir};
pub use mod_descriptors::{
    CharacterAnimDescriptor, CharacterDescriptor, CharacterDescriptorFormat,
    DetectedModDescriptor, StageDescriptor, StagePropDescriptor, apply_character_position,
    compute_character_relative_offset, default_role_anchor, map_anim_name_to_kind,
    normalize_stage_world_pos, normalize_stage_world_pos_for_size,
    parse_character_descriptor_str, parse_mod_descriptor_str, parse_stage_descriptor_str,
    resolve_character_flip_x,
};
pub use project::{
    AudioTrackSlot, CAMERA_SCRIPT_ID, CAMERA_SCRIPT_NAME, COUNTDOWN_STEP_COUNT,
    CURRENT_DEV_API_VERSION, CountdownAssetsConfig, CountdownStepAsset, DevApiSpec,
    DialogueBubbleAnim, DialogueBubbleAsset, DialogueConfig, DialogueLine, DialoguePortraitAnim,
    DialoguePortraitAsset, DialogueSide, LEGACY_DEV_API_VERSION, MAX_AUDIO_TRACKS,
    MobileControlMode, ModProject, ProjectVideoClip, ProjectVideosConfig, STAGE_EVENTS_SCRIPT_ID,
    STAGE_EVENTS_SCRIPT_NAME, ScriptAsset, ScriptLanguage, UI_BLACKOUT_SCRIPT_ID,
    UI_BLACKOUT_SCRIPT_NAME, VideoLayer, VideoSlotConfig, countdown_step_label, current_epoch_ms,
    dev_api_label, dev_api_spec, export_psych_dialogue_json, humanize_speaker_name,
    migrate_project_to_dev_api, normalize_dialogue_box_state, parse_camera_config_from_lua,
    parse_countdown_sparrow_xml, parse_dialogue_bubble_str, parse_dialogue_portrait_str,
    parse_dialogue_str, render_camera_lua_script, resolve_portrait_frames_by_prefix,
    sanitize_dialogue_portrait_id,
};
pub use script_optimizer::{ScriptBatchReport, ScriptLoopOptResult, optimize_scripts_for_hot_compile, optimize_single_script};
pub use sparrow::{AnimSet, CharacterAnimKind, SparrowAtlas, SparrowFrame};
pub use splash_skin::{
    NoteSplashConfig, SplashAnimVariant, build_note_splash_from_atlas,
    detect_splash_sheet_grayscale, parse_and_build_note_splash,
    parse_and_build_note_splash_with_sheet,
};
pub use stage::{
    CameraFollowMode, CameraTargetKind, EntityRole, StageCameraConfig, StageCameraSlot,
    StageEntity, StageScene, default_camera_slots, parse_vignette_color_argb,
};
pub use svg_skin::{
    ArrowSkinSet, RasterizedArrow, argb_u32_to_rgb, default_arrow_svg_bundle,
    default_health_bar_fill_insets, default_hurt_arrow_x_svg, default_receptor_svg_bundle,
    desaturate_to_neutral_receptor, detect_health_bar_fill_insets, format_rgb_hex,
    import_arrow_sparrow_atlas, parse_color_to_rgb, rasterize_arrow_skin, rgb_to_argb_u32,
};
pub use vanilla::{
    VANILLA_FILE_EXTENSION, VANILLA_FORMAT_VERSION, VANILLA_HEADER_BYTES, VANILLA_MAGIC,
    VanillaEntry, VanillaEntryCodec, VanillaExportReport, VanillaImportResult, VanillaManifest,
    classify_vanilla_entry_codec, export_project_vanilla_mod, import_project_vanilla_mod,
    inspect_vanilla_mod, validate_vanilla_rel_path,
};
