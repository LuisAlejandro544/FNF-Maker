//! Archivo: engine/crates/pulse_core/src/project/dialogue.rs
//! Propósito: Modelo de datos, normalización, exportación y parser multi-motor de diálogos
//! opcionales previos a la canción (Psych Engine `.json`, V-Slice `.json`, Codename Engine `.xml`
//! y formato nativo FunkyAnvil). Si `enabled` es `false` o no hay líneas, la canción inicia
//! directamente con la cuenta regresiva BPM ("2, 1, ¡YA!").

use roxmltree::Document;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::HashMap;

/// Lado horizontal del escenario asociado a quien habla en la línea de diálogo.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum DialogueSide {
    #[default]
    Left,
    Center,
    Right,
}

impl DialogueSide {
    pub fn as_key(self) -> &'static str {
        match self {
            DialogueSide::Left => "left",
            DialogueSide::Center => "center",
            DialogueSide::Right => "right",
        }
    }

    pub fn from_str_loose(raw: &str) -> Self {
        let low = raw.trim().to_ascii_lowercase();
        match low.as_str() {
            "right" | "derecha" | "player" | "jugador" | "bf" | "boyfriend" | "protagonista" => {
                DialogueSide::Right
            }
            "center" | "centre" | "middle" | "centro" | "medio" | "gf" | "girlfriend"
            | "cabina" | "acompanante" => DialogueSide::Center,
            _ => DialogueSide::Left,
        }
    }

    /// Infere automáticamente el lado en el escenario a partir del nombre del hablante cuando
    /// el archivo importado (Psych / V-Slice) no incluye posición explícita.
    pub fn infer_from_speaker(speaker: &str) -> Self {
        let low = speaker.trim().to_ascii_lowercase();
        if low.is_empty() {
            return DialogueSide::Left;
        }
        if low == "bf"
            || low.starts_with("bf-")
            || low.starts_with("bf_")
            || low.contains("boyfriend")
            || low.contains("player")
            || low.contains("jugador")
            || low.contains("protagonista")
            || low.contains("pico-player")
        {
            return DialogueSide::Right;
        }
        if low == "gf"
            || low.starts_with("gf-")
            || low.starts_with("gf_")
            || low.contains("girlfriend")
            || low.contains("speaker")
            || low.contains("cabina")
            || low.contains("nene")
        {
            return DialogueSide::Center;
        }
        DialogueSide::Left
    }
}

/// Normaliza el estilo visual del cuadro de diálogo (`normal`, `angry`, `thought`, `shouting`).
pub fn normalize_dialogue_box_state(raw: &str) -> String {
    let low = raw.trim().to_ascii_lowercase();
    if low.contains("ang") || low.contains("eno") || low.contains("furi") || low.contains("mad") {
        "angry".to_string()
    } else if low.contains("thought")
        || low.contains("pens")
        || low.contains("whisp")
        || low.contains("susurr")
    {
        "thought".to_string()
    } else if low.contains("shout")
        || low.contains("scream")
        || low.contains("grit")
        || low.contains("spike")
    {
        "shouting".to_string()
    } else {
        "normal".to_string()
    }
}

