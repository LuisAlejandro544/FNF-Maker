//! Archivo: engine/crates/pulse_core/src/project/dialogue.rs
//! Propósito: Modelo de datos, normalización, exportación y parser multi-motor de diálogos
//! opcionales previos a la canción (Psych Engine `.json`, V-Slice `.json`, Codename Engine `.xml`
//! y formato nativo FunkyAnvil), incluyendo soporte completo de personajes/retratos de diálogo
//! (`DialoguePortraitAsset`: Psych Engine `dialogue_pos`/`idle_name`/`loop_name` `.json`,
//! Codename Engine `<character><anim/></character>` `.xml` y spritesheets Sparrow `.png` + `.xml`).

use crate::sparrow::xml_parser::{natural_frame_cmp, strip_trailing_frame_digits};
use crate::sparrow::{SparrowAtlas, SparrowFrame};
use roxmltree::Document;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::HashMap;
use std::path::PathBuf;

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

/// Normaliza el identificador de un retrato de diálogo conservando guiones y subguiones.
pub fn sanitize_dialogue_portrait_id(raw: &str) -> String {
    let cleaned: String = raw
        .trim()
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '_' || c == '-' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = cleaned.trim_matches('_');
    if trimmed.is_empty() {
        "portrait".to_string()
    } else {
        trimmed.chars().take(48).collect()
    }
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

fn default_portrait_fps() -> f32 {
    24.0
}

fn default_one() -> f32 {
    1.0
}

fn default_portrait_source_format() -> String {
    "manual".to_string()
}

fn default_true() -> bool {
    true
}

/// Animación individual de un retrato de diálogo (Psych `idle_name`/`loop_name` o Codename `<anim>`).
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DialoguePortraitAnim {
    #[serde(default = "default_expression")]
    pub name: String,
    #[serde(default)]
    pub idle_name: String,
    #[serde(default)]
    pub loop_name: Option<String>,
    #[serde(default)]
    pub idle_offsets: [f32; 2],
    #[serde(default)]
    pub loop_offsets: [f32; 2],
    #[serde(default = "default_portrait_fps")]
    pub fps: f32,
    #[serde(default)]
    pub looped: bool,
}

impl DialoguePortraitAnim {
    pub fn sanitize(&mut self) {
        self.name = self.name.trim().to_string();
        if self.name.is_empty() {
            self.name = default_expression();
        }
        self.idle_name = self.idle_name.trim().to_string();
        self.loop_name = self
            .loop_name
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string);
        for v in &mut self.idle_offsets {
            if !v.is_finite() {
                *v = 0.0;
            }
        }
        for v in &mut self.loop_offsets {
            if !v.is_finite() {
                *v = 0.0;
            }
        }
        self.fps = if self.fps.is_finite() {
            self.fps.clamp(1.0, 60.0)
        } else {
            default_portrait_fps()
        };
    }
}

/// Personaje/retrato de diálogo importado desde Psych Engine (`.json` + `.png` + `.xml`),
/// Codename Engine (`<character>` `.xml` + `.png` + `.xml`) o carga manual de sprites.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DialoguePortraitAsset {
    pub id: String,
    #[serde(default)]
    pub display_name: String,
    #[serde(default)]
    pub side: DialogueSide,
    #[serde(default)]
    pub image_stem: Option<String>,
    #[serde(default)]
    pub image_path: Option<PathBuf>,
    #[serde(default)]
    pub xml_path: Option<PathBuf>,
    #[serde(default)]
    pub config_path: Option<PathBuf>,
    #[serde(default)]
    pub position: [f32; 2],
    #[serde(default = "default_one")]
    pub scale: f32,
    #[serde(default)]
    pub flip_x: bool,
    #[serde(default)]
    pub no_antialiasing: bool,
    #[serde(default = "default_portrait_source_format")]
    pub source_format: String,
    #[serde(default)]
    pub animations: Vec<DialoguePortraitAnim>,
    #[serde(default)]
    pub atlas: Option<SparrowAtlas>,
}

