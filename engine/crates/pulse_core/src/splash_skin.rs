//! Archivo: engine/crates/pulse_core/src/splash_skin.rs
//! Propósito: Gestiona la importación, análisis y configuración de Note Splashes animados
//! compatibles con **Psych Engine** (`images/noteSplashes.png + .xml`, `splashSkins/*.json/.txt`),
//! **Codename Engine** (`images/game/splashes/*.png + .xml`, `data/splashes/*.xml`) y
//! **V-Slice** (`data/notestyles/*.json` -> bloque `noteSplash`), soportando detección automática
//! de tintado por carril (escala de grises vs RGB precoloreado) y variantes múltiples por nota.

use crate::atlas_json::{bake_animate_atlas, parse_sprite_json_str};
use crate::sparrow::{SparrowAtlas, SparrowFrame};
use image::DynamicImage;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::path::PathBuf;

/// Variante individual de animación de splash para un carril específico (`0=Left, 1=Down, 2=Up, 3=Right`).
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct SplashAnimVariant {
    pub name: String,
    pub prefix: String,
    pub fps: f32,
    pub offset_x: f32,
    pub offset_y: f32,
    pub frames: Vec<SparrowFrame>,
}

/// Configuración persistente de Note Splashes del proyecto.
/// Si no hay hoja personalizada importada (`image_path == None` o sin variantes), el motor usa el SVG integrado.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct NoteSplashConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_skin_name")]
    pub skin_name: String,
    #[serde(default = "default_format_label")]
    pub format_label: String,
    #[serde(default)]
    pub image_path: Option<PathBuf>,
    #[serde(default)]
    pub raw_image_path: Option<PathBuf>,
    #[serde(default)]
    pub xml_path: Option<PathBuf>,
    #[serde(default)]
    pub animate_json_path: Option<PathBuf>,
    #[serde(default)]
    pub config_path: Option<PathBuf>,
    #[serde(default = "default_fps")]
    pub fps: f32,
    #[serde(default = "default_scale")]
    pub scale: f32,
    #[serde(default = "default_alpha")]
    pub alpha: f32,
    #[serde(default)]
    pub offset_x: f32,
    #[serde(default)]
    pub offset_y: f32,
    #[serde(default = "default_true")]
    pub tint_by_lane: bool,
    #[serde(default = "default_true")]
    pub antialiasing: bool,
    #[serde(default)]
    pub lane_variants: [Vec<SplashAnimVariant>; 4],
}

fn default_true() -> bool {
    true
}

fn default_fps() -> f32 {
    24.0
}

fn default_scale() -> f32 {
    1.0
}

fn default_alpha() -> f32 {
    0.85
}

fn default_skin_name() -> String {
    "Pulse Vector (Original)".to_string()
}

fn default_format_label() -> String {
    "Vector SVG Integrado".to_string()
}

impl Default for NoteSplashConfig {
    fn default() -> Self {
        Self::bundled_default()
    }
}

impl NoteSplashConfig {
    pub fn bundled_default() -> Self {
        Self {
            enabled: true,
            skin_name: default_skin_name(),
            format_label: default_format_label(),
            image_path: None,
            raw_image_path: None,
            xml_path: None,
            animate_json_path: None,
            config_path: None,
            fps: 24.0,
            scale: 1.0,
            alpha: 0.85,
            offset_x: 0.0,
            offset_y: 0.0,
            tint_by_lane: true,
            antialiasing: true,
            lane_variants: [Vec::new(), Vec::new(), Vec::new(), Vec::new()],
        }
    }

    pub fn has_custom_atlas(&self) -> bool {
        self.image_path.is_some() && self.lane_variants.iter().any(|v| !v.is_empty())
    }

    pub fn total_variants(&self) -> usize {
        self.lane_variants.iter().map(|v| v.len()).sum()
    }

    pub fn total_frames(&self) -> usize {
        self.lane_variants
            .iter()
            .flat_map(|v| v.iter())
            .map(|var| var.frames.len())
            .sum()
    }
}

#[derive(Debug, Clone)]
struct ParsedSplashSpec {
    format_label: String,
    alpha: Option<f32>,
    scale: Option<f32>,
    fps: Option<f32>,
    offset_x: f32,
    offset_y: f32,
    tint_by_lane: Option<bool>,
    antialiasing: Option<bool>,
    enabled: Option<bool>,
    lane_specs: [Vec<ParsedVariantSpec>; 4],
}

#[derive(Debug, Clone)]
struct ParsedVariantSpec {
    name: String,
    prefix: String,
    fps: Option<f32>,
    offset_x: f32,
    offset_y: f32,
}

