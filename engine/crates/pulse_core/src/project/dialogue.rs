//! Archivo: engine/crates/pulse_core/src/project/dialogue.rs
//! Propósito: Modelo de datos, normalización, exportación y parser multi-motor de diálogos
//! opcionales previos a la canción (Psych Engine `.json`, V-Slice `.json`, Codename Engine `.xml`
//! y formato nativo FunkyAnvil), retratos de diálogo (`DialoguePortraitAsset`) y burbujas
//! de diálogo personalizadas (`DialogueBubbleAsset`: Psych Engine `speech_bubble.json`,
//! V-Slice `dialogue/boxes/*.json`, Codename `<dialoguebox>`/`.xml` + spritesheets Sparrow).

use crate::sparrow::{SparrowAtlas, SparrowFrame, natural_frame_cmp, strip_trailing_frame_digits};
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

/// Animación individual de una burbuja/cuadro de diálogo personalizada (`normal`, `angry`,
/// `normal-open`, `thought`, `shouting`, etc.) importada desde Psych, V-Slice o Codename.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueBubbleAnim {
    #[serde(default = "default_box_state")]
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
    #[serde(default = "default_true")]
    pub looped: bool,
}

impl DialogueBubbleAnim {
    pub fn sanitize(&mut self) {
        let raw_name = self.name.trim().to_ascii_lowercase();
        self.name = if raw_name.is_empty() {
            default_box_state()
        } else {
            raw_name
        };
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

/// Burbuja / cuadro de diálogo personalizado importado desde Psych Engine (`speech_bubble.json`),
/// V-Slice (`dialogue/boxes/*.json`), Codename Engine (`<dialoguebox>` / `<box>` XML) o
/// carga manual de spritesheet `.png`/`.webp` + Sparrow `.xml`.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DialogueBubbleAsset {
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
    #[serde(default)]
    pub text_offsets: [f32; 2],
    #[serde(default = "default_one")]
    pub scale: f32,
    #[serde(default)]
    pub flip_x: bool,
    #[serde(default)]
    pub no_antialiasing: bool,
    #[serde(default = "default_portrait_source_format")]
    pub source_format: String,
    #[serde(default)]
    pub animations: Vec<DialogueBubbleAnim>,
    #[serde(default)]
    pub atlas: Option<SparrowAtlas>,
}

impl Default for DialogueBubbleAsset {
    fn default() -> Self {
        Self {
            image_stem: None,
            image_path: None,
            xml_path: None,
            config_path: None,
            position: [0.0, 0.0],
            text_offsets: [0.0, 0.0],
            scale: 1.0,
            flip_x: false,
            no_antialiasing: false,
            source_format: default_portrait_source_format(),
            animations: Vec::new(),
            atlas: None,
        }
    }
}

impl DialogueBubbleAsset {
    pub fn sanitize(&mut self) {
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
        for v in &mut self.text_offsets {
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
    #[serde(default)]
    pub bubble: Option<DialogueBubbleAsset>,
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
            bubble: None,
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

        if let Some(bubble) = self.bubble.as_mut() {
            bubble.sanitize();
        }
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
    if !matches!(
        root_name.as_str(),
        "dialogue" | "conversation" | "dialog" | "cutscene"
    ) {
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
        if !matches!(
            tag.as_str(),
            "line" | "dialogueline" | "say" | "entry" | "page" | "message" | "speech"
        ) {
            continue;
        }
        let speaker = node
            .attribute("char")
            .or_else(|| node.attribute("speaker"))
            .or_else(|| node.attribute("portrait"))
            .or_else(|| node.attribute("character"))
            .unwrap_or("dad")
            .trim()
            .to_string();
        let text = node
            .attribute("text")
            .or_else(|| node.attribute("line"))
            .or_else(|| node.attribute("message"))
            .or_else(|| node.attribute("content"))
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
        bubble: None,
    };
    cfg.sanitize();
    Ok((cfg, "codename"))
}

const DIALOGUE_ARRAY_KEYS: &[&str] = &[
    "dialogue",
    "lines",
    "conversation",
    "conversations",
    "entries",
    "messages",
    "dialogues",
    "script",
    "events",
    "pages",
    "steps",
    "blocks",
    "cutscene",
    "nodes",
    "items",
    "chat",
    "speech",
    "speeches",
    "scenes",
    "story",
    "sequence",
    "talk",
    "text",
];

const DIALOGUE_WRAPPER_KEYS: &[&str] = &[
    "data",
    "dialogue",
    "conversation",
    "cutscene",
    "story",
    "dialogueData",
    "dialogue_data",
    "config",
    "info",
    "meta",
    "content",
];

fn find_dialogue_array<'a>(obj: &'a serde_json::Map<String, Value>) -> Option<&'a Vec<Value>> {
    for key in DIALOGUE_ARRAY_KEYS {
        if let Some(arr) = obj.get(*key).and_then(|v| v.as_array()) {
            return Some(arr);
        }
    }
    None
}

fn extract_dialogue_array_recursive<'a>(
    obj: &'a serde_json::Map<String, Value>,
    depth: usize,
) -> Option<(&'a Vec<Value>, &'a serde_json::Map<String, Value>)> {
    if let Some(list) = find_dialogue_array(obj) {
        return Some((list, obj));
    }
    if depth >= 3 {
        return None;
    }
    for key in DIALOGUE_WRAPPER_KEYS {
        if let Some(inner) = obj.get(*key).and_then(|v| v.as_object()) {
            if let Some(found) = extract_dialogue_array_recursive(inner, depth + 1) {
                return Some(found);
            }
        }
    }
    None
}

