//! Archivo: engine/crates/pulse_android/src/session/gameplay_ops/simulation/timeline_ram.rs
//! Propósito: Gestión anticipada de RAM durante el gameplay:
//! - Precarga lookahead (4 segundos antes) de sprites ocultos referenciados por eventos futuros.
//! - Ejecución de la línea temporal precomputada en caliente (`timeline_preload_queue` y
//!   `timeline_retire_queue`) para cargar texturas a tiempo y retirar sprites no reutilizados.

use crate::session::GameplayRuntimeState;
use crate::session::gameplay_ops::request_video_preload_clip;
use pulse_core::StageEntity;
use pulse_core::chart::ChartEvent;
use pulse_core::project::ProjectVideosConfig;

const PRELOAD_LOOKAHEAD_MS: f64 = 4000.0;

fn is_play_video_event_name(name: &str) -> bool {
    matches!(
        name.trim().to_ascii_lowercase().as_str(),
        "play video" | "playvideo" | "play mp4" | "video"
    )
}

fn collect_preload_targets_from_event(
    ev: &ChartEvent,
    entities: &[StageEntity],
    out: &mut Vec<String>,
) {
    let lower_name = ev.name.trim().to_ascii_lowercase();
    if lower_name == "preload sprite" {
        for id in ev.value1.split(',').map(|s| s.trim()).filter(|s| !s.is_empty()) {
            out.push(id.to_string());
        }
        return;
    }
    if lower_name == "stage swap" || lower_name == "swap stage" || lower_name == "change character" {
        for part in ev.value1.split(';').chain(ev.value2.split(';')) {
            if let Some((k, v)) = part.trim().split_once('=') {
                let key = k.trim().to_ascii_lowercase();
                if matches!(
                    key.as_str(),
                    "show" | "mostrar" | "player" | "jugador" | "opp" | "opponent" | "enemigo" | "rival"
                ) {
                    for id in v.split(',').map(|s| s.trim()).filter(|s| !s.is_empty()) {
                        out.push(id.to_string());
                    }
                }
            }
        }
        return;
    }
    if is_play_video_event_name(&ev.name) || lower_name == "stop video" || lower_name == "stopvideo" {
        return;
    }
    // Eventos genéricos: precarga entidades ocultas mencionadas en los parámetros
    for ent in entities {
        if (!ent.visible || ent.opacity <= 0.005)
            && (ev.value1.contains(&ent.id) || ev.value2.contains(&ent.id))
        {
            out.push(ent.id.clone());
        }
    }
}

/// Selecciona el primer evento futuro `"Play Video"` dentro de la ventana lookahead de 4 segundos
/// que no corresponda al clip que ya está reproduciéndose actualmente. Así, dos clips distintos
/// dentro de 4 segundos no se pisan entre sí: primero se precarga el más próximo y, en cuanto se
/// dispara, el siguiente frame precarga el segundo clip.
pub(in crate::session::gameplay_ops) fn find_next_upcoming_video_preload_clip<'a>(
    events: &[ChartEvent],
    next_event_idx: usize,
    videos: &'a ProjectVideosConfig,
    song_pos_ms: f64,
    active_video: bool,
    active_clip_id: &str,
) -> Option<&'a pulse_core::project::ProjectVideoClip> {
    let horizon_ms = song_pos_ms + PRELOAD_LOOKAHEAD_MS;
    for ev in events.get(next_event_idx..).unwrap_or(&[]) {
        if ev.time_ms > horizon_ms {
            break;
        }
        if !is_play_video_event_name(&ev.name) {
            continue;
        }
        let Some(clip) = videos.find_clip(&ev.value1) else {
            continue;
        };
        if active_video && clip.id.eq_ignore_ascii_case(active_clip_id) {
            continue;
        }
        if clip.file_path.as_ref().is_some_and(|p| p.is_file()) {
            return Some(clip);
        }
    }
    None
}