/// Analiza los píxeles visibles de una hoja de splashes para determinar si está en escala de grises
/// (pensada para teñirse dinámicamente por el color del carril) o si ya viene precoloreada en RGB.
pub fn detect_splash_sheet_grayscale(sheet: &DynamicImage) -> bool {
    let rgba = sheet.to_rgba8();
    let raw = rgba.as_raw();
    let mut sampled = 0u64;
    let mut chroma_sum = 0u64;
    let mut colorful_pixels = 0u64;

    // Muestreamos con paso fijo para inspeccionar rápido incluso hojas 2048x2048 en móviles 32-bit.
    let total_px = (raw.len() / 4).max(1);
    let step = (total_px / 8192).max(1);

    let mut idx = 0usize;
    while idx < total_px {
        let off = idx * 4;
        let a = raw[off + 3];
        if a > 28 {
            let r = raw[off];
            let g = raw[off + 1];
            let b = raw[off + 2];
            let cmax = r.max(g).max(b);
            let cmin = r.min(g).min(b);
            let chroma = cmax - cmin;
            sampled += 1;
            chroma_sum += chroma as u64;
            if chroma > 42 {
                colorful_pixels += 1;
            }
        }
        idx += step;
    }

    if sampled == 0 {
        return true;
    }
    let avg_chroma = (chroma_sum as f32) / (sampled as f32);
    let colorful_ratio = (colorful_pixels as f32) / (sampled as f32);
    avg_chroma < 26.0 && colorful_ratio < 0.14
}

/// Parsea una hoja de sprites de splash desde Sparrow `.xml` o JSON TexturePacker / Animate
/// y combina opcionalmente configuración de **Psych Engine**, **Codename Engine** (`<splashes>`)
/// o **V-Slice** (`notestyles/*.json`).
pub fn build_note_splash_from_atlas(
    sheet: &DynamicImage,
    atlas: &SparrowAtlas,
    skin_name: &str,
    extra_config_str: Option<&str>,
) -> Result<NoteSplashConfig, String> {
    if atlas.animations.is_empty() {
        return Err("El XML/Atlas de Note Splashes no contiene animaciones válidas".to_string());
    }

    let is_grayscale = detect_splash_sheet_grayscale(sheet);
    let mut cfg = NoteSplashConfig {
        enabled: true,
        skin_name: if skin_name.trim().is_empty() {
            "Custom Note Splashes".to_string()
        } else {
            skin_name.trim().to_string()
        },
        format_label: "Sparrow PNG + XML".to_string(),
        image_path: None,
        raw_image_path: None,
        xml_path: None,
        animate_json_path: None,
        config_path: None,
        fps: 24.0,
        scale: 1.0,
        alpha: 0.85,
        offset_x: 0.0,
        offset_y: 0.0,
        tint_by_lane: is_grayscale,
        antialiasing: true,
        lane_variants: [Vec::new(), Vec::new(), Vec::new(), Vec::new()],
    };

    if let Some(raw_cfg) = extra_config_str.map(str::trim).filter(|s| !s.is_empty()) {
        if let Ok(spec) = parse_splash_config_str(raw_cfg) {
            cfg.format_label = spec.format_label;
            if let Some(a) = spec.alpha {
                cfg.alpha = a.clamp(0.05, 1.0);
            }
            if let Some(s) = spec.scale {
                cfg.scale = s.clamp(0.1, 4.0);
            }
            if let Some(f) = spec.fps {
                cfg.fps = f.clamp(4.0, 120.0);
            }
            cfg.offset_x = spec.offset_x.clamp(-300.0, 300.0);
            cfg.offset_y = spec.offset_y.clamp(-300.0, 300.0);
            if let Some(t) = spec.tint_by_lane {
                cfg.tint_by_lane = t;
            }
            if let Some(aa) = spec.antialiasing {
                cfg.antialiasing = aa;
            }
            if let Some(en) = spec.enabled {
                cfg.enabled = en;
            }

            for (lane, var_specs) in spec.lane_specs.iter().enumerate() {
                for vs in var_specs {
                    if let Some(frames) = find_frames_by_prefix(atlas, &vs.prefix) {
                        cfg.lane_variants[lane].push(SplashAnimVariant {
                            name: vs.name.clone(),
                            prefix: vs.prefix.clone(),
                            fps: vs.fps.unwrap_or(cfg.fps).clamp(4.0, 120.0),
                            offset_x: vs.offset_x.clamp(-300.0, 300.0),
                            offset_y: vs.offset_y.clamp(-300.0, 300.0),
                            frames,
                        });
                    }
                }
            }
        }
    }

    // Completar carriles vacíos haciendo matching automático sobre las animaciones del SparrowAtlas.
    let mut anim_keys: Vec<String> = atlas.animations.keys().cloned().collect();
    anim_keys.sort();

    let mut generic_variants: Vec<SplashAnimVariant> = Vec::new();
    for key in &anim_keys {
        let Some(anim) = atlas.animations.get(key) else {
            continue;
        };
        if anim.frames.is_empty() {
            continue;
        }
        if let Some(lane) = classify_splash_lane(key) {
            let already_has_prefix = cfg.lane_variants[lane]
                .iter()
                .any(|v| v.prefix.eq_ignore_ascii_case(key));
            if !already_has_prefix {
                cfg.lane_variants[lane].push(SplashAnimVariant {
                    name: key.clone(),
                    prefix: key.clone(),
                    fps: cfg.fps,
                    offset_x: 0.0,
                    offset_y: 0.0,
                    frames: anim.frames.clone(),
                });
            }
        } else {
            generic_variants.push(SplashAnimVariant {
                name: key.clone(),
                prefix: key.clone(),
                fps: cfg.fps,
                offset_x: 0.0,
                offset_y: 0.0,
                frames: anim.frames.clone(),
            });
        }
    }

    // Si el mod trae splashes genéricos sin color/dirección en el nombre (típico de hojas grises
    // diseñadas para tintado RGB dinámico), los clonamos en todos los carriles vacíos.
    if !generic_variants.is_empty() {
        for lane_vec in &mut cfg.lane_variants {
            if lane_vec.is_empty() {
                lane_vec.extend(generic_variants.clone());
            }
        }
    }

    // Si algún carril quedó vacío pero otros sí tienen variantes (p. ej. un pack parcial), reutilizamos la primera lista.
    if let Some(first_non_empty) = cfg.lane_variants.iter().find(|v| !v.is_empty()).cloned() {
        for lane_vec in &mut cfg.lane_variants {
            if lane_vec.is_empty() {
                *lane_vec = first_non_empty.clone();
            }
        }
    }

    if cfg.lane_variants.iter().all(|v| v.is_empty()) {
        return Err(
            "No se encontraron animaciones de Note Splash en el XML/Atlas seleccionado".to_string(),
        );
    }

    Ok(cfg)
}

