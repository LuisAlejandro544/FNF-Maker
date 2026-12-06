//! Archivo: engine/crates/pulse_core/src/icon_sheet.rs
//! Propósito: Recortador puro en Rust de hojas de íconos FNF (`.png`/`.webp`/`.astc` + `.xml`
//! Sparrow opcional) para permitir que el usuario importe un `iconGrid.png` o atlas combinado
//! y asigne manualmente cada ícono extraído a `Normal`, `Perdiendo (<20%)` o `Ganando (>80%)`.

use crate::astc_loader::load_sprite_image;
use image::{DynamicImage, GenericImageView, ImageFormat, Rgba, RgbaImage, imageops};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::path::Path;

/// Dimensión máxima de salida (en píxeles) para cada miniatura cuadrada recortada.
const MAX_ICON_OUT_SIDE: u32 = 256;
/// Límite máximo de frames extraídos desde XML para no saturar memoria ni UI con animaciones repetidas.
const MAX_XML_SLICED_ITEMS: usize = 96;
/// Umbral de canal alfa para considerar un píxel visible al recortar bordes transparentes.
const VISIBLE_ALPHA_THRESHOLD: u8 = 8;

/// Un ícono individual recortado de la hoja y guardado como `.png` listo para previsualizar o asignar.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IconSheetSliceItem {
    pub index: usize,
    pub label: String,
    pub width: u32,
    pub height: u32,
    pub file_path: String,
}

/// Resultado JSON devuelto a Kotlin después de analizar y recortar una hoja de íconos.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IconSheetSliceResult {
    pub ok: bool,
    pub message: String,
    pub sheet_width: u32,
    pub sheet_height: u32,
    pub detected_cols: usize,
    pub detected_rows: usize,
    pub used_xml: bool,
    pub items: Vec<IconSheetSliceItem>,
}

/// Extrae todos los íconos visibles de una hoja `.png`/`.webp`/`.astc` (con `.xml` Sparrow opcional
/// o rejilla automática / manual `cols x rows`) y guarda cada miniatura recortada en `out_dir`.
pub fn slice_icon_sheet_to_dir(
    image_path: &Path,
    xml_path_opt: Option<&Path>,
    manual_cols: Option<usize>,
    manual_rows: Option<usize>,
    out_dir: &Path,
) -> Result<IconSheetSliceResult, String> {
    if !image_path.is_file() {
        return Err(format!(
            "No se encontró la hoja de íconos en '{}'",
            image_path.display()
        ));
    }
    let sheet_img = load_sprite_image(image_path)?;
    let sheet_rgba = sheet_img.to_rgba8();
    let sheet_w = sheet_rgba.width().max(1);
    let sheet_h = sheet_rgba.height().max(1);

    std::fs::create_dir_all(out_dir)
        .map_err(|e| format!("No se pudo crear carpeta temporal para íconos: {}", e))?;

    let xml_text_opt = match xml_path_opt {
        Some(p) if p.is_file() => {
            let raw = std::fs::read_to_string(p)
                .map_err(|e| format!("Error leyendo XML '{}': {}", p.display(), e))?;
            if raw.trim().is_empty() {
                None
            } else {
                Some(raw)
            }
        }
        _ => None,
    };

    if let Some(xml_raw) = xml_text_opt.as_deref() {
        let mut res = slice_with_sparrow_xml(&sheet_rgba, sheet_w, sheet_h, xml_raw, out_dir)?;
        if !res.items.is_empty() {
            return Ok(res);
        }
        // Si el XML no produjo regiones visibles, intenta recorte por cuadrícula.
        res.message = "El XML no contenía frames visibles; se usó detección de rejilla.".to_string();
    }

    slice_by_grid_or_gutters(
        &sheet_rgba,
        sheet_w,
        sheet_h,
        manual_cols.filter(|&c| c > 0),
        manual_rows.filter(|&r| r > 0),
        out_dir,
    )
}

#[derive(Debug, Clone)]
struct RawSubTextureRect {
    name: String,
    x: u32,
    y: u32,
    width: u32,
    height: u32,
    frame_x: i32,
    frame_y: i32,
    frame_width: u32,
    frame_height: u32,
    rotated: bool,
}

