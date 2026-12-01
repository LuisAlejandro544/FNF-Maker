//! Archivo: engine/crates/pulse_core/src/project/video.rs
//! Propósito: Define los modelos y helpers de configuración para animaciones y cinemáticas `.mp4`
//! de un proyecto: ranuras de video pre-canción (`intro`), post-canción (`outro`), clips
//! reutilizables para momentos exactos del chart o scripts (`ProjectVideoClip`) y capas de render.

use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::path::PathBuf;

fn default_true() -> bool {
    true
}

fn default_one() -> f32 {
    1.0
}

/// Capa de renderizado donde se dibuja un video `.mp4` durante el gameplay.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum VideoLayer {
    /// Detrás de los personajes (encima de los fondos `Background` de `roleCode == 0`).
    Background,
    /// Encima del escenario y personajes, debajo del HUD y receptores de flechas.
    #[default]
    AboveStage,
    /// Encima de todo el HUD (ideal para cinemáticas intro/outro o cutscenes en pantalla completa).
    OverHud,
}

impl VideoLayer {
    pub fn as_code(self) -> u8 {
        match self {
            VideoLayer::Background => 0,
            VideoLayer::AboveStage => 1,
            VideoLayer::OverHud => 2,
        }
    }

    pub fn from_code(code: u8) -> Self {
        match code {
            0 => VideoLayer::Background,
            2 => VideoLayer::OverHud,
            _ => VideoLayer::AboveStage,
        }
    }

    pub fn as_key(self) -> &'static str {
        match self {
            VideoLayer::Background => "background",
            VideoLayer::AboveStage => "above_stage",
            VideoLayer::OverHud => "over_hud",
        }
    }

    pub fn from_str_loose(raw: &str) -> Self {
        let lower = raw.trim().to_ascii_lowercase();
        match lower.as_str() {
            "0" | "bg" | "background" | "behind" | "stage_bg" | "fondo" => VideoLayer::Background,
            "2" | "hud" | "over_hud" | "overhud" | "top" | "overlay" | "front" | "encima_hud" => {
                VideoLayer::OverHud
            }
            _ => VideoLayer::AboveStage,
        }
    }
}

/// Configuración de video único (Intro antes de la canción o Outro al terminarla).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VideoSlotConfig {
    #[serde(default)]
    pub enabled: bool,
    #[serde(default)]
    pub file_path: Option<PathBuf>,
    #[serde(default)]
    pub file_name: Option<String>,
    #[serde(default = "default_true")]
    pub skip_allowed: bool,
    #[serde(default)]
    pub mute_audio: bool,
    #[serde(default = "default_one")]
    pub volume: f32,
    #[serde(default = "default_true")]
    pub fit_16_9: bool,
}

impl Default for VideoSlotConfig {
    fn default() -> Self {
        Self {
            enabled: false,
            file_path: None,
            file_name: None,
            skip_allowed: true,
            mute_audio: false,
            volume: 1.0,
            fit_16_9: true,
        }
    }
}

impl VideoSlotConfig {
    pub fn has_playable_file(&self) -> bool {
        self.enabled && self.file_path.as_ref().is_some_and(|p| p.is_file())
    }

    pub fn sanitize(&mut self) {
        if !self.volume.is_finite() {
            self.volume = 1.0;
        }
        self.volume = self.volume.clamp(0.0, 1.0);
        if self.file_path.is_none() {
            self.enabled = false;
        }
    }
}

/// Clip `.mp4` guardado dentro de la biblioteca del proyecto para dispararse en cualquier Step `#` o script.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProjectVideoClip {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub file_path: Option<PathBuf>,
    #[serde(default)]
    pub file_name: Option<String>,
    #[serde(default)]
    pub default_layer: VideoLayer,
    #[serde(default)]
    pub default_pause_song: bool,
    #[serde(default)]
    pub default_mute_audio: bool,
    #[serde(default)]
    pub default_loop: bool,
    #[serde(default = "default_true")]
    pub skip_allowed: bool,
    #[serde(default = "default_one")]
    pub volume: f32,
    #[serde(default = "default_true")]
    pub fit_16_9: bool,
}

impl Default for ProjectVideoClip {
    fn default() -> Self {
        Self {
            id: "clip_video".to_string(),
            name: "Video Clip".to_string(),
            file_path: None,
            file_name: None,
            default_layer: VideoLayer::AboveStage,
            default_pause_song: false,
            default_mute_audio: false,
            default_loop: false,
            skip_allowed: true,
            volume: 1.0,
            fit_16_9: true,
        }
    }
}

impl ProjectVideoClip {
    pub fn sanitize(&mut self) {
        self.id = self.id.trim().to_string();
        if self.id.is_empty() {
            self.id = "clip_video".to_string();
        }
        self.name = self.name.trim().to_string();
        if self.name.is_empty() {
            self.name = self.file_name.clone().unwrap_or_else(|| self.id.clone());
        }
        if !self.volume.is_finite() {
            self.volume = 1.0;
        }
        self.volume = self.volume.clamp(0.0, 1.0);
    }
}