/// Decodifica una hoja de sprites (`png`/`webp`/`astc` ya convertida a `DynamicImage`) y una cadena
/// Sparrow XML o JSON (TexturePacker o Animate `Animation.json` + optional `spritemap1.json`),
/// devolviendo `NoteSplashConfig` listo para guardar rutas.
pub fn parse_and_build_note_splash(
    sheet: &DynamicImage,
    atlas_text: &str,
    spritemap_json_opt: Option<&str>,
    skin_name: &str,
    extra_config_str: Option<&str>,
) -> Result<NoteSplashConfig, String> {
    let (cfg, _) = parse_and_build_note_splash_with_sheet(
        sheet,
        atlas_text,
        spritemap_json_opt,
        skin_name,
        extra_config_str,
    )?;
    Ok(cfg)
}

/// Variante de `parse_and_build_note_splash` que también retorna la hoja horneada RGBA cuando el
/// atlas importado proviene de Adobe Animate (`Animation.json` + `spritemap1.json`).
pub fn parse_and_build_note_splash_with_sheet(
    sheet: &DynamicImage,
    atlas_text: &str,
    spritemap_json_opt: Option<&str>,
    skin_name: &str,
    extra_config_str: Option<&str>,
) -> Result<(NoteSplashConfig, Option<DynamicImage>), String> {
    let trimmed = atlas_text.trim_start_matches('\u{FEFF}').trim();
    if trimmed.starts_with('<') {
        let atlas = SparrowAtlas::from_xml_str(trimmed)
            .map_err(|e| format!("XML Sparrow de splash inválido: {}", e))?;
        let cfg = build_note_splash_from_atlas(sheet, &atlas, skin_name, extra_config_str)?;
        return Ok((cfg, None));
    }

    if trimmed.starts_with('{') {
        let detected = parse_sprite_json_str(trimmed)?;
        match detected {
            crate::atlas_json::DetectedSpriteJson::DirectAtlas(atlas) => {
                let mut cfg =
                    build_note_splash_from_atlas(sheet, &atlas, skin_name, extra_config_str)?;
                cfg.format_label = "TexturePacker JSON Note Splashes".to_string();
                return Ok((cfg, None));
            }
            crate::atlas_json::DetectedSpriteJson::AnimateDocument(doc) => {
                let Some(spritemap_str) = spritemap_json_opt else {
                    return Err(
                        "Para Adobe Animate Note Splashes selecciona también spritemap1.json junto con Animation.json"
                            .to_string(),
                    );
                };
                let sm_detected = parse_sprite_json_str(spritemap_str)?;
                let crate::atlas_json::DetectedSpriteJson::AnimateSpritemap(sm) = sm_detected else {
                    return Err("El archivo secundario no es un spritemap1.json válido de Adobe Animate".to_string());
                };
                let (baked_sheet, baked_atlas) = bake_animate_atlas(&doc, &sm, sheet)?;
                let mut cfg = build_note_splash_from_atlas(
                    &baked_sheet,
                    &baked_atlas,
                    skin_name,
                    extra_config_str,
                )?;
                cfg.format_label = "Adobe Animate Note Splashes".to_string();
                return Ok((cfg, Some(baked_sheet)));
            }
            crate::atlas_json::DetectedSpriteJson::AnimateSpritemap(_) => {
                return Err(
                    "Este archivo es spritemap1.json; selecciona Animation.json de Adobe Animate como archivo atlas"
                        .to_string(),
                );
            }
        }
    }

    Err("El archivo atlas de Note Splashes debe ser Sparrow .xml o .json válido".to_string())
}

