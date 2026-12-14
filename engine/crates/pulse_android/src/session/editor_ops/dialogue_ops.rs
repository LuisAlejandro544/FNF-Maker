//! Archivo: engine/crates/pulse_android/src/session/editor_ops/dialogue_ops.rs
//! Propósito: Operaciones de edición e importación/exportación de diálogos pre-canción
//! en `EngineSession`: importa archivos Psych Engine (`.json`), V-Slice (`.json`),
//! Codename Engine (`.xml`), retratos de personaje y burbujas de diálogo personalizadas
//! (`.json`/`.xml` + `.png`/`.webp` + Sparrow `.xml`), preservando retratos y burbuja al
//! reemplazar líneas del diálogo.

use crate::session::{EngineSession, friendly_import_name};
use pulse_core::project::dialogue::{
    DialogueBubbleAsset, DialogueConfig, DialogueLine, DialoguePortraitAsset, DialogueSide,
    humanize_speaker_name, parse_dialogue_bubble_str, parse_dialogue_portrait_str,
    sanitize_dialogue_portrait_id,
};
use pulse_core::sparrow::SparrowAtlas;
use pulse_core::{export_psych_dialogue_json, normalize_dialogue_box_state, parse_dialogue_str};
use std::path::{Path, PathBuf};

fn path_stem_hint(path: &Path) -> String {
    path.file_stem()
        .and_then(|s| s.to_str())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("portrait")
        .to_string()
}

fn clean_portrait_target_id(portrait_id: &str, path: &Path) -> String {
    let trimmed = portrait_id.trim();
    if trimmed.is_empty() {
        sanitize_dialogue_portrait_id(&path_stem_hint(path))
    } else {
        sanitize_dialogue_portrait_id(trimmed)
    }
}

impl EngineSession {
    fn upsert_parsed_portrait(
        &mut self,
        mut parsed: DialoguePortraitAsset,
        explicit_id: &str,
        config_name: String,
    ) -> String {
        if !explicit_id.trim().is_empty() {
            let clean = sanitize_dialogue_portrait_id(explicit_id);
            parsed.id = clean.clone();
            parsed.display_name = humanize_speaker_name(&clean);
        }
        parsed.config_path = Some(PathBuf::from(config_name));
        parsed.sanitize();

        if let Some(existing) = self
            .project
            .dialogue
            .portraits
            .iter_mut()
            .find(|p| p.id.eq_ignore_ascii_case(&parsed.id))
        {
            existing.side = parsed.side;
            if parsed.image_stem.is_some() {
                existing.image_stem = parsed.image_stem;
            }
            existing.config_path = parsed.config_path;
            existing.position = parsed.position;
            existing.scale = parsed.scale;
            existing.flip_x = parsed.flip_x;
            existing.no_antialiasing = parsed.no_antialiasing;
            existing.source_format = parsed.source_format.clone();
            existing.animations = parsed.animations.clone();
            existing.sanitize();
        } else {
            self.project.dialogue.portraits.push(parsed.clone());
        }
        self.project.dialogue.sanitize();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        parsed.id
    }

    fn apply_parsed_bubble(&mut self, mut parsed: DialogueBubbleAsset, config_name: String) {
        parsed.config_path = Some(PathBuf::from(config_name));
        if let Some(existing) = self.project.dialogue.bubble.as_mut() {
            if parsed.image_stem.is_some() {
                existing.image_stem = parsed.image_stem;
            }
            existing.config_path = parsed.config_path;
            existing.position = parsed.position;
            existing.text_offsets = parsed.text_offsets;
            existing.scale = parsed.scale;
            existing.flip_x = parsed.flip_x;
            existing.no_antialiasing = parsed.no_antialiasing;
            existing.source_format = parsed.source_format;
            existing.animations = parsed.animations;
            existing.sanitize();
        } else {
            parsed.sanitize();
            self.project.dialogue.bubble = Some(parsed);
        }
        self.project.dialogue.sanitize();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
    }