fn slice_with_sparrow_xml(
    sheet: &RgbaImage,
    sheet_w: u32,
    sheet_h: u32,
    xml_raw: &str,
    out_dir: &Path,
) -> Result<IconSheetSliceResult, String> {
    let doc = roxmltree::Document::parse(xml_raw)
        .map_err(|e| format!("XML de hoja de íconos inválido: {}", e))?;
    let root = doc.root_element();

    let mut parsed_nodes: Vec<RawSubTextureRect> = Vec::new();
    for node in root.descendants().filter(|n| {
        n.is_element()
            && matches!(
                n.tag_name().name(),
                "SubTexture" | "SPRITE" | "sprite" | "Sprite"
            )
    }) {
        let Some(name) = node
            .attribute("name")
            .map(str::trim)
            .filter(|s| !s.is_empty())
        else {
            continue;
        };
        let x = parse_u32_attr(node.attribute("x"));
        let y = parse_u32_attr(node.attribute("y"));
        let width = parse_u32_attr(node.attribute("width").or_else(|| node.attribute("w"))).max(1);
        let height = parse_u32_attr(node.attribute("height").or_else(|| node.attribute("h"))).max(1);
        let frame_x = parse_i32_attr(node.attribute("frameX"));
        let frame_y = parse_i32_attr(node.attribute("frameY"));
        let rotated = node
            .attribute("rotated")
            .map(|r| r.eq_ignore_ascii_case("true") || r.trim() == "1")
            .unwrap_or(false);
        let vis_w = if rotated { height } else { width };
        let vis_h = if rotated { width } else { height };
        let frame_width = parse_u32_attr(node.attribute("frameWidth")).max(vis_w);
        let frame_height = parse_u32_attr(node.attribute("frameHeight")).max(vis_h);

        parsed_nodes.push(RawSubTextureRect {
            name: name.to_string(),
            x,
            y,
            width,
            height,
            frame_x,
            frame_y,
            frame_width,
            frame_height,
            rotated,
        });
    }

    // Si un XML trae muchos frames animados (ej. 120 frames de animaciones repetidas), priorizamos el
    // primer frame único por prefijo + índice modesto para mantener el selector ágil en móvil.
    let deduplicated: Vec<RawSubTextureRect> = if parsed_nodes.len() > 64 {
        let mut seen_prefixes: HashSet<String> = HashSet::new();
        let mut compact = Vec::new();
        for item in &parsed_nodes {
            let prefix = strip_trailing_digits(&item.name);
            if seen_prefixes.insert(prefix) {
                compact.push(item.clone());
            }
            if compact.len() >= MAX_XML_SLICED_ITEMS {
                break;
            }
        }
        if compact.is_empty() {
            parsed_nodes
                .into_iter()
                .take(MAX_XML_SLICED_ITEMS)
                .collect()
        } else {
            compact
        }
    } else {
        parsed_nodes
    };

    let mut items: Vec<IconSheetSliceItem> = Vec::new();
    for st in deduplicated {
        if st.x >= sheet_w || st.y >= sheet_h {
            continue;
        }
        let crop_w = st.width.min(sheet_w - st.x);
        let crop_h = st.height.min(sheet_h - st.y);
        if crop_w == 0 || crop_h == 0 {
            continue;
        }

        let cropped = imageops::crop_imm(sheet, st.x, st.y, crop_w, crop_h).to_image();
        let unrotated = if st.rotated {
            imageops::rotate270(&cropped)
        } else {
            cropped
        };

        let composed = if st.frame_x != 0
            || st.frame_y != 0
            || st.frame_width > unrotated.width()
            || st.frame_height > unrotated.height()
        {
            let cw = st.frame_width.max(unrotated.width()).min(2048);
            let ch = st.frame_height.max(unrotated.height()).min(2048);
            let mut canvas = RgbaImage::new(cw, ch);
            let dx = (-st.frame_x).max(0) as i64;
            let dy = (-st.frame_y).max(0) as i64;
            imageops::overlay(&mut canvas, &unrotated, dx, dy);
            canvas
        } else {
            unrotated
        };

        let Some(final_icon) = trim_and_center_square_icon(&composed) else {
            continue;
        };

        let idx = items.len();
        let out_file = out_dir.join(format!("icon_slice_{:03}.png", idx));
        save_slice_png(&final_icon, &out_file)?;
        items.push(IconSheetSliceItem {
            index: idx,
            label: st.name,
            width: final_icon.width(),
            height: final_icon.height(),
            file_path: out_file.to_string_lossy().to_string(),
        });
    }

    let count = items.len();
    Ok(IconSheetSliceResult {
        ok: count > 0,
        message: if count > 0 {
            format!("Se extrajeron {} íconos desde el XML Sparrow.", count)
        } else {
            "No se encontraron íconos visibles dentro del XML Sparrow.".to_string()
        },
        sheet_width: sheet_w,
        sheet_height: sheet_h,
        detected_cols: count.min(4).max(1),
        detected_rows: count.div_ceil(4).max(1),
        used_xml: true,
        items,
    })
}

