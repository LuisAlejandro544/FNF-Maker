//! Archivo: engine/crates/pulse_android/src/session/editor_ops/video_ops.rs
//! Propósito: Operaciones de edición e importación de videos `.mp4` en `EngineSession`:
//! - Asignación, limpieza y ajustes de video Intro (antes de iniciar) y Outro (al finalizar).
//! - Gestión de clips `.mp4` reutilizables (`assets/videos/`) para disparar en cualquier Step `#` o script.

use crate::session::{EngineSession, friendly_import_name};
use pulse_core::project::{ProjectVideoClip, VideoLayer, current_epoch_ms};
use std::path::PathBuf;

fn sanitize_clip_id(raw: &str) -> String {
    let cleaned: String = raw
        .trim()
        .to_ascii_lowercase()
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '_' || c == '-' {
                c
            } else {
                '_'
            }
        })
        .collect();
    cleaned.trim_matches('_').chars().take(36).collect()
}

fn friendly_video_label(path: &PathBuf, display_name: &str) -> String {
    let trimmed = display_name.trim();
    if !trimmed.is_empty() {
        trimmed.to_string()
    } else {
        friendly_import_name(path)
    }
}

impl EngineSession {
    pub fn import_intro_video(&mut self, src_path: PathBuf, display_name: &str) -> String {
        if !src_path.is_file() {
            return self.err_response("Archivo de video intro no encontrado");
        }
        let dest = match self.adopt_permanent_asset(&src_path, "videos", "intro") {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };
        let old_path = self.project.videos.intro.file_path.replace(dest);
        let label = friendly_video_label(&src_path, display_name);
        self.project.videos.intro.file_name = Some(label.clone());
        self.project.videos.intro.enabled = true;
        self.project.videos.sanitize();
        self.remove_managed_asset_if_unreferenced(old_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!("Video Intro '{}' guardado", label))
    }