    pub fn import_dialogue(&mut self, path: PathBuf) -> String {
        match std::fs::read_to_string(&path) {
            Ok(raw) => match parse_dialogue_str(&raw) {
                Ok((mut cfg, fmt)) => {
                    let count = cfg.lines.len();
                    let display_name = friendly_import_name(&path);
                    let existing_portraits = self.project.dialogue.portraits.clone();
                    let existing_bubble = self.project.dialogue.bubble.clone();
                    cfg.source_name = Some(display_name.clone());
                    cfg.portraits = existing_portraits;
                    cfg.bubble = existing_bubble;
                    cfg.sanitize();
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
                Err(dlg_err) => {
                    let hint = path_stem_hint(&path);
                    if let Ok(parsed_portrait) = parse_dialogue_portrait_str(&raw, &hint) {
                        let display_name = friendly_import_name(&path);
                        let fmt_label = match parsed_portrait.source_format.as_str() {
                            "codename" => "Codename XML",
                            "vslice" => "V-Slice Speaker",
                            _ => "Psych Engine",
                        };
                        let anim_count = parsed_portrait.animations.len();
                        let saved_id =
                            self.upsert_parsed_portrait(parsed_portrait, "", display_name.clone());
                        return self.ok_response(format!(
                            "Personaje de diálogo '{}' ({} · {} animaciones) importado desde '{}'. Adjunta ahora su .png y .xml en Retratos.",
                            saved_id, fmt_label, anim_count, display_name
                        ));
                    }
                    if let Ok(parsed_bubble) = parse_dialogue_bubble_str(&raw) {
                        let display_name = friendly_import_name(&path);
                        let fmt_label = match parsed_bubble.source_format.as_str() {
                            "codename" => "Codename XML",
                            "vslice" => "V-Slice Box",
                            _ => "Psych Engine",
                        };
                        let anim_count = parsed_bubble.animations.len();
                        self.apply_parsed_bubble(parsed_bubble, display_name.clone());
                        return self.ok_response(format!(
                            "Burbuja de diálogo ({} · {} animaciones) importada desde '{}'. Adjunta su .png y .xml en Burbuja.",
                            fmt_label, anim_count, display_name
                        ));
                    }
                    self.err_response(format!("Diálogo inválido: {}", dlg_err))
                }
            },
            Err(e) => self.err_response(format!("No se pudo leer el diálogo: {}", e)),
        }
    }

    /// Importa un descriptor de retrato/personaje de diálogo (Psych `.json`, V-Slice `speakers/*.json` o Codename `.xml`).
    pub fn import_dialogue_portrait_config(&mut self, portrait_id: &str, path: PathBuf) -> String {
        let raw = match std::fs::read_to_string(&path) {
            Ok(s) => s,
            Err(e) => return self.err_response(format!("No se pudo leer el retrato: {}", e)),
        };
        let hint = if portrait_id.trim().is_empty() {
            path_stem_hint(&path)
        } else {
            portrait_id.trim().to_string()
        };
        let parsed = match parse_dialogue_portrait_str(&raw, &hint) {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };
        let anim_count = parsed.animations.len();
        let fmt_label = match parsed.source_format.as_str() {
            "codename" => "Codename XML",
            "vslice" => "V-Slice JSON",
            _ => "Psych JSON",
        };
        let config_name = friendly_import_name(&path);
        let saved_id = self.upsert_parsed_portrait(parsed, portrait_id, config_name);
        self.ok_response(format!(
            "Configuración de retrato '{}' importada ({} · {} anims)",
            saved_id, fmt_label, anim_count
        ))
    }

    /// Importa y adopta el spritesheet `.png` / `.webp` de un retrato de diálogo.
    pub fn import_dialogue_portrait_png(&mut self, portrait_id: &str, path: PathBuf) -> String {
        if !path.is_file() {
            return self.err_response("Imagen de retrato no encontrada");
        }
        let target_id = clean_portrait_target_id(portrait_id, &path);
        let dest = match self.adopt_permanent_asset(&path, "dialogue", &format!("dlg_{}", target_id))
        {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };

        let stem = path_stem_hint(&path);
        let mut old_image: Option<PathBuf> = None;
        if let Some(existing) = self
            .project
            .dialogue
            .portraits
            .iter_mut()
            .find(|p| p.id.eq_ignore_ascii_case(&target_id))
        {
            old_image = existing.image_path.replace(dest);
            if existing.image_stem.is_none() {
                existing.image_stem = Some(stem);
            }
            existing.sanitize();
        } else {
            let mut created = DialoguePortraitAsset {
                id: target_id.clone(),
                display_name: humanize_speaker_name(&target_id),
                side: DialogueSide::infer_from_speaker(&target_id),
                image_stem: Some(stem),
                image_path: Some(dest),
                xml_path: None,
                config_path: None,
                position: [0.0, 0.0],
                scale: 1.0,
                flip_x: false,
                no_antialiasing: false,
                source_format: "manual".to_string(),
                animations: Vec::new(),
                atlas: None,
            };
            created.sanitize();
            self.project.dialogue.portraits.push(created);
        }

        self.project.dialogue.sanitize();
        self.remove_managed_asset_if_unreferenced(old_image.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!("Spritesheet de retrato '{}' cargado", target_id))
    }

    /// Importa el atlas Sparrow `.xml` de un retrato de diálogo.
    pub fn import_dialogue_portrait_xml(&mut self, portrait_id: &str, path: PathBuf) -> String {
        let raw = match std::fs::read_to_string(&path) {
            Ok(s) => s,
            Err(e) => return self.err_response(format!("No se pudo leer el XML del retrato: {}", e)),
        };
        let atlas = match SparrowAtlas::from_xml_str(&raw) {
            Ok(a) => a,
            Err(e) => return self.err_response(format!("XML Sparrow de retrato inválido: {}", e)),
        };
        let target_id = clean_portrait_target_id(portrait_id, &path);
        let xml_name = friendly_import_name(&path);
        let anim_count = atlas.animations.len();
        let frame_count: usize = atlas.animations.values().map(|a| a.frames.len()).sum();

        if let Some(existing) = self
            .project
            .dialogue
            .portraits
            .iter_mut()
            .find(|p| p.id.eq_ignore_ascii_case(&target_id))
        {
            existing.xml_path = Some(PathBuf::from(&xml_name));
            existing.atlas = Some(atlas);
            existing.sanitize();
        } else {
            let mut created = DialoguePortraitAsset {
                id: target_id.clone(),
                display_name: humanize_speaker_name(&target_id),
                side: DialogueSide::infer_from_speaker(&target_id),
                image_stem: Some(path_stem_hint(&path)),
                image_path: None,
                xml_path: Some(PathBuf::from(&xml_name)),
                config_path: None,
                position: [0.0, 0.0],
                scale: 1.0,
                flip_x: false,
                no_antialiasing: false,
                source_format: "manual".to_string(),
                animations: Vec::new(),
                atlas: Some(atlas),
            };
            created.sanitize();
            self.project.dialogue.portraits.push(created);
        }

        self.project.dialogue.sanitize();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!(
            "Atlas XML '{}' cargado para retrato '{}' ({} anims · {} frames)",
            xml_name, target_id, anim_count, frame_count
        ))
    }

