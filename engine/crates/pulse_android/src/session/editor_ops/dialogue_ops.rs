//! Archivo: engine/crates/pulse_android/src/session/editor_ops/dialogue_ops.rs
//! Propósito: Operaciones de edición e importación/exportación de diálogos pre-canción
//! en `EngineSession`: importa archivos Psych Engine (`.json`), V-Slice (`.json`),
//! Codename Engine (`.xml`) y permite activar, añadir, editar, reordenar o eliminar líneas.

use crate::session::{EngineSession, friendly_import_name};
use pulse_core::project::dialogue::{DialogueConfig, DialogueLine, DialogueSide};
use pulse_core::{export_psych_dialogue_json, normalize_dialogue_box_state, parse_dialogue_str};
use std::path::PathBuf;

impl EngineSession {
    pub fn import_dialogue(&mut self, path: PathBuf) -> String {
        match std::fs::read_to_string(&path) {
            Ok(raw) => match parse_dialogue_str(&raw) {
                Ok((mut cfg, fmt)) => {
                    let count = cfg.lines.len();
                    let display_name = friendly_import_name(&path);
                    cfg.source_name = Some(display_name.clone());
                    self.project.dialogue = cfg;
                    self.invalidate_compiled_bundle();
                    self.save_active_project_now();
                    let fmt_label = match fmt {
                        "vslice" => "V-Slice",
                        "codename" => "Codename XML",
                        "funkyanvil" => "FunkyAnvil",
                        _ => "Psych Engine",
                    };
                    self.ok_response(format!(
                        "Diálogo '{}' importado ({} líneas · {})",
                        display_name, count, fmt_label
                    ))
                }
                Err(e) => self.err_response(format!("Diálogo inválido: {}", e)),
            },
            Err(e) => self.err_response(format!("No se pudo leer el diálogo: {}", e)),
        }
    }

    pub fn export_dialogue_json(&self) -> String {
        export_psych_dialogue_json(&self.project.dialogue)
    }

    pub fn set_dialogue_settings(
        &mut self,
        enabled: bool,
        skip_allowed: bool,
        box_style: &str,
    ) -> String {
        self.project.dialogue.enabled = enabled;
        self.project.dialogue.skip_allowed = skip_allowed;
        self.project.dialogue.box_style = normalize_dialogue_box_state(box_style);
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(if enabled {
            "Diálogo previo a la canción activado"
        } else {
            "Diálogo previo desactivado (inicia directo con 2, 1, ¡YA!)"
        })
    }

    #[allow(clippy::too_many_arguments)]
    pub fn upsert_dialogue_line(
        &mut self,
        index: i32,
        speaker: &str,
        display_name: &str,
        side: &str,
        text: &str,
        expression: &str,
        box_state: &str,
        speed: f32,
        sound: &str,
        portrait_entity_id: &str,
    ) -> String {
        if text.trim().is_empty() {
            return self.err_response("Escribe un texto para la línea de diálogo");
        }
        let parsed_side = if side.trim().is_empty() {
            DialogueSide::infer_from_speaker(speaker)
        } else {
            DialogueSide::from_str_loose(side)
        };
        let mut line = DialogueLine {
            speaker: speaker.to_string(),
            display_name: display_name.to_string(),
            side: parsed_side,
            text: text.to_string(),
            expression: expression.to_string(),
            box_state: box_state.to_string(),
            speed,
            sound: sound.to_string(),
            portrait_entity_id: if portrait_entity_id.trim().is_empty() {
                None
            } else {
                Some(portrait_entity_id.trim().to_string())
            },
        };
        line.sanitize();

        let was_empty = self.project.dialogue.lines.is_empty();
        if index >= 0 && (index as usize) < self.project.dialogue.lines.len() {
            self.project.dialogue.lines[index as usize] = line;
        } else {
            self.project.dialogue.lines.push(line);
            if was_empty {
                self.project.dialogue.enabled = true;
            }
        }
        self.project.dialogue.sanitize();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Línea de diálogo guardada")
    }

    pub fn remove_dialogue_line(&mut self, index: usize) -> String {
        if index >= self.project.dialogue.lines.len() {
            return self.err_response("Índice de línea de diálogo fuera de rango");
        }
        self.project.dialogue.lines.remove(index);
        self.project.dialogue.sanitize();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Línea de diálogo eliminada")
    }

    pub fn move_dialogue_line(&mut self, from_index: usize, to_index: usize) -> String {
        let len = self.project.dialogue.lines.len();
        if from_index >= len || to_index >= len {
            return self.err_response("Índice de reordenamiento fuera de rango");
        }
        if from_index != to_index {
            let item = self.project.dialogue.lines.remove(from_index);
            self.project.dialogue.lines.insert(to_index, item);
            self.invalidate_compiled_bundle();
            self.save_active_project_now();
        }
        self.ok_response("Orden de diálogo actualizado")
    }

    pub fn clear_dialogue(&mut self) -> String {
        self.project.dialogue = DialogueConfig::default();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Diálogo limpiado y desactivado")
    }
}