impl DialoguePortraitAsset {
    pub fn sanitize(&mut self) {
        self.id = sanitize_dialogue_portrait_id(&self.id);
        if self.display_name.trim().is_empty() {
            self.display_name = humanize_speaker_name(&self.id);
        } else {
            self.display_name = self.display_name.trim().to_string();
        }
        self.image_stem = self
            .image_stem
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string);
        for v in &mut self.position {
            if !v.is_finite() {
                *v = 0.0;
            }
        }
        self.scale = if self.scale.is_finite() {
            self.scale.clamp(0.1, 6.0)
        } else {
            1.0
        };
        if self.source_format.trim().is_empty() {
            self.source_format = default_portrait_source_format();
        } else {
            self.source_format = self.source_format.trim().to_string();
        }
        for anim in &mut self.animations {
            anim.sanitize();
        }
        self.animations
            .retain(|a| !a.idle_name.is_empty() || a.loop_name.is_some());
    }
}

/// Resuelve fotogramas de un `SparrowAtlas` para una etiqueta de animación de diálogo
/// (`idle_name` / `loop_name` en Psych o `anim` en Codename). Soporta prefijos OpenFL como
/// `"BF0"` -> `"BF0000"`, `"BF0001"` además de coincidencia exacta/normalizada.
pub fn resolve_portrait_frames_by_prefix<'a>(
    atlas: &'a SparrowAtlas,
    query: &str,
) -> Vec<&'a SparrowFrame> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }

    let mut exact_prefix: Vec<&SparrowFrame> = atlas
        .animations
        .values()
        .flat_map(|anim| anim.frames.iter())
        .filter(|f| f.raw_name.starts_with(q))
        .collect();
    if !exact_prefix.is_empty() {
        exact_prefix.sort_by(|a, b| natural_frame_cmp(&a.raw_name, &b.raw_name));
        return exact_prefix;
    }

    let q_low = q.to_ascii_lowercase();
    let mut ci_prefix: Vec<&SparrowFrame> = atlas
        .animations
        .values()
        .flat_map(|anim| anim.frames.iter())
        .filter(|f| f.raw_name.to_ascii_lowercase().starts_with(&q_low))
        .collect();
    if !ci_prefix.is_empty() {
        ci_prefix.sort_by(|a, b| natural_frame_cmp(&a.raw_name, &b.raw_name));
        return ci_prefix;
    }

    let stripped = strip_trailing_frame_digits(q).to_ascii_lowercase();
    for (k, anim) in &atlas.animations {
        let k_low = k.to_ascii_lowercase();
        if k_low == q_low || (!stripped.is_empty() && k_low == stripped) {
            return anim.frames.iter().collect();
        }
    }

    Vec::new()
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
    #[serde(default)]
    pub portraits: Vec<DialoguePortraitAsset>,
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
            portraits: Vec::new(),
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

        let mut deduped: Vec<DialoguePortraitAsset> = Vec::with_capacity(self.portraits.len());
        for mut portrait in self.portraits.drain(..) {
            portrait.sanitize();
            if portrait.id.trim().is_empty() {
                continue;
            }
            if let Some(pos) = deduped
                .iter()
                .position(|p| p.id.eq_ignore_ascii_case(&portrait.id))
            {
                deduped[pos] = portrait;
            } else {
                deduped.push(portrait);
            }
        }
        self.portraits = deduped;
    }
}

fn value_as_f32(v: Option<&Value>) -> Option<f32> {
    match v? {
        Value::Number(n) => n.as_f64().map(|x| x as f32),
        Value::String(s) => s.trim().parse::<f32>().ok(),
        _ => None,
    }
}

fn value_as_bool(v: Option<&Value>) -> Option<bool> {
    match v? {
        Value::Bool(b) => Some(*b),
        Value::Number(n) => n.as_i64().map(|x| x != 0),
        Value::String(s) => match s.trim().to_ascii_lowercase().as_str() {
            "true" | "1" | "yes" | "si" | "sí" => Some(true),
            "false" | "0" | "no" => Some(false),
            _ => None,
        },
        _ => None,
    }
}

fn value_as_str<'a>(v: Option<&'a Value>) -> Option<&'a str> {
    v.and_then(|val| val.as_str())
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
}

fn value_as_xy(v: Option<&Value>) -> [f32; 2] {
    let Some(arr) = v.and_then(|val| val.as_array()) else {
        return [0.0, 0.0];
    };
    let x = value_as_f32(arr.first()).unwrap_or(0.0);
    let y = value_as_f32(arr.get(1)).unwrap_or(0.0);
    [
        if x.is_finite() { x } else { 0.0 },
        if y.is_finite() { y } else { 0.0 },
    ]
}