fn slice_by_grid_or_gutters(
    sheet: &RgbaImage,
    sheet_w: u32,
    sheet_h: u32,
    manual_cols: Option<usize>,
    manual_rows: Option<usize>,
    out_dir: &Path,
) -> Result<IconSheetSliceResult, String> {
    if let (Some(cols), Some(rows)) = (manual_cols, manual_rows) {
        return slice_uniform_grid(sheet, sheet_w, sheet_h, cols, rows, out_dir, "rejilla manual");
    }

    // 1. Tira horizontal estándar (ej. 300x150 -> 2x1, 450x150 -> 3x1)
    let ratio = (sheet_w as f32) / (sheet_h.max(1) as f32);
    if manual_cols.is_none() && manual_rows.is_none() {
        if ratio >= 2.75 && ratio <= 3.35 && sheet_w % 3 == 0 {
            return slice_uniform_grid(sheet, sheet_w, sheet_h, 3, 1, out_dir, "tira triple 3x1");
        }
        if ratio >= 1.85 && ratio <= 2.35 && sheet_w % 2 == 0 {
            return slice_uniform_grid(sheet, sheet_w, sheet_h, 2, 1, out_dir, "tira doble 2x1");
        }
    }

    // Si solo especificó columnas o filas, deduce la otra dimensión usando celdas cuadradas/uniformes
    if let Some(cols) = manual_cols {
        let cell_w = (sheet_w as f32) / (cols.max(1) as f32);
        let rows = ((sheet_h as f32) / cell_w.max(1.0)).round().max(1.0) as usize;
        return slice_uniform_grid(sheet, sheet_w, sheet_h, cols, rows, out_dir, "rejilla por columnas");
    }
    if let Some(rows) = manual_rows {
        let cell_h = (sheet_h as f32) / (rows.max(1) as f32);
        let cols = ((sheet_w as f32) / cell_h.max(1.0)).round().max(1.0) as usize;
        return slice_uniform_grid(sheet, sheet_w, sheet_h, cols, rows, out_dir, "rejilla por filas");
    }

    // 2. Tamaños estándar de celda cuadrada en FNF / Psych / Codename (`iconGrid.png`): 150, 128, 160, 256, 200
    for cell in [150u32, 128, 160, 256, 200, 100] {
        if sheet_w >= cell && sheet_h >= cell && sheet_w % cell == 0 && sheet_h % cell == 0 {
            let cols = (sheet_w / cell) as usize;
            let rows = (sheet_h / cell) as usize;
            if cols * rows >= 2 && cols <= 24 && rows <= 24 {
                return slice_uniform_grid(
                    sheet,
                    sheet_w,
                    sheet_h,
                    cols,
                    rows,
                    out_dir,
                    &format!("rejilla estándar {}x{}px", cell, cell),
                );
            }
        }
    }

    // 3. Detección automática por franjas transparentes (gutters alfa <= 8)
    let x_spans = find_opaque_spans_x(sheet, sheet_w, sheet_h);
    let y_spans = find_opaque_spans_y(sheet, sheet_w, sheet_h);
    if !x_spans.is_empty() && !y_spans.is_empty() && (x_spans.len() * y_spans.len()) >= 2 {
        let mut items = Vec::new();
        for (row_idx, &(y0, y1)) in y_spans.iter().enumerate() {
            for (col_idx, &(x0, x1)) in x_spans.iter().enumerate() {
                let cw = x1.saturating_sub(x0);
                let ch = y1.saturating_sub(y0);
                if cw < 4 || ch < 4 {
                    continue;
                }
                let cell_img = imageops::crop_imm(sheet, x0, y0, cw, ch).to_image();
                let Some(final_icon) = trim_and_center_square_icon(&cell_img) else {
                    continue;
                };
                let idx = items.len();
                let out_file = out_dir.join(format!("icon_slice_{:03}.png", idx));
                save_slice_png(&final_icon, &out_file)?;
                items.push(IconSheetSliceItem {
                    index: idx,
                    label: format!("Ícono {} (F{}, C{})", idx + 1, row_idx + 1, col_idx + 1),
                    width: final_icon.width(),
                    height: final_icon.height(),
                    file_path: out_file.to_string_lossy().to_string(),
                });
            }
        }
        if !items.is_empty() {
            let cols = x_spans.len();
            let rows = y_spans.len();
            let count = items.len();
            return Ok(IconSheetSliceResult {
                ok: true,
                message: format!(
                    "Se detectaron {} íconos por separación transparente ({}x{}).",
                    count, cols, rows
                ),
                sheet_width: sheet_w,
                sheet_height: sheet_h,
                detected_cols: cols,
                detected_rows: rows,
                used_xml: false,
                items,
            });
        }
    }

    // 4. Respaldo para hojas cuadradas 2x2 cuando los íconos se tocan entre sí
    let fallback_cols = if ratio >= 1.5 {
        ((ratio * 2.0).round() as usize).clamp(2, 8)
    } else if sheet_w >= 256 && sheet_h >= 256 && (ratio - 1.0).abs() < 0.2 {
        2
    } else {
        1
    };
    let fallback_rows = if sheet_h >= 256 && fallback_cols == 2 && (ratio - 1.0).abs() < 0.2 {
        2
    } else if ratio < 0.7 {
        2
    } else {
        1
    };

    slice_uniform_grid(
        sheet,
        sheet_w,
        sheet_h,
        fallback_cols,
        fallback_rows,
        out_dir,
        "rejilla automática",
    )
}

