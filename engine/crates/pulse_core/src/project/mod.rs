//! Archivo: engine/crates/pulse_core/src/project/mod.rs
//! Propósito: Punto de entrada modular del dominio `project` en `pulse_core`.
//! Reexporta la API pública completa (`ModProject`, `ScriptAsset`, `AudioTrackSlot`,
//! `CountdownAssetsConfig`, `CountdownStepAsset`, generadores/parsers de scripts maestros Lua
//! y constantes) preservando compatibilidad 100%.

mod camera_lua;
pub mod countdown;
pub mod dev_api;
pub mod dialogue;
mod lua_helpers;
mod models;
mod stage_events_lua;
mod ui_blackout_lua;
pub mod video;
pub mod week;

pub use camera_lua::{parse_camera_config_from_lua, render_camera_lua_script};
pub use countdown::{
    COUNTDOWN_STEP_COUNT, CountdownAssetsConfig, CountdownStepAsset, countdown_step_label,
    parse_countdown_sparrow_xml,
};
pub use dev_api::{
    CURRENT_DEV_API_VERSION, DevApiSpec, LEGACY_DEV_API_VERSION, dev_api_label, dev_api_spec,
    migrate_project_to_dev_api,
};
pub use dialogue::{
    DialogueBubbleAnim, DialogueBubbleAsset, DialogueConfig, DialogueLine, DialoguePortraitAnim,
    DialoguePortraitAsset, DialogueSide, export_psych_dialogue_json, humanize_speaker_name,
    normalize_dialogue_box_state, parse_dialogue_bubble_str, parse_dialogue_portrait_str,
    parse_dialogue_str, resolve_portrait_frames_by_prefix, sanitize_dialogue_portrait_id,
};
pub use models::{
    AudioTrackSlot, CAMERA_SCRIPT_ID, CAMERA_SCRIPT_NAME, MAX_AUDIO_TRACKS, MobileControlMode,
    ModProject, STAGE_EVENTS_SCRIPT_ID, STAGE_EVENTS_SCRIPT_NAME, ScriptAsset, ScriptLanguage,
    UI_BLACKOUT_SCRIPT_ID, UI_BLACKOUT_SCRIPT_NAME, current_epoch_ms,
};
pub use stage_events_lua::render_stage_events_lua_script;
pub use ui_blackout_lua::render_ui_blackout_lua_script;
pub use video::{ProjectVideoClip, ProjectVideosConfig, VideoLayer, VideoSlotConfig};
pub use week::{SongStageScene, WeekSong, next_unique_id};