fn find_frames_by_prefix(atlas: &SparrowAtlas, prefix: &str) -> Option<Vec<SparrowFrame>> {
    let p_trim = prefix.trim();
    if p_trim.is_empty() {
        return None;
    }
    if let Some(exact) = atlas.animations.get(p_trim) {
        if !exact.frames.is_empty() {
            return Some(exact.frames.clone());
        }
    }
    let p_low = p_trim.to_ascii_lowercase();
    if let Some((_, anim)) = atlas
        .animations
        .iter()
        .find(|(k, a)| !a.frames.is_empty() && k.eq_ignore_ascii_case(p_trim))
    {
        return Some(anim.frames.clone());
    }
    if let Some((_, anim)) = atlas.animations.iter().find(|(k, a)| {
        if a.frames.is_empty() {
            return false;
        }
        let kl = k.to_ascii_lowercase();
        kl.starts_with(&p_low) || p_low.starts_with(&kl)
    }) {
        return Some(anim.frames.clone());
    }
    None
}

fn classify_splash_lane(prefix: &str) -> Option<usize> {
    let low = prefix.to_ascii_lowercase().replace(['_', '-'], " ");
    let trimmed = low.trim();
    if low.contains("purple")
        || low.contains("violet")
        || low.contains("magenta")
        || low.contains("morad")
        || low.contains("left")
        || low.contains("izquierda")
        || low.contains("note0")
        || low.contains("note 0")
        || low.contains("splash0")
        || low.contains("splash 0")
        || low.contains("strum0")
        || low.contains("strum 0")
        || trimmed.ends_with(" 0")
    {
        return Some(0);
    }
    if low.contains("blue")
        || low.contains("cyan")
        || low.contains("azul")
        || low.contains("celeste")
        || low.contains("down")
        || low.contains("abajo")
        || low.contains("note1")
        || low.contains("note 1")
        || low.contains("splash1")
        || low.contains("splash 1")
        || low.contains("strum1")
        || low.contains("strum 1")
        || trimmed.ends_with(" 1")
    {
        return Some(1);
    }
    if low.contains("green")
        || low.contains("lime")
        || low.contains("emerald")
        || low.contains("verde")
        || low.contains("up")
        || low.contains("arriba")
        || low.contains("note2")
        || low.contains("note 2")
        || low.contains("splash2")
        || low.contains("splash 2")
        || low.contains("strum2")
        || low.contains("strum 2")
        || trimmed.ends_with(" 2")
    {
        return Some(2);
    }
    if low.contains("red")
        || low.contains("orange")
        || low.contains("pink")
        || low.contains("rojo")
        || low.contains("right")
        || low.contains("derecha")
        || low.contains("note3")
        || low.contains("note 3")
        || low.contains("splash3")
        || low.contains("splash 3")
        || low.contains("strum3")
        || low.contains("strum 3")
        || trimmed.ends_with(" 3")
    {
        return Some(3);
    }
    None
}

fn parse_splash_config_str(raw: &str) -> Result<ParsedSplashSpec, String> {
    let trimmed = raw.trim_start_matches('\u{FEFF}').trim();
    if trimmed.starts_with('<') {
        return parse_codename_splash_xml(trimmed);
    }
    if trimmed.starts_with('{') {
        return parse_json_splash_config(trimmed);
    }
    parse_psych_splash_txt(trimmed)
}

