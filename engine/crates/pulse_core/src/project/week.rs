//! Archivo: engine/crates/pulse_core/src/project/week.rs
//! Propósito: Define el modelo de **Semanas Multi-Canción** (`WeekSong`) y **Múltiples Escenas
//! por Canción** (`SongStageScene`), junto con utilidades seguras de migración, clonado y
//! normalización para que ningún proyecto antiguo ni nuevo pierda compatibilidad.

use super::dialogue::DialogueConfig;
use super::models::{
    AudioTrackSlot, MAX_AUDIO_TRACKS, ModProject, ScriptAsset, current_epoch_ms,
};
use super::video::ProjectVideosConfig;
use crate::chart::ChartData;
use crate::stage::StageScene;
use serde::{Deserialize, Serialize};
use std::path::PathBuf;

/// Representa un escenario completo vinculado a una canción concreta dentro de una Semana.
/// Una canción siempre conserva al menos 1 escena (`Escena 1`) y puede alternar entre escenas
/// en vivo durante la partida mediante eventos del chart o scripts (`setStageScene`).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SongStageScene {
    pub id: String,
    pub name: String,
    pub stage: StageScene,
}

impl SongStageScene {
    pub fn from_stage(id: impl Into<String>, name: impl Into<String>, mut stage: StageScene) -> Self {
        stage.camera.ensure_default_cameras();
        stage.sort_by_z_order();
        Self {
            id: id.into(),
            name: name.into(),
            stage,
        }
    }

    pub fn blank(id: impl Into<String>, name: impl Into<String>) -> Self {
        Self::from_stage(id, name, StageScene::blank())
    }
}

/// Representa una canción individual perteneciente a la Semana del `ModProject`.
/// Cada canción encapsula su propio chart, pistas de audio (1..3), ajustes visuales/audio,
/// diálogos, cinemáticas `.mp4`, scripts locales y su lista propia de escenarios (`scenes`).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WeekSong {
    pub id: String,
    pub title: String,
    pub chart: ChartData,
    #[serde(default)]
    pub chart_source_path: Option<PathBuf>,
    pub audio_tracks: [AudioTrackSlot; MAX_AUDIO_TRACKS],
    #[serde(default)]
    pub audio_offset_ms: f64,
    #[serde(default)]
    pub scroll_speed_override: Option<f64>,
    #[serde(default)]
    pub opponent_healthbar_color_override: Option<[u8; 3]>,
    #[serde(default)]
    pub player_healthbar_color_override: Option<[u8; 3]>,
    #[serde(default)]
    pub dialogue: DialogueConfig,
    #[serde(default)]
    pub videos: ProjectVideosConfig,
    #[serde(default)]
    pub scripts: Vec<ScriptAsset>,
    #[serde(default)]
    pub scenes: Vec<SongStageScene>,
    #[serde(default)]
    pub active_scene_index: usize,
}

impl WeekSong {
    /// Crea una nueva canción vacía lista para configurar desde cero: incluye 4 secciones
    /// iniciales limpias (sin notas) para que el Editor de Chart quede usable al instante.
    pub fn new_blank(id: impl Into<String>, title: impl Into<String>, inherit_stage: Option<&StageScene>) -> Self {
        let clean_title = title.into();
        let mut chart = ChartData::bundled_demo_chart();
        chart.title = clean_title.clone();
        chart.bpm = 120.0;
        chart.speed = 1.8;
        chart.notes.clear();
        chart.events.clear();
        let step_ms = (60_000.0 / chart.bpm) / 4.0;
        chart.sections = (0..4_usize)
            .map(|sec| crate::chart::ChartSection {
                index: sec,
                start_ms: (sec as f64) * 16.0 * step_ms,
                length_in_steps: 16,
                must_hit_section: sec % 2 == 1,
                bpm: chart.bpm,
                change_bpm: false,
                alt_anim: false,
                gf_section: false,
                camera_slot: None,
            })
            .collect();
        chart.recompute_stats();
        let empty_duration = 4.0 * 16.0 * step_ms;
        chart.stats.duration_ms = empty_duration;

        let base_stage = inherit_stage.cloned().unwrap_or_default();
        let scene_id = format!("scene_{}", current_epoch_ms());
        let first_scene = SongStageScene::from_stage(scene_id, "Escena 1", base_stage);

        Self {
            id: id.into(),
            title: clean_title,
            chart,
            chart_source_path: None,
            audio_tracks: AudioTrackSlot::default_three_slots(),
            audio_offset_ms: 0.0,
            scroll_speed_override: None,
            opponent_healthbar_color_override: None,
            player_healthbar_color_override: None,
            dialogue: DialogueConfig::default(),
            videos: ProjectVideosConfig::default(),
            scripts: Vec::new(),
            scenes: vec![first_scene],
            active_scene_index: 0,
        }
    }

