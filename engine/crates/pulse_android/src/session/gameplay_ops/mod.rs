//! Archivo: engine/crates/pulse_android/src/session/gameplay_ops/mod.rs
//! Propósito: Coordinador modular del ciclo de compilación en caliente y gameplay en tiempo real.
//! Divide la lógica en submódulos especializados:
//! - `hot_compile_ops`: Compilación incremental en caché (`manifest.json`), WebP lossless y WAV mix.
//! - `audio_adapt_ops`: Sondeo hardware + EBU R128 + FFT + Biquad/Rubato hacia WAV adaptado.
//! - `script_sync`: Sincronización Lua/QuickJS, tweens, timers y comandos `ScriptCommand`.
//! - `simulation`: Simulación por frame (`step_gameplay_internal`) y evaluación de notas/sustain.
//! - `packet_encoder`: Serialización JSON y binaria `BFGP` v2 sin asignaciones por frame.

mod audio_adapt_ops;
mod hot_compile_ops;
mod packet_encoder;
mod script_sync;
mod simulation;

use super::persistence_ops::sanitize_project_id;
use super::{EngineSession, GameplayRuntimeState, StrumOverrideState};
use crate::session::trigger_character_anim;
use pulse_audio::StreamingAudioSource;
use pulse_core::disk_cache::{evict_lru_subdirs, touch_dir_last_used};
use pulse_core::frame_memory::{FrameBumpArena, NoteSlidingWindow};
use pulse_core::hot_compile::{
    DeviceResourceTier, analyze_reused_entity_ids, hot_compile_project_to_dir,
};
use pulse_core::project::{MAX_AUDIO_TRACKS, ProjectVideoClip, ProjectVideosConfig, VideoLayer};
use pulse_core::project::dialogue::{DialogueConfig, DialogueSide};
use pulse_core::sparrow::CharacterAnimKind;
use pulse_core::{EntityRole, MobileControlMode, StageEntity, StageScene};
use pulse_scripting::ModScriptRuntime;
use script_sync::sync_script_host_state;
use std::collections::{HashMap, HashSet, VecDeque};
use std::sync::atomic::Ordering;

pub const BINARY_FRAME_MAGIC: u32 = 0x4246_4750; // "BFGP"
pub const BINARY_HEADER_SIZE: usize = 168;
pub const BINARY_ENTITY_SIZE: usize = 64;
pub const BINARY_NOTE_SIZE: usize = 28;
pub const BINARY_STRUM_SIZE: usize = 20;