/// Parsea `data/splashes/<name>.xml` propio de **Codename Engine**:
/// `<splashes sprite="..." alpha="0.6" scale="1.0" antialiasing="true"><strum id="0"><anim name="..." anim="..." fps="24" x="0" y="0"/></strum></splashes>`
fn parse_codename_splash_xml(raw: &str) -> Result<ParsedSplashSpec, String> {
    let doc = roxmltree::Document::parse(raw)
        .map_err(|e| format!("XML <splashes> de Codename inválido: {}", e))?;
    let root = doc.root_element();
    if !root.tag_name().name().eq_ignore_ascii_case("splashes") {
        return Err("La raíz XML no es <splashes>".to_string());
    }

    let mut spec = ParsedSplashSpec {
        format_label: "Codename Engine (XML + <splashes>)".to_string(),
        alpha: parse_f32_str(root.attribute("alpha")),
        scale: parse_f32_str(root.attribute("scale")),
        fps: parse_f32_str(root.attribute("fps")),
        offset_x: parse_f32_str(root.attribute("x")).unwrap_or(0.0),
        offset_y: parse_f32_str(root.attribute("y")).unwrap_or(0.0),
        tint_by_lane: parse_bool_str(root.attribute("colored")).map(|c| !c),
        antialiasing: parse_bool_str(root.attribute("antialiasing")),
        enabled: parse_bool_str(root.attribute("enabled")),
        lane_specs: [Vec::new(), Vec::new(), Vec::new(), Vec::new()],
    };

    for child in root.children().filter(|n| n.is_element()) {
        let tag = child.tag_name().name();
        if tag.eq_ignore_ascii_case("strum") {
            let lane_opt = parse_strum_id(
                child
                    .attribute("id")
                    .or_else(|| child.attribute("dir"))
                    .or_else(|| child.attribute("name")),
            );
            let Some(lane) = lane_opt else {
                continue;
            };
            for anim in child
                .children()
                .filter(|n| n.is_element() && n.tag_name().name().eq_ignore_ascii_case("anim"))
            {
                let prefix = anim
                    .attribute("anim")
                    .or_else(|| anim.attribute("prefix"))
                    .or_else(|| anim.attribute("name"))
                    .unwrap_or("")
                    .trim()
                    .to_string();
                if prefix.is_empty() {
                    continue;
                }
                let name = anim
                    .attribute("name")
                    .unwrap_or(&prefix)
                    .trim()
                    .to_string();
                spec.lane_specs[lane].push(ParsedVariantSpec {
                    name,
                    prefix,
                    fps: parse_f32_str(anim.attribute("fps")),
                    offset_x: parse_f32_str(anim.attribute("x")).unwrap_or(0.0),
                    offset_y: parse_f32_str(anim.attribute("y")).unwrap_or(0.0),
                });
            }
        } else if tag.eq_ignore_ascii_case("anim") {
            let prefix = child
                .attribute("anim")
                .or_else(|| child.attribute("prefix"))
                .or_else(|| child.attribute("name"))
                .unwrap_or("")
                .trim()
                .to_string();
            if prefix.is_empty() {
                continue;
            }
            let name = child
                .attribute("name")
                .unwrap_or(&prefix)
                .trim()
                .to_string();
            let lane = parse_strum_id(child.attribute("id").or_else(|| child.attribute("strum")))
                .or_else(|| classify_splash_lane(&prefix))
                .or_else(|| classify_splash_lane(&name));
            if let Some(l) = lane {
                spec.lane_specs[l].push(ParsedVariantSpec {
                    name,
                    prefix,
                    fps: parse_f32_str(child.attribute("fps")),
                    offset_x: parse_f32_str(child.attribute("x")).unwrap_or(0.0),
                    offset_y: parse_f32_str(child.attribute("y")).unwrap_or(0.0),
                });
            }
        }
    }

    Ok(spec)
}