/// Formatea un nombre legible a partir del identificador del personaje (`"bf-pixel"` -> `"Bf Pixel"`).
pub fn humanize_speaker_name(raw_speaker: &str) -> String {
    let cleaned = raw_speaker.trim();
    if cleaned.is_empty() {
        return "Personaje".to_string();
    }
    let low = cleaned.to_ascii_lowercase();
    if low == "bf" || low == "boyfriend" {
        return "Protagonista".to_string();
    }
    if low == "dad" || low == "opponent" {
        return "Rival".to_string();
    }
    if low == "gf" || low == "girlfriend" {
        return "Cabina".to_string();
    }
    cleaned
        .split(['_', '-', ' '])
        .filter(|part| !part.is_empty())
        .map(|part| {
            let mut chars = part.chars();
            match chars.next() {
                Some(first) => format!("{}{}", first.to_uppercase(), chars.as_str()),
                None => String::new(),
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

fn default_expression() -> String {
    "normal".to_string()
}

fn default_box_state() -> String {
    "normal".to_string()
}

fn default_dialogue_speed() -> f32 {
    0.045
}

fn default_true() -> bool {
    true
}

/// Línea individual dentro de una secuencia de diálogo previo a la canción.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueLine {
    #[serde(default)]
    pub speaker: String,
    #[serde(default)]
    pub display_name: String,
    #[serde(default)]
    pub side: DialogueSide,
    #[serde(default)]
    pub text: String,
    #[serde(default = "default_expression")]
    pub expression: String,
    #[serde(default = "default_box_state")]
    pub box_state: String,
    #[serde(default = "default_dialogue_speed")]
    pub speed: f32,
    #[serde(default)]
    pub sound: String,
    #[serde(default)]
    pub portrait_entity_id: Option<String>,
}

impl DialogueLine {
    pub fn sanitize(&mut self) {
        self.speaker = self.speaker.trim().to_string();
        if self.display_name.trim().is_empty() {
            self.display_name = humanize_speaker_name(&self.speaker);
        } else {
            self.display_name = self.display_name.trim().to_string();
        }
        self.text = self.text.trim().to_string();
        let expr = self.expression.trim();
        self.expression = if expr.is_empty() {
            default_expression()
        } else {
            expr.to_string()
        };
        self.box_state = normalize_dialogue_box_state(&self.box_state);
        self.speed = if self.speed.is_finite() {
            self.speed.clamp(0.008, 0.25)
        } else {
            default_dialogue_speed()
        };
        self.sound = self.sound.trim().to_string();
        if self
            .portrait_entity_id
            .as_deref()
            .is_some_and(|id| id.trim().is_empty())
        {
            self.portrait_entity_id = None;
        }
    }
}

/// Configuración completa y opcional de diálogos pre-canción de un `ModProject`.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueConfig {
    #[serde(default)]
    pub enabled: bool,
    #[serde(default = "default_true")]
    pub skip_allowed: bool,
    #[serde(default = "default_box_state")]
    pub box_style: String,
    #[serde(default)]
    pub source_format: Option<String>,
    #[serde(default)]
    pub source_name: Option<String>,
    #[serde(default)]
    pub lines: Vec<DialogueLine>,
}

impl Default for DialogueConfig {
    fn default() -> Self {
        Self {
            enabled: false,
            skip_allowed: true,
            box_style: default_box_state(),
            source_format: None,
            source_name: None,
            lines: Vec::new(),
        }
    }
}

impl DialogueConfig {
    /// Solo bloquea la cuenta regresiva inicial cuando el usuario activó los diálogos y hay al menos una línea válida.
    pub fn is_active_at_start(&self) -> bool {
        self.enabled && self.lines.iter().any(|l| !l.text.trim().is_empty())
    }

    pub fn sanitize(&mut self) {
        self.box_style = normalize_dialogue_box_state(&self.box_style);
        for line in &mut self.lines {
            line.sanitize();
        }
        self.lines.retain(|l| !l.text.is_empty());
    }
}

fn value_as_f32(v: Option<&Value>) -> Option<f32> {
    match v? {
        Value::Number(n) => n.as_f64().map(|x| x as f32),
        Value::String(s) => s.trim().parse::<f32>().ok(),
        _ => None,
    }
}

fn value_as_str<'a>(v: Option<&'a Value>) -> Option<&'a str> {
    v.and_then(|val| val.as_str())
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
}

fn extract_xml_text_recursive(node: roxmltree::Node<'_, '_>) -> String {
    let mut out = String::new();
    for child in node.descendants() {
        if child.is_text() {
            if let Some(t) = child.text() {
                out.push_str(t);
            }
        }
    }
    let normalized = out
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty())
        .collect::<Vec<_>>()
        .join(" ");
    normalized.trim().to_string()
}