/// Avanza la precarga anticipada por eventos (sprites y videos `.mp4`) y la cola temporal compilada.
pub(in crate::session::gameplay_ops) fn advance_timeline_preload_and_retire(
    session: &mut GameplayRuntimeState,
    events: &[ChartEvent],
    videos: &ProjectVideosConfig,
    song_pos_ms: f64,
    duration_ms: f64,
) {
    // Precarga anticipada (4 segundos antes) de sprites ocultos por eventos futuros
    let mut preload_ids_buf: Vec<String> = Vec::new();
    while session.next_preload_event_idx < events.len() {
        let ev = &events[session.next_preload_event_idx];
        if ev.time_ms > song_pos_ms + PRELOAD_LOOKAHEAD_MS {
            break;
        }
        preload_ids_buf.clear();
        collect_preload_targets_from_event(
            ev,
            &session.bundle.active_entities,
            &mut preload_ids_buf,
        );
        for id in preload_ids_buf.drain(..) {
            session.retired_entities.remove(&id);
            session.preload_requested_entities.insert(id);
        }
        session.next_preload_event_idx += 1;
    }

    // Precarga ordenada de un único clip `.mp4` próximo a ejecutarse dentro de los siguientes 4 segundos
    let upcoming_clip = find_next_upcoming_video_preload_clip(
        events,
        session.next_event_idx,
        videos,
        song_pos_ms,
        session.video_active,
        &session.video_clip_id,
    );
    if let Some(clip) = upcoming_clip {
        request_video_preload_clip(session, clip);
    } else if !session.outro_video_played
        && !session.video_active
        && duration_ms > 0.0
        && song_pos_ms + PRELOAD_LOOKAHEAD_MS >= duration_ms
        && videos.outro.has_playable_file()
    {
        if let Some(outro_path) = videos.outro.file_path.as_ref() {
            let path_str = outro_path.to_string_lossy().into_owned();
            if session.preload_video_id != "__outro__" || session.preload_video_path != path_str {
                session.preload_video_id = "__outro__".to_string();
                session.preload_video_path = path_str;
                session.preload_video_nonce = session.preload_video_nonce.wrapping_add(1).max(1);
                session.video_revision = session.video_revision.wrapping_add(1);
            }
        }
    }

    // Plan temporal precomputado por el compilador en caliente: precarga temprana y retiro seguro
    let timeline_clock_ms = song_pos_ms.max(0.0);
    while session.next_timeline_preload_idx < session.timeline_preload_queue.len() {
        let preload_at_ms = session.timeline_preload_queue[session.next_timeline_preload_idx].0;
        if preload_at_ms > timeline_clock_ms {
            break;
        }
        let id = session.timeline_preload_queue[session.next_timeline_preload_idx]
            .1
            .clone();
        session.retired_entities.remove(&id);
        session.preload_requested_entities.insert(id);
        session.next_timeline_preload_idx += 1;
    }
    while session.next_scene_preload_idx < session.scene_preload_queue.len() {
        let (preload_at_ms, sc_idx) = session.scene_preload_queue[session.next_scene_preload_idx];
        if preload_at_ms > timeline_clock_ms {
            break;
        }
        if sc_idx != session.active_scene_index
            && session.requested_preload_scene_indices.insert(sc_idx)
        {
            session.pending_preload_scene_queue.push_back(sc_idx);
        }
        session.next_scene_preload_idx += 1;
    }
    while session.next_timeline_retire_idx < session.timeline_retire_queue.len() {
        let retire_after_ms = session.timeline_retire_queue[session.next_timeline_retire_idx].0;
        if retire_after_ms > song_pos_ms {
            break;
        }
        let id = session.timeline_retire_queue[session.next_timeline_retire_idx]
            .1
            .clone();
        if !session.reused_later_entities.contains(&id) {
            let is_still_hidden = session
                .bundle
                .active_entities
                .iter()
                .find(|e| e.id == id)
                .map(|e| !e.visible || e.opacity <= 0.005)
                .unwrap_or(true);
            if is_still_hidden {
                if let Some(ent) = session
                    .bundle
                    .active_entities
                    .iter_mut()
                    .find(|e| e.id == id)
                {
                    ent.visible = false;
                }
                session.preload_requested_entities.remove(&id);
                session.retired_entities.insert(id);
            }
        }
        session.next_timeline_retire_idx += 1;
    }
}