impl EngineSession {
    /// Inicializa la sesión de gameplay: instancia VMs Lua/QuickJS, abre el streaming WAV
    /// (liberando pistas PCM de la RAM del editor) y arranca la cuenta regresiva al BPM.
    pub fn start_gameplay(&mut self) -> String {
        self.gameplay = None;
        self.project.ensure_camera_script();
        self.project.ensure_stage_events_script();
        self.project.ensure_ui_blackout_script();
        self.project.stage.camera.ensure_default_cameras();
        self.project
            .stage
            .apply_camera_config(self.project.stage.camera.clone());
        self.project.stage.camera_shake = 0.0;

        let out_dir = self.active_compiled_cache_dir();
        self.project.sync_active_song_from_fields();
        let bundle = if let Some(b) = self.compiled_bundle.clone() {
            if out_dir.is_dir() {
                touch_dir_last_used(&out_dir);
            }
            b
        } else {
            let compiled = hot_compile_project_to_dir(
                &self.project,
                DeviceResourceTier::Balanced,
                Some(&out_dir),
                |_, _| {},
            );
            touch_dir_last_used(&out_dir);
            let safe_active = sanitize_project_id(&self.project.id);
            let _ = evict_lru_subdirs(
                &self.compiled_cache_root_dir(),
                self.cache_budget().compiled_cache_bytes,
                &[&safe_active],
            );
            compiled
        };

        self.project
            .chart
            .notes
            .sort_by(|a, b| a.time_ms.total_cmp(&b.time_ms));
        self.project
            .chart
            .events
            .sort_by(|a, b| a.time_ms.total_cmp(&b.time_ms));

        let init_scene_idx = self.project.active_scene_index();
        let active_scene_ref = bundle
            .compiled_scenes
            .get(init_scene_idx)
            .or_else(|| bundle.compiled_scenes.first());
        let active_scene_index = if active_scene_ref.is_some() {
            init_scene_idx.min(bundle.compiled_scenes.len().saturating_sub(1))
        } else {
            0
        };
        let active_scene_name = active_scene_ref
            .map(|sc| sc.name.clone())
            .unwrap_or_else(|| "Escena 1".to_string());

        let active_player_id = bundle
            .active_entities
            .iter()
            .find(|e| e.role == EntityRole::Player && e.visible)
            .or_else(|| {
                bundle
                    .active_entities
                    .iter()
                    .find(|e| e.role == EntityRole::Player)
            })
            .map(|e| e.id.clone())
            .unwrap_or_default();

        let active_opponent_id = bundle
            .active_entities
            .iter()
            .find(|e| e.role == EntityRole::Opponent && e.visible)
            .or_else(|| {
                bundle
                    .active_entities
                    .iter()
                    .find(|e| e.role == EntityRole::Opponent)
            })
            .map(|e| e.id.clone())
            .unwrap_or_default();

        let mut reused_later_entities = analyze_reused_entity_ids(&self.project);
        for w in &bundle.timeline_windows {
            if w.reused_later {
                reused_later_entities.insert(w.entity_id.clone());
            }
        }

        let mut timeline_preload_queue: Vec<(f64, String)> = bundle
            .timeline_windows
            .iter()
            .filter_map(|w| w.preload_at_ms.map(|t| (t, w.entity_id.clone())))
            .collect();
        timeline_preload_queue.sort_by(|a, b| a.0.total_cmp(&b.0));

        let mut timeline_retire_queue: Vec<(f64, String)> = bundle
            .timeline_windows
            .iter()
            .filter_map(|w| w.retire_after_ms.map(|t| (t, w.entity_id.clone())))
            .collect();
        timeline_retire_queue.sort_by(|a, b| a.0.total_cmp(&b.0));

        let mut scene_preload_queue: Vec<(f64, usize)> = bundle
            .scene_timeline_windows
            .iter()
            .filter(|w| w.scene_index != active_scene_index)
            .filter_map(|w| w.preload_at_ms.map(|t| (t, w.scene_index)))
            .collect();
        scene_preload_queue.sort_by(|a, b| a.0.total_cmp(&b.0));

        if self.compiled_texture_paths.is_empty() && !bundle.compiled_texture_paths.is_empty() {
            for (entity_id, path) in &bundle.compiled_texture_paths {
                self.compiled_texture_paths
                    .insert(entity_id.clone(), path.to_string_lossy().into_owned());
            }
        }
        let runtime_texture_pages: HashMap<String, Vec<String>> =
            if !self.compiled_texture_pages.is_empty() {
                self.compiled_texture_pages.clone()
            } else {
                bundle
                    .compiled_texture_pages
                    .iter()
                    .map(|(id, pages)| {
                        (
                            id.clone(),
                            pages
                                .iter()
                                .map(|p| p.to_string_lossy().into_owned())
                                .collect(),
                        )
                    })
                    .collect()
            };
        if self.compiled_texture_pages.is_empty() && !runtime_texture_pages.is_empty() {
            self.compiled_texture_pages = runtime_texture_pages.clone();
        }
        if self.texture_pixel_formats.is_empty() && !bundle.texture_pixel_formats.is_empty() {
            for (id, fmt) in &bundle.texture_pixel_formats {
                self.texture_pixel_formats
                    .insert(id.clone(), fmt.as_key().to_string());
            }
        }
        if self.compiled_countdown_paths.is_empty() && !bundle.compiled_countdown_paths.is_empty() {
            for (slot_idx, path) in &bundle.compiled_countdown_paths {
                self.compiled_countdown_paths
                    .insert(slot_idx.to_string(), path.to_string_lossy().into_owned());
            }
        }
        if self.compiled_icon_normal_paths.is_empty()
            && !bundle.compiled_icon_normal_paths.is_empty()
        {
            for (id, path) in &bundle.compiled_icon_normal_paths {
                self.compiled_icon_normal_paths
                    .insert(id.clone(), path.to_string_lossy().into_owned());
            }
        }
        if self.compiled_icon_losing_paths.is_empty()
            && !bundle.compiled_icon_losing_paths.is_empty()
        {
            for (id, path) in &bundle.compiled_icon_losing_paths {
                self.compiled_icon_losing_paths
                    .insert(id.clone(), path.to_string_lossy().into_owned());
            }
        }
        if self.compiled_icon_winning_paths.is_empty()
            && !bundle.compiled_icon_winning_paths.is_empty()
        {
            for (id, path) in &bundle.compiled_icon_winning_paths {
                self.compiled_icon_winning_paths
                    .insert(id.clone(), path.to_string_lossy().into_owned());
            }
        }
        if self.compiled_splash_path.is_none() && bundle.compiled_splash_path.is_some() {
            self.compiled_splash_path = bundle.compiled_splash_path.clone();
        }
        if self.compiled_health_bar_path.is_none() && bundle.compiled_health_bar_path.is_some() {
            self.compiled_health_bar_path = bundle.compiled_health_bar_path.clone();
        }
        if self.last_timeline_windows.is_empty() && !bundle.timeline_windows.is_empty() {
            self.last_timeline_windows = bundle.timeline_windows.clone();
        }
        if self.last_scene_timeline_windows.is_empty() && !bundle.scene_timeline_windows.is_empty() {
            self.last_scene_timeline_windows = bundle.scene_timeline_windows.clone();
        }

        let (cam0_x, cam0_y, cam0_zoom, _) = self.project.stage.resolve_camera_slot_target(
            0,
            &active_player_id,
            &active_opponent_id,
        );
        let (clamped_x, clamped_y) =
            self.project
                .stage
                .clamp_camera_to_background(cam0_x, cam0_y, cam0_zoom);
        self.project.stage.camera_x = clamped_x;
        self.project.stage.camera_y = clamped_y;
        self.project.stage.camera_base_zoom = cam0_zoom;
        self.project.stage.camera_zoom = cam0_zoom;

        let (mut runtime, script_errors) =
            ModScriptRuntime::load_from_scripts(&bundle.optimized_scripts);
        let (_, initial_must_hit, initial_gf_section, _) =
            self.project.chart.camera_state_at_ms(0.0);
        let default_strums = [StrumOverrideState::default(); 8];

        self.audio_engine.mixer.pause();
        self.audio_engine.mixer.clear_gameover_sfx();
        self.audio_engine.mixer.clear_stream_source();
        self.audio_engine.ensure_started();

        let compiled_audio = self
            .adapted_audio_path
            .clone()
            .or_else(|| self.compiled_audio_path.clone())
            .or_else(|| bundle.report.compiled_audio_path.clone());
        let mut using_stream = false;
        if let Some(wav_path) = compiled_audio {
            if wav_path.exists() {
                if let Ok(stream) = StreamingAudioSource::open(&wav_path) {
                    self.audio_engine.mixer.set_stream_source(Some(stream));
                    self.audio_engine.mixer.clear_tracks();
                    for slot in 0..MAX_AUDIO_TRACKS {
                        self.decoded_tracks[slot] = None;
                    }
                    using_stream = true;
                }
            }
        }

        let any_audio = using_stream || self.project.active_audio_count() > 0;
        self.audio_engine
            .mixer
            .use_demo_synth
            .store(!any_audio, Ordering::Relaxed);
        self.audio_engine.mixer.demo_bpm_bits.store(
            (self.project.chart.bpm as f32).to_bits(),
            Ordering::Relaxed,
        );
        for (slot, cfg) in self.project.audio_tracks.iter().enumerate() {
            self.audio_engine.mixer.configs[slot].set_gain(cfg.gain);
            self.audio_engine.mixer.configs[slot]
                .muted
                .store(cfg.muted, Ordering::Relaxed);
            self.audio_engine.mixer.configs[slot]
                .duck_on_miss
                .store(cfg.duck_on_player_miss, Ordering::Relaxed);
        }
        let intro_video_active = self.project.videos.intro.has_playable_file();
        let dialogue_active = !intro_video_active && self.project.dialogue.is_active_at_start();
        if !intro_video_active && !dialogue_active {
            self.audio_engine
                .mixer
                .start_countdown(self.project.chart.bpm);
            self.audio_engine.mixer.play();
        }

        let init_opp_rgb = bundle
            .active_entities
            .iter()
            .find(|e| e.id == active_opponent_id)
            .and_then(|e| e.healthbar_color);
        let init_plr_rgb = bundle
            .active_entities
            .iter()
            .find(|e| e.id == active_player_id)
            .and_then(|e| e.healthbar_color);
        let init_opp_argb = pulse_core::rgb_to_argb_u32(
            self.project
                .opponent_healthbar_color_override
                .or(init_opp_rgb)
                .unwrap_or([225, 29, 72]),
        );
        let init_plr_argb = pulse_core::rgb_to_argb_u32(
            self.project
                .player_healthbar_color_override
                .or(init_plr_rgb)
                .unwrap_or([34, 197, 94]),
        );

        sync_script_host_state(
            &runtime.state,
            &self.project.stage,
            &bundle.active_entities,
            &[],
            &active_player_id,
            &active_opponent_id,
            &default_strums,
            self.audio_engine.mixer.position_ms(),
            self.project.chart.bpm.max(40.0),
            initial_must_hit,
            initial_gf_section,
            0,
            0.5,
            0,
            0,
            0,
            0,
            100.0,
            self.project.chart.speed,
            self.project.downscroll,
            true,
            1.0,
            1.0,
            true,
            1.0,
            0.0,
            0.0,
            Some(init_opp_argb),
            Some(init_plr_argb),
            true,
            1.0,
            0.0,
            intro_video_active,
            false,
        );
        runtime.call_on_create();

        let note_len = self.project.chart.notes.len();
        let mut gp = GameplayRuntimeState {
            bundle,
            compiled_texture_paths: self.compiled_texture_paths.clone(),
            compiled_texture_pages: runtime_texture_pages,
            runtime,
            script_errors,
            note_window: NoteSlidingWindow::new(note_len),
            frame_arena: FrameBumpArena::new(16 * 1024),
            visible_note_scratch: Vec::with_capacity(128),
            step_entities_scratch: Vec::with_capacity(16),
            step_notes_scratch: Vec::with_capacity(128),
            strum_overrides: default_strums,
            dynamic_items: Vec::new(),
            active_tweens: Vec::new(),
            active_timers: Vec::new(),
            score: 0,
            combo: 0,
            max_combo: 0,
            hits: 0,
            misses: 0,
            accuracy_sum: 0.0,
            judged_count: 0,
            accuracy_pct: 100.0,
            health: 0.5,
            last_judgement: if intro_video_active {
                "Video intro".to_string()
            } else if dialogue_active {
                "Diálogo".to_string()
            } else {
                "¡Prepárate!".to_string()
            },
            last_rating_code: 0,
            rating_event_id: 0,
            splash_event_id: 0,
            splash_lane: 0,
            splash_lanes_mask: 0,
            hud_visible: true,
            hud_opacity: 1.0,
            hud_zoom: 1.0,
            health_bar_visible: true,
            health_bar_alpha: 1.0,
            health_bar_offset_x: 0.0,
            health_bar_offset_y: 0.0,
            script_health_bar_opp_color: None,
            script_health_bar_plr_color: None,
            project_opp_health_bar_color_override: self.project.opponent_healthbar_color_override,
            project_plr_health_bar_color_override: self.project.player_healthbar_color_override,
            health_bar_revision: 1,
            last_binary_health_bar_revision: 0,
            arrows_visible: true,
            arrows_opacity: 1.0,
            screen_blackout_alpha: 0.0,
            active_player_id,
            active_opponent_id,
            active_camera_slot: 0,
            camera_slot_zoom_override: None,
            camera_follow_lock: None,
            camera_gf_override: false,
            camera_offset_override: [0.0, 0.0],
            last_section_idx: -1,
            last_cam_beat_bucket: -1,
            flash_color_argb: 0xFFFFFFFF,
            flash_alpha: 0.0,
            flash_decay_per_sec: 1.0,
            flash_over_hud: false,
            preload_requested_entities: HashSet::new(),
            retired_entities: HashSet::new(),
            reused_later_entities,
            active_scroll_speed: self.project.chart.speed.max(0.5),
            active_downscroll: self.project.downscroll
                || self.project.control_mode == MobileControlMode::TapArrows,
            song_started: false,
            last_beat: -10,
            last_step: -40,
            next_event_idx: 0,
            next_preload_event_idx: 0,
            timeline_preload_queue,
            next_timeline_preload_idx: 0,
            timeline_retire_queue,
            next_timeline_retire_idx: 0,
            paused: false,
            finished: false,
            game_over: false,
            game_over_phase: 0,
            game_over_timer_sec: 0.0,
            botplay: false,
            practice_mode: false,
            dialogue_active,
            dialogue_index: 0,
            video_active: intro_video_active,
            video_phase: if intro_video_active { 1 } else { 0 },
            video_layer: if intro_video_active { 2 } else { 1 },
            video_pause_song: intro_video_active,
            video_skip_allowed: if intro_video_active {
                self.project.videos.intro.skip_allowed
            } else {
                true
            },
            video_mute_audio: if intro_video_active {
                self.project.videos.intro.mute_audio
            } else {
                false
            },
            video_loop: false,
            video_fit_16_9: if intro_video_active {
                self.project.videos.intro.fit_16_9
            } else {
                true
            },
            video_volume: if intro_video_active {
                self.project.videos.intro.volume
            } else {
                1.0
            },
            video_nonce: if intro_video_active { 1 } else { 0 },
            video_clip_id: if intro_video_active {
                "__intro__".to_string()
            } else {
                String::new()
            },
            video_file_path: if intro_video_active {
                self.project
                    .videos
                    .intro
                    .file_path
                    .as_ref()
                    .map(|p| p.to_string_lossy().into_owned())
                    .unwrap_or_default()
            } else {
                String::new()
            },
            preload_video_nonce: 0,
            preload_video_id: String::new(),
            preload_video_path: String::new(),
            intro_video_played: intro_video_active,
            outro_video_played: false,
            video_revision: if intro_video_active { 1 } else { 0 },
            last_binary_video_revision: if intro_video_active { u32::MAX } else { 0 },
            last_logs: Vec::new(),
            last_countdown_stage: -2,
            hud_revision: 1,
            last_binary_hud_revision: 0,
            active_scene_index,
            active_scene_name,
            scene_revision: 1,
            last_binary_scene_revision: 1,
            scene_preload_queue,
            next_scene_preload_idx: 0,
            requested_preload_scene_indices: HashSet::new(),
            pending_preload_scene_queue: VecDeque::new(),
            texture_pixel_formats: self.texture_pixel_formats.clone(),
            compiled_icon_normal_paths: self.compiled_icon_normal_paths.clone(),
            compiled_icon_losing_paths: self.compiled_icon_losing_paths.clone(),
            compiled_icon_winning_paths: self.compiled_icon_winning_paths.clone(),
        };

        if gp.dialogue_active {
            apply_dialogue_camera_focus(&mut gp, &self.project.stage, &self.project.dialogue);
        }

        // Drenar comandos emitidos por `onCreate()` (pantalla en negro, ocultar HUD/flechas, tweens)
        // antes de emitir el primer paquete binario/JSON del Frame 0.
        script_sync::drain_and_apply_script_commands(
            &mut gp,
            &mut self.project.stage,
            &self.project.videos,
            &mut self.audio_engine,
        );

        self.gameplay = Some(gp);
        self.step_gameplay(0.0, 0, 0)
    }

