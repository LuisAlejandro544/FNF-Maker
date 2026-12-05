//! Archivo: engine/crates/pulse_android/src/session/editor_ops/script_skin_ops.rs
//! Propósito: Gestión de scripts comunitarios Lua/TypeScript/JavaScript (alta, importación,
//! guardado sincronizado con `camera_system.lua` y validación sintáctica) y rasterización/importación
//! de skins SVG y `NOTE_assets.png+.xml` (flechas, receptores, Nota X, barra de vida, ratings,
//! íconos predeterminados y Note Splash) mediante `resvg`.

use crate::session::{ActionResultJson, EngineSession, friendly_import_name, parse_lang_key};
use image::ImageFormat;
use pulse_core::astc_loader::{
    is_astc_path, load_sprite_image, read_sprite_dimensions, save_lossless_webp,
};
use pulse_core::project::{CAMERA_SCRIPT_ID, CAMERA_SCRIPT_NAME, parse_camera_config_from_lua};
use pulse_core::splash_skin::{NoteSplashConfig, parse_and_build_note_splash_with_sheet};
use pulse_core::svg_skin::{
    ArrowSkinSet, default_health_bar_fill_insets, default_hurt_arrow_x_svg,
    detect_health_bar_fill_insets, format_rgb_hex, import_arrow_sparrow_atlas, parse_color_to_rgb,
    rasterize_svg_str,
};
use pulse_core::{NoteDirection, ScriptAsset, ScriptLanguage, StageCameraConfig};
use pulse_scripting::validate_script_syntax;
use std::io::Cursor;
use std::path::PathBuf;

impl EngineSession {
    pub fn add_script(&mut self, lang_key: &str) -> String {
        let lang = parse_lang_key(lang_key);
        let idx = self.project.scripts.len() + 1;
        let id = format!("script_{}", idx);
        let name = format!("custom_{}.{}", idx, lang.extension());
        let template = match lang {
            ScriptLanguage::Lua => {
                "-- Nuevo script Lua 5.4\nfunction onBeatHit(beat)\n    setCameraZoom(getCameraBaseZoom() + 0.03)\nend\n"
            }
            ScriptLanguage::TypeScript => {
                "// Nuevo script TypeScript (oxc)\nfunction onBeatHit(beat: number): void {\n    if (beat % 4 === 0) shakeCamera(4.0);\n}\n"
            }
            ScriptLanguage::JavaScript => {
                "// Nuevo script JavaScript ES2022\nfunction onNoteHit(lane, isPlayer) {\n    if (isPlayer) log('Hit lane ' + lane);\n}\n"
            }
        };
        self.project.scripts.push(ScriptAsset {
            id,
            name,
            language: lang,
            source_code: template.to_string(),
            enabled: true,
            precompiled_js: None,
            precompiled_bytecode: None,
        });
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Script creado")
    }

    pub fn import_script(&mut self, path: PathBuf) -> String {
        match std::fs::read_to_string(&path) {
            Ok(src) => {
                let name = friendly_import_name(&path);
                let lang = if name.ends_with(".ts") {
                    ScriptLanguage::TypeScript
                } else if name.ends_with(".js") {
                    ScriptLanguage::JavaScript
                } else {
                    ScriptLanguage::Lua
                };
                let id = format!("script_{}", self.project.scripts.len() + 1);
                self.project.scripts.push(ScriptAsset {
                    id,
                    name,
                    language: lang,
                    source_code: src,
                    enabled: true,
                    precompiled_js: None,
                    precompiled_bytecode: None,
                });
                self.invalidate_compiled_bundle();
                self.save_active_project_now();
                self.ok_response("Script comunitario importado")
            }
            Err(e) => self.err_response(format!("No se pudo leer el script: {}", e)),
        }
    }