fn extract_text_from_value(val: &Value) -> Option<String> {
    match val {
        Value::String(s) => {
            let trimmed = s.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed.to_string())
            }
        }
        Value::Object(map) => {
            for key in [
                "text",
                "line",
                "message",
                "content",
                "str",
                "body",
                "value",
                "en",
                "es",
                "txt",
            ] {
                if let Some(found) = map.get(key).and_then(extract_text_from_value) {
                    return Some(found);
                }
            }
            map.values().find_map(extract_text_from_value)
        }
        _ => None,
    }
}

fn extract_speaker_from_value(val: Option<&Value>) -> Option<String> {
    match val? {
        Value::String(s) => {
            let trimmed = s.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed.to_string())
            }
        }
        Value::Object(map) => {
            for key in ["id", "name", "speaker", "portrait", "character", "displayName"] {
                if let Some(Value::String(s)) = map.get(key) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        return Some(trimmed.to_string());
                    }
                }
            }
            None
        }
        _ => None,
    }
}

fn extract_entry_text_list(obj: &serde_json::Map<String, Value>) -> Option<Vec<String>> {
    for key in ["lines", "texts", "text", "messages", "pages", "linesList"] {
        if let Some(arr) = obj.get(key).and_then(|v| v.as_array()) {
            let collected: Vec<String> = arr.iter().filter_map(extract_text_from_value).collect();
            if !collected.is_empty() {
                return Some(collected);
            }
        }
    }
    None
}

fn extract_entry_single_text(obj: &serde_json::Map<String, Value>) -> Option<String> {
    for key in [
        "text",
        "line",
        "message",
        "content",
        "str",
        "body",
        "value",
        "dialog",
        "dialogueText",
        "dialogue_text",
        "msg",
        "caption",
        "speech",
        "say",
        "subtitle",
        "sentence",
        "quote",
        "txt",
        "en",
        "es",
    ] {
        if let Some(found) = obj.get(key).and_then(extract_text_from_value) {
            return Some(found);
        }
    }
    if let Some(dlg_val) = obj.get("dialogue") {
        if !dlg_val.is_array() {
            if let Some(found) = extract_text_from_value(dlg_val) {
                return Some(found);
            }
        }
    }
    None
}