fn slice_uniform_grid(
    sheet: &RgbaImage,
    sheet_w: u32,
    sheet_h: u32,
    cols: usize,
    rows: usize,
    out_dir: &Path,
    reason_label: &str,
) -> Result<IconSheetSliceResult, String> {
    let safe_cols = cols.clamp(1, 32) as u32;
    let safe_rows = rows.clamp(1, 32) as u32;
    let mut items = Vec::new();

    for r in 0..safe_rows {
        let y0 = (r * sheet_h) / safe_rows;
        let y1 = ((r + 1) * sheet_h) / safe_rows;
        let ch = y1.saturating_sub(y0);
        if ch == 0 {
            continue;
        }
        for c in 0..safe_cols {
            let x0 = (c * sheet_w) / safe_cols;
            let x1 = ((c + 1) * sheet_w) / safe_cols;
            let cw = x1.saturating_sub(x0);
            if cw == 0 {
                continue;
            }
            let cell_img = imageops::crop_imm(sheet, x0, y0, cw, ch).to_image();
            let Some(final_icon) = trim_and_center_square_icon(&cell_img) else {
                continue;
            };
            let idx = items.len();
            let out_file = out_dir.join(format!("icon_slice_{:03}.png", idx));
            save_slice_png(&final_icon, &out_file)?;
            items.push(IconSheetSliceItem {
                index: idx,
                label: format!("Ícono {} (F{}, C{})", idx + 1, r + 1, c + 1),
                width: final_icon.width(),
                height: final_icon.height(),
                file_path: out_file.to_string_lossy().to_string(),
            });
        }
    }

    let count = items.len();
    Ok(IconSheetSliceResult {
        ok: count > 0,
        message: if count > 0 {
            format!(
                "Se recortaron {} íconos ({}x{}, {}).",
                count, safe_cols, safe_rows, reason_label
            )
        } else {
            "La hoja seleccionada no contiene íconos visibles.".to_string()
        },
        sheet_width: sheet_w,
        sheet_height: sheet_h,
        detected_cols: safe_cols as usize,
        detected_rows: safe_rows as usize,
        used_xml: false,
        items,
    })
}