    /// Elimina un retrato de diálogo configurado y limpia su textura administrada si ya no se usa.
    pub fn remove_dialogue_portrait(&mut self, portrait_id: &str) -> String {
        let target = portrait_id.trim();
        let Some(pos) = self
            .project
            .dialogue
            .portraits
            .iter()
            .position(|p| p.id.eq_ignore_ascii_case(target))
        else {
            return self.err_response("Retrato de diálogo no encontrado");
        };
        let removed = self.project.dialogue.portraits.remove(pos);
        self.remove_managed_asset_if_unreferenced(removed.image_path.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!("Retrato '{}' eliminado", removed.id))
    }

    /// Importa un descriptor `.json` / `.xml` de burbuja de diálogo (Psych `speech_bubble.json`,
    /// V-Slice `dialogue/boxes/*.json` o Codename `<dialoguebox>`).
    pub fn import_dialogue_bubble_config(&mut self, path: PathBuf) -> String {
        let raw = match std::fs::read_to_string(&path) {
            Ok(s) => s,
            Err(e) => return self.err_response(format!("No se pudo leer la burbuja: {}", e)),
        };
        let parsed = match parse_dialogue_bubble_str(&raw) {
            Ok(b) => b,
            Err(e) => return self.err_response(e),
        };
        let anim_count = parsed.animations.len();
        let fmt_label = match parsed.source_format.as_str() {
            "codename" => "Codename XML",
            "vslice" => "V-Slice Box",
            _ => "Psych JSON",
        };
        let config_name = friendly_import_name(&path);
        self.apply_parsed_bubble(parsed, config_name);
        self.ok_response(format!(
            "Configuración de burbuja importada ({} · {} anims)",
            fmt_label, anim_count
        ))
    }