    /// Garantiza que la canción tenga al menos 1 escena válida y que `active_scene_index` esté en rango.
    pub fn ensure_valid(&mut self) {
        if self.title.trim().is_empty() {
            self.title = if self.chart.title.trim().is_empty() {
                "Canción 1".to_string()
            } else {
                self.chart.title.clone()
            };
        }
        if self.scenes.is_empty() {
            self.scenes.push(SongStageScene::from_stage(
                format!("scene_{}", current_epoch_ms()),
                "Escena 1",
                StageScene::default(),
            ));
        }
        if self.active_scene_index >= self.scenes.len() {
            self.active_scene_index = 0;
        }
        for (idx, sc) in self.scenes.iter_mut().enumerate() {
            if sc.id.trim().is_empty() {
                sc.id = format!("scene_{}_{}", idx + 1, current_epoch_ms());
            }
            if sc.name.trim().is_empty() {
                sc.name = format!("Escena {}", idx + 1);
            }
            sc.stage.camera.ensure_default_cameras();
        }
    }

    /// Cantidad de pistas de audio configuradas en esta canción.
    pub fn active_audio_count(&self) -> usize {
        self.audio_tracks
            .iter()
            .filter(|t| t.file_path.is_some())
            .count()
    }
}

/// Genera un ID único determinista/seguro dentro de una colección de IDs existentes.
pub fn next_unique_id(prefix: &str, existing_ids: &[&str]) -> String {
    let base = current_epoch_ms();
    let mut seq = 1usize;
    loop {
        let candidate = format!("{}_{}_{}", prefix, base, seq);
        if !existing_ids.iter().any(|&id| id == candidate) {
            return candidate;
        }
        seq += 1;
    }
}

impl ModProject {
    /// Asegura que cualquier `ModProject` (incluido JSON heredado de versión 1-canción) quede
    /// normalizado con `week_name`, al menos 1 `WeekSong` y al menos 1 `SongStageScene`.
    pub fn ensure_week_initialized(&mut self) {
        if self.week_name.trim().is_empty() {
            self.week_name = if self.name.trim().is_empty() {
                "Semana 1".to_string()
            } else {
                self.name.clone()
            };
        }

        if self.songs.is_empty() {
            let song_title = if self.chart.title.trim().is_empty() {
                self.name.clone()
            } else {
                self.chart.title.clone()
            };
            let first_scene = SongStageScene::from_stage(
                "scene_main",
                "Escena 1",
                self.stage.clone(),
            );
            let first_song = WeekSong {
                id: "song_1".to_string(),
                title: song_title,
                chart: self.chart.clone(),
                chart_source_path: self.chart_source_path.clone(),
                audio_tracks: self.audio_tracks.clone(),
                audio_offset_ms: self.audio_offset_ms,
                scroll_speed_override: self.scroll_speed_override,
                opponent_healthbar_color_override: self.opponent_healthbar_color_override,
                player_healthbar_color_override: self.player_healthbar_color_override,
                dialogue: self.dialogue.clone(),
                videos: self.videos.clone(),
                scripts: self.scripts.clone(),
                scenes: vec![first_scene],
                active_scene_index: 0,
            };
            self.songs.push(first_song);
            self.active_song_index = 0;
        } else {
            if self.active_song_index >= self.songs.len() {
                self.active_song_index = 0;
            }
            for (idx, s) in self.songs.iter_mut().enumerate() {
                if s.id.trim().is_empty() {
                    s.id = format!("song_{}", idx + 1);
                }
                s.ensure_valid();
            }
        }

        self.ensure_camera_script();
        self.ensure_stage_events_script();
        self.ensure_ui_blackout_script();
        self.sync_active_song_from_fields();
    }

