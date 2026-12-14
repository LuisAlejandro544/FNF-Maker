//! Archivo: engine/crates/pulse_android/src/session/editor_ops/week_ops.rs
//! Propósito: Operaciones de edición sobre **Semanas Multi-Canción** (`songs`) y **Escenas por
//! Canción** (`scenes`) dentro de `EngineSession`, garantizando la sincronización de pistas de audio,
//! duración del mezclador, invalidación de caché y persistencia automática en disco.

use crate::session::EngineSession;

impl EngineSession {
    /// Renombra la Semana activa (`week_name`) sin alterar las canciones ni el título raíz del mod.
    pub fn rename_week(&mut self, week_name: &str) -> String {
        let clean = week_name.trim();
        if clean.is_empty() {
            return self.err_response("El nombre de la Semana no puede estar vacío");
        }
        self.project.ensure_week_initialized();
        self.project.sync_active_song_from_fields();
        self.project.week_name = clean.to_string();
        self.mark_dirty_and_maybe_save(true);
        self.ok_response(format!("Semana renombrada a '{}'", clean))
    }

    /// Añade una nueva canción a la Semana, recarga el mezclador hacia la nueva canción vacía
    /// y opcionalmente hereda el escenario base de la canción actual para mantener continuidad visual.
    pub fn add_week_song(&mut self, title: &str, copy_stage_from_active: bool) -> String {
        self.audio_engine.mixer.pause();
        let copy_from = if copy_stage_from_active {
            Some(self.project.active_song_index)
        } else {
            None
        };
        let new_idx = self.project.add_song(title, copy_from);
        self.invalidate_compiled_bundle();
        self.reload_project_audio_tracks();
        self.sync_mixer_chart_duration();
        self.save_active_project_now();
        let song_title = self
            .project
            .songs
            .get(new_idx)
            .map(|s| s.title.clone())
            .unwrap_or_else(|| "Canción".to_string());
        self.ok_response(format!("Canción '{}' agregada a la Semana", song_title))
    }

    /// Cambia la canción activa de la Semana, guardando primero la canción saliente y recargando
    /// el audio/timeline de la canción entrante.
    pub fn select_week_song(&mut self, song_index: i32) -> String {
        if song_index < 0 {
            return self.err_response("Índice de canción inválido");
        }
        let target_idx = song_index as usize;
        self.audio_engine.mixer.pause();
        if let Err(err) = self.project.select_song(target_idx) {
            return self.err_response(err);
        }
        self.invalidate_compiled_bundle();
        self.reload_project_audio_tracks();
        self.sync_mixer_chart_duration();
        self.save_active_project_now();
        let song_title = self
            .project
            .active_song()
            .map(|s| s.title.clone())
            .unwrap_or_else(|| self.project.chart.title.clone());
        self.ok_response(format!("Canción activa: {}", song_title))
    }

    /// Renombra cualquier canción de la Semana y su `chart.title`.
    pub fn rename_week_song(&mut self, song_index: i32, new_title: &str) -> String {
        if song_index < 0 {
            return self.err_response("Índice de canción inválido");
        }
        if let Err(err) = self.project.rename_song(song_index as usize, new_title) {
            return self.err_response(err);
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Título de canción actualizado")
    }

    /// Reordena una canción dentro de la Semana (p. ej. subir o bajar posición en la lista).
    pub fn move_week_song(&mut self, from_index: i32, to_index: i32) -> String {
        if from_index < 0 || to_index < 0 {
            return self.err_response("Índices de reordenamiento inválidos");
        }
        if let Err(err) = self
            .project
            .move_song(from_index as usize, to_index as usize)
        {
            return self.err_response(err);
        }
        self.save_active_project_now();
        self.ok_response("Orden de canciones actualizado")
    }

    /// Elimina una canción de la Semana conservando al menos 1, recarga pistas si cambió la activa
    /// y limpia archivos binarios huérfanos en disco.
    pub fn delete_week_song(&mut self, song_index: i32) -> String {
        if song_index < 0 {
            return self.err_response("Índice de canción inválido");
        }
        let prev_active = self.project.active_song_index;
        self.audio_engine.mixer.pause();
        match self.project.delete_song(song_index as usize) {
            Ok(new_active) => {
                if new_active != prev_active || song_index as usize == prev_active {
                    self.invalidate_compiled_bundle();
                    self.reload_project_audio_tracks();
                    self.sync_mixer_chart_duration();
                }
                self.save_active_project_now();
                self.prune_unreferenced_user_storage();
                self.ok_response("Canción eliminada de la Semana")
            }
            Err(err) => self.err_response(err),
        }
    }

    /// Crea una nueva escena dentro de la canción activa:
    /// - `copy_from_index >= 0`: clona exactamente el escenario seleccionado (personajes, fondos y cámaras).
    /// - `copy_from_index < 0`: crea un escenario limpio desde cero.
    pub fn add_song_scene(&mut self, name: &str, copy_from_index: i32) -> String {
        let copy_from = if copy_from_index >= 0 {
            Some(copy_from_index as usize)
        } else {
            None
        };
        match self.project.add_scene(name, copy_from) {
            Ok(idx) => {
                self.invalidate_compiled_bundle();
                self.save_active_project_now();
                let label = self
                    .project
                    .active_song()
                    .and_then(|s| s.scenes.get(idx))
                    .map(|sc| sc.name.clone())
                    .unwrap_or_else(|| format!("Escena {}", idx + 1));
                let verb = if copy_from.is_some() {
                    "copiada y activada"
                } else {
                    "creada desde cero y activada"
                };
                self.ok_response(format!("Escena '{}' {}", label, verb))
            }
            Err(err) => self.err_response(err),
        }
    }

    /// Cambia la escena activa en el editor de escenarios para la canción actual.
    pub fn select_song_scene(&mut self, scene_index: i32) -> String {
        if scene_index < 0 {
            return self.err_response("Índice de escena inválido");
        }
        if let Err(err) = self.project.select_scene(scene_index as usize) {
            return self.err_response(err);
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        let label = self
            .project
            .active_song()
            .and_then(|s| s.scenes.get(scene_index as usize))
            .map(|sc| sc.name.clone())
            .unwrap_or_else(|| format!("Escena {}", scene_index + 1));
        self.ok_response(format!("Editando escena: {}", label))
    }

    /// Renombra una escena de la canción activa.
    pub fn rename_song_scene(&mut self, scene_index: i32, new_name: &str) -> String {
        if scene_index < 0 {
            return self.err_response("Índice de escena inválido");
        }
        if let Err(err) = self.project.rename_scene(scene_index as usize, new_name) {
            return self.err_response(err);
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Nombre de escena actualizado")
    }

    /// Elimina una escena de la canción activa conservando al menos 1 y limpiando assets huérfanos.
    pub fn delete_song_scene(&mut self, scene_index: i32) -> String {
        if scene_index < 0 {
            return self.err_response("Índice de escena inválido");
        }
        match self.project.delete_scene(scene_index as usize) {
            Ok(_) => {
                self.invalidate_compiled_bundle();
                self.save_active_project_now();
                self.prune_unreferenced_user_storage();
                self.ok_response("Escena eliminada de la canción")
            }
            Err(err) => self.err_response(err),
        }
    }
}