    pub fn update_script(&mut self, script_id: &str, enabled: bool, source_code: String) -> String {
        let mut is_camera_script = false;
        let mut parsed_cam_cfg: Option<StageCameraConfig> = None;

        if let Some(script) = self.project.scripts.iter_mut().find(|s| s.id == script_id) {
            script.enabled = enabled;
            script.source_code = source_code;
            script.precompiled_bytecode = None;
            script.precompiled_js = None;
            if script.id == CAMERA_SCRIPT_ID || script.name == CAMERA_SCRIPT_NAME {
                is_camera_script = true;
                let mut cfg =
                    parse_camera_config_from_lua(&script.source_code, &self.project.stage.camera);
                cfg.enabled = enabled;
                parsed_cam_cfg = Some(cfg);
            }
        } else {
            return self.err_response("Script no encontrado");
        }

        if is_camera_script {
            if let Some(cfg) = parsed_cam_cfg {
                self.project.stage.apply_camera_config(cfg);
            }
        }

        self.invalidate_compiled_bundle();
        self.mark_dirty_and_maybe_save(true);
        self.ok_response(if is_camera_script {
            "Script camera_system.lua y cámara del escenario sincronizados"
        } else {
            "Script guardado"
        })
    }

    pub fn validate_script(&self, script_id: &str) -> String {
        let Some(script) = self.project.scripts.iter().find(|s| s.id == script_id) else {
            return serde_json::to_string(&ActionResultJson::<String> {
                ok: false,
                message: "Script no encontrado".to_string(),
                data: None,
            })
            .unwrap_or_default();
        };

        match validate_script_syntax(script) {
            Ok(msg) => serde_json::to_string(&ActionResultJson {
                ok: true,
                message: msg,
                data: Some(script.id.clone()),
            })
            .unwrap_or_default(),
            Err(err) => serde_json::to_string(&ActionResultJson::<String> {
                ok: false,
                message: err,
                data: None,
            })
            .unwrap_or_default(),
        }
    }

    pub fn import_arrow_svg(&mut self, dir_code: u8, path: PathBuf) -> String {
        let dir = NoteDirection::from_lane(dir_code);
        match std::fs::read_to_string(&path) {
            Ok(svg_text) => {
                if let Err(e) = rasterize_svg_str(&svg_text, self.project.arrow_skin.note_size_px) {
                    return self.err_response(format!("SVG inválido: {}", e));
                }
                let display_name = friendly_import_name(&path);
                self.project
                    .arrow_skin
                    .custom_svg_paths
                    .insert(dir, PathBuf::from(display_name));
                self.project
                    .arrow_skin
                    .custom_svg_sources
                    .insert(dir, svg_text);
                self.save_active_project_now();
                self.ok_response(format!("Skin SVG actualizada para flecha {}", dir.label_es()))
            }
            Err(e) => self.err_response(format!("No se pudo leer SVG: {}", e)),
        }
    }

    pub fn import_arrow_atlas(&mut self, png_path: PathBuf, xml_path: PathBuf) -> String {
        let png_bytes = match std::fs::read(&png_path) {
            Ok(b) => b,
            Err(e) => return self.err_response(format!("No se pudo leer PNG de flechas: {}", e)),
        };
        let xml_text = match std::fs::read_to_string(&xml_path) {
            Ok(x) => x,
            Err(e) => return self.err_response(format!("No se pudo leer XML Sparrow de flechas: {}", e)),
        };
        let friendly_name = friendly_import_name(&png_path);
        match import_arrow_sparrow_atlas(&png_bytes, &xml_text, &friendly_name) {
            Ok(skin) => {
                let arrows_count = skin.custom_arrow_pngs.len();
                let receptors_count = skin.custom_receptor_pngs.len();
                let has_hurt = skin.custom_hurt_arrow_png.is_some();
                self.project.arrow_skin = skin;
                self.save_active_project_now();
                self.ok_response(format!(
                    "Skin PNG+XML '{}' importada ({} flechas, {} receptores{})",
                    friendly_name,
                    arrows_count,
                    receptors_count,
                    if has_hurt { ", +Nota X" } else { "" }
                ))
            }
            Err(e) => self.err_response(e),
        }
    }

    pub fn restore_default_arrow_svg(&mut self) -> String {
        self.project.arrow_skin = ArrowSkinSet::bundled_default();
        self.save_active_project_now();
        self.ok_response("Skin de flechas SVG originales restaurada")
    }