    /// Vuelca los campos activos planos de `ModProject` (`chart`, `audio_tracks`, `stage`, etc.)
    /// dentro de `songs[active_song_index]` y `scenes[active_scene_index]`.
    /// Debe invocarse siempre antes de guardar, exportar o cambiar de canción/escena.
    pub fn sync_active_song_from_fields(&mut self) {
        if self.songs.is_empty() {
            self.ensure_week_initialized();
            return;
        }
        let song_idx = self.active_song_index.min(self.songs.len() - 1);
        self.active_song_index = song_idx;
        let song = &mut self.songs[song_idx];
        song.ensure_valid();

        if !self.chart.title.trim().is_empty() {
            song.title = self.chart.title.clone();
        }
        song.chart = self.chart.clone();
        song.chart_source_path = self.chart_source_path.clone();
        song.audio_tracks = self.audio_tracks.clone();
        song.audio_offset_ms = self.audio_offset_ms;
        song.scroll_speed_override = self.scroll_speed_override;
        song.opponent_healthbar_color_override = self.opponent_healthbar_color_override;
        song.player_healthbar_color_override = self.player_healthbar_color_override;
        song.dialogue = self.dialogue.clone();
        song.videos = self.videos.clone();
        song.scripts = self.scripts.clone();

        let scene_idx = song.active_scene_index.min(song.scenes.len() - 1);
        song.active_scene_index = scene_idx;
        song.scenes[scene_idx].stage = self.stage.clone();
    }

    /// Proyecta `songs[active_song_index]` y su escena activa hacia los campos planos de `ModProject`
    /// para que el editor, hot compile, scripting y gameplay trabajen sobre la canción seleccionada.
    pub fn load_active_song_to_fields(&mut self) {
        if self.songs.is_empty() {
            self.ensure_week_initialized();
            return;
        }
        let song_idx = self.active_song_index.min(self.songs.len() - 1);
        self.active_song_index = song_idx;
        self.songs[song_idx].ensure_valid();

        let song = self.songs[song_idx].clone();
        let scene_idx = song.active_scene_index.min(song.scenes.len() - 1);
        let stage = song.scenes[scene_idx].stage.clone();

        self.chart = song.chart;
        if self.chart.title.trim().is_empty() {
            self.chart.title = song.title.clone();
        }
        self.chart_source_path = song.chart_source_path;
        self.audio_tracks = song.audio_tracks;
        self.audio_offset_ms = song.audio_offset_ms;
        self.scroll_speed_override = song.scroll_speed_override;
        self.opponent_healthbar_color_override = song.opponent_healthbar_color_override;
        self.player_healthbar_color_override = song.player_healthbar_color_override;
        self.dialogue = song.dialogue;
        self.videos = song.videos;
        self.scripts = song.scripts;
        self.stage = stage;

        self.ensure_camera_script();
        self.ensure_stage_events_script();
        self.ensure_ui_blackout_script();
        self.sync_active_song_from_fields();
    }

    /// Devuelve referencia inmutable a la canción activa de la Semana.
    pub fn active_song(&self) -> Option<&WeekSong> {
        self.songs.get(self.active_song_index)
    }

    /// Devuelve la lista de escenas pertenecientes a la canción activa, proyectando siempre
    /// `self.stage` sobre la escena activa para reflejar mutaciones directas previas a guardar.
    pub fn active_song_scenes(&self) -> Vec<SongStageScene> {
        if let Some(song) = self.active_song() {
            if !song.scenes.is_empty() {
                let mut scenes = song.scenes.clone();
                let active_idx = song.active_scene_index.min(scenes.len() - 1);
                scenes[active_idx].stage = self.stage.clone();
                return scenes;
            }
        }
        vec![SongStageScene::from_stage(
            "scene_main",
            "Escena 1",
            self.stage.clone(),
        )]
    }

    /// Devuelve el índice de escena activa dentro de la canción actual.
    pub fn active_scene_index(&self) -> usize {
        self.active_song()
            .map(|s| {
                if s.scenes.is_empty() {
                    0
                } else {
                    s.active_scene_index.min(s.scenes.len() - 1)
                }
            })
            .unwrap_or(0)
    }