/// Elimina comas finales antes de `}`/`]` y comentarios `//` o `/* */` fuera de strings para tolerar
/// archivos `.json` editados a mano por modders.
fn strip_json_trailing_commas(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut no_comments = Vec::with_capacity(bytes.len());
    let mut i = 0;
    let mut in_str = false;
    let mut escaped = false;

    while i < bytes.len() {
        let b = bytes[i];
        if in_str {
            no_comments.push(b);
            if escaped {
                escaped = false;
            } else if b == b'\\' {
                escaped = true;
            } else if b == b'"' {
                in_str = false;
            }
            i += 1;
            continue;
        }
        if b == b'"' {
            in_str = true;
            no_comments.push(b);
            i += 1;
            continue;
        }
        if b == b'/' && i + 1 < bytes.len() {
            if bytes[i + 1] == b'/' {
                i += 2;
                while i < bytes.len() && bytes[i] != b'\n' {
                    i += 1;
                }
                continue;
            }
            if bytes[i + 1] == b'*' {
                i += 2;
                while i + 1 < bytes.len() && !(bytes[i] == b'*' && bytes[i + 1] == b'/') {
                    i += 1;
                }
                i = (i + 2).min(bytes.len());
                continue;
            }
        }
        no_comments.push(b);
        i += 1;
    }

    let mut out = Vec::with_capacity(no_comments.len());
    in_str = false;
    escaped = false;
    let mut k = 0;
    while k < no_comments.len() {
        let b = no_comments[k];
        if in_str {
            out.push(b);
            if escaped {
                escaped = false;
            } else if b == b'\\' {
                escaped = true;
            } else if b == b'"' {
                in_str = false;
            }
            k += 1;
            continue;
        }
        if b == b'"' {
            in_str = true;
            out.push(b);
            k += 1;
            continue;
        }
        if b == b',' {
            let mut look = k + 1;
            while look < no_comments.len() && no_comments[look].is_ascii_whitespace() {
                look += 1;
            }
            if look < no_comments.len() && matches!(no_comments[look], b'}' | b']') {
                k += 1;
                continue;
            }
        }
        out.push(b);
        k += 1;
    }

    String::from_utf8(out).unwrap_or_else(|_| input.to_string())
}

fn parse_lenient_json(cleaned: &str) -> Result<Value, String> {
    match serde_json::from_str::<Value>(cleaned) {
        Ok(v) => Ok(v),
        Err(first_err) => {
            let sanitized = strip_json_trailing_commas(cleaned);
            serde_json::from_str::<Value>(&sanitized)
                .map_err(|_| format!("JSON inválido: {}", first_err))
        }
    }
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
            .or_else(|| node.attribute("line"))
            .or_else(|| node.attribute("message"))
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
        portraits: Vec::new(),
    };
    cfg.sanitize();
    Ok((cfg, "codename"))
}