    /// Importa y adopta el spritesheet `.png` / `.webp` de la burbuja de diálogo.
    pub fn import_dialogue_bubble_png(&mut self, path: PathBuf) -> String {
        if !path.is_file() {
            return self.err_response("Imagen de burbuja no encontrada");
        }
        let dest = match self.adopt_permanent_asset(&path, "dialogue", "dlg_bubble") {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };

        let stem = path_stem_hint(&path);
        let mut old_image: Option<PathBuf> = None;
        if let Some(existing) = self.project.dialogue.bubble.as_mut() {
            old_image = existing.image_path.replace(dest);
            if existing.image_stem.is_none() {
                existing.image_stem = Some(stem);
            }
            existing.sanitize();
        } else {
            let mut created = DialogueBubbleAsset {
                image_stem: Some(stem),
                image_path: Some(dest),
                ..DialogueBubbleAsset::default()
            };
            created.sanitize();
            self.project.dialogue.bubble = Some(created);
        }

        self.project.dialogue.sanitize();
        self.remove_managed_asset_if_unreferenced(old_image.as_deref());
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Spritesheet de burbuja cargado")
    }

    /// Importa el atlas Sparrow `.xml` de la burbuja de diálogo.
    pub fn import_dialogue_bubble_xml(&mut self, path: PathBuf) -> String {
        let raw = match std::fs::read_to_string(&path) {
            Ok(s) => s,
            Err(e) => return self.err_response(format!("No se pudo leer el XML de la burbuja: {}", e)),
        };
        let atlas = match SparrowAtlas::from_xml_str(&raw) {
            Ok(a) => a,
            Err(e) => return self.err_response(format!("XML Sparrow de burbuja inválido: {}", e)),
        };
        let xml_name = friendly_import_name(&path);
        let anim_count = atlas.animations.len();
        let frame_count: usize = atlas.animations.values().map(|a| a.frames.len()).sum();

        if let Some(existing) = self.project.dialogue.bubble.as_mut() {
            existing.xml_path = Some(PathBuf::from(&xml_name));
            existing.atlas = Some(atlas);
            existing.sanitize();
        } else {
            let mut created = DialogueBubbleAsset {
                image_stem: Some(path_stem_hint(&path)),
                xml_path: Some(PathBuf::from(&xml_name)),
                atlas: Some(atlas),
                ..DialogueBubbleAsset::default()
            };
            created.sanitize();
            self.project.dialogue.bubble = Some(created);
        }

        self.project.dialogue.sanitize();
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!(
            "Atlas XML '{}' cargado para la burbuja ({} anims · {} frames)",
            xml_name, anim_count, frame_count
        ))
    }

    /// Elimina la burbuja personalizada del diálogo actual y vuelve al cuadro nativo.
    pub fn clear_dialogue_bubble(&mut self) -> String {
        let old_bubble = self.project.dialogue.bubble.take();
        if let Some(b) = old_bubble {
            self.remove_managed_asset_if_unreferenced(b.image_path.as_deref());
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Burbuja personalizada eliminada")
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
        let old_portraits = std::mem::take(&mut self.project.dialogue.portraits);
        let old_bubble = self.project.dialogue.bubble.take();
        self.project.dialogue = DialogueConfig::default();
        for p in &old_portraits {
            self.remove_managed_asset_if_unreferenced(p.image_path.as_deref());
        }
        if let Some(b) = old_bubble {
            self.remove_managed_asset_if_unreferenced(b.image_path.as_deref());
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Diálogo limpiado y desactivado")
    }
}