/// Parsea `data/notestyles/*.json` (**V-Slice**) o archivos `.json` de splashes de **Psych Engine**.
fn parse_json_splash_config(raw: &str) -> Result<ParsedSplashSpec, String> {
    let root: Value =
        serde_json::from_str(raw).map_err(|e| format!("JSON de splash inválido: {}", e))?;
    let obj = root
        .as_object()
        .ok_or_else(|| "El JSON de splash debe ser un objeto".to_string())?;

    // Detectar bloque V-Slice (`noteSplash` dentro de `notestyles/*.json`, o bloque directo con `data.{leftSplashes...}`)
    let vslice_node = obj
        .get("noteSplash")
        .and_then(|v| v.as_object())
        .or_else(|| {
            if obj.get("data").and_then(|d| d.as_object()).is_some_and(|d| {
                d.contains_key("leftSplashes")
                    || d.contains_key("downSplashes")
                    || d.contains_key("upSplashes")
                    || d.contains_key("rightSplashes")
            }) || obj.contains_key("leftSplashes")
            {
                Some(obj)
            } else {
                None
            }
        });

    if let Some(vs) = vslice_node {
        let mut spec = ParsedSplashSpec {
            format_label: "V-Slice (notestyle.json)".to_string(),
            alpha: vs.get("alpha").and_then(|v| v.as_f64()).map(|v| v as f32),
            scale: vs.get("scale").and_then(|v| v.as_f64()).map(|v| v as f32),
            fps: vs.get("fps").and_then(|v| v.as_f64()).map(|v| v as f32),
            offset_x: parse_json_vec2(vs.get("offsets")).map(|o| o[0]).unwrap_or(0.0),
            offset_y: parse_json_vec2(vs.get("offsets")).map(|o| o[1]).unwrap_or(0.0),
            tint_by_lane: None,
            antialiasing: vs
                .get("isPixel")
                .and_then(|v| v.as_bool())
                .map(|is_px| !is_px),
            enabled: None,
            lane_specs: [Vec::new(), Vec::new(), Vec::new(), Vec::new()],
        };

        let data_obj = vs.get("data").and_then(|v| v.as_object()).unwrap_or(vs);
        if let Some(en) = data_obj.get("enabled").and_then(|v| v.as_bool()) {
            spec.enabled = Some(en);
        }

        let keys = [
            "leftSplashes",
            "downSplashes",
            "upSplashes",
            "rightSplashes",
        ];
        for (lane, key) in keys.iter().enumerate() {
            if let Some(arr) = data_obj.get(*key).and_then(|v| v.as_array()) {
                for item in arr {
                    if let Some(s) = item.as_str() {
                        let clean = s.trim().to_string();
                        if !clean.is_empty() {
                            spec.lane_specs[lane].push(ParsedVariantSpec {
                                name: clean.clone(),
                                prefix: clean,
                                fps: None,
                                offset_x: 0.0,
                                offset_y: 0.0,
                            });
                        }
                    } else if let Some(item_obj) = item.as_object() {
                        let prefix = item_obj
                            .get("prefix")
                            .or_else(|| item_obj.get("name"))
                            .or_else(|| item_obj.get("anim"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim()
                            .to_string();
                        if prefix.is_empty() {
                            continue;
                        }
                        let name = item_obj
                            .get("name")
                            .and_then(|v| v.as_str())
                            .unwrap_or(&prefix)
                            .trim()
                            .to_string();
                        let off = parse_json_vec2(item_obj.get("offsets")).unwrap_or([0.0, 0.0]);
                        let fps = item_obj
                            .get("fps")
                            .or_else(|| item_obj.get("frameRate"))
                            .and_then(|v| v.as_f64())
                            .map(|v| v as f32);
                        spec.lane_specs[lane].push(ParsedVariantSpec {
                            name,
                            prefix,
                            fps,
                            offset_x: off[0],
                            offset_y: off[1],
                        });
                    }
                }
            }
        }

        return Ok(spec);
    }

    // Formato JSON de Psych Engine (`noteSplashes.json` / `splashSkins/*.json`)
    let top_off = parse_json_vec2(obj.get("offsets").or_else(|| obj.get("offset")))
        .unwrap_or([0.0, 0.0]);
    let mut spec = ParsedSplashSpec {
        format_label: "Psych Engine (noteSplashes.json)".to_string(),
        alpha: obj.get("alpha").and_then(|v| v.as_f64()).map(|v| v as f32),
        scale: obj.get("scale").and_then(|v| v.as_f64()).map(|v| v as f32),
        fps: parse_psych_fps(obj.get("fps")),
        offset_x: top_off[0],
        offset_y: top_off[1],
        tint_by_lane: obj.get("allowRGB").and_then(|v| v.as_bool()).or_else(|| {
            obj.get("rgbShader").and_then(|v| {
                v.as_bool().or_else(|| {
                    v.as_object()
                        .and_then(|o| o.get("enabled"))
                        .and_then(|e| e.as_bool())
                })
            })
        }),
        antialiasing: obj.get("antialiasing").and_then(|v| v.as_bool()),
        enabled: obj.get("enabled").and_then(|v| v.as_bool()),
        lane_specs: [Vec::new(), Vec::new(), Vec::new(), Vec::new()],
    };

    if let Some(anims_obj) = obj.get("animations").and_then(|v| v.as_object()) {
        for (key, val) in anims_obj {
            let lane_from_key = parse_strum_id(Some(key)).or_else(|| classify_splash_lane(key));
            let items: Vec<&Value> = if let Some(arr) = val.as_array() {
                arr.iter().collect()
            } else {
                vec![val]
            };
            for item in items {
                if let Some(s) = item.as_str() {
                    let clean = s.trim().to_string();
                    if clean.is_empty() {
                        continue;
                    }
                    if let Some(lane) = lane_from_key.or_else(|| classify_splash_lane(&clean)) {
                        spec.lane_specs[lane].push(ParsedVariantSpec {
                            name: key.clone(),
                            prefix: clean,
                            fps: None,
                            offset_x: 0.0,
                            offset_y: 0.0,
                        });
                    }
                } else if let Some(aobj) = item.as_object() {
                    let prefix = aobj
                        .get("prefix")
                        .or_else(|| aobj.get("name"))
                        .or_else(|| aobj.get("anim"))
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .trim()
                        .to_string();
                    if prefix.is_empty() {
                        continue;
                    }
                    let lane = aobj
                        .get("noteData")
                        .and_then(|v| v.as_u64())
                        .map(|n| (n as usize) % 4)
                        .or(lane_from_key)
                        .or_else(|| classify_splash_lane(&prefix));
                    if let Some(l) = lane {
                        let off =
                            parse_json_vec2(aobj.get("offsets").or_else(|| aobj.get("offset")))
                                .unwrap_or([0.0, 0.0]);
                        spec.lane_specs[l].push(ParsedVariantSpec {
                            name: key.clone(),
                            prefix,
                            fps: parse_psych_fps(aobj.get("fps")),
                            offset_x: off[0],
                            offset_y: off[1],
                        });
                    }
                }
            }
        }
    } else if let Some(anims_arr) = obj.get("animations").and_then(|v| v.as_array()) {
        for item in anims_arr {
            let Some(aobj) = item.as_object() else {
                continue;
            };
            let prefix = aobj
                .get("prefix")
                .or_else(|| aobj.get("anim"))
                .or_else(|| aobj.get("name"))
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            if prefix.is_empty() {
                continue;
            }
            let name = aobj
                .get("name")
                .and_then(|v| v.as_str())
                .unwrap_or(&prefix)
                .trim()
                .to_string();
            let lane = aobj
                .get("noteData")
                .and_then(|v| v.as_u64())
                .map(|n| (n as usize) % 4)
                .or_else(|| classify_splash_lane(&name))
                .or_else(|| classify_splash_lane(&prefix));
            if let Some(l) = lane {
                let off = parse_json_vec2(aobj.get("offsets").or_else(|| aobj.get("offset")))
                    .unwrap_or([0.0, 0.0]);
                spec.lane_specs[l].push(ParsedVariantSpec {
                    name,
                    prefix,
                    fps: parse_psych_fps(aobj.get("fps")),
                    offset_x: off[0],
                    offset_y: off[1],
                });
            }
        }
    }

    Ok(spec)
}

/// Parsea `noteSplashes.txt` sencillo (Psych 0.7/1.0 config de texto plano).
fn parse_psych_splash_txt(raw: &str) -> Result<ParsedSplashSpec, String> {
    let mut spec = ParsedSplashSpec {
        format_label: "Psych Engine (noteSplashes.txt)".to_string(),
        alpha: None,
        scale: None,
        fps: None,
        offset_x: 0.0,
        offset_y: 0.0,
        tint_by_lane: None,
        antialiasing: None,
        enabled: None,
        lane_specs: [Vec::new(), Vec::new(), Vec::new(), Vec::new()],
    };

    let mut lines: Vec<&str> = raw
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty() && !l.starts_with('#') && !l.starts_with("//"))
        .collect();
    if lines.is_empty() {
        return Err("El archivo .txt de splashes está vacío".to_string());
    }

    // Formato típico Psych 0.7 splash txt: línea 1 = prefijo base, línea 2 = alpha, líneas 3.. = fps o offsets
    if !lines[0].contains('=') && !lines[0].contains(':') {
        let base_anim = lines.remove(0);
        if let Some(second) = lines.first().and_then(|s| s.parse::<f32>().ok()) {
            spec.alpha = Some(second);
            lines.remove(0);
        }
        // Añadimos variantes para los 4 carriles derivadas del prefijo base si aplica
        let color_words = ["purple", "blue", "green", "red"];
        for (lane, color) in color_words.iter().enumerate() {
            let prefix = if base_anim.contains("{color}") {
                base_anim.replace("{color}", color)
            } else {
                format!("{} {}", base_anim, color)
            };
            spec.lane_specs[lane].push(ParsedVariantSpec {
                name: format!("splash_{}", lane),
                prefix,
                fps: None,
                offset_x: 0.0,
                offset_y: 0.0,
            });
        }
        return Ok(spec);
    }

    for line in lines {
        if let Some((lhs, rhs)) = line.split_once('=') {
            let k = lhs.trim();
            let v = rhs.trim();
            match k.to_ascii_lowercase().as_str() {
                "alpha" => spec.alpha = v.parse::<f32>().ok(),
                "scale" => spec.scale = v.parse::<f32>().ok(),
                "fps" => spec.fps = v.parse::<f32>().ok(),
                "rgb" | "allowrgb" => spec.tint_by_lane = parse_bool_str(Some(v)),
                _ => {
                    if let Some(lane) = parse_strum_id(Some(k)).or_else(|| classify_splash_lane(k))
                    {
                        spec.lane_specs[lane].push(ParsedVariantSpec {
                            name: k.to_string(),
                            prefix: v.to_string(),
                            fps: None,
                            offset_x: 0.0,
                            offset_y: 0.0,
                        });
                    }
                }
            }
        }
    }

    Ok(spec)
}

fn parse_strum_id(raw: Option<&str>) -> Option<usize> {
    let clean = raw?.trim().to_ascii_lowercase();
    match clean.as_str() {
        "0" | "left" | "purple" | "note0" | "izquierda" => Some(0),
        "1" | "down" | "blue" | "note1" | "abajo" => Some(1),
        "2" | "up" | "green" | "note2" | "arriba" => Some(2),
        "3" | "right" | "red" | "note3" | "derecha" => Some(3),
        _ => None,
    }
}

fn parse_f32_str(raw: Option<&str>) -> Option<f32> {
    raw.and_then(|s| s.trim().parse::<f32>().ok())
        .filter(|v| v.is_finite())
}

fn parse_bool_str(raw: Option<&str>) -> Option<bool> {
    let s = raw?.trim().to_ascii_lowercase();
    match s.as_str() {
        "true" | "1" | "yes" => Some(true),
        "false" | "0" | "no" => Some(false),
        _ => None,
    }
}

fn parse_json_vec2(val: Option<&Value>) -> Option<[f32; 2]> {
    let arr = val?.as_array()?;
    let x = arr.first()?.as_f64()? as f32;
    let y = arr.get(1)?.as_f64()? as f32;
    if x.is_finite() && y.is_finite() {
        Some([x, y])
    } else {
        None
    }
}

fn parse_psych_fps(val: Option<&Value>) -> Option<f32> {
    let v = val?;
    if let Some(n) = v.as_f64() {
        return Some(n as f32);
    }
    if let Some(arr) = v.as_array() {
        let a = arr.first().and_then(|x| x.as_f64());
        let b = arr.get(1).and_then(|x| x.as_f64());
        return match (a, b) {
            (Some(lo), Some(hi)) => Some(((lo + hi) * 0.5) as f32),
            (Some(lo), None) => Some(lo as f32),
            _ => None,
        };
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use image::{DynamicImage, Rgba, RgbaImage};

    #[test]
    fn imports_psych_and_grayscale_detection_works() {
        let mut gray_img = RgbaImage::new(128, 128);
        for px in gray_img.pixels_mut() {
            *px = Rgba([230, 230, 235, 255]);
        }
        let dyn_gray = DynamicImage::ImageRgba8(gray_img);
        assert!(detect_splash_sheet_grayscale(&dyn_gray));

        let mut color_img = RgbaImage::new(128, 128);
        for px in color_img.pixels_mut() {
            *px = Rgba([240, 40, 210, 255]);
        }
        let dyn_color = DynamicImage::ImageRgba8(color_img);
        assert!(!detect_splash_sheet_grayscale(&dyn_color));

        let xml = r#"
        <TextureAtlas imagePath="noteSplashes.png">
            <SubTexture name="note splash purple 10000" x="0" y="0" width="64" height="64"/>
            <SubTexture name="note splash purple 10001" x="64" y="0" width="64" height="64"/>
            <SubTexture name="note splash blue 10000" x="0" y="64" width="64" height="64"/>
            <SubTexture name="note splash green 10000" x="64" y="64" width="64" height="64"/>
            <SubTexture name="note splash red 10000" x="64" y="64" width="64" height="64"/>
        </TextureAtlas>"#;

        let cfg = parse_and_build_note_splash(&dyn_gray, xml, None, "Psych Splash", None).unwrap();
        assert!(cfg.tint_by_lane);
        assert_eq!(cfg.lane_variants[0].len(), 1);
        assert_eq!(cfg.lane_variants[0][0].frames.len(), 2);
        assert_eq!(cfg.lane_variants[3][0].frames.len(), 1);
    }

    #[test]
    fn imports_codename_xml_and_vslice_notestyle_json() {
        let mut color_img = RgbaImage::new(128, 128);
        for px in color_img.pixels_mut() {
            *px = Rgba([30, 220, 120, 255]);
        }
        let dyn_color = DynamicImage::ImageRgba8(color_img);

        let sparrow_xml = r#"
        <TextureAtlas imagePath="splashes.png">
            <SubTexture name="impact left A0000" x="0" y="0" width="32" height="32"/>
            <SubTexture name="impact down A0000" x="32" y="0" width="32" height="32"/>
            <SubTexture name="impact up A0000" x="64" y="0" width="32" height="32"/>
            <SubTexture name="impact right A0000" x="96" y="0" width="32" height="32"/>
        </TextureAtlas>"#;

        let codename_cfg = r#"
        <splashes sprite="game/splashes/custom" alpha="0.7" scale="1.25" antialiasing="false">
            <strum id="0"><anim name="hit1" anim="impact left A" fps="30" x="4" y="-6"/></strum>
            <strum id="1"><anim name="hit1" anim="impact down A" fps="30" x="0" y="0"/></strum>
            <strum id="2"><anim name="hit1" anim="impact up A" fps="30" x="0" y="0"/></strum>
            <strum id="3"><anim name="hit1" anim="impact right A" fps="30" x="-4" y="2"/></strum>
        </splashes>"#;

        let parsed_cn = parse_and_build_note_splash(
            &dyn_color,
            sparrow_xml,
            None,
            "CodenameSplash",
            Some(codename_cfg),
        )
        .unwrap();
        assert!((parsed_cn.alpha - 0.7).abs() < 0.01);
        assert!((parsed_cn.scale - 1.25).abs() < 0.01);
        assert!(!parsed_cn.antialiasing);
        assert_eq!(parsed_cn.lane_variants[0][0].fps, 30.0);
        assert_eq!(parsed_cn.lane_variants[0][0].offset_x, 4.0);

        let vslice_cfg = r#"{
            "noteSplash": {
                "assetPath": "shared:noteSplashes",
                "alpha": 0.9,
                "offsets": [6, -4],
                "isPixel": true,
                "data": {
                    "enabled": true,
                    "leftSplashes": [{"prefix": "impact left A"}],
                    "downSplashes": [{"prefix": "impact down A"}],
                    "upSplashes": [{"prefix": "impact up A"}],
                    "rightSplashes": [{"prefix": "impact right A"}]
                }
            }
        }"#;
        let parsed_vs = parse_and_build_note_splash(
            &dyn_color,
            sparrow_xml,
            None,
            "VSlicePixel",
            Some(vslice_cfg),
        )
        .unwrap();
        assert!(parsed_vs.enabled);
        assert!(!parsed_vs.antialiasing);
        assert_eq!(parsed_vs.offset_x, 6.0);
        assert_eq!(parsed_vs.offset_y, -4.0);
        assert_eq!(parsed_vs.lane_variants[2][0].prefix, "impact up A");
    }
}