fn parse_codename_dialogue_xml(cleaned: &str) -> Result<(DialogueConfig, &'static str), String> {
    let doc = Document::parse(cleaned)
        .map_err(|e| format!("XML de diálogo Codename inválido: {}", e))?;
    let root = doc.root_element();
    let root_name = root.tag_name().name().to_ascii_lowercase();
    if root_name != "dialogue" && root_name != "conversation" {
        return Err(format!(
            "Elemento raíz XML <{}> no reconocido para diálogo (esperado <dialogue>)",
            root.tag_name().name()
        ));
    }

    let box_style = root
        .attribute("box")
        .or_else(|| root.attribute("style"))
        .or_else(|| root.attribute("skin"))
        .map(normalize_dialogue_box_state)
        .unwrap_or_else(default_box_state);
    let skip_allowed = root
        .attribute("skipAllowed")
        .or_else(|| root.attribute("canSkip"))
        .map(|s| !matches!(s.trim().to_ascii_lowercase().as_str(), "false" | "0" | "no"))
        .unwrap_or(true);

    let mut char_map: HashMap<String, (DialogueSide, String)> = HashMap::new();
    for node in root.children().filter(|n| n.is_element()) {
        if node.tag_name().name().eq_ignore_ascii_case("char") {
            let name = node
                .attribute("name")
                .or_else(|| node.attribute("id"))
                .unwrap_or("")
                .trim();
            if name.is_empty() {
                continue;
            }
            let side = node
                .attribute("position")
                .or_else(|| node.attribute("side"))
                .map(DialogueSide::from_str_loose)
                .unwrap_or_else(|| DialogueSide::infer_from_speaker(name));
            let display = node
                .attribute("displayName")
                .or_else(|| node.attribute("title"))
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(|s| s.to_string())
                .unwrap_or_else(|| humanize_speaker_name(name));
            char_map.insert(name.to_ascii_lowercase(), (side, display));
        }
    }

    let mut lines: Vec<DialogueLine> = Vec::new();
    for node in root.children().filter(|n| n.is_element()) {
        let tag = node.tag_name().name().to_ascii_lowercase();
        if tag != "line" && tag != "dialogueline" {
            continue;
        }
        let speaker = node
            .attribute("char")
            .or_else(|| node.attribute("speaker"))
            .or_else(|| node.attribute("portrait"))
            .unwrap_or("dad")
            .trim()
            .to_string();
        let text = node
            .attribute("text")
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(|s| s.to_string())
            .unwrap_or_else(|| extract_xml_text_recursive(node));
        if text.is_empty() {
            continue;
        }
        let char_info = char_map.get(&speaker.to_ascii_lowercase());
        let side = node
            .attribute("position")
            .or_else(|| node.attribute("side"))
            .map(DialogueSide::from_str_loose)
            .or_else(|| char_info.map(|c| c.0))
            .unwrap_or_else(|| DialogueSide::infer_from_speaker(&speaker));
        let display_name = node
            .attribute("displayName")
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(|s| s.to_string())
            .or_else(|| char_info.map(|c| c.1.clone()))
            .unwrap_or_else(|| humanize_speaker_name(&speaker));
        let box_state = node
            .attribute("bubble")
            .or_else(|| node.attribute("boxState"))
            .or_else(|| node.attribute("box"))
            .map(normalize_dialogue_box_state)
            .unwrap_or_else(|| box_style.clone());
        let expression = node
            .attribute("expression")
            .or_else(|| node.attribute("anim"))
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("normal")
            .to_string();
        let speed = node
            .attribute("speed")
            .and_then(|s| s.trim().parse::<f32>().ok())
            .unwrap_or_else(default_dialogue_speed);
        let sound = node
            .attribute("sound")
            .or_else(|| node.attribute("sfx"))
            .unwrap_or("")
            .trim()
            .to_string();

        let mut line = DialogueLine {
            speaker,
            display_name,
            side,
            text,
            expression,
            box_state,
            speed,
            sound,
            portrait_entity_id: None,
        };
        line.sanitize();
        lines.push(line);
    }

    if lines.is_empty() {
        return Err("El diálogo XML de Codename no contiene etiquetas <line> con texto".to_string());
    }

    let mut cfg = DialogueConfig {
        enabled: true,
        skip_allowed,
        box_style,
        source_format: Some("codename".to_string()),
        source_name: None,
        lines,
    };
    cfg.sanitize();
    Ok((cfg, "codename"))
}