fn parse_colon_txt_dialogue(cleaned: &str) -> Option<(DialogueConfig, &'static str)> {
    let mut lines: Vec<DialogueLine> = Vec::new();
    let mut colon_hits = 0usize;

    for raw_line in cleaned.lines() {
        let trimmed = raw_line.trim();
        if trimmed.is_empty() || trimmed.starts_with('#') || trimmed.starts_with("//") {
            continue;
        }
        if let Some(rest) = trimmed.strip_prefix(':') {
            if let Some((raw_spk, raw_txt)) = rest.split_once(':') {
                let speaker = raw_spk.trim();
                let text = raw_txt.trim();
                if !text.is_empty() {
                    let eff_speaker = if speaker.is_empty() { "dad" } else { speaker };
                    let side = DialogueSide::infer_from_speaker(eff_speaker);
                    let mut line = DialogueLine {
                        speaker: eff_speaker.to_string(),
                        display_name: humanize_speaker_name(eff_speaker),
                        side,
                        text: text.to_string(),
                        expression: default_expression(),
                        box_state: default_box_state(),
                        speed: default_dialogue_speed(),
                        sound: String::new(),
                        portrait_entity_id: None,
                    };
                    line.sanitize();
                    lines.push(line);
                    colon_hits += 1;
                }
            }
        }
    }

    if colon_hits == 0 || lines.is_empty() {
        return None;
    }

    let mut cfg = DialogueConfig {
        enabled: true,
        skip_allowed: true,
        box_style: default_box_state(),
        source_format: Some("psych".to_string()),
        source_name: None,
        lines,
        portraits: Vec::new(),
        bubble: None,
    };
    cfg.sanitize();
    Some((cfg, "psych"))
}

