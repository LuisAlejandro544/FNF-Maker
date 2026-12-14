//! Archivo: engine/crates/pulse_android/src/session/dto.rs
//! Propósito: Modelos de transferencia JSON (`serde::Serialize` camelCase) compartidos entre
//! Rust y Kotlin Compose, junto con la construcción de `ProjectSnapshotJson` y respuestas estándar.

use super::{EngineSession, anim_kind_key, control_mode_to_key, lang_to_key, role_to_key};
use pulse_audio::AudioAdaptationReport;
use pulse_core::frame_memory::{FrameBumpArena, FrameVisibleNote, NoteSlidingWindow};
use pulse_core::hot_compile::{CompiledBundle, EntityLifecycleWindow, SceneLifecycleWindow};
use pulse_core::project::{
    COUNTDOWN_STEP_COUNT, CURRENT_DEV_API_VERSION, MAX_AUDIO_TRACKS, countdown_step_label,
    dev_api_label, resolve_portrait_frames_by_prefix,
};
use pulse_core::sparrow::{CharacterAnimKind, SparrowFrame};
use pulse_core::NoteSpecialKind;
use pulse_scripting::ModScriptRuntime;
use serde::Serialize;
use std::collections::{HashMap, HashSet, VecDeque};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionResultJson<T: Serialize> {
    pub ok: bool,
    pub message: String,
    pub data: Option<T>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ProjectSummaryJson {
    pub id: String,
    pub name: String,
    pub author: String,
    pub chart_title: String,
    pub bpm: f64,
    pub note_count: usize,
    pub track_count: usize,
    pub song_count: usize,
    pub entity_count: usize,
    pub script_count: usize,
    pub dev_api_version: u32,
    pub current_dev_api_version: u32,
    pub updated_at_ms: u64,
    pub is_active: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SongSceneSummaryJson {
    pub index: usize,
    pub id: String,
    pub name: String,
    pub entity_count: usize,
    pub is_active: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WeekSongSummaryJson {
    pub index: usize,
    pub id: String,
    pub title: String,
    pub bpm: f64,
    pub speed: f64,
    pub note_count: usize,
    pub track_count: usize,
    pub scene_count: usize,
    pub active_scene_index: usize,
    pub duration_ms: f64,
    pub is_active: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StageCameraSlotSnapshotJson {
    pub index: usize,
    pub name: String,
    pub target_kind: String,
    pub target_entity_id: Option<String>,
    pub x: f32,
    pub y: f32,
    pub zoom: f32,
    pub smooth_speed: f32,
    pub pan_strength: f32,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StageCameraSnapshotJson {
    pub enabled: bool,
    pub base_x: f32,
    pub base_y: f32,
    pub base_zoom: f32,
    pub follow_mode: String,
    pub follow_interval_beats: u32,
    pub smooth_speed: f32,
    pub pan_strength: f32,
    pub active_camera_index: usize,
    pub clamp_to_background: bool,
    pub vignette_enabled: bool,
    pub vignette_color: String,
    pub vignette_alpha: f32,
    pub vignette_width: f32,
    pub vignette_pulse: f32,
    pub vignette_over_hud: bool,
    pub cameras: Vec<StageCameraSlotSnapshotJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NoteSplashVariantJson {
    pub name: String,
    pub prefix: String,
    pub fps: f32,
    pub offset_x: f32,
    pub offset_y: f32,
    pub frames: Vec<SparrowFrameJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NoteSplashSnapshotJson {
    pub enabled: bool,
    pub has_custom_atlas: bool,
    pub skin_name: String,
    pub format_label: String,
    pub image_path: Option<String>,
    pub raw_image_path: Option<String>,
    pub xml_name: Option<String>,
    pub config_name: Option<String>,
    pub fps: f32,
    pub scale: f32,
    pub alpha: f32,
    pub offset_x: f32,
    pub offset_y: f32,
    pub tint_by_lane: bool,
    pub antialiasing: bool,
    pub total_variants: usize,
    pub total_frames: usize,
    pub lane_variants: [Vec<NoteSplashVariantJson>; 4],
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HealthBarConfigSnapshotJson {
    pub has_custom_frame: bool,
    pub is_raster: bool,
    pub custom_frame_path: Option<String>,
    pub custom_frame_name: Option<String>,
    pub fill_insets: [f32; 4],
    pub opponent_color_hex: String,
    pub player_color_hex: String,
    pub opponent_override_hex: Option<String>,
    pub player_override_hex: Option<String>,
    pub opponent_entity_color_hex: Option<String>,
    pub player_entity_color_hex: Option<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ProjectSnapshotJson {
    pub id: String,
    pub name: String,
    pub author: String,
    pub week_name: String,
    pub active_song_index: usize,
    pub active_scene_index: usize,
    pub songs: Vec<WeekSongSummaryJson>,
    pub scenes: Vec<SongSceneSummaryJson>,
    pub dev_api_version: u32,
    pub current_dev_api_version: u32,
    pub dev_api_label: String,
    pub downscroll: bool,
    pub control_mode: String,
    pub audio_offset_ms: f64,
    pub auto_audio_offset_ms: f64,
    pub chart: ChartSnapshotJson,
    pub audio_tracks: Vec<AudioTrackSnapshotJson>,
    pub stage_camera: StageCameraSnapshotJson,
    pub stage_entities: Vec<StageEntitySnapshotJson>,
    pub scripts: Vec<ScriptSnapshotJson>,
    pub arrow_skin_name: String,
    pub custom_arrow_paths: HashMap<String, String>,
    pub has_custom_png_arrow_skin: bool,
    pub health_bar_svg_path: Option<String>,
    pub health_bar: HealthBarConfigSnapshotJson,
    pub note_splash: NoteSplashSnapshotJson,
    pub preferred_render_backend: String,
    pub audio_adapt_enabled: bool,
    pub countdown_slots: Vec<CountdownStepSnapshotJson>,
    pub dialogue: DialogueConfigSnapshotJson,
    pub videos: ProjectVideosSnapshotJson,
    pub last_compile_report: Option<CompileReportJson>,
    pub last_audio_adapt_report: Option<AudioAdaptationReport>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoSlotSnapshotJson {
    pub enabled: bool,
    pub file_path: Option<String>,
    pub file_name: Option<String>,
    pub skip_allowed: bool,
    pub mute_audio: bool,
    pub volume: f32,
    pub fit_16_9: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoClipSnapshotJson {
    pub id: String,
    pub name: String,
    pub file_path: Option<String>,
    pub file_name: Option<String>,
    pub default_layer: String,
    pub default_pause_song: bool,
    pub default_mute_audio: bool,
    pub default_loop: bool,
    pub skip_allowed: bool,
    pub volume: f32,
    pub fit_16_9: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ProjectVideosSnapshotJson {
    pub intro: VideoSlotSnapshotJson,
    pub outro: VideoSlotSnapshotJson,
    pub clips: Vec<VideoClipSnapshotJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueLineSnapshotJson {
    pub index: usize,
    pub speaker: String,
    pub display_name: String,
    pub side: String,
    pub text: String,
    pub expression: String,
    pub box_state: String,
    pub speed: f32,
    pub sound: String,
    pub portrait_entity_id: Option<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DialoguePortraitAnimSnapshotJson {
    pub name: String,
    pub idle_name: String,
    pub loop_name: Option<String>,
    pub idle_offset_x: f32,
    pub idle_offset_y: f32,
    pub loop_offset_x: f32,
    pub loop_offset_y: f32,
    pub fps: f32,
    pub looped: bool,
    pub idle_frames: Vec<SparrowFrameJson>,
    pub loop_frames: Vec<SparrowFrameJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DialoguePortraitSnapshotJson {
    pub id: String,
    pub display_name: String,
    pub side: String,
    pub image_stem: Option<String>,
    pub image_path: Option<String>,
    pub xml_name: Option<String>,
    pub config_name: Option<String>,
    pub position_x: f32,
    pub position_y: f32,
    pub scale: f32,
    pub flip_x: bool,
    pub no_antialiasing: bool,
    pub source_format: String,
    pub default_frame: Option<SparrowFrameJson>,
    pub animations: Vec<DialoguePortraitAnimSnapshotJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueBubbleAnimSnapshotJson {
    pub name: String,
    pub idle_name: String,
    pub loop_name: Option<String>,
    pub idle_offset_x: f32,
    pub idle_offset_y: f32,
    pub loop_offset_x: f32,
    pub loop_offset_y: f32,
    pub fps: f32,
    pub looped: bool,
    pub idle_frames: Vec<SparrowFrameJson>,
    pub loop_frames: Vec<SparrowFrameJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueBubbleSnapshotJson {
    pub image_stem: Option<String>,
    pub image_path: Option<String>,
    pub xml_name: Option<String>,
    pub config_name: Option<String>,
    pub position_x: f32,
    pub position_y: f32,
    pub text_offset_x: f32,
    pub text_offset_y: f32,
    pub scale: f32,
    pub flip_x: bool,
    pub no_antialiasing: bool,
    pub source_format: String,
    pub default_frame: Option<SparrowFrameJson>,
    pub animations: Vec<DialogueBubbleAnimSnapshotJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueConfigSnapshotJson {
    pub enabled: bool,
    pub skip_allowed: bool,
    pub box_style: String,
    pub source_format: Option<String>,
    pub source_name: Option<String>,
    pub active_at_start: bool,
    pub lines: Vec<DialogueLineSnapshotJson>,
    pub portraits: Vec<DialoguePortraitSnapshotJson>,
    pub bubble: Option<DialogueBubbleSnapshotJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CountdownStepSnapshotJson {
    pub slot_index: usize,
    pub label: String,
    pub image_path: Option<String>,
    pub image_name: Option<String>,
    pub xml_name: Option<String>,
    pub frames: Vec<SparrowFrameJson>,
    pub fps: f32,
    pub audio_name: Option<String>,
    pub audio_duration_ms: f64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartEventJson {
    pub time_ms: f64,
    pub name: String,
    pub value1: String,
    pub value2: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartSectionSnapshotJson {
    pub index: usize,
    pub start_ms: f64,
    pub length_in_steps: u32,
    pub must_hit_section: bool,
    pub bpm: f64,
    pub change_bpm: bool,
    pub alt_anim: bool,
    pub gf_section: bool,
    pub camera_slot: Option<usize>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartIntroUiSnapshotJson {
    pub start_blackout: bool,
    pub blackout_alpha: f32,
    pub hide_hud: bool,
    pub hide_arrows: bool,
    pub reveal_on_song_start: bool,
    pub reveal_delay_ms: f64,
    pub fade_sec: f32,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartSnapshotJson {
    pub title: String,
    pub bpm: f64,
    pub speed: f64,
    pub needs_voices: bool,
    pub player1: String,
    pub player2: String,
    pub gf_version: String,
    pub stage: String,
    pub section_count: usize,
    pub total_notes: usize,
    pub player_notes: usize,
    pub opponent_notes: usize,
    pub sustain_notes: usize,
    pub duration_ms: f64,
    pub density_buckets: Vec<u16>,
    pub source_path: Option<String>,
    pub intro_ui: ChartIntroUiSnapshotJson,
    pub sections: Vec<ChartSectionSnapshotJson>,
    pub notes: Vec<VisibleNoteJson>,
    pub events: Vec<ChartEventJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AudioTrackSnapshotJson {
    pub slot_index: usize,
    pub role_label: String,
    pub file_name: Option<String>,
    pub gain: f32,
    pub muted: bool,
    pub duck_on_player_miss: bool,
    pub duration_ms: f64,
    pub waveform_peaks: Vec<f32>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StageEntitySnapshotJson {
    pub id: String,
    pub display_name: String,
    pub role: String,
    pub role_label: String,
    pub image_path: Option<String>,
    pub raw_image_path: Option<String>,
    pub xml_path: Option<String>,
    pub animate_json_path: Option<String>,
    pub character_config_path: Option<String>,
    pub icon_normal_path: Option<String>,
    pub icon_losing_path: Option<String>,
    pub icon_winning_path: Option<String>,
    pub healthbar_color_hex: Option<String>,
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
    pub scale: f32,
    pub opacity: f32,
    pub flip_x: bool,
    pub z_index: i32,
    pub visible: bool,
    pub animation_prefixes: Vec<String>,
    pub anim_bindings: HashMap<String, String>,
    pub anim_offsets: HashMap<String, [f32; 2]>,
    pub preview_frame: Option<SparrowFrameJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScriptSnapshotJson {
    pub id: String,
    pub name: String,
    pub language: String,
    pub language_label: String,
    pub source_code: String,
    pub enabled: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CompileReportJson {
    pub elapsed_ms: u64,
    pub kept_entities: usize,
    pub discarded_invisible_entities: Vec<String>,
    pub downscaled_textures: usize,
    pub skipped_optimal_textures: usize,
    pub cached_textures_reused: usize,
    pub webp_encoded_textures: usize,
    pub discarded_heavy_loops: usize,
    pub neutralized_unbounded_loops: usize,
    pub estimated_vram_saved_kb: usize,
    pub dead_frames_removed: usize,
    pub duplicate_frames_merged: usize,
    pub trimmed_frames: usize,
    pub pruned_unused_anims: usize,
    pub repacked_atlases: usize,
    pub repacked_entity_ids: Vec<String>,
    pub rgb565_textures: usize,
    pub quantized_textures: usize,
    pub split_atlas_pages_total: usize,
    pub scheduled_preload_entities: usize,
    pub scheduled_retire_entities: usize,
    pub preloaded_subscenes: usize,
    pub shared_scene_textures_reused: usize,
    pub compiled_countdown_count: usize,
    pub compiled_icon_count: usize,
    pub merged_audio_tracks: usize,
    pub compiled_audio_path: Option<String>,
    pub estimated_audio_ram_saved_kb: usize,
    pub cached_audio_reused: bool,
    pub precompiled_scripts: usize,
    pub cached_scripts_reused: usize,
    pub script_precompile_errors: Vec<String>,
    pub compiled_texture_paths: HashMap<String, String>,
    pub compiled_texture_pages: HashMap<String, Vec<String>>,
    pub texture_pixel_formats: HashMap<String, String>,
    pub compiled_countdown_paths: HashMap<String, String>,
    pub compiled_icon_normal_paths: HashMap<String, String>,
    pub compiled_icon_losing_paths: HashMap<String, String>,
    pub compiled_icon_winning_paths: HashMap<String, String>,
    pub compiled_splash_path: Option<String>,
    pub compiled_health_bar_path: Option<String>,
    pub timeline_windows: Vec<EntityLifecycleWindow>,
    pub scene_timeline_windows: Vec<SceneLifecycleWindow>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SparrowFrameJson {
    pub found: bool,
    pub raw_name: String,
    pub x: u32,
    pub y: u32,
    pub width: u32,
    pub height: u32,
    pub frame_x: i32,
    pub frame_y: i32,
    pub frame_width: u32,
    pub frame_height: u32,
    pub rotated: bool,
    pub page_index: u16,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GameplayEntityFrameJson {
    pub id: String,
    pub display_name: String,
    pub role: String,
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
    pub scale: f32,
    pub opacity: f32,
    pub rotation_deg: f32,
    pub flip_x: bool,
    pub visible: bool,
    pub preload_requested: bool,
    pub retired: bool,
    pub texture_path: Option<String>,
    pub frame: Option<SparrowFrameJson>,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct StrumOverrideJson {
    pub offset_x: f32,
    pub offset_y: f32,
    pub angle: f32,
    pub scale: f32,
    pub alpha: f32,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct DynamicScriptItemJson {
    pub id: String,
    pub kind: String,
    pub is_hud: bool,
    pub visible: bool,
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
    pub opacity: f32,
    pub angle: f32,
    pub color_argb: u32,
    pub text: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct VisibleNoteJson {
    pub id: u64,
    pub time_ms: f64,
    pub direction: u8,
    pub is_player: bool,
    pub sustain_ms: f64,
    pub head_hit: bool,
    pub note_type: String,
    pub note_kind_code: u8,
}

#[derive(Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct GameplayDialogueJson {
    pub active: bool,
    pub line_index: usize,
    pub total_lines: usize,
    pub skip_allowed: bool,
    pub speaker: String,
    pub display_name: String,
    pub side: String,
    pub expression: String,
    pub box_state: String,
    pub speed: f32,
    pub sound: String,
    pub text: String,
    pub portrait_entity_id: Option<String>,
}

#[derive(Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct GameplayVideoJson {
    pub active: bool,
    pub phase: u8,
    pub layer: u8,
    pub pause_song: bool,
    pub skip_allowed: bool,
    pub mute_audio: bool,
    pub loop_clip: bool,
    pub fit_16_9: bool,
    pub volume: f32,
    pub nonce: u32,
    pub clip_id: String,
    pub file_path: String,
    pub preload_nonce: u32,
    pub preload_id: String,
    pub preload_path: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GameplayStepJson {
    pub active: bool,
    pub song_pos_ms: f64,
    pub duration_ms: f64,
    pub scroll_speed: f64,
    pub active_bpm: f64,
    pub beat_phase: f32,
    pub downscroll: bool,
    pub control_mode: String,
    pub holding_lanes_mask: u8,
    pub opponent_holding_lanes_mask: u8,
    pub countdown_stage: i32,
    pub countdown_label: String,
    pub countdown_progress: f32,
    pub camera_zoom: f32,
    pub camera_shake: f32,
    pub camera_x: f32,
    pub camera_y: f32,
    pub virtual_width: f32,
    pub virtual_height: f32,
    pub score: i64,
    pub combo: u32,
    pub max_combo: u32,
    pub hits: u32,
    pub misses: u32,
    pub accuracy_pct: f32,
    pub health: f32,
    pub last_judgement: String,
    pub rating_code: u8,
    pub rating_event_id: u32,
    pub splash_event_id: u32,
    pub splash_lane: u8,
    pub splash_lanes_mask: u8,
    pub hud_visible: bool,
    pub hud_opacity: f32,
    pub hud_zoom: f32,
    pub health_bar_visible: bool,
    pub health_bar_alpha: f32,
    pub health_bar_offset_x: f32,
    pub health_bar_offset_y: f32,
    pub opponent_health_bar_color_argb: u32,
    pub player_health_bar_color_argb: u32,
    pub arrows_visible: bool,
    pub arrows_opacity: f32,
    pub screen_blackout_alpha: f32,
    pub flash_color_argb: u32,
    pub flash_alpha: f32,
    pub flash_over_hud: bool,
    pub vignette_color_argb: u32,
    pub vignette_alpha: f32,
    pub vignette_width: f32,
    pub vignette_pulse: f32,
    pub vignette_over_hud: bool,
    pub active_player_idx: i32,
    pub active_opponent_idx: i32,
    pub paused: bool,
    pub finished: bool,
    pub game_over: bool,
    pub game_over_phase: u8,
    pub botplay: bool,
    pub practice_mode: bool,
    pub week_mode: bool,
    pub week_name: String,
    pub song_title: String,
    pub week_song_index: usize,
    pub week_total_songs: usize,
    pub has_next_week_song: bool,
    pub week_cumulative_score: i64,
    pub week_cumulative_misses: u32,
    pub active_scene_index: usize,
    pub active_scene_name: String,
    pub scene_revision: u32,
    pub preload_scene_index: i32,
    pub dialogue: GameplayDialogueJson,
    pub video: GameplayVideoJson,
    pub script_errors: Vec<String>,
    pub script_logs: Vec<String>,
    pub entities: Vec<GameplayEntityFrameJson>,
    pub visible_notes: Vec<VisibleNoteJson>,
    pub strum_overrides: Vec<StrumOverrideJson>,
    pub dynamic_items: Vec<DynamicScriptItemJson>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GameplayActiveSceneSnapshotJson {
    pub active_scene_index: usize,
    pub active_scene_name: String,
    pub scene_revision: u32,
    pub entities: Vec<StageEntitySnapshotJson>,
    pub compiled_texture_paths: HashMap<String, String>,
    pub compiled_texture_pages: HashMap<String, Vec<String>>,
    pub texture_pixel_formats: HashMap<String, String>,
    pub compiled_icon_normal_paths: HashMap<String, String>,
    pub compiled_icon_losing_paths: HashMap<String, String>,
    pub compiled_icon_winning_paths: HashMap<String, String>,
}

#[derive(Clone, Copy)]
pub struct StrumOverrideState {
    pub offset_x: f32,
    pub offset_y: f32,
    pub angle: f32,
    pub scale: f32,
    pub alpha: f32,
}

impl Default for StrumOverrideState {
    fn default() -> Self {
        Self {
            offset_x: 0.0,
            offset_y: 0.0,
            angle: 0.0,
            scale: 1.0,
            alpha: 1.0,
        }
    }
}

#[derive(Clone)]
pub struct DynamicDrawableState {
    pub id: String,
    pub is_text: bool,
    pub is_hud: bool,
    pub visible: bool,
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
    pub opacity: f32,
    pub angle: f32,
    pub color_argb: u32,
    pub text: String,
}

#[derive(Clone)]
pub enum TweenTarget {
    EntityProp { entity_id: String, prop: String },
    CameraPosX,
    CameraPosY,
    CameraZoom,
    StrumProp { strum_idx: usize, prop: String },
    HudProp { prop: String },
    ArrowsProp { prop: String },
    ScreenBlackout,
    CameraVignetteAlpha,
    CameraVignetteWidth,
    HealthBarOffsetX,
    HealthBarOffsetY,
}

#[derive(Clone)]
pub struct ActiveTweenState {
    pub tag: String,
    pub target: TweenTarget,
    pub start_val: f32,
    pub end_val: f32,
    pub elapsed_sec: f32,
    pub duration_sec: f32,
    pub ease: String,
}

#[derive(Clone)]
pub struct ActiveTimerState {
    pub tag: String,
    pub remaining_sec: f32,
}

pub struct GameplayRuntimeState {
    pub bundle: CompiledBundle,
    pub compiled_texture_paths: HashMap<String, String>,
    pub compiled_texture_pages: HashMap<String, Vec<String>>,
    pub runtime: ModScriptRuntime,
    pub script_errors: Vec<String>,
    pub note_window: NoteSlidingWindow,
    pub frame_arena: FrameBumpArena,
    pub visible_note_scratch: Vec<FrameVisibleNote>,
    pub step_entities_scratch: Vec<GameplayEntityFrameJson>,
    pub step_notes_scratch: Vec<VisibleNoteJson>,
    pub strum_overrides: [StrumOverrideState; 8],
    pub dynamic_items: Vec<DynamicDrawableState>,
    pub active_tweens: Vec<ActiveTweenState>,
    pub active_timers: Vec<ActiveTimerState>,
    pub score: i64,
    pub combo: u32,
    pub max_combo: u32,
    pub hits: u32,
    pub misses: u32,
    pub accuracy_sum: f64,
    pub judged_count: u32,
    pub accuracy_pct: f32,
    pub health: f32,
    pub last_judgement: String,
    pub last_rating_code: u8,
    pub rating_event_id: u32,
    pub splash_event_id: u32,
    pub splash_lane: u8,
    pub splash_lanes_mask: u8,
    pub hud_visible: bool,
    pub hud_opacity: f32,
    pub hud_zoom: f32,
    pub health_bar_visible: bool,
    pub health_bar_alpha: f32,
    pub health_bar_offset_x: f32,
    pub health_bar_offset_y: f32,
    pub script_health_bar_opp_color: Option<u32>,
    pub script_health_bar_plr_color: Option<u32>,
    pub project_opp_health_bar_color_override: Option<[u8; 3]>,
    pub project_plr_health_bar_color_override: Option<[u8; 3]>,
    pub health_bar_revision: u32,
    pub last_binary_health_bar_revision: u32,
    pub arrows_visible: bool,
    pub arrows_opacity: f32,
    pub screen_blackout_alpha: f32,
    pub active_player_id: String,
    pub active_opponent_id: String,
    pub active_camera_slot: usize,
    pub camera_slot_zoom_override: Option<f32>,
    pub camera_follow_lock: Option<[f32; 2]>,
    pub camera_gf_override: bool,
    pub camera_offset_override: [f32; 2],
    pub last_section_idx: isize,
    pub last_cam_beat_bucket: i32,
    pub flash_color_argb: u32,
    pub flash_alpha: f32,
    pub flash_decay_per_sec: f32,
    pub flash_over_hud: bool,
    pub preload_requested_entities: HashSet<String>,
    pub retired_entities: HashSet<String>,
    pub reused_later_entities: HashSet<String>,
    pub active_scroll_speed: f64,
    pub active_downscroll: bool,
    pub song_started: bool,
    pub last_beat: i32,
    pub last_step: i32,
    pub next_event_idx: usize,
    pub next_preload_event_idx: usize,
    pub timeline_preload_queue: Vec<(f64, String)>,
    pub next_timeline_preload_idx: usize,
    pub timeline_retire_queue: Vec<(f64, String)>,
    pub next_timeline_retire_idx: usize,
    pub paused: bool,
    pub finished: bool,
    pub game_over: bool,
    pub game_over_phase: u8,
    pub game_over_timer_sec: f32,
    pub botplay: bool,
    pub practice_mode: bool,
    pub dialogue_active: bool,
    pub dialogue_index: usize,
    pub video_active: bool,
    pub video_phase: u8,
    pub video_layer: u8,
    pub video_pause_song: bool,
    pub video_skip_allowed: bool,
    pub video_mute_audio: bool,
    pub video_loop: bool,
    pub video_fit_16_9: bool,
    pub video_volume: f32,
    pub video_nonce: u32,
    pub video_clip_id: String,
    pub video_file_path: String,
    pub preload_video_nonce: u32,
    pub preload_video_id: String,
    pub preload_video_path: String,
    pub intro_video_played: bool,
    pub outro_video_played: bool,
    pub video_revision: u32,
    pub last_binary_video_revision: u32,
    pub last_logs: Vec<String>,
    pub last_countdown_stage: i32,
    pub hud_revision: u32,
    pub last_binary_hud_revision: u32,
    pub active_scene_index: usize,
    pub active_scene_name: String,
    pub scene_revision: u32,
    pub last_binary_scene_revision: u32,
    pub scene_preload_queue: Vec<(f64, usize)>,
    pub next_scene_preload_idx: usize,
    pub requested_preload_scene_indices: HashSet<usize>,
    pub pending_preload_scene_queue: VecDeque<usize>,
    pub texture_pixel_formats: HashMap<String, String>,
    pub compiled_icon_normal_paths: HashMap<String, String>,
    pub compiled_icon_losing_paths: HashMap<String, String>,
    pub compiled_icon_winning_paths: HashMap<String, String>,
}

impl GameplayRuntimeState {
    /// Resuelve el color ARGB32 efectivo `(oponente, jugador)` respetando prioridad:
    /// `setHealthBarColors` en script -> override del proyecto -> `StageEntity.healthbar_color` -> color por defecto.
    pub fn effective_health_bar_colors(&self) -> (u32, u32) {
        let opp_ent_rgb = self
            .bundle
            .active_entities
            .iter()
            .find(|e| e.id == self.active_opponent_id)
            .or_else(|| {
                self.bundle
                    .active_entities
                    .iter()
                    .find(|e| e.role == pulse_core::EntityRole::Opponent && e.visible)
            })
            .and_then(|e| e.healthbar_color);
        let plr_ent_rgb = self
            .bundle
            .active_entities
            .iter()
            .find(|e| e.id == self.active_player_id)
            .or_else(|| {
                self.bundle
                    .active_entities
                    .iter()
                    .find(|e| e.role == pulse_core::EntityRole::Player && e.visible)
            })
            .and_then(|e| e.healthbar_color);

        let opp_argb = self
            .script_health_bar_opp_color
            .or_else(|| {
                self.project_opp_health_bar_color_override
                    .map(pulse_core::rgb_to_argb_u32)
            })
            .or_else(|| opp_ent_rgb.map(pulse_core::rgb_to_argb_u32))
            .unwrap_or(0xFFE1_1D48);
        let plr_argb = self
            .script_health_bar_plr_color
            .or_else(|| {
                self.project_plr_health_bar_color_override
                    .map(pulse_core::rgb_to_argb_u32)
            })
            .or_else(|| plr_ent_rgb.map(pulse_core::rgb_to_argb_u32))
            .unwrap_or(0xFF22_C55E);
        (opp_argb, plr_argb)
    }
}

fn sparrow_frame_to_json(f: &SparrowFrame) -> SparrowFrameJson {
    SparrowFrameJson {
        found: true,
        raw_name: f.raw_name.clone(),
        x: f.x,
        y: f.y,
        width: f.width,
        height: f.height,
        frame_x: f.frame_x,
        frame_y: f.frame_y,
        frame_width: f.frame_width,
        frame_height: f.frame_height,
        rotated: f.rotated,
        page_index: f.page_index,
    }
}

fn build_stage_entity_snapshot(ent: &pulse_core::StageEntity) -> StageEntitySnapshotJson {
    let prefixes = ent
        .atlas
        .as_ref()
        .map(|a| a.animations.keys().cloned().collect())
        .unwrap_or_default();
    let mut bindings = HashMap::new();
    if let Some(atlas) = &ent.atlas {
        for (kind, pref) in &atlas.bindings {
            bindings.insert(anim_kind_key(*kind).to_string(), pref.clone());
        }
    }
    let mut anim_offsets = HashMap::new();
    for (kind, off) in &ent.anim_offsets {
        anim_offsets.insert(anim_kind_key(*kind).to_string(), *off);
    }
    let preview_frame = ent
        .atlas
        .as_ref()
        .and_then(|a| {
            a.frame_at(CharacterAnimKind::Idle, 0.0).or_else(|| {
                a.animations.values().next().and_then(|anim| anim.frames.first())
            })
        })
        .map(sparrow_frame_to_json);
    StageEntitySnapshotJson {
        id: ent.id.clone(),
        display_name: ent.display_name.clone(),
        role: role_to_key(ent.role).to_string(),
        role_label: ent.role.label_es().to_string(),
        image_path: ent
            .image_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        raw_image_path: ent
            .raw_image_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        xml_path: ent
            .xml_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        animate_json_path: ent
            .animate_json_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        character_config_path: ent
            .character_config_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        icon_normal_path: ent
            .icon_normal_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        icon_losing_path: ent
            .icon_losing_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        icon_winning_path: ent
            .icon_winning_path
            .as_ref()
            .map(|p| p.to_string_lossy().into_owned()),
        healthbar_color_hex: ent.healthbar_color.map(pulse_core::format_rgb_hex),
        x: ent.x,
        y: ent.y,
        width: ent.width,
        height: ent.height,
        scale: ent.scale,
        opacity: ent.opacity,
        flip_x: ent.flip_x,
        z_index: ent.z_index,
        visible: ent.visible,
        animation_prefixes: prefixes,
        anim_bindings: bindings,
        anim_offsets,
        preview_frame,
    }
}

impl EngineSession {
    pub fn snapshot_json_string(&self) -> String {
        let snap = self.build_snapshot();
        serde_json::to_string(&snap).unwrap_or_else(|_| "{}".to_string())
    }

    /// Devuelve el descriptor actualizado de entidades y rutas compiladas WebP/PNG de la
    /// escena activa en gameplay (utilizado por Kotlin cuando `masks & (1 << 14) != 0`).
    pub fn active_scene_snapshot_json(&self) -> String {
        let Some(gp) = self.gameplay.as_ref() else {
            return "{}".to_string();
        };
        let entities: Vec<StageEntitySnapshotJson> = gp
            .bundle
            .active_entities
            .iter()
            .map(build_stage_entity_snapshot)
            .collect();
        let dto = GameplayActiveSceneSnapshotJson {
            active_scene_index: gp.active_scene_index,
            active_scene_name: gp.active_scene_name.clone(),
            scene_revision: gp.scene_revision,
            entities,
            compiled_texture_paths: gp.compiled_texture_paths.clone(),
            compiled_texture_pages: gp.compiled_texture_pages.clone(),
            texture_pixel_formats: gp.texture_pixel_formats.clone(),
            compiled_icon_normal_paths: gp.compiled_icon_normal_paths.clone(),
            compiled_icon_losing_paths: gp.compiled_icon_losing_paths.clone(),
            compiled_icon_winning_paths: gp.compiled_icon_winning_paths.clone(),
        };
        serde_json::to_string(&dto).unwrap_or_else(|_| "{}".to_string())
    }

    /// Devuelve el descriptor compilado de cualquier sub-escena por índice sin modificar
    /// la escena activa del gameplay, para decodificación anticipada en segundo plano.
    pub fn scene_snapshot_json(&self, scene_index: usize) -> String {
        let Some(gp) = self.gameplay.as_ref() else {
            return "{}".to_string();
        };
        let Some(sc) = gp.bundle.compiled_scenes.get(scene_index) else {
            return "{}".to_string();
        };
        let entities: Vec<StageEntitySnapshotJson> = sc
            .active_entities
            .iter()
            .map(build_stage_entity_snapshot)
            .collect();
        let compiled_texture_paths: HashMap<String, String> = sc
            .compiled_texture_paths
            .iter()
            .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
            .collect();
        let compiled_texture_pages: HashMap<String, Vec<String>> = sc
            .compiled_texture_pages
            .iter()
            .map(|(k, pages)| {
                (
                    k.clone(),
                    pages.iter().map(|p| p.to_string_lossy().into_owned()).collect(),
                )
            })
            .collect();
        let texture_pixel_formats: HashMap<String, String> = sc
            .texture_pixel_formats
            .iter()
            .map(|(k, fmt)| (k.clone(), fmt.as_key().to_string()))
            .collect();
        let compiled_icon_normal_paths: HashMap<String, String> = sc
            .compiled_icon_normal_paths
            .iter()
            .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
            .collect();
        let compiled_icon_losing_paths: HashMap<String, String> = sc
            .compiled_icon_losing_paths
            .iter()
            .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
            .collect();
        let compiled_icon_winning_paths: HashMap<String, String> = sc
            .compiled_icon_winning_paths
            .iter()
            .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
            .collect();
        let dto = GameplayActiveSceneSnapshotJson {
            active_scene_index: scene_index,
            active_scene_name: sc.name.clone(),
            scene_revision: gp.scene_revision,
            entities,
            compiled_texture_paths,
            compiled_texture_pages,
            texture_pixel_formats,
            compiled_icon_normal_paths,
            compiled_icon_losing_paths,
            compiled_icon_winning_paths,
        };
        serde_json::to_string(&dto).unwrap_or_else(|_| "{}".to_string())
    }

    pub fn build_snapshot(&self) -> ProjectSnapshotJson {
        let audio_tracks = (0..MAX_AUDIO_TRACKS)
            .map(|slot| {
                let cfg = &self.project.audio_tracks[slot];
                let decoded = self.decoded_tracks[slot].as_ref();
                AudioTrackSnapshotJson {
                    slot_index: slot,
                    role_label: cfg.role_label.clone(),
                    file_name: cfg.file_name.clone(),
                    gain: cfg.gain,
                    muted: cfg.muted,
                    duck_on_player_miss: cfg.duck_on_player_miss,
                    duration_ms: decoded.map(|d| d.duration_ms()).unwrap_or(0.0),
                    waveform_peaks: decoded.map(|d| d.waveform_peaks.clone()).unwrap_or_default(),
                }
            })
            .collect();

        let stage_entities = self
            .project
            .stage
            .entities
            .iter()
            .map(build_stage_entity_snapshot)
            .collect();

        let scripts = self
            .project
            .scripts
            .iter()
            .map(|s| ScriptSnapshotJson {
                id: s.id.clone(),
                name: s.name.clone(),
                language: lang_to_key(s.language).to_string(),
                language_label: s.language.label().to_string(),
                source_code: s.source_code.clone(),
                enabled: s.enabled,
            })
            .collect();

        let mut custom_arrow_paths = HashMap::new();
        for (dir, path) in &self.project.arrow_skin.custom_svg_paths {
            custom_arrow_paths.insert(
                format!("{}", *dir as u8),
                path.to_string_lossy().into_owned(),
            );
        }

        let last_compile_report = self.last_compile_report.as_ref().map(|r| CompileReportJson {
            elapsed_ms: r.elapsed_ms,
            kept_entities: r.kept_entities,
            discarded_invisible_entities: r.discarded_invisible_entities.clone(),
            downscaled_textures: r.downscaled_textures,
            skipped_optimal_textures: r.skipped_optimal_textures,
            cached_textures_reused: r.cached_textures_reused,
            webp_encoded_textures: r.webp_encoded_textures,
            discarded_heavy_loops: r.discarded_heavy_loops,
            neutralized_unbounded_loops: r.neutralized_unbounded_loops,
            estimated_vram_saved_kb: r.estimated_vram_saved_kb,
            dead_frames_removed: r.dead_frames_removed,
            duplicate_frames_merged: r.duplicate_frames_merged,
            trimmed_frames: r.trimmed_frames,
            pruned_unused_anims: r.pruned_unused_anims,
            repacked_atlases: r.repacked_atlases,
            repacked_entity_ids: r.repacked_entity_ids.clone(),
            rgb565_textures: r.rgb565_textures,
            quantized_textures: r.quantized_textures,
            split_atlas_pages_total: r.split_atlas_pages_total,
            scheduled_preload_entities: r.scheduled_preload_entities,
            scheduled_retire_entities: r.scheduled_retire_entities,
            preloaded_subscenes: r.preloaded_subscenes,
            shared_scene_textures_reused: r.shared_scene_textures_reused,
            compiled_countdown_count: r.compiled_countdown_count,
            compiled_icon_count: r.compiled_icon_count,
            merged_audio_tracks: r.merged_audio_tracks,
            compiled_audio_path: r
                .compiled_audio_path
                .as_ref()
                .map(|p| p.to_string_lossy().into_owned()),
            estimated_audio_ram_saved_kb: r.estimated_audio_ram_saved_kb,
            cached_audio_reused: r.cached_audio_reused,
            precompiled_scripts: r.precompiled_scripts,
            cached_scripts_reused: r.cached_scripts_reused,
            script_precompile_errors: r.script_precompile_errors.clone(),
            compiled_texture_paths: self.compiled_texture_paths.clone(),
            compiled_texture_pages: self.compiled_texture_pages.clone(),
            texture_pixel_formats: self.texture_pixel_formats.clone(),
            compiled_countdown_paths: self.compiled_countdown_paths.clone(),
            compiled_icon_normal_paths: self.compiled_icon_normal_paths.clone(),
            compiled_icon_losing_paths: self.compiled_icon_losing_paths.clone(),
            compiled_icon_winning_paths: self.compiled_icon_winning_paths.clone(),
            compiled_splash_path: self
                .compiled_splash_path
                .as_ref()
                .map(|p| p.to_string_lossy().into_owned()),
            compiled_health_bar_path: self
                .compiled_health_bar_path
                .as_ref()
                .map(|p| p.to_string_lossy().into_owned()),
            timeline_windows: self.last_timeline_windows.clone(),
            scene_timeline_windows: self.last_scene_timeline_windows.clone(),
        });

        let cam_cfg = &self.project.stage.camera;
        let cameras: Vec<StageCameraSlotSnapshotJson> = cam_cfg
            .cameras
            .iter()
            .map(|c| StageCameraSlotSnapshotJson {
                index: c.index,
                name: c.name.clone(),
                target_kind: c.target_kind.as_key().to_string(),
                target_entity_id: c.target_entity_id.clone(),
                x: c.x,
                y: c.y,
                zoom: c.zoom,
                smooth_speed: c.smooth_speed,
                pan_strength: c.pan_strength,
            })
            .collect();
        let stage_camera = StageCameraSnapshotJson {
            enabled: cam_cfg.enabled,
            base_x: cam_cfg.base_x,
            base_y: cam_cfg.base_y,
            base_zoom: cam_cfg.base_zoom,
            follow_mode: cam_cfg.follow_mode.as_lua_str().to_string(),
            follow_interval_beats: cam_cfg.follow_interval_beats,
            smooth_speed: cam_cfg.smooth_speed,
            pan_strength: cam_cfg.pan_strength,
            active_camera_index: cam_cfg.active_camera_index,
            clamp_to_background: cam_cfg.clamp_to_background,
            vignette_enabled: cam_cfg.vignette_enabled,
            vignette_color: cam_cfg.vignette_color.clone(),
            vignette_alpha: cam_cfg.vignette_alpha,
            vignette_width: cam_cfg.vignette_width,
            vignette_pulse: cam_cfg.vignette_pulse,
            vignette_over_hud: cam_cfg.vignette_over_hud,
            cameras,
        };

        let countdown_slots: Vec<CountdownStepSnapshotJson> = (0..COUNTDOWN_STEP_COUNT)
            .map(|slot| {
                let cd = &self.project.countdown.slots[slot];
                let decoded_audio = self.decoded_countdown_cues[slot].as_ref();
                let frames = cd
                    .frames
                    .iter()
                    .map(|f| SparrowFrameJson {
                        found: true,
                        raw_name: f.raw_name.clone(),
                        x: f.x,
                        y: f.y,
                        width: f.width,
                        height: f.height,
                        frame_x: f.frame_x,
                        frame_y: f.frame_y,
                        frame_width: f.frame_width,
                        frame_height: f.frame_height,
                        rotated: f.rotated,
                        page_index: f.page_index,
                    })
                    .collect();
                CountdownStepSnapshotJson {
                    slot_index: slot,
                    label: countdown_step_label(slot).to_string(),
                    image_path: cd
                        .image_path
                        .as_ref()
                        .map(|p| p.to_string_lossy().into_owned()),
                    image_name: cd.image_name.clone(),
                    xml_name: cd
                        .xml_path
                        .as_ref()
                        .and_then(|p| p.file_name())
                        .and_then(|n| n.to_str())
                        .map(|s| s.to_string()),
                    frames,
                    fps: cd.fps,
                    audio_name: cd.audio_name.clone(),
                    audio_duration_ms: decoded_audio.map(|d| d.duration_ms()).unwrap_or(0.0),
                }
            })
            .collect();

        let dlg = &self.project.dialogue;
        let portraits: Vec<DialoguePortraitSnapshotJson> = dlg
            .portraits
            .iter()
            .map(|p| {
                let animations: Vec<DialoguePortraitAnimSnapshotJson> = if !p.animations.is_empty()
                {
                    p.animations
                        .iter()
                        .map(|anim| {
                            let idle_frames = p
                                .atlas
                                .as_ref()
                                .map(|atlas| {
                                    resolve_portrait_frames_by_prefix(atlas, &anim.idle_name)
                                        .into_iter()
                                        .map(sparrow_frame_to_json)
                                        .collect()
                                })
                                .unwrap_or_default();
                            let loop_frames = p
                                .atlas
                                .as_ref()
                                .and_then(|atlas| {
                                    anim.loop_name.as_deref().map(|q| {
                                        resolve_portrait_frames_by_prefix(atlas, q)
                                            .into_iter()
                                            .map(sparrow_frame_to_json)
                                            .collect()
                                    })
                                })
                                .unwrap_or_default();
                            DialoguePortraitAnimSnapshotJson {
                                name: anim.name.clone(),
                                idle_name: anim.idle_name.clone(),
                                loop_name: anim.loop_name.clone(),
                                idle_offset_x: anim.idle_offsets[0],
                                idle_offset_y: anim.idle_offsets[1],
                                loop_offset_x: anim.loop_offsets[0],
                                loop_offset_y: anim.loop_offsets[1],
                                fps: anim.fps,
                                looped: anim.looped,
                                idle_frames,
                                loop_frames,
                            }
                        })
                        .collect()
                } else if let Some(atlas) = p.atlas.as_ref() {
                    let mut keys: Vec<&String> = atlas.animations.keys().collect();
                    keys.sort();
                    keys.into_iter()
                        .filter_map(|k| {
                            let anim_set = atlas.animations.get(k)?;
                            let frames: Vec<SparrowFrameJson> =
                                anim_set.frames.iter().map(sparrow_frame_to_json).collect();
                            Some(DialoguePortraitAnimSnapshotJson {
                                name: k.clone(),
                                idle_name: k.clone(),
                                loop_name: None,
                                idle_offset_x: 0.0,
                                idle_offset_y: 0.0,
                                loop_offset_x: 0.0,
                                loop_offset_y: 0.0,
                                fps: anim_set.fps.clamp(1.0, 60.0),
                                looped: anim_set.looped,
                                idle_frames: frames,
                                loop_frames: Vec::new(),
                            })
                        })
                        .collect()
                } else {
                    Vec::new()
                };

                let default_frame = animations
                    .iter()
                    .find(|a| {
                        let low = a.name.to_ascii_lowercase();
                        low == "normal" || low.contains("idle") || low.contains("talk")
                    })
                    .and_then(|a| a.idle_frames.first().or_else(|| a.loop_frames.first()))
                    .or_else(|| {
                        animations
                            .iter()
                            .find_map(|a| a.idle_frames.first().or_else(|| a.loop_frames.first()))
                    })
                    .map(|f| SparrowFrameJson {
                        found: f.found,
                        raw_name: f.raw_name.clone(),
                        x: f.x,
                        y: f.y,
                        width: f.width,
                        height: f.height,
                        frame_x: f.frame_x,
                        frame_y: f.frame_y,
                        frame_width: f.frame_width,
                        frame_height: f.frame_height,
                        rotated: f.rotated,
                        page_index: f.page_index,
                    })
                    .or_else(|| {
                        p.atlas.as_ref().and_then(|atlas| {
                            atlas
                                .animations
                                .values()
                                .next()
                                .and_then(|anim| anim.frames.first())
                                .map(sparrow_frame_to_json)
                        })
                    });

                DialoguePortraitSnapshotJson {
                    id: p.id.clone(),
                    display_name: p.display_name.clone(),
                    side: p.side.as_key().to_string(),
                    image_stem: p.image_stem.clone(),
                    image_path: p
                        .image_path
                        .as_ref()
                        .map(|path| path.to_string_lossy().into_owned()),
                    xml_name: p
                        .xml_path
                        .as_ref()
                        .and_then(|path| path.file_name())
                        .and_then(|n| n.to_str())
                        .map(str::to_string),
                    config_name: p
                        .config_path
                        .as_ref()
                        .and_then(|path| path.file_name())
                        .and_then(|n| n.to_str())
                        .map(str::to_string),
                    position_x: p.position[0],
                    position_y: p.position[1],
                    scale: p.scale,
                    flip_x: p.flip_x,
                    no_antialiasing: p.no_antialiasing,
                    source_format: p.source_format.clone(),
                    default_frame,
                    animations,
                }
            })
            .collect();

        let bubble = dlg.bubble.as_ref().map(|b| {
            let animations: Vec<DialogueBubbleAnimSnapshotJson> = if !b.animations.is_empty() {
                b.animations
                    .iter()
                    .map(|anim| {
                        let idle_frames = b
                            .atlas
                            .as_ref()
                            .map(|atlas| {
                                resolve_portrait_frames_by_prefix(atlas, &anim.idle_name)
                                    .into_iter()
                                    .map(sparrow_frame_to_json)
                                    .collect()
                            })
                            .unwrap_or_default();
                        let loop_frames = b
                            .atlas
                            .as_ref()
                            .and_then(|atlas| {
                                anim.loop_name.as_deref().map(|q| {
                                    resolve_portrait_frames_by_prefix(atlas, q)
                                        .into_iter()
                                        .map(sparrow_frame_to_json)
                                        .collect()
                                })
                            })
                            .unwrap_or_default();
                        DialogueBubbleAnimSnapshotJson {
                            name: anim.name.clone(),
                            idle_name: anim.idle_name.clone(),
                            loop_name: anim.loop_name.clone(),
                            idle_offset_x: anim.idle_offsets[0],
                            idle_offset_y: anim.idle_offsets[1],
                            loop_offset_x: anim.loop_offsets[0],
                            loop_offset_y: anim.loop_offsets[1],
                            fps: anim.fps,
                            looped: anim.looped,
                            idle_frames,
                            loop_frames,
                        }
                    })
                    .collect()
            } else if let Some(atlas) = b.atlas.as_ref() {
                let mut keys: Vec<&String> = atlas.animations.keys().collect();
                keys.sort();
                keys.into_iter()
                    .filter_map(|k| {
                        let anim_set = atlas.animations.get(k)?;
                        let frames: Vec<SparrowFrameJson> =
                            anim_set.frames.iter().map(sparrow_frame_to_json).collect();
                        Some(DialogueBubbleAnimSnapshotJson {
                            name: k.clone(),
                            idle_name: k.clone(),
                            loop_name: None,
                            idle_offset_x: 0.0,
                            idle_offset_y: 0.0,
                            loop_offset_x: 0.0,
                            loop_offset_y: 0.0,
                            fps: anim_set.fps.clamp(1.0, 60.0),
                            looped: anim_set.looped,
                            idle_frames: frames,
                            loop_frames: Vec::new(),
                        })
                    })
                    .collect()
            } else {
                Vec::new()
            };

            let default_frame = animations
                .iter()
                .find(|a| {
                    let low = a.name.to_ascii_lowercase();
                    low == "normal" || low.contains("idle") || low.contains("loop")
                })
                .and_then(|a| a.loop_frames.first().or_else(|| a.idle_frames.first()))
                .or_else(|| {
                    animations
                        .iter()
                        .find_map(|a| a.loop_frames.first().or_else(|| a.idle_frames.first()))
                })
                .map(|f| SparrowFrameJson {
                    found: f.found,
                    raw_name: f.raw_name.clone(),
                    x: f.x,
                    y: f.y,
                    width: f.width,
                    height: f.height,
                    frame_x: f.frame_x,
                    frame_y: f.frame_y,
                    frame_width: f.frame_width,
                    frame_height: f.frame_height,
                    rotated: f.rotated,
                    page_index: f.page_index,
                })
                .or_else(|| {
                    b.atlas.as_ref().and_then(|atlas| {
                        atlas
                            .animations
                            .values()
                            .next()
                            .and_then(|anim| anim.frames.first())
                            .map(sparrow_frame_to_json)
                    })
                });

            DialogueBubbleSnapshotJson {
                image_stem: b.image_stem.clone(),
                image_path: b
                    .image_path
                    .as_ref()
                    .map(|path| path.to_string_lossy().into_owned()),
                xml_name: b
                    .xml_path
                    .as_ref()
                    .and_then(|path| path.file_name())
                    .and_then(|n| n.to_str())
                    .map(str::to_string),
                config_name: b
                    .config_path
                    .as_ref()
                    .and_then(|path| path.file_name())
                    .and_then(|n| n.to_str())
                    .map(str::to_string),
                position_x: b.position[0],
                position_y: b.position[1],
                text_offset_x: b.text_offsets[0],
                text_offset_y: b.text_offsets[1],
                scale: b.scale,
                flip_x: b.flip_x,
                no_antialiasing: b.no_antialiasing,
                source_format: b.source_format.clone(),
                default_frame,
                animations,
            }
        });

        let dialogue = DialogueConfigSnapshotJson {
            enabled: dlg.enabled,
            skip_allowed: dlg.skip_allowed,
            box_style: dlg.box_style.clone(),
            source_format: dlg.source_format.clone(),
            source_name: dlg.source_name.clone(),
            active_at_start: dlg.is_active_at_start(),
            lines: dlg
                .lines
                .iter()
                .enumerate()
                .map(|(index, l)| DialogueLineSnapshotJson {
                    index,
                    speaker: l.speaker.clone(),
                    display_name: l.display_name.clone(),
                    side: l.side.as_key().to_string(),
                    text: l.text.clone(),
                    expression: l.expression.clone(),
                    box_state: l.box_state.clone(),
                    speed: l.speed,
                    sound: l.sound.clone(),
                    portrait_entity_id: l.portrait_entity_id.clone(),
                })
                .collect(),
            portraits,
            bubble,
        };

        let vids = &self.project.videos;
        let videos = ProjectVideosSnapshotJson {
            intro: VideoSlotSnapshotJson {
                enabled: vids.intro.enabled,
                file_path: vids
                    .intro
                    .file_path
                    .as_ref()
                    .map(|p| p.to_string_lossy().into_owned()),
                file_name: vids.intro.file_name.clone(),
                skip_allowed: vids.intro.skip_allowed,
                mute_audio: vids.intro.mute_audio,
                volume: vids.intro.volume,
                fit_16_9: vids.intro.fit_16_9,
            },
            outro: VideoSlotSnapshotJson {
                enabled: vids.outro.enabled,
                file_path: vids
                    .outro
                    .file_path
                    .as_ref()
                    .map(|p| p.to_string_lossy().into_owned()),
                file_name: vids.outro.file_name.clone(),
                skip_allowed: vids.outro.skip_allowed,
                mute_audio: vids.outro.mute_audio,
                volume: vids.outro.volume,
                fit_16_9: vids.outro.fit_16_9,
            },
            clips: vids
                .clips
                .iter()
                .map(|c| VideoClipSnapshotJson {
                    id: c.id.clone(),
                    name: c.name.clone(),
                    file_path: c
                        .file_path
                        .as_ref()
                        .map(|p| p.to_string_lossy().into_owned()),
                    file_name: c.file_name.clone(),
                    default_layer: c.default_layer.as_key().to_string(),
                    default_pause_song: c.default_pause_song,
                    default_mute_audio: c.default_mute_audio,
                    default_loop: c.default_loop,
                    skip_allowed: c.skip_allowed,
                    volume: c.volume,
                    fit_16_9: c.fit_16_9,
                })
                .collect(),
        };

        let ns = &self.project.note_splash;
        let lane_variants: [Vec<NoteSplashVariantJson>; 4] = [
            ns.lane_variants[0]
                .iter()
                .map(|v| NoteSplashVariantJson {
                    name: v.name.clone(),
                    prefix: v.prefix.clone(),
                    fps: v.fps,
                    offset_x: v.offset_x,
                    offset_y: v.offset_y,
                    frames: v.frames.iter().map(sparrow_frame_to_json).collect(),
                })
                .collect(),
            ns.lane_variants[1]
                .iter()
                .map(|v| NoteSplashVariantJson {
                    name: v.name.clone(),
                    prefix: v.prefix.clone(),
                    fps: v.fps,
                    offset_x: v.offset_x,
                    offset_y: v.offset_y,
                    frames: v.frames.iter().map(sparrow_frame_to_json).collect(),
                })
                .collect(),
            ns.lane_variants[2]
                .iter()
                .map(|v| NoteSplashVariantJson {
                    name: v.name.clone(),
                    prefix: v.prefix.clone(),
                    fps: v.fps,
                    offset_x: v.offset_x,
                    offset_y: v.offset_y,
                    frames: v.frames.iter().map(sparrow_frame_to_json).collect(),
                })
                .collect(),
            ns.lane_variants[3]
                .iter()
                .map(|v| NoteSplashVariantJson {
                    name: v.name.clone(),
                    prefix: v.prefix.clone(),
                    fps: v.fps,
                    offset_x: v.offset_x,
                    offset_y: v.offset_y,
                    frames: v.frames.iter().map(sparrow_frame_to_json).collect(),
                })
                .collect(),
        ];
        let note_splash = NoteSplashSnapshotJson {
            enabled: ns.enabled,
            has_custom_atlas: ns.has_custom_atlas(),
            skin_name: ns.skin_name.clone(),
            format_label: ns.format_label.clone(),
            image_path: ns
                .image_path
                .as_ref()
                .map(|p| p.to_string_lossy().into_owned()),
            raw_image_path: ns
                .raw_image_path
                .as_ref()
                .map(|p| p.to_string_lossy().into_owned()),
            xml_name: ns
                .xml_path
                .as_ref()
                .and_then(|p| p.file_name())
                .and_then(|n| n.to_str())
                .map(str::to_string),
            config_name: ns
                .config_path
                .as_ref()
                .and_then(|p| p.file_name())
                .and_then(|n| n.to_str())
                .map(str::to_string),
            fps: ns.fps,
            scale: ns.scale,
            alpha: ns.alpha,
            offset_x: ns.offset_x,
            offset_y: ns.offset_y,
            tint_by_lane: ns.tint_by_lane,
            antialiasing: ns.antialiasing,
            total_variants: ns.total_variants(),
            total_frames: ns.total_frames(),
            lane_variants,
        };

        let opp_ent_rgb = self
            .project
            .stage
            .entities
            .iter()
            .find(|e| e.role == pulse_core::EntityRole::Opponent && e.visible)
            .or_else(|| {
                self.project
                    .stage
                    .entities
                    .iter()
                    .find(|e| e.role == pulse_core::EntityRole::Opponent)
            })
            .and_then(|e| e.healthbar_color);
        let plr_ent_rgb = self
            .project
            .stage
            .entities
            .iter()
            .find(|e| e.role == pulse_core::EntityRole::Player && e.visible)
            .or_else(|| {
                self.project
                    .stage
                    .entities
                    .iter()
                    .find(|e| e.role == pulse_core::EntityRole::Player)
            })
            .and_then(|e| e.healthbar_color);
        let eff_opp_rgb = self
            .project
            .opponent_healthbar_color_override
            .or(opp_ent_rgb)
            .unwrap_or([225, 29, 72]);
        let eff_plr_rgb = self
            .project
            .player_healthbar_color_override
            .or(plr_ent_rgb)
            .unwrap_or([34, 197, 94]);
        let custom_frame_ref = self
            .project
            .health_bar_image_path
            .as_ref()
            .or(self.project.health_bar_svg_path.as_ref());
        let health_bar = HealthBarConfigSnapshotJson {
            has_custom_frame: self.project.health_bar_image_path.is_some()
                || self.project.health_bar_svg_source.is_some(),
            is_raster: self.project.health_bar_image_path.is_some(),
            custom_frame_path: self
                .project
                .health_bar_image_path
                .as_ref()
                .map(|p| p.to_string_lossy().into_owned()),
            custom_frame_name: custom_frame_ref
                .and_then(|p| p.file_name())
                .and_then(|n| n.to_str())
                .map(str::to_string),
            fill_insets: self.project.health_bar_fill_insets,
            opponent_color_hex: pulse_core::format_rgb_hex(eff_opp_rgb),
            player_color_hex: pulse_core::format_rgb_hex(eff_plr_rgb),
            opponent_override_hex: self
                .project
                .opponent_healthbar_color_override
                .map(pulse_core::format_rgb_hex),
            player_override_hex: self
                .project
                .player_healthbar_color_override
                .map(pulse_core::format_rgb_hex),
            opponent_entity_color_hex: opp_ent_rgb.map(pulse_core::format_rgb_hex),
            player_entity_color_hex: plr_ent_rgb.map(pulse_core::format_rgb_hex),
        };

        let active_song_idx = if self.project.songs.is_empty() {
            0
        } else {
            self.project
                .active_song_index
                .min(self.project.songs.len() - 1)
        };
        let active_scene_idx = self.project.active_scene_index();
        let active_scenes_raw = self.project.active_song_scenes();
        let scenes: Vec<SongSceneSummaryJson> = active_scenes_raw
            .iter()
            .enumerate()
            .map(|(idx, sc)| {
                let is_active = idx == active_scene_idx;
                let entity_count = if is_active {
                    self.project.stage.entities.len()
                } else {
                    sc.stage.entities.len()
                };
                SongSceneSummaryJson {
                    index: idx,
                    id: sc.id.clone(),
                    name: sc.name.clone(),
                    entity_count,
                    is_active,
                }
            })
            .collect();

        let songs: Vec<WeekSongSummaryJson> = if self.project.songs.is_empty() {
            vec![WeekSongSummaryJson {
                index: 0,
                id: "song_1".to_string(),
                title: self.project.chart.title.clone(),
                bpm: self.project.chart.bpm,
                speed: self.project.chart.speed,
                note_count: self.project.chart.stats.total_notes,
                track_count: self.project.active_audio_count(),
                scene_count: scenes.len().max(1),
                active_scene_index: active_scene_idx,
                duration_ms: self.project.chart.stats.duration_ms,
                is_active: true,
            }]
        } else {
            self.project
                .songs
                .iter()
                .enumerate()
                .map(|(idx, s)| {
                    let is_active = idx == active_song_idx;
                    WeekSongSummaryJson {
                        index: idx,
                        id: s.id.clone(),
                        title: if is_active && !self.project.chart.title.trim().is_empty() {
                            self.project.chart.title.clone()
                        } else {
                            s.title.clone()
                        },
                        bpm: if is_active {
                            self.project.chart.bpm
                        } else {
                            s.chart.bpm
                        },
                        speed: if is_active {
                            self.project.chart.speed
                        } else {
                            s.chart.speed
                        },
                        note_count: if is_active {
                            self.project.chart.stats.total_notes
                        } else {
                            s.chart.stats.total_notes
                        },
                        track_count: if is_active {
                            self.project.active_audio_count()
                        } else {
                            s.active_audio_count()
                        },
                        scene_count: s.scenes.len().max(1),
                        active_scene_index: if is_active {
                            active_scene_idx
                        } else {
                            s.active_scene_index.min(s.scenes.len().saturating_sub(1))
                        },
                        duration_ms: if is_active {
                            self.project.chart.stats.duration_ms
                        } else {
                            s.chart.stats.duration_ms
                        },
                        is_active,
                    }
                })
                .collect()
        };

        let week_name = if self.project.week_name.trim().is_empty() {
            self.project.name.clone()
        } else {
            self.project.week_name.clone()
        };

        ProjectSnapshotJson {
            id: self.project.id.clone(),
            name: self.project.name.clone(),
            author: self.project.author.clone(),
            week_name,
            active_song_index: active_song_idx,
            active_scene_index: active_scene_idx,
            songs,
            scenes,
            dev_api_version: self.project.dev_api_version,
            current_dev_api_version: CURRENT_DEV_API_VERSION,
            dev_api_label: dev_api_label(self.project.dev_api_version),
            downscroll: self.project.downscroll,
            control_mode: control_mode_to_key(self.project.control_mode).to_string(),
            audio_offset_ms: self.project.audio_offset_ms,
            auto_audio_offset_ms: self.auto_audio_offset_ms,
            chart: ChartSnapshotJson {
                title: self.project.chart.title.clone(),
                bpm: self.project.chart.bpm,
                speed: self.project.chart.speed,
                needs_voices: self.project.chart.needs_voices,
                player1: self.project.chart.player1.clone(),
                player2: self.project.chart.player2.clone(),
                gf_version: self.project.chart.gf_version.clone(),
                stage: self.project.chart.stage.clone(),
                section_count: self.project.chart.sections.len(),
                total_notes: self.project.chart.stats.total_notes,
                player_notes: self.project.chart.stats.player_notes,
                opponent_notes: self.project.chart.stats.opponent_notes,
                sustain_notes: self.project.chart.stats.sustain_notes,
                duration_ms: self.project.chart.stats.duration_ms,
                density_buckets: self.project.chart.stats.density_buckets.clone(),
                source_path: self
                    .project
                    .chart_source_path
                    .as_ref()
                    .map(|p| p.to_string_lossy().into_owned()),
                intro_ui: ChartIntroUiSnapshotJson {
                    start_blackout: self.project.chart.intro_ui.start_blackout,
                    blackout_alpha: self.project.chart.intro_ui.blackout_alpha,
                    hide_hud: self.project.chart.intro_ui.hide_hud,
                    hide_arrows: self.project.chart.intro_ui.hide_arrows,
                    reveal_on_song_start: self.project.chart.intro_ui.reveal_on_song_start,
                    reveal_delay_ms: self.project.chart.intro_ui.reveal_delay_ms,
                    fade_sec: self.project.chart.intro_ui.fade_sec,
                },
                sections: self
                    .project
                    .chart
                    .sections
                    .iter()
                    .map(|s| ChartSectionSnapshotJson {
                        index: s.index,
                        start_ms: s.start_ms,
                        length_in_steps: s.length_in_steps,
                        must_hit_section: s.must_hit_section,
                        bpm: s.bpm,
                        change_bpm: s.change_bpm,
                        alt_anim: s.alt_anim,
                        gf_section: s.gf_section,
                        camera_slot: s.camera_slot,
                    })
                    .collect(),
                notes: self
                    .project
                    .chart
                    .notes
                    .iter()
                    .map(|n| VisibleNoteJson {
                        id: n.id,
                        time_ms: n.time_ms,
                        direction: n.direction as u8,
                        is_player: n.is_player,
                        sustain_ms: n.sustain_ms,
                        head_hit: false,
                        note_type: n.note_type.clone(),
                        note_kind_code: NoteSpecialKind::from_str_loose(&n.note_type).code(),
                    })
                    .collect(),
                events: self
                    .project
                    .chart
                    .events
                    .iter()
                    .map(|e| ChartEventJson {
                        time_ms: e.time_ms,
                        name: e.name.clone(),
                        value1: e.value1.clone(),
                        value2: e.value2.clone(),
                    })
                    .collect(),
            },
            audio_tracks,
            stage_camera,
            stage_entities,
            scripts,
            arrow_skin_name: self.project.arrow_skin.skin_name.clone(),
            custom_arrow_paths,
            has_custom_png_arrow_skin: self.project.arrow_skin.has_custom_png_atlas(),
            health_bar_svg_path: custom_frame_ref.map(|p| p.to_string_lossy().into_owned()),
            health_bar,
            note_splash,
            preferred_render_backend: self.project.preferred_render_backend.as_key().to_string(),
            audio_adapt_enabled: self.project.audio_adapt_enabled,
            countdown_slots,
            dialogue,
            videos,
            last_compile_report,
            last_audio_adapt_report: self.last_audio_adapt_report.clone(),
        }
    }

    pub fn ok_response(&self, message: impl Into<String>) -> String {
        let res = ActionResultJson {
            ok: true,
            message: message.into(),
            data: Some(self.build_snapshot()),
        };
        serde_json::to_string(&res).unwrap_or_else(|_| "{}".to_string())
    }

    pub fn err_response(&self, message: impl Into<String>) -> String {
        let res = ActionResultJson {
            ok: false,
            message: message.into(),
            data: Some(self.build_snapshot()),
        };
        serde_json::to_string(&res).unwrap_or_else(|_| "{}".to_string())
    }
}