    /// Alterna el estado de pausa del gameplay y del reloj maestro AAudio.
    pub fn set_gameplay_paused(&mut self, paused: bool) -> String {
        if let Some(session) = self.gameplay.as_mut() {
            if session.game_over {
                return self.step_gameplay(0.0, 0, 0);
            }
            session.paused = paused;
            session.hud_revision = session.hud_revision.wrapping_add(1);
            if paused {
                self.audio_engine.mixer.pause();
            } else if !session.dialogue_active
                && !(session.video_active && session.video_pause_song)
                && session.video_phase != 1
                && session.video_phase != 3
            {
                self.audio_engine.ensure_started();
                self.audio_engine.mixer.play();
            }
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Finaliza de forma natural el video `.mp4` activo y continúa el flujo (diálogo, cuenta regresiva,
    /// reanudación de canción o pantalla de resultados al completar Outro).
    pub fn finish_active_video(&mut self) -> String {
        self.resolve_active_video_end(false);
        self.step_gameplay(0.0, 0, 0)
    }

    /// Salta el video `.mp4` activo si tiene permiso `skip_allowed`.
    pub fn skip_active_video(&mut self) -> String {
        self.resolve_active_video_end(true);
        self.step_gameplay(0.0, 0, 0)
    }

    fn resolve_active_video_end(&mut self, from_skip: bool) {
        let mut start_countdown_now = false;
        let mut resume_song_now = false;
        let mut pause_mixer_now = false;

        if let Some(session) = self.gameplay.as_mut() {
            if !session.video_active || (from_skip && !session.video_skip_allowed) {
                return;
            }
            let phase = session.video_phase;
            let was_paused_song = session.video_pause_song;

            session.video_active = false;
            session.video_phase = 0;
            session.video_pause_song = false;
            session.video_loop = false;
            session.video_clip_id.clear();
            session.video_file_path.clear();
            session.video_revision = session.video_revision.wrapping_add(1);
            session.hud_revision = session.hud_revision.wrapping_add(1);
            *session.runtime.state.video_playing.lock() = false;

            match phase {
                1 => {
                    if self.project.dialogue.is_active_at_start() {
                        session.dialogue_active = true;
                        session.dialogue_index = 0;
                        session.last_judgement = "Diálogo".to_string();
                        apply_dialogue_camera_focus(
                            session,
                            &self.project.stage,
                            &self.project.dialogue,
                        );
                    } else {
                        session.last_judgement = "¡Prepárate!".to_string();
                        start_countdown_now = true;
                    }
                }
                2 => {
                    if was_paused_song
                        && !session.paused
                        && !session.dialogue_active
                        && !session.game_over
                        && !session.finished
                    {
                        resume_song_now = true;
                    }
                }
                3 => {
                    session.finished = true;
                    pause_mixer_now = true;
                }
                _ => {}
            }
        }

        if pause_mixer_now {
            self.audio_engine.mixer.pause();
        } else if start_countdown_now {
            self.audio_engine.ensure_started();
            self.audio_engine
                .mixer
                .start_countdown(self.project.chart.bpm);
            if self.gameplay.as_ref().is_some_and(|g| !g.paused) {
                self.audio_engine.mixer.play();
            }
        } else if resume_song_now {
            self.audio_engine.ensure_started();
            self.audio_engine.mixer.play();
        }
    }

    /// Avanza a la siguiente línea del diálogo previo a la canción; al finalizar arranca la cuenta regresiva BPM.
    pub fn advance_dialogue(&mut self) -> String {
        let mut finish_dialogue = false;
        if let Some(session) = self.gameplay.as_mut() {
            if session.dialogue_active && !session.paused && !session.finished && !session.game_over
            {
                let next_idx = session.dialogue_index + 1;
                if next_idx < self.project.dialogue.lines.len() {
                    session.dialogue_index = next_idx;
                    apply_dialogue_camera_focus(session, &self.project.stage, &self.project.dialogue);
                    session.hud_revision = session.hud_revision.wrapping_add(1);
                } else {
                    session.dialogue_active = false;
                    session.dialogue_index = 0;
                    session.camera_gf_override = false;
                    session.last_judgement = "¡Prepárate!".to_string();
                    session.hud_revision = session.hud_revision.wrapping_add(1);
                    finish_dialogue = true;
                }
            }
        }
        if finish_dialogue {
            self.audio_engine.ensure_started();
            self.audio_engine
                .mixer
                .start_countdown(self.project.chart.bpm);
            if self.gameplay.as_ref().is_some_and(|g| !g.paused) {
                self.audio_engine.mixer.play();
            }
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Salta el diálogo completo (si `skip_allowed` está activo) e inicia inmediatamente "2, 1, ¡YA!".
    pub fn skip_dialogue(&mut self) -> String {
        let mut finish_dialogue = false;
        if let Some(session) = self.gameplay.as_mut() {
            if session.dialogue_active
                && self.project.dialogue.skip_allowed
                && !session.paused
                && !session.finished
                && !session.game_over
            {
                session.dialogue_active = false;
                session.dialogue_index = 0;
                session.camera_gf_override = false;
                session.last_judgement = "¡Prepárate!".to_string();
                session.hud_revision = session.hud_revision.wrapping_add(1);
                finish_dialogue = true;
            }
        }
        if finish_dialogue {
            self.audio_engine.ensure_started();
            self.audio_engine
                .mixer
                .start_countdown(self.project.chart.bpm);
            if self.gameplay.as_ref().is_some_and(|g| !g.paused) {
                self.audio_engine.mixer.play();
            }
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Configura modos de depuración en gameplay (`botplay` y `practice_mode`).
    pub fn set_gameplay_debug(&mut self, botplay: bool, practice_mode: bool) -> String {
        if let Some(session) = self.gameplay.as_mut() {
            session.botplay = botplay;
            session.practice_mode = practice_mode;
            if practice_mode && session.health < 0.02 {
                session.health = 0.02;
            }
            session.hud_revision = session.hud_revision.wrapping_add(1);
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Dispara manualmente el estado de Game Over (útil desde scripts o menú Debug).
    pub fn trigger_game_over(&mut self) -> String {
        if let Some(session) = self.gameplay.as_mut() {
            enter_game_over(session, &self.audio_engine);
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Inicia la fase de confirmación (`DeathConfirm`) tras tocar la pantalla en Game Over.
    pub fn confirm_game_over_retry(&mut self) -> String {
        if let Some(session) = self.gameplay.as_mut() {
            if session.game_over && session.game_over_phase != 3 {
                session.game_over_phase = 3;
                session.game_over_timer_sec = 0.0;
                session.last_judgement = "¡Reintentando!".to_string();
                session.hud_revision = session.hud_revision.wrapping_add(1);
                trigger_character_anim(
                    &mut session.bundle.active_entities,
                    EntityRole::Player,
                    &session.active_player_id,
                    CharacterAnimKind::DeathConfirm,
                );
            }
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Reinicia la partida desde cero conservando las banderas activas de Debug (`botplay`/`practice_mode`).
    pub fn restart_gameplay(&mut self) -> String {
        let (prev_botplay, prev_practice) = self
            .gameplay
            .as_ref()
            .map(|g| (g.botplay, g.practice_mode))
            .unwrap_or((false, false));
        let _ = self.start_gameplay();
        if let Some(session) = self.gameplay.as_mut() {
            session.botplay = prev_botplay;
            session.practice_mode = prev_practice;
            session.hud_revision = session.hud_revision.wrapping_add(1);
        }
        self.step_gameplay(0.0, 0, 0)
    }

    /// Marca reproducción de una sola canción (desactiva el modo Semana secuencial).
    pub fn prepare_single_song_gameplay(&mut self) -> String {
        self.project.ensure_week_initialized();
        self.project.sync_active_song_from_fields();
        self.week_play_mode = false;
        self.week_cumulative_score = 0;
        self.week_cumulative_misses = 0;
        self.week_cumulative_hits = 0;
        self.week_songs_completed = 0;
        self.ok_response("Listo para reproducir canción individual")
    }

    /// Inicia el modo **Semana** desde la Canción 1, reiniciando los acumuladores de puntuación
    /// y seleccionando la primera canción si no estaba activa.
    pub fn start_week_gameplay(&mut self) -> String {
        self.project.ensure_week_initialized();
        self.project.sync_active_song_from_fields();
        self.week_play_mode = true;
        self.week_cumulative_score = 0;
        self.week_cumulative_misses = 0;
        self.week_cumulative_hits = 0;
        self.week_songs_completed = 0;
        if self.project.active_song_index != 0 {
            let _ = self.project.select_song(0);
            self.invalidate_compiled_bundle();
            self.reload_project_audio_tracks();
            self.sync_mixer_chart_duration();
            self.save_active_project_now();
        }
        self.ok_response(format!(
            "Semana '{}' lista ({} canciones)",
            self.project.week_name,
            self.project.songs.len()
        ))
    }

    /// Acumula los resultados de la canción recién completada y avanza a la siguiente canción
    /// de la Semana manteniendo activo `week_play_mode` para que Kotlin recompile y arranque.
    pub fn advance_week_next_song(&mut self) -> String {
        self.audio_engine.mixer.pause();
        self.audio_engine.mixer.clear_gameover_sfx();
        self.audio_engine.mixer.clear_stream_source();
        if let Some(gp) = self.gameplay.take() {
            if self.week_play_mode {
                self.week_cumulative_score += gp.score;
                self.week_cumulative_misses += gp.misses;
                self.week_cumulative_hits += gp.hits;
                self.week_songs_completed += 1;
            }
        }
        // Restaurar la escena original del editor antes de saltar a la siguiente canción
        self.project.load_active_song_to_fields();

        let next_idx = self.project.active_song_index + 1;
        if next_idx >= self.project.songs.len() {
            self.week_play_mode = false;
            return self.err_response("Semana completada: no hay más canciones");
        }
        if let Err(err) = self.project.select_song(next_idx) {
            self.week_play_mode = false;
            return self.err_response(err);
        }
        self.week_play_mode = true;
        self.invalidate_compiled_bundle();
        self.reload_project_audio_tracks();
        self.sync_mixer_chart_duration();
        self.save_active_project_now();
        let next_title = self
            .project
            .active_song()
            .map(|s| s.title.clone())
            .unwrap_or_else(|| format!("Canción {}", next_idx + 1));
        self.ok_response(format!(
            "Siguiente canción ({}/{}): {}",
            next_idx + 1,
            self.project.songs.len(),
            next_title
        ))
    }

    /// Finaliza el gameplay, cierra el streaming de disco, restaura el escenario original de la canción
    /// (por si scripts cambiaron de escena en vivo) y recarga las pistas PCM del editor.
    pub fn stop_gameplay(&mut self) -> String {
        self.audio_engine.mixer.pause();
        self.audio_engine.mixer.clear_gameover_sfx();
        self.audio_engine.mixer.clear_stream_source();
        self.gameplay = None;
        self.week_play_mode = false;
        self.week_cumulative_score = 0;
        self.week_cumulative_misses = 0;
        self.week_cumulative_hits = 0;
        self.week_songs_completed = 0;
        self.project.load_active_song_to_fields();
        if self.project.active_audio_count() > 0
            && self.decoded_tracks.iter().all(|t| t.is_none())
        {
            self.reload_project_audio_tracks();
        }
        self.ok_response("Partida finalizada")
    }
}

/// Cambia en caliente el escenario activo durante la partida hacia otra escena compilada de
/// la canción actual (por nombre, id o índice base 0; también acepta `#N` base 1).
pub(in crate::session::gameplay_ops) fn switch_gameplay_scene(
    session: &mut GameplayRuntimeState,
    stage: &mut StageScene,
    target: &str,
) -> bool {
    let scene_count = session.bundle.compiled_scenes.len();
    if scene_count <= 1 {
        return false;
    }
    let trimmed = target.trim();
    if trimmed.is_empty() {
        return false;
    }

    let resolved_idx = session
        .bundle
        .compiled_scenes
        .iter()
        .position(|sc| sc.id == trimmed)
        .or_else(|| {
            session
                .bundle
                .compiled_scenes
                .iter()
                .position(|sc| sc.name.eq_ignore_ascii_case(trimmed))
        })
        .or_else(|| {
            if let Some(rest) = trimmed.strip_prefix('#') {
                if let Ok(one_based) = rest.trim().parse::<usize>() {
                    return Some(one_based.saturating_sub(1).min(scene_count - 1));
                }
            }
            if let Ok(num) = trimmed.parse::<isize>() {
                if num >= 0 {
                    return Some((num as usize).min(scene_count - 1));
                }
            }
            None
        });

    let Some(target_idx) = resolved_idx else {
        return false;
    };
    if target_idx == session.active_scene_index {
        return false;
    }

    let next_scene = session.bundle.compiled_scenes[target_idx].clone();
    session.active_scene_index = target_idx;
    session.active_scene_name = next_scene.name;
    session.scene_revision = session.scene_revision.wrapping_add(1);
    session.requested_preload_scene_indices.insert(target_idx);
    session
        .pending_preload_scene_queue
        .retain(|&idx| idx != target_idx);

    session.bundle.active_entities = next_scene.active_entities;
    session.compiled_texture_paths = next_scene
        .compiled_texture_paths
        .iter()
        .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
        .collect();
    session.compiled_texture_pages = next_scene
        .compiled_texture_pages
        .iter()
        .map(|(k, pages)| {
            (
                k.clone(),
                pages
                    .iter()
                    .map(|p| p.to_string_lossy().into_owned())
                    .collect(),
            )
        })
        .collect();
    session.texture_pixel_formats = next_scene
        .texture_pixel_formats
        .iter()
        .map(|(k, fmt)| (k.clone(), fmt.as_key().to_string()))
        .collect();
    session.compiled_icon_normal_paths = next_scene
        .compiled_icon_normal_paths
        .iter()
        .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
        .collect();
    session.compiled_icon_losing_paths = next_scene
        .compiled_icon_losing_paths
        .iter()
        .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
        .collect();
    session.compiled_icon_winning_paths = next_scene
        .compiled_icon_winning_paths
        .iter()
        .map(|(k, v)| (k.clone(), v.to_string_lossy().into_owned()))
        .collect();

    session.preload_requested_entities.clear();
    session.retired_entities.clear();

    session.active_player_id = session
        .bundle
        .active_entities
        .iter()
        .find(|e| e.role == EntityRole::Player && e.visible)
        .or_else(|| {
            session
                .bundle
                .active_entities
                .iter()
                .find(|e| e.role == EntityRole::Player)
        })
        .map(|e| e.id.clone())
        .unwrap_or_default();
    session.active_opponent_id = session
        .bundle
        .active_entities
        .iter()
        .find(|e| e.role == EntityRole::Opponent && e.visible)
        .or_else(|| {
            session
                .bundle
                .active_entities
                .iter()
                .find(|e| e.role == EntityRole::Opponent)
        })
        .map(|e| e.id.clone())
        .unwrap_or_default();

    stage.entities = session.bundle.active_entities.clone();
    stage.camera = next_scene.stage.camera;
    stage.camera.ensure_default_cameras();
    stage.apply_camera_config(stage.camera.clone());
    stage.vignette_color_argb = next_scene.stage.vignette_color_argb;
    stage.vignette_alpha = next_scene.stage.vignette_alpha;
    stage.vignette_width = next_scene.stage.vignette_width;
    stage.vignette_pulse = next_scene.stage.vignette_pulse;
    stage.vignette_over_hud = next_scene.stage.vignette_over_hud;
    session.camera_follow_lock = None;
    session.camera_gf_override = false;
    session.camera_offset_override = [0.0, 0.0];
    session.camera_slot_zoom_override = None;

    let max_slot = stage.camera.cameras.len().saturating_sub(1);
    session.active_camera_slot = session.active_camera_slot.min(max_slot);
    let (cam_x, cam_y, cam_zoom, _) = stage.resolve_camera_slot_target(
        session.active_camera_slot,
        &session.active_player_id,
        &session.active_opponent_id,
    );
    let (cx, cy) = stage.clamp_camera_to_background(cam_x, cam_y, cam_zoom);
    stage.camera_x = cx;
    stage.camera_y = cy;
    stage.camera_base_zoom = cam_zoom;
    stage.camera_zoom = cam_zoom;

    session.hud_revision = session.hud_revision.wrapping_add(1);
    session.health_bar_revision = session.health_bar_revision.wrapping_add(1);
    true
}

/// Activa el estado de Game Over pausando la música, disparando el sonido sintetizado y animando `DeathStart`.
pub(super) fn enter_game_over(
    session: &mut GameplayRuntimeState,
    audio_engine: &pulse_audio::AudioEngineHandle,
) {
    if session.game_over {
        return;
    }
    if session.video_active {
        session.video_active = false;
        session.video_phase = 0;
        session.video_pause_song = false;
        session.video_loop = false;
        session.video_clip_id.clear();
        session.video_file_path.clear();
        session.video_revision = session.video_revision.wrapping_add(1);
    }
    *session.runtime.state.video_playing.lock() = false;
    session.game_over = true;
    session.paused = false;
    session.game_over_phase = 1;
    session.game_over_timer_sec = 0.0;
    session.last_judgement = "Game Over".to_string();
    session.hud_revision = session.hud_revision.wrapping_add(1);
    audio_engine.mixer.pause();
    audio_engine.mixer.trigger_gameover_sfx();
    trigger_character_anim(
        &mut session.bundle.active_entities,
        EntityRole::Player,
        &session.active_player_id,
        CharacterAnimKind::DeathStart,
    );
    *session.runtime.state.game_over.lock() = true;
    session.runtime.call_on_game_over();
}

/// Solicita precarga anticipada (`MediaPlayer.prepareAsync`) de un clip `.mp4`.
pub(super) fn request_video_preload_clip(
    session: &mut GameplayRuntimeState,
    clip: &ProjectVideoClip,
) {
    let Some(path) = clip.file_path.as_ref().filter(|p| p.is_file()) else {
        return;
    };
    let path_str = path.to_string_lossy().into_owned();
    if session.preload_video_id == clip.id && session.preload_video_path == path_str {
        return;
    }
    session.preload_video_id = clip.id.clone();
    session.preload_video_path = path_str;
    session.preload_video_nonce = session.preload_video_nonce.wrapping_add(1).max(1);
    session.video_revision = session.video_revision.wrapping_add(1);
}

/// Inicia un clip `.mp4` dentro de la canción (`video_phase = 2`) desde scripts o eventos del chart.
#[allow(clippy::too_many_arguments)]
pub(super) fn activate_in_song_video(
    session: &mut GameplayRuntimeState,
    clip: &ProjectVideoClip,
    layer_override: Option<VideoLayer>,
    pause_song_override: Option<bool>,
    mute_audio_override: Option<bool>,
    loop_override: Option<bool>,
    skip_override: Option<bool>,
    fit_override: Option<bool>,
    volume_override: Option<f32>,
    audio_engine: &mut pulse_audio::AudioEngineHandle,
) {
    let Some(path) = clip.file_path.as_ref().filter(|p| p.is_file()) else {
        return;
    };
    let was_paused_by_video = session.video_active && session.video_pause_song;
    let pause_song = pause_song_override.unwrap_or(clip.default_pause_song);
    session.video_active = true;
    session.video_phase = 2;
    session.video_layer = layer_override.unwrap_or(clip.default_layer).as_code();
    session.video_pause_song = pause_song;
    session.video_mute_audio = mute_audio_override.unwrap_or(clip.default_mute_audio);
    session.video_loop = loop_override.unwrap_or(clip.default_loop);
    session.video_skip_allowed = skip_override.unwrap_or(clip.skip_allowed);
    session.video_fit_16_9 = fit_override.unwrap_or(clip.fit_16_9);
    session.video_volume = volume_override
        .unwrap_or(clip.volume)
        .clamp(0.0, 1.0);
    session.video_clip_id = clip.id.clone();
    session.video_file_path = path.to_string_lossy().into_owned();
    session.video_nonce = session.video_nonce.wrapping_add(1).max(1);
    session.video_revision = session.video_revision.wrapping_add(1);
    session.hud_revision = session.hud_revision.wrapping_add(1);
    *session.runtime.state.video_playing.lock() = true;
    if pause_song {
        audio_engine.mixer.pause();
    } else if was_paused_by_video
        && !session.paused
        && !session.dialogue_active
        && !session.game_over
        && !session.finished
    {
        audio_engine.ensure_started();
        audio_engine.mixer.play();
    }
}

/// Detiene el clip `.mp4` activo dentro de la canción y reanuda audio si el video la había pausado.
pub(super) fn stop_in_song_video(
    session: &mut GameplayRuntimeState,
    audio_engine: &mut pulse_audio::AudioEngineHandle,
) {
    if !session.video_active || session.video_phase != 2 {
        return;
    }
    let was_paused_song = session.video_pause_song;
    session.video_active = false;
    session.video_phase = 0;
    session.video_pause_song = false;
    session.video_loop = false;
    session.video_clip_id.clear();
    session.video_file_path.clear();
    session.video_revision = session.video_revision.wrapping_add(1);
    session.hud_revision = session.hud_revision.wrapping_add(1);
    *session.runtime.state.video_playing.lock() = false;
    if was_paused_song && !session.paused && !session.dialogue_active && !session.game_over && !session.finished {
        audio_engine.ensure_started();
        audio_engine.mixer.play();
    }
}

/// Interpreta eventos de chart `"Play Video"` y `"Stop Video"` en tiempo real.
pub(super) fn try_apply_chart_video_event(
    session: &mut GameplayRuntimeState,
    videos: &ProjectVideosConfig,
    audio_engine: &mut pulse_audio::AudioEngineHandle,
    name: &str,
    value1: &str,
    value2: &str,
) -> bool {
    let lower_name = name.trim().to_ascii_lowercase();
    if matches!(lower_name.as_str(), "stop video" | "stopvideo") {
        stop_in_song_video(session, audio_engine);
        return true;
    }
    if !matches!(
        lower_name.as_str(),
        "play video" | "playvideo" | "play mp4" | "video"
    ) {
        return false;
    }
    let Some(clip) = videos.find_clip(value1) else {
        return true;
    };
    let mut layer_ov: Option<VideoLayer> = None;
    let mut pause_ov: Option<bool> = None;
    let mut mute_ov: Option<bool> = None;
    let mut loop_ov: Option<bool> = None;
    let mut skip_ov: Option<bool> = None;
    let mut fit_ov: Option<bool> = None;
    let mut vol_ov: Option<f32> = None;

    for raw_part in value2.split([';', ',']) {
        let part = raw_part.trim();
        if part.is_empty() {
            continue;
        }
        if let Some((k, v)) = part.split_once('=') {
            let key = k.trim().to_ascii_lowercase();
            let val = v.trim();
            let flag = matches!(val.to_ascii_lowercase().as_str(), "1" | "true" | "si" | "sí" | "yes" | "on");
            match key.as_str() {
                "layer" | "capa" => layer_ov = Some(VideoLayer::from_str_loose(val)),
                "pause" | "pause_song" | "pausar" => pause_ov = Some(flag),
                "mute" | "mute_audio" | "silenciar" => mute_ov = Some(flag),
                "loop" | "bucle" => loop_ov = Some(flag),
                "skip" | "skip_allowed" | "saltar" => skip_ov = Some(flag),
                "fit" | "fit_16_9" => fit_ov = Some(flag),
                "vol" | "volume" | "volumen" => {
                    if let Ok(parsed) = val.parse::<f32>() {
                        if parsed.is_finite() {
                            vol_ov = Some(parsed.clamp(0.0, 1.0));
                        }
                    }
                }
                _ => {}
            }
        } else {
            let token = part.to_ascii_lowercase();
            match token.as_str() {
                "background" | "bg" | "above_stage" | "over_hud" | "hud" => {
                    layer_ov = Some(VideoLayer::from_str_loose(&token));
                }
                "pause" | "pausar" => pause_ov = Some(true),
                "mute" | "silenciar" => mute_ov = Some(true),
                "loop" | "bucle" => loop_ov = Some(true),
                "noskip" => skip_ov = Some(false),
                _ => {}
            }
        }
    }

    activate_in_song_video(
        session,
        clip,
        layer_ov,
        pause_ov,
        mute_ov,
        loop_ov,
        skip_ov,
        fit_ov,
        vol_ov,
        audio_engine,
    );
    true
}

/// Enfoca la cámara hacia el personaje que habla en la línea actual del diálogo previo.
pub(super) fn apply_dialogue_camera_focus(
    session: &mut GameplayRuntimeState,
    stage: &StageScene,
    dialogue: &DialogueConfig,
) {
    let Some(line) = dialogue.lines.get(session.dialogue_index) else {
        return;
    };
    let max_slot = stage.camera.cameras.len().saturating_sub(1);
    session.camera_follow_lock = None;
    session.camera_offset_override = [0.0, 0.0];
    match line.side {
        DialogueSide::Right => {
            session.camera_gf_override = false;
            session.active_camera_slot = 1.min(max_slot);
        }
        DialogueSide::Center => {
            session.camera_gf_override = true;
        }
        DialogueSide::Left => {
            session.camera_gf_override = false;
            session.active_camera_slot = 2.min(max_slot);
        }
    }
}

/// Determina si una entidad debe reiniciar/sincronizar su animación `Idle` al ritmo del BPM.
/// Incluye jugador, oponente y decoraciones de personaje tipo GF (`stage_speakers`,
/// descriptores con `loop: false` o nombres `gf`/`cabina`).
pub(super) fn is_beat_synced_idle_entity(ent: &StageEntity) -> bool {
    if matches!(ent.role, EntityRole::Player | EntityRole::Opponent) {
        return true;
    }
    if ent.role != EntityRole::Decoration {
        return false;
    }
    let id_low = ent.id.to_ascii_lowercase();
    let name_low = ent.display_name.to_ascii_lowercase();
    id_low == "stage_speakers"
        || id_low.contains("gf")
        || name_low.contains("gf")
        || name_low.contains("cabina")
        || name_low.contains("bocina")
        || ent.character_config_path.is_some()
        || ent.pending_character_desc.is_some()
        || ent.atlas.as_ref().is_some_and(|a| !a.is_idle_looped())
}

#[cfg(test)]
mod tests {
    use super::*;
    use pulse_core::sparrow::SparrowAtlas;

    #[test]
    fn binary_gameplay_packet_encodes_header_entities_notes_and_hud_strings() {
        let tmp = std::env::temp_dir().join("beatforge_bin_packet_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());
        let _ = session.start_gameplay();

        let mut tiny = [0u8; 32];
        let needed = session.step_gameplay_binary(0.016, 0, 0, &mut tiny);
        assert!(needed < -(BINARY_HEADER_SIZE as i32));

        let mut buf = vec![0u8; 32 * 1024];
        let written = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written >= BINARY_HEADER_SIZE as i32);

        let magic = u32::from_le_bytes(buf[0..4].try_into().unwrap());
        assert_eq!(magic, BINARY_FRAME_MAGIC);
        let flags = u32::from_le_bytes(buf[4..8].try_into().unwrap());
        assert_ne!(flags & 1, 0);
        assert_ne!(flags & (1 << 5), 0);

        let written_second = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_second > 0 && written_second <= written);
        let flags_second = u32::from_le_bytes(buf[4..8].try_into().unwrap());
        assert_eq!(flags_second & (1 << 5), 0);

        let _ = session.update_stage_camera_vignette(true, "#3B82F6", 0.68, 0.28, 0.40, true, false);
        let written_vig = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_vig >= BINARY_HEADER_SIZE as i32);
        let flags_vig = u32::from_le_bytes(buf[4..8].try_into().unwrap());
        assert_ne!(flags_vig & (1 << 14), 0);
        let vig_color = u32::from_le_bytes(buf[152..156].try_into().unwrap());
        let vig_alpha = f32::from_le_bytes(buf[156..160].try_into().unwrap());
        assert_eq!(vig_color, 0xFF3B82F6);
        assert!((vig_alpha - 0.68).abs() < 0.01);

        // Verificar que has_hb_packet (bit 15) no corrompe splash_lanes_mask (bits 20..23)
        if let Some(gp) = session.gameplay.as_mut() {
            gp.splash_event_id = 7;
            gp.splash_lanes_mask = 0b0101; // carriles 0 (Izquierda) y 2 (Arriba)
            gp.splash_lane = 0;
            gp.hud_revision = gp.hud_revision.wrapping_add(1);
        }
        let written_sp = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_sp >= BINARY_HEADER_SIZE as i32);
        let masks_sp = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_ne!(masks_sp & (1 << 15), 0);
        assert_eq!((masks_sp >> 20) & 0xF, 0b0101);

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn gf_decoration_syncs_idle_to_bpm_and_tap_arrows_forces_active_downscroll() {
        let tmp = std::env::temp_dir().join("beatforge_gf_downscroll_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());
        session.project.downscroll = false;
        session.project.control_mode = MobileControlMode::TapArrows;

        let gf_xml = r#"
        <TextureAtlas imagePath="GF_assets.png">
            <SubTexture name="GF Dancing Beat0000" x="0" y="0" width="120" height="140" />
            <SubTexture name="GF Dancing Beat0001" x="120" y="0" width="120" height="140" />
        </TextureAtlas>
        "#;
        let gf_atlas = SparrowAtlas::from_xml_str(gf_xml).unwrap();
        if let Some(gf_ent) = session
            .project
            .stage
            .entities
            .iter_mut()
            .find(|e| e.id == "stage_speakers")
        {
            gf_ent.atlas = Some(gf_atlas);
            assert!(is_beat_synced_idle_entity(gf_ent));
        }

        let _ = session.start_gameplay();
        let gp = session.gameplay.as_ref().unwrap();
        assert!(gp.active_downscroll);

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn optional_dialogue_holds_countdown_until_completed_or_skipped() {
        let tmp = std::env::temp_dir().join("beatforge_dialogue_flow_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());

        let _ = session.upsert_dialogue_line(
            -1,
            "dad",
            "Rival",
            "left",
            "Primera frase",
            "normal",
            "normal",
            0.04,
            "",
            "",
        );
        let _ = session.upsert_dialogue_line(
            -1,
            "bf",
            "Protagonista",
            "right",
            "Segunda frase",
            "excited",
            "shouting",
            0.03,
            "",
            "",
        );

        let step0 = session.start_gameplay();
        assert!(step0.contains("\"active\":true"));
        assert!(step0.contains("\"countdownStage\":-1"));
        assert!(step0.contains("Primera frase"));
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_active, true);

        // Despausar tras primer frame GLES no debe arrancar la música si el diálogo sigue abierto
        let _ = session.set_gameplay_paused(true);
        let _ = session.set_gameplay_paused(false);
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_active, true);

        let mut buf = vec![0u8; 32 * 1024];
        let written = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written >= BINARY_HEADER_SIZE as i32);
        let flags = u32::from_le_bytes(buf[4..8].try_into().unwrap());
        assert_ne!(flags & (1 << 5), 0);
        assert_ne!(flags & (1 << 15), 0);
        let packet_bytes = &buf[..(written as usize)];
        assert!(
            packet_bytes
                .windows("Primera frase".len())
                .any(|w| w == b"Primera frase")
        );

        let step1 = session.advance_dialogue();
        assert!(step1.contains("Segunda frase"));
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_index, 1);

        let written_second_line = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_second_line >= BINARY_HEADER_SIZE as i32);
        assert!(
            buf[..(written_second_line as usize)]
                .windows("Segunda frase".len())
                .any(|w| w == b"Segunda frase")
        );

        let step2 = session.advance_dialogue();
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_active, false);
        assert!(step2.contains("\"countdownStage\":0"));

        let written_after = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_after >= BINARY_HEADER_SIZE as i32);
        let flags_after = u32::from_le_bytes(buf[4..8].try_into().unwrap());
        assert_eq!(flags_after & (1 << 15), 0);

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn intro_video_holds_dialogue_and_outro_video_delays_finished_screen() {
        let tmp = std::env::temp_dir().join("beatforge_video_flow_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let _ = std::fs::create_dir_all(&tmp);

        let intro_mp4 = tmp.join("intro.mp4");
        let outro_mp4 = tmp.join("outro.mp4");
        let clip_mp4 = tmp.join("drop.mp4");
        std::fs::write(&intro_mp4, b"ftypmp42_intro").unwrap();
        std::fs::write(&outro_mp4, b"ftypmp42_outro").unwrap();
        std::fs::write(&clip_mp4, b"ftypmp42_drop").unwrap();

        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());
        let _ = session.import_intro_video(intro_mp4, "intro.mp4");
        let _ = session.import_outro_video(outro_mp4, "outro.mp4");
        let _ = session.import_video_clip(
            "drop_anim",
            "Drop",
            clip_mp4,
            "drop.mp4",
            "background",
            false,
            true,
            false,
            true,
            0.9,
            true,
        );
        let _ = session.upsert_dialogue_line(
            -1,
            "bf",
            "Protagonista",
            "right",
            "Despues de la intro",
            "normal",
            "normal",
            0.03,
            "",
            "",
        );

        let step0 = session.start_gameplay();
        assert!(step0.contains("\"video\":{\"active\":true"));
        assert!(step0.contains("\"phase\":1"));
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_active, false);

        // Paquete binario debe codificar flag video_active y extension tail
        let mut buf = vec![0u8; 32 * 1024];
        session.gameplay.as_mut().unwrap().last_binary_video_revision = 0;
        let n = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(n >= BINARY_HEADER_SIZE as i32);
        let masks = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_ne!(masks & (1 << 24), 0); // has_video_packet
        assert_ne!(masks & (1 << 25), 0); // video_active
        assert_eq!((masks >> 26) & 0x3, 1); // phase = 1 (intro)

        // Al terminar intro, entra diálogo antes del countdown
        let after_intro = session.finish_active_video();
        assert!(after_intro.contains("Despues de la intro"));
        assert_eq!(session.gameplay.as_ref().unwrap().video_active, false);
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_active, true);

        // Al saltar diálogo, inicia cuenta regresiva
        let after_dlg = session.skip_dialogue();
        assert_eq!(session.gameplay.as_ref().unwrap().dialogue_active, false);
        assert!(after_dlg.contains("\"countdownStage\":0"));

        // Evento de chart Play Video activa clip en capa background
        let gp = session.gameplay.as_mut().unwrap();
        let handled = try_apply_chart_video_event(
            gp,
            &session.project.videos,
            &mut session.audio_engine,
            "Play Video",
            "drop_anim",
            "layer=background;pause=0",
        );
        assert!(handled);
        assert!(gp.video_active);
        assert_eq!(gp.video_phase, 2);
        assert_eq!(gp.video_layer, 0);

        // Outro activo mediante finish_active_video debe marcar finished = true
        gp.video_phase = 3;
        gp.outro_video_played = true;
        let after_outro = session.finish_active_video();
        assert!(after_outro.contains("\"finished\":true"));

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn multi_clip_video_lookahead_and_out_of_order_events_switch_distinct_videos() {
        let tmp = std::env::temp_dir().join("beatforge_multi_video_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let _ = std::fs::create_dir_all(&tmp);

        let intro_mp4 = tmp.join("intro_scene.mp4");
        let clip_a_mp4 = tmp.join("flashback.mp4");
        let clip_b_mp4 = tmp.join("climax_transform.mp4");
        let outro_mp4 = tmp.join("outro_credits.mp4");
        std::fs::write(&intro_mp4, b"ftypmp42_intro").unwrap();
        std::fs::write(&clip_a_mp4, b"ftypmp42_clip_a").unwrap();
        std::fs::write(&clip_b_mp4, b"ftypmp42_clip_b").unwrap();
        std::fs::write(&outro_mp4, b"ftypmp42_outro").unwrap();

        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());
        let _ = session.import_intro_video(intro_mp4, "intro_scene.mp4");
        let _ = session.import_video_clip(
            "clip_one",
            "Flashback",
            clip_a_mp4,
            "flashback.mp4",
            "background",
            true,
            false,
            false,
            true,
            0.85,
            true,
        );
        let _ = session.import_video_clip(
            "clip_two",
            "Transformación Climax",
            clip_b_mp4,
            "climax_transform.mp4",
            "over_hud",
            false,
            true,
            false,
            false,
            0.5,
            true,
        );
        let _ = session.import_outro_video(outro_mp4, "outro_credits.mp4");

        // Limpiar eventos demo precargados y agregar 2 eventos fuera de orden cronológico para verificar ordenamiento por time_ms
        session.project.chart.events.clear();
        session.project.chart.add_event(
            2500.0,
            "Play Video",
            "clip_two",
            "layer=over_hud;pause=0",
        );
        session.project.chart.add_event(
            0.0,
            "Play Video",
            "clip_one",
            "layer=background;pause=1",
        );
        assert_eq!(session.project.chart.events.len(), 2);
        assert_eq!(session.project.chart.events[0].value1, "clip_one");
        assert_eq!(session.project.chart.events[1].value1, "clip_two");

        let _ = session.start_gameplay();
        assert_eq!(session.gameplay.as_ref().unwrap().video_phase, 1);

        // Termina el intro previo al conteo
        let _ = session.finish_active_video();
        assert!(!session.gameplay.as_ref().unwrap().video_active);

        // Durante el countdown (-1500ms), ambos eventos (0ms y 2500ms) están dentro de +4000ms:
        // lookahead debe precargar primero `clip_one` sin ser sobrescrito por `clip_two`.
        {
            let gp = session.gameplay.as_mut().unwrap();
            simulation::timeline_ram::advance_timeline_preload_and_retire(
                gp,
                &session.project.chart.events,
                &session.project.videos,
                -1500.0,
                120_000.0,
            );
            assert_eq!(gp.preload_video_id, "clip_one");
        }

        // Al disparar evento 0 (clip_one en pausa) e incrementar next_event_idx, la siguiente
        // iteración de precarga debe preparar automáticamente `clip_two`.
        {
            let gp = session.gameplay.as_mut().unwrap();
            let ev0 = &session.project.chart.events[0];
            assert!(try_apply_chart_video_event(
                gp,
                &session.project.videos,
                &mut session.audio_engine,
                &ev0.name,
                &ev0.value1,
                &ev0.value2,
            ));
            gp.next_event_idx = 1;
            assert!(gp.video_active);
            assert_eq!(gp.video_clip_id, "clip_one");
            assert!(gp.video_pause_song);
            let nonce_one = gp.video_nonce;

            simulation::timeline_ram::advance_timeline_preload_and_retire(
                gp,
                &session.project.chart.events,
                &session.project.videos,
                50.0,
                120_000.0,
            );
            assert_eq!(gp.preload_video_id, "clip_two");

            // Cambio directo desde clip pausado hacia segundo clip distinto sin pausa
            let ev1 = &session.project.chart.events[1];
            assert!(try_apply_chart_video_event(
                gp,
                &session.project.videos,
                &mut session.audio_engine,
                &ev1.name,
                &ev1.value1,
                &ev1.value2,
            ));
            assert!(gp.video_active);
            assert_eq!(gp.video_clip_id, "clip_two");
            assert!(!gp.video_pause_song);
            assert_eq!(gp.video_layer, 2);
            assert!(gp.video_nonce > nonce_one);
            assert!(
                gp.video_file_path.contains("clip_two") && gp.video_file_path.ends_with(".mp4"),
                "Ruta inesperada de clip activo: {}",
                gp.video_file_path
            );
            assert!(std::path::Path::new(&gp.video_file_path).is_file());
        }

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn health_bar_script_commands_encode_binary_packet_and_switch_character_color() {
        let tmp = std::env::temp_dir().join("beatforge_hb_packet_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());

        if let Some(opp) = session
            .project
            .stage
            .entities
            .iter_mut()
            .find(|e| e.role == EntityRole::Opponent)
        {
            opp.healthbar_color = Some([175, 102, 206]);
        }

        session.project.scripts.push(pulse_core::ScriptAsset {
            id: "hb_ctrl".to_string(),
            name: "hb_ctrl.lua".to_string(),
            language: pulse_core::ScriptLanguage::Lua,
            enabled: true,
            source_code: r##"
function onCreate()
    setHealthBarColors("#FF1122", "#33FF44")
    setHealthBarVisible(false)
    setHealthBarAlpha(0.75)
    setHealthBarOffset(18, -24)
end
"##
            .to_string(),
            precompiled_js: None,
            precompiled_bytecode: None,
        });

        let step0 = session.start_gameplay();
        assert!(step0.contains("\"healthBarVisible\":false"));
        let gp = session.gameplay.as_ref().unwrap();
        assert!(!gp.health_bar_visible);
        assert!((gp.health_bar_alpha - 0.75).abs() < 0.001);
        assert!((gp.health_bar_offset_x - 18.0).abs() < 0.01);
        assert!((gp.health_bar_offset_y + 24.0).abs() < 0.01);
        assert_eq!(gp.effective_health_bar_colors(), (0xFFFF_1122, 0xFF33_FF44));

        let mut buf = vec![0u8; 32 * 1024];
        let n = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(n > BINARY_HEADER_SIZE as i32);
        let masks = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_ne!(masks & (1 << 15), 0);

        let hb_off = (n as usize) - 21;
        assert_eq!(buf[hb_off] & 1, 0);
        assert_eq!(buf[hb_off] & (1 << 1), 1 << 1);
        assert_eq!(buf[hb_off] & (1 << 2), 1 << 2);
        let opp_argb = u32::from_le_bytes(buf[hb_off + 13..hb_off + 17].try_into().unwrap());
        let plr_argb = u32::from_le_bytes(buf[hb_off + 17..hb_off + 21].try_into().unwrap());
        assert_eq!(opp_argb, 0xFFFF_1122);
        assert_eq!(plr_argb, 0xFF33_FF44);

        let gp_mut = session.gameplay.as_mut().unwrap();
        gp_mut.script_health_bar_opp_color = None;
        gp_mut.script_health_bar_plr_color = None;
        let (fallback_opp, _) = gp_mut.effective_health_bar_colors();
        assert_eq!(fallback_opp, 0xFFAF_66CE);

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn mid_song_scene_switch_sets_binary_bit14_and_week_sequencer_advances_songs() {
        let tmp = std::env::temp_dir().join("beatforge_week_scene_runtime_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());

        // Crear Escena 2 desde cero (1 entidad fondo) y volver a Escena 1
        let _ = session.add_song_scene("Fase Oscura", -1);
        let _ = session.select_song_scene(0);
        let scene0_count = session.project.stage.entities.len();
        assert!(scene0_count >= 3);

        // Agregar Canción 2 a la Semana
        let _ = session.add_week_song("Duelo Eléctrico", true);
        let _ = session.select_week_song(0);
        assert_eq!(session.project.songs.len(), 2);

        // Iniciar Semana desde Canción 1
        let week_res = session.start_week_gameplay();
        assert!(week_res.contains("\"ok\":true"));
        assert!(session.week_play_mode);
        assert_eq!(session.project.active_song_index, 0);

        let compile_res = session.hot_compile(1);
        assert!(compile_res.contains("\"ok\":true"));
        let step0 = session.start_gameplay();
        assert!(step0.contains("\"weekMode\":true"));
        assert!(step0.contains("\"hasNextWeekSong\":true"));

        // Simular cambio de escena en vivo mediante switch_gameplay_scene
        {
            let gp = session.gameplay.as_mut().unwrap();
            assert_eq!(gp.active_scene_index, 0);
            let switched = switch_gameplay_scene(gp, &mut session.project.stage, "Fase Oscura");
            assert!(switched);
            assert_eq!(gp.active_scene_index, 1);
            assert_eq!(gp.bundle.active_entities.len(), 1);
        }

        let mut buf = vec![0u8; 32 * 1024];
        let written = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written >= BINARY_HEADER_SIZE as i32);
        let masks = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_ne!(masks & (1 << 14), 0);
        let scene_json = session.active_scene_snapshot_json();
        assert!(scene_json.contains("Fase Oscura"));

        // Avanzar a Canción 2 acumula estadísticas y cambia active_song_index = 1
        if let Some(gp) = session.gameplay.as_mut() {
            gp.score = 12500;
            gp.misses = 2;
        }
        let next_res = session.advance_week_next_song();
        assert!(next_res.contains("\"ok\":true"));
        assert!(session.week_play_mode);
        assert_eq!(session.project.active_song_index, 1);
        assert_eq!(session.week_cumulative_score, 12500);
        assert_eq!(session.week_cumulative_misses, 2);

        let _ = session.stop_gameplay();
        assert!(!session.week_play_mode);

        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn subscene_preload_lookahead_encodes_binary_bit13_and_fetches_scene_json() {
        let tmp = std::env::temp_dir().join("beatforge_subscene_preload_runtime_test");
        let _ = std::fs::remove_dir_all(&tmp);
        let mut session = EngineSession::new_with_dirs(tmp.clone(), tmp.clone());

        let _ = session.add_song_scene("Fase Oscura", -1);
        let _ = session.select_song_scene(0);
        let _ = session.add_chart_event(8000.0, "Change Scene", "Fase Oscura", "");

        let compile_res = session.hot_compile(1);
        assert!(compile_res.contains("\"ok\":true"));
        assert!(session
            .last_scene_timeline_windows
            .iter()
            .any(|w| w.scene_index == 1 && (w.preload_at_ms == Some(4000.0))));

        let _ = session.start_gameplay();
        let mut buf = vec![0u8; 32 * 1024];
        let written_early = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_early >= BINARY_HEADER_SIZE as i32);
        let masks_early = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_eq!(masks_early & (1 << 13), 0);

        {
            let gp = session.gameplay.as_mut().unwrap();
            simulation::timeline_ram::advance_timeline_preload_and_retire(
                gp,
                &session.project.chart.events,
                &session.project.videos,
                4050.0,
                120_000.0,
            );
            assert_eq!(gp.active_scene_index, 0);
            assert_eq!(gp.pending_preload_scene_queue.front().copied(), Some(1));
        }

        let written_preload = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_preload >= (BINARY_HEADER_SIZE + 2) as i32);
        let masks_preload = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_ne!(masks_preload & (1 << 13), 0);
        let tail_start = (written_preload as usize) - 2;
        let preload_idx = i16::from_le_bytes(buf[tail_start..tail_start + 2].try_into().unwrap());
        assert_eq!(preload_idx, 1);

        let scene1_json = session.scene_snapshot_json(1);
        assert!(scene1_json.contains("\"activeSceneIndex\":1"));
        assert!(scene1_json.contains("Fase Oscura"));
        assert_eq!(session.gameplay.as_ref().unwrap().active_scene_index, 0);

        // El siguiente paso binario no debe re-emitir bit 13 para la misma sub-escena
        let written_next = session.step_gameplay_binary(0.016, 0, 0, &mut buf);
        assert!(written_next >= BINARY_HEADER_SIZE as i32);
        let masks_next = u32::from_le_bytes(buf[12..16].try_into().unwrap());
        assert_eq!(masks_next & (1 << 13), 0);

        let _ = std::fs::remove_dir_all(&tmp);
    }
}