/// Parsea automáticamente archivos de diálogo de **Psych Engine** (`.json` y `.txt`),
/// **V-Slice** (`conversations/*.json` / `dialogue.json`), **Codename Engine** (`dialogue.xml`)
/// o el formato nativo de **FunkyAnvil**.
pub fn parse_dialogue_str(raw: &str) -> Result<(DialogueConfig, &'static str), String> {
    let cleaned = raw.trim_start_matches('\u{feff}').trim();
    if cleaned.is_empty() {
        return Err("Archivo de diálogo vacío".to_string());
    }
    if cleaned.starts_with('<') {
        return parse_codename_dialogue_xml(cleaned);
    }
    if !cleaned.starts_with('{') && !cleaned.starts_with('[') {
        if let Some(parsed_txt) = parse_colon_txt_dialogue(cleaned) {
            return Ok(parsed_txt);
        }
    }

    let root = parse_lenient_json(cleaned)?;

    let single_line_storage: Vec<Value>;
    let (arr, root_obj): (&Vec<Value>, Option<&serde_json::Map<String, Value>>) =
        if let Some(list) = root.as_array() {
            (list, None)
        } else if let Some(obj) = root.as_object() {
            if let Some((list, holder)) = extract_dialogue_array_recursive(obj, 0) {
                (list, Some(holder))
            } else if extract_entry_single_text(obj).is_some()
                || extract_entry_text_list(obj).is_some()
            {
                single_line_storage = vec![root.clone()];
                (&single_line_storage, Some(obj))
            } else if obj.get("song").is_some() || obj.get("notes").is_some() {
                return Err(
                    "Este archivo parece un chart de notas, no un diálogo (impórtalo en Chart -> Importar)".to_string(),
                );
            } else {
                return Err(
                    "JSON de diálogo inválido: falta el arreglo 'dialogue', 'lines' o 'conversation'".to_string(),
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
                || o.get("text").is_some_and(|v| v.is_array())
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
        let speaker = extract_speaker_from_value(
            obj.get("speaker")
                .or_else(|| obj.get("portrait"))
                .or_else(|| obj.get("character"))
                .or_else(|| obj.get("char"))
                .or_else(|| obj.get("who"))
                .or_else(|| obj.get("author"))
                .or_else(|| obj.get("actor")),
        )
        .unwrap_or_else(|| "dad".to_string());

        let display_name = value_as_str(
            obj.get("displayName")
                .or_else(|| obj.get("speakerName"))
                .or_else(|| obj.get("name")),
        )
        .map(|s| s.to_string())
        .unwrap_or_else(|| humanize_speaker_name(&speaker));

        let side = value_as_str(obj.get("side").or_else(|| obj.get("position")))
            .map(DialogueSide::from_str_loose)
            .unwrap_or_else(|| DialogueSide::infer_from_speaker(&speaker));

        let expression = value_as_str(
            obj.get("expression")
                .or_else(|| obj.get("speakerAnimation"))
                .or_else(|| obj.get("animation"))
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

        // V-Slice / formatos personalizados pueden agrupar múltiples párrafos dentro de
        // `lines`, `texts`, `text: ["...", "..."]`, `messages` o `pages`
        if let Some(sub_lines) = extract_entry_text_list(obj) {
            for txt in sub_lines {
                let mut line = DialogueLine {
                    speaker: speaker.clone(),
                    display_name: display_name.clone(),
                    side,
                    text: txt,
                    expression: expression.clone(),
                    box_state: box_state.clone(),
                    speed,
                    sound: sound.clone(),
                    portrait_entity_id: portrait_entity_id.clone(),
                };
                line.sanitize();
                lines.push(line);
            }
            continue;
        }

        let Some(text) = extract_entry_single_text(obj) else {
            continue;
        };
        let mut line = DialogueLine {
            speaker,
            display_name,
            side,
            text,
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
        bubble: None,
    };
    cfg.sanitize();
    Ok((cfg, detected_format))
}

fn parse_dialogue_portrait_json(
    obj: &serde_json::Map<String, Value>,
    id_hint: &str,
) -> Result<DialoguePortraitAsset, String> {
    let is_vslice_speaker = obj.contains_key("assetPath")
        || obj.contains_key("isPixel")
        || obj.get("animations").and_then(|v| v.as_array()).is_some_and(|arr| {
            arr.iter().any(|item| {
                item.as_object()
                    .is_some_and(|a| a.contains_key("prefix") && a.contains_key("name"))
            })
        });
    let has_psych_fields = obj.contains_key("dialogue_pos")
        || obj.contains_key("dialoguePos")
        || obj.get("animations").and_then(|v| v.as_array()).is_some_and(|arr| {
            arr.iter().any(|item| {
                item.as_object().is_some_and(|a| {
                    a.contains_key("idle_name")
                        || a.contains_key("loop_name")
                        || a.contains_key("anim")
                        || a.contains_key("prefix")
                })
            })
        });
    let has_image_and_anims = (obj.contains_key("image")
        || obj.contains_key("sprite")
        || obj.contains_key("assetPath"))
        && obj.contains_key("animations");

    if !is_vslice_speaker && !has_psych_fields && !has_image_and_anims {
        return Err(
            "El JSON no corresponde a un retrato de diálogo (Psych Engine o V-Slice speaker)"
                .to_string(),
        );
    }

    let raw_asset_path = value_as_str(obj.get("assetPath"));
    let image_stem = value_as_str(obj.get("image").or_else(|| obj.get("sprite")))
        .or_else(|| {
            raw_asset_path
                .and_then(|p| p.rsplit('/').next())
                .map(str::trim)
                .filter(|s| !s.is_empty())
        })
        .map(str::to_string);
    let derived_id = value_as_str(obj.get("id"))
        .or_else(|| {
            let trimmed = id_hint.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed)
            }
        })
        .or_else(|| value_as_str(obj.get("name")))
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

    let position = if obj.get("position").is_some_and(|v| v.is_array()) {
        value_as_xy(obj.get("position"))
    } else if obj.get("offsets").is_some_and(|v| v.is_array()) {
        value_as_xy(obj.get("offsets"))
    } else {
        [0.0, 0.0]
    };
    let scale = value_as_f32(obj.get("scale")).unwrap_or(1.0);
    let flip_x = value_as_bool(obj.get("flipX").or_else(|| obj.get("flip_x"))).unwrap_or(false);
    let no_antialiasing = value_as_bool(
        obj.get("no_antialiasing")
            .or_else(|| obj.get("noAntialiasing"))
            .or_else(|| obj.get("isPixel")),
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
            let base_offsets = value_as_xy(a.get("offsets"));
            let idle_offsets = if a.contains_key("idle_offsets") || a.contains_key("idleOffsets") {
                value_as_xy(a.get("idle_offsets").or_else(|| a.get("idleOffsets")))
            } else {
                base_offsets
            };
            let loop_offsets = if a.contains_key("loop_offsets") || a.contains_key("loopOffsets") {
                value_as_xy(a.get("loop_offsets").or_else(|| a.get("loopOffsets")))
            } else {
                base_offsets
            };
            let fps = value_as_f32(a.get("fps").or_else(|| a.get("frameRate")))
                .unwrap_or_else(default_portrait_fps);
            let looped = value_as_bool(a.get("loop").or_else(|| a.get("looped")))
                .unwrap_or_else(|| loop_name.is_some());
            let resolved_loop = if loop_name.is_some() {
                loop_name
            } else if looped {
                Some(effective_idle.clone())
            } else {
                None
            };

            let mut parsed = DialoguePortraitAnim {
                name,
                idle_name: effective_idle,
                loop_name: resolved_loop,
                idle_offsets,
                loop_offsets,
                fps,
                looped,
            };
            parsed.sanitize();
            animations.push(parsed);
        }
    }

    let source_format = if is_vslice_speaker && !obj.contains_key("dialogue_pos") {
        "vslice"
    } else {
        "psych"
    };

    let mut asset = DialoguePortraitAsset {
        id: clean_id.clone(),
        display_name: value_as_str(obj.get("name"))
            .map(|s| s.to_string())
            .unwrap_or_else(|| humanize_speaker_name(&clean_id)),
        side,
        image_stem,
        image_path: None,
        xml_path: None,
        config_path: None,
        position,
        scale,
        flip_x,
        no_antialiasing,
        source_format: source_format.to_string(),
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
/// `dialogue_pos`, `animations`, `idle_name`/`loop_name`), **V-Slice** (`speakers/*.json` con
/// `assetPath`, `offsets`, `animations` + `prefix`) o **Codename Engine** (`<character>` `.xml`).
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
    parse_dialogue_portrait_json(obj, id_hint)
}

fn parse_dialogue_bubble_json(
    obj: &serde_json::Map<String, Value>,
) -> Result<DialogueBubbleAsset, String> {
    if obj.contains_key("dialogue_pos") || obj.contains_key("dialoguePos") {
        return Err(
            "Este archivo tiene 'dialogue_pos': corresponde a un retrato de personaje, no a una burbuja"
                .to_string(),
        );
    }

    let raw_asset_path = value_as_str(obj.get("assetPath"));
    let has_anim_items = obj
        .get("animations")
        .and_then(|v| v.as_array())
        .is_some_and(|arr| !arr.is_empty());
    let has_bubble_keys = raw_asset_path.is_some()
        || obj.contains_key("textOffsets")
        || obj.contains_key("text_offsets")
        || obj.contains_key("image")
        || obj.contains_key("sprite")
        || obj.contains_key("imagePath")
        || has_anim_items;
    if !has_bubble_keys {
        return Err(
            "El JSON no contiene claves válidas de burbuja de diálogo (Psych 'speech_bubble.json' o V-Slice 'dialogue/boxes/*.json')"
                .to_string(),
        );
    }

    let is_vslice = raw_asset_path.is_some()
        || obj.contains_key("isPixel")
        || obj.contains_key("version")
        || obj.get("animations").and_then(|v| v.as_array()).is_some_and(|arr| {
            arr.iter().any(|item| {
                item.as_object()
                    .is_some_and(|a| a.contains_key("prefix") && a.contains_key("name"))
            })
        });

    let image_stem = value_as_str(
        obj.get("image")
            .or_else(|| obj.get("sprite"))
            .or_else(|| obj.get("imagePath")),
    )
    .or_else(|| {
        raw_asset_path
            .and_then(|p| p.rsplit('/').next())
            .map(str::trim)
            .filter(|s| !s.is_empty())
    })
    .or_else(|| value_as_str(obj.get("name")))
    .map(str::to_string);

    let position = if obj.get("position").is_some_and(|v| v.is_array()) {
        value_as_xy(obj.get("position"))
    } else if obj.get("offsets").is_some_and(|v| v.is_array()) {
        value_as_xy(obj.get("offsets"))
    } else {
        [0.0, 0.0]
    };
    let text_offsets = value_as_xy(obj.get("textOffsets").or_else(|| obj.get("text_offsets")));
    let scale = value_as_f32(obj.get("scale")).unwrap_or(1.0);
    let flip_x = value_as_bool(obj.get("flipX").or_else(|| obj.get("flip_x"))).unwrap_or(false);
    let no_antialiasing = value_as_bool(
        obj.get("no_antialiasing")
            .or_else(|| obj.get("noAntialiasing"))
            .or_else(|| obj.get("isPixel")),
    )
    .unwrap_or(false);

    let mut animations: Vec<DialogueBubbleAnim> = Vec::new();
    if let Some(anim_arr) = obj.get("animations").and_then(|v| v.as_array()) {
        for item in anim_arr {
            let Some(a) = item.as_object() else {
                continue;
            };
            let name = value_as_str(a.get("anim").or_else(|| a.get("name")))
                .unwrap_or("normal")
                .to_string();
            let idle_name = value_as_str(
                a.get("idle_name")
                    .or_else(|| a.get("idleName"))
                    .or_else(|| a.get("open_name"))
                    .or_else(|| a.get("prefix")),
            )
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
            let base_offsets = value_as_xy(a.get("offsets"));
            let idle_offsets = if a.contains_key("idle_offsets") || a.contains_key("idleOffsets") {
                value_as_xy(a.get("idle_offsets").or_else(|| a.get("idleOffsets")))
            } else {
                base_offsets
            };
            let loop_offsets = if a.contains_key("loop_offsets") || a.contains_key("loopOffsets") {
                value_as_xy(a.get("loop_offsets").or_else(|| a.get("loopOffsets")))
            } else {
                base_offsets
            };
            let fps = value_as_f32(a.get("fps").or_else(|| a.get("frameRate")))
                .unwrap_or_else(default_portrait_fps);
            let looped = value_as_bool(a.get("loop").or_else(|| a.get("looped")))
                .unwrap_or(true);
            let resolved_loop = if loop_name.is_some() {
                loop_name
            } else if looped {
                Some(effective_idle.clone())
            } else {
                None
            };

            let mut parsed = DialogueBubbleAnim {
                name,
                idle_name: effective_idle,
                loop_name: resolved_loop,
                idle_offsets,
                loop_offsets,
                fps,
                looped,
            };
            parsed.sanitize();
            animations.push(parsed);
        }
    }

    let mut asset = DialogueBubbleAsset {
        image_stem,
        image_path: None,
        xml_path: None,
        config_path: None,
        position,
        text_offsets,
        scale,
        flip_x,
        no_antialiasing,
        source_format: if is_vslice {
            "vslice".to_string()
        } else {
            "psych".to_string()
        },
        animations,
        atlas: None,
    };
    asset.sanitize();
    Ok(asset)
}

fn parse_codename_dialogue_bubble_xml(cleaned: &str) -> Result<DialogueBubbleAsset, String> {
    let doc = Document::parse(cleaned)
        .map_err(|e| format!("XML de burbuja Codename inválido: {}", e))?;
    let root = doc.root_element();
    let root_tag = root.tag_name().name().to_ascii_lowercase();
    if !matches!(root_tag.as_str(), "dialoguebox" | "box" | "bubble") {
        return Err(format!(
            "Elemento raíz XML <{}> no reconocido para burbuja de diálogo (esperado <dialoguebox> o <box>)",
            root.tag_name().name()
        ));
    }

    let image_stem = root
        .attribute("sprite")
        .or_else(|| root.attribute("image"))
        .or_else(|| root.attribute("graphic"))
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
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

    let mut text_offsets = [0.0_f32, 0.0_f32];
    let mut animations: Vec<DialogueBubbleAnim> = Vec::new();
    let mut open_pairs: Vec<(String, String, [f32; 2], f32)> = Vec::new();
    let mut loop_pairs: Vec<(String, String, [f32; 2], f32)> = Vec::new();

    for node in root.children().filter(|n| n.is_element()) {
        let tag = node.tag_name().name().to_ascii_lowercase();
        if tag == "text" {
            text_offsets[0] = node
                .attribute("x")
                .and_then(|s| s.trim().parse::<f32>().ok())
                .unwrap_or(0.0);
            text_offsets[1] = node
                .attribute("y")
                .and_then(|s| s.trim().parse::<f32>().ok())
                .unwrap_or(0.0);
            continue;
        }
        if tag != "anim" {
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
            .unwrap_or(true);
        let ox = node
            .attribute("x")
            .and_then(|s| s.trim().parse::<f32>().ok())
            .unwrap_or(0.0);
        let oy = node
            .attribute("y")
            .and_then(|s| s.trim().parse::<f32>().ok())
            .unwrap_or(0.0);

        let low = anim_name.to_ascii_lowercase();
        if let Some(base_name) = low
            .strip_suffix("-open")
            .or_else(|| low.strip_suffix("_open"))
        {
            open_pairs.push((base_name.to_string(), xml_prefix.clone(), [ox, oy], fps));
        } else if let Some(base_name) = low
            .strip_suffix("-loop")
            .or_else(|| low.strip_suffix("_loop"))
        {
            loop_pairs.push((base_name.to_string(), xml_prefix.clone(), [ox, oy], fps));
        }

        let mut parsed = DialogueBubbleAnim {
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

    for (base_low, open_prefix, open_offsets, open_fps) in open_pairs {
        if let Some(base) = animations
            .iter_mut()
            .find(|a| a.name.to_ascii_lowercase() == base_low)
        {
            if base.loop_name.is_none() {
                base.loop_name = Some(base.idle_name.clone());
            }
            base.idle_name = open_prefix;
            base.idle_offsets = open_offsets;
            if base.fps <= 0.0 {
                base.fps = open_fps;
            }
        }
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

    let mut asset = DialogueBubbleAsset {
        image_stem,
        image_path: None,
        xml_path: None,
        config_path: None,
        position: [x, y],
        text_offsets,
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

/// Parsea configuraciones de burbuja/cuadro de diálogo personalizado en formato
/// **Psych Engine** (`speech_bubble.json`), **V-Slice** (`dialogue/boxes/*.json`) o
/// **Codename Engine** (`<dialoguebox>` / `<box>` XML).
pub fn parse_dialogue_bubble_str(raw: &str) -> Result<DialogueBubbleAsset, String> {
    let cleaned = raw.trim_start_matches('\u{feff}').trim();
    if cleaned.is_empty() {
        return Err("Archivo de burbuja de diálogo vacío".to_string());
    }
    if cleaned.starts_with('<') {
        return parse_codename_dialogue_bubble_xml(cleaned);
    }
    let root = parse_lenient_json(cleaned)?;
    let obj = root
        .as_object()
        .ok_or_else(|| "El archivo de burbuja debe ser un objeto JSON".to_string())?;
    parse_dialogue_bubble_json(obj)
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
    fn parses_vslice_text_array_nested_wrappers_single_entry_and_colon_txt() {
        // Caso real de V-Slice `ConversationData` o mods con `text: ["...", "..."]` y wrapper `conversation`
        let vslice_text_arr = r#"{
            "version": "1.0.0",
            "conversation": {
                "events": [
                    {
                        "speaker": { "id": "sans", "name": "Sans" },
                        "speakerAnimation": "talk",
                        "box": "normal",
                        "text": ["eya.", "que buen dia hace afuera."]
                    }
                ]
            }
        }"#;
        let (cfg_arr, fmt_arr) = parse_dialogue_str(vslice_text_arr).unwrap();
        assert_eq!(fmt_arr, "vslice");
        assert_eq!(cfg_arr.lines.len(), 2);
        assert_eq!(cfg_arr.lines[0].speaker, "sans");
        assert_eq!(cfg_arr.lines[0].text, "eya.");
        assert_eq!(cfg_arr.lines[1].text, "que buen dia hace afuera.");

        // Objeto de línea única sin arreglo envolvente
        let single_obj = r#"{ "speaker": "sans", "text": "preparate." }"#;
        let (cfg_single, _) = parse_dialogue_str(single_obj).unwrap();
        assert_eq!(cfg_single.lines.len(), 1);
        assert_eq!(cfg_single.lines[0].speaker, "sans");
        assert_eq!(cfg_single.lines[0].text, "preparate.");

        // Formato clásico .txt (:personaje:texto) de Psych / mods legacy
        let colon_txt = ":dad:¿Listo?\n:bf:¡Beep boop!";
        let (cfg_txt, fmt_txt) = parse_dialogue_str(colon_txt).unwrap();
        assert_eq!(fmt_txt, "psych");
        assert_eq!(cfg_txt.lines.len(), 2);
        assert_eq!(cfg_txt.lines[0].speaker, "dad");
        assert_eq!(cfg_txt.lines[1].side, DialogueSide::Right);
        assert_eq!(cfg_txt.lines[1].text, "¡Beep boop!");
    }

    #[test]
    fn parses_vslice_speaker_json_portrait() {
        let raw = r#"{
            "version": "1.0.0",
            "name": "Sans",
            "assetPath": "dialogue/speakers/sans",
            "offsets": [20, -15],
            "scale": 1.4,
            "isPixel": true,
            "animations": [
                {
                    "name": "talk",
                    "prefix": "sans talk",
                    "frameRate": 18,
                    "offsets": [2, -4],
                    "looped": true
                }
            ]
        }"#;
        let portrait = parse_dialogue_portrait_str(raw, "sans").unwrap();
        assert_eq!(portrait.source_format, "vslice");
        assert_eq!(portrait.id, "sans");
        assert_eq!(portrait.display_name, "Sans");
        assert_eq!(portrait.image_stem.as_deref(), Some("sans"));
        assert_eq!(portrait.position, [20.0, -15.0]);
        assert!(portrait.no_antialiasing);
        assert_eq!(portrait.animations.len(), 1);
        assert_eq!(portrait.animations[0].idle_name, "sans talk");
        assert_eq!(portrait.animations[0].loop_name.as_deref(), Some("sans talk"));
        assert!((portrait.animations[0].fps - 18.0).abs() < 0.001);
    }

    #[test]
    fn disabled_or_empty_dialogue_does_not_block_song_start() {
        let def = DialogueConfig::default();
        assert!(!def.is_active_at_start());
        let exported = export_psych_dialogue_json(&def);
        assert!(exported.contains("\"dialogue\": []"));
    }

    #[test]
    fn parses_psych_vslice_and_codename_dialogue_bubble_configs() {
        let psych_raw = r#"{
            "image": "speech_bubble",
            "position": [30, 390],
            "textOffsets": [95, 48],
            "scale": 1.15,
            "flipX": false,
            "no_antialiasing": false,
            "animations": [
                {
                    "anim": "normal",
                    "idle_name": "Speech Bubble Normal Open",
                    "loop_name": "speech bubble normal",
                    "idle_offsets": [-5, 4],
                    "loop_offsets": [0, 0],
                    "fps": 24,
                    "loop": true
                },
                {
                    "anim": "angry",
                    "idle_name": "speech bubble loud open",
                    "loop_name": "AHH speech bubble",
                    "idle_offsets": [-12, 18],
                    "loop_offsets": [-8, 12],
                    "fps": 24
                }
            ]
        }"#;
        let psych = parse_dialogue_bubble_str(psych_raw).unwrap();
        assert_eq!(psych.source_format, "psych");
        assert_eq!(psych.image_stem.as_deref(), Some("speech_bubble"));
        assert_eq!(psych.position, [30.0, 390.0]);
        assert_eq!(psych.text_offsets, [95.0, 48.0]);
        assert_eq!(psych.animations.len(), 2);
        assert_eq!(psych.animations[0].idle_name, "Speech Bubble Normal Open");
        assert_eq!(psych.animations[0].loop_name.as_deref(), Some("speech bubble normal"));
        assert_eq!(psych.animations[1].name, "angry");

        let vslice_raw = r#"{
            "version": "1.0.0",
            "name": "Pixel Box",
            "assetPath": "dialogue/boxes/pixel",
            "offsets": [40, 410],
            "textOffsets": [64, 38],
            "isPixel": true,
            "scale": 4.0,
            "animations": [
                {
                    "name": "normal",
                    "prefix": "Box Normal",
                    "frameRate": 18,
                    "looped": true,
                    "offsets": [0, 0]
                }
            ]
        }"#;
        let vslice = parse_dialogue_bubble_str(vslice_raw).unwrap();
        assert_eq!(vslice.source_format, "vslice");
        assert_eq!(vslice.image_stem.as_deref(), Some("pixel"));
        assert!(vslice.no_antialiasing);
        assert_eq!(vslice.text_offsets, [64.0, 38.0]);
        assert!((vslice.animations[0].fps - 18.0).abs() < 0.001);

        let codename_xml = r#"
        <dialoguebox sprite="custom_bubble" x="20" y="380" scale="1.1" flipX="true" antialiasing="false">
            <text x="88" y="44"/>
            <anim name="normal-open" anim="Bubble Open" fps="24" loop="false" x="-4" y="6"/>
            <anim name="normal" anim="Bubble Loop" fps="24" loop="true" x="0" y="0"/>
        </dialoguebox>"#;
        let codename = parse_dialogue_bubble_str(codename_xml).unwrap();
        assert_eq!(codename.source_format, "codename");
        assert_eq!(codename.image_stem.as_deref(), Some("custom_bubble"));
        assert!(codename.flip_x);
        assert!(codename.no_antialiasing);
        assert_eq!(codename.text_offsets, [88.0, 44.0]);
        let normal_anim = codename.animations.iter().find(|a| a.name == "normal").unwrap();
        assert_eq!(normal_anim.idle_name, "Bubble Open");
        assert_eq!(normal_anim.loop_name.as_deref(), Some("Bubble Loop"));
    }
}