    /// Añade una nueva canción a la Semana y la activa inmediatamente.
    /// Si `copy_from_song_idx` es `Some(i)`, clona el escenario base (sin notas) para continuar en el mismo lugar;
    /// si `copy_from_song_idx` es `None`, inicia con escena limpia `StageScene::blank()`.
    pub fn add_song(&mut self, title: &str, copy_stage_from_song_idx: Option<usize>) -> usize {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();

        let existing_ids: Vec<&str> = self.songs.iter().map(|s| s.id.as_str()).collect();
        let new_id = next_unique_id("song", &existing_ids);
        let fallback_num = self.songs.len() + 1;
        let clean_title = if title.trim().is_empty() {
            format!("Canción {}", fallback_num)
        } else {
            title.trim().to_string()
        };

        let inherited_stage = copy_stage_from_song_idx
            .and_then(|idx| self.songs.get(idx))
            .and_then(|s| s.scenes.get(s.active_scene_index))
            .map(|sc| &sc.stage);

        let mut song = WeekSong::new_blank(new_id, clean_title, inherited_stage);
        // Heredar los scripts de sistema base del primer tema desactivando eventos específicos antiguos
        song.scripts = self
            .songs
            .first()
            .map(|first| {
                first
                    .scripts
                    .iter()
                    .map(|s| {
                        let mut cloned = s.clone();
                        cloned.precompiled_bytecode = None;
                        cloned.precompiled_js = None;
                        cloned
                    })
                    .collect()
            })
            .unwrap_or_default();

        self.songs.push(song);
        let new_idx = self.songs.len() - 1;
        self.active_song_index = new_idx;
        self.load_active_song_to_fields();
        self.updated_at_ms = current_epoch_ms();
        new_idx
    }

    /// Selecciona la canción `song_index` como canción activa en el editor/reproductor.
    pub fn select_song(&mut self, song_index: usize) -> Result<(), String> {
        self.ensure_week_initialized();
        if song_index >= self.songs.len() {
            return Err(format!("Índice de canción fuera de rango: {}", song_index));
        }
        if song_index == self.active_song_index {
            self.sync_active_song_from_fields();
            return Ok(());
        }
        self.sync_active_song_from_fields();
        self.active_song_index = song_index;
        self.load_active_song_to_fields();
        self.updated_at_ms = current_epoch_ms();
        Ok(())
    }