/// Parsea automáticamente archivos de diálogo de **Psych Engine** (`.json`),
/// **V-Slice** (`dialogue.json` / `conversation.json`), **Codename Engine** (`dialogue.xml`)
/// o el formato nativo de **FunkyAnvil**.
pub fn parse_dialogue_str(raw: &str) -> Result<(DialogueConfig, &'static str), String> {
    let cleaned = raw.trim_start_matches('\u{feff}').trim();
    if cleaned.is_empty() {
        return Err("Archivo de diálogo vacío".to_string());
    }
    if cleaned.starts_with('<') {
        return parse_codename_dialogue_xml(cleaned);
    }

    let root: Value =
        serde_json::from_str(cleaned).map_err(|e| format!("JSON de diálogo inválido: {}", e))?;

    let (arr, root_obj) = if let Some(list) = root.as_array() {
        (list, None)
    } else if let Some(obj) = root.as_object() {
        let list = obj
            .get("dialogue")
            .or_else(|| obj.get("lines"))
            .or_else(|| obj.get("conversation"))
            .and_then(|v| v.as_array())
            .ok_or_else(|| {
                "JSON de diálogo inválido: falta el arreglo 'dialogue' o 'lines'".to_string()
            })?;
        (list, Some(obj))
    } else {
        return Err("Formato JSON de diálogo no reconocido".to_string());
    };

    let has_vslice_root = root_obj.is_some_and(|o| o.contains_key("version"));
    let has_vslice_entry = arr.iter().any(|item| {
        item.as_object().is_some_and(|o| {
            o.contains_key("speaker")
                || o.contains_key("speakerAnimation")
                || o.contains_key("lines")
                || o.contains_key("boxAnimation")
        })
    });
    let has_native_entry = root_obj.is_some_and(|o| o.contains_key("skipAllowed"))
        || arr
            .iter()
            .any(|item| item.as_object().is_some_and(|o| o.contains_key("side")));

    let detected_format = if has_vslice_root || has_vslice_entry {
        "vslice"
    } else if has_native_entry {
        "funkyanvil"
    } else {
        "psych"
    };

    let skip_allowed = root_obj
        .and_then(|o| o.get("skipAllowed").or_else(|| o.get("canSkip")))
        .and_then(|v| v.as_bool())
        .unwrap_or(true);
    let box_style = root_obj
        .and_then(|o| {
            value_as_str(o.get("boxStyle").or_else(|| o.get("dialogueBox")))
                .map(normalize_dialogue_box_state)
        })
        .unwrap_or_else(default_box_state);

    let mut lines: Vec<DialogueLine> = Vec::new();
    for item in arr {
        let Some(obj) = item.as_object() else {
            continue;
        };
        let speaker = value_as_str(
            obj.get("speaker")
                .or_else(|| obj.get("portrait"))
                .or_else(|| obj.get("character")),
        )
        .unwrap_or("dad")
        .to_string();

        let display_name = value_as_str(obj.get("displayName").or_else(|| obj.get("name")))
            .map(|s| s.to_string())
            .unwrap_or_else(|| humanize_speaker_name(&speaker));

        let side = value_as_str(obj.get("side").or_else(|| obj.get("position")))
            .map(DialogueSide::from_str_loose)
            .unwrap_or_else(|| DialogueSide::infer_from_speaker(&speaker));

        let expression = value_as_str(
            obj.get("expression")
                .or_else(|| obj.get("speakerAnimation"))
                .or_else(|| obj.get("anim")),
        )
        .unwrap_or("normal")
        .to_string();

        let box_state = value_as_str(
            obj.get("boxState")
                .or_else(|| obj.get("boxAnimation"))
                .or_else(|| obj.get("box"))
                .or_else(|| obj.get("bubble")),
        )
        .map(normalize_dialogue_box_state)
        .unwrap_or_else(|| box_style.clone());

        let speed = value_as_f32(obj.get("speed")).unwrap_or_else(default_dialogue_speed);
        let sound = value_as_str(obj.get("sound").or_else(|| obj.get("sfx")))
            .unwrap_or("")
            .to_string();
        let portrait_entity_id =
            value_as_str(obj.get("portraitEntityId").or_else(|| obj.get("entityId")))
                .map(|s| s.to_string());

        // V-Slice puede agrupar múltiples párrafos dentro de `lines: ["...", "..."]`
        if let Some(sub_lines) = obj.get("lines").and_then(|v| v.as_array()) {
            let mut pushed_any = false;
            for raw_sub in sub_lines {
                if let Some(txt) = raw_sub.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                    let mut line = DialogueLine {
                        speaker: speaker.clone(),
                        display_name: display_name.clone(),
                        side,
                        text: txt.to_string(),
                        expression: expression.clone(),
                        box_state: box_state.clone(),
                        speed,
                        sound: sound.clone(),
                        portrait_entity_id: portrait_entity_id.clone(),
                    };
                    line.sanitize();
                    lines.push(line);
                    pushed_any = true;
                }
            }
            if pushed_any {
                continue;
            }
        }

        let Some(text) = value_as_str(obj.get("text")) else {
            continue;
        };
        let mut line = DialogueLine {
            speaker,
            display_name,
            side,
            text: text.to_string(),
            expression,
            box_state,
            speed,
            sound,
            portrait_entity_id,
        };
        line.sanitize();
        lines.push(line);
    }

    if lines.is_empty() {
        return Err("No se encontraron líneas válidas con texto en el diálogo".to_string());
    }

    let mut cfg = DialogueConfig {
        enabled: true,
        skip_allowed,
        box_style,
        source_format: Some(detected_format.to_string()),
        source_name: None,
        lines,
    };
    cfg.sanitize();
    Ok((cfg, detected_format))
}