    pub fn clear_intro_video(&mut self) -> String {
        let old_path = self.project.videos.intro.file_path.take();
        self.project.videos.intro.file_name = None;
        self.project.videos.intro.enabled = false;
        self.project.videos.sanitize();
        self.remove_managed_asset_if_unreferenced(old_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Video Intro eliminado")
    }

    pub fn update_intro_video_settings(
        &mut self,
        enabled: bool,
        skip_allowed: bool,
        mute_audio: bool,
        volume: f32,
        fit_16_9: bool,
    ) -> String {
        self.project.videos.intro.enabled =
            enabled && self.project.videos.intro.file_path.is_some();
        self.project.videos.intro.skip_allowed = skip_allowed;
        self.project.videos.intro.mute_audio = mute_audio;
        self.project.videos.intro.volume = volume;
        self.project.videos.intro.fit_16_9 = fit_16_9;
        self.project.videos.sanitize();
        self.save_active_project_now();
        self.ok_response("Ajustes de Video Intro actualizados")
    }

    pub fn import_outro_video(&mut self, src_path: PathBuf, display_name: &str) -> String {
        if !src_path.is_file() {
            return self.err_response("Archivo de video outro no encontrado");
        }
        let dest = match self.adopt_permanent_asset(&src_path, "videos", "outro") {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };
        let old_path = self.project.videos.outro.file_path.replace(dest);
        let label = friendly_video_label(&src_path, display_name);
        self.project.videos.outro.file_name = Some(label.clone());
        self.project.videos.outro.enabled = true;
        self.project.videos.sanitize();
        self.remove_managed_asset_if_unreferenced(old_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!("Video Outro '{}' guardado", label))
    }

    pub fn clear_outro_video(&mut self) -> String {
        let old_path = self.project.videos.outro.file_path.take();
        self.project.videos.outro.file_name = None;
        self.project.videos.outro.enabled = false;
        self.project.videos.sanitize();
        self.remove_managed_asset_if_unreferenced(old_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Video Outro eliminado")
    }

    pub fn update_outro_video_settings(
        &mut self,
        enabled: bool,
        skip_allowed: bool,
        mute_audio: bool,
        volume: f32,
        fit_16_9: bool,
    ) -> String {
        self.project.videos.outro.enabled =
            enabled && self.project.videos.outro.file_path.is_some();
        self.project.videos.outro.skip_allowed = skip_allowed;
        self.project.videos.outro.mute_audio = mute_audio;
        self.project.videos.outro.volume = volume;
        self.project.videos.outro.fit_16_9 = fit_16_9;
        self.project.videos.sanitize();
        self.save_active_project_now();
        self.ok_response("Ajustes de Video Outro actualizados")
    }

    #[allow(clippy::too_many_arguments)]
    pub fn import_video_clip(
        &mut self,
        clip_id: &str,
        name: &str,
        src_path: PathBuf,
        display_name: &str,
        default_layer: &str,
        default_pause_song: bool,
        default_mute_audio: bool,
        default_loop: bool,
        skip_allowed: bool,
        volume: f32,
        fit_16_9: bool,
    ) -> String {
        if !src_path.is_file() {
            return self.err_response("Archivo .mp4 del clip no encontrado");
        }
        let file_label = friendly_video_label(&src_path, display_name);
        let stem_base = sanitize_clip_id(if clip_id.trim().is_empty() {
            file_label
                .rsplit_once('.')
                .map(|(s, _)| s)
                .unwrap_or(&file_label)
        } else {
            clip_id
        });
        let final_id = if stem_base.is_empty() {
            format!("clip_{}", current_epoch_ms())
        } else if clip_id.trim().is_empty() && self.project.videos.find_clip(&stem_base).is_some()
        {
            format!("{}_{}", stem_base, current_epoch_ms() % 100_000)
        } else {
            stem_base
        };

        let dest = match self.adopt_permanent_asset(
            &src_path,
            "videos",
            &format!("clip_{}", final_id),
        ) {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };

        let old_path = self
            .project
            .videos
            .find_clip(&final_id)
            .and_then(|c| c.file_path.clone());

        let clean_name = if name.trim().is_empty() {
            file_label
                .rsplit_once('.')
                .map(|(s, _)| s.to_string())
                .unwrap_or_else(|| file_label.clone())
        } else {
            name.trim().to_string()
        };

        let clip = ProjectVideoClip {
            id: final_id.clone(),
            name: clean_name.clone(),
            file_path: Some(dest),
            file_name: Some(file_label),
            default_layer: VideoLayer::from_str_loose(default_layer),
            default_pause_song,
            default_mute_audio,
            default_loop,
            skip_allowed,
            volume,
            fit_16_9,
        };
        self.project.videos.add_or_replace_clip(clip);
        self.remove_managed_asset_if_unreferenced(old_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!("Clip '{}' ({}) guardado", clean_name, final_id))
    }

    #[allow(clippy::too_many_arguments)]
    pub fn update_video_clip_settings(
        &mut self,
        clip_id: &str,
        name: &str,
        default_layer: &str,
        default_pause_song: bool,
        default_mute_audio: bool,
        default_loop: bool,
        skip_allowed: bool,
        volume: f32,
        fit_16_9: bool,
    ) -> String {
        let Some(clip) = self.project.videos.find_clip_mut(clip_id) else {
            return self.err_response("Clip de video no encontrado");
        };
        if !name.trim().is_empty() {
            clip.name = name.trim().to_string();
        }
        clip.default_layer = VideoLayer::from_str_loose(default_layer);
        clip.default_pause_song = default_pause_song;
        clip.default_mute_audio = default_mute_audio;
        clip.default_loop = default_loop;
        clip.skip_allowed = skip_allowed;
        clip.volume = volume;
        clip.fit_16_9 = fit_16_9;
        self.project.videos.sanitize();
        self.save_active_project_now();
        self.ok_response(format!("Clip '{}' actualizado", clip_id))
    }

    pub fn remove_video_clip(&mut self, clip_id: &str) -> String {
        let old_path = self
            .project
            .videos
            .find_clip(clip_id)
            .and_then(|c| c.file_path.clone());
        if !self.project.videos.remove_clip(clip_id) {
            return self.err_response("Clip de video no encontrado");
        }
        self.remove_managed_asset_if_unreferenced(old_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!("Clip '{}' eliminado", clip_id))
    }
}