fn find_dialogue_array<'a>(obj: &'a serde_json::Map<String, Value>) -> Option<&'a Vec<Value>> {
    for key in [
        "dialogue",
        "lines",
        "conversation",
        "entries",
        "messages",
        "dialogues",
        "script",
    ] {
        if let Some(arr) = obj.get(key).and_then(|v| v.as_array()) {
            return Some(arr);
        }
    }
    None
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

    let root = parse_lenient_json(cleaned)?;

    let (arr, root_obj) = if let Some(list) = root.as_array() {
        (list, None)
    } else if let Some(obj) = root.as_object() {
        if let Some(list) = find_dialogue_array(obj) {
            (list, Some(obj))
        } else if let Some(inner_obj) = obj.get("data").and_then(|v| v.as_object()) {
            let list = find_dialogue_array(inner_obj).ok_or_else(|| {
                "JSON de diálogo inválido: falta el arreglo 'dialogue' o 'lines'".to_string()
            })?;
            (list, Some(inner_obj))
        } else {
            return Err(
                "JSON de diálogo inválido: falta el arreglo 'dialogue' o 'lines'".to_string(),
            );
        }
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
        .and_then(|v| value_as_bool(Some(v)))
        .unwrap_or(true);
    let box_style = root_obj
        .and_then(|o| {
            value_as_str(
                o.get("boxStyle")
                    .or_else(|| o.get("dialogueBox"))
                    .or_else(|| o.get("box")),
            )
            .map(normalize_dialogue_box_state)
        })
        .unwrap_or_else(default_box_state);

    let mut lines: Vec<DialogueLine> = Vec::new();
    for (idx, item) in arr.iter().enumerate() {
        // Soportar arreglos simples de strings `["Hola", "¿Qué tal?"]`
        if let Some(raw_txt) = item.as_str().map(str::trim).filter(|s| !s.is_empty()) {
            let speaker = if idx % 2 == 0 { "dad" } else { "bf" }.to_string();
            let side = DialogueSide::infer_from_speaker(&speaker);
            let mut line = DialogueLine {
                speaker: speaker.clone(),
                display_name: humanize_speaker_name(&speaker),
                side,
                text: raw_txt.to_string(),
                expression: default_expression(),
                box_state: box_style.clone(),
                speed: default_dialogue_speed(),
                sound: String::new(),
                portrait_entity_id: None,
            };
            line.sanitize();
            lines.push(line);
            continue;
        }

        let Some(obj) = item.as_object() else {
            continue;
        };
        let speaker = value_as_str(
            obj.get("speaker")
                .or_else(|| obj.get("portrait"))
                .or_else(|| obj.get("character"))
                .or_else(|| obj.get("char"))
                .or_else(|| obj.get("who"))
                .or_else(|| obj.get("author")),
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
                .or_else(|| obj.get("anim"))
                .or_else(|| obj.get("emotion")),
        )
        .unwrap_or("normal")
        .to_string();

        let box_state = value_as_str(
            obj.get("boxState")
                .or_else(|| obj.get("boxAnimation"))
                .or_else(|| obj.get("box"))
                .or_else(|| obj.get("bubble"))
                .or_else(|| obj.get("style")),
        )
        .map(normalize_dialogue_box_state)
        .unwrap_or_else(|| box_style.clone());

        let speed = value_as_f32(obj.get("speed")).unwrap_or_else(default_dialogue_speed);
        let sound = value_as_str(obj.get("sound").or_else(|| obj.get("sfx")))
            .unwrap_or("")
            .to_string();
        let portrait_entity_id = value_as_str(
            obj.get("portraitEntityId")
                .or_else(|| obj.get("entityId"))
                .or_else(|| obj.get("portraitId")),
        )
        .map(|s| s.to_string());

        // V-Slice / formatos personalizados pueden agrupar múltiples párrafos dentro de `lines`/`texts: ["...", "..."]`
        if let Some(sub_lines) = obj
            .get("lines")
            .or_else(|| obj.get("texts"))
            .and_then(|v| v.as_array())
        {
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

        let Some(text) = value_as_str(
            obj.get("text")
                .or_else(|| obj.get("line"))
                .or_else(|| obj.get("message"))
                .or_else(|| obj.get("content"))
                .or_else(|| obj.get("str"))
                .or_else(|| obj.get("body"))
                .or_else(|| obj.get("value"))
                .or_else(|| obj.get("dialog"))
                .or_else(|| obj.get("dialogue").filter(|v| v.is_string())),
        ) else {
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
        portraits: Vec::new(),
    };
    cfg.sanitize();
    Ok((cfg, detected_format))
}

fn parse_psych_dialogue_portrait_json(
    obj: &serde_json::Map<String, Value>,
    id_hint: &str,
) -> Result<DialoguePortraitAsset, String> {
    let looks_like_psych_portrait = obj.contains_key("dialogue_pos")
        || obj.contains_key("dialoguePos")
        || obj
            .get("animations")
            .and_then(|v| v.as_array())
            .is_some_and(|arr| {
                arr.iter().any(|item| {
                    item.as_object().is_some_and(|a| {
                        a.contains_key("idle_name")
                            || a.contains_key("loop_name")
                            || a.contains_key("anim")
                    })
                })
            });
    if !looks_like_psych_portrait {
        return Err("El JSON no corresponde a un personaje de diálogo Psych Engine".to_string());
    }

    let image_stem = value_as_str(obj.get("image").or_else(|| obj.get("sprite")))
        .map(str::to_string);
    let derived_id = value_as_str(obj.get("id").or_else(|| obj.get("name")))
        .or_else(|| {
            let trimmed = id_hint.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed)
            }
        })
        .or(image_stem.as_deref())
        .unwrap_or("portrait");
    let clean_id = sanitize_dialogue_portrait_id(derived_id);

    let side = value_as_str(
        obj.get("dialogue_pos")
            .or_else(|| obj.get("dialoguePos"))
            .or_else(|| obj.get("position").filter(|v| v.is_string()))
            .or_else(|| obj.get("side")),
    )
    .map(DialogueSide::from_str_loose)
    .unwrap_or_else(|| {
        DialogueSide::infer_from_speaker(image_stem.as_deref().unwrap_or(&clean_id))
    });

    let position = value_as_xy(obj.get("position").filter(|v| v.is_array()));
    let scale = value_as_f32(obj.get("scale")).unwrap_or(1.0);
    let flip_x = value_as_bool(obj.get("flipX").or_else(|| obj.get("flip_x"))).unwrap_or(false);
    let no_antialiasing = value_as_bool(
        obj.get("no_antialiasing")
            .or_else(|| obj.get("noAntialiasing")),
    )
    .unwrap_or(false);

    let mut animations: Vec<DialoguePortraitAnim> = Vec::new();
    if let Some(anim_arr) = obj.get("animations").and_then(|v| v.as_array()) {
        for item in anim_arr {
            let Some(a) = item.as_object() else {
                continue;
            };
            let name = value_as_str(a.get("anim").or_else(|| a.get("name")))
                .unwrap_or("normal")
                .to_string();
            let idle_name = value_as_str(a.get("idle_name").or_else(|| a.get("idleName")))
                .or_else(|| value_as_str(a.get("prefix")))
                .unwrap_or("")
                .to_string();
            let loop_name = value_as_str(a.get("loop_name").or_else(|| a.get("loopName")))
                .map(str::to_string);
            if idle_name.is_empty() && loop_name.is_none() {
                continue;
            }
            let effective_idle = if idle_name.is_empty() {
                loop_name.clone().unwrap_or_default()
            } else {
                idle_name
            };
            let idle_offsets =
                value_as_xy(a.get("idle_offsets").or_else(|| a.get("idleOffsets")));
            let loop_offsets =
                value_as_xy(a.get("loop_offsets").or_else(|| a.get("loopOffsets")));
            let fps = value_as_f32(a.get("fps")).unwrap_or_else(default_portrait_fps);
            let looped = value_as_bool(a.get("loop").or_else(|| a.get("looped")))
                .unwrap_or_else(|| loop_name.is_some());

            let mut parsed = DialoguePortraitAnim {
                name,
                idle_name: effective_idle,
                loop_name,
                idle_offsets,
                loop_offsets,
                fps,
                looped,
            };
            parsed.sanitize();
            animations.push(parsed);
        }
    }

    let mut asset = DialoguePortraitAsset {
        id: clean_id.clone(),
        display_name: humanize_speaker_name(&clean_id),
        side,
        image_stem,
        image_path: None,
        xml_path: None,
        config_path: None,
        position,
        scale,
        flip_x,
        no_antialiasing,
        source_format: "psych".to_string(),
        animations,
        atlas: None,
    };
    asset.sanitize();
    Ok(asset)
}