    /// Renombra una canción existente de la Semana y actualiza su `chart.title`.
    pub fn rename_song(&mut self, song_index: usize, new_title: &str) -> Result<(), String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();
        let clean = new_title.trim();
        if clean.is_empty() {
            return Err("El título de la canción no puede estar vacío".to_string());
        }
        let song = self
            .songs
            .get_mut(song_index)
            .ok_or_else(|| format!("Índice de canción inválido: {}", song_index))?;
        song.title = clean.to_string();
        song.chart.title = clean.to_string();
        if song_index == self.active_song_index {
            self.chart.title = clean.to_string();
        }
        self.updated_at_ms = current_epoch_ms();
        Ok(())
    }

    /// Reordena una canción dentro de la Semana manteniendo el foco sobre la canción activa.
    pub fn move_song(&mut self, from_index: usize, to_index: usize) -> Result<usize, String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();
        if from_index >= self.songs.len() || to_index >= self.songs.len() {
            return Err("Índice de reordenamiento fuera de rango".to_string());
        }
        if from_index == to_index {
            return Ok(self.active_song_index);
        }
        let active_id = self.songs[self.active_song_index].id.clone();
        let item = self.songs.remove(from_index);
        self.songs.insert(to_index, item);
        self.active_song_index = self
            .songs
            .iter()
            .position(|s| s.id == active_id)
            .unwrap_or(0);
        self.updated_at_ms = current_epoch_ms();
        Ok(self.active_song_index)
    }

    /// Elimina una canción de la Semana garantizando siempre al menos 1 canción restante.
    pub fn delete_song(&mut self, song_index: usize) -> Result<usize, String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();
        if self.songs.len() <= 1 {
            return Err("La Semana debe conservar al menos 1 canción".to_string());
        }
        if song_index >= self.songs.len() {
            return Err(format!("Índice de canción inválido: {}", song_index));
        }
        let active_id = self.songs[self.active_song_index].id.clone();
        let removed_active = song_index == self.active_song_index;
        self.songs.remove(song_index);

        if removed_active {
            self.active_song_index = song_index.min(self.songs.len() - 1);
            self.load_active_song_to_fields();
        } else {
            self.active_song_index = self
                .songs
                .iter()
                .position(|s| s.id == active_id)
                .unwrap_or(0);
        }
        self.updated_at_ms = current_epoch_ms();
        Ok(self.active_song_index)
    }

    /// Añade una escena a la canción activa:
    /// - Si `copy_from_scene_idx` es `Some(idx)`, clona exactamente esa escena (personajes, fondos, cámaras y z-order).
    /// - Si `copy_from_scene_idx` es `None`, crea una escena nueva completamente en blanco desde cero.
    pub fn add_scene(
        &mut self,
        name: &str,
        copy_from_scene_idx: Option<usize>,
    ) -> Result<usize, String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();

        let song = &mut self.songs[self.active_song_index];
        let existing_ids: Vec<&str> = song.scenes.iter().map(|sc| sc.id.as_str()).collect();
        let new_id = next_unique_id("scene", &existing_ids);
        let default_name = format!("Escena {}", song.scenes.len() + 1);
        let clean_name = if name.trim().is_empty() {
            default_name
        } else {
            name.trim().to_string()
        };

        let new_stage = if let Some(src_idx) = copy_from_scene_idx {
            song.scenes
                .get(src_idx)
                .ok_or_else(|| format!("No existe la escena origen #{}", src_idx + 1))?
                .stage
                .clone()
        } else {
            StageScene::blank()
        };

        song.scenes
            .push(SongStageScene::from_stage(new_id, clean_name, new_stage));
        let new_idx = song.scenes.len() - 1;
        song.active_scene_index = new_idx;
        self.load_active_song_to_fields();
        self.updated_at_ms = current_epoch_ms();
        Ok(new_idx)
    }

    /// Cambia la escena activa dentro de la canción actual y la proyecta a `self.stage`.
    pub fn select_scene(&mut self, scene_index: usize) -> Result<(), String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();
        let song = &mut self.songs[self.active_song_index];
        if scene_index >= song.scenes.len() {
            return Err(format!("Índice de escena fuera de rango: {}", scene_index));
        }
        song.active_scene_index = scene_index;
        self.load_active_song_to_fields();
        self.updated_at_ms = current_epoch_ms();
        Ok(())
    }

    /// Renombra una escena de la canción activa.
    pub fn rename_scene(&mut self, scene_index: usize, new_name: &str) -> Result<(), String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();
        let clean = new_name.trim();
        if clean.is_empty() {
            return Err("El nombre de la escena no puede estar vacío".to_string());
        }
        let song = &mut self.songs[self.active_song_index];
        let scene = song
            .scenes
            .get_mut(scene_index)
            .ok_or_else(|| format!("Índice de escena inválido: {}", scene_index))?;
        scene.name = clean.to_string();
        self.updated_at_ms = current_epoch_ms();
        Ok(())
    }

    /// Elimina una escena de la canción activa garantizando siempre al menos 1 escena restante.
    pub fn delete_scene(&mut self, scene_index: usize) -> Result<usize, String> {
        self.ensure_week_initialized();
        self.sync_active_song_from_fields();
        let song = &mut self.songs[self.active_song_index];
        if song.scenes.len() <= 1 {
            return Err("Cada canción debe conservar al menos 1 escena".to_string());
        }
        if scene_index >= song.scenes.len() {
            return Err(format!("Índice de escena inválido: {}", scene_index));
        }
        let active_id = song.scenes[song.active_scene_index].id.clone();
        let removed_active = scene_index == song.active_scene_index;
        song.scenes.remove(scene_index);

        if removed_active {
            song.active_scene_index = scene_index.min(song.scenes.len() - 1);
        } else {
            song.active_scene_index = song
                .scenes
                .iter()
                .position(|sc| sc.id == active_id)
                .unwrap_or(0);
        }
        let next_idx = song.active_scene_index;
        self.load_active_song_to_fields();
        self.updated_at_ms = current_epoch_ms();
        Ok(next_idx)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn legacy_single_song_project_auto_migrates_to_week_with_one_scene() {
        let mut proj = ModProject::new_demo();
        proj.songs.clear();
        proj.week_name.clear();
        proj.ensure_week_initialized();

        assert_eq!(proj.songs.len(), 1);
        assert_eq!(proj.active_song_index, 0);
        assert_eq!(proj.songs[0].scenes.len(), 1);
        assert_eq!(proj.songs[0].scenes[0].name, "Escena 1");
        assert!(!proj.week_name.is_empty());
    }

    #[test]
    fn adding_copy_and_blank_scenes_keeps_scenes_isolated() {
        let mut proj = ModProject::new_blank("w_test", "Semana Retro", "Autor");
        let original_entity_count = proj.stage.entities.len();
        assert!(original_entity_count >= 3);

        // Escena 2 copiada desde Escena 1
        let copy_idx = proj.add_scene("Escena Clón", Some(0)).expect("clonar escena");
        assert_eq!(copy_idx, 1);
        assert_eq!(proj.stage.entities.len(), original_entity_count);

        // Escena 3 creada desde cero (solo fondo base)
        let blank_idx = proj.add_scene("Escena Limpia", None).expect("escena limpia");
        assert_eq!(blank_idx, 2);
        assert_eq!(proj.stage.entities.len(), 1);

        // Volver a Escena 1 mantiene sus entidades intactas
        proj.select_scene(0).expect("volver a escena 1");
        assert_eq!(proj.stage.entities.len(), original_entity_count);

        // Nunca deja eliminar la última escena
        proj.delete_scene(2).expect("eliminar escena 3");
        proj.delete_scene(1).expect("eliminar escena 2");
        assert!(proj.delete_scene(0).is_err());
    }

    #[test]
    fn week_song_switching_preserves_isolated_charts_and_audio_tracks() {
        let mut proj = ModProject::new_blank("w_multi", "Semana Fuego", "Autor");
        proj.chart.bpm = 132.0;
        let second_idx = proj.add_song("Duelo Final", Some(0));
        assert_eq!(second_idx, 1);
        assert_eq!(proj.songs.len(), 2);

        proj.chart.bpm = 175.0;
        proj.sync_active_song_from_fields();

        proj.select_song(0).expect("volver a canción 1");
        assert!((proj.chart.bpm - 132.0).abs() < 0.01);

        proj.select_song(1).expect("ir a canción 2");
        assert!((proj.chart.bpm - 175.0).abs() < 0.01);

        // Reordenar mueve la canción y actualiza active_song_index
        let new_active = proj.move_song(1, 0).expect("mover canción 2 a posición 0");
        assert_eq!(new_active, 0);
        assert_eq!(proj.songs[0].title, "Duelo Final");

        // No permite borrar la última canción restante
        proj.delete_song(1).expect("borrar canción");
        assert!(proj.delete_song(0).is_err());
    }

    #[test]
    fn active_song_scenes_reflects_direct_stage_mutations() {
        let mut proj = ModProject::new_demo();
        proj.stage.entities.clear();
        proj.stage.entities.push(crate::stage::StageEntity::new(
            "custom_actor",
            "Actor Vivo",
            crate::stage::EntityRole::Player,
        ));

        let scenes = proj.active_song_scenes();
        assert_eq!(scenes.len(), 1);
        assert_eq!(scenes[0].stage.entities.len(), 1);
        assert_eq!(scenes[0].stage.entities[0].id, "custom_actor");
    }

    #[test]
    fn new_song_creates_isolated_editable_chart_and_clean_audio_tracks() {
        let mut proj = ModProject::new_demo();
        proj.audio_tracks[0].file_path = Some(PathBuf::from("/tmp/cancion1_inst.ogg"));
        proj.sync_active_song_from_fields();

        let idx = proj.add_song("Escena Independiente 2", Some(0));
        assert_eq!(idx, 1);
        assert_eq!(proj.chart.title, "Escena Independiente 2");
        assert!(proj.chart.notes.is_empty());
        assert_eq!(proj.chart.sections.len(), 4);
        assert_eq!(proj.songs[1].active_audio_count(), 0);
        assert!(!proj.songs[0].chart.notes.is_empty());
        assert_eq!(proj.songs[0].active_audio_count(), 1);
    }
}