/// Conjunto completo de configuraciones `.mp4` de un proyecto `ModProject`.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ProjectVideosConfig {
    #[serde(default)]
    pub intro: VideoSlotConfig,
    #[serde(default)]
    pub outro: VideoSlotConfig,
    #[serde(default)]
    pub clips: Vec<ProjectVideoClip>,
}

impl ProjectVideosConfig {
    pub fn sanitize(&mut self) {
        self.intro.sanitize();
        self.outro.sanitize();
        let mut seen_ids = HashSet::new();
        for clip in &mut self.clips {
            clip.sanitize();
            if !seen_ids.insert(clip.id.to_ascii_lowercase()) {
                let base = clip.id.clone();
                let mut suffix = 2usize;
                loop {
                    let candidate = format!("{}_{}", base, suffix);
                    if seen_ids.insert(candidate.to_ascii_lowercase()) {
                        clip.id = candidate;
                        break;
                    }
                    suffix += 1;
                }
            }
        }
    }

    pub fn find_clip(&self, query: &str) -> Option<&ProjectVideoClip> {
        let trimmed = query.trim();
        if trimmed.is_empty() {
            return None;
        }
        if let Some(exact) = self.clips.iter().find(|c| c.id == trimmed) {
            return Some(exact);
        }
        let lower = trimmed.to_ascii_lowercase();
        if let Some(ci_id) = self
            .clips
            .iter()
            .find(|c| c.id.to_ascii_lowercase() == lower)
        {
            return Some(ci_id);
        }
        if let Some(ci_name) = self
            .clips
            .iter()
            .find(|c| c.name.to_ascii_lowercase() == lower)
        {
            return Some(ci_name);
        }
        self.clips.iter().find(|c| {
            c.file_name
                .as_ref()
                .is_some_and(|f| f.to_ascii_lowercase() == lower)
                || c.file_path
                    .as_ref()
                    .and_then(|p| p.file_stem())
                    .and_then(|s| s.to_str())
                    .is_some_and(|stem| stem.to_ascii_lowercase() == lower)
        })
    }

    pub fn find_clip_mut(&mut self, clip_id: &str) -> Option<&mut ProjectVideoClip> {
        let lower = clip_id.trim().to_ascii_lowercase();
        self.clips
            .iter_mut()
            .find(|c| c.id == clip_id || c.id.to_ascii_lowercase() == lower)
    }

    pub fn add_or_replace_clip(&mut self, mut clip: ProjectVideoClip) {
        clip.sanitize();
        if let Some(existing) = self.find_clip_mut(&clip.id) {
            *existing = clip;
        } else {
            self.clips.push(clip);
        }
        self.sanitize();
    }

    pub fn remove_clip(&mut self, clip_id: &str) -> bool {
        let lower = clip_id.trim().to_ascii_lowercase();
        let before = self.clips.len();
        self.clips
            .retain(|c| c.id != clip_id && c.id.to_ascii_lowercase() != lower);
        self.clips.len() != before
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn video_layer_parses_aliases_cleanly() {
        assert_eq!(VideoLayer::from_str_loose("background"), VideoLayer::Background);
        assert_eq!(VideoLayer::from_str_loose("BG"), VideoLayer::Background);
        assert_eq!(VideoLayer::from_str_loose("0"), VideoLayer::Background);
        assert_eq!(VideoLayer::from_str_loose("over_hud"), VideoLayer::OverHud);
        assert_eq!(VideoLayer::from_str_loose("HUD"), VideoLayer::OverHud);
        assert_eq!(VideoLayer::from_str_loose("2"), VideoLayer::OverHud);
        assert_eq!(VideoLayer::from_str_loose("above_stage"), VideoLayer::AboveStage);
        assert_eq!(VideoLayer::from_str_loose("unknown"), VideoLayer::AboveStage);
    }

    #[test]
    fn project_videos_find_replace_and_sanitize() {
        let mut cfg = ProjectVideosConfig::default();
        cfg.intro.volume = 4.5;
        cfg.add_or_replace_clip(ProjectVideoClip {
            id: "drop_anim".to_string(),
            name: "Drop Animacion".to_string(),
            file_path: Some(PathBuf::from("/tmp/drop_anim.mp4")),
            file_name: Some("drop_anim.mp4".to_string()),
            volume: -2.0,
            ..ProjectVideoClip::default()
        });
        assert_eq!(cfg.intro.volume, 1.0);
        assert_eq!(cfg.clips[0].volume, 0.0);
        assert!(cfg.find_clip("DROP_ANIM").is_some());
        assert!(cfg.find_clip("Drop Animacion").is_some());
        assert!(cfg.find_clip("drop_anim.mp4").is_some());

        cfg.add_or_replace_clip(ProjectVideoClip {
            id: "drop_anim".to_string(),
            name: "Drop Actualizado".to_string(),
            file_path: Some(PathBuf::from("/tmp/drop_v2.mp4")),
            file_name: Some("drop_v2.mp4".to_string()),
            volume: 0.75,
            ..ProjectVideoClip::default()
        });
        assert_eq!(cfg.clips.len(), 1);
        assert_eq!(cfg.clips[0].name, "Drop Actualizado");
    }
}