/// Exporta el diálogo actual a formato compatible con Psych Engine (`dialogue.json`).
pub fn export_psych_dialogue_json(cfg: &DialogueConfig) -> String {
    let entries: Vec<Value> = cfg
        .lines
        .iter()
        .map(|l| {
            json!({
                "portrait": if l.speaker.is_empty() { l.side.as_key() } else { &l.speaker },
                "expression": l.expression,
                "text": l.text,
                "boxState": l.box_state,
                "speed": l.speed,
                "sound": l.sound,
                "side": l.side.as_key(),
                "displayName": l.display_name,
            })
        })
        .collect();
    serde_json::to_string_pretty(&json!({
        "enabled": cfg.enabled,
        "skipAllowed": cfg.skip_allowed,
        "boxStyle": cfg.box_style,
        "dialogue": entries
    }))
    .unwrap_or_else(|_| "{\"dialogue\":[]}".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_psych_engine_dialogue_json() {
        let raw = r#"{
            "dialogue": [
                {
                    "portrait": "dad",
                    "expression": "normal",
                    "text": "¿Listo para perder frente a todos?",
                    "boxState": "normal",
                    "speed": 0.05,
                    "sound": ""
                },
                {
                    "portrait": "bf",
                    "expression": "excited",
                    "text": "¡Beep boop! ¡Cuando quieras!",
                    "boxState": "angry",
                    "speed": 0.03,
                    "sound": "pixelText"
                }
            ]
        }"#;
        let (cfg, fmt) = parse_dialogue_str(raw).unwrap();
        assert_eq!(fmt, "psych");
        assert!(cfg.is_active_at_start());
        assert_eq!(cfg.lines.len(), 2);
        assert_eq!(cfg.lines[0].side, DialogueSide::Left);
        assert_eq!(cfg.lines[0].display_name, "Rival");
        assert_eq!(cfg.lines[1].side, DialogueSide::Right);
        assert_eq!(cfg.lines[1].display_name, "Protagonista");
        assert_eq!(cfg.lines[1].box_state, "angry");
        assert_eq!(cfg.lines[1].sound, "pixelText");
    }

    #[test]
    fn parses_vslice_dialogue_with_lines_array_and_text_fallback() {
        let raw = r#"\uFEFF{
            "version": "1.0.0",
            "dialogue": [
                {
                    "speaker": "girlfriend",
                    "speakerAnimation": "cheer",
                    "box": "thought",
                    "lines": ["¡Bienvenidos al escenario!", "Recuerden seguir el ritmo."]
                },
                {
                    "speaker": "boyfriend",
                    "speakerAnimation": "talk",
                    "box": "normal",
                    "text": "¡Vamos a darle!"
                }
            ]
        }"#;
        let cleaned = raw.replace("\\uFEFF", "\u{FEFF}");
        let (cfg, fmt) = parse_dialogue_str(&cleaned).unwrap();
        assert_eq!(fmt, "vslice");
        assert_eq!(cfg.lines.len(), 3);
        assert_eq!(cfg.lines[0].side, DialogueSide::Center);
        assert_eq!(cfg.lines[0].box_state, "thought");
        assert_eq!(cfg.lines[1].text, "Recuerden seguir el ritmo.");
        assert_eq!(cfg.lines[2].side, DialogueSide::Right);
        assert_eq!(cfg.lines[2].expression, "talk");
    }

    #[test]
    fn parses_codename_engine_dialogue_xml_stripping_format_tags() {
        let xml = r##"
        <dialogue box="default" skipAllowed="true">
            <char name="pico" position="left" displayName="Pico"/>
            <char name="bf" position="right"/>
            <line char="pico" speed="0.04" bubble="angry">
                ¡No te muevas! <format color="#FF3355">Esta ronda</format> es mía.
            </line>
            <line char="bf" speed="0.05" bubble="normal">¡Beep!</line>
        </dialogue>
        "##;
        let (cfg, fmt) = parse_dialogue_str(xml).unwrap();
        assert_eq!(fmt, "codename");
        assert_eq!(cfg.lines.len(), 2);
        assert_eq!(cfg.lines[0].side, DialogueSide::Left);
        assert_eq!(cfg.lines[0].display_name, "Pico");
        assert_eq!(cfg.lines[0].box_state, "angry");
        assert_eq!(cfg.lines[0].text, "¡No te muevas! Esta ronda es mía.");
        assert_eq!(cfg.lines[1].side, DialogueSide::Right);
        assert_eq!(cfg.lines[1].display_name, "Protagonista");
    }

    #[test]
    fn disabled_or_empty_dialogue_does_not_block_song_start() {
        let def = DialogueConfig::default();
        assert!(!def.is_active_at_start());
        let exported = export_psych_dialogue_json(&def);
        assert!(exported.contains("\"dialogue\": []"));
    }
}