    pub fn rasterize_arrow_png_bytes(&self, dir_code: u8) -> Vec<u8> {
        let dir = NoteDirection::from_lane(dir_code);
        if let Some(png) = self.project.arrow_skin.custom_arrow_pngs.get(&dir) {
            if !png.is_empty() {
                return png.clone();
            }
        }
        let svg = self.project.arrow_skin.svg_for(dir);
        let Ok(raster) = rasterize_svg_str(&svg, self.project.arrow_skin.note_size_px) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    pub fn rasterize_receptor_png_bytes(&self, dir_code: u8) -> Vec<u8> {
        let dir = NoteDirection::from_lane(dir_code);
        if let Some(png) = self.project.arrow_skin.custom_receptor_pngs.get(&dir) {
            if !png.is_empty() {
                return png.clone();
            }
        }
        let Ok(raster) = self.project.arrow_skin.rasterize_neutral_receptor(dir) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    pub fn rasterize_hurt_arrow_png_bytes(&self) -> Vec<u8> {
        if let Some(png) = &self.project.arrow_skin.custom_hurt_arrow_png {
            if !png.is_empty() {
                return png.clone();
            }
        }
        let svg: &str = match self.project.arrow_skin.custom_hurt_arrow_svg.as_deref() {
            Some(custom) => custom,
            None => default_hurt_arrow_x_svg(),
        };
        let size = self.project.arrow_skin.note_size_px.max(128);
        let Ok(raster) = rasterize_svg_str(svg, size) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    /// Importa una barra de vida personalizada en formato vectorial `.svg` o raster (`.png`, `.webp`, `.astc`),
    /// detectando automáticamente la cavidad transparente interior donde van los colores de Rival y Player.
    pub fn import_health_bar_file(&mut self, path: PathBuf) -> String {
        if !path.is_file() {
            return self.err_response("Archivo de barra de vida no encontrado");
        }
        let ext = path
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| e.to_ascii_lowercase())
            .unwrap_or_default();
        let display_name = friendly_import_name(&path);

        let treat_as_svg = if ext == "svg" {
            true
        } else if ext.is_empty() {
            std::fs::read_to_string(&path)
                .map(|s| s.trim_start().starts_with('<'))
                .unwrap_or(false)
        } else {
            false
        };

        if treat_as_svg {
            return match std::fs::read_to_string(&path) {
                Ok(svg_text) => {
                    if let Err(e) = pulse_core::svg_skin::rasterize_svg_rect(&svg_text, 600, 36) {
                        return self.err_response(format!("SVG de barra de vida inválido: {}", e));
                    }
                    let old_img = self.project.health_bar_image_path.take();
                    let old_raw = self.project.health_bar_raw_image_path.take();
                    self.project.health_bar_svg_path = Some(PathBuf::from(display_name));
                    self.project.health_bar_svg_source = Some(svg_text);
                    self.project.health_bar_fill_insets = default_health_bar_fill_insets();
                    self.remove_managed_asset_if_unreferenced(old_raw.as_deref());
                    if old_img.as_deref() != old_raw.as_deref() {
                        self.remove_managed_asset_if_unreferenced(old_img.as_deref());
                    }
                    self.invalidate_compiled_bundle();
                    self.save_active_project_now();
                    self.ok_response("Barra de vida SVG personalizada aplicada")
                }
                Err(e) => self.err_response(format!("No se pudo leer SVG de barra: {}", e)),
            };
        }

        let is_astc = is_astc_path(&path);
        if !is_astc && read_sprite_dimensions(&path).is_none() {
            return self.err_response("Formato de barra de vida no soportado (usa PNG, WebP, ASTC o SVG)");
        }
        let decoded = match load_sprite_image(&path) {
            Ok(img) => img,
            Err(e) => return self.err_response(format!("No se pudo decodificar barra de vida: {}", e)),
        };
        let insets = detect_health_bar_fill_insets(&decoded);
        let (w, h) = (decoded.width(), decoded.height());

        let adopted_raw = match self.adopt_permanent_asset(&path, "hud", "health_bar_frame") {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };
        let display_img_path = if is_astc {
            let dec_dir = self.project_textures_dir().join("decoded_textures");
            let _ = std::fs::create_dir_all(&dec_dir);
            let out_webp = dec_dir.join("health_bar_frame.webp");
            if let Err(e) = save_lossless_webp(&decoded, &out_webp) {
                let _ = std::fs::remove_file(&adopted_raw);
                return self.err_response(format!("Error guardando barra ASTC->WebP: {}", e));
            }
            out_webp
        } else {
            adopted_raw.clone()
        };

        let old_img = self.project.health_bar_image_path.take();
        let old_raw = self.project.health_bar_raw_image_path.take();
        self.project.health_bar_svg_path = Some(PathBuf::from(&display_name));
        self.project.health_bar_svg_source = None;
        self.project.health_bar_raw_image_path = Some(adopted_raw);
        self.project.health_bar_image_path = Some(display_img_path);
        self.project.health_bar_fill_insets = insets;

        self.remove_managed_asset_if_unreferenced(old_raw.as_deref());
        if old_img.as_deref() != old_raw.as_deref() {
            self.remove_managed_asset_if_unreferenced(old_img.as_deref());
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!(
            "Barra de vida personalizada '{}' aplicada ({}x{} px)",
            display_name, w, h
        ))
    }

    pub fn import_health_bar_svg(&mut self, path: PathBuf) -> String {
        self.import_health_bar_file(path)
    }

    pub fn restore_default_health_bar_svg(&mut self) -> String {
        self.project.health_bar_svg_path = None;
        self.project.health_bar_svg_source = None;
        let old_img = self.project.health_bar_image_path.take();
        let old_raw = self.project.health_bar_raw_image_path.take();
        self.project.health_bar_fill_insets = default_health_bar_fill_insets();
        self.remove_managed_asset_if_unreferenced(old_raw.as_deref());
        if old_img.as_deref() != old_raw.as_deref() {
            self.remove_managed_asset_if_unreferenced(old_img.as_deref());
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Barra de vida SVG estilo FNF restaurada")
    }

    /// Ajusta o limpia (`auto`/vacío) los colores override globales de Rival y Player en la barra de vida.
    pub fn set_healthbar_color_overrides(&mut self, opp_hex: &str, plr_hex: &str) -> String {
        let parse_opt = |raw: &str| -> Result<Option<[u8; 3]>, String> {
            let t = raw.trim();
            if t.is_empty()
                || t.eq_ignore_ascii_case("auto")
                || t.eq_ignore_ascii_case("default")
                || t.eq_ignore_ascii_case("nil")
                || t.eq_ignore_ascii_case("null")
            {
                Ok(None)
            } else {
                parse_color_to_rgb(t)
                    .map(Some)
                    .ok_or_else(|| format!("Color de barra inválido: '{}'", t))
            }
        };

        let opp_rgb = match parse_opt(opp_hex) {
            Ok(v) => v,
            Err(e) => return self.err_response(e),
        };
        let plr_rgb = match parse_opt(plr_hex) {
            Ok(v) => v,
            Err(e) => return self.err_response(e),
        };

        self.project.opponent_healthbar_color_override = opp_rgb;
        self.project.player_healthbar_color_override = plr_rgb;
        self.invalidate_compiled_bundle();
        self.save_active_project_now();

        let opp_str = opp_rgb.map(format_rgb_hex).unwrap_or_else(|| "Auto".to_string());
        let plr_str = plr_rgb.map(format_rgb_hex).unwrap_or_else(|| "Auto".to_string());
        self.ok_response(format!(
            "Colores de barra actualizados (Rival: {} · Player: {})",
            opp_str, plr_str
        ))
    }

    pub fn rasterize_health_bar_png_bytes(&self) -> Vec<u8> {
        if let Some(img_path) = self.project.health_bar_image_path.as_ref() {
            if let Ok(dyn_img) = load_sprite_image(img_path) {
                let mut png_bytes = Vec::new();
                if dyn_img
                    .write_to(&mut Cursor::new(&mut png_bytes), ImageFormat::Png)
                    .is_ok()
                {
                    return png_bytes;
                }
            }
        }
        let svg: &str = match self.project.health_bar_svg_source.as_deref() {
            Some(custom) => custom,
            None => pulse_core::svg_skin::default_health_bar_frame_svg(),
        };
        let Ok(raster) = pulse_core::svg_skin::rasterize_svg_rect(svg, 600, 36) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    pub fn rasterize_rating_png_bytes(&self, kind_code: u8) -> Vec<u8> {
        let Some(kind) = pulse_core::svg_skin::RatingKind::from_code(kind_code) else {
            return Vec::new();
        };
        let svg = pulse_core::svg_skin::default_rating_svg(kind);
        let Ok(raster) = pulse_core::svg_skin::rasterize_svg_rect(svg, 280, 96) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    pub fn rasterize_default_icon_png_bytes(&self, is_player: bool, is_losing: bool) -> Vec<u8> {
        let svg = if is_player {
            pulse_core::svg_skin::default_player_icon_svg(is_losing)
        } else {
            pulse_core::svg_skin::default_opponent_icon_svg(is_losing)
        };
        let Ok(raster) = pulse_core::svg_skin::rasterize_svg_str(svg, 128) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    pub fn rasterize_note_splash_png_bytes(&self) -> Vec<u8> {
        let svg = pulse_core::svg_skin::default_note_splash_svg();
        let Ok(raster) = pulse_core::svg_skin::rasterize_svg_str(svg, 160) else {
            return Vec::new();
        };
        encode_raster_png(raster.width, raster.height, raster.rgba)
    }

    /// Importa una hoja personalizada de Note Splashes compatible con **Psych Engine**,
    /// **Codename Engine** (`<splashes>`) y **V-Slice** (`notestyles/*.json` + Sparrow/Animate).
    pub fn import_note_splash(
        &mut self,
        image_path: PathBuf,
        atlas_path: PathBuf,
        spritemap_path_opt: Option<PathBuf>,
        config_path_opt: Option<PathBuf>,
    ) -> String {
        if !image_path.is_file() {
            return self.err_response("Archivo de textura de splashes no encontrado");
        }
        if !atlas_path.is_file() {
            return self.err_response("Archivo XML/JSON atlas de splashes no encontrado");
        }
        let atlas_text = match std::fs::read_to_string(&atlas_path) {
            Ok(s) => s,
            Err(e) => return self.err_response(format!("No se pudo leer atlas de splashes: {}", e)),
        };
        let spritemap_text = if let Some(sm_path) = spritemap_path_opt.as_ref().filter(|p| p.is_file()) {
            match std::fs::read_to_string(sm_path) {
                Ok(s) => Some(s),
                Err(e) => return self.err_response(format!("No se pudo leer spritemap1.json: {}", e)),
            }
        } else {
            None
        };
        let config_text = if let Some(cfg_path) = config_path_opt.as_ref().filter(|p| p.is_file()) {
            match std::fs::read_to_string(cfg_path) {
                Ok(s) => Some(s),
                Err(e) => return self.err_response(format!("No se pudo leer config de splashes: {}", e)),
            }
        } else {
            None
        };

        let is_astc = is_astc_path(&image_path);
        if !is_astc && read_sprite_dimensions(&image_path).is_none() {
            return self.err_response("Imagen de Note Splashes inválida o corrupta");
        }
        let sheet = match load_sprite_image(&image_path) {
            Ok(img) => img,
            Err(e) => return self.err_response(format!("Error decodificando hoja de splashes: {}", e)),
        };

        let skin_name = friendly_import_name(&image_path);
        let (mut parsed_cfg, baked_sheet_opt) = match parse_and_build_note_splash_with_sheet(
            &sheet,
            &atlas_text,
            spritemap_text.as_deref(),
            &skin_name,
            config_text.as_deref(),
        ) {
            Ok(res) => res,
            Err(e) => return self.err_response(e),
        };

        let adopted_raw = match self.adopt_permanent_asset(&image_path, "splashes", "note_splashes") {
            Ok(p) => p,
            Err(e) => return self.err_response(e),
        };
        let display_img_path = if let Some(baked_sheet) = baked_sheet_opt.as_ref() {
            let dec_dir = self.project_textures_dir().join("decoded_textures");
            let _ = std::fs::create_dir_all(&dec_dir);
            let out_webp = dec_dir.join("note_splashes_baked.webp");
            if let Err(e) = save_lossless_webp(baked_sheet, &out_webp) {
                let _ = std::fs::remove_file(&adopted_raw);
                return self.err_response(format!("Error guardando splashes Animate WebP: {}", e));
            }
            out_webp
        } else if is_astc {
            let dec_dir = self.project_textures_dir().join("decoded_textures");
            let _ = std::fs::create_dir_all(&dec_dir);
            let out_webp = dec_dir.join("note_splashes.webp");
            if let Err(e) = save_lossless_webp(&sheet, &out_webp) {
                let _ = std::fs::remove_file(&adopted_raw);
                return self.err_response(format!("Error guardando splashes ASTC->WebP: {}", e));
            }
            out_webp
        } else {
            adopted_raw.clone()
        };

        parsed_cfg.raw_image_path = Some(adopted_raw);
        parsed_cfg.image_path = Some(display_img_path);
        parsed_cfg.xml_path = Some(PathBuf::from(friendly_import_name(&atlas_path)));
        parsed_cfg.animate_json_path = spritemap_path_opt
            .as_ref()
            .filter(|p| p.is_file())
            .map(|p| PathBuf::from(friendly_import_name(p)));
        parsed_cfg.config_path = config_path_opt
            .as_ref()
            .filter(|p| p.is_file())
            .map(|p| PathBuf::from(friendly_import_name(p)));

        let old_img = self.project.note_splash.image_path.take();
        let old_raw = self.project.note_splash.raw_image_path.take();
        let variants_count = parsed_cfg.total_variants();
        let frames_count = parsed_cfg.total_frames();
        let format_label = parsed_cfg.format_label.clone();
        let tint_mode = if parsed_cfg.tint_by_lane {
            "tintado por carril"
        } else {
            "color propio"
        };

        self.project.note_splash = parsed_cfg;
        self.remove_managed_asset_if_unreferenced(old_raw.as_deref());
        if old_img.as_deref() != old_raw.as_deref() {
            self.remove_managed_asset_if_unreferenced(old_img.as_deref());
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response(format!(
            "Note Splashes '{}' importados ({} · {} variantes · {} frames · {})",
            skin_name, format_label, variants_count, frames_count, tint_mode
        ))
    }

    /// Ajusta en vivo los parámetros de animación y visibilidad del Note Splash activo.
    #[allow(clippy::too_many_arguments)]
    pub fn update_note_splash_settings(
        &mut self,
        enabled: bool,
        fps: f32,
        scale: f32,
        alpha: f32,
        offset_x: f32,
        offset_y: f32,
        tint_by_lane: bool,
        antialiasing: bool,
    ) -> String {
        let cfg = &mut self.project.note_splash;
        cfg.enabled = enabled;
        if fps.is_finite() {
            let clamped = fps.clamp(4.0, 120.0);
            cfg.fps = clamped;
            for lane_list in &mut cfg.lane_variants {
                for variant in lane_list {
                    variant.fps = clamped;
                }
            }
        }
        if scale.is_finite() {
            cfg.scale = scale.clamp(0.1, 4.0);
        }
        if alpha.is_finite() {
            cfg.alpha = alpha.clamp(0.05, 1.0);
        }
        if offset_x.is_finite() {
            cfg.offset_x = offset_x.clamp(-300.0, 300.0);
        }
        if offset_y.is_finite() {
            cfg.offset_y = offset_y.clamp(-300.0, 300.0);
        }
        cfg.tint_by_lane = tint_by_lane;
        cfg.antialiasing = antialiasing;

        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Ajustes de Note Splashes actualizados")
    }

    /// Restaura los Note Splashes vectoriales integrados de FunkyAnvil eliminando la hoja personalizada.
    pub fn clear_note_splash(&mut self) -> String {
        let old_img = self.project.note_splash.image_path.take();
        let old_raw = self.project.note_splash.raw_image_path.take();
        self.project.note_splash = NoteSplashConfig::bundled_default();
        self.remove_managed_asset_if_unreferenced(old_raw.as_deref());
        if old_img.as_deref() != old_raw.as_deref() {
            self.remove_managed_asset_if_unreferenced(old_img.as_deref());
        }
        self.invalidate_compiled_bundle();
        self.save_active_project_now();
        self.ok_response("Note Splashes vectoriales restaurados")
    }
}

fn encode_raster_png(width: u32, height: u32, rgba: Vec<u8>) -> Vec<u8> {
    let Some(rgba_img) = image::RgbaImage::from_raw(width, height, rgba) else {
        return Vec::new();
    };
    let mut png_bytes = Vec::new();
    if image::DynamicImage::ImageRgba8(rgba_img)
        .write_to(&mut Cursor::new(&mut png_bytes), ImageFormat::Png)
        .is_ok()
    {
        png_bytes
    } else {
        Vec::new()
    }
}