fn find_opaque_spans_x(img: &RgbaImage, w: u32, h: u32) -> Vec<(u32, u32)> {
    let mut col_opaque = vec![false; w as usize];
    for x in 0..w {
        let mut has_px = false;
        for y in 0..h {
            if img.get_pixel(x, y).0[3] > VISIBLE_ALPHA_THRESHOLD {
                has_px = true;
                break;
            }
        }
        col_opaque[x as usize] = has_px;
    }
    collect_contiguous_spans(&col_opaque, 4)
}

fn find_opaque_spans_y(img: &RgbaImage, w: u32, h: u32) -> Vec<(u32, u32)> {
    let mut row_opaque = vec![false; h as usize];
    for y in 0..h {
        let mut has_px = false;
        for x in 0..w {
            if img.get_pixel(x, y).0[3] > VISIBLE_ALPHA_THRESHOLD {
                has_px = true;
                break;
            }
        }
        row_opaque[y as usize] = has_px;
    }
    collect_contiguous_spans(&row_opaque, 4)
}

fn collect_contiguous_spans(flags: &[bool], min_span_px: u32) -> Vec<(u32, u32)> {
    // Tolera huecos de 1px dentro de un mismo sprite, pero divide cuando hay >= 2px vacíos.
    let mut spans: Vec<(u32, u32)> = Vec::new();
    let mut cur_start: Option<u32> = None;
    let mut empty_run: u32 = 0;

    for (i, &opaque) in flags.iter().enumerate() {
        let idx = i as u32;
        if opaque {
            if cur_start.is_none() {
                cur_start = Some(idx);
            }
            empty_run = 0;
        } else if let Some(start) = cur_start {
            empty_run += 1;
            if empty_run >= 2 {
                let end = idx + 1 - empty_run;
                if end > start && (end - start) >= min_span_px {
                    spans.push((start, end));
                }
                cur_start = None;
                empty_run = 0;
            }
        }
    }
    if let Some(start) = cur_start {
        let end = (flags.len() as u32).saturating_sub(empty_run);
        if end > start && (end - start) >= min_span_px {
            spans.push((start, end));
        }
    }
    spans
}

/// Recorta bordes transparentes, agrega un margen de respiro (~6%), centra en lienzo cuadrado
/// y limita la dimensión máxima a `256px` para mantener íconos nítidos en HUD y UI.
fn trim_and_center_square_icon(img: &RgbaImage) -> Option<RgbaImage> {
    let w = img.width();
    let h = img.height();
    let mut min_x = w;
    let mut min_y = h;
    let mut max_x = 0u32;
    let mut max_y = 0u32;
    let mut any_visible = false;

    for y in 0..h {
        for x in 0..w {
            if img.get_pixel(x, y).0[3] > VISIBLE_ALPHA_THRESHOLD {
                any_visible = true;
                min_x = min_x.min(x);
                min_y = min_y.min(y);
                max_x = max_x.max(x + 1);
                max_y = max_y.max(y + 1);
            }
        }
    }

    if !any_visible || max_x <= min_x || max_y <= min_y {
        return None;
    }

    let trim_w = max_x - min_x;
    let trim_h = max_y - min_y;
    let cropped = imageops::crop_imm(img, min_x, min_y, trim_w, trim_h).to_image();

    let pad = ((trim_w.max(trim_h) as f32) * 0.06).round().clamp(2.0, 12.0) as u32;
    let side = (trim_w.max(trim_h) + pad * 2).max(16);
    let mut square = RgbaImage::from_pixel(side, side, Rgba([0, 0, 0, 0]));
    let off_x = ((side - trim_w) / 2) as i64;
    let off_y = ((side - trim_h) / 2) as i64;
    imageops::overlay(&mut square, &cropped, off_x, off_y);

    if side > MAX_ICON_OUT_SIDE {
        let resized = DynamicImage::ImageRgba8(square).resize_exact(
            MAX_ICON_OUT_SIDE,
            MAX_ICON_OUT_SIDE,
            imageops::FilterType::Lanczos3,
        );
        Some(resized.to_rgba8())
    } else {
        Some(square)
    }
}

fn save_slice_png(img: &RgbaImage, path: &Path) -> Result<(), String> {
    img.save_with_format(path, ImageFormat::Png)
        .map_err(|e| format!("Error guardando recorte PNG '{}': {}", path.display(), e))
}