fn parse_codename_dialogue_portrait_xml(
    cleaned: &str,
    id_hint: &str,
) -> Result<DialoguePortraitAsset, String> {
    let doc = Document::parse(cleaned)
        .map_err(|e| format!("XML de personaje de diálogo Codename inválido: {}", e))?;
    let root = doc.root_element();
    if !root.tag_name().name().eq_ignore_ascii_case("character") {
        return Err(format!(
            "Elemento raíz XML <{}> no reconocido para personaje de diálogo (esperado <character>)",
            root.tag_name().name()
        ));
    }

    let sprite_stem = root
        .attribute("sprite")
        .or_else(|| root.attribute("image"))
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    let derived_id = root
        .attribute("name")
        .or_else(|| root.attribute("id"))
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or_else(|| {
            let trimmed = id_hint.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed)
            }
        })
        .or(sprite_stem.as_deref())
        .unwrap_or("portrait");
    let clean_id = sanitize_dialogue_portrait_id(derived_id);

    let side = root
        .attribute("position")
        .or_else(|| root.attribute("side"))
        .or_else(|| root.attribute("dialogue_pos"))
        .map(DialogueSide::from_str_loose)
        .unwrap_or_else(|| {
            DialogueSide::infer_from_speaker(sprite_stem.as_deref().unwrap_or(&clean_id))
        });
    let x = root
        .attribute("x")
        .and_then(|s| s.trim().parse::<f32>().ok())
        .unwrap_or(0.0);
    let y = root
        .attribute("y")
        .and_then(|s| s.trim().parse::<f32>().ok())
        .unwrap_or(0.0);
    let scale = root
        .attribute("scale")
        .and_then(|s| s.trim().parse::<f32>().ok())
        .unwrap_or(1.0);
    let flip_x = root
        .attribute("flipX")
        .or_else(|| root.attribute("flipx"))
        .map(|s| matches!(s.trim().to_ascii_lowercase().as_str(), "true" | "1" | "yes"))
        .unwrap_or(false);
    let no_antialiasing = root
        .attribute("noAntialiasing")
        .map(|s| matches!(s.trim().to_ascii_lowercase().as_str(), "true" | "1" | "yes"))
        .or_else(|| {
            root.attribute("antialiasing").map(|s| {
                matches!(
                    s.trim().to_ascii_lowercase().as_str(),
                    "false" | "0" | "no"
                )
            })
        })
        .unwrap_or(false);

    let mut animations: Vec<DialoguePortraitAnim> = Vec::new();
    let mut loop_pairs: Vec<(String, String, [f32; 2], f32)> = Vec::new();

    for node in root.children().filter(|n| n.is_element()) {
        if !node.tag_name().name().eq_ignore_ascii_case("anim") {
            continue;
        }
        let anim_name = node
            .attribute("name")
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("normal")
            .to_string();
        let xml_prefix = node
            .attribute("anim")
            .or_else(|| node.attribute("prefix"))
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(&anim_name)
            .to_string();
        let fps = node
            .attribute("fps")
            .and_then(|s| s.trim().parse::<f32>().ok())
            .unwrap_or_else(default_portrait_fps);
        let looped = node
            .attribute("loop")
            .or_else(|| node.attribute("looped"))
            .map(|s| matches!(s.trim().to_ascii_lowercase().as_str(), "true" | "1" | "yes"))
            .unwrap_or(false);
        let ox = node
            .attribute("x")
            .and_then(|s| s.trim().parse::<f32>().ok())
            .unwrap_or(0.0);
        let oy = node
            .attribute("y")
            .and_then(|s| s.trim().parse::<f32>().ok())
            .unwrap_or(0.0);

        let lower_name = anim_name.to_ascii_lowercase();
        if let Some(base_name) = lower_name
            .strip_suffix("-loop")
            .or_else(|| lower_name.strip_suffix("_loop"))
        {
            loop_pairs.push((base_name.to_string(), xml_prefix.clone(), [ox, oy], fps));
        }

        let mut parsed = DialoguePortraitAnim {
            name: anim_name,
            idle_name: xml_prefix.clone(),
            loop_name: if looped { Some(xml_prefix) } else { None },
            idle_offsets: [ox, oy],
            loop_offsets: [ox, oy],
            fps,
            looped,
        };
        parsed.sanitize();
        animations.push(parsed);
    }

    for (base_low, loop_prefix, loop_offsets, loop_fps) in loop_pairs {
        if let Some(base) = animations
            .iter_mut()
            .find(|a| a.name.to_ascii_lowercase() == base_low)
        {
            base.loop_name = Some(loop_prefix);
            base.loop_offsets = loop_offsets;
            if base.fps <= 0.0 {
                base.fps = loop_fps;
            }
        }
    }

    let mut asset = DialoguePortraitAsset {
        id: clean_id.clone(),
        display_name: humanize_speaker_name(&clean_id),
        side,
        image_stem: sprite_stem,
        image_path: None,
        xml_path: None,
        config_path: None,
        position: [x, y],
        scale,
        flip_x,
        no_antialiasing,
        source_format: "codename".to_string(),
        animations,
        atlas: None,
    };
    asset.sanitize();
    Ok(asset)
}