fn parse_u32_attr(raw: Option<&str>) -> u32 {
    raw.and_then(|s| s.trim().parse::<f32>().ok())
        .map(|v| v.max(0.0).round() as u32)
        .unwrap_or(0)
}

fn parse_i32_attr(raw: Option<&str>) -> i32 {
    raw.and_then(|s| s.trim().parse::<f32>().ok())
        .map(|v| v.round() as i32)
        .unwrap_or(0)
}

fn strip_trailing_digits(name: &str) -> String {
    let trimmed = name.trim();
    let bytes = trimmed.as_bytes();
    let mut end = bytes.len();
    while end > 0 && bytes[end - 1].is_ascii_digit() {
        end -= 1;
    }
    let res = trimmed[..end].trim();
    if res.is_empty() {
        trimmed.to_string()
    } else {
        res.to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn unique_tmp_dir(name: &str) -> std::path::PathBuf {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(1);
        std::env::temp_dir().join(format!("funkyanvil_iconsheet_{}_{}", name, nanos))
    }

    fn paint_circle(img: &mut RgbaImage, cx: i32, cy: i32, r: i32, color: Rgba<u8>) {
        let r2 = r * r;
        for y in (cy - r)..=(cy + r) {
            for x in (cx - r)..=(cx + r) {
                if x >= 0
                    && y >= 0
                    && (x as u32) < img.width()
                    && (y as u32) < img.height()
                    && (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r2
                {
                    img.put_pixel(x as u32, y as u32, color);
                }
            }
        }
    }

    #[test]
    fn slices_2x2_icon_grid_png_and_drops_blank_cells() {
        let dir = unique_tmp_dir("grid2x2");
        let _ = std::fs::create_dir_all(&dir);
        let sheet_path = dir.join("iconGrid.png");

        // 300x300 estándar (4 celdas de 150x150, 3 ocupadas y 1 vacía)
        let mut sheet = RgbaImage::new(300, 300);
        paint_circle(&mut sheet, 75, 75, 45, Rgba([255, 220, 40, 255]));
        paint_circle(&mut sheet, 225, 75, 45, Rgba([220, 40, 60, 255]));
        paint_circle(&mut sheet, 75, 225, 45, Rgba([40, 200, 120, 255]));
        sheet.save(&sheet_path).unwrap();

        let out_dir = dir.join("out");
        let res = slice_icon_sheet_to_dir(&sheet_path, None, None, None, &out_dir).unwrap();
        assert!(res.ok);
        assert_eq!(res.detected_cols, 2);
        assert_eq!(res.detected_rows, 2);
        assert_eq!(res.items.len(), 3);
        for item in &res.items {
            assert!(Path::new(&item.file_path).is_file());
            assert_eq!(item.width, item.height);
        }

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn slices_sparrow_xml_icon_sheet_with_rotated_subtextures() {
        let dir = unique_tmp_dir("xml");
        let _ = std::fs::create_dir_all(&dir);
        let sheet_path = dir.join("icons_anim.png");
        let xml_path = dir.join("icons_anim.xml");

        let mut sheet = RgbaImage::new(256, 128);
        paint_circle(&mut sheet, 50, 50, 30, Rgba([80, 180, 255, 255]));
        paint_circle(&mut sheet, 180, 50, 30, Rgba([255, 90, 90, 255]));
        sheet.save(&sheet_path).unwrap();

        let xml = r#"
        <TextureAtlas imagePath="icons_anim.png">
            <SubTexture name="bf_normal0000" x="10" y="10" width="80" height="80"/>
            <SubTexture name="bf_losing0000" x="140" y="10" width="80" height="80" rotated="true"/>
            <SubTexture name="empty_slot0000" x="0" y="95" width="20" height="20"/>
        </TextureAtlas>"#;
        std::fs::write(&xml_path, xml).unwrap();

        let out_dir = dir.join("out");
        let res = slice_icon_sheet_to_dir(&sheet_path, Some(&xml_path), None, None, &out_dir).unwrap();
        assert!(res.ok);
        assert!(res.used_xml);
        assert_eq!(res.items.len(), 2);
        assert_eq!(res.items[0].label, "bf_normal0000");
        assert_eq!(res.items[1].label, "bf_losing0000");

        let _ = std::fs::remove_dir_all(&dir);
    }
}