/// Parsea configuraciones de personaje/retrato de diálogo de **Psych Engine** (`.json` con
/// `dialogue_pos`, `animations`, `idle_name`/`loop_name`) o **Codename Engine** (`<character>` `.xml`).
pub fn parse_dialogue_portrait_str(
    raw: &str,
    id_hint: &str,
) -> Result<DialoguePortraitAsset, String> {
    let cleaned = raw.trim_start_matches('\u{feff}').trim();
    if cleaned.is_empty() {
        return Err("Archivo de retrato de diálogo vacío".to_string());
    }
    if cleaned.starts_with('<') {
        return parse_codename_dialogue_portrait_xml(cleaned, id_hint);
    }
    let root = parse_lenient_json(cleaned)?;
    let obj = root
        .as_object()
        .ok_or_else(|| "El archivo de retrato debe ser un objeto JSON".to_string())?;
    parse_psych_dialogue_portrait_json(obj, id_hint)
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
    fn parses_lenient_dialogue_json_with_trailing_commas_and_alt_text_keys() {
        let raw = r#"{
            // Comentario tolerado
            "entries": [
                {
                    "char": "pico",
                    "line": "Texto en clave line",
                    "speed": 0.04,
                },
                {
                    "who": "bf",
                    "message": "Texto en clave message",
                    "position": "right",
                },
                "Frase directa en arreglo"
            ],
        }"#;
        let (cfg, _fmt) = parse_dialogue_str(raw).unwrap();
        assert_eq!(cfg.lines.len(), 3);
        assert_eq!(cfg.lines[0].speaker, "pico");
        assert_eq!(cfg.lines[0].text, "Texto en clave line");
        assert_eq!(cfg.lines[1].side, DialogueSide::Right);
        assert_eq!(cfg.lines[1].text, "Texto en clave message");
        assert_eq!(cfg.lines[2].text, "Frase directa en arreglo");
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
    fn parses_psych_dialogue_portrait_json_and_resolves_sparrow_prefixes() {
        let raw = r#"{
            "position": [10, -25],
            "dialogue_pos": "right",
            "scale": 1.25,
            "no_antialiasing": false,
            "image": "BF_Dialogue",
            "animations": [
                {
                    "anim": "talk",
                    "idle_name": "BF0",
                    "loop_name": "BF LOOP",
                    "idle_offsets": [-1, -12],
                    "loop_offsets": [2, 4]
                }
            ]
        }"#;
        let portrait = parse_dialogue_portrait_str(raw, "bf").unwrap();
        assert_eq!(portrait.id, "bf");
        assert_eq!(portrait.side, DialogueSide::Right);
        assert_eq!(portrait.image_stem.as_deref(), Some("BF_Dialogue"));
        assert_eq!(portrait.position, [10.0, -25.0]);
        assert!((portrait.scale - 1.25).abs() < 0.001);
        assert_eq!(portrait.animations.len(), 1);
        assert_eq!(portrait.animations[0].idle_name, "BF0");
        assert_eq!(portrait.animations[0].loop_name.as_deref(), Some("BF LOOP"));

        let xml = r#"
        <TextureAtlas imagePath="BF_Dialogue.png">
            <SubTexture name="BF0000" x="0" y="0" width="100" height="120"/>
            <SubTexture name="BF LOOP0000" x="100" y="0" width="100" height="120"/>
            <SubTexture name="BF LOOP0001" x="200" y="0" width="100" height="120"/>
        </TextureAtlas>"#;
        let atlas = SparrowAtlas::from_xml_str(xml).unwrap();
        let idle = resolve_portrait_frames_by_prefix(&atlas, "BF0");
        let loop_f = resolve_portrait_frames_by_prefix(&atlas, "BF LOOP");
        assert_eq!(idle.len(), 1);
        assert_eq!(loop_f.len(), 2);
    }

    #[test]
    fn parses_codename_dialogue_character_xml_and_pairs_loop_anims() {
        let xml = r#"
        <character name="dad" sprite="dad_dialogue" x="45" y="-10" scale="1.15" flipX="true" antialiasing="false" position="left">
            <anim name="normal" anim="Dad Idle" fps="24" loop="false" x="0" y="0"/>
            <anim name="normal-loop" anim="Dad Talk" fps="24" loop="true" x="4" y="-2"/>
        </character>"#;
        let portrait = parse_dialogue_portrait_str(xml, "dad").unwrap();
        assert_eq!(portrait.source_format, "codename");
        assert_eq!(portrait.id, "dad");
        assert_eq!(portrait.side, DialogueSide::Left);
        assert!(portrait.flip_x);
        assert!(portrait.no_antialiasing);
        assert_eq!(portrait.animations[0].idle_name, "Dad Idle");
        assert_eq!(
            portrait.animations[0].loop_name.as_deref(),
            Some("Dad Talk")
        );
        assert_eq!(portrait.animations[0].loop_offsets, [4.0, -2.0]);
    }

    #[test]
    fn disabled_or_empty_dialogue_does_not_block_song_start() {
        let def = DialogueConfig::default();
        assert!(!def.is_active_at_start());
        let exported = export_psych_dialogue_json(&def);
        assert!(exported.contains("\"dialogue\": []"));
    }
}
