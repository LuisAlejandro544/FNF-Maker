/**
 * Archivo: sdk/ts/src/engine-tools.ts
 * Propósito: Herramientas modulares en TypeScript para validar y serializar
 * `chart.json` completo, calcular el estado de cuenta regresiva BPM ("2, 1, ¡YA!"),
 * inspeccionar cabeceras `.astc`, detectar formatos `.json` de spritesheets/Animate,
 * probar el algoritmo de auto-armado Sparrow y validar audio/hot-compile.
 */

export type NoteDirection = 'left' | 'down' | 'up' | 'right';
export type EntityRole = 'background' | 'player' | 'opponent' | 'decoration';

export type SpriteJsonFormat =
  | 'texture_packer_hash'
  | 'texture_packer_array'
  | 'animate_spritemap'
  | 'animate_animation';

export interface ChartEventSpec {
  timeMs: number;
  name: string;
  value1: string;
  value2: string;
}

export interface ChartSectionSpec {
  mustHitSection: boolean;
  sectionBeats: number;
  bpm: number;
  changeBpm: boolean;
  altAnim: boolean;
  gfSection: boolean;
  cameraSlot?: number | null;
}

export interface ParsedChartNote {
  timeMs: number;
  direction: NoteDirection;
  isPlayer: boolean;
  sustainMs: number;
}

export interface ChartIntroUiConfig {
  startBlackout: boolean;
  blackoutAlpha: number;
  hideHud: boolean;
  hideArrows: boolean;
  revealOnSongStart: boolean;
  revealDelayMs: number;
  fadeSec: number;
}

export interface ParsedChart {
  title: string;
  bpm: number;
  speed: number;
  needsVoices: boolean;
  player1: string;
  player2: string;
  gfVersion: string;
  stage: string;
  arrowSkin: string;
  splashSkin: string;
  validScore: boolean;
  introUi?: ChartIntroUiConfig;
  events: ChartEventSpec[];
  sections: ChartSectionSpec[];
  notes: ParsedChartNote[];
}

export interface CountdownState {
  active: boolean;
  stage: number;
  label: '' | '2' | '1' | '¡YA!';
  progress: number;
  beatMs: number;
}

export interface AstcHeaderInfo {
  blockDimX: number;
  blockDimY: number;
  blockDimZ: number;
  width: number;
  height: number;
  depth: number;
  expectedPayloadBytes: number;
  totalExpectedBytes: number;
}

export interface SparrowBindings {
  idle?: string;
  left?: string;
  down?: string;
  up?: string;
  right?: string;
  missLeft?: string;
  missDown?: string;
  missUp?: string;
  missRight?: string;
}

export interface StageEntitySpec {
  id: string;
  role: EntityRole;
  x: number;
  y: number;
  width: number;
  height: number;
  scale: number;
  opacity: number;
  visible: boolean;
  zIndex: number;
}

const DIRECTIONS: NoteDirection[] = ['left', 'down', 'up', 'right'];

function unwrapChartContainer(root: Record<string, unknown>): Record<string, unknown> {
  let curr: Record<string, unknown> = root;
  for (let i = 0; i < 4; i++) {
    if (curr.notes !== undefined || curr.sections !== undefined || curr.strumLines !== undefined) {
      break;
    }
    const candidate =
      (curr.song && typeof curr.song === 'object' && !Array.isArray(curr.song)
        ? (curr.song as Record<string, unknown>)
        : null) ??
      (curr.chart && typeof curr.chart === 'object' && !Array.isArray(curr.chart)
        ? (curr.chart as Record<string, unknown>)
        : null) ??
      (curr.data && typeof curr.data === 'object' && !Array.isArray(curr.data)
        ? (curr.data as Record<string, unknown>)
        : null);
    if (!candidate) break;
    curr = candidate;
  }
  return curr;
}

function asFiniteNumber(val: unknown): number | null {
  if (typeof val === 'number' && Number.isFinite(val)) return val;
  if (typeof val === 'string' && val.trim().length > 0) {
    const n = Number(val.trim());
    if (Number.isFinite(n)) return n;
  }
  return null;
}

function firstValidNumber(candidates: unknown[], minExclusive: number): number | null {
  for (const c of candidates) {
    const n = asFiniteNumber(c);
    if (n !== null && n > minExclusive) return n;
  }
  return null;
}

function firstNonEmptyString(candidates: unknown[]): string | null {
  for (const c of candidates) {
    if (typeof c === 'string' && c.trim().length > 0) return c.trim();
  }
  return null;
}

function extractScrollSpeed(obj: Record<string, unknown>): number | null {
  for (const key of ['speed', 'scrollSpeed']) {
    const val = obj[key];
    const direct = asFiniteNumber(val);
    if (direct !== null && direct > 0.1) return direct;
    if (val && typeof val === 'object' && !Array.isArray(val)) {
      const map = val as Record<string, unknown>;
      for (const diff of ['hard', 'normal', 'easy', 'erect', 'nightmare']) {
        const n = asFiniteNumber(map[diff]);
        if (n !== null && n > 0.1) return n;
      }
      for (const anyVal of Object.values(map)) {
        const n = asFiniteNumber(anyVal);
        if (n !== null && n > 0.1) return n;
      }
    }
  }
  return null;
}

function pickVSliceDifficultyArray(notesMap: Record<string, unknown>): unknown[] | null {
  for (const diff of ['hard', 'normal', 'easy', 'erect', 'nightmare']) {
    const arr = notesMap[diff];
    if (Array.isArray(arr) && arr.length > 0) return arr;
  }
  for (const val of Object.values(notesMap)) {
    if (Array.isArray(val) && val.length > 0) return val;
  }
  for (const val of Object.values(notesMap)) {
    if (Array.isArray(val)) return val;
  }
  return null;
}

function buildSyntheticSections(
  bpm: number,
  notes: ParsedChartNote[],
  events: ChartEventSpec[],
): ChartSectionSpec[] {
  const safeBpm = Math.max(40, bpm);
  const secMs = ((60000 / safeBpm) / 4) * 16;
  let maxMs = secMs * 4;
  for (const n of notes) maxMs = Math.max(maxMs, n.timeMs + n.sustainMs);
  for (const ev of events) maxMs = Math.max(maxMs, ev.timeMs);
  const totalSecs = Math.min(2000, Math.max(4, Math.ceil(maxMs / secMs)));
  const out: ChartSectionSpec[] = [];
  for (let idx = 0; idx < totalSecs; idx++) {
    const startMs = idx * secMs;
    const endMs = startMs + secMs;
    let pCount = 0;
    let oCount = 0;
    for (const n of notes) {
      if (n.timeMs >= startMs - 1 && n.timeMs < endMs - 1) {
        if (n.isPlayer) pCount++;
        else oCount++;
      }
    }
    const mustHit = pCount === 0 && oCount === 0 ? true : pCount >= oCount;
    out.push({
      mustHitSection: mustHit,
      sectionBeats: 4,
      bpm: safeBpm,
      changeBpm: false,
      altAnim: false,
      gfSection: false,
    });
  }
  return out;
}

function asBoolFlag(val: unknown): boolean | null {
  if (typeof val === 'boolean') return val;
  if (typeof val === 'number' && Number.isFinite(val)) return val !== 0;
  if (typeof val === 'string') return parseOptionalBoolFlag(val);
  return null;
}

function firstBoolFlag(candidates: unknown[]): boolean | null {
  for (const c of candidates) {
    const parsed = asBoolFlag(c);
    if (parsed !== null) return parsed;
  }
  return null;
}

function parseChartIntroUi(
  songObj: Record<string, unknown>,
  root: Record<string, unknown>,
): ChartIntroUiConfig {
  const rawBlock =
    songObj.uiBlackout ??
    songObj.introUi ??
    songObj.intro_ui ??
    root.uiBlackout ??
    root.introUi ??
    root.intro_ui;
  const block =
    rawBlock && typeof rawBlock === 'object' && !Array.isArray(rawBlock)
      ? (rawBlock as Record<string, unknown>)
      : null;

  const explicitAlpha = firstValidNumber(
    [
      block?.blackoutAlpha,
      block?.blackout_alpha,
      block?.alpha,
      songObj.blackoutAlpha,
      root.blackoutAlpha,
    ],
    -0.001,
  );
  const blackoutAlpha = explicitAlpha !== null ? Math.min(1, Math.max(0, explicitAlpha)) : 1.0;

  const explicitStartBlackout = firstBoolFlag([
    block?.startBlackout,
    block?.start_blackout,
    block?.blackout,
    block?.enabled,
    songObj.startBlackout,
    songObj.blackoutOnStart,
    root.startBlackout,
    root.blackoutOnStart,
  ]);
  const startBlackout =
    explicitStartBlackout !== null ? explicitStartBlackout : explicitAlpha !== null && explicitAlpha > 0.01;

  const hideHud =
    firstBoolFlag([
      block?.hideHud,
      block?.hide_hud,
      block?.hideUi,
      block?.hide_ui,
      block?.hideHudOnStart,
      songObj.hideHud,
      songObj.hideHudOnStart,
      songObj.hideUi,
      root.hideHud,
      root.hideHudOnStart,
      root.hideUi,
    ]) ?? false;

  const hideArrows =
    firstBoolFlag([
      block?.hideArrows,
      block?.hide_arrows,
      block?.hideStrums,
      block?.hide_strums,
      block?.hideArrowsOnStart,
      songObj.hideArrows,
      songObj.hideArrowsOnStart,
      songObj.hideStrums,
      root.hideArrows,
      root.hideArrowsOnStart,
      root.hideStrums,
    ]) ?? false;

  const revealOnSongStart =
    firstBoolFlag([
      block?.revealOnSongStart,
      block?.reveal_on_song_start,
      block?.revealOnStart,
      block?.onStart,
      songObj.introRevealOnStart,
      root.introRevealOnStart,
    ]) ?? true;

  const rawDelay = firstValidNumber(
    [
      block?.revealDelayMs,
      block?.reveal_delay_ms,
      block?.delayMs,
      songObj.introRevealDelayMs,
      root.introRevealDelayMs,
    ],
    -0.001,
  );
  const revealDelayMs = rawDelay !== null ? Math.min(600000, Math.max(0, rawDelay)) : 0;

  const rawFade = firstValidNumber(
    [
      block?.fadeSec,
      block?.fade_sec,
      block?.durSec,
      songObj.introFadeSec,
      root.introFadeSec,
    ],
    -0.001,
  );
  const fadeSec = rawFade !== null ? Math.min(25, Math.max(0, rawFade)) : 0.65;

  return {
    startBlackout,
    blackoutAlpha,
    hideHud,
    hideArrows,
    revealOnSongStart,
    revealDelayMs,
    fadeSec,
  };
}

export function parseChartJson(rawJson: string): ParsedChart {
  const cleaned = rawJson.replace(/^\uFEFF/, '').trim();
  const root = JSON.parse(cleaned) as Record<string, unknown>;
  const song = unwrapChartContainer(root);

  const timeChangesSong = Array.isArray(song.timeChanges) ? song.timeChanges : [];
  const timeChangesRoot = Array.isArray(root.timeChanges) ? root.timeChanges : [];
  const bpm =
    firstValidNumber(
      [
        song.bpm,
        song.BPM,
        root.bpm,
        root.BPM,
        (timeChangesSong[0] as Record<string, unknown> | undefined)?.bpm,
        (timeChangesRoot[0] as Record<string, unknown> | undefined)?.bpm,
      ],
      10,
    ) ?? 120;

  const speed = extractScrollSpeed(song) ?? extractScrollSpeed(root) ?? 1.8;
  const title =
    firstNonEmptyString([
      song.song,
      song.songName,
      song.title,
      song.name,
      root.songName,
      root.song,
      root.title,
    ]) ?? 'Sin título';
  const needsVoices =
    typeof song.needsVoices === 'boolean'
      ? song.needsVoices
      : typeof root.needsVoices === 'boolean'
        ? root.needsVoices
        : true;

  const playData =
    (song.playData as Record<string, unknown> | undefined) ??
    (root.playData as Record<string, unknown> | undefined);
  const playChars = playData?.characters as Record<string, unknown> | undefined;

  const player1 =
    firstNonEmptyString([song.player1, playChars?.player, root.player1]) ?? 'protagonista';
  const player2 =
    firstNonEmptyString([song.player2, playChars?.opponent, root.player2]) ?? 'rival';
  const gfVersion =
    firstNonEmptyString([
      song.gfVersion,
      song.player3,
      playChars?.girlfriend,
      root.gfVersion,
      root.player3,
    ]) ?? 'acompanante';
  const stage =
    firstNonEmptyString([song.stage, playData?.stage, root.stage]) ?? 'escenario_base';
  const arrowSkin = firstNonEmptyString([song.arrowSkin, root.arrowSkin]) ?? '';
  const splashSkin = firstNonEmptyString([song.splashSkin, root.splashSkin]) ?? '';
  const validScore =
    typeof song.validScore === 'boolean'
      ? song.validScore
      : typeof root.validScore === 'boolean'
        ? root.validScore
        : true;

  const events: ChartEventSpec[] = [];
  const rawEvents = Array.isArray(song.events)
    ? song.events
    : Array.isArray(root.events)
      ? root.events
      : [];
  for (const group of rawEvents) {
    if (Array.isArray(group) && group.length >= 2) {
      const timeMs = Math.max(0, asFiniteNumber(group[0]) ?? 0);
      const inner = group[1];
      if (Array.isArray(inner)) {
        for (const ev of inner) {
          if (!Array.isArray(ev) || typeof ev[0] !== 'string' || !ev[0]) continue;
          events.push({
            timeMs,
            name: ev[0],
            value1: ev[1] !== undefined ? String(ev[1]) : '',
            value2: ev[2] !== undefined ? String(ev[2]) : '',
          });
        }
      } else if (typeof inner === 'string' && inner) {
        events.push({
          timeMs,
          name: inner,
          value1: group[2] !== undefined ? String(group[2]) : '',
          value2: group[3] !== undefined ? String(group[3]) : '',
        });
      }
    } else if (group && typeof group === 'object') {
      const evObj = group as Record<string, unknown>;
      const timeMs = Math.max(0, asFiniteNumber(evObj.t ?? evObj.time) ?? 0);
      const name = typeof (evObj.e ?? evObj.name) === 'string' ? String(evObj.e ?? evObj.name).trim() : '';
      if (!name) continue;
      const params = Array.isArray(evObj.params) ? evObj.params : null;
      const value1 = params
        ? params[0] !== undefined
          ? String(params[0])
          : ''
        : evObj.v && typeof evObj.v === 'object'
          ? JSON.stringify(evObj.v)
          : evObj.v !== undefined
            ? String(evObj.v)
            : evObj.value1 !== undefined
              ? String(evObj.value1)
              : '';
      const value2 = params
        ? params[1] !== undefined
          ? String(params[1])
          : ''
        : evObj.value2 !== undefined
          ? String(evObj.value2)
          : '';
      events.push({ timeMs, name, value1, value2 });
    }
  }

  const notes: ParsedChartNote[] = [];
  let sections: ChartSectionSpec[] = [];

  const notesVal = song.notes ?? song.sections ?? root.notes ?? root.sections;
  const strumLines = Array.isArray(song.strumLines)
    ? song.strumLines
    : Array.isArray(root.strumLines)
      ? root.strumLines
      : null;

  const pushFlatNoteObject = (item: Record<string, unknown>, playerFirstGroup: boolean) => {
    const timeMs = Math.max(0, asFiniteNumber(item.t ?? item.time ?? item.strumTime) ?? 0);
    const rawLane = asFiniteNumber(item.d ?? item.lane ?? item.noteData ?? item.id);
    if (rawLane === null || rawLane < 0) return;
    const lane = Math.floor(rawLane) % 8;
    const sustainMs = Math.max(
      0,
      asFiniteNumber(item.l ?? item.sustain ?? item.sustainLength ?? item.sLen) ?? 0,
    );
    const explicitPlayer =
      typeof item.mustPress === 'boolean'
        ? item.mustPress
        : typeof item.isPlayer === 'boolean'
          ? item.isPlayer
          : null;
    const isFirstGroup = lane < 4;
    const isPlayer = explicitPlayer ?? (playerFirstGroup ? isFirstGroup : !isFirstGroup);
    notes.push({
      timeMs,
      direction: DIRECTIONS[lane % 4],
      isPlayer,
      sustainMs,
    });
  };

  if (Array.isArray(notesVal)) {
    const looksLikeSections =
      notesVal.length === 0 ||
      notesVal.some(
        (el) =>
          el &&
          typeof el === 'object' &&
          !Array.isArray(el) &&
          ('sectionNotes' in el ||
            'notes' in el ||
            'mustHitSection' in el ||
            'mustHit' in el ||
            'lengthInSteps' in el ||
            'sectionBeats' in el),
      );

    if (looksLikeSections) {
      let runningBpm = bpm;
      for (const rawSec of notesVal) {
        const sec = (rawSec ?? {}) as Record<string, unknown>;
        const mustHit = Boolean(sec.mustHitSection ?? sec.mustHit ?? true);
        const changeBpm = Boolean(sec.changeBPM ?? false);
        const parsedSecBpm = firstValidNumber([sec.bpm, sec.BPM], 10);
        const secBpm = parsedSecBpm ?? runningBpm;
        if (changeBpm) {
          runningBpm = secBpm;
        }
        const beatsNum = asFiniteNumber(sec.sectionBeats);
        const stepsNum = asFiniteNumber(sec.lengthInSteps);
        const sectionBeats =
          beatsNum !== null && beatsNum > 0
            ? beatsNum
            : stepsNum !== null && stepsNum > 0
              ? stepsNum / 4
              : 4;

        const rawCameraSlot = asFiniteNumber(sec.cameraSlot ?? sec.camera ?? sec.camSlot);
        const cameraSlot = rawCameraSlot !== null && rawCameraSlot >= 0 ? Math.round(rawCameraSlot) : null;

        sections.push({
          mustHitSection: mustHit,
          sectionBeats,
          bpm: secBpm,
          changeBpm,
          altAnim: Boolean(sec.altAnim ?? false),
          gfSection: Boolean(sec.gfSection ?? false),
          ...(cameraSlot !== null ? { cameraSlot } : {}),
        });

        const secNotes = Array.isArray(sec.sectionNotes)
          ? sec.sectionNotes
          : Array.isArray(sec.notes)
            ? sec.notes
            : [];
        for (const item of secNotes) {
          if (Array.isArray(item) && item.length >= 2) {
            const timeMs = Math.max(0, asFiniteNumber(item[0]) ?? 0);
            const rawLane = asFiniteNumber(item[1]);
            if (rawLane === null) continue;

            // Eventos inline clásicos con carril -1
            if (rawLane < 0) {
              if (typeof item[2] === 'string' && item[2]) {
                events.push({
                  timeMs,
                  name: item[2],
                  value1: item[3] !== undefined ? String(item[3]) : '',
                  value2: item[4] !== undefined ? String(item[4]) : '',
                });
              }
              continue;
            }

            const lane = Math.floor(rawLane) % 8;
            const sustainMs = Math.max(0, asFiniteNumber(item[2]) ?? 0);
            const isFirstGroup = lane < 4;
            const isPlayer = mustHit ? isFirstGroup : !isFirstGroup;
            notes.push({
              timeMs,
              direction: DIRECTIONS[lane % 4],
              isPlayer,
              sustainMs,
            });
          } else if (item && typeof item === 'object') {
            pushFlatNoteObject(item as Record<string, unknown>, mustHit);
          }
        }
      }
    } else {
      for (const item of notesVal) {
        if (Array.isArray(item) && item.length >= 2) {
          const timeMs = Math.max(0, asFiniteNumber(item[0]) ?? 0);
          const rawLane = asFiniteNumber(item[1]);
          if (rawLane === null || rawLane < 0) continue;
          const lane = Math.floor(rawLane) % 8;
          const sustainMs = Math.max(0, asFiniteNumber(item[2]) ?? 0);
          notes.push({
            timeMs,
            direction: DIRECTIONS[lane % 4],
            isPlayer: lane < 4,
            sustainMs,
          });
        } else if (item && typeof item === 'object') {
          pushFlatNoteObject(item as Record<string, unknown>, true);
        }
      }
      sections = buildSyntheticSections(bpm, notes, events);
    }
  } else if (notesVal && typeof notesVal === 'object' && !Array.isArray(notesVal)) {
    const diffNotes = pickVSliceDifficultyArray(notesVal as Record<string, unknown>);
    if (diffNotes) {
      for (const item of diffNotes) {
        if (item && typeof item === 'object' && !Array.isArray(item)) {
          pushFlatNoteObject(item as Record<string, unknown>, true);
        }
      }
    }
    if (notes.length > 0 || events.length > 0) {
      sections = buildSyntheticSections(bpm, notes, events);
    }
  } else if (strumLines) {
    for (const rawLine of strumLines) {
      if (!rawLine || typeof rawLine !== 'object') continue;
      const line = rawLine as Record<string, unknown>;
      const lineType = asFiniteNumber(line.type);
      const pos = typeof line.position === 'string' ? line.position.toLowerCase() : '';
      const isPlayer =
        lineType === 1
          ? true
          : lineType === 0 || lineType === 2
            ? false
            : pos === 'boyfriend' || pos === 'bf' || pos === 'player';
      const lineNotes = Array.isArray(line.notes) ? line.notes : [];
      for (const rawNote of lineNotes) {
        if (!rawNote || typeof rawNote !== 'object' || Array.isArray(rawNote)) continue;
        const n = rawNote as Record<string, unknown>;
        const timeMs = Math.max(0, asFiniteNumber(n.time ?? n.t) ?? 0);
        const rawLane = asFiniteNumber(n.id ?? n.d ?? n.lane);
        if (rawLane === null || rawLane < 0) continue;
        const sustainMs = Math.max(0, asFiniteNumber(n.sLen ?? n.l ?? n.sustain) ?? 0);
        notes.push({
          timeMs,
          direction: DIRECTIONS[Math.floor(rawLane) % 4],
          isPlayer,
          sustainMs,
        });
      }
    }
    if (notes.length > 0 || events.length > 0 || strumLines.length > 0) {
      sections = buildSyntheticSections(bpm, notes, events);
    }
  } else {
    throw new Error('Chart JSON inválido: falta arreglo notes');
  }

  const introUi = parseChartIntroUi(song, root);

  notes.sort((a, b) => a.timeMs - b.timeMs);
  events.sort((a, b) => a.timeMs - b.timeMs);
  return {
    title,
    bpm,
    speed,
    needsVoices,
    player1,
    player2,
    gfVersion,
    stage,
    arrowSkin,
    splashSkin,
    validScore,
    introUi,
    events,
    sections,
    notes,
  };
}

export function serializeChartJson(chart: ParsedChart): string {
  let cursorMs = 0;
  let activeBpm = chart.bpm > 10 ? chart.bpm : 120;

  const sectionsMeta =
    chart.sections.length > 0
      ? chart.sections
      : [
          {
            mustHitSection: true,
            sectionBeats: 4,
            bpm: activeBpm,
            changeBpm: false,
            altAnim: false,
            gfSection: false,
          },
        ];

  const sectionWindows = sectionsMeta.map((sec) => {
    if (sec.changeBpm && sec.bpm > 10) {
      activeBpm = sec.bpm;
    }
    const beats = sec.sectionBeats > 0 ? sec.sectionBeats : 4;
    const durationMs = beats * (60000 / activeBpm);
    const startMs = cursorMs;
    cursorMs += durationMs;
    return { sec, startMs, endMs: cursorMs, sectionNotes: [] as Array<[number, number, number]> };
  });

  for (const note of chart.notes) {
    let idx = sectionWindows.findIndex((w) => note.timeMs < w.endMs - 0.5);
    if (idx === -1) idx = sectionWindows.length - 1;
    const win = sectionWindows[idx];
    const dirIdx = DIRECTIONS.indexOf(note.direction);
    const laneOffset = win.sec.mustHitSection
      ? note.isPlayer
        ? 0
        : 4
      : note.isPlayer
        ? 4
        : 0;
    win.sectionNotes.push([note.timeMs, laneOffset + dirIdx, note.sustainMs]);
  }

  const groupedEvents: Array<[number, Array<[string, string, string]>]> = [];
  for (const ev of chart.events) {
    const last = groupedEvents[groupedEvents.length - 1];
    if (last && Math.abs(last[0] - ev.timeMs) < 0.01) {
      last[1].push([ev.name, ev.value1, ev.value2]);
    } else {
      groupedEvents.push([ev.timeMs, [[ev.name, ev.value1, ev.value2]]]);
    }
  }

  return JSON.stringify(
    {
      song: {
        song: chart.title,
        bpm: chart.bpm,
        speed: chart.speed,
        needsVoices: chart.needsVoices,
        player1: chart.player1,
        player2: chart.player2,
        gfVersion: chart.gfVersion,
        stage: chart.stage,
        arrowSkin: chart.arrowSkin,
        splashSkin: chart.splashSkin,
        validScore: chart.validScore,
        ...(chart.introUi ? { uiBlackout: chart.introUi } : {}),
        events: groupedEvents,
        notes: sectionWindows.map((w) => ({
          sectionNotes: w.sectionNotes,
          sectionBeats: w.sec.sectionBeats,
          lengthInSteps: Math.round(w.sec.sectionBeats * 4),
          mustHitSection: w.sec.mustHitSection,
          bpm: w.sec.bpm,
          changeBPM: w.sec.changeBpm,
          altAnim: w.sec.altAnim,
          gfSection: w.sec.gfSection,
          ...(typeof w.sec.cameraSlot === 'number' && w.sec.cameraSlot >= 0
            ? { cameraSlot: Math.round(w.sec.cameraSlot) }
            : {}),
        })),
      },
    },
    null,
    2,
  );
}

export function computeCountdownState(songPosMs: number, bpm: number): CountdownState {
  const safeBpm = Math.max(20, Math.min(400, bpm || 120));
  const beatMs = 60000 / safeBpm;
  if (songPosMs >= 0) {
    return { active: false, stage: -1, label: '', progress: 1, beatMs };
  }
  const elapsedMs = Math.max(0, 3 * beatMs + songPosMs);
  const stage = Math.min(2, Math.max(0, Math.floor(elapsedMs / beatMs)));
  const progress = Math.min(1, Math.max(0, (elapsedMs - stage * beatMs) / beatMs));
  const labels: Array<'2' | '1' | '¡YA!'> = ['2', '1', '¡YA!'];
  return {
    active: true,
    stage,
    label: labels[stage],
    progress,
    beatMs,
  };
}

export function parseAstcHeader(bytes: Uint8Array): AstcHeaderInfo {
  if (bytes.length < 16) {
    throw new Error('Archivo ASTC truncado: faltan los 16 bytes de cabecera');
  }
  if (
    bytes[0] !== 0x13 ||
    bytes[1] !== 0xab ||
    bytes[2] !== 0xa1 ||
    bytes[3] !== 0x5c
  ) {
    throw new Error('Cabecera mágica ASTC inválida');
  }
  const blockDimX = bytes[4];
  const blockDimY = bytes[5];
  const blockDimZ = bytes[6];
  if (blockDimX < 1 || blockDimX > 12 || blockDimY < 1 || blockDimY > 12 || blockDimZ !== 1) {
    throw new Error(`Tamaño de bloque ASTC no soportado (${blockDimX}x${blockDimY}x${blockDimZ})`);
  }
  const width = bytes[7] | (bytes[8] << 8) | (bytes[9] << 16);
  const height = bytes[10] | (bytes[11] << 8) | (bytes[12] << 16);
  const depth = bytes[13] | (bytes[14] << 8) | (bytes[15] << 16);
  if (width === 0 || height === 0 || depth === 0) {
    throw new Error('Dimensiones ASTC inválidas (0)');
  }
  const blocksX = Math.ceil(width / blockDimX);
  const blocksY = Math.ceil(height / blockDimY);
  const expectedPayloadBytes = blocksX * blocksY * depth * 16;
  return {
    blockDimX,
    blockDimY,
    blockDimZ,
    width,
    height,
    depth,
    expectedPayloadBytes,
    totalExpectedBytes: 16 + expectedPayloadBytes,
  };
}

export function detectSpriteJsonFormat(rawJson: string): SpriteJsonFormat {
  const parsed = JSON.parse(rawJson);
  if (parsed?.ATLAS?.SPRITES && Array.isArray(parsed.ATLAS.SPRITES)) {
    return 'animate_spritemap';
  }
  if ((parsed?.AN || parsed?.ANIMATION) && (parsed?.SD || parsed?.AN?.TL || parsed?.ANIMATION?.TIMELINE)) {
    return 'animate_animation';
  }
  if (parsed?.frames && typeof parsed.frames === 'object') {
    return Array.isArray(parsed.frames) ? 'texture_packer_array' : 'texture_packer_hash';
  }
  throw new Error('JSON de sprites no reconocido (esperado TexturePacker, spritemap1.json o Animation.json)');
}

export interface TrimmedFramePlacement {
  visualWidth: number;
  visualHeight: number;
  logicalWidth: number;
  logicalHeight: number;
  offsetX: number;
  offsetY: number;
}

export function computeTrimmedFramePlacement(frame: {
  width: number;
  height: number;
  frameX: number;
  frameY: number;
  frameWidth: number;
  frameHeight: number;
  rotated: boolean;
}): TrimmedFramePlacement {
  const visualWidth = frame.rotated ? frame.height : frame.width;
  const visualHeight = frame.rotated ? frame.width : frame.height;
  return {
    visualWidth,
    visualHeight,
    logicalWidth: Math.max(frame.frameWidth, visualWidth, 1),
    logicalHeight: Math.max(frame.frameHeight, visualHeight, 1),
    offsetX: -frame.frameX,
    offsetY: -frame.frameY,
  };
}

export function autoBindSparrowPrefixes(prefixes: string[]): SparrowBindings {
  const bindings: SparrowBindings = {};
  for (const prefix of prefixes) {
    const low = prefix.toLowerCase();
    if (low.includes('miss') || low.includes('fallo')) {
      if (!bindings.missLeft && (low.includes('left') || low.includes('izq'))) {
        bindings.missLeft = prefix;
      } else if (!bindings.missDown && (low.includes('down') || low.includes('abajo'))) {
        bindings.missDown = prefix;
      } else if (!bindings.missUp && (low.includes('up') || low.includes('arriba'))) {
        bindings.missUp = prefix;
      } else if (!bindings.missRight && (low.includes('right') || low.includes('der'))) {
        bindings.missRight = prefix;
      }
      continue;
    }
    if (
      !bindings.idle &&
      (low.includes('idle') || low.includes('danc') || low.includes('bop') || low.includes('reposo'))
    ) {
      bindings.idle = prefix;
    } else if (!bindings.left && (low.includes('left') || low.includes('izq'))) {
      bindings.left = prefix;
    } else if (!bindings.down && (low.includes('down') || low.includes('abajo'))) {
      bindings.down = prefix;
    } else if (!bindings.up && (low.includes('up') || low.includes('arriba'))) {
      bindings.up = prefix;
    } else if (!bindings.right && (low.includes('right') || low.includes('der'))) {
      bindings.right = prefix;
    }
  }
  if (!bindings.idle && prefixes.length > 0) {
    bindings.idle = prefixes[0];
  }
  return bindings;
}

export function validateAudioTrackCount(paths: Array<string | null | undefined>): number {
  const active = paths.filter((p) => typeof p === 'string' && p.trim().length > 0);
  if (active.length > 3) {
    throw new Error('Se permiten como máximo 3 archivos de música (Mix/Inst, Player, Rival)');
  }
  return active.length;
}

export function shouldDiscardInvisibleEntity(
  entity: StageEntitySpec,
  scriptSources: string[],
  virtualWidth = 1280,
  virtualHeight = 720,
): boolean {
  const touchedByScript = scriptSources.some((src) => src.includes(entity.id));
  if (touchedByScript) return false;
  if (!entity.visible || entity.opacity <= 0.005 || entity.scale <= 0.005) return true;

  const halfW = (entity.width * entity.scale) * 0.5;
  const halfH = (entity.height * entity.scale) * 0.5;
  const margin = 450;
  return (
    entity.x + halfW < -margin ||
    entity.x - halfW > virtualWidth + margin ||
    entity.y + halfH < -margin ||
    entity.y - halfH > virtualHeight + margin
  );
}

export function stripTrailingFrameDigits(rawName: string): string {
  const withoutExt = rawName.trim().replace(/\.(png|jpg|jpeg|webp|astc)$/i, '');
  return withoutExt.replace(/\d+$/, '').trim();
}

export function compareNaturalFrameNames(a: string, b: string): number {
  const pa = stripTrailingFrameDigits(a);
  const pb = stripTrailingFrameDigits(b);
  if (pa !== pb) return pa.localeCompare(pb);
  const na = Number(a.replace(/\.(png|jpg|jpeg|webp|astc)$/i, '').slice(pa.length) || '0');
  const nb = Number(b.replace(/\.(png|jpg|jpeg|webp|astc)$/i, '').slice(pb.length) || '0');
  return na !== nb ? na - nb : a.localeCompare(b);
}

export function mapRotatedSpriteSample(
  lx: number,
  ly: number,
  rectW: number,
  rectH: number,
  rotated: boolean,
): { u: number; v: number } {
  const maxU = Math.max(0, rectW - 1);
  const maxV = Math.max(0, rectH - 1);
  if (rotated) {
    // +90° CW empacado -> inversa u = (w - 1) - (ly - 0.5), v = lx - 0.5
    return {
      u: Math.min(maxU, Math.max(0, maxU - (ly - 0.5))),
      v: Math.min(maxV, Math.max(0, lx - 0.5)),
    };
  }
  return {
    u: Math.min(maxU, Math.max(0, lx - 0.5)),
    v: Math.min(maxV, Math.max(0, ly - 0.5)),
  };
}

export interface PoseInput {
  signature: string;
  width: number;
  height: number;
}

export interface PackedBoundedAtlasResult {
  uniqueCount: number;
  sheetWidth: number;
  sheetHeight: number;
  worldScale: number;
  frameToPoseIndex: number[];
}

export function packPosesIntoBoundedAtlas(
  poses: PoseInput[],
  maxAtlasDim = 4096,
  pad = 2,
): PackedBoundedAtlasResult {
  const unique: Array<{ width: number; height: number }> = [];
  const sigMap = new Map<string, number>();
  const frameToPoseIndex: number[] = [];

  let maxSide = 1;
  for (const p of poses) {
    let idx = sigMap.get(p.signature);
    if (idx === undefined) {
      idx = unique.length;
      sigMap.set(p.signature, idx);
      unique.push({ width: Math.max(1, p.width), height: Math.max(1, p.height) });
      maxSide = Math.max(maxSide, p.width, p.height);
    }
    frameToPoseIndex.push(idx);
  }

  let worldScale = Math.min(1, 640 / maxSide);
  let sheetWidth = 64;
  let sheetHeight = 64;

  for (let attempt = 0; attempt < 5; attempt++) {
    const sized = unique
      .map((u, i) => ({
        i,
        w: Math.max(4, Math.ceil(u.width * worldScale)),
        h: Math.max(4, Math.ceil(u.height * worldScale)),
      }))
      .sort((a, b) => b.h - a.h || b.w - a.w);

    let curX = pad;
    let curY = pad;
    let rowH = 0;
    let sw = 64;
    for (const item of sized) {
      if (curX + item.w + pad > maxAtlasDim && curX > pad) {
        curX = pad;
        curY += rowH + pad;
        rowH = 0;
      }
      sw = Math.max(sw, curX + item.w + pad);
      curX += item.w + pad;
      rowH = Math.max(rowH, item.h);
    }
    const sh = Math.max(64, curY + rowH + pad);
    sheetWidth = sw;
    sheetHeight = sh;
    if (sh <= 3840) break;
    const shrink = Math.min(0.92, Math.max(0.35, Math.sqrt(3600 / sh) * 0.94));
    worldScale = Math.max(0.22, worldScale * shrink);
  }

  return {
    uniqueCount: unique.length,
    sheetWidth,
    sheetHeight,
    worldScale,
    frameToPoseIndex,
  };
}

export function computeUniformCharacterDrawBox(
  entityBox: { cx: number; top: number; w: number; h: number },
  frame: { width: number; height: number; frameWidth: number; frameHeight: number; rotated: boolean },
): { boxLeft: number; boxTop: number; boxW: number; boxH: number; fit: number } {
  const visW = frame.rotated ? frame.height : frame.width;
  const visH = frame.rotated ? frame.width : frame.height;
  const logicalW = Math.max(1, frame.frameWidth, visW);
  const logicalH = Math.max(1, frame.frameHeight, visH);
  const fit = Math.min(entityBox.w / logicalW, entityBox.h / logicalH);
  const boxW = logicalW * fit;
  const boxH = logicalH * fit;
  return {
    boxLeft: entityBox.cx - boxW / 2,
    boxTop: entityBox.top + entityBox.h - boxH,
    boxW,
    boxH,
    fit,
  };
}

export type ScriptLang = 'lua' | 'js' | 'ts';

export interface ScriptLoopOptResult {
  optimizedSource: string;
  discardedLoops: number;
  neutralizedLoops: number;
}

const NECESSARY_ENGINE_APIS = [
  'setEntityProp',
  'getEntityProp',
  'getEntityX',
  'getEntityY',
  'setStrumProp',
  'getStrumProp',
  'tweenEntityProp',
  'tweenStrumProp',
  'tweenCameraPos',
  'tweenCameraZoom',
  'cancelTween',
  'runTimer',
  'cancelTimer',
  'makeGraphic',
  'makeHudGraphic',
  'makeText',
  'setTextString',
  'cloneSprite',
  'removeSprite',
  'setCameraZoom',
  'setCameraBaseZoom',
  'setCameraPos',
  'shakeCamera',
  'switchCamera',
  'setCameraFollowPos',
  'clearCameraFollowPos',
  'setCameraClamp',
  'playAnim',
  'playEntityAnim',
  'setHealth',
  'addHealth',
  'setScore',
  'addScore',
  'setScrollSpeed',
  'setDownscroll',
  'setHudVisible',
  'getHudVisible',
  'setHudOpacity',
  'getHudOpacity',
  'setHudZoom',
  'getHudZoom',
  'tweenHudProp',
  'tweenHudOpacity',
  'setArrowsVisible',
  'getArrowsVisible',
  'setArrowsOpacity',
  'getArrowsOpacity',
  'tweenArrowsOpacity',
  'setScreenBlackout',
  'getScreenBlackout',
  'tweenScreenBlackout',
  'setTrackVolume',
  'setTrackMute',
  'getSongPosMs',
  'flashCamera',
  'flashHud',
  'flashEffect',
  'setCameraVignette',
  'tweenCameraVignette',
  'clearCameraVignette',
  'getCameraVignetteAlpha',
  'preloadEntity',
  'retireEntity',
  'swapEntity',
  'setActiveCharacter',
  'onSongStart',
  'playVideo',
  'stopVideo',
  'preloadVideo',
  'isVideoPlaying',
  'setHealthBarColors',
  'setHealthBarVisible',
  'getHealthBarVisible',
  'setHealthBarOffset',
  'getHealthBarOffsetX',
  'getHealthBarOffsetY',
  'setHealthBarAlpha',
  'getHealthBarAlpha',
  'tweenHealthBarOffset',
  'setStageScene',
] as const;

function stripCommentsForApiScan(body: string): string {
  return body
    .replace(/--\[\[[\s\S]*?\]\]/g, '')
    .replace(/--[^\n]*/g, '')
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/\/\/[^\n]*/g, '');
}

function hasNecessaryEngineLogic(body: string): boolean {
  const clean = stripCommentsForApiScan(body);
  return NECESSARY_ENGINE_APIS.some((api) => clean.includes(api));
}

export function optimizeScriptLoops(language: ScriptLang, source: string): ScriptLoopOptResult {
  let discardedLoops = 0;
  let neutralizedLoops = 0;

  if (language === 'lua') {
    const out = source.replace(
      /\b(while\s+(?:true|1)\s+do\b([\s\S]*?)\bend\b|for\s+([^=\n]+=\s*[^,\n]+,\s*)(\d[\d_]*)(?:\s*,\s*[^\n]+)?\s+do\b([\s\S]*?)\bend\b)/g,
      (full, _all, whileBody, forHead, rawLimit, forBody) => {
        if (whileBody !== undefined) {
          if (/\bbreak\b/.test(whileBody)) return full;
          if (!hasNecessaryEngineLogic(whileBody)) {
            discardedLoops += 1;
            return '-- [HotCompile] Bucle pesado Lua sin lógica necesaria descartado';
          }
          neutralizedLoops += 1;
          return `-- [HotCompile] Bucle infinito Lua neutralizado\nfor _bf_once = 1, 1 do${whileBody}end`;
        }
        const limit = Number(String(rawLimit).replace(/_/g, ''));
        const safeCap = /\bonUpdate\b/.test(source) ? 64 : 256;
        if (!Number.isFinite(limit) || limit <= safeCap) return full;
        if (!hasNecessaryEngineLogic(forBody)) {
          discardedLoops += 1;
          return '-- [HotCompile] Bucle for pesado Lua descartado';
        }
        neutralizedLoops += 1;
        return `for ${forHead}${safeCap} do${forBody}end`;
      },
    );
    return { optimizedSource: out, discardedLoops, neutralizedLoops };
  }

  const out = source.replace(
    /\b(while\s*\(\s*(?:true|1|!0|!false)\s*\)\s*\{([\s\S]*?)\}|for\s*\(([^;]*;[^;]*;[^)]*)\)\s*\{([\s\S]*?)\})/g,
    (full, _all, whileBody, forHeader, forBody) => {
      if (whileBody !== undefined) {
        if (/\bbreak\b/.test(whileBody)) return full;
        if (!hasNecessaryEngineLogic(whileBody)) {
          discardedLoops += 1;
          return '/* [HotCompile] Bucle pesado sin lógica necesaria descartado */';
        }
        neutralizedLoops += 1;
        return `/* [HotCompile] Bucle infinito neutralizado */ for (let _bf_once = 0; _bf_once < 1; _bf_once++) {${whileBody}}`;
      }
      const parts = String(forHeader).split(';');
      if (parts.length !== 3) return full;
      const cond = parts[1];
      const match = cond.match(/^(.*?[<>]=?\s*)(\d[\d_]*)\s*$/);
      if (!match) return full;
      const limit = Number(match[2].replace(/_/g, ''));
      const safeCap = /\bonUpdate\b/.test(source) ? 64 : 256;
      if (!Number.isFinite(limit) || limit <= safeCap) return full;
      if (!hasNecessaryEngineLogic(forBody)) {
        discardedLoops += 1;
        return '/* [HotCompile] Bucle pesado sin lógica necesaria descartado */';
      }
      neutralizedLoops += 1;
      return `for (${parts[0]};${match[1]}${safeCap};${parts[2]}) {${forBody}}`;
    },
  );
  return { optimizedSource: out, discardedLoops, neutralizedLoops };
}

export type DeviceResourceTier = 'low_32bit' | 'balanced' | 'high';

export function computeSmartTextureScale(params: {
  origWidth: number;
  origHeight: number;
  entityWidth: number;
  entityHeight: number;
  entityScale: number;
  hasAtlas: boolean;
  isBackground?: boolean;
  maxFrameSide?: number;
  tier: DeviceResourceTier;
}): number {
  const {
    origWidth,
    origHeight,
    entityWidth,
    entityHeight,
    entityScale,
    hasAtlas,
    isBackground = false,
    maxFrameSide = 0,
    tier,
  } = params;
  if (origWidth <= 0 || origHeight <= 0) return 1.0;

  const largest = Math.max(origWidth, origHeight);
  const tierCap = hasAtlas
    ? tier === 'low_32bit'
      ? 2560
      : 4096
    : isBackground
      ? tier === 'low_32bit'
        ? 1920
        : tier === 'balanced'
          ? 2560
          : 3840
      : tier === 'low_32bit'
        ? 1536
        : tier === 'balanced'
          ? 2560
          : 4096;

  let targetRatio = largest > tierCap ? tierCap / largest : 1.0;
  const displayMax = Math.max(128, Math.max(entityWidth, entityHeight) * entityScale);

  if (hasAtlas) {
    if (maxFrameSide > 0) {
      const idealFrameMax = Math.max(512, displayMax * 2.2);
      if (maxFrameSide > idealFrameMax * 1.15 && largest > 1536) {
        const frameRatio = Math.max(0.45, Math.min(1.0, idealFrameMax / maxFrameSide));
        targetRatio = Math.min(targetRatio, frameRatio);
      }
    }
  } else if (isBackground) {
    const idealBgMax = Math.min(tierCap, Math.max(1600, displayMax * 1.6));
    if (largest > idealBgMax * 1.12) {
      const bgRatio = Math.max(0.45, Math.min(1.0, idealBgMax / largest));
      targetRatio = Math.min(targetRatio, bgRatio);
    }
  } else {
    const idealStaticMax = Math.max(960, displayMax * 1.5);
    if (largest > idealStaticMax * 1.2) {
      const staticRatio = Math.max(0.4, Math.min(1.0, idealStaticMax / largest));
      targetRatio = Math.min(targetRatio, staticRatio);
    }
  }

  if (targetRatio >= 0.92 && largest <= tierCap) {
    return 1.0;
  }
  return Math.max(0.25, Math.min(1.0, targetRatio));
}

export type NoteWindowState = 'pending' | 'hit' | 'missed';

export function advanceNoteSlidingWindow(
  notes: Array<{ timeMs: number; sustainMs: number }>,
  states: NoteWindowState[],
  activeStartIdx: number,
  songPosMs: number,
  lookbackMs = 240,
): { nextStartIdx: number; newlyDiscarded: number } {
  const len = Math.min(notes.length, states.length);
  let idx = activeStartIdx;
  let newlyDiscarded = 0;
  while (idx < len) {
    if (states[idx] === 'pending') break;
    const endMs = notes[idx].timeMs + notes[idx].sustainMs;
    if (endMs < songPosMs - lookbackMs) {
      idx += 1;
      newlyDiscarded += 1;
    } else {
      break;
    }
  }
  return { nextStartIdx: idx, newlyDiscarded };
}

export class LruResourceCache<T> {
  private entries = new Map<string, { value: T; bytes: number; tick: number }>();
  private currentBytes = 0;
  private tick = 0;

  constructor(
    private readonly maxBytes: number,
    private readonly maxEntries = 64,
  ) {}

  get(key: string): T | undefined {
    const slot = this.entries.get(key);
    if (!slot) return undefined;
    this.tick += 1;
    slot.tick = this.tick;
    return slot.value;
  }

  insert(key: string, value: T, sizeBytes: number): string[] {
    const prev = this.entries.get(key);
    if (prev) {
      this.currentBytes -= prev.bytes;
      this.entries.delete(key);
    }
    this.tick += 1;
    this.currentBytes += sizeBytes;
    this.entries.set(key, { value, bytes: sizeBytes, tick: this.tick });

    const evicted: string[] = [];
    while ((this.currentBytes > this.maxBytes || this.entries.size > this.maxEntries) && this.entries.size > 1) {
      let oldestKey: string | null = null;
      let oldestTick = Infinity;
      for (const [k, slot] of this.entries.entries()) {
        if (slot.tick < oldestTick) {
          oldestTick = slot.tick;
          oldestKey = k;
        }
      }
      if (!oldestKey) break;
      const removed = this.entries.get(oldestKey)!;
      this.entries.delete(oldestKey);
      this.currentBytes -= removed.bytes;
      evicted.push(oldestKey);
    }
    return evicted;
  }

  get bytesUsed(): number {
    return this.currentBytes;
  }

  has(key: string): boolean {
    return this.entries.has(key);
  }
}

export type MobileControlMode = 'tap_arrows' | 'classic_hitbox';

export function desaturateToNeutralRgba(rgba: Uint8ClampedArray | number[]): Uint8ClampedArray {
  const out = new Uint8ClampedArray(rgba.length);
  for (let i = 0; i + 3 < rgba.length; i += 4) {
    const a = rgba[i + 3];
    if (a > 0) {
      const luma = Math.min(212, Math.max(92, Math.round(0.299 * rgba[i] + 0.587 * rgba[i + 1] + 0.114 * rgba[i + 2])));
      out[i] = luma;
      out[i + 1] = luma;
      out[i + 2] = Math.min(255, luma + 6);
      out[i + 3] = Math.min(255, Math.round(a * 0.85));
    }
  }
  return out;
}

export interface SustainTailSpan {
  headVisible: boolean;
  tailTop: number;
  tailBottom: number;
  tailLength: number;
}

export function computeSustainTailSpan(params: {
  noteTimeMs: number;
  sustainMs: number;
  songPosMs: number;
  headHit: boolean;
  downscroll: boolean;
  receptorY: number;
  pxPerMs: number;
}): SustainTailSpan {
  const { noteTimeMs, sustainMs, songPosMs, headHit, downscroll, receptorY, pxPerMs } = params;
  const headDelta = noteTimeMs - songPosMs;
  const endDelta = noteTimeMs + sustainMs - songPosMs;
  const headY = downscroll ? receptorY - headDelta * pxPerMs : receptorY + headDelta * pxPerMs;
  const tailEndY = downscroll ? receptorY - endDelta * pxPerMs : receptorY + endDelta * pxPerMs;
  const anchorY = headHit ? receptorY : headY;
  const tailTop = downscroll ? tailEndY : anchorY;
  const tailBottom = downscroll ? anchorY : tailEndY;
  return {
    headVisible: !headHit,
    tailTop,
    tailBottom,
    tailLength: Math.max(0, tailBottom - tailTop),
  };
}

export interface ReceptorLayoutSpec {
  downscrollWideTactile: boolean;
  playerXs: [number, number, number, number];
  playerY: number;
  opponentXs: [number, number, number, number];
  opponentY: number;
}

export interface GameplayViewportMetrics {
  scale: number;
  offsetX: number;
  offsetY: number;
}

/**
 * Calcula escala uniforme centrada (`fit`) para preservar la relación 16:9 en pantallas
 * ultra-anchas (`20:9`, `21:9`) sin estirar sprites, flechas ni hitboxes.
 */
export function resolveGameplayViewportMetrics(params: {
  screenWidth: number;
  screenHeight: number;
  virtualWidth?: number;
  virtualHeight?: number;
}): GameplayViewportMetrics {
  const w = Math.max(1, params.screenWidth);
  const h = Math.max(1, params.screenHeight);
  const vw = Math.max(1, params.virtualWidth ?? 1280);
  const vh = Math.max(1, params.virtualHeight ?? 720);
  const scale = Math.max(0.01, Math.min(w / vw, h / vh));
  return {
    scale,
    offsetX: (w - vw * scale) * 0.5,
    offsetY: (h - vh * scale) * 0.5,
  };
}

export function computeReceptorLayout(params: {
  controlMode: MobileControlMode;
  downscroll: boolean;
  screenWidth: number;
  screenHeight: number;
  virtualWidth?: number;
  virtualHeight?: number;
}): ReceptorLayoutSpec {
  const {
    controlMode,
    downscroll,
    screenWidth,
    screenHeight,
    virtualWidth = 1280,
    virtualHeight = 720,
  } = params;
  const { scale, offsetX, offsetY } = resolveGameplayViewportMetrics({
    screenWidth,
    screenHeight,
    virtualWidth,
    virtualHeight,
  });
  const downscrollWideTactile = controlMode === 'tap_arrows';

  if (downscrollWideTactile) {
    return {
      downscrollWideTactile: true,
      playerXs: [
        offsetX + 340 * scale,
        offsetX + 495 * scale,
        offsetX + 785 * scale,
        offsetX + 940 * scale,
      ],
      playerY: offsetY + 595 * scale,
      opponentXs: [
        offsetX + 72 * scale,
        offsetX + 140 * scale,
        offsetX + 208 * scale,
        offsetX + 276 * scale,
      ],
      opponentY: offsetY + 100 * scale,
    };
  }

  const y = offsetY + (downscroll ? 575 : 118) * scale;
  return {
    downscrollWideTactile: false,
    playerXs: [
      offsetX + 765 * scale,
      offsetX + 870 * scale,
      offsetX + 975 * scale,
      offsetX + 1080 * scale,
    ],
    playerY: y,
    opponentXs: [
      offsetX + 105 * scale,
      offsetX + 210 * scale,
      offsetX + 315 * scale,
      offsetX + 420 * scale,
    ],
    opponentY: y,
  };
}

export function resolveMobileTouchLanes(params: {
  controlMode: MobileControlMode;
  touches: Array<{ x: number; y: number }>;
  screenWidth: number;
  screenHeight: number;
  downscroll: boolean;
  virtualWidth?: number;
  virtualHeight?: number;
}): number {
  const {
    controlMode,
    touches,
    screenWidth,
    screenHeight,
    downscroll,
    virtualWidth = 1280,
    virtualHeight = 720,
  } = params;
  const w = Math.max(1, screenWidth);
  const h = Math.max(1, screenHeight);
  let mask = 0;

  if (controlMode === 'classic_hitbox') {
    for (const t of touches) {
      const lane = Math.min(3, Math.max(0, Math.floor((t.x / w) * 4)));
      mask |= 1 << lane;
    }
    return mask;
  }

  const { scale } = resolveGameplayViewportMetrics({
    screenWidth: w,
    screenHeight: h,
    virtualWidth,
    virtualHeight,
  });
  const layout = computeReceptorLayout({
    controlMode,
    downscroll,
    screenWidth: w,
    screenHeight: h,
    virtualWidth,
    virtualHeight,
  });
  const notePxSize = (layout.downscrollWideTactile ? 98 : 84) * scale;
  const maxHitX = layout.downscrollWideTactile ? 82 * scale : Math.max(105 * scale * 0.54, notePxSize * 0.8);
  const maxHitY = Math.max(notePxSize * 1.3, 96);

  for (const t of touches) {
    if (Math.abs(t.y - layout.playerY) > maxHitY) continue;
    let bestLane = -1;
    let bestDist = Infinity;
    for (let dir = 0; dir < 4; dir++) {
      const cx = layout.playerXs[dir];
      const dx = Math.abs(t.x - cx);
      if (dx <= maxHitX && dx < bestDist) {
        bestDist = dx;
        bestLane = dir;
      }
    }
    if (bestLane >= 0) {
      mask |= 1 << bestLane;
    }
  }
  return mask;
}

export const BINARY_GAMEPLAY_MAGIC = 0x42464750; // "BFGP"
export const BINARY_GAMEPLAY_HEADER_BYTES = 168;
export const BINARY_GAMEPLAY_ENTITY_BYTES = 64;
export const BINARY_GAMEPLAY_NOTE_BYTES = 28;
export const BINARY_GAMEPLAY_STRUM_BYTES = 20;

export interface DecodedBinaryEntity {
  x: number;
  y: number;
  width: number;
  height: number;
  scale: number;
  opacity: number;
  rotationDeg: number;
  visible: boolean;
  flipX: boolean;
  hasFrame: boolean;
  frameRotated: boolean;
  roleCode: number;
  preloadRequested: boolean;
  retired: boolean;
  pageIndex: number;
  atlasX: number;
  atlasY: number;
  atlasW: number;
  atlasH: number;
  offX: number;
  offY: number;
  logicalW: number;
  logicalH: number;
}

export interface DecodedBinaryNote {
  id: bigint;
  timeMs: number;
  sustainMs: number;
  direction: number;
  isPlayer: boolean;
  headHit: boolean;
}

export interface DecodedStrumOverride {
  offsetX: number;
  offsetY: number;
  angle: number;
  scale: number;
  alpha: number;
}

export interface DecodedDynamicItem {
  isText: boolean;
  isHud: boolean;
  visible: boolean;
  x: number;
  y: number;
  width: number;
  height: number;
  opacity: number;
  angle: number;
  colorArgb: number;
  text: string;
}

export interface DecodedBinaryGameplayFrame {
  active: boolean;
  downscroll: boolean;
  paused: boolean;
  finished: boolean;
  controlMode: MobileControlMode;
  hasHudStrings: boolean;
  hudVisible: boolean;
  flashOverHud: boolean;
  vignetteOverHud: boolean;
  dialogueActive: boolean;
  arrowsVisible: boolean;
  arrowsOpacity: number;
  screenBlackoutAlpha: number;
  hudRevision: number;
  holdingLanesMask: number;
  opponentHoldingLanesMask: number;
  lastRatingCode: number;
  splashLane: number;
  splashLanesMask: number;
  countdownStage: number;
  countdownProgress: number;
  songPosMs: number;
  durationMs: number;
  scrollSpeed: number;
  activeBpm: number;
  beatPhase: number;
  flashColorArgb: number;
  flashAlpha: number;
  vignetteColorArgb: number;
  vignetteAlpha: number;
  vignetteWidth: number;
  vignettePulse: number;
  activePlayerIdx: number;
  activeOpponentIdx: number;
  cameraZoom: number;
  cameraShake: number;
  cameraX: number;
  cameraY: number;
  virtualWidth: number;
  virtualHeight: number;
  health: number;
  hits: number;
  score: bigint;
  combo: number;
  maxCombo: number;
  misses: number;
  accuracyPct: number;
  hudOpacity: number;
  hudZoom: number;
  ratingEventId: number;
  splashEventId: number;
  hasVideoPacket: boolean;
  videoActive: boolean;
  videoPhase: number;
  videoLayer: number;
  videoPauseSong: boolean;
  videoSkipAllowed: boolean;
  videoMuteAudio?: boolean;
  videoLoop?: boolean;
  videoFit16_9?: boolean;
  videoVolume?: number;
  videoNonce?: number;
  videoFilePath?: string;
  videoClipId?: string;
  preloadVideoNonce?: number;
  preloadVideoPath?: string;
  preloadVideoId?: string;
  hasHealthBarPacket?: boolean;
  healthBarVisible?: boolean;
  healthBarScriptOppColor?: boolean;
  healthBarScriptPlrColor?: boolean;
  healthBarAlpha?: number;
  healthBarOffsetX?: number;
  healthBarOffsetY?: number;
  opponentHealthBarColorArgb?: number;
  playerHealthBarColorArgb?: number;
  entities: DecodedBinaryEntity[];
  visibleNotes: DecodedBinaryNote[];
  strumOverrides: DecodedStrumOverride[];
  dynamicItems: DecodedDynamicItem[];
  lastJudgement?: string;
  countdownLabel?: string;
  scriptError?: string;
  scriptLog?: string;
  dialogue?: DecodedBinaryDialogue;
}

export interface DecodedBinaryDialogue {
  lineIndex: number;
  totalLines: number;
  skipAllowed: boolean;
  speed: number;
  speaker: string;
  displayName: string;
  side: string;
  expression: string;
  boxState: string;
  sound: string;
  text: string;
  portraitEntityId: string | null;
}

export function decodeBinaryGameplayFrame(
  input: ArrayBuffer | Uint8Array,
): DecodedBinaryGameplayFrame {
  const bytes =
    input instanceof Uint8Array
      ? input
      : new Uint8Array(input);
  if (bytes.byteLength < BINARY_GAMEPLAY_HEADER_BYTES) {
    throw new Error(`Paquete binario truncado (${bytes.byteLength} bytes)`);
  }

  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const magic = view.getUint32(0, true);
  if (magic !== BINARY_GAMEPLAY_MAGIC) {
    throw new Error(`Cabecera mágica BFGP inválida: 0x${magic.toString(16)}`);
  }

  const flags = view.getUint32(4, true);
  const hudRevision = view.getUint32(8, true);
  const masks = view.getUint32(12, true);
  const countdownStage = view.getInt32(16, true);
  const countdownProgress = view.getFloat32(20, true);
  const songPosMs = view.getFloat64(24, true);
  const durationMs = view.getFloat64(32, true);
  const scrollSpeed = view.getFloat64(40, true);
  const activeBpm = view.getFloat64(48, true);
  const cameraZoom = view.getFloat32(56, true);
  const cameraShake = view.getFloat32(60, true);
  const cameraX = view.getFloat32(64, true);
  const cameraY = view.getFloat32(68, true);
  const virtualWidth = view.getFloat32(72, true);
  const virtualHeight = view.getFloat32(76, true);
  const health = view.getFloat32(80, true);
  const hits = view.getUint32(84, true);
  const score = view.getBigInt64(88, true);
  const combo = view.getUint32(96, true);
  const maxCombo = view.getUint32(100, true);
  const misses = view.getUint32(104, true);
  const accuracyPct = view.getFloat32(108, true);
  const hudOpacity = view.getFloat32(112, true);
  const hudZoom = view.getFloat32(116, true);
  const ratingEventId = view.getUint32(120, true);
  const splashEventId = view.getUint32(124, true);
  const beatPhase = view.getFloat32(128, true);
  const flashColorArgb = view.getUint32(132, true);
  const flashAlpha = view.getFloat32(136, true);
  const activePlayerIdx = view.getInt16(140, true);
  const activeOpponentIdx = view.getInt16(142, true);
  const entityCount = view.getUint16(144, true);
  const noteCount = view.getUint16(146, true);
  const strumCount = view.getUint16(148, true);
  const dynCount = view.getUint16(150, true);
  const vignetteColorArgb = view.getUint32(152, true);
  const vignetteAlpha = view.getFloat32(156, true);
  const vignetteWidth = view.getFloat32(160, true);
  const vignettePulse = view.getFloat32(164, true);

  let cursor = BINARY_GAMEPLAY_HEADER_BYTES;
  const requiredMin =
    cursor +
    entityCount * BINARY_GAMEPLAY_ENTITY_BYTES +
    noteCount * BINARY_GAMEPLAY_NOTE_BYTES +
    strumCount * BINARY_GAMEPLAY_STRUM_BYTES;
  if (bytes.byteLength < requiredMin) {
    throw new Error(`Buffer insuficiente para entidades/notas/strums (${bytes.byteLength} < ${requiredMin})`);
  }

  const entities: DecodedBinaryEntity[] = [];
  for (let i = 0; i < entityCount; i++) {
    const x = view.getFloat32(cursor, true);
    const y = view.getFloat32(cursor + 4, true);
    const width = view.getFloat32(cursor + 8, true);
    const height = view.getFloat32(cursor + 12, true);
    const scale = view.getFloat32(cursor + 16, true);
    const opacity = view.getFloat32(cursor + 20, true);
    const rotationDeg = view.getFloat32(cursor + 24, true);
    const entFlags = view.getUint32(cursor + 28, true);
    const atlasX = view.getUint32(cursor + 32, true);
    const atlasY = view.getUint32(cursor + 36, true);
    const atlasW = view.getUint32(cursor + 40, true);
    const atlasH = view.getUint32(cursor + 44, true);
    const offX = view.getInt32(cursor + 48, true);
    const offY = view.getInt32(cursor + 52, true);
    const logicalW = view.getUint32(cursor + 56, true);
    const logicalH = view.getUint32(cursor + 60, true);
    cursor += BINARY_GAMEPLAY_ENTITY_BYTES;

    entities.push({
      x,
      y,
      width,
      height,
      scale,
      opacity,
      rotationDeg,
      visible: (entFlags & 1) !== 0,
      flipX: (entFlags & (1 << 1)) !== 0,
      hasFrame: (entFlags & (1 << 2)) !== 0,
      frameRotated: (entFlags & (1 << 3)) !== 0,
      roleCode: (entFlags >> 4) & 3,
      preloadRequested: (entFlags & (1 << 6)) !== 0,
      retired: (entFlags & (1 << 7)) !== 0,
      pageIndex: (entFlags >>> 8) & 0xff,
      atlasX,
      atlasY,
      atlasW,
      atlasH,
      offX,
      offY,
      logicalW,
      logicalH,
    });
  }

  const visibleNotes: DecodedBinaryNote[] = [];
  for (let i = 0; i < noteCount; i++) {
    const id = view.getBigUint64(cursor, true);
    const timeMs = view.getFloat64(cursor + 8, true);
    const sustainMs = view.getFloat64(cursor + 16, true);
    const noteFlags = view.getUint32(cursor + 24, true);
    cursor += BINARY_GAMEPLAY_NOTE_BYTES;

    visibleNotes.push({
      id,
      timeMs,
      sustainMs,
      direction: noteFlags & 3,
      isPlayer: (noteFlags & (1 << 2)) !== 0,
      headHit: (noteFlags & (1 << 3)) !== 0,
    });
  }

  const strumOverrides: DecodedStrumOverride[] = [];
  for (let i = 0; i < strumCount; i++) {
    strumOverrides.push({
      offsetX: view.getFloat32(cursor, true),
      offsetY: view.getFloat32(cursor + 4, true),
      angle: view.getFloat32(cursor + 8, true),
      scale: view.getFloat32(cursor + 12, true),
      alpha: view.getFloat32(cursor + 16, true),
    });
    cursor += BINARY_GAMEPLAY_STRUM_BYTES;
  }

  const decoder = new TextDecoder('utf-8');
  const readStr = () => {
    if (cursor + 2 > bytes.byteLength) {
      throw new Error('String UTF-8 truncada en paquete BFGP');
    }
    const len = view.getUint16(cursor, true);
    cursor += 2;
    if (cursor + len > bytes.byteLength) {
      throw new Error('Longitud de string UTF-8 excede el buffer');
    }
    const text = decoder.decode(bytes.subarray(cursor, cursor + len));
    cursor += len;
    return text;
  };

  const dynamicItems: DecodedDynamicItem[] = [];
  for (let i = 0; i < dynCount; i++) {
    const isText = bytes[cursor] !== 0;
    const isHud = bytes[cursor + 1] !== 0;
    const visible = bytes[cursor + 2] !== 0;
    const x = view.getFloat32(cursor + 4, true);
    const y = view.getFloat32(cursor + 8, true);
    const width = view.getFloat32(cursor + 12, true);
    const height = view.getFloat32(cursor + 16, true);
    const opacity = view.getFloat32(cursor + 20, true);
    const angle = view.getFloat32(cursor + 24, true);
    const colorArgb = view.getUint32(cursor + 28, true);
    cursor += 32;
    const text = readStr();
    dynamicItems.push({ isText, isHud, visible, x, y, width, height, opacity, angle, colorArgb, text });
  }

  const hasHudStrings = (flags & (1 << 5)) !== 0;
  let lastJudgement: string | undefined;
  let countdownLabel: string | undefined;
  let scriptError: string | undefined;
  let scriptLog: string | undefined;
  let dialogue: DecodedBinaryDialogue | undefined;

  if (hasHudStrings) {
    lastJudgement = readStr();
    countdownLabel = readStr();
    scriptError = readStr();
    scriptLog = readStr();
    const dlgActive = (flags & BFGP_FLAG_DIALOGUE_ACTIVE) !== 0;
    if (dlgActive && cursor + 29 <= bytes.byteLength) {
      const lineIndex = view.getUint32(cursor, true);
      const totalLines = view.getUint32(cursor + 4, true);
      const skipAllowed = bytes[cursor + 8] !== 0;
      const speed = view.getFloat32(cursor + 9, true);
      cursor += 13;
      const speaker = readStr();
      const displayName = readStr();
      const side = readStr();
      const expression = readStr();
      const boxState = readStr();
      const sound = readStr();
      const text = readStr();
      const rawEntityId = readStr();
      dialogue = {
        lineIndex,
        totalLines,
        skipAllowed,
        speed,
        speaker,
        displayName,
        side,
        expression,
        boxState,
        sound,
        text,
        portraitEntityId: rawEntityId.length > 0 ? rawEntityId : null,
      };
    }
  }

  const videoMask = decodeBfgpVideoMask(masks);
  let videoMuteAudio: boolean | undefined;
  let videoLoop: boolean | undefined;
  let videoFit16_9: boolean | undefined;
  let videoVolume: number | undefined;
  let videoNonce: number | undefined;
  let videoFilePath: string | undefined;
  let videoClipId: string | undefined;
  let preloadVideoNonce: number | undefined;
  let preloadVideoPath: string | undefined;
  let preloadVideoId: string | undefined;

  if (videoMask.hasVideoPacket) {
    if (cursor + 18 > bytes.byteLength) {
      throw new Error('Paquete de video BFGP truncado');
    }
    videoNonce = view.getUint32(cursor, true);
    const vExt = bytes[cursor + 4];
    videoMuteAudio = (vExt & 1) !== 0;
    videoLoop = (vExt & (1 << 1)) !== 0;
    videoFit16_9 = (vExt & (1 << 2)) !== 0;
    videoVolume = bytes[cursor + 5] / 255;
    preloadVideoNonce = view.getUint32(cursor + 6, true);
    cursor += 10;
    videoFilePath = readStr();
    videoClipId = readStr();
    preloadVideoPath = readStr();
    preloadVideoId = readStr();
  }

  const hasHealthBarPacket = ((masks >>> 0) & BFGP_MASK_HAS_HB_PACKET) !== 0;
  let healthBarVisible: boolean | undefined;
  let healthBarScriptOppColor: boolean | undefined;
  let healthBarScriptPlrColor: boolean | undefined;
  let healthBarAlpha: number | undefined;
  let healthBarOffsetX: number | undefined;
  let healthBarOffsetY: number | undefined;
  let opponentHealthBarColorArgb: number | undefined;
  let playerHealthBarColorArgb: number | undefined;

  if (hasHealthBarPacket) {
    if (cursor + 21 > bytes.byteLength) {
      throw new Error('Paquete de barra de vida BFGP truncado');
    }
    const hbFlags = bytes[cursor];
    healthBarVisible = (hbFlags & 1) !== 0;
    healthBarScriptOppColor = (hbFlags & (1 << 1)) !== 0;
    healthBarScriptPlrColor = (hbFlags & (1 << 2)) !== 0;
    healthBarAlpha = view.getFloat32(cursor + 1, true);
    healthBarOffsetX = view.getFloat32(cursor + 5, true);
    healthBarOffsetY = view.getFloat32(cursor + 9, true);
    opponentHealthBarColorArgb = view.getUint32(cursor + 13, true);
    playerHealthBarColorArgb = view.getUint32(cursor + 17, true);
    cursor += 21;
  }

  const splashLanesMask = (masks >>> 20) & 0xf;
  let splashLane = 0;
  if (splashLanesMask !== 0) {
    for (let laneIdx = 0; laneIdx < 4; laneIdx++) {
      if ((splashLanesMask & (1 << laneIdx)) !== 0) {
        splashLane = laneIdx;
        break;
      }
    }
  }

  return {
    active: (flags & 1) !== 0,
    downscroll: (flags & (1 << 1)) !== 0,
    paused: (flags & (1 << 2)) !== 0,
    finished: (flags & (1 << 3)) !== 0,
    controlMode: (flags & (1 << 4)) !== 0 ? 'classic_hitbox' : 'tap_arrows',
    hasHudStrings,
    hudVisible: (flags & (1 << 6)) !== 0,
    flashOverHud: (flags & (1 << 7)) !== 0,
    vignetteOverHud: (flags & (1 << 14)) !== 0,
    dialogueActive: (flags & (1 << 15)) !== 0,
    arrowsVisible: (flags & (1 << 8)) === 0,
    arrowsOpacity: 1 - (((flags >>> 24) & 0xff) / 255),
    screenBlackoutAlpha: ((flags >>> 16) & 0xff) / 255,
    hudRevision,
    holdingLanesMask: masks & 0xff,
    opponentHoldingLanesMask: (masks >>> 8) & 0xff,
    lastRatingCode: (masks >>> 16) & 0xf,
    splashLane,
    splashLanesMask,
    countdownStage,
    countdownProgress,
    songPosMs,
    durationMs,
    scrollSpeed,
    activeBpm,
    beatPhase,
    flashColorArgb,
    flashAlpha,
    vignetteColorArgb,
    vignetteAlpha,
    vignetteWidth,
    vignettePulse,
    activePlayerIdx,
    activeOpponentIdx,
    cameraZoom,
    cameraShake,
    cameraX,
    cameraY,
    virtualWidth,
    virtualHeight,
    health,
    hits,
    score,
    combo,
    maxCombo,
    misses,
    accuracyPct,
    hudOpacity,
    hudZoom,
    ratingEventId,
    splashEventId,
    hasVideoPacket: videoMask.hasVideoPacket,
    videoActive: videoMask.videoActive,
    videoPhase: videoMask.videoPhase,
    videoLayer: videoMask.videoLayer,
    videoPauseSong: videoMask.videoPauseSong,
    videoSkipAllowed: videoMask.videoSkipAllowed,
    videoMuteAudio,
    videoLoop,
    videoFit16_9,
    videoVolume,
    videoNonce,
    videoFilePath,
    videoClipId,
    preloadVideoNonce,
    preloadVideoPath,
    preloadVideoId,
    hasHealthBarPacket,
    healthBarVisible,
    healthBarScriptOppColor,
    healthBarScriptPlrColor,
    healthBarAlpha,
    healthBarOffsetX,
    healthBarOffsetY,
    opponentHealthBarColorArgb,
    playerHealthBarColorArgb,
    entities,
    visibleNotes,
    strumOverrides,
    dynamicItems,
    lastJudgement,
    countdownLabel,
    scriptError,
    scriptLog,
    dialogue,
  };
}

export function clampEntityScale(scale: number): number {
  if (!Number.isFinite(scale)) return 1.0;
  return Math.min(6.0, Math.max(0.05, scale));
}

export interface ProjectSummaryItem {
  id: string;
  name: string;
  updatedAtMs: number;
  isActive: boolean;
}

export function sortProjectSummaries<T extends ProjectSummaryItem>(projects: T[]): T[] {
  return [...projects].sort((a, b) => {
    if (a.isActive !== b.isActive) return a.isActive ? -1 : 1;
    if (b.updatedAtMs !== a.updatedAtMs) return b.updatedAtMs - a.updatedAtMs;
    return a.name.localeCompare(b.name);
  });
}

export const STREAM_RING_FRAMES = 131_072;
export const STREAM_RING_BYTES = STREAM_RING_FRAMES * 4;

export interface AudioTrackRamSpec {
  frameCount: number;
  muted: boolean;
}

export interface MergedAudioRamEstimate {
  mergedTracks: number;
  sourceRamBytes: number;
  streamRingBytes: number;
  estimatedRamSavedKb: number;
}

/**
 * Estima la memoria PCM ahorrada al fusionar 1–3 pistas (almacenadas en estéreo i16 = 4 bytes/frame)
 * en un único WAV en disco leído por un buffer circular SPSC de 512 KB (`STREAM_RING_BYTES`).
 */
export function estimateMergedAudioRamSavings(
  tracks: AudioTrackRamSpec[],
): MergedAudioRamEstimate {
  let mergedTracks = 0;
  let sourceRamBytes = 0;

  for (const track of tracks.slice(0, 3)) {
    const frames = Math.max(0, Math.floor(track.frameCount));
    if (frames <= 0) continue;
    sourceRamBytes += frames * 4;
    if (!track.muted) {
      mergedTracks += 1;
    }
  }

  const streamRingBytes = mergedTracks > 0 ? STREAM_RING_BYTES : 0;
  const savedBytes = Math.max(0, sourceRamBytes - streamRingBytes);

  return {
    mergedTracks,
    sourceRamBytes,
    streamRingBytes,
    estimatedRamSavedKb: Math.floor(savedBytes / 1024),
  };
}

export type CameraFollowMode = 'fixed' | 'beats' | 'sections';
export type CameraTargetKind = 'fixed' | 'player' | 'opponent' | 'gf' | 'entity';

export interface StageCameraSlotSpec {
  index: number;
  name: string;
  targetKind: CameraTargetKind;
  targetEntityId?: string | null;
  x: number;
  y: number;
  zoom: number;
  smoothSpeed: number;
  panStrength: number;
}

export interface StageCameraConfigSpec {
  enabled: boolean;
  baseX: number;
  baseY: number;
  baseZoom: number;
  followMode: CameraFollowMode;
  followIntervalBeats: number;
  smoothSpeed: number;
  panStrength: number;
  activeCameraIndex?: number;
  clampToBackground?: boolean;
  vignetteEnabled?: boolean;
  vignetteColor?: string;
  vignetteAlpha?: number;
  vignetteWidth?: number;
  vignettePulse?: number;
  vignetteOverHud?: boolean;
  cameras?: StageCameraSlotSpec[];
}

export interface CameraCaptureBox {
  centerX: number;
  centerY: number;
  width: number;
  height: number;
  zoom: number;
}

/**
 * Construye las 3 ranuras base predeterminadas del sistema multicámara:
 * Cam 0 (Fija inicial), Cam 1 (Jugador) y Cam 2 (Enemigo).
 */
export function defaultStageCameraSlots(
  baseX = 640,
  baseY = 360,
  baseZoom = 1.0,
  smoothSpeed = 6.0,
): StageCameraSlotSpec[] {
  const clampZoom = Math.min(2.5, Math.max(0.35, Number.isFinite(baseZoom) ? baseZoom : 1.0));
  const clampSmooth = Math.min(20, Math.max(1, Number.isFinite(smoothSpeed) ? smoothSpeed : 6.0));
  return [
    {
      index: 0,
      name: 'Cam 0 · Inicial Fija',
      targetKind: 'fixed',
      targetEntityId: null,
      x: Math.min(2600, Math.max(-1000, Number.isFinite(baseX) ? baseX : 640)),
      y: Math.min(1800, Math.max(-1000, Number.isFinite(baseY) ? baseY : 360)),
      zoom: clampZoom,
      smoothSpeed: clampSmooth,
      panStrength: 0.0,
    },
    {
      index: 1,
      name: 'Cam 1 · Jugador',
      targetKind: 'player',
      targetEntityId: null,
      x: 0,
      y: -24,
      zoom: clampZoom,
      smoothSpeed: clampSmooth,
      panStrength: 1.0,
    },
    {
      index: 2,
      name: 'Cam 2 · Enemigo',
      targetKind: 'opponent',
      targetEntityId: null,
      x: 0,
      y: -24,
      zoom: clampZoom,
      smoothSpeed: clampSmooth,
      panStrength: 1.0,
    },
  ];
}

/**
 * Calcula el rectángulo lógico de captura de la cámara en el espacio virtual (1280×720).
 * Agrandar la caja de captura reduce `zoom` (aleja cámara); achicarla aumenta `zoom` (acerca cámara).
 */
export function computeCameraCaptureBox(
  baseX: number,
  baseY: number,
  baseZoom: number,
  virtualWidth = 1280,
  virtualHeight = 720,
): CameraCaptureBox {
  const safeZoom = Math.min(2.5, Math.max(0.35, Number.isFinite(baseZoom) ? baseZoom : 1.0));
  return {
    centerX: Math.min(2600, Math.max(-1000, Number.isFinite(baseX) ? baseX : 640)),
    centerY: Math.min(1800, Math.max(-1000, Number.isFinite(baseY) ? baseY : 360)),
    width: virtualWidth / safeZoom,
    height: virtualHeight / safeZoom,
    zoom: safeZoom,
  };
}

export type BackgroundBounds = [number, number, number, number];

/**
 * Calcula los límites `[minX, minY, maxX, maxY]` del fondo del escenario.
 * Espejo exacto de `StageScene::compute_background_bounds`.
 */
export function computeBackgroundBounds(
  entities: Array<{
    role: EntityRole;
    x: number;
    y: number;
    width?: number;
    height?: number;
    scale?: number;
    opacity?: number;
    visible: boolean;
  }>,
): BackgroundBounds | null {
  let candidates = entities.filter(
    (e) => e.role === 'background' && e.visible && (e.opacity ?? 1) > 0.01,
  );
  if (candidates.length === 0) {
    candidates = entities.filter((e) => e.role === 'background');
  }
  if (candidates.length === 0) return null;

  const sized = candidates.filter((e) => typeof e.width === 'number' && typeof e.height === 'number');
  if (sized.length === 0) return null;

  const largeOnly = sized.filter((e) => {
    const sc = e.scale ?? 1;
    return Math.abs((e.width ?? 0) * sc) >= 320 && Math.abs((e.height ?? 0) * sc) >= 180;
  });
  const chosen = largeOnly.length > 0 ? largeOnly : sized;

  let minX = Number.POSITIVE_INFINITY;
  let minY = Number.POSITIVE_INFINITY;
  let maxX = Number.NEGATIVE_INFINITY;
  let maxY = Number.NEGATIVE_INFINITY;
  for (const bg of chosen) {
    const sc = bg.scale ?? 1;
    const hw = Math.abs((bg.width ?? 0) * sc) * 0.5;
    const hh = Math.abs((bg.height ?? 0) * sc) * 0.5;
    minX = Math.min(minX, bg.x - hw);
    maxX = Math.max(maxX, bg.x + hw);
    minY = Math.min(minY, bg.y - hh);
    maxY = Math.max(maxY, bg.y + hh);
  }

  return Number.isFinite(minX) && Number.isFinite(minY) && maxX > minX && maxY > minY
    ? [minX, minY, maxX, maxY]
    : null;
}

/**
 * Restringe `(x, y)` al rectángulo cubierto por el fondo según el `zoom` activo,
 * evitando mostrar bordes negros fuera del escenario.
 */
export function clampCameraToBackground(params: {
  x: number;
  y: number;
  zoom: number;
  bounds: BackgroundBounds | null;
  virtualWidth?: number;
  virtualHeight?: number;
}): { x: number; y: number } {
  const cx = Math.min(2600, Math.max(-1000, Number.isFinite(params.x) ? params.x : 640));
  const cy = Math.min(1800, Math.max(-1000, Number.isFinite(params.y) ? params.y : 360));
  if (!params.bounds) return { x: cx, y: cy };

  const [minX, minY, maxX, maxY] = params.bounds;
  const z = Math.min(2.5, Math.max(0.35, Number.isFinite(params.zoom) ? params.zoom : 1.0));
  const halfVw = (Math.max(320, params.virtualWidth ?? 1280) * 0.5) / z;
  const halfVh = (Math.max(180, params.virtualHeight ?? 720) * 0.5) / z;

  const clampedX =
    minX + halfVw <= maxX - halfVw
      ? Math.min(maxX - halfVw, Math.max(minX + halfVw, cx))
      : (minX + maxX) * 0.5;
  const clampedY =
    minY + halfVh <= maxY - halfVh
      ? Math.min(maxY - halfVh, Math.max(minY + halfVh, cy))
      : (minY + maxY) * 0.5;

  return {
    x: Math.min(2600, Math.max(-1000, clampedX)),
    y: Math.min(1800, Math.max(-1000, clampedY)),
  };
}

/**
 * Resuelve `(x, y, zoom, smoothSpeed)` efectivos en escena para una ranura de cámara (`Cam 0/1/2/3+`).
 * Espejo exacto de `StageScene::resolve_slot_against_entities` en `pulse_core::stage`.
 */
export function resolveCameraSlotTarget(params: {
  camera: StageCameraConfigSpec;
  entities: Array<{
    id: string;
    displayName?: string;
    role: EntityRole;
    x: number;
    y: number;
    width?: number;
    height?: number;
    scale?: number;
    opacity?: number;
    visible: boolean;
    cameraOffset?: [number, number];
  }>;
  slotIndex: number;
  activePlayerId?: string;
  activeOpponentId?: string;
}): { x: number; y: number; zoom: number; smoothSpeed: number } {
  const { camera, entities, slotIndex, activePlayerId = '', activeOpponentId = '' } = params;
  const slots =
    camera.cameras && camera.cameras.length > 0
      ? camera.cameras
      : defaultStageCameraSlots(camera.baseX, camera.baseY, camera.baseZoom, camera.smoothSpeed);

  const clampBg = camera.clampToBackground !== false;
  const bgBounds = clampBg ? computeBackgroundBounds(entities) : null;

  const cam0 = slots[0]?.targetKind === 'fixed' ? slots[0] : null;
  const cam0X = cam0 ? cam0.x : camera.baseX;
  const cam0Y = cam0 ? cam0.y : camera.baseY;
  const slot = slots[slotIndex] ?? slots[0];
  if (!slot) {
    const z = Math.min(2.5, Math.max(0.35, camera.baseZoom));
    const pt = clampBg
      ? clampCameraToBackground({ x: camera.baseX, y: camera.baseY, zoom: z, bounds: bgBounds })
      : {
          x: Math.min(2600, Math.max(-1000, camera.baseX)),
          y: Math.min(1800, Math.max(-1000, camera.baseY)),
        };
    return {
      x: pt.x,
      y: pt.y,
      zoom: z,
      smoothSpeed: Math.min(20, Math.max(1, camera.smoothSpeed)),
    };
  }

  const zoom = Math.min(2.5, Math.max(0.35, Number.isFinite(slot.zoom) ? slot.zoom : 1.0));
  const smoothSpeed = Math.min(20, Math.max(1, Number.isFinite(slot.smoothSpeed) ? slot.smoothSpeed : 6.0));
  let rawX: number;
  let rawY: number;

  if (slot.targetKind === 'fixed') {
    rawX = Math.min(2600, Math.max(-1000, slot.x));
    rawY = Math.min(1800, Math.max(-1000, slot.y));
  } else {
    let anchor: (typeof entities)[number] | undefined;
    if (slot.targetKind === 'player') {
      anchor =
        (activePlayerId ? entities.find((e) => e.id === activePlayerId) : undefined) ??
        entities.find((e) => e.role === 'player' && e.visible) ??
        entities.find((e) => e.role === 'player');
    } else if (slot.targetKind === 'opponent') {
      anchor =
        (activeOpponentId ? entities.find((e) => e.id === activeOpponentId) : undefined) ??
        entities.find((e) => e.role === 'opponent' && e.visible) ??
        entities.find((e) => e.role === 'opponent');
    } else if (slot.targetKind === 'gf') {
      anchor =
        entities.find(
          (e) =>
            e.role === 'decoration' &&
            (e.id.toLowerCase() === 'stage_speakers' ||
              e.id.toLowerCase().includes('gf') ||
              (e.displayName ?? '').toLowerCase().includes('cabina')),
        ) ?? entities.find((e) => e.role === 'decoration' && e.visible);
    } else if (slot.targetKind === 'entity') {
      anchor =
        (slot.targetEntityId ? entities.find((e) => e.id === slot.targetEntityId) : undefined) ??
        entities[0];
    }

    if (!anchor) {
      rawX = Math.min(2600, Math.max(-1000, cam0X + slot.x));
      rawY = Math.min(1800, Math.max(-1000, cam0Y + slot.y));
    } else {
      const camOff = anchor.cameraOffset ?? [0, 0];
      const destX = anchor.x + camOff[0] + slot.x;
      const destY = anchor.y + camOff[1] + slot.y;
      const pan = Math.min(1, Math.max(0, Number.isFinite(slot.panStrength) ? slot.panStrength : 1.0));
      rawX = Math.min(2600, Math.max(-1000, cam0X + (destX - cam0X) * pan));
      rawY = Math.min(1800, Math.max(-1000, cam0Y + (destY - cam0Y) * pan));
    }
  }

  const finalPt = clampBg
    ? clampCameraToBackground({ x: rawX, y: rawY, zoom, bounds: bgBounds })
    : { x: rawX, y: rawY };
  return {
    x: finalPt.x,
    y: finalPt.y,
    zoom,
    smoothSpeed,
  };
}

export type ParsedChartCameraAction =
  | {
      kind: 'select_camera';
      slot: number | null;
      focusGf: boolean;
      offsetX: number;
      offsetY: number;
      zoom: number | null;
      durationSec: number;
      ease: string;
    }
  | {
      kind: 'follow_pos';
      x: number;
      y: number;
      zoom: number | null;
      durationSec: number;
      ease: string;
    }
  | { kind: 'clear_follow_pos' }
  | {
      kind: 'set_zoom';
      zoom: number;
      isDirectStage: boolean;
      durationSec: number;
      ease: string;
    }
  | {
      kind: 'add_zoom_bump';
      camZoomAdd: number;
      hudZoomAdd: number;
    }
  | {
      kind: 'set_vignette';
      enabled: boolean;
      colorHex: string | null;
      alpha: number | null;
      width: number | null;
      pulse: number | null;
      overHud: boolean | null;
      durationSec: number;
      ease: string;
    };

/**
 * Interpreta eventos de cámara directos del `chart.json`
 * (`Switch Camera`, `FocusCamera` V-Slice, `ZoomCamera`, `Camera Follow Pos`, `Add Camera Zoom`, `Camera Movement` Codename).
 * Espejo exacto de `pulse_core::chart::parse_chart_camera_event`.
 */
export function parseChartCameraEvent(params: {
  name: string;
  value1: string;
  value2: string;
  activeBpm?: number;
}): ParsedChartCameraAction | null {
  const lower = params.name.trim().toLowerCase();
  const v1 = params.value1.trim();
  const v2 = params.value2.trim();
  const safeBpm = Math.max(40, Number.isFinite(params.activeBpm) ? (params.activeBpm as number) : 120);
  const stepSec = 60 / safeBpm / 4;

  const parseKv = (raw: string): Array<[string, string]> =>
    raw
      .split(';')
      .map((part) => part.trim())
      .filter((part) => part.includes('='))
      .map((part) => {
        const idx = part.indexOf('=');
        return [part.slice(0, idx).trim().toLowerCase(), part.slice(idx + 1).trim()];
      });

  if (
    lower === 'switch camera' ||
    lower === 'camera slot' ||
    lower === 'set camera' ||
    lower === 'cambiar camara' ||
    lower === 'cambiar cámara'
  ) {
    if (/^-?\d+$/.test(v1)) {
      const slotNum = Math.max(0, Number(v1));
      const z = Number(v2);
      const zoom = v2 !== '' && Number.isFinite(z) && z > 0.1 ? z : null;
      return {
        kind: 'select_camera',
        slot: slotNum,
        focusGf: false,
        offsetX: 0,
        offsetY: 0,
        zoom,
        durationSec: 0,
        ease: 'sineOut',
      };
    }

    let slot: number | null = null;
    let zoom: number | null = null;
    let dur = 0;
    let ease = 'sineOut';
    let clearLock = false;
    let fx: number | null = null;
    let fy: number | null = null;

    for (const [k, v] of parseKv(v1)) {
      if (k === 'cam' || k === 'slot' || k === 'camera') {
        const n = Number(v);
        if (Number.isFinite(n)) slot = Math.max(0, Math.round(n));
      } else if (k === 'zoom' || k === 'fov') {
        const n = Number(v);
        if (Number.isFinite(n) && n > 0.1) zoom = n;
      } else if (k === 'dur' || k === 'duration') {
        const n = Number(v);
        if (Number.isFinite(n)) dur = Math.max(0, n);
      } else if (k === 'ease' && v) {
        ease = v;
      } else if (k === 'x') {
        const n = Number(v);
        if (Number.isFinite(n)) fx = n;
      } else if (k === 'y') {
        const n = Number(v);
        if (Number.isFinite(n)) fy = n;
      } else if (k === 'clear' || k === 'unlock') {
        clearLock = v === '1' || v === 'true' || v === 'yes' || v === 'si';
      }
    }

    if (v2) {
      for (const [k, v] of parseKv(v2)) {
        if (k === 'zoom' || k === 'fov') {
          const n = Number(v);
          if (Number.isFinite(n) && n > 0.1) zoom = n;
        } else if (k === 'dur' || k === 'duration') {
          const n = Number(v);
          if (Number.isFinite(n)) dur = Math.max(0, n);
        } else if (k === 'ease' && v) {
          ease = v;
        }
      }
      if (zoom === null && !v2.includes('=')) {
        const n = Number(v2);
        if (Number.isFinite(n) && n > 0.1) zoom = n;
      }
    }

    if (clearLock && slot === null && fx === null && fy === null) {
      return { kind: 'clear_follow_pos' };
    }
    if (fx !== null && fy !== null && slot === null) {
      return { kind: 'follow_pos', x: fx, y: fy, zoom, durationSec: dur, ease };
    }
    return {
      kind: 'select_camera',
      slot: slot ?? 0,
      focusGf: false,
      offsetX: fx ?? 0,
      offsetY: fy ?? 0,
      zoom,
      durationSec: dur,
      ease,
    };
  }

  if (lower === 'camera follow pos' || lower === 'camerafollowpos') {
    if (!v1 && !v2) return { kind: 'clear_follow_pos' };
    const x = Number(v1);
    const y = Number(v2);
    if (!v1 || !v2 || !Number.isFinite(x) || !Number.isFinite(y)) return null;
    return { kind: 'follow_pos', x, y, zoom: null, durationSec: 0, ease: 'sineOut' };
  }

  if (lower === 'add camera zoom' || lower === 'addcamera zoom' || lower === 'add cam zoom') {
    const c = v1 === '' ? 0.015 : Number(v1);
    const h = v2 === '' ? 0.03 : Number(v2);
    return {
      kind: 'add_zoom_bump',
      camZoomAdd: Number.isFinite(c) ? c : 0.015,
      hudZoomAdd: Number.isFinite(h) ? h : 0.03,
    };
  }

  if (lower === 'focuscamera' || lower === 'focus camera') {
    if (v1.startsWith('{')) {
      try {
        const obj = JSON.parse(v1) as Record<string, unknown>;
        const explicitCam = asFiniteNumber(obj.cam ?? obj.slot);
        const charIdRaw = asFiniteNumber(obj.char);
        const charId = charIdRaw !== null ? Math.round(charIdRaw) : null;
        const ox = asFiniteNumber(obj.x) ?? 0;
        const oy = asFiniteNumber(obj.y) ?? 0;
        const durSteps = Math.max(0, asFiniteNumber(obj.duration) ?? 0);
        const ease = typeof obj.ease === 'string' && obj.ease.trim() ? obj.ease : 'sineOut';
        const rawZoom = asFiniteNumber(obj.zoom);
        const zoom = rawZoom !== null && rawZoom > 0.1 ? rawZoom : null;
        const durationSec = durSteps > 0 ? durSteps * stepSec : 0;

        if (explicitCam !== null && explicitCam >= 0) {
          return {
            kind: 'select_camera',
            slot: Math.round(explicitCam),
            focusGf: false,
            offsetX: ox,
            offsetY: oy,
            zoom,
            durationSec,
            ease,
          };
        }

        if (charId === 0) {
          return {
            kind: 'select_camera',
            slot: 1,
            focusGf: false,
            offsetX: ox,
            offsetY: oy,
            zoom,
            durationSec,
            ease,
          };
        }
        if (charId === 1) {
          return {
            kind: 'select_camera',
            slot: 2,
            focusGf: false,
            offsetX: ox,
            offsetY: oy,
            zoom,
            durationSec,
            ease,
          };
        }
        if (charId === 2) {
          return {
            kind: 'select_camera',
            slot: null,
            focusGf: true,
            offsetX: ox,
            offsetY: oy,
            zoom,
            durationSec,
            ease,
          };
        }
        if (charId === -1 && Math.abs(ox) < 0.01 && Math.abs(oy) < 0.01 && obj.x === undefined) {
          return {
            kind: 'select_camera',
            slot: 0,
            focusGf: false,
            offsetX: 0,
            offsetY: 0,
            zoom,
            durationSec,
            ease,
          };
        }
        return { kind: 'follow_pos', x: ox, y: oy, zoom, durationSec, ease };
      } catch {
        return null;
      }
    }

    const s = v1.toLowerCase();
    if (s === '0' || s === 'bf' || s === 'boyfriend' || s === 'player' || s === 'jugador') {
      return {
        kind: 'select_camera',
        slot: 1,
        focusGf: false,
        offsetX: 0,
        offsetY: 0,
        zoom: null,
        durationSec: 0,
        ease: 'sineOut',
      };
    }
    if (s === '1' || s === 'dad' || s === 'opponent' || s === 'enemigo' || s === 'rival') {
      return {
        kind: 'select_camera',
        slot: 2,
        focusGf: false,
        offsetX: 0,
        offsetY: 0,
        zoom: null,
        durationSec: 0,
        ease: 'sineOut',
      };
    }
    if (s === '2' || s === 'gf' || s === 'girlfriend') {
      return {
        kind: 'select_camera',
        slot: null,
        focusGf: true,
        offsetX: 0,
        offsetY: 0,
        zoom: null,
        durationSec: 0,
        ease: 'sineOut',
      };
    }
    if (s === '-1' || s === 'cam0' || s === 'stage') {
      return {
        kind: 'select_camera',
        slot: 0,
        focusGf: false,
        offsetX: 0,
        offsetY: 0,
        zoom: null,
        durationSec: 0,
        ease: 'sineOut',
      };
    }
    return null;
  }

  if (lower === 'zoomcamera' || lower === 'zoom camera') {
    if (v1.startsWith('{')) {
      try {
        const obj = JSON.parse(v1) as Record<string, unknown>;
        const zoom = asFiniteNumber(obj.zoom);
        if (zoom === null) return null;
        const durSteps = Math.max(0, asFiniteNumber(obj.duration) ?? 4);
        const mode = typeof obj.mode === 'string' ? obj.mode : 'direct';
        const ease = typeof obj.ease === 'string' && obj.ease.trim() ? obj.ease : 'sineOut';
        return {
          kind: 'set_zoom',
          zoom,
          isDirectStage: mode.toLowerCase() === 'stage',
          durationSec: durSteps * stepSec,
          ease,
        };
      } catch {
        return null;
      }
    }
    const zoom = Number(v1);
    if (!v1 || !Number.isFinite(zoom) || zoom <= 0.1) return null;
    const dur = Number(v2);
    return {
      kind: 'set_zoom',
      zoom,
      isDirectStage: false,
      durationSec: v2 && Number.isFinite(dur) && dur >= 0 ? dur : 0,
      ease: 'sineOut',
    };
  }

  if (lower === 'camera movement' || lower === 'cameramovement') {
    const t = v1.toLowerCase();
    if (t === '1' || t === 'boyfriend' || t === 'bf' || t === 'player') {
      return {
        kind: 'select_camera',
        slot: 1,
        focusGf: false,
        offsetX: 0,
        offsetY: 0,
        zoom: null,
        durationSec: 0,
        ease: 'sineOut',
      };
    }
    if (t === '2' || t === 'gf' || t === 'girlfriend') {
      return {
        kind: 'select_camera',
        slot: null,
        focusGf: true,
        offsetX: 0,
        offsetY: 0,
        zoom: null,
        durationSec: 0,
        ease: 'sineOut',
      };
    }
    return {
      kind: 'select_camera',
      slot: 2,
      focusGf: false,
      offsetX: 0,
      offsetY: 0,
      zoom: null,
      durationSec: 0,
      ease: 'sineOut',
    };
  }

  if (
    lower === 'camera vignette' ||
    lower === 'side glow' ||
    lower === 'vignette' ||
    lower === 'camera side glow' ||
    lower === 'brillo lateral' ||
    lower === 'viñeta camara' ||
    lower === 'viñeta cámara' ||
    lower === 'viñeta'
  ) {
    let enabled = true;
    let colorHex: string | null = null;
    let alpha: number | null = null;
    let width: number | null = null;
    let pulse: number | null = null;
    let overHud: boolean | null = null;
    let durationSec = 0.35;
    let ease = 'sineOut';

    const offSet = new Set(['off', 'hide', 'clear', 'none', 'false', '0', 'ocultar', 'apagar', 'desaparecer']);
    const onSet = new Set(['on', 'show', 'appear', 'true', '1', 'mostrar', 'aparecer']);
    const v1Lower = v1.toLowerCase();
    if (offSet.has(v1Lower)) {
      enabled = false;
      alpha = 0;
    } else if (v1 && !v1.includes('=')) {
      colorHex = v1.startsWith('#') ? v1 : `#${v1}`;
    }

    const v1Pairs = parseKv(v1);
    const v2Pairs = parseKv(v2);
    if (v2Pairs.length === 0 && v2) {
      const v2Lower = v2.toLowerCase();
      if (offSet.has(v2Lower)) {
        enabled = false;
        alpha = 0;
      } else {
        const num = Number(v2);
        if (Number.isFinite(num)) {
          const clamped = Math.min(1, Math.max(0, num));
          alpha = clamped;
          if (clamped <= 0.005) enabled = false;
        }
      }
    }

    for (const [k, v] of [...v1Pairs, ...v2Pairs]) {
      if (k === 'action' || k === 'mode' || k === 'state') {
        const m = v.toLowerCase();
        if (offSet.has(m)) {
          enabled = false;
          alpha = 0;
        } else if (onSet.has(m)) {
          enabled = true;
        }
      } else if ((k === 'color' || k === 'hex' || k === 'tint') && v) {
        colorHex = v.startsWith('#') ? v : `#${v}`;
      } else if (k === 'alpha' || k === 'intensity' || k === 'opacity' || k === 'intensidad') {
        const a = Number(v);
        if (Number.isFinite(a)) {
          const clamped = Math.min(1, Math.max(0, a));
          alpha = clamped;
          if (clamped <= 0.005) enabled = false;
        }
      } else if (k === 'width' || k === 'size' || k === 'ancho') {
        const w = Number(v);
        if (Number.isFinite(w)) width = Math.min(0.5, Math.max(0.05, w));
      } else if (k === 'pulse' || k === 'pulso' || k === 'beat') {
        const p = Number(v);
        if (Number.isFinite(p)) pulse = Math.min(1, Math.max(0, p));
      } else if (k === 'hud' || k === 'overhud' || k === 'over_hud') {
        const m = v.toLowerCase();
        overHud = m === '1' || m === 'true' || m === 'si' || m === 'sí' || m === 'yes';
      } else if (k === 'dur' || k === 'duration') {
        const d = Number(v);
        if (Number.isFinite(d) && d >= 0) durationSec = Math.min(15, d);
      } else if (k === 'ease' && v) {
        ease = v;
      }
    }

    if (!enabled) alpha = 0;
    return {
      kind: 'set_vignette',
      enabled,
      colorHex,
      alpha,
      width,
      pulse,
      overHud,
      durationSec,
      ease,
    };
  }

  return null;
}

/**
 * Genera el bloque de configuración sincronizado dentro de `camera_system.lua`.
 */
export function renderCameraLuaConfigBlock(cfg: StageCameraConfigSpec): string {
  const slots =
    cfg.cameras && cfg.cameras.length >= 3
      ? cfg.cameras
      : defaultStageCameraSlots(cfg.baseX, cfg.baseY, cfg.baseZoom, cfg.smoothSpeed);
  const activeIdx = Math.max(0, Math.min(slots.length - 1, Math.round(cfg.activeCameraIndex ?? 0)));
  const vigEnabled = cfg.vignetteEnabled ?? false;
  const vigColor = (cfg.vignetteColor ?? '#EF4444').replace(/\\/g, '\\\\').replace(/"/g, '\\"');
  const vigAlpha = Math.min(1, Math.max(0, Number.isFinite(cfg.vignetteAlpha) ? (cfg.vignetteAlpha as number) : 0.58));
  const vigWidth = Math.min(0.5, Math.max(0.05, Number.isFinite(cfg.vignetteWidth) ? (cfg.vignetteWidth as number) : 0.24));
  const vigPulse = Math.min(1, Math.max(0, Number.isFinite(cfg.vignettePulse) ? (cfg.vignettePulse as number) : 0.35));
  const vigOverHud = cfg.vignetteOverHud ?? false;
  const slotLines = slots.map(
    (s) =>
      `--   Cam ${s.index}: ${s.name} (target=${s.targetKind}, x=${s.x.toFixed(0)}, y=${s.y.toFixed(0)}, zoom=${s.zoom.toFixed(2)})`,
  );
  return [
    '-- [CAM_CFG_START]',
    `local CAM_ENABLED = ${cfg.enabled ? 'true' : 'false'}`,
    `local CAM_BASE_X = ${cfg.baseX.toFixed(1)}`,
    `local CAM_BASE_Y = ${cfg.baseY.toFixed(1)}`,
    `local CAM_BASE_ZOOM = ${cfg.baseZoom.toFixed(3)}`,
    `local CAM_MODE = "${cfg.followMode}"`,
    `local CAM_INTERVAL_BEATS = ${Math.max(1, Math.min(32, Math.round(cfg.followIntervalBeats)))}`,
    `local CAM_SMOOTH = ${cfg.smoothSpeed.toFixed(2)}`,
    `local CAM_PAN_STRENGTH = ${cfg.panStrength.toFixed(2)}`,
    `local CAM_ACTIVE_INDEX = ${activeIdx}`,
    `local CAM_CLAMP_BG = ${cfg.clampToBackground !== false ? 'true' : 'false'}`,
    `local CAM_VIGNETTE_ENABLED = ${vigEnabled ? 'true' : 'false'}`,
    `local CAM_VIGNETTE_COLOR = "${vigColor}"`,
    `local CAM_VIGNETTE_ALPHA = ${vigAlpha.toFixed(2)}`,
    `local CAM_VIGNETTE_WIDTH = ${vigWidth.toFixed(2)}`,
    `local CAM_VIGNETTE_PULSE = ${vigPulse.toFixed(2)}`,
    `local CAM_VIGNETTE_OVER_HUD = ${vigOverHud ? 'true' : 'false'}`,
    `local CAM_COUNT = ${slots.length}`,
    ...slotLines,
    '-- [CAM_CFG_END]',
  ].join('\n');
}

/**
 * Extrae parámetros editados manualmente desde `camera_system.lua` manteniendo valores válidos.
 */
export function parseCameraConfigFromLua(
  source: string,
  current: StageCameraConfigSpec,
): StageCameraConfigSpec {
  const next: StageCameraConfigSpec = {
    ...current,
    ...(current.cameras ? { cameras: current.cameras.map((c) => ({ ...c })) } : {}),
  };
  for (const line of source.split(/\r?\n/)) {
    const noComment = line.trim().split('--')[0]?.trim() ?? '';
    const eqIdx = noComment.indexOf('=');
    if (eqIdx <= 0) continue;
    const key = noComment.slice(0, eqIdx).trim().replace(/^local\s+/, '').trim();
    const val = noComment.slice(eqIdx + 1).trim();

    if (key === 'CAM_ENABLED') {
      if (/^true$/i.test(val)) next.enabled = true;
      else if (/^false$/i.test(val)) next.enabled = false;
    } else if (key === 'CAM_BASE_X') {
      const n = Number(val);
      if (Number.isFinite(n)) next.baseX = Math.min(2600, Math.max(-1000, n));
    } else if (key === 'CAM_BASE_Y') {
      const n = Number(val);
      if (Number.isFinite(n)) next.baseY = Math.min(1800, Math.max(-1000, n));
    } else if (key === 'CAM_BASE_ZOOM') {
      const n = Number(val);
      if (Number.isFinite(n)) next.baseZoom = Math.min(2.5, Math.max(0.35, n));
    } else if (key === 'CAM_MODE') {
      const clean = val.replace(/^['"]|['"]$/g, '').toLowerCase();
      next.followMode =
        clean.includes('fix') || clean === 'fija' || clean === 'cam0' || clean === 'camera0'
          ? 'fixed'
          : clean.includes('beat') || clean === '0'
            ? 'beats'
            : 'sections';
    } else if (key === 'CAM_INTERVAL_BEATS') {
      const n = Number(val);
      if (Number.isFinite(n)) next.followIntervalBeats = Math.min(32, Math.max(1, Math.round(n)));
    } else if (key === 'CAM_SMOOTH') {
      const n = Number(val);
      if (Number.isFinite(n)) next.smoothSpeed = Math.min(20, Math.max(1, n));
    } else if (key === 'CAM_PAN_STRENGTH') {
      const n = Number(val);
      if (Number.isFinite(n)) next.panStrength = Math.min(1, Math.max(0, n));
    } else if (key === 'CAM_ACTIVE_INDEX') {
      const n = Number(val);
      if (Number.isFinite(n)) {
        const maxIdx = Math.max(0, (next.cameras?.length ?? 3) - 1);
        next.activeCameraIndex = Math.min(maxIdx, Math.max(0, Math.round(n)));
      }
    } else if (key === 'CAM_CLAMP_BG') {
      if (/^true$/i.test(val)) next.clampToBackground = true;
      else if (/^false$/i.test(val)) next.clampToBackground = false;
    } else if (key === 'CAM_VIGNETTE_ENABLED') {
      if (/^true$/i.test(val)) next.vignetteEnabled = true;
      else if (/^false$/i.test(val)) next.vignetteEnabled = false;
    } else if (key === 'CAM_VIGNETTE_COLOR') {
      const clean = val.replace(/^['"]|['"]$/g, '').trim();
      if (clean) next.vignetteColor = clean;
    } else if (key === 'CAM_VIGNETTE_ALPHA') {
      const n = Number(val);
      if (Number.isFinite(n)) next.vignetteAlpha = Math.min(1, Math.max(0, n));
    } else if (key === 'CAM_VIGNETTE_WIDTH') {
      const n = Number(val);
      if (Number.isFinite(n)) next.vignetteWidth = Math.min(0.5, Math.max(0.05, n));
    } else if (key === 'CAM_VIGNETTE_PULSE') {
      const n = Number(val);
      if (Number.isFinite(n)) next.vignettePulse = Math.min(1, Math.max(0, n));
    } else if (key === 'CAM_VIGNETTE_OVER_HUD') {
      if (/^true$/i.test(val)) next.vignetteOverHud = true;
      else if (/^false$/i.test(val)) next.vignetteOverHud = false;
    }
  }
  if (next.cameras && next.cameras.length > 0) {
    next.cameras[0] = {
      ...next.cameras[0],
      x: next.baseX,
      y: next.baseY,
      zoom: next.baseZoom,
      smoothSpeed: next.smoothSpeed,
    };
  }
  return next;
}

export interface BpmSyncedIdleCadence {
  beatSec: number;
  beatInterval: 1 | 2;
  shouldTriggerBeat: boolean;
  singReturnThresholdSec: number;
}

/**
 * Calcula la cadencia del Idle sincronizado al BPM activo de `chart.json`
 * (igual que `gameplay_ops.rs`: cada 2 beats si el ciclo Idle supera 1.35 beats, si no cada beat).
 */
export function computeBpmSyncedIdleCadence(params: {
  bpm: number;
  idleDurationSec: number;
  beatIndex: number;
}): BpmSyncedIdleCadence {
  const safeBpm = Math.max(20, Math.min(400, Number.isFinite(params.bpm) ? params.bpm : 120));
  const beatSec = 60 / safeBpm;
  const beatInterval: 1 | 2 = params.idleDurationSec > beatSec * 1.35 ? 2 : 1;
  const shouldTriggerBeat = ((params.beatIndex % beatInterval) + beatInterval) % beatInterval === 0;
  const singReturnThresholdSec = Math.min(0.58, Math.max(0.28, beatSec * 0.9));
  return {
    beatSec,
    beatInterval,
    shouldTriggerBeat,
    singReturnThresholdSec,
  };
}

export type HitRatingTier = 'sick' | 'good' | 'bad' | 'miss';

export interface HitJudgementResult {
  tier: HitRatingTier;
  ratingCode: 1 | 2 | 3 | 4;
  weight: number;
  scoreDelta: number;
  triggersSplash: boolean;
}

/**
 * Clasifica un golpe del jugador por ventana temporal (Sick <= 55ms, Good <= 105ms, Bad <= 155ms)
 * y determina si detona chispas de Note Splash (solo en `sick`).
 */
export function evaluateHitJudgement(absDiffMs: number): HitJudgementResult {
  if (absDiffMs <= 55) {
    return { tier: 'sick', ratingCode: 1, weight: 1.0, scoreDelta: 350, triggersSplash: true };
  }
  if (absDiffMs <= 105) {
    return { tier: 'good', ratingCode: 2, weight: 0.75, scoreDelta: 200, triggersSplash: false };
  }
  if (absDiffMs <= 155) {
    return { tier: 'bad', ratingCode: 3, weight: 0.4, scoreDelta: 100, triggersSplash: false };
  }
  return { tier: 'miss', ratingCode: 4, weight: 0.0, scoreDelta: -50, triggersSplash: false };
}

export interface FnfHealthBarLayout {
  dividerRatio: number; // 0.0 = 100% Verde (Player gana), 1.0 = 100% Rojo (Rival gana)
  playerLosing: boolean;
  opponentLosing: boolean;
}

/**
 * Calcula la proporción roja/verde de la barra FNF y cuándo activar íconos de peligro (<20%).
 */
export function evaluateFnfHealthBar(health: number): FnfHealthBarLayout {
  const clamped = Math.min(1, Math.max(0, Number.isFinite(health) ? health : 0.5));
  return {
    dividerRatio: 1 - clamped,
    playerLosing: clamped < 0.2,
    opponentLosing: clamped > 0.8,
  };
}

export interface FileFingerprintSpec {
  fileLenBytes: number;
  modifiedEpochMs: number;
  contentHash: string;
}

export interface TextureCacheFingerprintSpec {
  entityId: string;
  tier: 'low_32bit' | 'balanced' | 'high_quality';
  file: FileFingerprintSpec;
  hasAtlas: boolean;
  entityWidth: number;
  entityHeight: number;
  entityScale: number;
}

export interface AudioSlotCacheFingerprintSpec {
  slotIndex: number;
  file: FileFingerprintSpec;
  volume: number;
  muted: boolean;
}

export interface AudioMixCacheFingerprintSpec {
  sampleRate: number;
  slots: AudioSlotCacheFingerprintSpec[];
}

export interface ScriptCacheFingerprintSpec {
  scriptId: string;
  language: 'lua' | 'ts' | 'js';
  optimizedSourceHash: string;
  artifactExists: boolean;
}

export interface CompiledSpriteTargetSpec {
  mode: 'passthrough_webp' | 'encode_lossless_webp';
  outputPath: string;
  scaleFactor: number;
}

/**
 * Calcula una huella determinista FNV-1a de 64 bits en hexadecimal (16 caracteres),
 * equivalente a `fnv1a_64_bytes` / `fnv1a_64_str` en `pulse_core::hot_compile`.
 */
export function fnv1a64Hex(input: string | Uint8Array): string {
  const bytes = typeof input === 'string' ? new TextEncoder().encode(input) : input;
  let hash = 0xcbf29ce484222325n;
  const prime = 0x100000001b3n;
  const mask = 0xffffffffffffffffn;
  for (let i = 0; i < bytes.length; i++) {
    hash ^= BigInt(bytes[i]);
    hash = (hash * prime) & mask;
  }
  return hash.toString(16).padStart(16, '0');
}

function sameFileFingerprint(a: FileFingerprintSpec, b: FileFingerprintSpec): boolean {
  return (
    a.fileLenBytes === b.fileLenBytes &&
    a.modifiedEpochMs === b.modifiedEpochMs &&
    a.contentHash === b.contentHash
  );
}

/**
 * Determina si una textura WebP compilada en caché puede reutilizarse sin re-decodificar ni re-codificar.
 */
export function shouldReuseCachedTexture(
  previous: TextureCacheFingerprintSpec | undefined,
  current: TextureCacheFingerprintSpec,
  cachedFileExists: boolean,
): boolean {
  if (!previous || !cachedFileExists) return false;
  return (
    previous.entityId === current.entityId &&
    previous.tier === current.tier &&
    previous.hasAtlas === current.hasAtlas &&
    Math.round(previous.entityWidth) === Math.round(current.entityWidth) &&
    Math.round(previous.entityHeight) === Math.round(current.entityHeight) &&
    Math.abs(previous.entityScale - current.entityScale) < 0.0005 &&
    sameFileFingerprint(previous.file, current.file)
  );
}

/**
 * Determina si `compiled_mix.wav` sigue vigente según pistas, volumen, silencio y sample rate.
 */
export function shouldReuseCachedAudio(
  previous: AudioMixCacheFingerprintSpec | undefined,
  current: AudioMixCacheFingerprintSpec,
  compiledWavExists: boolean,
): boolean {
  if (!previous || !compiledWavExists) return false;
  if (previous.sampleRate !== current.sampleRate) return false;
  if (previous.slots.length !== current.slots.length) return false;

  for (let i = 0; i < current.slots.length; i++) {
    const prev = previous.slots[i];
    const curr = current.slots[i];
    if (
      prev.slotIndex !== curr.slotIndex ||
      prev.muted !== curr.muted ||
      Math.abs(prev.volume - curr.volume) >= 0.001 ||
      !sameFileFingerprint(prev.file, curr.file)
    ) {
      return false;
    }
  }
  return true;
}

/**
 * Determina si el artefacto pre-compilado de script (`.luac` o `.js`) coincide con el hash optimizado.
 */
export function shouldReuseCachedScript(
  previous: ScriptCacheFingerprintSpec | undefined,
  current: Omit<ScriptCacheFingerprintSpec, 'artifactExists'>,
  artifactExists: boolean,
): boolean {
  if (!previous || !artifactExists) return false;
  return (
    previous.scriptId === current.scriptId &&
    previous.language === current.language &&
    previous.optimizedSourceHash === current.optimizedSourceHash
  );
}

/**
 * Decide si el sprite fuente ya es `.webp` en escala 1:1 (pass-through) o si debe compilarse
 * hacia `<cacheDir>/<entityId>.webp` mediante WebP lossless de máxima compresión.
 */
export function resolveCompiledSpriteTarget(params: {
  entityId: string;
  sourcePath: string;
  cacheDir: string;
  scaleFactor: number;
}): CompiledSpriteTargetSpec {
  const isAlreadyWebp = params.sourcePath.trim().toLowerCase().endsWith('.webp');
  const needsRescale = params.scaleFactor < 0.9999;
  if (isAlreadyWebp && !needsRescale) {
    return {
      mode: 'passthrough_webp',
      outputPath: params.sourcePath,
      scaleFactor: 1.0,
    };
  }
  const cleanDir = params.cacheDir.replace(/\/+$/, '');
  return {
    mode: 'encode_lossless_webp',
    outputPath: `${cleanDir}/${params.entityId}.webp`,
    scaleFactor: Math.min(1.0, Math.max(0.05, params.scaleFactor)),
  };
}

export interface WatchdogExecutionOutcome {
  timedOut: boolean;
  tripCount: number;
  quarantined: boolean;
  skippedDueToQuarantine: boolean;
}

/**
 * Modela el Watchdog real de scripts en runtime (`lua_vm.rs` / `js_vm.rs`):
 * presupuesto de 250 ms en `onCreate` o 25 ms por frame y cuarentena automática tras 3 disparos.
 */
export function evaluateWatchdogExecution(params: {
  phase: 'init' | 'frame';
  elapsedMs: number;
  previousTrips: number;
  maxTripsBeforeQuarantine?: number;
}): WatchdogExecutionOutcome {
  const maxTrips = params.maxTripsBeforeQuarantine ?? 3;
  if (params.previousTrips >= maxTrips) {
    return {
      timedOut: false,
      tripCount: params.previousTrips,
      quarantined: true,
      skippedDueToQuarantine: true,
    };
  }
  const budgetMs = params.phase === 'init' ? 250 : 25;
  const timedOut = params.elapsedMs > budgetMs;
  const tripCount = timedOut ? params.previousTrips + 1 : params.previousTrips;
  return {
    timedOut,
    tripCount,
    quarantined: tripCount >= maxTrips,
    skippedDueToQuarantine: false,
  };
}

export type ChartGridSustainKind = 'head' | 'body' | 'tail';

export interface ChartGridStepSustain {
  globalStep: number;
  sectionIndex: number;
  stepInSection: number;
  col: number;
  kind: ChartGridSustainKind;
}

/**
 * Calcula los segmentos continuos (head -> body -> tail) de una nota sostenida en la rejilla
 * del Chart Editor, propagándose incluso cuando cruza límites entre secciones.
 */
export function computeChartSustainGridCells(params: {
  sections: Array<{ bpm: number; lengthInSteps: number; startMs: number }>;
  notes: Array<{ timeMs: number; direction: number; isPlayer: boolean; sustainMs: number }>;
}): ChartGridStepSustain[] {
  const steps: Array<{ secIdx: number; stepInSec: number; timeMs: number; stepMs: number }> = [];
  params.sections.forEach((sec, secIdx) => {
    const stepMs = 60_000 / Math.max(40, sec.bpm) / 4;
    for (let s = 0; s < sec.lengthInSteps; s++) {
      steps.push({ secIdx, stepInSec: s, timeMs: sec.startMs + s * stepMs, stepMs });
    }
  });
  if (steps.length === 0) return [];

  const findClosest = (timeMs: number) => {
    let best = 0;
    let bestDiff = Math.abs(steps[0].timeMs - timeMs);
    for (let i = 1; i < steps.length; i++) {
      const diff = Math.abs(steps[i].timeMs - timeMs);
      if (diff < bestDiff) {
        bestDiff = diff;
        best = i;
      }
    }
    return best;
  };

  const out: ChartGridStepSustain[] = [];
  for (const n of params.notes) {
    const originIdx = findClosest(n.timeMs);
    const origin = steps[originIdx];
    if (n.sustainMs <= origin.stepMs * 0.4) continue;
    const endIdx = Math.min(steps.length - 1, Math.max(originIdx + 1, findClosest(n.timeMs + n.sustainMs)));
    const col = (n.isPlayer ? 4 : 0) + Math.max(0, Math.min(3, n.direction));

    out.push({
      globalStep: originIdx,
      sectionIndex: origin.secIdx,
      stepInSection: origin.stepInSec,
      col,
      kind: 'head',
    });
    for (let k = originIdx + 1; k <= endIdx; k++) {
      out.push({
        globalStep: k,
        sectionIndex: steps[k].secIdx,
        stepInSection: steps[k].stepInSec,
        col,
        kind: k === endIdx ? 'tail' : 'body',
      });
    }
  }
  return out;
}

export interface StageRamLifecycleReport {
  preservedIds: string[];
  reusedLaterIds: string[];
  preloadWindows: Array<{ entityId: string; preloadAtMs: number; cueAtMs: number }>;
}

/**
 * Analiza eventos cronológicos (`Stage Swap`, `Change Character`, `Preload Sprite`) para preservar
 * sprites ocultos al inicio en disco `.webp`, programar precarga anticipada 4s antes y detectar
 * sprites retirados que vuelven a aparecer más adelante.
 */
export function analyzeStageEventRamLifecycle(
  events: ChartEventSpec[],
  lookaheadMs = 4000,
): StageRamLifecycleReport {
  const sorted = [...events].sort((a, b) => a.timeMs - b.timeMs);
  const preservedSet = new Set<string>();
  const retiredAt = new Map<string, number>();
  const reusedSet = new Set<string>();
  const preloadWindows: Array<{ entityId: string; preloadAtMs: number; cueAtMs: number }> = [];

  for (const ev of sorted) {
    const lower = ev.name.trim().toLowerCase();
    if (lower !== 'stage swap' && lower !== 'swap stage' && lower !== 'change character' && lower !== 'preload sprite') {
      continue;
    }
    const kv = new Map<string, string>();
    for (const part of `${ev.value1};${ev.value2}`.split(';')) {
      const idx = part.indexOf('=');
      if (idx > 0) {
        kv.set(part.slice(0, idx).trim().toLowerCase(), part.slice(idx + 1).trim());
      }
    }

    const showIds: string[] = [];
    const hideIds: string[] = [];
    if (lower === 'preload sprite') {
      showIds.push(...ev.value1.split(',').map((s) => s.trim()).filter(Boolean));
    } else {
      for (const k of ['show', 'mostrar', 'player', 'jugador', 'opp', 'opponent', 'enemigo', 'rival']) {
        const val = kv.get(k);
        if (val) showIds.push(...val.split(',').map((s) => s.trim()).filter(Boolean));
      }
      for (const k of ['hide', 'ocultar']) {
        const val = kv.get(k);
        if (val) hideIds.push(...val.split(',').map((s) => s.trim()).filter(Boolean));
      }
    }

    for (const id of showIds) {
      preservedSet.add(id);
      preloadWindows.push({
        entityId: id,
        preloadAtMs: Math.max(0, ev.timeMs - lookaheadMs),
        cueAtMs: ev.timeMs,
      });
      const prevRetire = retiredAt.get(id);
      if (prevRetire !== undefined && ev.timeMs > prevRetire) {
        reusedSet.add(id);
      }
    }
    for (const id of hideIds) {
      preservedSet.add(id);
      retiredAt.set(id, ev.timeMs);
    }
  }

  return {
    preservedIds: Array.from(preservedSet),
    reusedLaterIds: Array.from(reusedSet),
    preloadWindows,
  };
}

export function buildStageSwapEventParams(params: {
  showIds?: string[];
  hideIds?: string[];
  playerId?: string;
  opponentId?: string;
  disposeOld?: boolean;
}): { value1: string; value2: string } {
  const parts: string[] = [];
  if (params.showIds && params.showIds.length > 0) {
    parts.push(`show=${params.showIds.join(',')}`);
  }
  if (params.hideIds && params.hideIds.length > 0) {
    parts.push(`hide=${params.hideIds.join(',')}`);
  }
  if (params.playerId) parts.push(`player=${params.playerId}`);
  if (params.opponentId) parts.push(`opp=${params.opponentId}`);
  parts.push(`dispose=${params.disposeOld ? 1 : 0}`);
  return { value1: parts.join(';'), value2: '' };
}

export function buildFlashEffectEventParams(params: {
  colorHex?: string;
  startMs: number;
  endMs: number;
  alpha?: number;
  overHud?: boolean;
}): { value1: string; value2: string } {
  const durSec = Math.max(0.04, (params.endMs - params.startMs) / 1000);
  const alpha = Math.min(1, Math.max(0.05, params.alpha ?? 0.85));
  return {
    value1: params.colorHex?.trim() || '#FFFFFF',
    value2: `dur=${durSec.toFixed(3)};endMs=${params.endMs.toFixed(2)};alpha=${alpha.toFixed(2)};hud=${params.overHud ? 1 : 0}`,
  };
}

export interface ChartPlayheadStepMatch {
  globalStep: number;
  sectionIndex: number;
  stepInSection: number;
  stepTimeMs: number;
  stepMs: number;
  stepFraction: number;
}

/**
 * Resuelve en qué paso `#` y fracción sub-paso (`0..1`) descansa el hilo reproductor
 * del Chart Editor respetando cambios de BPM entre secciones.
 */
export function resolveChartPlayheadStep(params: {
  sections: Array<{ bpm: number; lengthInSteps: number; startMs: number }>;
  songPosMs: number;
}): ChartPlayheadStepMatch | null {
  const steps: Array<{
    globalStep: number;
    sectionIndex: number;
    stepInSection: number;
    stepTimeMs: number;
    stepMs: number;
  }> = [];

  let globalStep = 0;
  params.sections.forEach((sec, sectionIndex) => {
    const stepMs = 60_000 / Math.max(40, sec.bpm) / 4;
    for (let s = 0; s < sec.lengthInSteps; s++) {
      steps.push({
        globalStep,
        sectionIndex,
        stepInSection: s,
        stepTimeMs: sec.startMs + s * stepMs,
        stepMs,
      });
      globalStep += 1;
    }
  });

  if (steps.length === 0) return null;
  const clampedMs = Math.max(0, params.songPosMs);
  let lo = 0;
  let hi = steps.length - 1;
  while (lo < hi) {
    const mid = (lo + hi + 1) >>> 1;
    if (steps[mid].stepTimeMs <= clampedMs) {
      lo = mid;
    } else {
      hi = mid - 1;
    }
  }
  const entry = steps[lo];
  const stepFraction = Math.min(1, Math.max(0, (clampedMs - entry.stepTimeMs) / Math.max(1, entry.stepMs)));
  return {
    ...entry,
    stepFraction,
  };
}

export function computeChartPlayheadFollowAction(params: {
  followThread: boolean;
  threadVisible: boolean;
  threadY: number;
  viewportStart: number;
  viewportEnd: number;
}): { action: 'none' | 'scroll_by' | 'snap_to_row'; deltaY: number } {
  if (!params.followThread) {
    return { action: 'none', deltaY: 0 };
  }
  if (!params.threadVisible || params.threadY < params.viewportStart) {
    return { action: 'snap_to_row', deltaY: 0 };
  }
  const viewportH = Math.max(1, params.viewportEnd - params.viewportStart);
  const anchorY = viewportH * 0.4;
  if (params.threadY > anchorY) {
    return { action: 'scroll_by', deltaY: params.threadY - anchorY };
  }
  return { action: 'none', deltaY: 0 };
}

export type SafImportKindKey =
  | 'chart'
  | 'audio_track'
  | 'sprite_png'
  | 'sparrow_xml'
  | 'script'
  | 'arrow_svg'
  | 'character_icon'
  | 'health_bar_svg'
  | 'mod_pkg';

export type SafStoragePolicy = 'staging_then_embed' | 'staging_then_adopt';

/**
 * Clasifica qué importaciones SAF viven únicamente en `cacheDir/import_staging/` antes de
 * incrustarse en `project.json` vs qué assets binarios se adoptan en `filesDir/projects/<id>/assets/`.
 */
export function classifySafImportStorage(kind: SafImportKindKey): {
  stagingDir: 'cacheDir/import_staging';
  policy: SafStoragePolicy;
  persistsBinaryInFilesDir: boolean;
  deleteStagedAfterImport: boolean;
} {
  const isPermanentBinary =
    kind === 'audio_track' ||
    kind === 'sprite_png' ||
    kind === 'character_icon' ||
    kind === 'mod_pkg';
  return {
    stagingDir: 'cacheDir/import_staging',
    policy: isPermanentBinary ? 'staging_then_adopt' : 'staging_then_embed',
    persistsBinaryInFilesDir: isPermanentBinary,
    deleteStagedAfterImport: true,
  };
}

export interface DiskCacheBudgetSplit {
  totalBytes: number;
  compiledCacheBytes: number;
  audioCacheBytes: number;
}

/**
 * Calcula la cuota de caché acotada entre 48 MiB y 384 MiB (predeterminado 160 MiB)
 * repartida 65% a caché multi-proyecto compilado y 35% a caché de audio decodificado `.bfaud`.
 */
export function computeDiskCacheBudgetSplit(reportedQuotaBytes: number): DiskCacheBudgetSplit {
  const MIN = 48 * 1024 * 1024;
  const MAX = 384 * 1024 * 1024;
  const DEFAULT = 160 * 1024 * 1024;
  const base = !Number.isFinite(reportedQuotaBytes) || reportedQuotaBytes <= 0 ? DEFAULT : reportedQuotaBytes;
  const totalBytes = Math.min(MAX, Math.max(MIN, Math.floor(base)));
  const compiledCacheBytes = Math.max(32 * 1024 * 1024, Math.floor((totalBytes * 65) / 100));
  const audioCacheBytes = Math.max(16 * 1024 * 1024, totalBytes - compiledCacheBytes);
  return { totalBytes, compiledCacheBytes, audioCacheBytes };
}

export interface DiskCacheProjectEntry {
  projectId: string;
  sizeBytes: number;
  lastUsedMs: number;
}

/**
 * Planifica qué directorios `compiled_cache/<projectId>/` expulsar en orden LRU
 * para respetar la cuota automática sin borrar nunca el proyecto activo.
 */
export function planMultiProjectLruEviction(
  entries: DiskCacheProjectEntry[],
  maxBytes: number,
  activeProjectId: string,
): { evictedIds: string[]; keptIds: string[]; bytesAfter: number } {
  let total = entries.reduce((acc, e) => acc + Math.max(0, e.sizeBytes), 0);
  if (total <= maxBytes) {
    return {
      evictedIds: [],
      keptIds: entries.map((e) => e.projectId),
      bytesAfter: total,
    };
  }

  const ordered = [...entries].sort(
    (a, b) => a.lastUsedMs - b.lastUsedMs || a.projectId.localeCompare(b.projectId),
  );
  const evictedSet = new Set<string>();
  for (const item of ordered) {
    if (total <= maxBytes) break;
    if (item.projectId === activeProjectId) continue;
    evictedSet.add(item.projectId);
    total -= Math.max(0, item.sizeBytes);
  }

  return {
    evictedIds: Array.from(evictedSet),
    keptIds: entries.filter((e) => !evictedSet.has(e.projectId)).map((e) => e.projectId),
    bytesAfter: Math.max(0, total),
  };
}

/**
 * Genera la clave determinista para caché binaria `.bfaud` en `cacheDir/audio_cache/`.
 */
export function buildBfaudCacheKey(params: {
  sizeBytes: number;
  modifiedMs: number;
  sampleHash: string;
  targetSampleRate: number;
}): string {
  const sig = `${params.sizeBytes}:${params.modifiedMs}:${params.sampleHash}:${params.targetSampleRate}`;
  return `trk_${fnv1a64Hex(sig)}_${params.targetSampleRate}.bfaud`;
}

export interface BfaudHeaderInfo {
  version: number;
  sampleRate: number;
  peakCount: number;
  sampleCount: number;
  expectedFileBytes: number;
}

/**
 * Valida la cabecera de 24 bytes de un artefacto binario `.bfaud` (`pulse_audio::audio_cache`).
 */
export function validateBfaudHeader(bytes: Uint8Array): BfaudHeaderInfo {
  if (bytes.length < 24) {
    throw new Error('Archivo .bfaud truncado (< 24 bytes)');
  }
  if (bytes[0] !== 0x42 || bytes[1] !== 0x46 || bytes[2] !== 0x41 || bytes[3] !== 0x55) {
    throw new Error('Magic .bfaud inválido (esperado BFAU)');
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const version = view.getUint32(4, true);
  const sampleRate = view.getUint32(8, true);
  const peakCount = view.getUint32(12, true);
  const sampleCountBig = view.getBigUint64(16, true);
  const sampleCount = Number(sampleCountBig);

  if (version !== 1 || sampleRate < 8000 || peakCount > 4096 || sampleCountBig % 2n !== 0n) {
    throw new Error('Cabecera .bfaud fuera de rango');
  }
  const expectedFileBytes = 24 + peakCount * 4 + sampleCount * 2;
  return {
    version,
    sampleRate,
    peakCount,
    sampleCount,
    expectedFileBytes,
  };
}

export const VANILLA_MAGIC_BYTES = [0x56, 0x4e, 0x4c, 0x41] as const; // "VNLA"
export const VANILLA_HEADER_BYTES = 24;
export const VANILLA_FORMAT_VERSION = 1;
export const VANILLA_FILE_EXTENSION = 'mod';
export const VANILLA_FLAG_OPTIMIZED_WEBP = 1 << 0;
export const VANILLA_FLAG_ASSET_DEDUP = 1 << 1;
export const MAX_VANILLA_MANIFEST_BYTES = 16 * 1024 * 1024;

export type VanillaEntryCodec = 'raw' | 'zstd';

export interface VanillaHeaderInfo {
  version: number;
  flags: number;
  optimizedWebp: boolean;
  assetDedup: boolean;
  manifestCompressedBytes: number;
  manifestUncompressedBytes: number;
  manifestFnv1a64Hex: string;
  dataSectionOffset: number;
}

/**
 * Espejo exacto de `pulse_core::vanilla::classify_vanilla_entry_codec`:
 * - JSON / XML / SVG / scripts Lua, TS, JS: Zstd nivel 12
 * - Audio WAV y texturas ASTC / BMP: Zstd nivel 9
 * - Audio/imagen ya comprimidos (OGG, MP3, WebP, JPG, PNG): Raw sin gasto extra
 */
export function classifyVanillaEntryCodec(relPath: string): {
  codec: VanillaEntryCodec;
  level: number;
} {
  const dot = relPath.lastIndexOf('.');
  const ext = dot >= 0 ? relPath.slice(dot + 1).toLowerCase() : '';
  switch (ext) {
    case 'json':
    case 'xml':
    case 'svg':
    case 'lua':
    case 'ts':
    case 'js':
    case 'txt':
    case 'md':
      return { codec: 'zstd', level: 12 };
    case 'wav':
    case 'astc':
    case 'bmp':
    case 'tga':
    case 'raw':
    case 'pcm':
      return { codec: 'zstd', level: 9 };
    case 'ogg':
    case 'oga':
    case 'mp3':
    case 'flac':
    case 'm4a':
    case 'aac':
    case 'webp':
    case 'jpg':
    case 'jpeg':
    case 'png':
    case 'mp4':
    case 'm4v':
    case 'mov':
    case 'webm':
      return { codec: 'raw', level: 0 };
    default:
      return { codec: 'zstd', level: 6 };
  }
}

/**
 * Valida estrictamente una ruta relativa dentro de un contenedor Vanilla `.mod` contra path traversal.
 */
export function validateVanillaRelPath(relPath: string): string {
  if (!relPath || relPath.trim().length === 0) {
    throw new Error('Ruta vacía dentro del contenedor Vanilla');
  }
  if (
    relPath.includes('\0') ||
    relPath.includes('\\') ||
    relPath.includes(':') ||
    relPath.startsWith('/')
  ) {
    throw new Error(`Ruta insegura en Vanilla: '${relPath}'`);
  }
  const segments = relPath.split('/');
  if (segments.length === 0) {
    throw new Error('Ruta sin componentes válidos en Vanilla');
  }
  for (const seg of segments) {
    if (!seg || seg === '.' || seg === '..') {
      throw new Error(`Segmento inválido en ruta Vanilla: '${relPath}'`);
    }
  }
  return relPath;
}

/**
 * Valida la cabecera binaria de 24 bytes del contenedor portátil Vanilla (`.mod` con Zstd).
 */
export function validateVanillaHeader(bytes: Uint8Array): VanillaHeaderInfo {
  if (bytes.length < VANILLA_HEADER_BYTES) {
    throw new Error('Archivo .mod Vanilla inválido o truncado (< 24 bytes)');
  }
  if (
    bytes[0] !== VANILLA_MAGIC_BYTES[0] ||
    bytes[1] !== VANILLA_MAGIC_BYTES[1] ||
    bytes[2] !== VANILLA_MAGIC_BYTES[2] ||
    bytes[3] !== VANILLA_MAGIC_BYTES[3]
  ) {
    throw new Error('Formato no compatible: falta firma mágica Vanilla (VNLA)');
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const version = view.getUint16(4, true);
  if (version !== VANILLA_FORMAT_VERSION) {
    throw new Error(`Versión de contenedor Vanilla no soportada: v${version}`);
  }
  const flags = view.getUint16(6, true);
  const manifestCompressedBytes = view.getUint32(8, true);
  const manifestUncompressedBytes = view.getUint32(12, true);
  const manifestFnv1a64 = view.getBigUint64(16, true);

  if (
    manifestCompressedBytes === 0 ||
    manifestCompressedBytes > MAX_VANILLA_MANIFEST_BYTES ||
    manifestUncompressedBytes === 0 ||
    manifestUncompressedBytes > MAX_VANILLA_MANIFEST_BYTES
  ) {
    throw new Error('Tamaño de manifiesto Vanilla fuera de límites seguros');
  }

  return {
    version,
    flags,
    optimizedWebp: (flags & VANILLA_FLAG_OPTIMIZED_WEBP) !== 0,
    assetDedup: (flags & VANILLA_FLAG_ASSET_DEDUP) !== 0,
    manifestCompressedBytes,
    manifestUncompressedBytes,
    manifestFnv1a64Hex: manifestFnv1a64.toString(16).padStart(16, '0'),
    dataSectionOffset: VANILLA_HEADER_BYTES + manifestCompressedBytes,
  };
}

export type CharacterAnimKind =
  | 'idle'
  | 'left'
  | 'down'
  | 'up'
  | 'right'
  | 'missLeft'
  | 'missDown'
  | 'missUp'
  | 'missRight';

export interface ModCharacterAnimDescriptor {
  animKey: CharacterAnimKind | null;
  animNameRaw: string;
  prefix: string;
  fps: number;
  looped: boolean;
  offset: [number, number];
  flipX: boolean | null;
}

export type CharacterDescriptorFormat = 'psych' | 'vslice' | 'codename';

export interface ModCharacterDescriptor {
  kind: 'character';
  formatLabel: string;
  format: CharacterDescriptorFormat;
  position: [number, number] | null;
  isRelativePosition: boolean;
  declaredIsPlayer: boolean | null;
  cameraPosition: [number, number] | null;
  scale: number | null;
  flipX: boolean | null;
  animations: ModCharacterAnimDescriptor[];
}

export interface ModStagePropDescriptor {
  name: string;
  assetHint: string;
  position: [number, number];
  scale: number;
  scrollFactor: number;
  zIndex: number;
  flipX: boolean;
  alpha: number;
}

export interface ModStageDescriptor {
  kind: 'stage';
  formatLabel: string;
  defaultZoom: number | null;
  cameraStart: [number, number] | null;
  playerPos: [number, number] | null;
  opponentPos: [number, number] | null;
  gfPos: [number, number] | null;
  isBottomCenterCoords: boolean;
  hideGf: boolean;
  playerCamOffset: [number, number] | null;
  opponentCamOffset: [number, number] | null;
  gfCamOffset: [number, number] | null;
  playerZ: number | null;
  opponentZ: number | null;
  gfZ: number | null;
  props: ModStagePropDescriptor[];
}

export type DetectedModDescriptor = ModCharacterDescriptor | ModStageDescriptor;

/**
 * Mapea nombres estándar de animaciones (`idle`, `singLEFT`, `singUPmiss`, etc.)
 * hacia las claves de animación de BeatForge Studio.
 */
export function mapAnimNameToKind(raw: string): CharacterAnimKind | null {
  const clean = raw.trim().toLowerCase().replace(/[\s\-_]/g, '');
  if (!clean) return null;

  if (clean.includes('miss') || clean.includes('fallo')) {
    if (clean.includes('left') || clean.includes('izq')) return 'missLeft';
    if (clean.includes('down') || clean.includes('abajo')) return 'missDown';
    if (clean.includes('up') || clean.includes('arriba')) return 'missUp';
    if (clean.includes('right') || clean.includes('der')) return 'missRight';
    return null;
  }

  if (
    clean === 'idle' ||
    clean === 'dance' ||
    clean === 'danceleft' ||
    clean === 'danceright' ||
    clean === 'reposo' ||
    clean.startsWith('idlealt')
  ) {
    return 'idle';
  }
  if (clean === 'singleft' || clean === 'left' || clean === 'izquierda' || clean.startsWith('singleft')) {
    return 'left';
  }
  if (clean === 'singdown' || clean === 'down' || clean === 'abajo' || clean.startsWith('singdown')) {
    return 'down';
  }
  if (clean === 'singup' || clean === 'up' || clean === 'arriba' || clean.startsWith('singup')) {
    return 'up';
  }
  if (clean === 'singright' || clean === 'right' || clean === 'derecha' || clean.startsWith('singright')) {
    return 'right';
  }
  return null;
}

/**
 * Devuelve la posición base predeterminada de BeatForge (`1280x720`) para cada rol.
 */
export function defaultRoleAnchor(role: EntityRole): [number, number] {
  switch (role) {
    case 'background':
      return [640, 360];
    case 'decoration':
      return [640, 430];
    case 'opponent':
      return [300, 420];
    case 'player':
      return [980, 430];
  }
}

function clampFinite(value: number, min: number, max: number): number {
  if (!Number.isFinite(value)) return min;
  return Math.min(max, Math.max(min, value));
}

/**
 * Resuelve el volteo horizontal efectivo (`flip_x`) según el rol asignado en escena (`player` vs `opponent`),
 * equivalente a `pulse_core::mod_descriptors::resolve_character_flip_x`.
 */
export function resolveCharacterFlipX(
  descFlipX: boolean | null,
  declaredIsPlayer: boolean | null,
  targetRole: EntityRole,
): boolean | null {
  if (descFlipX === null) return null;
  const targetIsPlayer = targetRole === 'player';
  const authoredForPlayer = declaredIsPlayer ?? false;
  return descFlipX !== (targetIsPlayer !== authoredForPlayer);
}

/**
 * Convierte coordenadas de un `stage.json` / `stage.xml` hacia el lienzo virtual `1280x720`.
 */
export function normalizeStageWorldPos(
  rawPos: [number, number],
  role: EntityRole,
  isBottomCenterCoords: boolean,
  entitySize?: [number, number],
): [number, number] {
  const [rx, ry] = rawPos;
  const defaultW = role === 'background' ? 1280 : role === 'decoration' ? 240 : 280;
  const defaultH = role === 'background' ? 720 : role === 'decoration' ? 220 : 380;
  const ew = Math.max(1, Math.abs(entitySize?.[0] ?? defaultW));
  const eh = Math.max(1, Math.abs(entitySize?.[1] ?? defaultH));
  if (role === 'background') {
    if (isBottomCenterCoords && Math.abs(rx) < 1 && Math.abs(ry) < 1) {
      return [640, 360];
    }
    return [clampFinite(rx + ew * 0.5, -1000, 2600), clampFinite(ry + eh * 0.5, -1000, 1800)];
  }
  if (isBottomCenterCoords) {
    const feetX = clampFinite(rx, -600, 2000);
    const feetY = clampFinite(ry * 0.68, 240, 690);
    return [feetX, clampFinite(feetY - eh * 0.5, -400, 1200)];
  }
  return [
    clampFinite(rx + ew * 0.5, -600, 2000),
    clampFinite(ry + eh * 0.5, -400, 1200),
  ];
}

/**
 * Calcula el desplazamiento relativo del descriptor de personaje preservando la posición actual (`currentPos`).
 */
export function applyCharacterPosition(
  currentPos: [number, number],
  charPos: [number, number],
  isRelative: boolean,
  _role: EntityRole,
): [number, number] {
  const [px, py] = charPos;
  if (!Number.isFinite(px) || !Number.isFinite(py)) return currentPos;
  if (!isRelative) {
    return [clampFinite(px, -1000, 2600), clampFinite(py, -1000, 1800)];
  }
  const dx = clampFinite(px * 0.55, -420, 420);
  const dy = clampFinite(py * 0.25, -140, 140);
  return [
    clampFinite(currentPos[0] + dx, -1000, 2600),
    clampFinite(currentPos[1] + dy, -1000, 1800),
  ];
}

function parseDescriptorVec2(val: unknown): [number, number] | null {
  if (!Array.isArray(val) || val.length < 2) return null;
  const x = asFiniteNumber(val[0]);
  const y = asFiniteNumber(val[1]);
  if (x === null || y === null) return null;
  return [x, y];
}

function parseXmlTagAttributes(attrChunk: string): Record<string, string> {
  const attrs: Record<string, string> = {};
  const attrRegex = /([A-Za-z_:][\w:.-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')/g;
  let match: RegExpExecArray | null;
  while ((match = attrRegex.exec(attrChunk)) !== null) {
    attrs[match[1]] = (match[2] ?? match[3] ?? '').trim();
  }
  return attrs;
}

function parseXmlBool(raw: string | undefined): boolean | null {
  if (!raw) return null;
  const low = raw.trim().toLowerCase();
  if (low === 'true' || low === '1' || low === 'yes') return true;
  if (low === 'false' || low === '0' || low === 'no') return false;
  return null;
}

function parseCharacterJsonDescriptor(obj: Record<string, unknown>): ModCharacterDescriptor {
  const animsRaw = Array.isArray(obj.animations) ? obj.animations : [];
  const firstAnim =
    animsRaw.length > 0 && animsRaw[0] && typeof animsRaw[0] === 'object'
      ? (animsRaw[0] as Record<string, unknown>)
      : null;
  const isVslice =
    'assetPath' in obj ||
    'startingAnimation' in obj ||
    (firstAnim !== null && ('prefix' in firstAnim || 'looped' in firstAnim));

  const position = parseDescriptorVec2(obj.position) ?? parseDescriptorVec2(obj.offsets);
  const cameraPosition = parseDescriptorVec2(obj.camera_position);
  const rawScale = asFiniteNumber(obj.scale);
  const scale = rawScale !== null ? clampFinite(rawScale, 0.05, 6.0) : null;
  const flipX =
    typeof obj.flip_x === 'boolean'
      ? obj.flip_x
      : typeof obj.flipX === 'boolean'
        ? obj.flipX
        : null;
  const declaredIsPlayer =
    typeof obj.isPlayer === 'boolean'
      ? obj.isPlayer
      : typeof obj.is_player === 'boolean'
        ? obj.is_player
        : null;

  const animations: ModCharacterAnimDescriptor[] = [];
  for (const item of animsRaw) {
    if (!item || typeof item !== 'object' || Array.isArray(item)) continue;
    const aobj = item as Record<string, unknown>;
    const animNameRaw =
      typeof (aobj.anim ?? aobj.name) === 'string' ? String(aobj.anim ?? aobj.name).trim() : '';
    const prefix =
      typeof aobj.prefix === 'string'
        ? aobj.prefix.trim()
        : 'anim' in aobj && typeof aobj.name === 'string'
          ? aobj.name.trim()
          : animNameRaw;
    if (!animNameRaw && !prefix) continue;

    const fps = clampFinite(asFiniteNumber(aobj.fps) ?? 24, 1, 120);
    const looped =
      typeof aobj.loop === 'boolean'
        ? aobj.loop
        : typeof aobj.looped === 'boolean'
          ? aobj.looped
          : animNameRaw.toLowerCase().includes('idle');
    const rawOff = parseDescriptorVec2(aobj.offsets) ?? [0, 0];
    const offset: [number, number] = isVslice ? rawOff : [-rawOff[0], -rawOff[1]];
    const animFlip = typeof aobj.flipX === 'boolean' ? aobj.flipX : null;

    animations.push({
      animKey: mapAnimNameToKind(animNameRaw),
      animNameRaw,
      prefix,
      fps,
      looped,
      offset,
      flipX: animFlip,
    });
  }

  if (animations.length === 0 && position === null && scale === null && flipX === null) {
    throw new Error('El JSON de personaje no contiene animaciones ni posición');
  }

  return {
    kind: 'character',
    formatLabel: isVslice ? 'Personaje JSON (V-Slice)' : 'Personaje JSON (Psych)',
    format: isVslice ? 'vslice' : 'psych',
    position,
    isRelativePosition: true,
    declaredIsPlayer,
    cameraPosition,
    scale,
    flipX,
    animations,
  };
}

function parseStageJsonDescriptor(obj: Record<string, unknown>): ModStageDescriptor {
  const chars =
    obj.characters && typeof obj.characters === 'object' && !Array.isArray(obj.characters)
      ? (obj.characters as Record<string, unknown>)
      : null;
  const rawZoom = asFiniteNumber(obj.defaultZoom ?? obj.cameraZoom);
  const defaultZoom = rawZoom !== null ? clampFinite(rawZoom, 0.35, 2.5) : null;
  const hideGf = typeof obj.hide_girlfriend === 'boolean' ? obj.hide_girlfriend : false;

  let playerPos = parseDescriptorVec2(obj.boyfriend);
  let opponentPos = parseDescriptorVec2(obj.opponent);
  let gfPos = parseDescriptorVec2(obj.girlfriend);
  let playerCamOffset = parseDescriptorVec2(obj.camera_boyfriend);
  let opponentCamOffset = parseDescriptorVec2(obj.camera_opponent);
  let gfCamOffset = parseDescriptorVec2(obj.camera_girlfriend);
  let playerZ: number | null = null;
  let opponentZ: number | null = null;
  let gfZ: number | null = null;

  if (chars) {
    const bf = (chars.bf ?? chars.boyfriend) as Record<string, unknown> | undefined;
    if (bf && typeof bf === 'object') {
      playerPos = parseDescriptorVec2(bf.position) ?? playerPos;
      playerCamOffset = parseDescriptorVec2(bf.cameraOffsets) ?? playerCamOffset;
      const z = asFiniteNumber(bf.zIndex);
      if (z !== null) playerZ = Math.round(z);
    }
    const dad = (chars.dad ?? chars.opponent) as Record<string, unknown> | undefined;
    if (dad && typeof dad === 'object') {
      opponentPos = parseDescriptorVec2(dad.position) ?? opponentPos;
      opponentCamOffset = parseDescriptorVec2(dad.cameraOffsets) ?? opponentCamOffset;
      const z = asFiniteNumber(dad.zIndex);
      if (z !== null) opponentZ = Math.round(z);
    }
    const gf = (chars.gf ?? chars.girlfriend) as Record<string, unknown> | undefined;
    if (gf && typeof gf === 'object') {
      gfPos = parseDescriptorVec2(gf.position) ?? gfPos;
      gfCamOffset = parseDescriptorVec2(gf.cameraOffsets) ?? gfCamOffset;
      const z = asFiniteNumber(gf.zIndex);
      if (z !== null) gfZ = Math.round(z);
    }
  }

  const props: ModStagePropDescriptor[] = [];
  const rawProps = Array.isArray(obj.props) ? obj.props : [];
  rawProps.forEach((item, idx) => {
    if (!item || typeof item !== 'object' || Array.isArray(item)) return;
    const pobj = item as Record<string, unknown>;
    const name =
      typeof pobj.name === 'string' && pobj.name.trim().length > 0 ? pobj.name.trim() : 'prop';
    const assetHint = typeof pobj.assetPath === 'string' ? pobj.assetPath.trim() : '';
    const position = parseDescriptorVec2(pobj.position) ?? [640, 360];
    const scaleVec = parseDescriptorVec2(pobj.scale);
    const scale = scaleVec
      ? clampFinite((scaleVec[0] + scaleVec[1]) * 0.5, 0.05, 6.0)
      : clampFinite(asFiniteNumber(pobj.scale) ?? 1.0, 0.05, 6.0);
    const scrollVec = parseDescriptorVec2(pobj.scroll);
    const scrollFactor = scrollVec ? clampFinite((scrollVec[0] + scrollVec[1]) * 0.5, 0, 2.0) : 1.0;
    const zIndex = Math.round(asFiniteNumber(pobj.zIndex) ?? idx * 5);
    const flipX = typeof pobj.flipX === 'boolean' ? pobj.flipX : false;
    const alpha = clampFinite(asFiniteNumber(pobj.alpha) ?? 1.0, 0, 1.0);
    props.push({ name, assetHint, position, scale, scrollFactor, zIndex, flipX, alpha });
  });

  return {
    kind: 'stage',
    formatLabel: chars !== null ? 'Escenario JSON (V-Slice)' : 'Escenario JSON (Psych)',
    defaultZoom,
    cameraStart: null,
    playerPos,
    opponentPos,
    gfPos,
    isBottomCenterCoords: chars !== null,
    hideGf,
    playerCamOffset,
    opponentCamOffset,
    gfCamOffset,
    playerZ,
    opponentZ,
    gfZ,
    props,
  };
}

function parseCharacterXmlDescriptor(xml: string): ModCharacterDescriptor {
  const rootMatch = xml.match(/<character\b([^>]*)>([\s\S]*?)<\/character>|<character\b([^>]*)\/\s*>/i);
  if (!rootMatch) {
    throw new Error('XML <character> mal formado');
  }
  const attrs = parseXmlTagAttributes(rootMatch[1] ?? rootMatch[3] ?? '');
  const body = rootMatch[2] ?? '';
  const x = asFiniteNumber(attrs.x);
  const y = asFiniteNumber(attrs.y);
  const position: [number, number] | null =
    x !== null || y !== null ? [x ?? 0, y ?? 0] : null;
  const cx = asFiniteNumber(attrs.camx);
  const cy = asFiniteNumber(attrs.camy);
  const cameraPosition: [number, number] | null =
    cx !== null || cy !== null ? [cx ?? 0, cy ?? 0] : null;
  const rawScale = asFiniteNumber(attrs.scale);
  const scale = rawScale !== null ? clampFinite(rawScale, 0.05, 6.0) : null;
  const flipX = parseXmlBool(attrs.flipX ?? attrs.flip_x);
  const declaredIsPlayer = parseXmlBool(attrs.isPlayer);

  const animations: ModCharacterAnimDescriptor[] = [];
  const animRegex = /<anim\b([^>]*)\/?\s*>/gi;
  let m: RegExpExecArray | null;
  while ((m = animRegex.exec(body)) !== null) {
    const a = parseXmlTagAttributes(m[1]);
    const animNameRaw = a.name ?? '';
    const prefix = a.anim ?? a.prefix ?? animNameRaw;
    if (!animNameRaw && !prefix) continue;
    const fps = clampFinite(asFiniteNumber(a.fps) ?? 24, 1, 120);
    const looped = parseXmlBool(a.loop) ?? animNameRaw.toLowerCase().includes('idle');
    const ox = asFiniteNumber(a.x) ?? 0;
    const oy = asFiniteNumber(a.y) ?? 0;
    animations.push({
      animKey: mapAnimNameToKind(animNameRaw),
      animNameRaw,
      prefix,
      fps,
      looped,
      offset: [-ox, -oy],
      flipX: parseXmlBool(a.flipX),
    });
  }

  if (animations.length === 0 && position === null && scale === null && flipX === null) {
    throw new Error('El XML <character> no contiene animaciones ni atributos de posición');
  }

  return {
    kind: 'character',
    formatLabel: 'Personaje XML (Codename)',
    format: 'codename',
    position,
    isRelativePosition: true,
    declaredIsPlayer,
    cameraPosition,
    scale,
    flipX,
    animations,
  };
}

function parseStageXmlDescriptor(xml: string): ModStageDescriptor {
  const rootMatch = xml.match(/<stage\b([^>]*)>([\s\S]*?)<\/stage>|<stage\b([^>]*)\/\s*>/i);
  if (!rootMatch) {
    throw new Error('XML <stage> mal formado');
  }
  const attrs = parseXmlTagAttributes(rootMatch[1] ?? rootMatch[3] ?? '');
  const body = rootMatch[2] ?? '';
  const rawZoom = asFiniteNumber(attrs.zoom);
  const defaultZoom = rawZoom !== null ? clampFinite(rawZoom, 0.35, 2.5) : null;
  const startX = asFiniteNumber(attrs.startCamPosX);
  const startY = asFiniteNumber(attrs.startCamPosY);
  const cameraStart: [number, number] | null =
    startX !== null && startY !== null ? [startX, startY] : null;

  let playerPos: [number, number] | null = null;
  let opponentPos: [number, number] | null = null;
  let gfPos: [number, number] | null = null;
  let playerCamOffset: [number, number] | null = null;
  let opponentCamOffset: [number, number] | null = null;
  let gfCamOffset: [number, number] | null = null;
  const props: ModStagePropDescriptor[] = [];

  const elemRegex = /<([A-Za-z_][\w:-]*)\b([^>]*)\/?\s*>/g;
  let m: RegExpExecArray | null;
  let idx = 0;
  while ((m = elemRegex.exec(body)) !== null) {
    const tag = m[1].toLowerCase();
    const a = parseXmlTagAttributes(m[2]);
    const x = asFiniteNumber(a.x);
    const y = asFiniteNumber(a.y);
    const pos: [number, number] | null = x !== null || y !== null ? [x ?? 0, y ?? 0] : null;
    const cx = asFiniteNumber(a.camxoffset);
    const cy = asFiniteNumber(a.camyoffset);
    const camOff: [number, number] | null = cx !== null && cy !== null ? [cx, cy] : null;

    if (tag === 'boyfriend' || tag === 'bf' || tag === 'player') {
      playerPos = pos ?? playerPos;
      playerCamOffset = camOff ?? playerCamOffset;
    } else if (tag === 'dad' || tag === 'opponent') {
      opponentPos = pos ?? opponentPos;
      opponentCamOffset = camOff ?? opponentCamOffset;
    } else if (tag === 'girlfriend' || tag === 'gf') {
      gfPos = pos ?? gfPos;
      gfCamOffset = camOff ?? gfCamOffset;
    } else if (tag === 'sprite' || tag === 'solid' || tag === 'box') {
      const sx = asFiniteNumber(a.scrollx) ?? 1.0;
      const sy = asFiniteNumber(a.scrolly) ?? 1.0;
      props.push({
        name: a.name && a.name.length > 0 ? a.name : 'prop',
        assetHint: a.sprite ?? '',
        position: pos ?? [640, 360],
        scale: clampFinite(asFiniteNumber(a.scale) ?? 1.0, 0.05, 6.0),
        scrollFactor: clampFinite((sx + sy) * 0.5, 0, 2.0),
        zIndex: idx * 5,
        flipX: parseXmlBool(a.flipX) ?? false,
        alpha: clampFinite(asFiniteNumber(a.alpha) ?? 1.0, 0, 1.0),
      });
    }
    idx += 1;
  }

  return {
    kind: 'stage',
    formatLabel: 'Escenario XML (Codename)',
    defaultZoom,
    cameraStart,
    playerPos,
    opponentPos,
    gfPos,
    isBottomCenterCoords: false,
    hideGf: false,
    playerCamOffset,
    opponentCamOffset,
    gfCamOffset,
    playerZ: null,
    opponentZ: null,
    gfZ: null,
    props,
  };
}

/**
 * Autodetecta e interpreta un archivo `.json` o `.xml` de configuración de personaje o escenario
 * (`characters/*.json|xml`, `stages/*.json|xml`), espejo de `pulse_core::mod_descriptors`.
 */
export function parseModDescriptor(raw: string): DetectedModDescriptor {
  const trimmed = raw.replace(/^\uFEFF/, '').trim();
  if (!trimmed) {
    throw new Error('El archivo de configuración está vacío');
  }
  if (trimmed.startsWith('{')) {
    const parsed = JSON.parse(trimmed) as unknown;
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      throw new Error('El JSON debe tener un objeto raíz');
    }
    const obj = parsed as Record<string, unknown>;
    const looksStage =
      'boyfriend' in obj ||
      'opponent' in obj ||
      'girlfriend' in obj ||
      'characters' in obj ||
      Array.isArray(obj.props) ||
      'defaultZoom' in obj ||
      'cameraZoom' in obj;
    if (looksStage) {
      return parseStageJsonDescriptor(obj);
    }
    const looksChar =
      Array.isArray(obj.animations) ||
      'camera_position' in obj ||
      'healthicon' in obj ||
      'sing_duration' in obj ||
      ('position' in obj && 'image' in obj) ||
      'startingAnimation' in obj;
    if (looksChar) {
      return parseCharacterJsonDescriptor(obj);
    }
    throw new Error(
      'El JSON no coincide con un descriptor de personaje (animations/position) ni de escenario (boyfriend/opponent/characters/props)',
    );
  }
  if (trimmed.startsWith('<')) {
    if (/<character\b/i.test(trimmed)) {
      return parseCharacterXmlDescriptor(trimmed);
    }
    if (/<stage\b/i.test(trimmed)) {
      return parseStageXmlDescriptor(trimmed);
    }
    throw new Error('Etiqueta raíz XML no es <character> ni <stage>');
  }
  throw new Error('Formato no reconocido (se esperaba JSON o XML de personaje/escenario)');
}

export type UiBlackoutAction = 'intro' | 'hide' | 'show' | 'toggle' | 'fade';

export interface UiBlackoutCueSpec {
  isUiBlackoutEvent: boolean;
  isIntroBlackout: boolean;
  action: UiBlackoutAction;
  blackAlpha: number;
  hudAlpha: number;
  arrowsAlpha: number;
  durationSec: number;
  revealDelayMs: number;
  revealOnSongStart: boolean;
  endMs: number | null;
  fadeOutSec: number | null;
  ease: string;
}

const UI_BLACKOUT_EVENT_NAMES = new Set([
  'ui blackout',
  'blackout',
  'screen fade',
  'camera fade',
  'hide ui',
  'show ui',
  'toggle ui',
  'fade ui',
  'hud fade',
  'hide hud',
  'show hud',
  'hide arrows',
  'show arrows',
  'toggle arrows',
  'fade arrows',
  'arrows fade',
  'hide strums',
  'show strums',
  'ocultar flechas',
  'mostrar flechas',
]);

const UI_ARROW_ONLY_EVENT_NAMES = new Set([
  'hide arrows',
  'show arrows',
  'toggle arrows',
  'fade arrows',
  'arrows fade',
  'hide strums',
  'show strums',
  'ocultar flechas',
  'mostrar flechas',
]);

/**
 * Indica si el nombre de evento de chart corresponde a control de pantalla negra / visibilidad UI
 * (incluyendo eventos comunitarios de FNF/Psych como "Screen Fade", "Camera Fade", "Hide UI", "Hide Arrows" o "Toggle UI").
 */
export function isUiBlackoutEventName(name: string): boolean {
  return UI_BLACKOUT_EVENT_NAMES.has(name.trim().toLowerCase());
}

function parseOptionalBoolFlag(raw: string): boolean | null {
  switch (raw.trim().toLowerCase()) {
    case '1':
    case 'true':
    case 'si':
    case 'sí':
    case 'yes':
    case 'on':
      return true;
    case '0':
    case 'false':
    case 'no':
    case 'off':
      return false;
    default:
      return null;
  }
}

/**
 * Construye `name`, `value1` y `value2` para un evento `"UI Blackout"` compatible con
 * `ui_blackout.lua` y el diálogo `#` del Chart Editor.
 */
export function buildUiBlackoutEventParams(params: {
  action: UiBlackoutAction;
  blackAlpha?: number;
  hideHud?: boolean;
  hideArrows?: boolean;
  durationSec?: number;
  revealDelayMs?: number;
  revealOnSongStart?: boolean;
  endMs?: number | null;
  fadeOutSec?: number | null;
  ease?: string;
}): { name: string; value1: string; value2: string } {
  const action = params.action;
  const targetBlack =
    action === 'show'
      ? 0
      : Math.min(1, Math.max(0, Number.isFinite(params.blackAlpha) ? (params.blackAlpha as number) : 1));
  const targetHud = action === 'show' ? 1 : (params.hideHud ?? true) ? 0 : 1;
  const targetArrows = action === 'show' ? 1 : (params.hideArrows ?? true) ? 0 : 1;
  const dur = Math.min(25, Math.max(0, Number.isFinite(params.durationSec) ? (params.durationSec as number) : 0.65));
  const revealMs =
    action === 'intro'
      ? Math.min(600000, Math.max(0, Number.isFinite(params.revealDelayMs) ? (params.revealDelayMs as number) : 0))
      : 0;
  const onStart = params.revealOnSongStart ?? true;
  const ease = params.ease?.trim();
  const parts = [
    `black=${targetBlack.toFixed(2)}`,
    `hud=${targetHud.toFixed(2)}`,
    `arrows=${targetArrows.toFixed(2)}`,
    `dur=${dur.toFixed(2)}`,
    `revealMs=${Math.round(revealMs)}`,
    `onStart=${onStart ? 1 : 0}`,
  ];
  if (typeof params.endMs === 'number' && Number.isFinite(params.endMs) && params.endMs > 0) {
    parts.push(`endMs=${Math.min(600000, params.endMs).toFixed(2)}`);
    if (typeof params.fadeOutSec === 'number' && Number.isFinite(params.fadeOutSec) && params.fadeOutSec >= 0) {
      parts.push(`fadeOut=${Math.min(25, params.fadeOutSec).toFixed(2)}`);
    }
  }
  if (ease) {
    parts.push(`ease=${ease}`);
  }
  return {
    name: 'UI Blackout',
    value1: action,
    value2: parts.join(';'),
  };
}

/**
 * Parsea un evento de chart hacia la especificación usada por `render_ui_blackout_lua_script`
 * en Rust (`pulse_core::project`), soportando tanto el formato nativo BeatForge como charts externos.
 */
export function parseUiBlackoutEvent(ev: {
  timeMs?: number;
  name: string;
  value1: string;
  value2: string;
}): UiBlackoutCueSpec {
  const lowerName = ev.name.trim().toLowerCase();
  const timeMs = Math.max(0, ev.timeMs ?? 0);
  if (!isUiBlackoutEventName(lowerName)) {
    return {
      isUiBlackoutEvent: false,
      isIntroBlackout: false,
      action: 'fade',
      blackAlpha: -1,
      hudAlpha: -1,
      arrowsAlpha: -1,
      durationSec: 0.6,
      revealDelayMs: 0,
      revealOnSongStart: true,
      endMs: null,
      fadeOutSec: null,
      ease: 'sineInOut',
    };
  }

  const isArrowOnly = UI_ARROW_ONLY_EVENT_NAMES.has(lowerName);
  const isHudOnly = lowerName === 'hide hud' || lowerName === 'show hud';
  const isUiBoth =
    lowerName === 'hide ui' ||
    lowerName === 'show ui' ||
    lowerName === 'toggle ui' ||
    lowerName === 'fade ui' ||
    lowerName === 'hud fade';

  const v1Lower = ev.value1.trim().toLowerCase();
  let action: UiBlackoutAction =
    lowerName === 'hide ui' ||
    lowerName === 'hide hud' ||
    lowerName === 'hide arrows' ||
    lowerName === 'hide strums' ||
    lowerName === 'ocultar flechas'
      ? 'hide'
      : lowerName === 'show ui' ||
          lowerName === 'show hud' ||
          lowerName === 'show arrows' ||
          lowerName === 'show strums' ||
          lowerName === 'mostrar flechas'
        ? 'show'
        : lowerName === 'toggle ui' || lowerName === 'toggle arrows'
          ? 'toggle'
          : v1Lower === 'intro' || v1Lower === 'hide' || v1Lower === 'show' || v1Lower === 'toggle' || v1Lower === 'fade'
            ? v1Lower
            : v1Lower === 'reveal'
              ? 'show'
              : 'fade';

  let blackAlpha =
    action === 'intro' || action === 'hide'
      ? isArrowOnly || isHudOnly || isUiBoth
        ? -1
        : 1
      : action === 'show'
        ? isArrowOnly || isHudOnly
          ? -1
          : 0
        : -1;
  let hudAlpha =
    action === 'intro' || action === 'hide'
      ? isArrowOnly
        ? -1
        : 0
      : action === 'show'
        ? isArrowOnly
          ? -1
          : 1
        : -1;
  let arrowsAlpha =
    action === 'intro' || action === 'hide'
      ? isHudOnly
        ? -1
        : 0
      : action === 'show'
        ? isHudOnly
          ? -1
          : 1
        : -1;
  let durationSec = action === 'hide' && timeMs <= 120 ? 0 : 0.6;
  let revealDelayMs = 0;
  let revealOnSongStart = true;
  let endMs: number | null = null;
  let fadeOutSec: number | null = null;
  let ease = 'sineInOut';

  if (lowerName === 'screen fade' || lowerName === 'camera fade') {
    const parts = ev.value1.split(',').map((s) => s.trim());
    const candidate = parts.length === 1 ? Number(parts[0]) : Number(parts[parts.length - 1]);
    if (Number.isFinite(candidate) && candidate >= 0 && candidate <= 1) {
      blackAlpha = candidate;
    }
    if (blackAlpha < 0) blackAlpha = 1;
    const d = Number(ev.value2.trim());
    if (Number.isFinite(d) && d >= 0) {
      durationSec = Math.min(20, d);
    }
  } else if (lowerName === 'fade ui' || lowerName === 'hud fade') {
    const a = Number(ev.value1.trim());
    if (Number.isFinite(a) && a >= 0) {
      const clamped = Math.min(1, a);
      hudAlpha = clamped;
      arrowsAlpha = clamped;
    }
    const d = Number(ev.value2.trim());
    if (Number.isFinite(d) && d >= 0) {
      durationSec = Math.min(20, d);
    }
  } else if (lowerName === 'fade arrows' || lowerName === 'arrows fade') {
    const a = Number(ev.value1.trim());
    if (Number.isFinite(a) && a >= 0) {
      arrowsAlpha = Math.min(1, a);
    }
    const d = Number(ev.value2.trim());
    if (Number.isFinite(d) && d >= 0) {
      durationSec = Math.min(20, d);
    }
  } else if (isArrowOnly || isHudOnly || lowerName === 'hide ui' || lowerName === 'show ui' || lowerName === 'toggle ui') {
    const d = Number(ev.value2.trim());
    if (Number.isFinite(d) && d >= 0) {
      durationSec = Math.min(20, d);
    }
  }

  for (const src of [ev.value1, ev.value2]) {
    for (const token of src.split(';')) {
      const idx = token.indexOf('=');
      if (idx <= 0) continue;
      const k = token.slice(0, idx).trim().toLowerCase();
      const v = token.slice(idx + 1).trim();
      if (!v) continue;

      if (k === 'action' || k === 'mode') {
        const m = v.toLowerCase();
        if (m === 'reveal') action = 'show';
        else if (m === 'intro' || m === 'hide' || m === 'show' || m === 'toggle' || m === 'fade') action = m;
      } else if (k === 'black' || k === 'blackout') {
        const num = Number(v);
        if (Number.isFinite(num)) blackAlpha = num < 0 ? -1 : Math.min(1, num);
        else {
          const b = parseOptionalBoolFlag(v);
          if (b !== null) blackAlpha = b ? 1 : 0;
        }
      } else if (k === 'hud') {
        const num = Number(v);
        if (Number.isFinite(num)) hudAlpha = num < 0 ? -1 : Math.min(1, num);
        else {
          const b = parseOptionalBoolFlag(v);
          if (b !== null) hudAlpha = b ? 1 : 0;
        }
      } else if (k === 'arrows' || k === 'strums' || k === 'flechas') {
        const num = Number(v);
        if (Number.isFinite(num)) arrowsAlpha = num < 0 ? -1 : Math.min(1, num);
        else {
          const b = parseOptionalBoolFlag(v);
          if (b !== null) arrowsAlpha = b ? 1 : 0;
        }
      } else if (k === 'dur' || k === 'duration') {
        const num = Number(v);
        if (Number.isFinite(num) && num >= 0) durationSec = Math.min(25, num);
      } else if (k === 'enddur' || k === 'end_dur' || k === 'fadeout' || k === 'outdur') {
        const num = Number(v);
        if (Number.isFinite(num) && num >= 0) fadeOutSec = Math.min(25, num);
      } else if (k === 'endms' || k === 'end_ms') {
        const num = Number(v);
        if (Number.isFinite(num) && num > 0) endMs = Math.min(600000, num);
      } else if (k === 'revealms' || k === 'reveal_ms' || k === 'delayms') {
        const num = Number(v);
        if (Number.isFinite(num) && num >= 0) revealDelayMs = Math.min(600000, num);
      } else if (k === 'onstart' || k === 'on_start') {
        const b = parseOptionalBoolFlag(v);
        if (b !== null) revealOnSongStart = b;
      } else if (k === 'ease') {
        ease = v;
      }
    }
  }

  const hidesAtStart =
    timeMs <= 120 &&
    (action === 'hide' ||
      (action === 'fade' &&
        (blackAlpha >= 0.85 ||
          (hudAlpha >= 0 && hudAlpha <= 0.15) ||
          (arrowsAlpha >= 0 && arrowsAlpha <= 0.15))));
  const isIntroBlackout = action === 'intro' || hidesAtStart;

  return {
    isUiBlackoutEvent: true,
    isIntroBlackout,
    action,
    blackAlpha: action === 'intro' && blackAlpha < 0 ? 1 : blackAlpha,
    hudAlpha,
    arrowsAlpha,
    durationSec: action === 'intro' && durationSec <= 0.01 ? 0.65 : durationSec,
    revealDelayMs,
    revealOnSongStart: isIntroBlackout && endMs === null ? revealOnSongStart || revealDelayMs > 0 : false,
    endMs,
    fadeOutSec,
    ease,
  };
}

/**
 * Tipos canónicos de notas especiales compatibles con `pulse_core::chart::NoteSpecialKind`.
 */
export type NoteSpecialType = 'default' | 'hurt' | 'instakill' | 'dodge' | 'alt' | 'no_anim';

/**
 * Backends gráficos reconocidos por `pulse_core::gfx_backend::RenderBackendKind`.
 */
export type RenderBackendKind = 'canvas2d' | 'gles2' | 'gles3' | 'vulkan';

/**
 * Normaliza cadenas libres de tipo de nota (ej. `Hurt Note`, `mine`, `kill_mine`, `dodge`, `alt`)
 * hacia el identificador canónico de BeatForge Studio.
 */
export function parseSpecialNoteType(raw?: string | null): NoteSpecialType {
  const clean = (raw ?? '').trim().toLowerCase().replace(/[-\s]+/g, '_');
  if (!clean || clean === 'default' || clean === 'normal' || clean === 'gf_sing' || clean === 'gf') {
    return 'default';
  }
  if (
    clean === 'hurt' ||
    clean === 'hurt_note' ||
    clean === 'mine' ||
    clean === 'mina' ||
    clean === 'damage' ||
    clean === 'danger' ||
    clean === 'peligro' ||
    clean === 'x'
  ) {
    return 'hurt';
  }
  if (
    clean === 'instakill' ||
    clean === 'insta_kill' ||
    clean === 'death' ||
    clean === 'death_note' ||
    clean === 'kill' ||
    clean === 'kill_mine' ||
    clean === 'muerte'
  ) {
    return 'instakill';
  }
  if (clean === 'dodge' || clean === 'dodge_note' || clean === 'esquive' || clean === 'warning' || clean === 'parry') {
    return 'dodge';
  }
  if (clean === 'alt' || clean === 'alt_animation' || clean === 'alt_anim' || clean === 'hey') {
    return 'alt';
  }
  if (clean === 'no_anim' || clean === 'no_animation' || clean === 'sin_anim') {
    return 'no_anim';
  }
  if (clean.includes('instakill') || clean.includes('death') || clean.includes('kill')) {
    return 'instakill';
  }
  if (clean.includes('hurt') || clean.includes('mine') || clean.includes('mina')) {
    return 'hurt';
  }
  if (clean.includes('dodge') || clean.includes('esquiv')) {
    return 'dodge';
  }
  if (clean.includes('alt')) {
    return 'alt';
  }
  if (clean.includes('no_anim') || clean.includes('noanim')) {
    return 'no_anim';
  }
  return 'default';
}

/**
 * Convierte un tipo canónico de nota especial a su código binario en `BFGP` v2 (`nf` bits 4..7).
 */
export function noteSpecialTypeToCode(kind: NoteSpecialType): number {
  switch (kind) {
    case 'hurt':
      return 1;
    case 'instakill':
      return 2;
    case 'dodge':
      return 3;
    case 'alt':
      return 4;
    case 'no_anim':
      return 5;
    default:
      return 0;
  }
}

/**
 * Convierte el código numérico almacenado en `nf` bits 4..7 al tipo canónico de nota especial.
 */
export function noteSpecialCodeToType(code: number): NoteSpecialType {
  switch (code & 0xf) {
    case 1:
      return 'hurt';
    case 2:
      return 'instakill';
    case 3:
      return 'dodge';
    case 4:
      return 'alt';
    case 5:
      return 'no_anim';
    default:
      return 'default';
  }
}

/**
 * Indica si una nota debe renderizarse con la flecha especial marcada con una "X" (`hurt` o `instakill`).
 */
export function isHazardXNote(kind: NoteSpecialType | string): boolean {
  const normalized = parseSpecialNoteType(kind);
  return normalized === 'hurt' || normalized === 'instakill';
}

/**
 * Normaliza la clave del backend gráfico seleccionado para el proyecto (`gles3` por defecto, `gles2`, `canvas2d`, `vulkan`).
 */
export function normalizeRenderBackendKind(raw?: string | null): RenderBackendKind {
  switch ((raw ?? '').trim().toLowerCase()) {
    case 'canvas2d':
    case 'canvas':
      return 'canvas2d';
    case 'gles2':
    case 'opengl_es2':
    case 'opengles2':
      return 'gles2';
    case 'gles3':
    case 'gles':
    case 'opengl_es3':
    case 'opengles3':
      return 'gles3';
    case 'vulkan':
    case 'vk':
      return 'vulkan';
    default:
      return 'gles3';
  }
}

export interface GameplayGfxCapabilitiesInput {
  gles3Supported: boolean;
  gles2Supported: boolean;
  eglContextEs3Created?: boolean;
  eglContextEs2Created?: boolean;
  shaderCompileOk?: boolean;
}

export interface ResolvedGameplayRenderPlan {
  requestedBackend: RenderBackendKind;
  activeBackend: RenderBackendKind;
  label: string;
  fellBackToEs2: boolean;
  fellBackToCanvas: boolean;
}

/**
 * Resuelve el backend activo en tiempo de ejecución siguiendo la política:
 * `GLES 3.0` por defecto -> fallback automático a `GLES 2.0` -> respaldo seguro `Canvas 2D`.
 */
export function resolveActiveGameplayRenderBackend(
  preferredRaw: string | null | undefined,
  caps: GameplayGfxCapabilitiesInput
): ResolvedGameplayRenderPlan {
  const requested = normalizeRenderBackendKind(preferredRaw);
  if (requested === 'canvas2d') {
    return {
      requestedBackend: requested,
      activeBackend: 'canvas2d',
      label: 'Canvas 2D',
      fellBackToEs2: false,
      fellBackToCanvas: false,
    };
  }

  const shaderOk = caps.shaderCompileOk ?? true;
  if (!shaderOk) {
    return {
      requestedBackend: requested,
      activeBackend: 'canvas2d',
      label: 'Canvas 2D (Fallback)',
      fellBackToEs2: false,
      fellBackToCanvas: true,
    };
  }

  const preferEs3 = requested !== 'gles2';
  const es3Available = caps.gles3Supported && (caps.eglContextEs3Created ?? true);
  if (preferEs3 && es3Available) {
    return {
      requestedBackend: requested,
      activeBackend: 'gles3',
      label: 'GLES 3.0',
      fellBackToEs2: false,
      fellBackToCanvas: false,
    };
  }

  const es2Available = caps.gles2Supported && (caps.eglContextEs2Created ?? true);
  if (es2Available) {
    const fellBackToEs2 = preferEs3;
    return {
      requestedBackend: requested,
      activeBackend: 'gles2',
      label: fellBackToEs2 ? 'GLES 2.0 (Fallback)' : 'GLES 2.0',
      fellBackToEs2,
      fellBackToCanvas: false,
    };
  }

  return {
    requestedBackend: requested,
    activeBackend: 'canvas2d',
    label: 'Canvas 2D (Fallback)',
    fellBackToEs2: false,
    fellBackToCanvas: true,
  };
}

export interface GlesRingBatchSlice {
  byteOffset: number;
  nextQuadCursor: number;
  overflowed: boolean;
}

/**
 * Calcula el desplazamiento en bytes dentro del VBO activo del anillo triple (`glBufferSubData`)
 * para evitar reasignaciones con `glBufferData` por cada cambio de textura en GLES 3.0 / 2.0.
 */
export function computeGlesRingBatchSlice(
  ringQuadCursor: number,
  quadCount: number,
  ringQuadsCapacity = 2048,
  bytesPerQuad = 4 * 8 * 4
): GlesRingBatchSlice {
  if (quadCount <= 0) {
    return {
      byteOffset: Math.max(0, ringQuadCursor) * bytesPerQuad,
      nextQuadCursor: Math.max(0, ringQuadCursor),
      overflowed: false,
    };
  }
  const safeCursor = Math.max(0, ringQuadCursor);
  const overflowed = safeCursor + quadCount > ringQuadsCapacity;
  const startQuad = overflowed ? 0 : safeCursor;
  return {
    byteOffset: startQuad * bytesPerQuad,
    nextQuadCursor: startQuad + quadCount,
    overflowed,
  };
}

export interface GameplayCutoutLayoutPolicy {
  applyRootCutoutPadding: boolean;
  applyHudEdgeCutoutPadding: boolean;
  paintRootBgDark: boolean;
}

/**
 * Define la política de bordes para pantallas con Dynamic Display / punch-hole:
 * en Gameplay el mundo y la superficie GLES/Canvas ocupan el 100% detrás de la muesca,
 * mientras solo los overlays HUD laterales respetan `displayCutoutPadding`.
 */
export function resolveGameplayCutoutPolicy(
  isGameplayScreen: boolean,
  preferredBackendRaw?: string | null
): GameplayCutoutLayoutPolicy {
  if (!isGameplayScreen) {
    return {
      applyRootCutoutPadding: true,
      applyHudEdgeCutoutPadding: false,
      paintRootBgDark: true,
    };
  }
  const backend = normalizeRenderBackendKind(preferredBackendRaw);
  return {
    applyRootCutoutPadding: false,
    applyHudEdgeCutoutPadding: true,
    paintRootBgDark: backend === 'canvas2d',
  };
}

/**
 * Migra el modelo seleccionado en preferencias cuando un preset antiguo ha sido retirado
 * y no figura en los modelos personalizados del usuario.
 */
export function resolveAvailableOpenRouterModel(
  storedModel: string | null | undefined,
  removedPresetIds: ReadonlySet<string>,
  customModels: readonly string[],
  defaultModel = 'openrouter/free'
): string {
  const clean = (storedModel ?? '').trim();
  if (!clean) return defaultModel;
  if (removedPresetIds.has(clean) && !customModels.includes(clean)) {
    return defaultModel;
  }
  return clean;
}

export interface ArrowSparrowMatch {
  kind: 'arrow' | 'receptor' | 'hurt';
  direction?: 'left' | 'down' | 'up' | 'right';
}

/**
 * Clasifica un `<SubTexture name="...">` dentro de un atlas `NOTE_assets.xml` estándar de mods
 * (flechas `purple/blue/green/red`, receptores `arrowLEFT/DOWN/UP/RIGHT` y minas/notas X `hurt/mine`),
 * ignorando cuadros auxiliares (`hold`, `tail`, `end`, `piece`, `confirm`, `press`).
 * Espejo exacto de `pulse_core::svg_skin::import_arrow_sparrow_atlas`.
 */
export function matchArrowSparrowSubTexture(subTexName: string): ArrowSparrowMatch | null {
  const low = subTexName.trim().toLowerCase().replace(/[_\-\s0-9]/g, '');
  if (!low) return null;

  const isReceptor =
    low.startsWith('arrow') && !low.includes('confirm') && !low.includes('press');
  if (isReceptor) {
    if (low.includes('left') || low.includes('izq')) return { kind: 'receptor', direction: 'left' };
    if (low.includes('down') || low.includes('abajo')) return { kind: 'receptor', direction: 'down' };
    if (low.includes('up') || low.includes('arriba')) return { kind: 'receptor', direction: 'up' };
    if (low.includes('right') || low.includes('der')) return { kind: 'receptor', direction: 'right' };
    return null;
  }

  if (
    low.includes('hurt') ||
    low.includes('mine') ||
    low.includes('mina') ||
    low.includes('death') ||
    low.includes('kill') ||
    low.includes('danger')
  ) {
    return { kind: 'hurt' };
  }

  const isFx =
    low.includes('hold') ||
    low.includes('tail') ||
    low.includes('end') ||
    low.includes('piece') ||
    low.includes('confirm') ||
    low.includes('press');
  if (isFx) {
    return null;
  }

  if (low === 'purple' || low.includes('purple') || low.includes('left') || low.includes('izq')) {
    return { kind: 'arrow', direction: 'left' };
  }
  if (low === 'blue' || low.includes('blue') || low.includes('down') || low.includes('abajo')) {
    return { kind: 'arrow', direction: 'down' };
  }
  if (low === 'green' || low.includes('green') || low.includes('up') || low.includes('arriba')) {
    return { kind: 'arrow', direction: 'up' };
  }
  if (low === 'red' || low.includes('red') || low.includes('right') || low.includes('der')) {
    return { kind: 'arrow', direction: 'right' };
  }
  return null;
}

// Bit 15 dedicado al paquete HealthBar para no colisionar con splashLanesMask (bits 20..23)
export const BFGP_MASK_HAS_HB_PACKET = 1 << 15;
export const BFGP_MASK_HAS_VIDEO_PACKET = 1 << 24;
export const BFGP_MASK_VIDEO_ACTIVE = 1 << 25;
export const BFGP_MASK_VIDEO_PAUSE_SONG = 1 << 30;
export const BFGP_MASK_VIDEO_SKIP_ALLOWED = (1 << 31) >>> 0;

export interface BfgpVideoMaskState {
  hasVideoPacket: boolean;
  videoActive: boolean;
  videoPhase: number;
  videoLayer: number;
  videoPauseSong: boolean;
  videoSkipAllowed: boolean;
}

/**
 * Decodifica los bits superiores `24..31` del campo `masks` en la cabecera `BFGP` v2 (`168B`):
 * bit 24 = `hasVideoPacket`, bit 25 = `videoActive`, bits 26..27 = `videoPhase` (`0..3`),
 * bits 28..29 = `videoLayer` (`0..2`), bit 30 = `videoPauseSong`, bit 31 = `videoSkipAllowed`.
 */
export function decodeBfgpVideoMask(masks: number): BfgpVideoMaskState {
  const u = masks >>> 0;
  return {
    hasVideoPacket: (u & BFGP_MASK_HAS_VIDEO_PACKET) !== 0,
    videoActive: (u & BFGP_MASK_VIDEO_ACTIVE) !== 0,
    videoPhase: (u >>> 26) & 0x3,
    videoLayer: (u >>> 28) & 0x3,
    videoPauseSong: (u & BFGP_MASK_VIDEO_PAUSE_SONG) !== 0,
    videoSkipAllowed: (u & BFGP_MASK_VIDEO_SKIP_ALLOWED) !== 0,
  };
}

export interface BfgpExtensionFlags {
  gameOver: boolean;
  gameOverPhase: number;
  botplay: boolean;
  practiceMode: boolean;
  vignetteOverHud: boolean;
}

/**
 * Decodifica los bits extendidos `9..14` del campo `flags` en la cabecera `BFGP` v2 (`168B`):
 * bit 9 = `gameOver`, bits 10..11 = `gameOverPhase` (`0..3`), bit 12 = `botplay`,
 * bit 13 = `practiceMode`, bit 14 = `vignetteOverHud`.
 */
export function decodeBfgpExtensionFlags(flags: number): BfgpExtensionFlags {
  return {
    gameOver: (flags & (1 << 9)) !== 0,
    gameOverPhase: (flags >>> 10) & 0x3,
    botplay: (flags & (1 << 12)) !== 0,
    practiceMode: (flags & (1 << 13)) !== 0,
    vignetteOverHud: (flags & (1 << 14)) !== 0,
  };
}

/**
 * Extrae el código de nota especial (`0..5`) codificado en `noteFlags` bits 4..7 de cada nota visible `BFGP` v2.
 */
export function decodeBfgpNoteKindCode(noteFlags: number): number {
  return (noteFlags >>> 4) & 0xf;
}

export interface AtlasFrameBox {
  width: number;
  height: number;
  frameX: number;
  frameY: number;
  frameWidth: number;
  frameHeight: number;
  rotated?: boolean;
}

export interface NormalizedAtlasFramesResult {
  unifiedWidth: number;
  unifiedHeight: number;
  animations: Record<string, AtlasFrameBox[]>;
}

/**
 * Centra horizontalmente y alinea a la base todas las animaciones de un atlas dentro de un
 * lienzo lógico unificado (`frameWidth x frameHeight`), preservando el movimiento relativo
 * entre frames de cada animación y normalizando frames sin recorte.
 * Espejo exacto de `pulse_core::sparrow::SparrowAtlas::normalize_and_center_animations`.
 */
export function normalizeAndCenterAtlasFrames(
  animations: Record<string, AtlasFrameBox[]>,
): NormalizedAtlasFramesResult {
  let unifiedW = 1;
  let unifiedH = 1;

  interface AnimLayout {
    prefix: string;
    spanW: number;
    spanH: number;
    relOffsets: Array<[number, number]>;
  }

  const layouts: AnimLayout[] = [];
  for (const [prefix, frames] of Object.entries(animations)) {
    if (!frames || frames.length === 0) continue;

    const visDims = frames.map((f): [number, number] => [
      Math.max(1, f.rotated ? f.height : f.width),
      Math.max(1, f.rotated ? f.width : f.height),
    ]);

    const hasOffsets = frames.some(
      (f, idx) =>
        f.frameX !== 0 ||
        f.frameY !== 0 ||
        f.frameWidth > visDims[idx][0] ||
        f.frameHeight > visDims[idx][1],
    );

    let spanW = 1;
    let spanH = 1;
    let relOffsets: Array<[number, number]> = [];

    if (!hasOffsets) {
      for (const [vw, vh] of visDims) {
        spanW = Math.max(spanW, vw);
        spanH = Math.max(spanH, vh);
      }
      relOffsets = visDims.map(([vw, vh]) => [
        Math.trunc(Math.max(0, spanW - vw) / 2),
        Math.max(0, spanH - vh),
      ]);
    } else {
      let minX = Number.POSITIVE_INFINITY;
      let minY = Number.POSITIVE_INFINITY;
      let maxX = Number.NEGATIVE_INFINITY;
      let maxY = Number.NEGATIVE_INFINITY;
      const rawCoords: Array<[number, number]> = [];

      for (let i = 0; i < frames.length; i += 1) {
        const f = frames[i];
        const [vw, vh] = visDims[i];
        const vx0 = -f.frameX;
        const vy0 = -f.frameY;
        const vx1 = vx0 + vw;
        const vy1 = vy0 + vh;
        minX = Math.min(minX, vx0);
        minY = Math.min(minY, vy0);
        maxX = Math.max(maxX, vx1);
        maxY = Math.max(maxY, vy1);
        rawCoords.push([vx0, vy0]);
      }

      spanW = Math.max(1, maxX - minX);
      spanH = Math.max(1, maxY - minY);
      relOffsets = rawCoords.map(([vx0, vy0]) => [vx0 - minX, vy0 - minY]);
    }

    unifiedW = Math.max(unifiedW, spanW);
    unifiedH = Math.max(unifiedH, spanH);
    layouts.push({ prefix, spanW, spanH, relOffsets });
  }

  const out: Record<string, AtlasFrameBox[]> = {};
  for (const [prefix, frames] of Object.entries(animations)) {
    out[prefix] = frames.map((f) => ({ ...f }));
  }

  for (const layout of layouts) {
    const frames = out[layout.prefix];
    if (!frames) continue;
    const padX = Math.trunc(Math.max(0, unifiedW - layout.spanW) / 2);
    const padY = Math.max(0, unifiedH - layout.spanH);
    for (let i = 0; i < frames.length; i += 1) {
      const [rx, ry] = layout.relOffsets[i];
      const fx = -(rx + padX);
      const fy = -(ry + padY);
      frames[i].frameX = fx === 0 ? 0 : fx;
      frames[i].frameY = fy === 0 ? 0 : fy;
      frames[i].frameWidth = unifiedW;
      frames[i].frameHeight = unifiedH;
    }
  }

  return {
    unifiedWidth: unifiedW,
    unifiedHeight: unifiedH,
    animations: out,
  };
}

export interface StageImportDimensionParams {
  role: 'background' | 'player' | 'opponent' | 'decoration';
  width: number;
  height: number;
  isAtlas?: boolean;
  idleHeight?: number;
}

/**
 * Calcula las dimensiones lógicas (`1280x720`) de una entidad al importar PNG/ASTC o atlas XML/JSON
 * en escenario, evitando que hojas completas o sprites pequeños queden diminutos o aplastados.
 * Espejo exacto de `StageEntity::fit_dimensions_to_atlas` / `fit_dimensions_to_image`.
 */
export function computeStageImportDimensions(
  params: StageImportDimensionParams,
): { width: number; height: number } {
  const w = Math.max(1, params.width);
  const h = Math.max(1, params.height);

  if (params.isAtlas) {
    const idleH = Math.max(1, params.idleHeight ?? h);
    if (params.role === 'background') {
      const cover = Math.max(1280 / w, 720 / h);
      return {
        width: Math.min(2560, Math.max(1280, w * cover)),
        height: Math.min(1440, Math.max(720, h * cover)),
      };
    }
    if (params.role === 'player' || params.role === 'opponent') {
      const fit = Math.min(380 / idleH, 640 / w, 520 / h);
      return {
        width: Math.max(140, w * fit),
        height: Math.max(160, h * fit),
      };
    }
    const fit = Math.min(320 / idleH, 640 / w, 460 / h);
    return {
      width: Math.max(120, w * fit),
      height: Math.max(120, h * fit),
    };
  }

  if (params.role === 'background') {
    const cover = Math.max(1280 / w, 720 / h);
    return {
      width: Math.min(2560, Math.max(1280, w * cover)),
      height: Math.min(1440, Math.max(720, h * cover)),
    };
  }
  if (params.role === 'player' || params.role === 'opponent') {
    const fit = Math.min(520 / w, 380 / h);
    return {
      width: Math.min(560, Math.max(140, w * fit)),
      height: Math.min(460, Math.max(160, h * fit)),
    };
  }
  const fit = Math.min(560 / w, 320 / h);
  return {
    width: Math.min(640, Math.max(120, w * fit)),
    height: Math.min(420, Math.max(120, h * fit)),
  };
}

export interface RgbaAtlasFrameBox extends AtlasFrameBox {
  x: number;
  y: number;
}

export interface AlignedRgbaAtlasResult {
  unifiedWidth: number;
  unifiedHeight: number;
  animations: Record<string, RgbaAtlasFrameBox[]>;
}

function medianNumber(values: number[]): number {
  if (values.length === 0) return 0;
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) * 0.5;
}

function sampleFrameAlphaRgba(
  f: RgbaAtlasFrameBox,
  lx: number,
  ly: number,
  imgW: number,
  imgH: number,
  rgba: Uint8Array,
): number {
  const tx = f.rotated ? f.x + (f.width - 1 - ly) : f.x + lx;
  const ty = f.rotated ? f.y + lx : f.y + ly;
  if (tx < 0 || ty < 0 || tx >= imgW || ty >= imgH) return 0;
  const idx = (ty * imgW + tx) * 4 + 3;
  return rgba[idx] ?? 0;
}

function detectFrameFootAnchorRgba(
  f: RgbaAtlasFrameBox,
  imgW: number,
  imgH: number,
  rgba: Uint8Array,
): { footX: number; floorY: number; hasOpaque: boolean } {
  const vw = Math.max(1, f.rotated ? f.height : f.width);
  const vh = Math.max(1, f.rotated ? f.width : f.height);
  const stepX = vw > 640 ? 2 : 1;
  const minRowHits = vw >= 8 && stepX === 1 ? 2 : 1;

  for (const threshold of [28, 1]) {
    let opMinY = Number.POSITIVE_INFINITY;
    let opMaxYExcl = 0;

    for (let ly = 0; ly < vh; ly += 1) {
      let rowHits = 0;
      for (let lx = 0; lx < vw; lx += stepX) {
        if (sampleFrameAlphaRgba(f, lx, ly, imgW, imgH, rgba) >= threshold) {
          rowHits += 1;
          if (rowHits >= minRowHits) break;
        }
      }
      if (rowHits >= minRowHits) {
        opMinY = Math.min(opMinY, ly);
        opMaxYExcl = ly + 1;
      }
    }

    if (opMaxYExcl <= opMinY) continue;

    const opH = opMaxYExcl - opMinY;
    const bandH = Math.min(120, Math.max(6, Math.round(opH * 0.16)));
    const bandY0 = Math.max(opMinY, opMaxYExcl - bandH);

    let sumX = 0;
    let count = 0;
    for (let ly = bandY0; ly < opMaxYExcl; ly += 1) {
      for (let lx = 0; lx < vw; lx += 1) {
        if (sampleFrameAlphaRgba(f, lx, ly, imgW, imgH, rgba) >= threshold) {
          sumX += lx + 0.5;
          count += 1;
        }
      }
    }

    const footX = count > 0 ? sumX / count : vw * 0.5;
    return { footX, floorY: opMaxYExcl, hasOpaque: true };
  }

  return { footX: vw * 0.5, floorY: vh, hasOpaque: false };
}

/**
 * Alinea las animaciones de un atlas usando el análisis de píxeles opacos (centro de pies y suelo)
 * sobre un lienzo simétrico centrado en `unifiedWidth / 2`. Espejo exacto de
 * `pulse_core::sparrow::SparrowAtlas::align_animations_with_rgba`.
 */
export function alignAtlasAnimationsWithRgba(
  animations: Record<string, RgbaAtlasFrameBox[]>,
  imgW: number,
  imgH: number,
  rgba: Uint8Array,
): AlignedRgbaAtlasResult {
  if (imgW <= 0 || imgH <= 0 || rgba.length < imgW * imgH * 4) {
    const fallback = normalizeAndCenterAtlasFrames(animations);
    const out: Record<string, RgbaAtlasFrameBox[]> = {};
    for (const [k, frames] of Object.entries(animations)) {
      const aligned = fallback.animations[k] ?? [];
      out[k] = frames.map((orig, i) => ({
        ...orig,
        ...(aligned[i] ?? {}),
      }));
    }
    return {
      unifiedWidth: fallback.unifiedWidth,
      unifiedHeight: fallback.unifiedHeight,
      animations: out,
    };
  }

  type Group =
    | {
        kind: 'perAnim';
        prefix: string;
        footX: number;
        floorY: number;
        frames: Array<[number, number]>;
      }
    | {
        kind: 'perFrame';
        prefix: string;
        frames: Array<[number, number]>;
      };

  const groups: Group[] = [];
  let maxHalfW = 1;
  let maxTopExtent = 1;
  let maxBottomExtent = 0;

  for (const [prefix, frames] of Object.entries(animations)) {
    if (!frames || frames.length === 0) continue;

    let hasOffsets = false;
    const specs = frames.map((f) => {
      const vw = Math.max(1, f.rotated ? f.height : f.width);
      const vh = Math.max(1, f.rotated ? f.width : f.height);
      if (f.frameX !== 0 || f.frameY !== 0 || f.frameWidth > vw || f.frameHeight > vh) {
        hasOffsets = true;
      }
      const anchor = detectFrameFootAnchorRgba(f, imgW, imgH, rgba);
      return {
        vx0: -f.frameX,
        vy0: -f.frameY,
        vw,
        vh,
        ...anchor,
      };
    });

    if (!hasOffsets) {
      const perFrames: Array<[number, number]> = [];
      for (const s of specs) {
        const fx = Math.round(s.footX);
        const fy = Math.round(s.floorY);
        maxHalfW = Math.max(maxHalfW, Math.max(1, fx), Math.max(1, s.vw - fx));
        maxTopExtent = Math.max(maxTopExtent, Math.max(1, fy));
        maxBottomExtent = Math.max(maxBottomExtent, Math.max(0, s.vh - fy));
        perFrames.push([fx, fy]);
      }
      groups.push({ kind: 'perFrame', prefix, frames: perFrames });
    } else {
      let rectMinX = Number.POSITIVE_INFINITY;
      let rectMinY = Number.POSITIVE_INFINITY;
      let rectMaxX = Number.NEGATIVE_INFINITY;
      let rectMaxY = Number.NEGATIVE_INFINITY;
      const footSamples: number[] = [];
      const floorSamples: number[] = [];
      const rawCoords: Array<[number, number]> = [];

      for (const s of specs) {
        rectMinX = Math.min(rectMinX, s.vx0);
        rectMinY = Math.min(rectMinY, s.vy0);
        rectMaxX = Math.max(rectMaxX, s.vx0 + s.vw);
        rectMaxY = Math.max(rectMaxY, s.vy0 + s.vh);
        rawCoords.push([s.vx0, s.vy0]);
        if (s.hasOpaque) {
          footSamples.push(s.vx0 + s.footX);
          floorSamples.push(s.vy0 + s.floorY);
        }
      }

      const animFootX =
        footSamples.length > 0
          ? Math.round(medianNumber(footSamples))
          : Math.round((rectMinX + rectMaxX) * 0.5);
      const animFloorY =
        floorSamples.length > 0 ? Math.round(medianNumber(floorSamples)) : rectMaxY;

      maxHalfW = Math.max(
        maxHalfW,
        Math.max(1, animFootX - rectMinX),
        Math.max(1, rectMaxX - animFootX),
      );
      maxTopExtent = Math.max(maxTopExtent, Math.max(1, animFloorY - rectMinY));
      maxBottomExtent = Math.max(maxBottomExtent, Math.max(0, rectMaxY - animFloorY));
      groups.push({
        kind: 'perAnim',
        prefix,
        footX: animFootX,
        floorY: animFloorY,
        frames: rawCoords,
      });
    }
  }

  const unifiedW = Math.max(1, maxHalfW * 2);
  const unifiedH = Math.max(1, maxTopExtent + maxBottomExtent);

  const out: Record<string, RgbaAtlasFrameBox[]> = {};
  for (const [prefix, frames] of Object.entries(animations)) {
    out[prefix] = frames.map((f) => ({ ...f }));
  }

  for (const g of groups) {
    const frames = out[g.prefix];
    if (!frames) continue;
    if (g.kind === 'perAnim') {
      const shiftX = maxHalfW - g.footX;
      const shiftY = maxTopExtent - g.floorY;
      for (let i = 0; i < frames.length; i += 1) {
        const [vx0, vy0] = g.frames[i];
        const fx = -(vx0 + shiftX);
        const fy = -(vy0 + shiftY);
        frames[i].frameX = fx === 0 ? 0 : fx;
        frames[i].frameY = fy === 0 ? 0 : fy;
        frames[i].frameWidth = unifiedW;
        frames[i].frameHeight = unifiedH;
      }
    } else {
      for (let i = 0; i < frames.length; i += 1) {
        const [fxAnchor, fyAnchor] = g.frames[i];
        const fx = -(maxHalfW - fxAnchor);
        const fy = -(maxTopExtent - fyAnchor);
        frames[i].frameX = fx === 0 ? 0 : fx;
        frames[i].frameY = fy === 0 ? 0 : fy;
        frames[i].frameWidth = unifiedW;
        frames[i].frameHeight = unifiedH;
      }
    }
  }

  return { unifiedWidth: unifiedW, unifiedHeight: unifiedH, animations: out };
}

export type FlipAnimKind =
  | 'idle'
  | 'left'
  | 'down'
  | 'up'
  | 'right'
  | 'missLeft'
  | 'missDown'
  | 'missUp'
  | 'missRight'
  | 'deathStart'
  | 'deathLoop'
  | 'deathConfirm';

/**
 * Resuelve la animación horizontal de personaje cuando `flipX` está activo:
 * al espejar el sprite en pantalla, `left <-> right` y `missLeft <-> missRight` se invierten
 * salvo cuando un descriptor externo con `flip_x: true` ya asignó prefijos pre-invertidos.
 * Espejo exacto de `pulse_android::session::resolve_anim_for_entity_flip`.
 */
export function resolveCharacterAnimWithFlipX(params: {
  flipX: boolean;
  anim: FlipAnimKind;
  descriptorFlipX?: boolean | null;
  leftPrefix?: string;
  rightPrefix?: string;
}): FlipAnimKind {
  if (!params.flipX) return params.anim;

  if (params.descriptorFlipX === true) {
    const leftPref = (params.leftPrefix ?? '').toLowerCase();
    const rightPref = (params.rightPrefix ?? '').toLowerCase();
    const leftPointsRight =
      (leftPref.includes('right') || leftPref.includes('der')) &&
      !leftPref.includes('left') &&
      !leftPref.includes('izq');
    const rightPointsLeft =
      (rightPref.includes('left') || rightPref.includes('izq')) &&
      !rightPref.includes('right') &&
      !rightPref.includes('der');
    if (leftPointsRight && rightPointsLeft) {
      return params.anim;
    }
  }

  switch (params.anim) {
    case 'left':
      return 'right';
    case 'right':
      return 'left';
    case 'missLeft':
      return 'missRight';
    case 'missRight':
      return 'missLeft';
    default:
      return params.anim;
  }
}

export interface RepackedAtlasFrameBox extends RgbaAtlasFrameBox {
  uniqueSlot: number | null;
  dead: boolean;
}

export interface OptimizeSparrowAtlasResult {
  deadFramesRemoved: number;
  duplicateFramesMerged: number;
  trimmedFrames: number;
  prunedUnusedAnims: number;
  uniqueSpriteCount: number;
  modified: boolean;
  animations: Record<string, RepackedAtlasFrameBox[]>;
}

/**
 * Analiza y optimiza un atlas Sparrow en memoria: recorta bordes transparentes (`alpha < 2`),
 * neutraliza frames muertos/vacíos hacia `(0, 0) 1×1` conservando el conteo de timeline,
 * canoniza RGB tras alfa cero para deduplicar frames idénticos y poda animaciones sin uso ni
 * referencia en scripts/eventos. Espejo lógico de `pulse_core::atlas_repack::optimize_and_repack_sparrow_atlas`.
 */
export function optimizeSparrowAtlasPlan(params: {
  animations: Record<string, RgbaAtlasFrameBox[]>;
  bindings?: Record<string, string | null | undefined>;
  referencedPrefixes?: string[];
  imgW: number;
  imgH: number;
  rgba: Uint8Array;
}): OptimizeSparrowAtlasResult {
  const { animations, bindings, referencedPrefixes, imgW, imgH, rgba } = params;
  const boundPrefixes = new Set<string>(
    Object.values(bindings ?? {}).filter((v): v is string => typeof v === 'string' && v.length > 0),
  );
  const refSet = referencedPrefixes ? new Set<string>(referencedPrefixes) : null;

  const allPrefixes = Object.keys(animations);
  let keptPrefixes: string[] = [];
  let prunedUnusedAnims = 0;

  for (const prefix of allPrefixes) {
    const isBound = boundPrefixes.has(prefix);
    const isScriptRef = refSet !== null && refSet.has(prefix);
    if (boundPrefixes.size === 0 || isBound || isScriptRef || refSet === null) {
      keptPrefixes.push(prefix);
    } else {
      prunedUnusedAnims += 1;
    }
  }
  if (keptPrefixes.length === 0 && allPrefixes.length > 0) {
    keptPrefixes = [...allPrefixes];
    prunedUnusedAnims = 0;
  }

  const ALPHA_TRIM_THRESHOLD = 2;
  const uniqueBytes: Uint8Array[] = [];
  const buckets = new Map<string, number[]>();

  let deadFramesRemoved = 0;
  let duplicateFramesMerged = 0;
  let trimmedFrames = 0;
  const outAnimations: Record<string, RepackedAtlasFrameBox[]> = {};

  for (const prefix of keptPrefixes) {
    const frames = animations[prefix] ?? [];
    const outFrames: RepackedAtlasFrameBox[] = [];

    for (const f of frames) {
      const vw = f.rotated ? f.height : f.width;
      const vh = f.rotated ? f.width : f.height;
      const validSrc =
        f.width > 0 &&
        f.height > 0 &&
        f.x >= 0 &&
        f.y >= 0 &&
        f.x + f.width <= imgW &&
        f.y + f.height <= imgH &&
        rgba.length >= imgW * imgH * 4;

      if (!validSrc || vw <= 0 || vh <= 0) {
        deadFramesRemoved += 1;
        outFrames.push({
          ...f,
          x: 0,
          y: 0,
          width: 1,
          height: 1,
          rotated: false,
          frameX: 0,
          frameY: 0,
          frameWidth: Math.max(1, f.frameWidth),
          frameHeight: Math.max(1, f.frameHeight),
          uniqueSlot: null,
          dead: true,
        });
        continue;
      }

      // Buscar límites opacos en orientación erguida (sin rotación)
      let minX = vw;
      let minY = vh;
      let maxXExcl = 0;
      let maxYExcl = 0;
      for (let ly = 0; ly < vh; ly += 1) {
        for (let lx = 0; lx < vw; lx += 1) {
          const tx = f.rotated ? f.x + (f.width - 1 - ly) : f.x + lx;
          const ty = f.rotated ? f.y + lx : f.y + ly;
          const a = rgba[(ty * imgW + tx) * 4 + 3] ?? 0;
          if (a >= ALPHA_TRIM_THRESHOLD) {
            if (lx < minX) minX = lx;
            if (ly < minY) minY = ly;
            if (lx + 1 > maxXExcl) maxXExcl = lx + 1;
            if (ly + 1 > maxYExcl) maxYExcl = ly + 1;
          }
        }
      }

      if (maxXExcl <= minX || maxYExcl <= minY) {
        deadFramesRemoved += 1;
        outFrames.push({
          ...f,
          x: 0,
          y: 0,
          width: 1,
          height: 1,
          rotated: false,
          frameX: 0,
          frameY: 0,
          frameWidth: Math.max(1, f.frameWidth),
          frameHeight: Math.max(1, f.frameHeight),
          uniqueSlot: null,
          dead: true,
        });
        continue;
      }

      const tw = maxXExcl - minX;
      const th = maxYExcl - minY;
      if (minX > 0 || minY > 0 || tw < vw || th < vh) {
        trimmedFrames += 1;
      }

      // Extraer RGBA erguido y canonizar RGB en píxeles con alfa 0 para maximizar deduplicación
      const trimmed = new Uint8Array(tw * th * 4);
      for (let ry = 0; ry < th; ry += 1) {
        for (let rx = 0; rx < tw; rx += 1) {
          const lx = minX + rx;
          const ly = minY + ry;
          const tx = f.rotated ? f.x + (f.width - 1 - ly) : f.x + lx;
          const ty = f.rotated ? f.y + lx : f.y + ly;
          const srcIdx = (ty * imgW + tx) * 4;
          const dstIdx = (ry * tw + rx) * 4;
          const a = rgba[srcIdx + 3];
          if (a === 0) {
            trimmed[dstIdx] = 0;
            trimmed[dstIdx + 1] = 0;
            trimmed[dstIdx + 2] = 0;
            trimmed[dstIdx + 3] = 0;
          } else {
            trimmed[dstIdx] = rgba[srcIdx];
            trimmed[dstIdx + 1] = rgba[srcIdx + 1];
            trimmed[dstIdx + 2] = rgba[srcIdx + 2];
            trimmed[dstIdx + 3] = a;
          }
        }
      }

      const bucketKey = `${tw}x${th}:${fnv1a64Hex(trimmed)}`;
      const bucket = buckets.get(bucketKey) ?? [];
      let matchedIdx: number | null = null;
      for (const idx of bucket) {
        const cand = uniqueBytes[idx];
        if (cand.length === trimmed.length) {
          let same = true;
          for (let i = 0; i < trimmed.length; i += 1) {
            if (cand[i] !== trimmed[i]) {
              same = false;
              break;
            }
          }
          if (same) {
            matchedIdx = idx;
            break;
          }
        }
      }

      let uniqueSlot: number;
      if (matchedIdx !== null) {
        duplicateFramesMerged += 1;
        uniqueSlot = matchedIdx;
      } else {
        uniqueSlot = uniqueBytes.length;
        uniqueBytes.push(trimmed);
        bucket.push(uniqueSlot);
        buckets.set(bucketKey, bucket);
      }

      outFrames.push({
        ...f,
        width: tw,
        height: th,
        rotated: false,
        frameX: f.frameX - minX,
        frameY: f.frameY - minY,
        frameWidth: Math.max(f.frameWidth, vw),
        frameHeight: Math.max(f.frameHeight, vh),
        uniqueSlot,
        dead: false,
      });
    }

    outAnimations[prefix] = outFrames;
  }

  return {
    deadFramesRemoved,
    duplicateFramesMerged,
    trimmedFrames,
    prunedUnusedAnims,
    uniqueSpriteCount: uniqueBytes.length,
    modified:
      deadFramesRemoved > 0 ||
      duplicateFramesMerged > 0 ||
      trimmedFrames > 0 ||
      prunedUnusedAnims > 0,
    animations: outAnimations,
  };
}

export interface TimelineStageEntity {
  id: string;
  role: 'background' | 'opponent' | 'player' | 'decoration';
  visible: boolean;
  opacity?: number;
}

export interface TimelineChartEvent {
  timeMs: number;
  name: string;
  value1: string;
  value2: string;
}

export interface ResolvedChartStepStageState {
  activePlayerId: string;
  activeOpponentId: string;
  visibleIds: Set<string>;
  changedEarlierIds: Set<string>;
  changedAtThisStepIds: Set<string>;
}

function parseSemiKvMap(raw: string): Record<string, string> {
  if (!raw.trim()) return {};
  const out: Record<string, string> = {};
  for (const part of raw.split(';')) {
    const trimmed = part.trim();
    const idx = trimmed.indexOf('=');
    if (idx > 0) {
      out[trimmed.slice(0, idx).trim().toLowerCase()] = trimmed.slice(idx + 1).trim();
    }
  }
  return out;
}

function splitCsvTokenIds(raw: string): string[] {
  return raw
    .split(',')
    .map((s) => s.trim())
    .filter((s) => s.length > 0);
}

/**
 * Espejo puro de `resolveChartStageStateAtStep` (Kotlin) y `stage_events.lua` (Rust):
 * resuelve qué jugador, enemigo y objetos están activos/visibles en un paso `#` concreto.
 */
export function resolveChartStageStateAtTime(
  entities: TimelineStageEntity[],
  events: TimelineChartEvent[],
  stepTimeMs: number,
  stepMs: number = 125,
): ResolvedChartStepStageState {
  const visible = new Set<string>();
  for (const ent of entities) {
    if (ent.visible && (ent.opacity ?? 1) > 0.005) {
      visible.add(ent.id);
    }
  }

  let activePlayerId =
    entities.find((e) => e.role === 'player' && visible.has(e.id))?.id ??
    entities.find((e) => e.role === 'player')?.id ??
    '';
  let activeOpponentId =
    entities.find((e) => e.role === 'opponent' && visible.has(e.id))?.id ??
    entities.find((e) => e.role === 'opponent')?.id ??
    '';

  const changedEarlier = new Set<string>();
  const changedHere = new Set<string>();
  const stepTolMs = Math.max(1, stepMs * 0.5);
  const sorted = [...events].sort((a, b) => a.timeMs - b.timeMs);

  for (const ev of sorted) {
    if (ev.timeMs > stepTimeMs + stepTolMs) break;
    const lowerName = ev.name.trim().toLowerCase();
    if (lowerName !== 'stage swap' && lowerName !== 'swap stage' && lowerName !== 'change character') {
      continue;
    }
    const isAtThisStep = Math.abs(ev.timeMs - stepTimeMs) <= stepTolMs;
    const targetModified = isAtThisStep ? changedHere : changedEarlier;

    const showIds: string[] = [];
    const hideIds: string[] = [];
    let nextPlayerId = '';
    let nextOppId = '';

    const p1 = parseSemiKvMap(ev.value1);
    const p1Keys = Object.keys(p1);
    if (p1Keys.length === 0 && ev.value1.trim().length > 0) {
      showIds.push(...splitCsvTokenIds(ev.value1));
    } else {
      for (const [k, v] of Object.entries(p1)) {
        if (k === 'show' || k === 'mostrar') showIds.push(...splitCsvTokenIds(v));
        else if (k === 'hide' || k === 'ocultar') hideIds.push(...splitCsvTokenIds(v));
        else if (k === 'player' || k === 'jugador') nextPlayerId = v;
        else if (k === 'opp' || k === 'opponent' || k === 'enemigo' || k === 'rival') nextOppId = v;
      }
    }

    const p2 = parseSemiKvMap(ev.value2);
    for (const [k, v] of Object.entries(p2)) {
      if (k === 'show' || k === 'mostrar') showIds.push(...splitCsvTokenIds(v));
      else if (k === 'hide' || k === 'ocultar') hideIds.push(...splitCsvTokenIds(v));
      else if (k === 'player' || k === 'jugador') nextPlayerId = v;
      else if (k === 'opp' || k === 'opponent' || k === 'enemigo' || k === 'rival') nextOppId = v;
    }

    for (const id of hideIds) {
      visible.delete(id);
      targetModified.add(id);
    }
    for (const id of showIds) {
      visible.add(id);
      targetModified.add(id);
    }
    if (nextPlayerId) {
      if (activePlayerId && activePlayerId !== nextPlayerId) {
        visible.delete(activePlayerId);
        targetModified.add(activePlayerId);
      }
      activePlayerId = nextPlayerId;
      visible.add(nextPlayerId);
      targetModified.add(nextPlayerId);
    }
    if (nextOppId) {
      if (activeOpponentId && activeOpponentId !== nextOppId) {
        visible.delete(activeOpponentId);
        targetModified.add(activeOpponentId);
      }
      activeOpponentId = nextOppId;
      visible.add(nextOppId);
      targetModified.add(nextOppId);
    }
  }

  return {
    activePlayerId,
    activeOpponentId,
    visibleIds: visible,
    changedEarlierIds: changedEarlier,
    changedAtThisStepIds: changedHere,
  };
}

export interface LiveRatingEntityInput {
  x: number;
  y: number;
  width: number;
  height: number;
  scale: number;
  visible: boolean;
  retired: boolean;
  roleCode: number; // 0=bg, 1=opponent, 2=player, 3=decoration
}

export interface LiveRatingPopupPosition {
  anchorX: number;
  anchorY: number;
  worldX: number;
  worldY: number;
  sideSign: number;
}

/**
 * Espejo puro de `resolveLivePlayerAnchor` + trayectoria balística en `GameplayWorldRenderer.kt`:
 * verifica que `SICK!`/`GOOD!`/`BAD`/`MISS` sigan en tiempo real al jugador activo aunque
 * cambie su posición, escala, pose o personaje activo.
 */
export function resolveRatingPopupPlayerAnchor(
  entities: LiveRatingEntityInput[],
  activePlayerIdx: number,
  activeOpponentIdx: number,
  ageSec: number = 0,
  virtualWidth: number = 1280,
): LiveRatingPopupPosition {
  let playerIdx = -1;
  if (activePlayerIdx >= 0 && activePlayerIdx < entities.length && !entities[activePlayerIdx].retired) {
    playerIdx = activePlayerIdx;
  } else {
    playerIdx = entities.findIndex((e) => e.roleCode === 2 && e.visible && !e.retired);
    if (playerIdx < 0) {
      playerIdx = entities.findIndex((e) => e.roleCode === 2 && !e.retired);
    }
  }

  const px = playerIdx >= 0 ? entities[playerIdx].x : 880;
  const py = playerIdx >= 0 ? entities[playerIdx].y : 430;
  const pw = Math.max(80, playerIdx >= 0 ? entities[playerIdx].width * entities[playerIdx].scale : 240);
  const ph = Math.max(100, playerIdx >= 0 ? entities[playerIdx].height * entities[playerIdx].scale : 300);

  let oppIdx = -1;
  if (activeOpponentIdx >= 0 && activeOpponentIdx < entities.length && !entities[activeOpponentIdx].retired) {
    oppIdx = activeOpponentIdx;
  } else {
    oppIdx = entities.findIndex((e) => e.roleCode === 1 && e.visible && !e.retired);
    if (oppIdx < 0) {
      oppIdx = entities.findIndex((e) => e.roleCode === 1 && !e.retired);
    }
  }

  const sideSign =
    oppIdx >= 0
      ? px < entities[oppIdx].x - 40
        ? 1
        : -1
      : px < virtualWidth * 0.42
        ? 1
        : -1;

  const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));
  const baseOffsetX = sideSign * clamp(pw * 0.32, 68, 155);
  const baseOffsetY = -clamp(ph * 0.22, 48, 118);

  const anchorX = px + baseOffsetX;
  const anchorY = py + baseOffsetY;
  return {
    anchorX,
    anchorY,
    worldX: anchorX + sideSign * 18 * ageSec,
    worldY: anchorY - 115 * ageSec + 260 * ageSec * ageSec,
    sideSign,
  };
}

export interface ScreenViewportMetrics {
  pixelWidth: number;
  pixelHeight: number;
}

function normalizeViewportMetrics(vp?: ScreenViewportMetrics): ScreenViewportMetrics {
  const w = Math.max(640, vp?.pixelWidth ?? 1280);
  const h = Math.max(360, vp?.pixelHeight ?? 720);
  return {
    pixelWidth: Math.max(w, h),
    pixelHeight: Math.min(w, h),
  };
}

function maxDimForRoleAndTier(tier: DeviceResourceTier, hasAtlas: boolean, isBackground: boolean): number {
  if (hasAtlas) {
    return tier === 'low_32bit' ? 2560 : 4096;
  }
  if (isBackground) {
    if (tier === 'low_32bit') return 1920;
    if (tier === 'balanced') return 2560;
    return 3840;
  }
  if (tier === 'low_32bit') return 1536;
  if (tier === 'balanced') return 2560;
  return 4096;
}

/**
 * Espejo puro de `pulse_core::hot_compile::analysis::compute_project_max_camera_zoom`:
 * calcula el zoom máximo alcanzado por ranuras `Cam 0..N` + eventos `ZoomCamera`/`Add Camera Zoom`.
 */
export function computeProjectMaxCameraZoom(params: {
  baseZoom: number;
  cameras?: Array<{ zoom: number }>;
  events?: Array<{ name: string; value1: string; value2: string }>;
  bpm?: number;
}): number {
  const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));
  let maxZoom = Number.isFinite(params.baseZoom) ? clamp(params.baseZoom, 0.35, 2.5) : 1.0;

  for (const cam of params.cameras ?? []) {
    if (Number.isFinite(cam.zoom)) {
      maxZoom = Math.max(maxZoom, clamp(cam.zoom, 0.35, 2.5));
    }
  }

  let maxBump = 0;
  for (const ev of params.events ?? []) {
    const parsed = parseChartCameraEvent({
      name: ev.name,
      value1: ev.value1,
      value2: ev.value2,
      activeBpm: params.bpm ?? 120,
    });
    if (!parsed) continue;
    if (
      (parsed.kind === 'select_camera' || parsed.kind === 'follow_pos' || parsed.kind === 'set_zoom') &&
      typeof parsed.zoom === 'number' &&
      Number.isFinite(parsed.zoom)
    ) {
      maxZoom = Math.max(maxZoom, clamp(parsed.zoom, 0.35, 2.5));
    } else if (parsed.kind === 'add_zoom_bump' && Number.isFinite(parsed.camZoomAdd) && parsed.camZoomAdd > 0) {
      maxBump = Math.max(maxBump, Math.min(0.25, parsed.camZoomAdd));
    }
  }

  return clamp(maxZoom + maxBump, 0.55, 2.5);
}

/**
 * Espejo puro de `compute_smart_texture_scale_for_viewport` en `pulse_core`:
 * calcula la proporción de pre-escalado con filtro `Lanczos3` adaptada al tamaño real en pantalla
 * del teléfono (`viewport`) multiplicado por el zoom máximo de cámara.
 */
export function computeSmartTextureScaleForViewport(params: {
  origWidth: number;
  origHeight: number;
  entityWidth: number;
  entityHeight: number;
  entityScale: number;
  hasAtlas: boolean;
  isBackground?: boolean;
  maxFrameSide?: number;
  tier: DeviceResourceTier;
  viewport: ScreenViewportMetrics;
  maxCameraZoom?: number;
  virtualWidth?: number;
  virtualHeight?: number;
}): number {
  const {
    origWidth,
    origHeight,
    entityWidth,
    entityHeight,
    entityScale,
    hasAtlas,
    isBackground = false,
    maxFrameSide = 0,
    tier,
    viewport,
    maxCameraZoom = 1.0,
    virtualWidth = 1280,
    virtualHeight = 720,
  } = params;
  if (origWidth <= 0 || origHeight <= 0) return 1.0;

  const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));
  const largest = Math.max(origWidth, origHeight);
  const tierCap = maxDimForRoleAndTier(tier, hasAtlas, isBackground);

  let targetRatio = largest > tierCap ? tierCap / largest : 1.0;

  const normVp = normalizeViewportMetrics(viewport);
  const pxScale = Math.max(
    normVp.pixelWidth / Math.max(1, virtualWidth),
    normVp.pixelHeight / Math.max(1, virtualHeight),
  );
  const zoomFactor = Number.isFinite(maxCameraZoom) ? clamp(maxCameraZoom, 0.55, 2.5) : 1.0;
  const screenFactor = clamp(pxScale * zoomFactor, 0.45, 3.2);
  const renderedMaxPx = Math.max(128, Math.max(entityWidth, entityHeight) * entityScale * screenFactor);

  if (hasAtlas) {
    if (maxFrameSide > 0) {
      const idealFrameMax = Math.max(384, renderedMaxPx * 1.45);
      if (maxFrameSide > idealFrameMax * 1.15 && maxFrameSide > 384) {
        const frameRatio = clamp(idealFrameMax / maxFrameSide, 0.35, 1.0);
        targetRatio = Math.min(targetRatio, frameRatio);
      }
    }
  } else if (isBackground) {
    const bgFloor = clamp(normVp.pixelWidth * zoomFactor * 1.25, 1152, tierCap);
    const idealBgMax = clamp(renderedMaxPx * 1.6, bgFloor, tierCap);
    if (largest > idealBgMax * 1.12) {
      const bgRatio = clamp(idealBgMax / largest, 0.35, 1.0);
      targetRatio = Math.min(targetRatio, bgRatio);
    }
  } else {
    const propFloor = clamp(normVp.pixelHeight * 0.9, 480, 960);
    const idealStaticMax = Math.max(propFloor, renderedMaxPx * 1.5);
    if (largest > idealStaticMax * 1.15) {
      const staticRatio = clamp(idealStaticMax / largest, 0.25, 1.0);
      targetRatio = Math.min(targetRatio, staticRatio);
    }
  }

  if (targetRatio >= 0.92 && largest <= tierCap) {
    return 1.0;
  }
  return clamp(targetRatio, 0.25, 1.0);
}

export type AndroidOutputRoute =
  | 'builtin_speaker'
  | 'wired_headphones'
  | 'usb_audio'
  | 'bluetooth_a2dp'
  | 'bluetooth_le'
  | 'hdmi_or_external'
  | 'unknown';

export interface DeviceAudioProbeInput {
  route: AndroidOutputRoute;
  deviceName?: string;
  manufacturer?: string;
  model?: string;
  androidApiLevel?: number;
  osSampleRate?: number;
  osFramesPerBuffer?: number;
  reportedChannelCount?: number;
  isMonoSpeaker?: boolean;
  supportsLowLatencyFeature?: boolean;
  supportsProAudioFeature?: boolean;
  supportedSampleRates?: number[];
  aaudioMatched?: boolean;
}

export interface AAudioHardwareProbeInput {
  aaudioActive: boolean;
  sampleRate: number;
  channelCount: number;
  framesPerBurst: number;
  bufferCapacityFrames?: number;
  lowLatencyActive?: boolean;
  deviceId?: number;
  hardwareSampleRate?: number;
  hardwareChannelCount?: number;
}

export interface EffectiveDeviceAcoustics {
  route: AndroidOutputRoute;
  routeLabel: string;
  deviceName: string;
  manufacturer: string;
  model: string;
  androidApiLevel: number;
  effectiveSampleRate: number;
  hardwareNativeSampleRate: number;
  effectiveChannelCount: number;
  isMonoSpeaker: boolean;
  framesPerBurst: number;
  bufferCapacityFrames: number;
  lowLatencyActive: boolean;
  aaudioActive: boolean;
  aaudioDeviceId: number;
  aaudioMatched: boolean;
  estimatedOutputLatencyMs: number;
  recommendedAudioOffsetMs: number;
}

export interface SpectralBandProfile {
  subBass2090Hz: number;
  bass90220Hz: number;
  lowMid220600Hz: number;
  presence2k4kHz: number;
  air6k14kHz: number;
  spectralTiltDb: number;
}

export interface SongAcousticAnalysis {
  sampleRate: number;
  durationSec: number;
  integratedLufs: number;
  loudnessRangeLu: number;
  truePeakDbtp: number;
  crestFactorDb: number;
  stereoCorrelation: number;
  bands: SpectralBandProfile;
}

export interface EqBandAdjustment {
  kind: 'high_pass' | 'peaking' | 'low_shelf' | 'high_shelf';
  freqHz: number;
  gainDb: number;
  q: number;
  reason: string;
}

export interface AdaptiveDspPlan {
  profileName: string;
  adaptationSummary: string;
  targetLufs: number;
  appliedMakeupGainDb: number;
  ceilingDbtp: number;
  highpassHz: number;
  monoFoldEnabled: boolean;
  resampleNeeded: boolean;
  sourceSampleRate: number;
  targetSampleRate: number;
  stereoWidth: number;
  crossfeedStrength: number;
  limiterLookaheadMs: number;
  ditherApplied: boolean;
  highPrecisionF32Path: boolean;
  eqBands: EqBandAdjustment[];
}

function routeLabelEs(route: AndroidOutputRoute): string {
  switch (route) {
    case 'builtin_speaker':
      return 'Altavoz del Teléfono';
    case 'wired_headphones':
      return 'Audífonos por Cable';
    case 'usb_audio':
      return 'DAC / Audífonos USB-C';
    case 'bluetooth_a2dp':
      return 'Bluetooth A2DP';
    case 'bluetooth_le':
      return 'Bluetooth LE Audio';
    case 'hdmi_or_external':
      return 'HDMI / Salida Externa';
    default:
      return 'Salida Estándar';
  }
}

/**
 * Espejo puro de `pulse_audio::adaptive_master::fuse_device_and_aaudio_probe`:
 * fusiona `AudioManager` + `AudioDeviceInfo` con el stream real de `libaaudio.so`.
 */
export function fuseDeviceAndAAudioProbe(
  os: DeviceAudioProbeInput,
  aaudio: AAudioHardwareProbeInput,
): EffectiveDeviceAcoustics {
  const effectiveSampleRate =
    aaudio.aaudioActive && aaudio.sampleRate >= 8000
      ? aaudio.sampleRate
      : (os.osSampleRate ?? 0) >= 8000
        ? (os.osSampleRate as number)
        : 48000;

  const supported = os.supportedSampleRates ?? [];
  const hardwareNativeSampleRate =
    (aaudio.hardwareSampleRate ?? 0) >= 8000
      ? (aaudio.hardwareSampleRate as number)
      : supported.length > 0
        ? supported.includes(effectiveSampleRate)
          ? effectiveSampleRate
          : supported[0]
        : effectiveSampleRate;

  const effectiveChannelCount =
    (os.reportedChannelCount ?? 0) >= 1
      ? (os.reportedChannelCount as number)
      : (aaudio.hardwareChannelCount ?? 0) >= 1
        ? (aaudio.hardwareChannelCount as number)
        : Math.max(1, aaudio.channelCount);

  const isMonoSpeaker =
    os.route === 'builtin_speaker' &&
    (Boolean(os.isMonoSpeaker) || effectiveChannelCount === 1 || aaudio.hardwareChannelCount === 1);

  const framesPerBurst =
    aaudio.framesPerBurst > 0 ? aaudio.framesPerBurst : Math.max(64, os.osFramesPerBuffer ?? 192);
  const lowLatencyActive = Boolean(aaudio.lowLatencyActive || os.supportsLowLatencyFeature);
  const aaudioDeviceId = aaudio.deviceId ?? 0;
  const { totalLatencyMs, recommendedOffsetMs } = estimateOutputLatencyAndOffset(
    os.route,
    effectiveSampleRate,
    framesPerBurst,
    aaudio.bufferCapacityFrames ?? 0,
    lowLatencyActive,
    aaudio.aaudioActive,
  );

  return {
    route: os.route,
    routeLabel:
      os.route === 'builtin_speaker'
        ? isMonoSpeaker
          ? 'Altavoz del Teléfono (Mono)'
          : 'Altavoz del Teléfono (Estéreo)'
        : routeLabelEs(os.route),
    deviceName: os.deviceName?.trim() || routeLabelEs(os.route),
    manufacturer: (os.manufacturer ?? 'Android').trim(),
    model: (os.model ?? '').trim(),
    androidApiLevel: Math.max(26, os.androidApiLevel ?? 26),
    effectiveSampleRate,
    hardwareNativeSampleRate,
    effectiveChannelCount,
    isMonoSpeaker,
    framesPerBurst,
    bufferCapacityFrames: aaudio.bufferCapacityFrames ?? 0,
    lowLatencyActive,
    aaudioActive: aaudio.aaudioActive,
    aaudioDeviceId,
    aaudioMatched: Boolean(os.aaudioMatched && aaudioDeviceId > 0),
    estimatedOutputLatencyMs: totalLatencyMs,
    recommendedAudioOffsetMs: recommendedOffsetMs,
  };
}

/**
 * Espejo puro de `pulse_audio::adaptive_master::estimate_output_latency_and_offset`:
 * calcula la latencia física estimada del buffer AAudio + enlace Bluetooth/HDMI y el
 * desplazamiento recomendado en ms para compensar `audio_offset_ms` sin tocar el ajuste manual.
 */
export function estimateOutputLatencyAndOffset(
  route: AndroidOutputRoute,
  effectiveSr: number,
  framesPerBurst: number,
  bufferCapacityFrames: number,
  lowLatencyActive: boolean,
  aaudioActive: boolean,
): { totalLatencyMs: number; recommendedOffsetMs: number } {
  const sr = Math.max(8000, effectiveSr);
  const activeBufFrames = lowLatencyActive
    ? Math.max(64, framesPerBurst) * 2
    : bufferCapacityFrames > 0
      ? Math.max(bufferCapacityFrames, Math.max(64, framesPerBurst) * 2)
      : Math.max(192, framesPerBurst) * 3;
  const bufferMs = (activeBufFrames / sr) * 1000;
  let wirelessOrDacMs = 0;
  if (route === 'bluetooth_a2dp') {
    wirelessOrDacMs = 165;
  } else if (route === 'bluetooth_le') {
    wirelessOrDacMs = 50;
  } else if (route === 'hdmi_or_external') {
    wirelessOrDacMs = 42;
  } else if (route === 'usb_audio') {
    wirelessOrDacMs = lowLatencyActive ? 4 : 14;
  } else if (route === 'wired_headphones') {
    wirelessOrDacMs = aaudioActive && lowLatencyActive ? 0 : 8;
  } else {
    wirelessOrDacMs = aaudioActive && lowLatencyActive ? 0 : 10;
  }

  const totalLatencyMs = Math.max(2, Math.min(320, bufferMs + wirelessOrDacMs));
  let recommendedOffsetMs = 0;
  if (route === 'bluetooth_a2dp') {
    recommendedOffsetMs = Math.round(Math.max(140, Math.min(240, totalLatencyMs)));
  } else if (route === 'bluetooth_le') {
    recommendedOffsetMs = Math.round(Math.max(40, Math.min(95, totalLatencyMs)));
  } else if (route === 'hdmi_or_external') {
    recommendedOffsetMs = Math.round(Math.max(25, Math.min(120, totalLatencyMs)));
  } else if (route === 'usb_audio') {
    recommendedOffsetMs =
      !lowLatencyActive && totalLatencyMs > 28
        ? Math.round(Math.max(0, Math.min(35, totalLatencyMs - 14)))
        : 0;
  } else if (aaudioActive && !lowLatencyActive && totalLatencyMs > 40) {
    recommendedOffsetMs = Math.round(Math.max(0, Math.min(60, totalLatencyMs - 20)));
  }

  return { totalLatencyMs, recommendedOffsetMs };
}

/**
 * Espejo puro de `pulse_audio::adaptive_master::build_adaptive_dsp_plan`:
 * adapta el plan IIR `biquad`, remuestreo `rubato`, pliegue mono y nivelación EBU R128
 * según la salida física de ese teléfono concreto y el análisis FFT/LUFS de la canción.
 */
export function buildAdaptiveDspPlan(
  device: EffectiveDeviceAcoustics,
  song: SongAcousticAnalysis,
): AdaptiveDspPlan {
  const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));
  const Q_BUTTERWORTH = Math.SQRT1_2;
  const eqBands: EqBandAdjustment[] = [];
  let highpassHz = 28;
  let targetLufs = -14.5;
  let ceilingDbtp = -1.0;
  let monoFoldEnabled = false;
  let stereoWidth = 1.0;
  let crossfeedStrength = 0.0;
  const summaryNotes: string[] = [];

  const {
    subBass2090Hz: sub,
    bass90220Hz: bass,
    lowMid220600Hz: lowMid,
    presence2k4kHz: presence,
    air6k14kHz: air,
  } = song.bands;

  let profileName = 'Salida Estándar Calibrada';
  if (device.route === 'builtin_speaker') {
    targetLufs = -13.5;
    ceilingDbtp = -1.0;
    if (device.isMonoSpeaker) {
      highpassHz = sub > 0.22 ? 150 : 135;
      monoFoldEnabled = song.stereoCorrelation < 0.92;
      stereoWidth = 0.0;
      crossfeedStrength = 0.0;
      eqBands.push({
        kind: 'high_pass',
        freqHz: highpassHz,
        gainDb: 0,
        q: Q_BUTTERWORTH,
        reason: 'Protege el micro-altavoz mono de excursión sub-grave',
      });
      eqBands.push({
        kind: 'peaking',
        freqHz: 195,
        gainDb: clamp(2.6 - bass * 4.5, 0.4, 3.0),
        q: 0.9,
        reason: 'Refuerza pegada audible en altavoz pequeño sin saturar',
      });
      eqBands.push({
        kind: 'peaking',
        freqHz: 360,
        gainDb: lowMid > 0.26 ? -2.4 : -1.2,
        q: 1.1,
        reason: 'Despeja medios-graves encajonados',
      });
      eqBands.push({
        kind: 'peaking',
        freqHz: 2800,
        gainDb: presence > 0.24 ? 0.3 : 2.2,
        q: 0.95,
        reason: 'Mejora inteligibilidad vocal y transientes rítmicas',
      });
      summaryNotes.push('Corte sub-grave + pliegue mono seguro');
      profileName = 'Altavoz Mono Adaptativo';
    } else {
      highpassHz = sub > 0.24 ? 105 : 88;
      stereoWidth =
        song.stereoCorrelation > 0.35 ? 1.16 : song.stereoCorrelation > 0.1 ? 1.08 : 1.0;
      crossfeedStrength = 0.0;
      eqBands.push({
        kind: 'high_pass',
        freqHz: highpassHz,
        gainDb: 0,
        q: Q_BUTTERWORTH,
        reason: 'Limpia sub-graves que el chasis del teléfono no reproduce',
      });
      eqBands.push({
        kind: 'peaking',
        freqHz: 165,
        gainDb: clamp(2.2 - bass * 3.8, 0.5, 2.5),
        q: 0.85,
        reason: 'Añade cuerpo en graves altos adaptado a bocinas estéreo móviles',
      });
      if (lowMid > 0.22) {
        eqBands.push({
          kind: 'peaking',
          freqHz: 340,
          gainDb: -1.6,
          q: 1.0,
          reason: 'Reduce resonancia en medios-graves',
        });
      }
      eqBands.push({
        kind: 'peaking',
        freqHz: 2900,
        gainDb: presence > 0.24 ? -0.5 : 1.6,
        q: 0.9,
        reason: 'Ajusta presencia según brillo medido por FFT',
      });
      summaryNotes.push('Estéreo móvil calibrado por espectro');
      if (stereoWidth > 1.02) {
        summaryNotes.push('Amplitud estéreo M/S');
      }
      profileName = 'Altavoz Estéreo Adaptativo';
    }
  } else if (device.route === 'wired_headphones') {
    targetLufs = -15.5;
    ceilingDbtp = -1.0;
    highpassHz = 28;
    stereoWidth = song.stereoCorrelation > 0.85 ? 1.06 : 1.0;
    crossfeedStrength = 0.22;
    eqBands.push({
      kind: 'high_pass',
      freqHz: highpassHz,
      gainDb: 0,
      q: Q_BUTTERWORTH,
      reason: 'Limpieza subsónica DC sin tocar graves reales',
    });
    if (sub < 0.11) {
      eqBands.push({
        kind: 'low_shelf',
        freqHz: 78,
        gainDb: 1.6,
        q: Q_BUTTERWORTH,
        reason: 'Compensa falta de sub-grave en esta pista',
      });
    } else if (sub > 0.34) {
      eqBands.push({
        kind: 'low_shelf',
        freqHz: 75,
        gainDb: -1.4,
        q: Q_BUTTERWORTH,
        reason: 'Domina exceso de sub-grave para claridad en audífonos',
      });
    }
    if (presence > 0.26) {
      eqBands.push({
        kind: 'peaking',
        freqHz: 3200,
        gainDb: -1.5,
        q: 1.2,
        reason: 'Suaviza dureza excesiva en 3.2 kHz',
      });
    }
    if (air < 0.06) {
      eqBands.push({
        kind: 'high_shelf',
        freqHz: 9500,
        gainDb: 1.3,
        q: Q_BUTTERWORTH,
        reason: 'Aporta aire suave en agudos',
      });
    }
    summaryNotes.push('Respuesta full-range fiel para audífonos');
    summaryNotes.push('Crossfeed ligero');
    profileName = 'Audífonos Cable Alta Fidelidad';
  } else if (device.route === 'usb_audio') {
    targetLufs = -16.0;
    ceilingDbtp = -1.2;
    highpassHz = 24;
    stereoWidth = 1.0;
    crossfeedStrength = 0.16;
    eqBands.push({
      kind: 'high_pass',
      freqHz: highpassHz,
      gainDb: 0,
      q: Q_BUTTERWORTH,
      reason: 'Filtro subsónico transparente para DAC externo',
    });
    if (air < 0.05) {
      eqBands.push({
        kind: 'high_shelf',
        freqHz: 10500,
        gainDb: 0.9,
        q: Q_BUTTERWORTH,
        reason: 'Micro-corrección de aire por espectro',
      });
    }
    summaryNotes.push('Perfil audiófilo transparente DAC USB');
    summaryNotes.push('Crossfeed audiófilo');
    profileName = 'DAC USB-C Referencia';
  } else if (device.route === 'bluetooth_a2dp' || device.route === 'bluetooth_le') {
    targetLufs = -14.5;
    ceilingDbtp = -1.6;
    highpassHz = 38;
    stereoWidth = song.stereoCorrelation > 0.3 ? 1.04 : 1.0;
    crossfeedStrength = 0.12;
    eqBands.push({
      kind: 'high_pass',
      freqHz: highpassHz,
      gainDb: 0,
      q: Q_BUTTERWORTH,
      reason: 'Evita bombeo de compresor perceptual Bluetooth',
    });
    if (sub > 0.28) {
      eqBands.push({
        kind: 'low_shelf',
        freqHz: 85,
        gainDb: -1.3,
        q: Q_BUTTERWORTH,
        reason: 'Estabiliza sub-grave para códec inalámbrico',
      });
    }
    if (air < 0.12) {
      eqBands.push({
        kind: 'high_shelf',
        freqHz: 9000,
        gainDb: 1.6,
        q: Q_BUTTERWORTH,
        reason: 'Compensa caída de agudos en enlace Bluetooth',
      });
    }
    summaryNotes.push('Techo -1.6 dBTP anti-clipping para códec BT');
    summaryNotes.push('Crossfeed BT');
    profileName = 'Bluetooth Anti-Clipping';
  } else {
    targetLufs = -15.0;
    ceilingDbtp = -1.0;
    highpassHz = 34;
    stereoWidth = 1.0;
    crossfeedStrength = 0.0;
    eqBands.push({
      kind: 'high_pass',
      freqHz: highpassHz,
      gainDb: 0,
      q: Q_BUTTERWORTH,
      reason: 'Protección subsónica para salida externa',
    });
    if (presence < 0.12) {
      eqBands.push({
        kind: 'peaking',
        freqHz: 2600,
        gainDb: 1.0,
        q: 0.9,
        reason: 'Balance de claridad',
      });
    }
    summaryNotes.push('Nivelación balanceada EBU R128');
    profileName = 'Salida Estándar Calibrada';
  }

  const targetSampleRate = Math.max(8000, device.effectiveSampleRate);
  const resampleNeeded = song.sampleRate !== targetSampleRate;
  if (resampleNeeded) {
    summaryNotes.push(`Rubato ${song.sampleRate} -> ${targetSampleRate} Hz`);
  }
  if (device.recommendedAudioOffsetMs >= 1) {
    summaryNotes.push(`Sync +${Math.round(device.recommendedAudioOffsetMs)} ms`);
  }

  const appliedMakeupGainDb = clamp(targetLufs - song.integratedLufs, -9.0, 8.0);
  const modelTag = device.model || device.manufacturer || 'Móvil';
  const adaptationSummary = `${profileName} (${modelTag}) · ${summaryNotes.join(' + ')} · ${song.integratedLufs.toFixed(1)} -> ${targetLufs.toFixed(1)} LUFS`;

  return {
    profileName,
    adaptationSummary,
    targetLufs,
    appliedMakeupGainDb,
    ceilingDbtp,
    highpassHz,
    monoFoldEnabled,
    resampleNeeded,
    sourceSampleRate: song.sampleRate,
    targetSampleRate,
    stereoWidth,
    crossfeedStrength,
    limiterLookaheadMs: 4.0,
    ditherApplied: true,
    highPrecisionF32Path: true,
    eqBands,
  };
}

/**
 * Espejo puro de la etapa Mid/Side + Crossfeed psicoacústico ligero en `pulse_audio::adaptive_master`:
 * conserva el centro exacto en 0 dB cuando `L == R` y solo mezcla bajas frecuencias (<700 Hz)
 * con retardo interaural de ~0.25 ms en salidas de audífonos / DAC / Bluetooth.
 */
export function applyStereoWidthAndCrossfeed(
  interleaved: Float32Array | number[],
  sampleRate: number,
  params: { monoFoldEnabled: boolean; stereoWidth: number; crossfeedStrength: number },
): Float32Array {
  const frames = Math.floor(interleaved.length / 2);
  const out = new Float32Array(frames * 2);
  if (frames === 0) return out;

  const fs = Math.max(8000, sampleRate);
  const width = params.monoFoldEnabled ? 0 : Math.max(0, Math.min(1.35, params.stereoWidth));
  const crossfeed =
    params.monoFoldEnabled || width <= 0.001
      ? 0
      : Math.max(0, Math.min(0.35, params.crossfeedStrength));

  const alphaLp = 1 - Math.exp((-2 * Math.PI * 700) / fs);
  const delayFrames = Math.max(1, Math.min(64, Math.round(0.00025 * fs)));
  const delayL = new Float32Array(delayFrames);
  const delayR = new Float32Array(delayFrames);
  let delayIdx = 0;
  let lpL = 0;
  let lpR = 0;

  for (let f = 0; f < frames; f += 1) {
    let l = Number.isFinite(interleaved[f * 2]) ? interleaved[f * 2] : 0;
    let r = Number.isFinite(interleaved[f * 2 + 1]) ? interleaved[f * 2 + 1] : 0;

    if (params.monoFoldEnabled || width <= 0.001) {
      const mono = 0.5 * (l + r);
      out[f * 2] = mono;
      out[f * 2 + 1] = mono;
      continue;
    }

    if (Math.abs(width - 1) > 0.001) {
      const mid = 0.5 * (l + r);
      const side = 0.5 * (l - r) * width;
      l = mid + side;
      r = mid - side;
    }

    if (crossfeed > 0.001) {
      lpL += alphaLp * (l - lpL);
      lpR += alphaLp * (r - lpR);
      const delayedLpL = delayL[delayIdx];
      const delayedLpR = delayR[delayIdx];
      delayL[delayIdx] = lpL;
      delayR[delayIdx] = lpR;
      delayIdx = (delayIdx + 1) % delayFrames;

      const k = 0.5 * crossfeed;
      l = l - lpL + (1 - k) * lpL + k * delayedLpR;
      r = r - lpR + (1 - k) * lpR + k * delayedLpL;
    }

    out[f * 2] = l;
    out[f * 2 + 1] = r;
  }

  return out;
}

/**
 * Espejo puro del limitador True Peak con Lookahead (~4 ms) y envolvente suave de
 * `pulse_audio::adaptive_master::process_pcm_with_plan`: pre-atenúa gradualmente antes de un
 * transiente, libera exponencialmente (~65 ms) y garantiza cero overshoot sobre `ceilingDbtp`.
 */
export function applyLookaheadLimiterStereo(
  interleaved: Float32Array | number[],
  sampleRate: number,
  params: { makeupGainDb: number; ceilingDbtp: number; lookaheadMs?: number; releaseMs?: number },
): { samples: Float32Array; outputTruePeakDbtp: number; minGainApplied: number } {
  const totalFrames = Math.floor(interleaved.length / 2);
  const out = new Float32Array(totalFrames * 2);
  if (totalFrames === 0) {
    return { samples: out, outputTruePeakDbtp: -90, minGainApplied: 1 };
  }

  const fs = Math.max(8000, sampleRate);
  const makeupLin = 10 ** (params.makeupGainDb / 20);
  const ceilingLin = 10 ** (Math.min(-0.3, params.ceilingDbtp) / 20);
  const lookaheadSec = Math.max(0, Math.min(10, params.lookaheadMs ?? 4)) * 0.001;
  const lookaheadFrames =
    lookaheadSec > 0 ? Math.max(16, Math.min(512, Math.round(lookaheadSec * fs))) : 1;
  const releaseSec = Math.max(0.01, (params.releaseMs ?? 65) * 0.001);
  const releaseCoeff = Math.exp(-1 / (releaseSec * fs));

  const ringL = new Float32Array(lookaheadFrames);
  const ringR = new Float32Array(lookaheadFrames);
  const ringReq = new Float32Array(lookaheadFrames).fill(1);
  let ringPos = 0;
  let belowUnityCount = 0;
  let envGain = 1;
  let minGainApplied = 1;
  let maxOutAbs = 1e-9;

  for (let step = 0; step < totalFrames + lookaheadFrames; step += 1) {
    let inL = 0;
    let inR = 0;
    let reqIn = 1;
    if (step < totalFrames) {
      const sl = interleaved[step * 2] * makeupLin;
      const sr = interleaved[step * 2 + 1] * makeupLin;
      inL = Number.isFinite(sl) ? sl : 0;
      inR = Number.isFinite(sr) ? sr : 0;
      const peak = Math.max(Math.abs(inL), Math.abs(inR));
      reqIn = peak > ceilingLin ? ceilingLin / peak : 1;
    }

    const outLRaw = ringL[ringPos];
    const outRRaw = ringR[ringPos];
    const reqNow = ringReq[ringPos];
    if (reqNow < 0.999999) {
      belowUnityCount = Math.max(0, belowUnityCount - 1);
    }

    ringL[ringPos] = inL;
    ringR[ringPos] = inR;
    ringReq[ringPos] = reqIn;
    if (reqIn < 0.999999) {
      belowUnityCount += 1;
    }

    if (step >= lookaheadFrames) {
      if (belowUnityCount === 0 && reqNow >= 1) {
        envGain = releaseCoeff * envGain + (1 - releaseCoeff);
        if (envGain > 0.99999) envGain = 1;
      } else {
        let maxSlope = 0;
        let minFuture = 1;
        for (let d = 1; d <= lookaheadFrames; d += 1) {
          const idx = (ringPos + d) % lookaheadFrames;
          const rD = ringReq[idx];
          if (rD < minFuture) minFuture = rD;
          if (rD < envGain) {
            const slope = (envGain - rD) / d;
            if (slope > maxSlope) maxSlope = slope;
          }
        }
        if (maxSlope > 0) {
          envGain = Math.max(0, Math.min(reqNow, envGain - maxSlope));
        } else {
          const released = releaseCoeff * envGain + (1 - releaseCoeff);
          envGain = Math.min(reqNow, minFuture, released);
        }
      }

      if (envGain < minGainApplied) minGainApplied = envGain;
      const outL = Math.max(-ceilingLin, Math.min(ceilingLin, outLRaw * envGain));
      const outR = Math.max(-ceilingLin, Math.min(ceilingLin, outRRaw * envGain));
      maxOutAbs = Math.max(maxOutAbs, Math.abs(outL), Math.abs(outR));

      const outBase = (step - lookaheadFrames) * 2;
      out[outBase] = outL;
      out[outBase + 1] = outR;
    }

    ringPos = (ringPos + 1) % lookaheadFrames;
  }

  return {
    samples: out,
    outputTruePeakDbtp: 20 * Math.log10(Math.max(1e-9, maxOutAbs)),
    minGainApplied,
  };
}

/**
 * Espejo puro del dither triangular TPDF (±1 LSB) aplicado al guardar el WAV adaptado de 16 bits.
 */
export function quantizeF32ToI16Tpdf(
  samples: Float32Array | number[],
  sampleRate = 48000,
): Int16Array {
  let rng = (BigInt(0x9e3779b9) << 32n) | BigInt(0x7f4a7c15);
  rng ^= BigInt(sampleRate >>> 0);
  const mask64 = (1n << 64n) - 1n;
  const nextUnit = (): number => {
    rng = (rng + 0x9e3779b97f4a7c15n) & mask64;
    let z = rng;
    z = ((z ^ (z >> 30n)) * 0xbf58476d1ce4e5b9n) & mask64;
    z = ((z ^ (z >> 27n)) * 0x94d049bb133111ebn) & mask64;
    z ^= z >> 31n;
    return Number(z >> 40n) / 16777216;
  };

  const out = new Int16Array(samples.length);
  for (let i = 0; i < samples.length; i += 1) {
    const raw = samples[i];
    const clean = Number.isFinite(raw) ? Math.max(-1, Math.min(1, raw)) : 0;
    const tpdf = nextUnit() - nextUnit();
    out[i] = Math.max(-32768, Math.min(32767, Math.round(clean * 32767 + tpdf)));
  }
  return out;
}

/**
 * Espejo puro de la etapa de salida en `pulse_audio::mixer::render_audio_frames`:
 * pasa linealmente (`clamp[-1, 1]`) sin `tanh()` cuando reproduce `stream_source` único ya
 * compilado/masterizado, reservando `tanh()` para mezcla en vivo multipista del editor.
 */
export function applyMixerOutputStagePolicy(
  samples: Float32Array | number[],
  usedCompiledStream: boolean,
): Float32Array {
  const out = new Float32Array(samples.length);
  for (let i = 0; i < samples.length; i += 1) {
    const s = Number.isFinite(samples[i]) ? samples[i] : 0;
    out[i] = usedCompiledStream ? Math.max(-1, Math.min(1, s)) : Math.tanh(s);
  }
  return out;
}

export const TIMELINE_PRELOAD_LEAD_MS = 4000;
export const TIMELINE_RETIRE_GRACE_MS = 1500;

export interface TimelineLifecycleEntityInput {
  id: string;
  visible: boolean;
  opacity?: number;
  scale?: number;
}

export interface TimelineLifecycleEventInput {
  timeMs: number;
  name: string;
  value1: string;
  value2: string;
}

export interface EntityLifecycleWindow {
  entityId: string;
  initiallyVisible: boolean;
  preloadAtMs: number | null;
  firstVisibleMs: number | null;
  lastUsedMs: number | null;
  retireAfterMs: number | null;
  reusedLater: boolean;
  triggerReason: string;
}

function parseStageSwapTargets(
  rawName: string,
  v1: string,
  v2: string,
): { shown: string[]; hidden: string[] } {
  const lowerName = rawName.trim().toLowerCase();
  const shown: string[] = [];
  const hidden: string[] = [];

  if (
    lowerName !== 'stage swap' &&
    lowerName !== 'swap stage' &&
    lowerName !== 'change character' &&
    lowerName !== 'preload sprite' &&
    lowerName !== 'preload'
  ) {
    return { shown, hidden };
  }

  const parts = `${v1};${v2}`.split(';');
  for (const part of parts) {
    const trimmed = part.trim();
    if (!trimmed) continue;
    const eqIdx = trimmed.indexOf('=');
    if (eqIdx >= 0) {
      const key = trimmed.slice(0, eqIdx).trim().toLowerCase();
      const val = trimmed.slice(eqIdx + 1);
      const ids = val
        .split(',')
        .map((s) => s.trim())
        .filter((s) => s.length > 0);
      if (
        key === 'show' ||
        key === 'mostrar' ||
        key === 'player' ||
        key === 'jugador' ||
        key === 'opp' ||
        key === 'opponent' ||
        key === 'enemigo' ||
        key === 'rival' ||
        key === 'preload'
      ) {
        shown.push(...ids);
      } else if (key === 'hide' || key === 'ocultar') {
        hidden.push(...ids);
      }
    } else if (lowerName === 'preload sprite' || lowerName === 'preload') {
      const ids = trimmed
        .split(',')
        .map((s) => s.trim())
        .filter((s) => s.length > 0);
      shown.push(...ids);
    }
  }

  return { shown, hidden };
}

/**
 * Espejo puro de `pulse_core::hot_compile::analysis::compute_timeline_asset_lifecycle`:
 * precomputa ventanas temporales exactas (`preloadAtMs` con 4000 ms de anticipación y
 * `retireAfterMs` con 1500 ms de cortesía) protegiendo entidades tocadas por scripts activos
 * o reutilizadas posteriormente en la canción.
 */
export function computeTimelineAssetLifecycle(params: {
  entities: TimelineLifecycleEntityInput[];
  events: TimelineLifecycleEventInput[];
  enabledScriptSources?: string[];
}): EntityLifecycleWindow[] {
  const sortedEvents = [...params.events].sort((a, b) => a.timeMs - b.timeMs);
  const scriptSources = params.enabledScriptSources ?? [];
  const windows: EntityLifecycleWindow[] = [];

  for (const entity of params.entities) {
    const id = entity.id;
    const opacity = entity.opacity ?? 1;
    const scale = entity.scale ?? 1;
    const initiallyVisible = entity.visible && opacity > 0.005 && scale > 0.005;

    let firstVisibleMs: number | null = initiallyVisible ? 0 : null;
    let lastUsedMs: number | null = initiallyVisible ? 0 : null;
    let hiddenAtMs: number | null = null;
    let reusedLater = false;
    const reasons: string[] = [];

    if (initiallyVisible) {
      reasons.push('visible_inicial');
    }

    for (const ev of sortedEvents) {
      const t = Math.max(0, ev.timeMs);
      const { shown, hidden } = parseStageSwapTargets(ev.name, ev.value1, ev.value2);
      const explicitlyShown = shown.includes(id);
      const explicitlyHidden = hidden.includes(id);

      if (explicitlyShown) {
        if (hiddenAtMs !== null) {
          reusedLater = true;
        }
        hiddenAtMs = null;
        if (firstVisibleMs === null) {
          firstVisibleMs = t;
        }
        lastUsedMs = lastUsedMs === null ? t : Math.max(lastUsedMs, t);
        if (!reasons.includes('evento_chart')) {
          reasons.push('evento_chart');
        }
      } else if (explicitlyHidden) {
        hiddenAtMs = t;
        lastUsedMs = lastUsedMs === null ? t : Math.max(lastUsedMs, t);
        if (!reasons.includes('evento_swap')) {
          reasons.push('evento_swap');
        }
      } else if (ev.value1.includes(id) || ev.value2.includes(id) || ev.name.includes(id)) {
        if (hiddenAtMs !== null) {
          reusedLater = true;
          hiddenAtMs = null;
        }
        if (firstVisibleMs === null) {
          firstVisibleMs = t;
        }
        lastUsedMs = lastUsedMs === null ? t : Math.max(lastUsedMs, t);
        if (!reasons.includes('ref_evento')) {
          reasons.push('ref_evento');
        }
      }
    }

    const touchedByScript = scriptSources.some((src) => src.includes(id));
    if (touchedByScript) {
      if (!reasons.includes('script_activo')) {
        reasons.push('script_activo');
      }
      if (hiddenAtMs !== null) {
        reusedLater = true;
      }
    }

    const preloadAtMs =
      !initiallyVisible && firstVisibleMs !== null
        ? Math.max(0, firstVisibleMs - TIMELINE_PRELOAD_LEAD_MS)
        : null;
    const retireAfterMs =
      !touchedByScript && hiddenAtMs !== null ? hiddenAtMs + TIMELINE_RETIRE_GRACE_MS : null;

    windows.push({
      entityId: id,
      initiallyVisible,
      preloadAtMs,
      firstVisibleMs,
      lastUsedMs,
      retireAfterMs,
      reusedLater,
      triggerReason: reasons.length > 0 ? reasons.join('+') : 'inactivo',
    });
  }

  return windows;
}

export type WebpPixelPolicyMode =
  | { kind: 'lossless_rgba' }
  | { kind: 'rgb565_dithered_if_opaque' }
  | { kind: 'quantized_rgba'; maxColors: number };

/**
 * Espejo puro de `pulse_core::hot_compile::pipeline::select_webp_pixel_policy`:
 * asigna `RGB_565` con dithering a texturas sin atlas (si son opacas) y cuantización
 * `exoquant` (`<= 256` colores) a atlas en gama baja o grandes en gama equilibrada.
 */
export function selectWebpPixelPolicy(params: {
  hasAtlas: boolean;
  tier: DeviceResourceTier;
  width: number;
  height: number;
}): WebpPixelPolicyMode {
  if (!params.hasAtlas) {
    return { kind: 'rgb565_dithered_if_opaque' };
  }
  if (
    params.tier === 'low_32bit' ||
    (params.tier === 'balanced' && Math.max(params.width, params.height) >= 1024)
  ) {
    return { kind: 'quantized_rgba', maxColors: 256 };
  }
  return { kind: 'lossless_rgba' };
}

/**
 * Espejo puro del muestreo inteligente en `pulse_core::astc_loader::quantize_rgba_with_exoquant`:
 * decide si una textura RGBA supera `maxColors` colores únicos (ej. `<= 256` en pixel-art)
 * antes de activar la cuantización perceptual `exoquant`.
 */
export function shouldQuantizePaletteWithExoquant(
  rgba: Uint8Array,
  width: number,
  height: number,
  maxColors: number = 256,
): boolean {
  if (width <= 0 || height <= 0 || maxColors < 16 || rgba.length < width * height * 4) {
    return false;
  }
  const pixelCount = width * height;
  const targetColors = Math.max(16, Math.min(256, maxColors));
  const stride = Math.max(1, Math.floor(pixelCount / 32768));
  const seen = new Set<number>();
  for (let pxIdx = 0; pxIdx < pixelCount; pxIdx += stride) {
    const off = pxIdx * 4;
    const a = rgba[off + 3];
    const packed =
      a === 0
        ? 0
        : ((rgba[off] | (rgba[off + 1] << 8) | (rgba[off + 2] << 16) | (a << 24)) >>> 0);
    seen.add(packed);
    if (seen.size > targetColors) {
      return true;
    }
  }
  return false;
}

/**
 * Espejo puro de `pulse_core::astc_loader::dither_image_to_rgb565_grid`:
 * aplica dithering Floyd-Steinberg hacia la rejilla exacta `5-6-5` para decodificar
 * en Android como `Bitmap.Config.RGB_565` (50 % menos VRAM y sin banding en degradados).
 */
export function ditherPixelGridToRgb565(
  rgb: Uint8Array,
  width: number,
  height: number,
): Uint8Array {
  if (width <= 0 || height <= 0 || rgb.length < width * height * 3) {
    return new Uint8Array(rgb);
  }
  const quantize5 = (v: number): number => {
    const c = Math.max(0, Math.min(255, v));
    const q = Math.trunc((c * 31 + 127) / 255);
    return ((q << 3) | (q >> 2)) & 0xff;
  };
  const quantize6 = (v: number): number => {
    const c = Math.max(0, Math.min(255, v));
    const q = Math.trunc((c * 63 + 127) / 255);
    return ((q << 2) | (q >> 4)) & 0xff;
  };

  let errCurr = Array.from({ length: width + 2 }, () => [0, 0, 0]);
  let errNext = Array.from({ length: width + 2 }, () => [0, 0, 0]);
  const out = new Uint8Array(width * height * 3);

  for (let y = 0; y < height; y += 1) {
    for (let k = 0; k < errNext.length; k += 1) {
      errNext[k][0] = 0;
      errNext[k][1] = 0;
      errNext[k][2] = 0;
    }
    for (let x = 0; x < width; x += 1) {
      const idx = (y * width + x) * 3;
      const ec = errCurr[x + 1];
      const rIn = rgb[idx] + Math.trunc(ec[0] / 16);
      const gIn = rgb[idx + 1] + Math.trunc(ec[1] / 16);
      const bIn = rgb[idx + 2] + Math.trunc(ec[2] / 16);

      const rQ = quantize5(rIn);
      const gQ = quantize6(gIn);
      const bQ = quantize5(bIn);

      out[idx] = rQ;
      out[idx + 1] = gQ;
      out[idx + 2] = bQ;

      const er = Math.max(0, Math.min(255, rIn)) - rQ;
      const eg = Math.max(0, Math.min(255, gIn)) - gQ;
      const eb = Math.max(0, Math.min(255, bIn)) - bQ;

      errCurr[x + 2][0] += er * 7;
      errCurr[x + 2][1] += eg * 7;
      errCurr[x + 2][2] += eb * 7;

      errNext[x][0] += er * 3;
      errNext[x][1] += eg * 3;
      errNext[x][2] += eb * 3;

      errNext[x + 1][0] += er * 5;
      errNext[x + 1][1] += eg * 5;
      errNext[x + 1][2] += eb * 5;

      errNext[x + 2][0] += er;
      errNext[x + 2][1] += eg;
      errNext[x + 2][2] += eb;
    }
    const swap = errCurr;
    errCurr = errNext;
    errNext = swap;
  }

  return out;
}

export interface MultiPageSpritePlacement {
  pageIndex: number;
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface MultiPageSparrowSplitPlan {
  pageCount: number;
  pageDims: Array<{ width: number; height: number }>;
  appliedScale: number;
  placements: MultiPageSpritePlacement[];
}

function shelfPackSubset(
  sprites: Array<{ w: number; h: number }>,
  start: number,
  end: number,
  scale: number,
  cap: number,
): { width: number; height: number; boxes: Array<{ x: number; y: number; w: number; h: number }> } | null {
  const padEdge = 1;
  const padBoth = 2;
  let curX = 0;
  let curY = 0;
  let rowH = 0;
  let maxUsedW = 4;
  let maxUsedH = 4;
  const boxes: Array<{ x: number; y: number; w: number; h: number }> = [];

  for (let i = start; i < end; i += 1) {
    const sw = Math.max(1, Math.round(sprites[i].w * scale));
    const sh = Math.max(1, Math.round(sprites[i].h * scale));
    const pw = sw + padBoth;
    const ph = sh + padBoth;
    if (pw > cap || ph > cap) return null;

    if (curX + pw > cap) {
      curX = 0;
      curY += rowH;
      rowH = 0;
    }
    if (curY + ph > cap) return null;

    const px = curX + padEdge;
    const py = curY + padEdge;
    boxes.push({ x: px, y: py, w: sw, h: sh });
    curX += pw;
    rowH = Math.max(rowH, ph);
    maxUsedW = Math.max(maxUsedW, curX);
    maxUsedH = Math.max(maxUsedH, curY + rowH);
  }

  return { width: maxUsedW, height: maxUsedH, boxes };
}

/**
 * Espejo puro de `pulse_core::atlas_repack::pack_multi_page_with_crunch`:
 * cuando un mega-atlas (`>= 6` frames únicos y `tierCap >= 1024`) no cabe a su escala
 * óptima en una sola hoja `tierCap x tierCap`, lo pagina automáticamente hasta en `maxPages`
 * hojas consecutivas manteniendo la nitidez del sprite.
 */
export function planMultiPageSparrowSplit(params: {
  sprites: Array<{ w: number; h: number }>;
  initialScale: number;
  tierCap: number;
  maxPages?: number;
}): MultiPageSparrowSplitPlan | null {
  const { sprites, tierCap, maxPages = 6 } = params;
  if (sprites.length === 0) {
    return { pageCount: 1, pageDims: [{ width: 4, height: 4 }], appliedScale: 1, placements: [] };
  }
  const scale = Math.max(0.25, Math.min(1, params.initialScale));
  const cap = Math.max(64, tierCap);

  const singleFit = shelfPackSubset(sprites, 0, sprites.length, scale, cap);
  if (singleFit) {
    return {
      pageCount: 1,
      pageDims: [{ width: singleFit.width, height: singleFit.height }],
      appliedScale: scale,
      placements: singleFit.boxes.map((b) => ({
        pageIndex: 0,
        x: b.x,
        y: b.y,
        width: b.w,
        height: b.h,
      })),
    };
  }

  if (tierCap < 1024 || sprites.length < 6) {
    return null;
  }

  const trySplitAtScale = (candidateScale: number): MultiPageSparrowSplitPlan | null => {
    const pageDims: Array<{ width: number; height: number }> = [];
    const placements: MultiPageSpritePlacement[] = [];
    let cursor = 0;

    for (let pageIdx = 0; pageIdx < maxPages && cursor < sprites.length; pageIdx += 1) {
      let bestEnd = -1;
      let bestPack: ReturnType<typeof shelfPackSubset> = null;
      for (let end = sprites.length; end > cursor; end -= 1) {
        const pack = shelfPackSubset(sprites, cursor, end, candidateScale, cap);
        if (pack) {
          bestEnd = end;
          bestPack = pack;
          break;
        }
      }
      if (!bestPack || bestEnd <= cursor) {
        return null;
      }
      pageDims.push({ width: bestPack.width, height: bestPack.height });
      for (const b of bestPack.boxes) {
        placements.push({
          pageIndex: pageIdx,
          x: b.x,
          y: b.y,
          width: b.w,
          height: b.h,
        });
      }
      cursor = bestEnd;
    }

    if (cursor < sprites.length || pageDims.length <= 1) {
      return null;
    }
    return {
      pageCount: pageDims.length,
      pageDims,
      appliedScale: candidateScale,
      placements,
    };
  };

  return trySplitAtScale(scale) ?? trySplitAtScale(Math.max(0.35, scale * 0.78));
}

export interface ArrowSkinTailPalette {
  isMonochrome: boolean;
  bodyRgb: [number, number, number];
  coreRgb: [number, number, number];
  splashRgb: [number, number, number];
}

/**
 * Espejo puro de `ArrowPaletteExtractor.kt`: extrae la paleta dominante de los píxeles
 * visibles de una flecha (`.svg` rasterizada o `NOTE_assets.png`) para colorear colas largas,
 * receptores y Note Splash sin filtrar neón por defecto cuando la skin es blanco y negro.
 */
export function extractArrowSkinTailColor(
  rgba: Uint8Array,
  width: number,
  height: number,
  fallbackRgb: [number, number, number]
): ArrowSkinTailPalette {
  const clampByte = (v: number): number => Math.max(0, Math.min(255, Math.round(v)));
  const blendWhite = (rgb: [number, number, number], amount: number): [number, number, number] => {
    const t = Math.max(0, Math.min(1, amount));
    return [
      clampByte(rgb[0] + (255 - rgb[0]) * t),
      clampByte(rgb[1] + (255 - rgb[1]) * t),
      clampByte(rgb[2] + (255 - rgb[2]) * t),
    ];
  };

  if (width <= 0 || height <= 0 || rgba.length < width * height * 4) {
    return {
      isMonochrome: false,
      bodyRgb: fallbackRgb,
      coreRgb: blendWhite(fallbackRgb, 0.65),
      splashRgb: fallbackRgb,
    };
  }

  const stepX = Math.max(1, Math.floor(width / 36));
  const stepY = Math.max(1, Math.floor(height / 36));
  let opaqueCount = 0;
  let chromaticCount = 0;
  let chromaticWeightSum = 0;
  let chromR = 0;
  let chromG = 0;
  let chromB = 0;
  let midNeutralCount = 0;
  let midNeutralLumaSum = 0;
  let allNeutralLumaSum = 0;

  for (let y = 0; y < height; y += stepY) {
    for (let x = 0; x < width; x += stepX) {
      const idx = (y * width + x) * 4;
      const a = rgba[idx + 3];
      if (a >= 96) {
        opaqueCount += 1;
        const r = rgba[idx];
        const g = rgba[idx + 1];
        const b = rgba[idx + 2];
        const maxC = Math.max(r, g, b);
        const minC = Math.min(r, g, b);
        const chroma = maxC - minC;
        const luma = 0.299 * r + 0.587 * g + 0.114 * b;

        allNeutralLumaSum += luma;
        if (luma >= 42 && luma <= 226) {
          midNeutralCount += 1;
          midNeutralLumaSum += luma;
        }
        if (chroma >= 34 && maxC >= 42) {
          chromaticCount += 1;
          const w = 1 + chroma / 128;
          chromaticWeightSum += w;
          chromR += r * w;
          chromG += g * w;
          chromB += b * w;
        }
      }
    }
  }

  if (opaqueCount === 0) {
    return {
      isMonochrome: false,
      bodyRgb: fallbackRgb,
      coreRgb: blendWhite(fallbackRgb, 0.65),
      splashRgb: fallbackRgb,
    };
  }

  const minChromaticSamples = Math.max(3, Math.round(opaqueCount * 0.08));
  if (chromaticCount >= minChromaticSamples && chromaticWeightSum > 0) {
    const bodyRgb: [number, number, number] = [
      clampByte(chromR / chromaticWeightSum),
      clampByte(chromG / chromaticWeightSum),
      clampByte(chromB / chromaticWeightSum),
    ];
    return {
      isMonochrome: false,
      bodyRgb,
      coreRgb: blendWhite(bodyRgb, 0.62),
      splashRgb: bodyRgb,
    };
  }

  const rawLuma =
    midNeutralCount > 0 ? midNeutralLumaSum / midNeutralCount : allNeutralLumaSum / opaqueCount;
  const bodyGray = Math.max(108, Math.min(172, Math.round(rawLuma)));
  const coreGray = Math.max(220, Math.min(245, bodyGray + 84));
  const splashGray = Math.max(180, Math.min(228, bodyGray + 54));

  return {
    isMonochrome: true,
    bodyRgb: [bodyGray, bodyGray, bodyGray],
    coreRgb: [coreGray, coreGray, coreGray],
    splashRgb: [splashGray, splashGray, splashGray],
  };
}

export interface StageCleanupResult {
  removed: boolean;
  entities: StageEntitySpec[];
  cameras: StageCameraSlotSpec[];
}

/**
 * Espejo puro de `StageScene::remove_entity`: elimina una entidad/capa del escenario
 * y limpia cualquier ranura de cámara (`targetKind === 'entity'`) que apuntara a ella
 * convirtiéndola de forma segura a modo `'fixed'`.
 */
export function removeStageEntityAndCleanCameras(
  entities: ReadonlyArray<StageEntitySpec>,
  cameras: ReadonlyArray<StageCameraSlotSpec>,
  entityId: string,
): StageCleanupResult {
  const exists = entities.some((e) => e.id === entityId);
  if (!exists) {
    return {
      removed: false,
      entities: entities.map((e) => ({ ...e })),
      cameras: cameras.map((c) => ({ ...c })),
    };
  }

  const nextEntities = entities
    .filter((e) => e.id !== entityId)
    .map((e) => ({ ...e }));

  const nextCameras = cameras.map((slot) => {
    if (slot.targetEntityId === entityId) {
      return {
        ...slot,
        targetEntityId: null,
        targetKind: slot.targetKind === 'entity' ? ('fixed' as const) : slot.targetKind,
        panStrength: slot.targetKind === 'entity' ? 0 : slot.panStrength,
      };
    }
    return { ...slot };
  });

  return {
    removed: true,
    entities: nextEntities,
    cameras: nextCameras,
  };
}

/**
 * Espejo puro de `StageScene::clear_entities`: vacía todas las capas de la escena
 * y restablece todas las cámaras que apuntaban a entidades hacia `'fixed'`.
 */
export function clearStageEntitiesAndCleanCameras(
  cameras: ReadonlyArray<StageCameraSlotSpec>,
): { entities: StageEntitySpec[]; cameras: StageCameraSlotSpec[] } {
  return {
    entities: [],
    cameras: cameras.map((slot) => ({
      ...slot,
      targetEntityId: null,
      targetKind: slot.targetKind === 'entity' ? ('fixed' as const) : slot.targetKind,
      panStrength: slot.targetKind === 'entity' ? 0 : slot.panStrength,
    })),
  };
}

export interface CountdownXmlFrameEntry {
  rawName: string;
  x: number;
  y: number;
  width: number;
  height: number;
}

/**
 * Espejo puro de `pulse_core::project::countdown::parse_countdown_sparrow_xml`:
 * filtra fotogramas de un XML Sparrow combinado para el paso indicado (`0=2/ready`,
 * `1=1/set`, `2=go/ya`) o devuelve todos los frames de un XML individual ordenados naturalmente.
 */
export function selectCountdownXmlFramesForSlot<T extends { rawName: string }>(
  frames: ReadonlyArray<T>,
  slotIndex: number,
): T[] {
  if (frames.length === 0) return [];

  const groups = new Map<string, T[]>();
  for (const frame of frames) {
    const prefix = stripTrailingFrameDigits(frame.rawName) || frame.rawName;
    const list = groups.get(prefix);
    if (list) {
      list.push(frame);
    } else {
      groups.set(prefix, [frame]);
    }
  }

  const keywordsBySlot: Record<number, string[]> = {
    0: ['ready', 'two', 'dos', 'listos', 'intro2', 'count2', '2'],
    1: ['set', 'one', 'uno', 'casi', 'intro1', 'count1', '1'],
    2: ['go', 'ya', 'start', 'introgo', 'countgo'],
  };
  const keywords = keywordsBySlot[Math.max(0, Math.min(2, Math.trunc(slotIndex)))] ?? keywordsBySlot[2];

  if (groups.size > 1) {
    const matched: T[] = [];
    for (const [prefix, groupFrames] of groups.entries()) {
      const lower = prefix.toLowerCase();
      const matches = keywords.some((kw) => {
        if (kw.length === 1) {
          return (
            lower === kw ||
            lower.endsWith(kw) ||
            lower.includes(`_${kw}`) ||
            lower.includes(` ${kw}`) ||
            lower.includes(`-${kw}`)
          );
        }
        return lower.includes(kw);
      });
      if (matches) {
        matched.push(...groupFrames);
      }
    }
    if (matched.length > 0) {
      return [...matched].sort((a, b) => compareNaturalFrameNames(a.rawName, b.rawName));
    }
  }

  return [...frames].sort((a, b) => compareNaturalFrameNames(a.rawName, b.rawName));
}

/**
 * Espejo puro de `CountdownStepAsset::frame_at_progress`: asigna el progreso `0..1` del beat
 * de cuenta regresiva al fotograma XML correspondiente sin desbordamientos.
 */
export function resolveCountdownFrameAtProgress<T>(
  frames: ReadonlyArray<T>,
  progress: number,
): { index: number; frame: T } | null {
  if (frames.length === 0) return null;
  const clamped = Number.isFinite(progress) ? Math.min(0.9999, Math.max(0, progress)) : 0;
  const index = Math.min(frames.length - 1, Math.floor(clamped * frames.length));
  return { index, frame: frames[index] };
}

export interface CountdownAudioSlotDescriptor {
  slotIndex: number;
  hasCustomAudio: boolean;
  audioName?: string | null;
}

/**
 * Espejo puro de la resolución por paso en `AudioMixer::render_audio_frames`:
 * reproduce el clip de voz/SFX personalizado del slot si fue cargado, o cae de forma
 * independiente al sintetizador lock-free de cuenta regresiva (`synth_fallback`).
 */
export function resolveCountdownAudioPlaybackSlot(
  slots: ReadonlyArray<CountdownAudioSlotDescriptor>,
  slotIndex: number,
): { mode: 'custom' | 'synth_fallback'; slotIndex: number; audioName: string | null } {
  const safeIdx = Math.max(0, Math.min(2, Math.trunc(slotIndex)));
  const slot = slots.find((s) => s.slotIndex === safeIdx) ?? slots[safeIdx];
  if (slot?.hasCustomAudio) {
    return {
      mode: 'custom',
      slotIndex: safeIdx,
      audioName: slot.audioName ?? null,
    };
  }
  return {
    mode: 'synth_fallback',
    slotIndex: safeIdx,
    audioName: null,
  };
}

/**
 * Espejo puro de `pulse_core::project::countdown::deserialize_countdown_slots`:
 * convierte arreglos legados de 4 pasos (`[3, Ready, Set, Go]`) en 3 pasos (`[Ready, Set, Go]`)
 * renumerando `slotIndex` de `0..2`.
 */
export function migrateLegacyCountdownSlots<T extends { slotIndex?: number }>(
  rawSlots: ReadonlyArray<T>,
  createEmpty: (slotIndex: number) => T,
): [T, T, T] {
  if (rawSlots.length >= 4) {
    return [
      { ...rawSlots[1], slotIndex: 0 },
      { ...rawSlots[2], slotIndex: 1 },
      { ...rawSlots[3], slotIndex: 2 },
    ];
  }
  return [
    rawSlots[0] ? { ...rawSlots[0], slotIndex: 0 } : createEmpty(0),
    rawSlots[1] ? { ...rawSlots[1], slotIndex: 1 } : createEmpty(1),
    rawSlots[2] ? { ...rawSlots[2], slotIndex: 2 } : createEmpty(2),
  ];
}

export interface PassThroughManifestSpec {
  entityId: string;
  sourcePath: string;
  outDir: string | null;
  fingerprintHash: string;
  previousManifestTextures: Record<string, { fingerprintHash: string; compiledPath: string }>;
}

export interface PassThroughManifestOutcome {
  status: 'cache_hit' | 'passthrough_registered' | 'passthrough_transient';
  compiledPath: string;
  isPassThrough: boolean;
  cachedReusedDelta: number;
  skippedOptimalDelta: number;
  manifestUpdated: boolean;
}

/**
 * Espejo puro del registro `PassThrough` en `hot_compile/pipeline.rs`:
 * registra sprites `.webp` óptimos en `manifest.textures` cuando existe `outDir`,
 * permitiendo `CacheHit` instantáneo en compilaciones posteriores sin re-analizar dimensiones ni atlas.
 */
export function resolvePassThroughManifestUpdate(
  spec: PassThroughManifestSpec,
): PassThroughManifestOutcome {
  const prev = spec.previousManifestTextures[spec.entityId];
  const isOutDirAvailable = Boolean(spec.outDir && spec.outDir.trim().length > 0);
  if (
    isOutDirAvailable &&
    prev &&
    prev.fingerprintHash === spec.fingerprintHash &&
    prev.compiledPath === spec.sourcePath
  ) {
    return {
      status: 'cache_hit',
      compiledPath: prev.compiledPath,
      isPassThrough: !spec.sourcePath.startsWith(spec.outDir!.trim()),
      cachedReusedDelta: 1,
      skippedOptimalDelta: 1,
      manifestUpdated: false,
    };
  }

  if (isOutDirAvailable) {
    return {
      status: 'passthrough_registered',
      compiledPath: spec.sourcePath,
      isPassThrough: true,
      cachedReusedDelta: 0,
      skippedOptimalDelta: 1,
      manifestUpdated: true,
    };
  }

  return {
    status: 'passthrough_transient',
    compiledPath: spec.sourcePath,
    isPassThrough: true,
    cachedReusedDelta: 0,
    skippedOptimalDelta: 1,
    manifestUpdated: false,
  };
}

export interface AuxHotCompileTargetSpec {
  kind: 'countdown' | 'icon';
  key: string;
  sourcePath: string;
  origWidth: number;
  origHeight: number;
  tier: 'low_32bit' | 'balanced' | 'high_quality';
  outDir: string;
  isAstc?: boolean;
}

export interface AuxHotCompilePlan {
  maxSide: number;
  mode: 'passthrough_webp' | 'encode_lossless_webp';
  downscaled: boolean;
  targetWidth: number;
  targetHeight: number;
  outputPath: string;
  vramSavedBytes: number;
  registeredInManifest: boolean;
}

/**
 * Espejo puro de `pulse_core::hot_compile::aux_textures`:
 * calcula el límite máximo de lado por tier (`1024/1536` para Cuenta Regresiva `2-1-¡YA!`;
 * `256/384/512` para ícono sencillo o `512/512/640` para tira doble FNF), preserva proporción
 * para coordenadas XML en countdown y decide entre `PassThrough` `.webp` o WebP VP8L optimizado.
 */
export function resolveAuxHotCompilePlan(spec: AuxHotCompileTargetSpec): AuxHotCompilePlan {
  const w = Math.max(1, Math.round(spec.origWidth));
  const h = Math.max(1, Math.round(spec.origHeight));
  const isDualStrip = spec.kind === 'icon' && w >= h * 1.85;

  let maxSide: number;
  if (spec.kind === 'countdown') {
    maxSide = spec.tier === 'low_32bit' ? 1024 : 1536;
  } else if (isDualStrip) {
    maxSide = spec.tier === 'high_quality' ? 640 : 512;
  } else {
    maxSide = spec.tier === 'low_32bit' ? 256 : spec.tier === 'balanced' ? 384 : 512;
  }

  const origMax = Math.max(w, h);
  const isWebp = spec.sourcePath.trim().toLowerCase().endsWith('.webp');
  if (isWebp && !spec.isAstc && origMax <= maxSide) {
    return {
      maxSide,
      mode: 'passthrough_webp',
      downscaled: false,
      targetWidth: w,
      targetHeight: h,
      outputPath: spec.sourcePath,
      vramSavedBytes: 0,
      registeredInManifest: true,
    };
  }

  const downscaled = origMax > maxSide;
  const scale = downscaled ? maxSide / origMax : 1;
  const targetWidth = downscaled ? Math.max(1, Math.round(w * scale)) : w;
  const targetHeight = downscaled ? Math.max(1, Math.round(h * scale)) : h;
  const vramSavedBytes = Math.max(0, w * h * 4 - targetWidth * targetHeight * 4);
  const cleanDir = spec.outDir.replace(/\/+$/, '');
  const safeKey = spec.key.replace(/[^a-zA-Z0-9_-]/g, '_');

  return {
    maxSide,
    mode: 'encode_lossless_webp',
    downscaled,
    targetWidth,
    targetHeight,
    outputPath: `${cleanDir}/${safeKey}.webp`,
    vramSavedBytes,
    registeredInManifest: true,
  };
}

export interface AAudioAndroidDeviceEntry {
  id: number;
  route: AndroidOutputRoute;
  productName: string;
}

/**
 * Espejo puro del cruce exacto en `AndroidAudioDeviceProbe.kt`:
 * busca primero la coincidencia exacta `id === aaudioDeviceId` reportada por `AAudioStream_getDeviceId`
 * y solo recurre a heurística por prioridad de salidas cuando AAudio no reportó un dispositivo válido.
 */
export function resolveAAudioOutputDeviceMatch(
  outputs: ReadonlyArray<AAudioAndroidDeviceEntry>,
  aaudioDeviceId: number,
): { selected: AAudioAndroidDeviceEntry | null; aaudioMatched: boolean } {
  if (aaudioDeviceId > 0) {
    const exact = outputs.find((d) => d.id === aaudioDeviceId);
    if (exact) {
      return { selected: exact, aaudioMatched: true };
    }
  }
  const priority: AndroidOutputRoute[] = [
    'usb_audio',
    'wired_headphones',
    'bluetooth_le',
    'bluetooth_a2dp',
    'hdmi_or_external',
    'builtin_speaker',
  ];
  for (const r of priority) {
    const found = outputs.find((d) => d.route === r);
    if (found) return { selected: found, aaudioMatched: false };
  }
  return { selected: outputs[0] ?? null, aaudioMatched: false };
}

/**
 * Espejo puro de la política anti-doble-mezcla y ruta lineal de 1 pista entre
 * `hot_compile_ops.rs` y `pulse_audio::streaming::merge_tracks_to_wav`:
 * - Si el adaptador `f32` está activo y existen pistas crudas en disco, se omite `compiled_mix.wav`.
 * - Si está desactivado y hay 1..3 pistas activas, se genera `compiled_mix.wav`, aplicando `tanh()`
 *   únicamente cuando hay 2+ pistas simultáneas (1 pista pasa linealmente).
 */
export function resolveAudioMergePolicy(spec: {
  audioAdaptEnabled: boolean;
  hasRawActiveTrackOnDisk: boolean;
  unmutedActiveTrackCount: number;
}): {
  skipHotCompileMix: boolean;
  shouldMergeWav: boolean;
  applySoftClipTanhOnMerge: boolean;
} {
  const activeCount = Math.max(0, Math.trunc(spec.unmutedActiveTrackCount));
  if (activeCount === 0) {
    return {
      skipHotCompileMix: false,
      shouldMergeWav: false,
      applySoftClipTanhOnMerge: false,
    };
  }
  if (spec.audioAdaptEnabled && spec.hasRawActiveTrackOnDisk) {
    return {
      skipHotCompileMix: true,
      shouldMergeWav: false,
      applySoftClipTanhOnMerge: false,
    };
  }
  return {
    skipHotCompileMix: false,
    shouldMergeWav: true,
    applySoftClipTanhOnMerge: activeCount > 1,
  };
}

/**
 * Espejo puro de `pulse_audio::adaptive_master::compute_adaptation_cache_hash` (`bf_audio_adapt_v3`):
 * cuando existen pistas fuente crudas, ignora `preMergedWavFingerprint` para no invalidar el caché
 * `audio_adapted/` por cambios o eliminación de `compiled_mix.wav`.
 */
export function computeAudioAdaptCacheKeyV3(spec: {
  rawSourceFingerprints: ReadonlyArray<{ slot: number; gain: number; key: string }>;
  preMergedWavFingerprint?: string | null;
  route: AndroidOutputRoute;
  aaudioDeviceId: number;
  effectiveSampleRate: number;
  isMonoSpeaker: boolean;
}): string {
  const parts: string[] = ['bf_audio_adapt_v3'];
  if (spec.rawSourceFingerprints.length > 0) {
    for (const src of spec.rawSourceFingerprints) {
      parts.push(`raw:${src.slot}:${Math.round(src.gain * 1000)}:${src.key}`);
    }
  } else if (spec.preMergedWavFingerprint) {
    parts.push(`pre:${spec.preMergedWavFingerprint}`);
  }
  parts.push(
    `dev:${spec.route}:${spec.aaudioDeviceId}:${spec.effectiveSampleRate}:${spec.isMonoSpeaker ? 1 : 0}`,
  );
  return fnv1a64Hex(parts.join('|'));
}

export interface AudioAdaptedFileEntry {
  path: string;
  bytes: number;
  modifiedMs: number;
}

/**
 * Espejo puro de `pulse_audio::adaptive_master::prune_audio_adapted_cache`:
 * elimina archivos `.tmp`, `.json` huérfanos sin `.wav` y los pares `adapted_*` más antiguos
 * por encima del límite (`maxPairs = 2`, `maxBytes = 96 MiB`) protegiendo la entrada activa.
 */
export function planAudioAdaptedCachePrune(
  files: ReadonlyArray<AudioAdaptedFileEntry>,
  protectPaths: ReadonlyArray<string>,
  maxPairs = 2,
  maxBytes = 96 * 1024 * 1024,
): { deletePaths: string[]; keptPairs: number; keptBytes: number } {
  const protectedSet = new Set(protectPaths);
  const deleteSet = new Set<string>();
  const wavByStem = new Map<string, AudioAdaptedFileEntry>();
  const jsonByStem = new Map<string, AudioAdaptedFileEntry>();

  const baseName = (p: string) => p.split('/').pop() ?? p;

  for (const f of files) {
    const name = baseName(f.path);
    if (name.endsWith('.tmp') || name.endsWith('.wav.tmp') || name.endsWith('.json.tmp')) {
      if (!protectedSet.has(f.path)) deleteSet.add(f.path);
      continue;
    }
    if (name.startsWith('adapted_') && name.endsWith('.wav')) {
      wavByStem.set(name.slice(0, -4), f);
    } else if (name.startsWith('adapted_') && name.endsWith('.json')) {
      jsonByStem.set(name.slice(0, -5), f);
    }
  }

  for (const [stem, jsonFile] of jsonByStem.entries()) {
    if (!wavByStem.has(stem) && !protectedSet.has(jsonFile.path)) {
      deleteSet.add(jsonFile.path);
    }
  }

  const pairs = [...wavByStem.entries()].map(([stem, wav]) => {
    const json = jsonByStem.get(stem) ?? null;
    const isProtected =
      protectedSet.has(wav.path) || (json !== null && protectedSet.has(json.path));
    return {
      wav,
      json,
      totalBytes: wav.bytes + (json?.bytes ?? 0),
      isProtected,
      modifiedMs: wav.modifiedMs,
    };
  });

  // Ordenar de más antiguo a más reciente
  pairs.sort((a, b) => a.modifiedMs - b.modifiedMs);
  let totalBytes = pairs.reduce((acc, p) => acc + p.totalBytes, 0);
  let remainingPairs = pairs.length;

  for (const p of pairs) {
    const overLimit = remainingPairs > maxPairs || totalBytes > maxBytes;
    if (!overLimit) break;
    if (p.isProtected) continue;
    deleteSet.add(p.wav.path);
    if (p.json) deleteSet.add(p.json.path);
    totalBytes = Math.max(0, totalBytes - p.totalBytes);
    remainingPairs = Math.max(0, remainingPairs - 1);
  }

  return {
    deletePaths: [...deleteSet],
    keptPairs: remainingPairs,
    keptBytes: totalBytes,
  };
}

/**
 * Espejo puro de `simulation/mod.rs`: calcula `songPosMs` combinando el offset manual del proyecto
 * con la compensación automática por latencia Bluetooth/AAudio sin modificar el slider manual.
 */
export function computeEffectiveSongPositionMs(
  rawMixerMs: number,
  manualAudioOffsetMs: number,
  autoAudioOffsetMs: number,
): number {
  if (rawMixerMs < 0) return rawMixerMs;
  return rawMixerMs - (manualAudioOffsetMs + autoAudioOffsetMs);
}

/**
 * Espejo puro de `pulse_core::hot_compile::entity_compile::cleanup_orphan_compiled_assets`:
 * detecta qué archivos dentro de `compiled_cache/<projectId>/` deben eliminarse por ser
 * temporales interrumpidos (`.webp.tmp`, `manifest.json.tmp`, `*.tmp`) o `.webp`/`.png` huérfanos.
 */
export function planOrphanCompiledCacheCleanup(spec: {
  filesInDir: ReadonlyArray<string>;
  keptTexturePages: ReadonlyArray<string>;
  keptCountdownPaths: ReadonlyArray<string>;
  keptIconPaths: ReadonlyArray<string>;
}): { deletePaths: string[]; keptPaths: string[] } {
  const keepSet = new Set<string>([
    ...spec.keptTexturePages,
    ...spec.keptCountdownPaths,
    ...spec.keptIconPaths,
  ]);
  const deletePaths: string[] = [];
  const keptPaths: string[] = [];

  for (const fullPath of spec.filesInDir) {
    const lower = fullPath.toLowerCase();
    const baseName = lower.split('/').pop() ?? lower;
    if (baseName.endsWith('.tmp') || baseName.endsWith('.webp.tmp')) {
      deletePaths.push(fullPath);
      continue;
    }
    if (baseName.endsWith('.webp') || baseName.endsWith('.png')) {
      if (keepSet.has(fullPath)) {
        keptPaths.push(fullPath);
      } else {
        deletePaths.push(fullPath);
      }
      continue;
    }
    keptPaths.push(fullPath);
  }

  return { deletePaths, keptPaths };
}

export type HotCompileTailStage =
  | 'entities'
  | 'hud_arrows'
  | 'icons_countdown'
  | 'start_gameplay'
  | 'ready';

/**
 * Espejo puro de `StudioGameplayCoordinator` para el tramo final `0.90 -> 1.00`:
 * garantiza avance monotónico sin retrocesos al decodificar bitmaps y arrancar gameplay.
 */
export function computeHotCompileFinalTailProgress(spec: {
  previousProgress: number;
  stage: HotCompileTailStage;
  decodedEntities?: number;
  totalEntities?: number;
}): number {
  let raw = 0.90;
  switch (spec.stage) {
    case 'entities': {
      const total = Math.max(0, Math.trunc(spec.totalEntities ?? 0));
      const done = Math.max(0, Math.min(total, Math.trunc(spec.decodedEntities ?? 0)));
      const frac = total > 0 ? done / total : 1;
      raw = 0.90 + 0.05 * frac;
      break;
    }
    case 'hud_arrows':
      raw = 0.96;
      break;
    case 'icons_countdown':
      raw = 0.978;
      break;
    case 'start_gameplay':
      raw = 0.99;
      break;
    case 'ready':
      raw = 1.0;
      break;
  }
  const rounded = Math.round(raw * 1_000_000) / 1_000_000;
  const clamped = Math.min(1.0, Math.max(0.90, rounded));
  return Math.max(spec.previousProgress, clamped);
}

export const LEGACY_DEV_API_VERSION = 1;
export const CURRENT_DEV_API_VERSION = 3;

export interface DevApiMigrationOutcome<T extends object> {
  project: T & { devApiVersion: number };
  previousVersion: number;
  migrated: boolean;
}

/**
 * Espejo puro de `pulse_core::project::dev_api::migrate_project_to_dev_api`:
 * proyectos nuevos nacen en `CURRENT_DEV_API_VERSION`, proyectos antiguos sin campo
 * arrancan en `LEGACY_DEV_API_VERSION` (v1) y pueden migrarse explícitamente preservando sus datos.
 */
export function migrateProjectDevApiVersion<T extends object>(
  project: T & { devApiVersion?: number },
  targetVersion: number = CURRENT_DEV_API_VERSION,
): DevApiMigrationOutcome<T> {
  const prev =
    typeof project.devApiVersion === 'number' && Number.isFinite(project.devApiVersion) && project.devApiVersion >= 1
      ? Math.trunc(project.devApiVersion)
      : LEGACY_DEV_API_VERSION;
  const normalizedTarget = Math.max(prev, Math.trunc(targetVersion));
  if (prev >= normalizedTarget) {
    return {
      project: { ...project, devApiVersion: prev },
      previousVersion: prev,
      migrated: false,
    };
  }
  return {
    project: { ...project, devApiVersion: normalizedTarget },
    previousVersion: prev,
    migrated: true,
  };
}

export type PartialPatchResult =
  | { ok: true; sourceCode: string }
  | { ok: false; reason: 'empty_old_text' | 'not_found' | 'ambiguous_match'; sourceCode: string };

/**
 * Espejo puro de `AiPatchEngine.handlePatchScript`: aplica un reemplazo único exacto
 * (`oldText` -> `newText`) sin sobrescribir el resto del script.
 */
export function applyScriptPartialPatch(
  sourceCode: string,
  oldText: string,
  newText: string,
): PartialPatchResult {
  if (!oldText) {
    return { ok: false, reason: 'empty_old_text', sourceCode };
  }
  const firstIdx = sourceCode.indexOf(oldText);
  if (firstIdx < 0) {
    return { ok: false, reason: 'not_found', sourceCode };
  }
  const secondIdx = sourceCode.indexOf(oldText, firstIdx + oldText.length);
  if (secondIdx >= 0) {
    return { ok: false, reason: 'ambiguous_match', sourceCode };
  }
  return {
    ok: true,
    sourceCode:
      sourceCode.slice(0, firstIdx) + newText + sourceCode.slice(firstIdx + oldText.length),
  };
}

export interface StageSpriteContextInput {
  id: string;
  displayName: string;
  role: string;
  x: number;
  y: number;
  width: number;
  height: number;
  scale: number;
  opacity: number;
  visible: boolean;
  flipX: boolean;
  zIndex: number;
  xmlPath?: string | null;
  animationPrefixes?: ReadonlyArray<string>;
  imageBytes?: Uint8Array;
  base64Png?: string;
}

/**
 * Espejo puro de `AiPatchEngine.handleListStageSprites`: serializa los metadatos del escenario
 * (nombres, roles, coordenadas, visibilidad y animaciones) garantizando que nunca se envían
 * bytes o payloads de imágenes al proveedor LLM.
 */
export function buildNonImageStageSpritesContext(
  entities: ReadonlyArray<StageSpriteContextInput>,
  cameras: ReadonlyArray<{ index: number; name: string; targetKind: string; targetEntityId?: string | null; zoom: number }>,
) {
  return {
    virtualCanvas: '1280x720' as const,
    sprites: entities.map((e) => ({
      id: e.id,
      displayName: e.displayName,
      role: e.role,
      x: e.x,
      y: e.y,
      width: e.width,
      height: e.height,
      scale: e.scale,
      opacity: e.opacity,
      visible: e.visible,
      flipX: e.flipX,
      zIndex: e.zIndex,
      hasAtlas: Boolean(e.xmlPath),
      animations: [...(e.animationPrefixes ?? [])],
    })),
    cameras: cameras.map((c) => ({
      slotIndex: c.index,
      name: c.name,
      targetKind: c.targetKind,
      targetEntityId: c.targetEntityId ?? null,
      zoom: c.zoom,
    })),
  };
}

export interface OpenRouterSseChunkDelta {
  content?: string | null;
  tool_calls?: ReadonlyArray<{
    index: number;
    id?: string;
    function?: { name?: string; arguments?: string };
  }>;
}

/**
 * Espejo puro de `OpenRouterSseClient`: ensambla tokens de texto y fragmentos indexados
 * de `tool_calls` recibidos por Server-Sent Events (`stream: true`).
 */
export function accumulateOpenRouterSseToolCalls(deltas: ReadonlyArray<OpenRouterSseChunkDelta>): {
  assistantText: string;
  toolCalls: Array<{ id: string; name: string; argumentsJson: string }>;
} {
  let assistantText = '';
  const map = new Map<number, { id: string; name: string; args: string }>();

  for (const delta of deltas) {
    if (typeof delta.content === 'string' && delta.content.length > 0) {
      assistantText += delta.content;
    }
    if (delta.tool_calls) {
      for (const tc of delta.tool_calls) {
        const cur = map.get(tc.index) ?? {
          id: `call_${tc.index}`,
          name: '',
          args: '',
        };
        if (tc.id) cur.id = tc.id;
        if (tc.function?.name) cur.name += tc.function.name;
        if (tc.function?.arguments) cur.args += tc.function.arguments;
        map.set(tc.index, cur);
      }
    }
  }

  const toolCalls = [...map.entries()]
    .sort(([a], [b]) => a - b)
    .map(([, v]) => ({ id: v.id, name: v.name, argumentsJson: v.args }))
    .filter((v) => v.name.trim().length > 0);

  return { assistantText, toolCalls };
}

export interface ReleaseApkAssetInfo {
  name: string;
  downloadUrl: string;
  sizeBytes: number;
}

export function normalizeReleaseTag(raw: string): string {
  const trimmed = raw.trim();
  return trimmed.toLowerCase().startsWith('v') ? trimmed.slice(1).trim() : trimmed;
}

export function isPreReleaseTagSuffix(tag: string): boolean {
  const noBuild = normalizeReleaseTag(tag).split('+', 1)[0] ?? '';
  return noBuild.includes('-');
}

export function parseReleaseSemver(tag: string): readonly [number, number, number] | null {
  const noBuild = normalizeReleaseTag(tag).split('+', 1)[0] ?? '';
  if (!noBuild || noBuild.includes('-')) return null;
  const parts = noBuild.split('.');
  if (parts.length < 2 || parts.length > 3) return null;
  const nums = parts.map((p) => (/^\d+$/.test(p) ? Number(p) : Number.NaN));
  if (nums.some((n) => !Number.isInteger(n) || n < 0)) return null;
  return [nums[0]!, nums[1]!, nums[2] ?? 0];
}

export function compareReleaseSemver(
  a: readonly [number, number, number],
  b: readonly [number, number, number],
): number {
  if (a[0] !== b[0]) return a[0] < b[0] ? -1 : 1;
  if (a[1] !== b[1]) return a[1] < b[1] ? -1 : 1;
  if (a[2] !== b[2]) return a[2] < b[2] ? -1 : 1;
  return 0;
}

/**
 * Espejo puro de `GitHubReleaseUpdateChecker.isRemoteReleaseNewer`:
 * solo acepta releases estables (no draft, no pre-release, sin sufijo `-alpha/-beta/-rc`),
 * con tag distinto al instalado y versión SemVer estrictamente superior.
 */
export function isRemoteReleaseNewer(
  remoteTag: string,
  currentVersion: string,
  isDraft: boolean,
  isPrerelease: boolean,
): boolean {
  if (isDraft || isPrerelease) return false;
  if (isPreReleaseTagSuffix(remoteTag)) return false;

  const normRemote = normalizeReleaseTag(remoteTag);
  const normCurrent = normalizeReleaseTag(currentVersion);
  if (!normRemote || normRemote.toLowerCase() === normCurrent.toLowerCase()) {
    return false;
  }

  const remoteVer = parseReleaseSemver(normRemote);
  const currentVer = parseReleaseSemver(normCurrent);
  if (!remoteVer || !currentVer) return false;

  return compareReleaseSemver(remoteVer, currentVer) > 0;
}

export function isAllowedGitHubReleaseUrl(rawUrl: string): boolean {
  try {
    const uri = new URL(rawUrl.trim());
    const host = uri.hostname.toLowerCase();
    return (
      uri.protocol === 'https:' &&
      (host === 'github.com' ||
        host === 'api.github.com' ||
        host === 'githubusercontent.com' ||
        host.endsWith('.githubusercontent.com'))
    );
  } catch {
    return false;
  }
}

/**
 * Espejo puro de `GitHubReleaseUpdateChecker.selectBestApkAsset`:
 * selecciona `arm64-v8a`, `armeabi-v7a` o `universal` según `supportedAbis`,
 * descartando paquetes `-debug` cuando existen binarios Release.
 */
export function selectBestApkAsset(
  assets: ReadonlyArray<ReleaseApkAssetInfo>,
  supportedAbis: ReadonlyArray<string>,
): ReleaseApkAssetInfo | null {
  const apkAssets = assets.filter(
    (a) => a.name.toLowerCase().endsWith('.apk') && isAllowedGitHubReleaseUrl(a.downloadUrl),
  );
  if (apkAssets.length === 0) return null;

  const releaseApks = apkAssets.filter((a) => !a.name.toLowerCase().includes('-debug'));
  const pool = releaseApks.length > 0 ? releaseApks : apkAssets;

  for (const abi of supportedAbis) {
    const abiLower = abi.toLowerCase();
    let matched: ReleaseApkAssetInfo | undefined;
    if (abiLower.includes('arm64')) {
      matched = pool.find((a) => {
        const n = a.name.toLowerCase();
        return n.includes('arm64-v8a') || n.includes('arm64');
      });
    } else if (abiLower.includes('armeabi-v7a')) {
      matched = pool.find((a) => {
        const n = a.name.toLowerCase();
        return n.includes('armeabi-v7a') || n.includes('armeabi') || n.includes('32bit');
      });
    }
    if (matched) return matched;
  }

  return (
    pool.find((a) => a.name.toLowerCase().includes('universal')) ??
    pool[0] ??
    null
  );
}

export const BFGP_FLAG_DIALOGUE_ACTIVE = 1 << 15;

export type DialogueSide = 'left' | 'center' | 'right';
export type DialogueBoxState = 'normal' | 'angry' | 'thought' | 'shouting';

export interface DialogueLineSpec {
  speaker: string;
  displayName: string;
  side: DialogueSide;
  text: string;
  expression: string;
  boxState: DialogueBoxState;
  speed: number;
  sound: string;
  portraitEntityId: string | null;
}

export interface ParsedDialogueConfig {
  enabled: boolean;
  skipAllowed: boolean;
  boxStyle: DialogueBoxState;
  sourceFormat: 'psych' | 'vslice' | 'codename' | 'funkyanvil';
  lines: DialogueLineSpec[];
}

export function normalizeDialogueBoxState(raw: string): DialogueBoxState {
  const low = raw.trim().toLowerCase();
  if (low.includes('ang') || low.includes('eno') || low.includes('furi') || low.includes('mad')) {
    return 'angry';
  }
  if (low.includes('thought') || low.includes('pens') || low.includes('whisp') || low.includes('susurr')) {
    return 'thought';
  }
  if (low.includes('shout') || low.includes('scream') || low.includes('grit') || low.includes('spike')) {
    return 'shouting';
  }
  return 'normal';
}

export function parseDialogueSideLoose(raw: string): DialogueSide {
  const low = raw.trim().toLowerCase();
  if (
    low === 'right' ||
    low === 'derecha' ||
    low === 'player' ||
    low === 'jugador' ||
    low === 'bf' ||
    low === 'boyfriend' ||
    low === 'protagonista'
  ) {
    return 'right';
  }
  if (
    low === 'center' ||
    low === 'centre' ||
    low === 'middle' ||
    low === 'centro' ||
    low === 'medio' ||
    low === 'gf' ||
    low === 'girlfriend' ||
    low === 'cabina' ||
    low === 'acompanante'
  ) {
    return 'center';
  }
  return 'left';
}

export function inferDialogueSideFromSpeaker(speaker: string): DialogueSide {
  const low = speaker.trim().toLowerCase();
  if (!low) return 'left';
  if (
    low === 'bf' ||
    low.startsWith('bf-') ||
    low.startsWith('bf_') ||
    low.includes('boyfriend') ||
    low.includes('player') ||
    low.includes('jugador') ||
    low.includes('protagonista') ||
    low.includes('pico-player')
  ) {
    return 'right';
  }
  if (
    low === 'gf' ||
    low.startsWith('gf-') ||
    low.startsWith('gf_') ||
    low.includes('girlfriend') ||
    low.includes('speaker') ||
    low.includes('cabina') ||
    low.includes('nene')
  ) {
    return 'center';
  }
  return 'left';
}

export function humanizeDialogueSpeaker(rawSpeaker: string): string {
  const cleaned = rawSpeaker.trim();
  if (!cleaned) return 'Personaje';
  const low = cleaned.toLowerCase();
  if (low === 'bf' || low === 'boyfriend') return 'Protagonista';
  if (low === 'dad' || low === 'opponent') return 'Rival';
  if (low === 'gf' || low === 'girlfriend') return 'Cabina';
  return cleaned
    .split(/[_\-\s]+/)
    .filter((p) => p.length > 0)
    .map((p) => p.charAt(0).toUpperCase() + p.slice(1))
    .join(' ');
}

function decodeXmlEntities(text: string): string {
  return text
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&amp;/g, '&');
}

function parseXmlAttrMap(attrText: string): Record<string, string> {
  const map: Record<string, string> = {};
  const attrRe = /([A-Za-z_:][A-Za-z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')/g;
  let match: RegExpExecArray | null;
  while ((match = attrRe.exec(attrText)) !== null) {
    const key = match[1].toLowerCase();
    const val = decodeXmlEntities(match[2] ?? match[3] ?? '');
    map[key] = val;
  }
  return map;
}

function clampDialogueSpeed(raw: unknown): number {
  const num = typeof raw === 'number' ? raw : typeof raw === 'string' ? Number(raw.trim()) : NaN;
  if (!Number.isFinite(num)) return 0.045;
  return Math.min(0.25, Math.max(0.008, num));
}

function stripJsonCommentsAndTrailingCommas(input: string): string {
  let noComments = '';
  let i = 0;
  let inStr = false;
  let escaped = false;

  while (i < input.length) {
    const ch = input[i];
    if (inStr) {
      noComments += ch;
      if (escaped) {
        escaped = false;
      } else if (ch === '\\') {
        escaped = true;
      } else if (ch === '"') {
        inStr = false;
      }
      i += 1;
      continue;
    }
    if (ch === '"') {
      inStr = true;
      noComments += ch;
      i += 1;
      continue;
    }
    if (ch === '/' && i + 1 < input.length) {
      if (input[i + 1] === '/') {
        i += 2;
        while (i < input.length && input[i] !== '\n') i += 1;
        continue;
      }
      if (input[i + 1] === '*') {
        i += 2;
        while (i + 1 < input.length && !(input[i] === '*' && input[i + 1] === '/')) i += 1;
        i = Math.min(i + 2, input.length);
        continue;
      }
    }
    noComments += ch;
    i += 1;
  }

  let out = '';
  inStr = false;
  escaped = false;
  for (let k = 0; k < noComments.length; k++) {
    const ch = noComments[k];
    if (inStr) {
      out += ch;
      if (escaped) {
        escaped = false;
      } else if (ch === '\\') {
        escaped = true;
      } else if (ch === '"') {
        inStr = false;
      }
      continue;
    }
    if (ch === '"') {
      inStr = true;
      out += ch;
      continue;
    }
    if (ch === ',') {
      let look = k + 1;
      while (look < noComments.length && /\s/.test(noComments[look])) look += 1;
      if (look < noComments.length && (noComments[look] === '}' || noComments[look] === ']')) {
        continue;
      }
    }
    out += ch;
  }
  return out;
}

function parseLenientJson(cleaned: string): unknown {
  try {
    return JSON.parse(cleaned);
  } catch (firstErr) {
    try {
      return JSON.parse(stripJsonCommentsAndTrailingCommas(cleaned));
    } catch {
      throw new Error(
        `JSON de diálogo inválido: ${firstErr instanceof Error ? firstErr.message : String(firstErr)}`,
      );
    }
  }
}

const DIALOGUE_ARRAY_KEYS = [
  'dialogue',
  'lines',
  'conversation',
  'conversations',
  'entries',
  'messages',
  'dialogues',
  'script',
  'events',
  'pages',
  'steps',
  'blocks',
  'cutscene',
  'nodes',
  'items',
  'chat',
  'speech',
  'speeches',
  'scenes',
  'story',
  'sequence',
  'talk',
  'text',
] as const;

const DIALOGUE_WRAPPER_KEYS = [
  'data',
  'dialogue',
  'conversation',
  'cutscene',
  'story',
  'dialogueData',
  'dialogue_data',
  'config',
  'info',
  'meta',
  'content',
] as const;

function findDialogueArrayInObject(obj: Record<string, unknown>): unknown[] | null {
  for (const key of DIALOGUE_ARRAY_KEYS) {
    const candidate = obj[key];
    if (Array.isArray(candidate)) return candidate;
  }
  return null;
}

function extractDialogueArrayRecursive(
  obj: Record<string, unknown>,
  depth = 0,
): { arr: unknown[]; holder: Record<string, unknown> } | null {
  const top = findDialogueArrayInObject(obj);
  if (top) return { arr: top, holder: obj };
  if (depth >= 3) return null;
  for (const key of DIALOGUE_WRAPPER_KEYS) {
    const inner = obj[key];
    if (inner && typeof inner === 'object' && !Array.isArray(inner)) {
      const found = extractDialogueArrayRecursive(inner as Record<string, unknown>, depth + 1);
      if (found) return found;
    }
  }
  return null;
}

function extractTextFromValue(val: unknown): string | null {
  if (typeof val === 'string') {
    const trimmed = val.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
  if (val && typeof val === 'object' && !Array.isArray(val)) {
    const map = val as Record<string, unknown>;
    for (const key of ['text', 'line', 'message', 'content', 'str', 'body', 'value', 'en', 'es', 'txt']) {
      const found = extractTextFromValue(map[key]);
      if (found) return found;
    }
    for (const v of Object.values(map)) {
      const found = extractTextFromValue(v);
      if (found) return found;
    }
  }
  return null;
}

function extractSpeakerFromValue(val: unknown): string | null {
  if (typeof val === 'string') {
    const trimmed = val.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
  if (val && typeof val === 'object' && !Array.isArray(val)) {
    const map = val as Record<string, unknown>;
    for (const key of ['id', 'name', 'speaker', 'portrait', 'character', 'displayName']) {
      const v = map[key];
      if (typeof v === 'string' && v.trim().length > 0) return v.trim();
    }
  }
  return null;
}

function extractEntryTextList(obj: Record<string, unknown>): string[] | null {
  for (const key of ['lines', 'texts', 'text', 'messages', 'pages', 'linesList']) {
    const candidate = obj[key];
    if (Array.isArray(candidate)) {
      const collected = candidate.map(extractTextFromValue).filter((s): s is string => s !== null);
      if (collected.length > 0) return collected;
    }
  }
  return null;
}

function extractEntrySingleText(obj: Record<string, unknown>): string | null {
  for (const key of [
    'text',
    'line',
    'message',
    'content',
    'str',
    'body',
    'value',
    'dialog',
    'dialogueText',
    'dialogue_text',
    'msg',
    'caption',
    'speech',
    'say',
    'subtitle',
    'sentence',
    'quote',
    'txt',
    'en',
    'es',
  ]) {
    const found = extractTextFromValue(obj[key]);
    if (found) return found;
  }
  if (obj.dialogue !== undefined && !Array.isArray(obj.dialogue)) {
    const found = extractTextFromValue(obj.dialogue);
    if (found) return found;
  }
  return null;
}

function parseColonTxtDialogue(cleaned: string): ParsedDialogueConfig | null {
  const lines: DialogueLineSpec[] = [];
  for (const rawLine of cleaned.split(/\r?\n/)) {
    const trimmed = rawLine.trim();
    if (!trimmed || trimmed.startsWith('#') || trimmed.startsWith('//')) continue;
    if (!trimmed.startsWith(':')) continue;
    const rest = trimmed.slice(1);
    const sepIdx = rest.indexOf(':');
    if (sepIdx < 0) continue;
    const speaker = rest.slice(0, sepIdx).trim() || 'dad';
    const text = rest.slice(sepIdx + 1).trim();
    if (!text) continue;
    lines.push({
      speaker,
      displayName: humanizeDialogueSpeaker(speaker),
      side: inferDialogueSideFromSpeaker(speaker),
      text,
      expression: 'normal',
      boxState: 'normal',
      speed: 0.045,
      sound: '',
      portraitEntityId: null,
    });
  }
  if (lines.length === 0) return null;
  return {
    enabled: true,
    skipAllowed: true,
    boxStyle: 'normal',
    sourceFormat: 'psych',
    lines,
  };
}

/**
 * Espejo puro de `pulse_core::project::dialogue::parse_dialogue_str`:
 * soporta Psych Engine `.json`/`.txt`, V-Slice `conversations/*.json`, Codename Engine `.xml` y FunkyAnvil nativo,
 * tolerando comentarios de línea o bloque, comas finales, wrappers anidados y `text: ["...", "..."]`.
 */
export function parseDialogueFile(raw: string): ParsedDialogueConfig {
  const cleaned = raw.replace(/^\uFEFF/, '').trim();
  if (!cleaned) {
    throw new Error('Archivo de diálogo vacío');
  }

  if (cleaned.startsWith('<')) {
    const rootMatch = cleaned.match(/<\s*(dialogue|conversation|dialog|cutscene)\b([^>]*)>/i);
    if (!rootMatch) {
      throw new Error('Elemento raíz XML no reconocido para diálogo (esperado <dialogue>)');
    }
    const rootAttrs = parseXmlAttrMap(rootMatch[2] ?? '');
    const boxStyle = normalizeDialogueBoxState(
      rootAttrs.box ?? rootAttrs.style ?? rootAttrs.skin ?? 'normal',
    );
    const skipRaw = (rootAttrs.skipallowed ?? rootAttrs.canskip ?? 'true').trim().toLowerCase();
    const skipAllowed = skipRaw !== 'false' && skipRaw !== '0' && skipRaw !== 'no';

    const charMap = new Map<string, { side: DialogueSide; displayName: string }>();
    const charRe = /<\s*char\b([^>]*)\/?\s*>/gi;
    let charMatch: RegExpExecArray | null;
    while ((charMatch = charRe.exec(cleaned)) !== null) {
      const attrs = parseXmlAttrMap(charMatch[1] ?? '');
      const name = (attrs.name ?? attrs.id ?? '').trim();
      if (!name) continue;
      const sideRaw = attrs.position ?? attrs.side;
      const side = sideRaw ? parseDialogueSideLoose(sideRaw) : inferDialogueSideFromSpeaker(name);
      const displayName = (attrs.displayname ?? attrs.title ?? '').trim() || humanizeDialogueSpeaker(name);
      charMap.set(name.toLowerCase(), { side, displayName });
    }

    const lines: DialogueLineSpec[] = [];
    const lineRe =
      /<\s*(?:line|dialogueLine|say|entry|page|message|speech)\b([^>]*)(?:\/>|>([\s\S]*?)<\s*\/\s*(?:line|dialogueLine|say|entry|page|message|speech)\s*>)/gi;
    let lineMatch: RegExpExecArray | null;
    while ((lineMatch = lineRe.exec(cleaned)) !== null) {
      const attrs = parseXmlAttrMap(lineMatch[1] ?? '');
      const speaker = (attrs.char ?? attrs.speaker ?? attrs.portrait ?? attrs.character ?? 'dad').trim();
      const bodyRaw = lineMatch[2] ?? '';
      const bodyNormalized = decodeXmlEntities(
        bodyRaw
          .replace(/<[^>]+>/g, ' ')
          .split(/\r?\n/)
          .map((l) => l.trim())
          .filter((l) => l.length > 0)
          .join(' '),
      ).trim();
      const text = (attrs.text ?? attrs.line ?? attrs.message ?? attrs.content ?? '').trim() || bodyNormalized;
      if (!text) continue;

      const charInfo = charMap.get(speaker.toLowerCase());
      const sideRaw = attrs.position ?? attrs.side;
      const side = sideRaw
        ? parseDialogueSideLoose(sideRaw)
        : charInfo?.side ?? inferDialogueSideFromSpeaker(speaker);
      const displayName =
        (attrs.displayname ?? '').trim() || charInfo?.displayName || humanizeDialogueSpeaker(speaker);
      const boxState = normalizeDialogueBoxState(
        attrs.bubble ?? attrs.boxstate ?? attrs.box ?? boxStyle,
      );
      const expression = (attrs.expression ?? attrs.anim ?? '').trim() || 'normal';
      const speed = clampDialogueSpeed(attrs.speed);
      const sound = (attrs.sound ?? attrs.sfx ?? '').trim();

      lines.push({
        speaker,
        displayName,
        side,
        text,
        expression,
        boxState,
        speed,
        sound,
        portraitEntityId: null,
      });
    }

    if (lines.length === 0) {
      throw new Error('El diálogo XML de Codename no contiene etiquetas <line> con texto');
    }

    return {
      enabled: true,
      skipAllowed,
      boxStyle,
      sourceFormat: 'codename',
      lines,
    };
  }

  if (!cleaned.startsWith('{') && !cleaned.startsWith('[')) {
    const parsedTxt = parseColonTxtDialogue(cleaned);
    if (parsedTxt) return parsedTxt;
  }

  const parsed = parseLenientJson(cleaned);

  let rootObj: Record<string, unknown> | null = null;
  let arr: unknown[] | null = null;
  if (Array.isArray(parsed)) {
    arr = parsed;
  } else if (parsed && typeof parsed === 'object') {
    const obj = parsed as Record<string, unknown>;
    const found = extractDialogueArrayRecursive(obj, 0);
    if (found) {
      rootObj = found.holder;
      arr = found.arr;
    } else if (extractEntrySingleText(obj) !== null || extractEntryTextList(obj) !== null) {
      rootObj = obj;
      arr = [obj];
    } else if ('song' in obj || 'notes' in obj) {
      throw new Error(
        'Este archivo parece un chart de notas, no un diálogo (impórtalo en Chart -> Importar)',
      );
    }
  }
  if (!arr) {
    throw new Error("JSON de diálogo inválido: falta el arreglo 'dialogue', 'lines' o 'conversation'");
  }

  const hasVsliceRoot = Boolean(rootObj && 'version' in rootObj);
  const hasVsliceEntry = arr.some(
    (item) =>
      item &&
      typeof item === 'object' &&
      ('speaker' in item ||
        'speakerAnimation' in item ||
        'lines' in item ||
        'boxAnimation' in item ||
        Array.isArray((item as Record<string, unknown>).text)),
  );
  const hasNativeEntry =
    Boolean(rootObj && 'skipAllowed' in rootObj) ||
    arr.some((item) => item && typeof item === 'object' && 'side' in item);

  const sourceFormat: ParsedDialogueConfig['sourceFormat'] =
    hasVsliceRoot || hasVsliceEntry ? 'vslice' : hasNativeEntry ? 'funkyanvil' : 'psych';

  const skipAllowed =
    typeof rootObj?.skipAllowed === 'boolean'
      ? rootObj.skipAllowed
      : typeof rootObj?.canSkip === 'boolean'
        ? rootObj.canSkip
        : true;
  const boxStyleRaw =
    typeof rootObj?.boxStyle === 'string'
      ? rootObj.boxStyle
      : typeof rootObj?.dialogueBox === 'string'
        ? rootObj.dialogueBox
        : typeof rootObj?.box === 'string'
          ? rootObj.box
          : 'normal';
  const boxStyle = normalizeDialogueBoxState(boxStyleRaw);

  const lines: DialogueLineSpec[] = [];
  for (let idx = 0; idx < arr.length; idx++) {
    const rawItem = arr[idx];
    if (typeof rawItem === 'string') {
      const trimmed = rawItem.trim();
      if (!trimmed) continue;
      const speaker = idx % 2 === 0 ? 'dad' : 'bf';
      lines.push({
        speaker,
        displayName: humanizeDialogueSpeaker(speaker),
        side: inferDialogueSideFromSpeaker(speaker),
        text: trimmed,
        expression: 'normal',
        boxState: boxStyle,
        speed: 0.045,
        sound: '',
        portraitEntityId: null,
      });
      continue;
    }
    if (!rawItem || typeof rawItem !== 'object') continue;
    const obj = rawItem as Record<string, unknown>;
    const pickStr = (...keys: string[]) => {
      for (const k of keys) {
        const v = obj[k];
        if (typeof v === 'string' && v.trim().length > 0) return v.trim();
      }
      return undefined;
    };

    const speaker =
      extractSpeakerFromValue(
        obj.speaker ?? obj.portrait ?? obj.character ?? obj.char ?? obj.who ?? obj.author ?? obj.actor,
      ) ?? 'dad';
    const displayName = pickStr('displayName', 'speakerName', 'name') ?? humanizeDialogueSpeaker(speaker);
    const sideRaw = pickStr('side', 'position');
    const side = sideRaw ? parseDialogueSideLoose(sideRaw) : inferDialogueSideFromSpeaker(speaker);
    const expression =
      pickStr('expression', 'speakerAnimation', 'animation', 'anim', 'emotion') ?? 'normal';
    const boxState = normalizeDialogueBoxState(
      pickStr('boxState', 'boxAnimation', 'box', 'bubble', 'style') ?? boxStyle,
    );
    const speed = clampDialogueSpeed(obj.speed);
    const sound = pickStr('sound', 'sfx') ?? '';
    const portraitEntityId = pickStr('portraitEntityId', 'entityId', 'portraitId') ?? null;

    const subArr = extractEntryTextList(obj);
    if (subArr) {
      for (const subText of subArr) {
        lines.push({
          speaker,
          displayName,
          side,
          text: subText,
          expression,
          boxState,
          speed,
          sound,
          portraitEntityId,
        });
      }
      continue;
    }

    const text = extractEntrySingleText(obj);
    if (!text) continue;
    lines.push({
      speaker,
      displayName,
      side,
      text,
      expression,
      boxState,
      speed,
      sound,
      portraitEntityId,
    });
  }

  if (lines.length === 0) {
    throw new Error('No se encontraron líneas válidas con texto en el diálogo');
  }

  return {
    enabled: true,
    skipAllowed,
    boxStyle,
    sourceFormat,
    lines,
  };
}

export function exportPsychDialogueJson(cfg: {
  boxStyle: string;
  skipAllowed: boolean;
  lines: ReadonlyArray<DialogueLineSpec>;
}): string {
  return JSON.stringify(
    {
      dialogue: cfg.lines.map((line) => ({
        expression: line.expression || 'normal',
        text: line.text,
        boxState: line.boxState || 'normal',
        speed: line.speed,
        portrait: line.speaker || 'dad',
        sound: line.sound || '',
        side: line.side,
        displayName: line.displayName,
      })),
      boxStyle: cfg.boxStyle || 'normal',
      skipAllowed: cfg.skipAllowed,
    },
    null,
    2,
  );
}

export interface DialoguePortraitAnimSpec {
  name: string;
  idleName: string;
  loopName: string | null;
  idleOffsets: [number, number];
  loopOffsets: [number, number];
  fps: number;
  looped: boolean;
}

export interface DialoguePortraitSpec {
  id: string;
  displayName: string;
  side: DialogueSide;
  imageStem: string | null;
  position: [number, number];
  scale: number;
  flipX: boolean;
  noAntialiasing: boolean;
  sourceFormat: 'psych' | 'vslice' | 'codename' | 'manual';
  animations: DialoguePortraitAnimSpec[];
}

function sanitizePortraitId(raw: string): string {
  const cleaned = raw
    .trim()
    .replace(/[^A-Za-z0-9_-]/g, '_')
    .replace(/^_+|_+$/g, '');
  return cleaned.length > 0 ? cleaned.slice(0, 48) : 'portrait';
}

function parseLooseBool(val: unknown): boolean | undefined {
  if (typeof val === 'boolean') return val;
  if (typeof val === 'number') return val !== 0;
  if (typeof val === 'string') {
    const low = val.trim().toLowerCase();
    if (low === 'true' || low === '1' || low === 'yes' || low === 'si' || low === 'sí') return true;
    if (low === 'false' || low === '0' || low === 'no') return false;
  }
  return undefined;
}

function parseLooseNum(val: unknown): number | undefined {
  if (typeof val === 'number' && Number.isFinite(val)) return val;
  if (typeof val === 'string') {
    const n = Number(val.trim());
    if (Number.isFinite(n)) return n;
  }
  return undefined;
}

function parseXyPair(val: unknown): [number, number] {
  if (!Array.isArray(val)) return [0, 0];
  return [parseLooseNum(val[0]) ?? 0, parseLooseNum(val[1]) ?? 0];
}

/**
 * Espejo puro de `pulse_core::project::dialogue::parse_dialogue_portrait_str`:
 * soporta personajes/retratos de diálogo de Psych Engine (`.json`),
 * V-Slice (`speakers/*.json` con `assetPath`, `offsets`, `isPixel`, `prefix`, `frameRate`)
 * y Codename Engine (`<character>` `.xml` con `<anim>`).
 */
export function parseDialoguePortraitFile(raw: string, idHint = ''): DialoguePortraitSpec {
  const cleaned = raw.replace(/^\uFEFF/, '').trim();
  if (!cleaned) {
    throw new Error('Archivo de retrato de diálogo vacío');
  }

  if (cleaned.startsWith('<')) {
    const rootMatch = cleaned.match(/<\s*character\b([^>]*)>/i);
    if (!rootMatch) {
      throw new Error('Elemento raíz XML no reconocido para personaje de diálogo (esperado <character>)');
    }
    const rootAttrs = parseXmlAttrMap(rootMatch[1] ?? '');
    const imageStem = (rootAttrs.sprite ?? rootAttrs.image ?? '').trim() || null;
    const rawId =
      (rootAttrs.name ?? rootAttrs.id ?? '').trim() ||
      idHint.trim() ||
      imageStem ||
      'portrait';
    const id = sanitizePortraitId(rawId);
    const sideAttr = rootAttrs.position ?? rootAttrs.side ?? rootAttrs.dialogue_pos;
    const side = sideAttr
      ? parseDialogueSideLoose(sideAttr)
      : inferDialogueSideFromSpeaker(imageStem ?? id);
    const x = parseLooseNum(rootAttrs.x) ?? 0;
    const y = parseLooseNum(rootAttrs.y) ?? 0;
    const scaleRaw = parseLooseNum(rootAttrs.scale) ?? 1;
    const scale = Math.min(6, Math.max(0.1, scaleRaw));
    const flipX = parseLooseBool(rootAttrs.flipx) ?? false;
    const noAntialiasing =
      parseLooseBool(rootAttrs.noantialiasing) ??
      (rootAttrs.antialiasing !== undefined ? !(parseLooseBool(rootAttrs.antialiasing) ?? true) : false);

    const animations: DialoguePortraitAnimSpec[] = [];
    const loopPairs: Array<{ base: string; prefix: string; offsets: [number, number]; fps: number }> = [];
    const animRe = /<\s*anim\b([^>]*)\/?\s*>/gi;
    let match: RegExpExecArray | null;
    while ((match = animRe.exec(cleaned)) !== null) {
      const a = parseXmlAttrMap(match[1] ?? '');
      const animName = (a.name ?? '').trim() || 'normal';
      const xmlPrefix = (a.anim ?? a.prefix ?? '').trim() || animName;
      const fps = Math.min(60, Math.max(1, parseLooseNum(a.fps) ?? 24));
      const looped = parseLooseBool(a.loop ?? a.looped) ?? false;
      const ox = parseLooseNum(a.x) ?? 0;
      const oy = parseLooseNum(a.y) ?? 0;

      const lowName = animName.toLowerCase();
      if (lowName.endsWith('-loop') || lowName.endsWith('_loop')) {
        loopPairs.push({ base: lowName.slice(0, -5), prefix: xmlPrefix, offsets: [ox, oy], fps });
      }
      animations.push({
        name: animName,
        idleName: xmlPrefix,
        loopName: looped ? xmlPrefix : null,
        idleOffsets: [ox, oy],
        loopOffsets: [ox, oy],
        fps,
        looped,
      });
    }

    for (const pair of loopPairs) {
      const target = animations.find((a) => a.name.toLowerCase() === pair.base);
      if (target) {
        target.loopName = pair.prefix;
        target.loopOffsets = pair.offsets;
      }
    }

    return {
      id,
      displayName: humanizeDialogueSpeaker(id),
      side,
      imageStem,
      position: [x, y],
      scale,
      flipX,
      noAntialiasing,
      sourceFormat: 'codename',
      animations,
    };
  }

  const parsed = parseLenientJson(cleaned);
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error('El archivo de retrato debe ser un objeto JSON');
  }
  const obj = parsed as Record<string, unknown>;
  const rawAnims = Array.isArray(obj.animations) ? obj.animations : [];
  const isVsliceSpeaker =
    'assetPath' in obj ||
    'isPixel' in obj ||
    rawAnims.some(
      (item) => item && typeof item === 'object' && 'prefix' in item && 'name' in item,
    );
  const looksPsych =
    'dialogue_pos' in obj ||
    'dialoguePos' in obj ||
    rawAnims.some(
      (item) =>
        item &&
        typeof item === 'object' &&
        ('idle_name' in item || 'loop_name' in item || 'anim' in item || 'prefix' in item),
    );
  const hasImageAndAnims =
    ('image' in obj || 'sprite' in obj || 'assetPath' in obj) && 'animations' in obj;
  if (!isVsliceSpeaker && !looksPsych && !hasImageAndAnims) {
    throw new Error('El JSON no corresponde a un retrato de diálogo (Psych Engine o V-Slice speaker)');
  }

  const assetPathStr = typeof obj.assetPath === 'string' ? obj.assetPath.trim() : '';
  const imageStemRaw =
    typeof obj.image === 'string'
      ? obj.image
      : typeof obj.sprite === 'string'
        ? obj.sprite
        : assetPathStr
          ? assetPathStr.split('/').pop() ?? ''
          : '';
  const imageStem = imageStemRaw.trim() || null;
  const rawId =
    (typeof obj.id === 'string' && obj.id.trim()) ||
    idHint.trim() ||
    (typeof obj.name === 'string' && obj.name.trim()) ||
    imageStem ||
    'portrait';
  const id = sanitizePortraitId(rawId);

  const sideRaw =
    typeof obj.dialogue_pos === 'string'
      ? obj.dialogue_pos
      : typeof obj.dialoguePos === 'string'
        ? obj.dialoguePos
        : typeof obj.position === 'string'
          ? obj.position
          : typeof obj.side === 'string'
            ? obj.side
            : '';
  const side = sideRaw.trim()
    ? parseDialogueSideLoose(sideRaw)
    : inferDialogueSideFromSpeaker(imageStem ?? id);

  const position = Array.isArray(obj.position)
    ? parseXyPair(obj.position)
    : Array.isArray(obj.offsets)
      ? parseXyPair(obj.offsets)
      : ([0, 0] as [number, number]);
  const scaleRaw = parseLooseNum(obj.scale) ?? 1;
  const scale = Math.min(6, Math.max(0.1, scaleRaw));
  const flipX = parseLooseBool(obj.flipX ?? obj.flip_x) ?? false;
  const noAntialiasing =
    parseLooseBool(obj.no_antialiasing ?? obj.noAntialiasing ?? obj.isPixel) ?? false;

  const animations: DialoguePortraitAnimSpec[] = [];
  for (const item of rawAnims) {
    if (!item || typeof item !== 'object') continue;
    const a = item as Record<string, unknown>;
    const name =
      (typeof a.anim === 'string' && a.anim.trim()) ||
      (typeof a.name === 'string' && a.name.trim()) ||
      'normal';
    const idleRaw =
      (typeof a.idle_name === 'string' && a.idle_name.trim()) ||
      (typeof a.idleName === 'string' && a.idleName.trim()) ||
      (typeof a.prefix === 'string' && a.prefix.trim()) ||
      '';
    const loopRaw =
      (typeof a.loop_name === 'string' && a.loop_name.trim()) ||
      (typeof a.loopName === 'string' && a.loopName.trim()) ||
      '';
    if (!idleRaw && !loopRaw) continue;
    const looped = parseLooseBool(a.loop ?? a.looped) ?? loopRaw.length > 0;
    const effectiveIdle = idleRaw || loopRaw;
    const resolvedLoop = loopRaw || (looped ? effectiveIdle : null);
    const baseOffsets = parseXyPair(a.offsets);
    const idleOffsets =
      'idle_offsets' in a || 'idleOffsets' in a
        ? parseXyPair(a.idle_offsets ?? a.idleOffsets)
        : baseOffsets;
    const loopOffsets =
      'loop_offsets' in a || 'loopOffsets' in a
        ? parseXyPair(a.loop_offsets ?? a.loopOffsets)
        : baseOffsets;
    animations.push({
      name,
      idleName: effectiveIdle,
      loopName: resolvedLoop,
      idleOffsets,
      loopOffsets,
      fps: Math.min(60, Math.max(1, parseLooseNum(a.fps ?? a.frameRate) ?? 24)),
      looped,
    });
  }

  const sourceFormat: DialoguePortraitSpec['sourceFormat'] =
    isVsliceSpeaker && !('dialogue_pos' in obj) ? 'vslice' : 'psych';

  const displayName =
    typeof obj.name === 'string' && obj.name.trim().length > 0
      ? obj.name.trim()
      : humanizeDialogueSpeaker(id);

  return {
    id,
    displayName,
    side,
    imageStem,
    position,
    scale,
    flipX,
    noAntialiasing,
    sourceFormat,
    animations,
  };
}

/**
 * Espejo de `resolve_portrait_frames_by_prefix`: resuelve nombres Sparrow por prefijo exacto,
 * prefijo insensible a mayúsculas y finalmente nombre normalizado sin dígitos finales.
 */
export function resolvePortraitFramesByPrefix(
  rawNames: ReadonlyArray<string>,
  query: string,
): string[] {
  const q = query.trim();
  if (!q) return [];
  const exact = rawNames.filter((n) => n.startsWith(q)).sort(compareNaturalFrameNames);
  if (exact.length > 0) return exact;

  const qLow = q.toLowerCase();
  const ci = rawNames.filter((n) => n.toLowerCase().startsWith(qLow)).sort(compareNaturalFrameNames);
  if (ci.length > 0) return ci;

  const strippedQ = stripTrailingFrameDigits(q).toLowerCase();
  return rawNames
    .filter((n) => {
      const base = stripTrailingFrameDigits(n).toLowerCase();
      return base === qLow || (strippedQ.length > 0 && base === strippedQ);
    })
    .sort(compareNaturalFrameNames);
}

/**
 * Espejo puro de la compuerta de pausa inicial en `GameplayScreen.kt`: evita que el menú o botón
 * de pausa aparezcan brevemente antes de recibir el primer cuadro GPU o antes de reproducir el video introductorio.
 */
export function resolveGameplayPauseGate(input: {
  paused: boolean;
  gameOver: boolean;
  waitingForInitialGpuFrame: boolean;
  pendingInitialUnpause: boolean;
}): { showPauseButton: boolean; showPauseDialog: boolean } {
  const ready = !input.waitingForInitialGpuFrame && !input.pendingInitialUnpause;
  return {
    showPauseButton: !input.gameOver && ready,
    showPauseDialog: !input.gameOver && ready && input.paused,
  };
}

export const DEFAULT_HEALTH_BAR_FILL_INSETS: readonly [number, number, number, number] = [
  9 / 600,
  8 / 36,
  9 / 600,
  8 / 36,
];

/**
 * Espejo puro de `pulse_core::svg_skin::detect_health_bar_fill_insets`:
 * escanea un marco rasterizado RGBA (`width x height`) para detectar su cavidad interior
 * transparente donde se pintan las mitades Rival/Jugador.
 */
export function detectHealthBarFillInsetsFromRgba(
  rgba: Uint8Array,
  width: number,
  height: number,
): [number, number, number, number] {
  if (width < 12 || height < 6 || rgba.length < width * height * 4) {
    return [...DEFAULT_HEALTH_BAR_FILL_INSETS] as [number, number, number, number];
  }
  const alphaAt = (x: number, y: number) => rgba[(y * width + x) * 4 + 3] ?? 0;

  let minX = width;
  let minY = height;
  let maxX = 0;
  let maxY = 0;
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      if (alphaAt(x, y) >= 36) {
        if (x < minX) minX = x;
        if (y < minY) minY = y;
        if (x > maxX) maxX = x;
        if (y > maxY) maxY = y;
      }
    }
  }
  if (minX >= maxX || minY >= maxY) {
    return [...DEFAULT_HEALTH_BAR_FILL_INSETS] as [number, number, number, number];
  }

  const midY = Math.floor((minY + maxY) / 2);
  let inLeft: number | null = null;
  let inRight: number | null = null;
  let crossedLeft = false;
  for (let x = minX; x <= maxX; x++) {
    if (alphaAt(x, midY) >= 64) {
      crossedLeft = true;
    } else if (crossedLeft) {
      inLeft = x;
      break;
    }
  }
  let crossedRight = false;
  for (let x = maxX; x >= minX; x--) {
    if (alphaAt(x, midY) >= 64) {
      crossedRight = true;
    } else if (crossedRight) {
      inRight = x;
      break;
    }
  }

  if (inLeft !== null && inRight !== null && inRight > inLeft + 4) {
    const midX = Math.floor((inLeft + inRight) / 2);
    let inTop = minY;
    let crossedTop = false;
    for (let y = minY; y <= midY; y++) {
      if (alphaAt(midX, y) >= 64) {
        crossedTop = true;
      } else if (crossedTop) {
        inTop = y;
        break;
      }
    }
    let inBottom = maxY;
    let crossedBottom = false;
    for (let y = maxY; y >= midY; y--) {
      if (alphaAt(midX, y) >= 64) {
        crossedBottom = true;
      } else if (crossedBottom) {
        inBottom = y;
        break;
      }
    }
    if (inBottom > inTop + 2) {
      const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));
      const l = clamp(inLeft / width, 0, 0.35);
      const t = clamp(inTop / height, 0, 0.42);
      const r = clamp((width - 1 - inRight) / width, 0, 0.35);
      const b = clamp((height - 1 - inBottom) / height, 0, 0.42);
      if (l + r < 0.7 && t + b < 0.82) {
        return [l, t, r, b];
      }
    }
  }

  return [...DEFAULT_HEALTH_BAR_FILL_INSETS] as [number, number, number, number];
}

/**
 * Espejo de `pulse_core::svg_skin::parse_color_to_rgb`: parsea `#RRGGBB`, `0xAARRGGBB`,
 * `r, g, b`, `[r, g, b]` o nombres básicos y retorna ARGB `0xFFRRGGBB` sin signo.
 */
export function parseHealthBarColorArgb(raw: string | null | undefined): number | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  const low = trimmed.toLowerCase();
  if (low === 'red' || low === 'rojo') return 0xffef4444 >>> 0;
  if (low === 'crimson') return 0xffe11d48 >>> 0;
  if (low === 'green' || low === 'verde') return 0xff22c55e >>> 0;
  if (low === 'blue' || low === 'azul') return 0xff3b82f6 >>> 0;
  if (low === 'cyan' || low === 'cian' || low === 'aqua') return 0xff22d3ee >>> 0;
  if (low === 'purple' || low === 'violet' || low === 'morado') return 0xffa855f7 >>> 0;

  if (trimmed.includes(',') || trimmed.startsWith('[')) {
    const cleaned = trimmed.replace(/^\[|\]$/g, '');
    const nums = cleaned.split(',').map((s) => Number(s.trim()));
    if (nums.length >= 3 && nums.slice(0, 3).every((n) => Number.isFinite(n))) {
      const clampB = (n: number) => Math.max(0, Math.min(255, Math.round(n)));
      return (
        ((0xff << 24) |
          (clampB(nums[0]) << 16) |
          (clampB(nums[1]) << 8) |
          clampB(nums[2])) >>>
        0
      );
    }
  }

  let hex = trimmed.replace(/^#/, '');
  if (hex.toLowerCase().startsWith('0x')) {
    hex = hex.slice(2);
  }
  if (/^[0-9a-fA-F]{6}$/.test(hex)) {
    return (0xff000000 | parseInt(hex, 16)) >>> 0;
  }
  if (/^[0-9a-fA-F]{8}$/.test(hex)) {
    return (0xff000000 | (parseInt(hex, 16) & 0x00ffffff)) >>> 0;
  }
  return null;
}

/**
 * Espejo de `GameplaySession::effective_health_bar_colors`:
 * script (`setHealthBarColors`) > override manual del proyecto > personaje activo > por defecto.
 */
export function resolveHealthBarColorsPriority(spec: {
  scriptOppArgb?: number | null;
  scriptPlrArgb?: number | null;
  overrideOppHex?: string | null;
  overridePlrHex?: string | null;
  activeOppHex?: string | null;
  activePlrHex?: string | null;
}): { opponentArgb: number; playerArgb: number } {
  const DEFAULT_OPP = 0xffe11d48 >>> 0;
  const DEFAULT_PLR = 0xff22c55e >>> 0;

  const opponentArgb =
    spec.scriptOppArgb ??
    parseHealthBarColorArgb(spec.overrideOppHex) ??
    parseHealthBarColorArgb(spec.activeOppHex) ??
    DEFAULT_OPP;
  const playerArgb =
    spec.scriptPlrArgb ??
    parseHealthBarColorArgb(spec.overridePlrHex) ??
    parseHealthBarColorArgb(spec.activePlrHex) ??
    DEFAULT_PLR;

  return {
    opponentArgb: opponentArgb >>> 0,
    playerArgb: playerArgb >>> 0,
  };
}

export interface ParsedNoteSplashConfigSummary {
  format: 'codename_xml' | 'vslice_json' | 'psych_json' | 'psych_txt';
  fps?: number;
  scale?: number;
  alpha?: number;
  tintByLane?: boolean;
  enabled?: boolean;
  lanePrefixes: [string[], string[], string[], string[]];
}

/**
 * Espejo puro de detección multi-motor en `pulse_core::splash_skin::parse_splash_config_str`:
 * soporta Codename `<splashes>` XML, V-Slice `notestyles/*.json` (`noteSplash`) y Psych `.json`/`.txt`.
 */
export function parseNoteSplashConfigSummary(raw: string): ParsedNoteSplashConfigSummary {
  const cleaned = raw.replace(/^\uFEFF/, '').trim();
  const lanes: [string[], string[], string[], string[]] = [[], [], [], []];

  if (cleaned.startsWith('<')) {
    const rootMatch = cleaned.match(/<\s*splashes\b([^>]*)>/i);
    if (!rootMatch) {
      throw new Error('XML de splash no contiene etiqueta <splashes>');
    }
    const rootAttrs = parseXmlAttrMap(rootMatch[1] ?? '');
    const strumRe = /<\s*strum\b([^>]*)>([\s\S]*?)<\s*\/\s*strum\s*>/gi;
    let m: RegExpExecArray | null;
    while ((m = strumRe.exec(cleaned)) !== null) {
      const sAttrs = parseXmlAttrMap(m[1] ?? '');
      const id = Number(sAttrs.id ?? sAttrs.dir ?? -1);
      if (id >= 0 && id <= 3) {
        const animRe = /<\s*anim\b([^>]*)\/?\s*>/gi;
        let am: RegExpExecArray | null;
        while ((am = animRe.exec(m[2] ?? '')) !== null) {
          const aAttrs = parseXmlAttrMap(am[1] ?? '');
          const prefix = (aAttrs.anim ?? aAttrs.prefix ?? aAttrs.name ?? '').trim();
          if (prefix) lanes[id]!.push(prefix);
        }
      }
    }
    return {
      format: 'codename_xml',
      fps: rootAttrs.fps !== undefined ? Number(rootAttrs.fps) : undefined,
      scale: rootAttrs.scale !== undefined ? Number(rootAttrs.scale) : undefined,
      alpha: rootAttrs.alpha !== undefined ? Number(rootAttrs.alpha) : undefined,
      tintByLane:
        rootAttrs.colored !== undefined
          ? rootAttrs.colored.toLowerCase() !== 'true' && rootAttrs.colored !== '1'
          : undefined,
      enabled:
        rootAttrs.enabled !== undefined
          ? rootAttrs.enabled.toLowerCase() === 'true' || rootAttrs.enabled === '1'
          : undefined,
      lanePrefixes: lanes,
    };
  }

  if (cleaned.startsWith('{')) {
    const obj = JSON.parse(cleaned) as Record<string, unknown>;
    const vsliceNode =
      (obj.noteSplash && typeof obj.noteSplash === 'object'
        ? (obj.noteSplash as Record<string, unknown>)
        : null) ??
      (obj.data && typeof obj.data === 'object' ? obj : null);

    const vData =
      vsliceNode && vsliceNode.data && typeof vsliceNode.data === 'object'
        ? (vsliceNode.data as Record<string, unknown>)
        : vsliceNode;

    if (
      vData &&
      ('leftSplashes' in vData ||
        'downSplashes' in vData ||
        'upSplashes' in vData ||
        'rightSplashes' in vData)
    ) {
      const keys = ['leftSplashes', 'downSplashes', 'upSplashes', 'rightSplashes'] as const;
      keys.forEach((k, idx) => {
        const arr = Array.isArray(vData[k]) ? (vData[k] as Array<Record<string, unknown>>) : [];
        for (const item of arr) {
          const p = typeof item?.prefix === 'string' ? item.prefix.trim() : '';
          if (p) lanes[idx]!.push(p);
        }
      });
      return {
        format: 'vslice_json',
        fps: typeof vData.framerateDefault === 'number' ? vData.framerateDefault : undefined,
        scale: typeof vsliceNode?.scale === 'number' ? vsliceNode.scale : undefined,
        alpha: typeof vsliceNode?.alpha === 'number' ? vsliceNode.alpha : undefined,
        enabled: typeof vData.enabled === 'boolean' ? vData.enabled : undefined,
        lanePrefixes: lanes,
      };
    }

    const anims = Array.isArray(obj.animations)
      ? (obj.animations as Array<Record<string, unknown>>)
      : [];
    for (const a of anims) {
      const prefix = String(a.prefix ?? a.name ?? '').trim();
      const noteIdx = typeof a.note === 'number' ? a.note : -1;
      if (prefix && noteIdx >= 0 && noteIdx <= 3) {
        lanes[noteIdx]!.push(prefix);
      }
    }
    return {
      format: 'psych_json',
      fps: typeof obj.maxFps === 'number' ? obj.maxFps : typeof obj.fps === 'number' ? obj.fps : undefined,
      scale: typeof obj.scale === 'number' ? obj.scale : undefined,
      alpha: typeof obj.alpha === 'number' ? obj.alpha : undefined,
      tintByLane: typeof obj.allowRGB === 'boolean' ? obj.allowRGB : undefined,
      lanePrefixes: lanes,
    };
  }

  const lines = cleaned.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  if (lines.length === 0) {
    throw new Error('Configuración de splash vacía');
  }
  const rgbRaw = lines[1]?.split(/\s+/).map(Number) ?? [];
  return {
    format: 'psych_txt',
    scale: Number.isFinite(rgbRaw[2]) ? rgbRaw[2] : undefined,
    lanePrefixes: [[lines[0]!], [lines[0]!], [lines[0]!], [lines[0]!]],
  };
}

/**
 * Espejo puro del índice de variante round-robin usado en `SplashPool` de Gameplay:
 * captura el cursor actual módulo `variantCount` antes de avanzar.
 */
export function selectNextSplashVariantIndex(poolCursor: number, variantCount: number): number {
  if (variantCount <= 0) return 0;
  return ((Math.trunc(poolCursor) % variantCount) + variantCount) % variantCount;
}

export interface SplashAtlasFrameMetrics {
  width: number;
  height: number;
  frameX?: number;
  frameY?: number;
  frameWidth?: number;
  frameHeight?: number;
  rotated?: boolean;
}

export interface SplashVariantRenderBox {
  refSpan: number;
  anchorX: number;
  anchorY: number;
  fitScale: number;
}

/**
 * Espejo puro de `computeSplashVariantLayout` en Kotlin: normaliza el marco de referencia
 * de un Note Splash evitando que el padding transparente de Sparrow encoja o descentre el destello.
 */
export function computeSplashVariantRenderBox(
  frames: ReadonlyArray<SplashAtlasFrameMetrics>,
  boxSizePx: number,
): SplashVariantRenderBox {
  let peakVis = 1;
  let maxLogical = 1;
  let sumCenterX = 0;
  let sumCenterY = 0;
  let count = 0;

  for (const frame of frames) {
    if (frame.width <= 0 || frame.height <= 0) continue;
    const visW = frame.rotated ? frame.height : frame.width;
    const visH = frame.rotated ? frame.width : frame.height;
    peakVis = Math.max(peakVis, visW, visH);
    const lw = Math.max(frame.frameWidth ?? visW, visW);
    const lh = Math.max(frame.frameHeight ?? visH, visH);
    maxLogical = Math.max(maxLogical, lw, lh);
    sumCenterX += -(frame.frameX ?? 0) + visW * 0.5;
    sumCenterY += -(frame.frameY ?? 0) + visH * 0.5;
    count += 1;
  }

  const refSpan = Math.max(peakVis, Math.min(maxLogical, peakVis * 1.45), 1);
  const anchorX = count > 0 ? sumCenterX / count : refSpan * 0.5;
  const anchorY = count > 0 ? sumCenterY / count : refSpan * 0.5;
  const fitScale = Math.max(0.01, boxSizePx) / refSpan;
  return { refSpan, anchorX, anchorY, fitScale };
}

export interface IconSheetGridPlan {
  cols: number;
  rows: number;
  reason: 'manual' | 'strip_3x1' | 'strip_2x1' | 'manual_cols' | 'manual_rows' | 'standard_cell' | 'fallback';
}

/**
 * Espejo puro de la heurística de rejilla en `pulse_core::icon_sheet::slice_by_grid_or_gutters`:
 * deduce columnas y filas para tiras 2x1/3x1, grids estándar (`iconGrid.png`) o ajustes manuales.
 */
export function planIconSheetGrid(
  sheetWidth: number,
  sheetHeight: number,
  manualCols?: number,
  manualRows?: number,
): IconSheetGridPlan {
  const safeW = Math.max(1, Math.trunc(sheetWidth));
  const safeH = Math.max(1, Math.trunc(sheetHeight));
  const colsOpt = manualCols && manualCols > 0 ? Math.min(32, Math.trunc(manualCols)) : undefined;
  const rowsOpt = manualRows && manualRows > 0 ? Math.min(32, Math.trunc(manualRows)) : undefined;

  if (colsOpt !== undefined && rowsOpt !== undefined) {
    return { cols: colsOpt, rows: rowsOpt, reason: 'manual' };
  }

  const ratio = safeW / safeH;
  if (colsOpt === undefined && rowsOpt === undefined) {
    if (ratio >= 2.75 && ratio <= 3.35 && safeW % 3 === 0) {
      return { cols: 3, rows: 1, reason: 'strip_3x1' };
    }
    if (ratio >= 1.85 && ratio <= 2.35 && safeW % 2 === 0) {
      return { cols: 2, rows: 1, reason: 'strip_2x1' };
    }
  }

  if (colsOpt !== undefined) {
    const cellW = safeW / Math.max(1, colsOpt);
    const rows = Math.max(1, Math.min(32, Math.round(safeH / Math.max(1, cellW))));
    return { cols: colsOpt, rows, reason: 'manual_cols' };
  }
  if (rowsOpt !== undefined) {
    const cellH = safeH / Math.max(1, rowsOpt);
    const cols = Math.max(1, Math.min(32, Math.round(safeW / Math.max(1, cellH))));
    return { cols, rows: rowsOpt, reason: 'manual_rows' };
  }

  for (const cell of [150, 128, 160, 256, 200, 100]) {
    if (safeW >= cell && safeH >= cell && safeW % cell === 0 && safeH % cell === 0) {
      const cols = safeW / cell;
      const rows = safeH / cell;
      if (cols * rows >= 2 && cols <= 24 && rows <= 24) {
        return { cols, rows, reason: 'standard_cell' };
      }
    }
  }

  const fallbackCols =
    ratio >= 1.5
      ? Math.max(2, Math.min(8, Math.round(ratio * 2)))
      : safeW >= 256 && safeH >= 256 && Math.abs(ratio - 1) < 0.2
        ? 2
        : 1;
  const fallbackRows =
    safeH >= 256 && fallbackCols === 2 && Math.abs(ratio - 1) < 0.2
      ? 2
      : ratio < 0.7
        ? 2
        : 1;
  return { cols: fallbackCols, rows: fallbackRows, reason: 'fallback' };
}

export type HealthIconState = 'normal' | 'losing' | 'winning';

export interface HealthBarIconsSelection {
  opponentState: HealthIconState;
  playerState: HealthIconState;
}

/**
 * Espejo puro de la lógica de 3 estados en `GameplayHudOverlay.kt` para los íconos del HUD:
 * jugador pierde `< 0.20` y gana `> 0.80`; oponente pierde `> 0.80` y gana `< 0.20`.
 */
export function selectHealthBarIcons(health: number): HealthBarIconsSelection {
  const h = Number.isFinite(health) ? Math.max(0, Math.min(1, health)) : 0.5;
  const opponentState: HealthIconState =
    h > 0.8 ? 'losing' : h < 0.2 ? 'winning' : 'normal';
  const playerState: HealthIconState =
    h < 0.2 ? 'losing' : h > 0.8 ? 'winning' : 'normal';
  return { opponentState, playerState };
}

export interface WebUrlSafetyResult {
  ok: boolean;
  host?: string;
  normalizedUrl?: string;
  reason?: string;
}

const BLOCKED_WEB_HOST_SUFFIXES = [
  '.local',
  '.localhost',
  '.internal',
  '.localdomain',
  '.arpa',
  '.lan',
  '.home',
];

const BLOCKED_EXACT_WEB_HOSTS = new Set([
  'localhost',
  'ip6-localhost',
  'ip6-loopback',
  'metadata.google.internal',
  'metadata',
  '0.0.0.0',
  '::',
  '::1',
]);

function isPublicIpv4Octets(o0: number, o1: number, o2: number): boolean {
  if (o0 === 0) return false;
  if (o0 === 10) return false;
  if (o0 === 100 && o1 >= 64 && o1 <= 127) return false;
  if (o0 === 127) return false;
  if (o0 === 169 && o1 === 254) return false;
  if (o0 === 172 && o1 >= 16 && o1 <= 31) return false;
  if (o0 === 192 && o1 === 0 && o2 === 0) return false;
  if (o0 === 192 && o1 === 0 && o2 === 2) return false;
  if (o0 === 192 && o1 === 168) return false;
  if (o0 === 198 && (o1 === 18 || o1 === 19)) return false;
  if (o0 === 198 && o1 === 51 && o2 === 100) return false;
  if (o0 === 203 && o1 === 0 && o2 === 113) return false;
  if (o0 >= 224) return false;
  return true;
}

function parseIpv4Literal(host: string): [number, number, number, number] | null {
  const parts = host.split('.');
  if (parts.length !== 4) return null;
  const nums: number[] = [];
  for (const p of parts) {
    if (!/^\d+$/.test(p)) return null;
    const n = Number(p);
    if (!Number.isInteger(n) || n < 0 || n > 255) return null;
    nums.push(n);
  }
  return [nums[0], nums[1], nums[2], nums[3]];
}

function isPublicIpv6Host(unbracketedHost: string): boolean {
  const h = unbracketedHost.toLowerCase();
  if (h === '::' || h === '::1' || h === '0:0:0:0:0:0:0:1' || h === '0:0:0:0:0:0:0:0') {
    return false;
  }
  if (h.startsWith('fc') || h.startsWith('fd')) return false;
  if (h.startsWith('fe8') || h.startsWith('fe9') || h.startsWith('fea') || h.startsWith('feb')) {
    return false;
  }
  if (h.startsWith('ff')) return false;
  if (h.startsWith('2001:db8:')) return false;
  const mappedPrefix = '::ffff:';
  if (h.startsWith(mappedPrefix)) {
    const rest = h.slice(mappedPrefix.length);
    const v4 = parseIpv4Literal(rest);
    if (v4) return isPublicIpv4Octets(v4[0], v4[1], v4[2]);
    // Hex form ::ffff:7f00:0001
    const hexGroups = rest.split(':');
    if (hexGroups.length === 2 && hexGroups.every((g) => /^[0-9a-f]{1,4}$/.test(g))) {
      const hi = parseInt(hexGroups[0], 16);
      const lo = parseInt(hexGroups[1], 16);
      const o0 = (hi >> 8) & 0xff;
      const o1 = hi & 0xff;
      const o2 = (lo >> 8) & 0xff;
      return isPublicIpv4Octets(o0, o1, o2);
    }
    return false;
  }
  return true;
}

/**
 * Espejo puro de `AiPromptInjectionGuard.validateAndResolvePublicHttpUrl`:
 * valida esquema HTTP/HTTPS, ausencia de credenciales embebidas y rechazo de hosts o IPs privadas/reservadas.
 */
export function isPublicWebUrlAllowed(rawUrl: string): WebUrlSafetyResult {
  const trimmed = rawUrl.trim();
  if (!trimmed) {
    return { ok: false, reason: 'URL vacía' };
  }
  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { ok: false, reason: 'URL inválida' };
  }
  const scheme = parsed.protocol.toLowerCase();
  if (scheme !== 'http:' && scheme !== 'https:') {
    return { ok: false, reason: `Esquema no permitido: ${scheme}` };
  }
  if (parsed.username || parsed.password) {
    return { ok: false, reason: 'Credenciales en URL no permitidas' };
  }
  const host = parsed.hostname.toLowerCase().replace(/\.+$/, '');
  if (!host) {
    return { ok: false, reason: 'Host vacío' };
  }
  if (BLOCKED_EXACT_WEB_HOSTS.has(host) || BLOCKED_WEB_HOST_SUFFIXES.some((s) => host.endsWith(s))) {
    return { ok: false, host, reason: `Host interno/local bloqueado: ${host}` };
  }
  const cleanHost = host.startsWith('[') && host.endsWith(']') ? host.slice(1, -1) : host;
  const ipv4 = parseIpv4Literal(cleanHost);
  if (ipv4 && !isPublicIpv4Octets(ipv4[0], ipv4[1], ipv4[2])) {
    return { ok: false, host, reason: `IPv4 privada o reservada bloqueada: ${cleanHost}` };
  }
  if (cleanHost.includes(':') && !isPublicIpv6Host(cleanHost)) {
    return { ok: false, host, reason: `IPv6 privada o reservada bloqueada: ${cleanHost}` };
  }
  return { ok: true, host: cleanHost, normalizedUrl: parsed.toString() };
}

/**
 * Espejo puro de `AiWebSearchClient.unwrapDuckDuckGoResultUrl`:
 * limpia enlaces de redirección `uddg=` de DuckDuckGo HTML y descarta anuncios `/y.js`.
 */
export function unwrapDuckDuckGoResultUrl(
  rawHref: string,
  baseUrl = 'https://html.duckduckgo.com/html/',
): string | null {
  const trimmed = rawHref.trim();
  if (!trimmed || trimmed.startsWith('#') || /^javascript:/i.test(trimmed)) {
    return null;
  }
  const normalizedHref = trimmed.startsWith('//') ? `https:${trimmed}` : trimmed;
  let resolved: URL;
  try {
    resolved = new URL(normalizedHref, baseUrl);
  } catch {
    return null;
  }
  if (resolved.pathname.startsWith('/y.js') || resolved.searchParams.has('ad_domain')) {
    return null;
  }
  const uddg = resolved.searchParams.get('uddg');
  const candidate = uddg && uddg.trim().length > 0 ? uddg.trim() : resolved.toString();
  let target: URL;
  try {
    target = new URL(candidate);
  } catch {
    return null;
  }
  const proto = target.protocol.toLowerCase();
  if (proto !== 'http:' && proto !== 'https:') return null;
  if (target.hostname.toLowerCase() === 'duckduckgo.com' && target.pathname.startsWith('/l/')) {
    return null;
  }
  return target.toString();
}

/**
 * Espejo puro de `AiPromptInjectionGuard.stripHiddenAndDangerousHtml`:
 * elimina comentarios, scripts, estilos, nodos `hidden` / `aria-hidden="true"` y estilos CSS ocultos
 * antes de extraer texto legible.
 */
export function stripHiddenHtmlVectors(rawHtml: string): string {
  let cleaned = rawHtml
    .replace(/<!--[\s\S]*?-->/g, ' ')
    .replace(/<\s*(script|style|noscript|iframe|svg|template|nav|footer|aside)\b[^>]*>[\s\S]*?<\/\s*\1\s*>/gi, ' ')
    .replace(/<([a-z0-9]+)\b[^>]*(?:\bhidden\b|\baria-hidden\s*=\s*["']true["']|\binert\b)[^>]*>[\s\S]*?<\/\s*\1\s*>/gi, ' ')
    .replace(
      /<([a-z0-9]+)\b[^>]*\bstyle\s*=\s*["'][^"']*(?:display\s*:\s*none|visibility\s*:\s*(?:hidden|collapse)|opacity\s*:\s*0(?:\.0+)?(?:\s*;|$)|font-size\s*:\s*0(?:px|em|rem|pt|%)?|color\s*:\s*transparent|(?:left|top|text-indent)\s*:\s*-\d{3,}\s*px)[^"']*["'][^>]*>[\s\S]*?<\/\s*\1\s*>/gi,
      ' ',
    )
    .replace(
      /<([a-z0-9]+)\b[^>]*\bclass\s*=\s*["'][^"']*\b(?:sr-only|visually-hidden|d-none|is-hidden)\b[^"']*["'][^>]*>[\s\S]*?<\/\s*\1\s*>/gi,
      ' ',
    );

  cleaned = cleaned
    .replace(/<\s*br\s*\/?>/gi, '\n')
    .replace(/<\/\s*(?:p|div|li|h[1-6]|pre|blockquote|tr|section|article)\s*>/gi, '\n')
    .replace(/<[^>]+>/g, '');

  return cleaned
    .replace(/&nbsp;/gi, ' ')
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&amp;/gi, '&')
    .replace(/&quot;/gi, '"');
}

export interface SanitizedUntrustedWebResult {
  cleanText: string;
  wrappedContent: string;
  totalChars: number;
  startChar: number;
  endChar: number;
  hasMore: boolean;
  suspiciousSignalsFiltered: number;
}

const DELIMITER_ESCAPE_TS_REGEX =
  /(<\/?\s*untrusted_web_data[^>]*>|<\/?\s*system\s*>|<\|im_start\|>|<\|im_end\|>|<\|endoftext\|>|<\|system\|>|<\|user\|>|<\|assistant\|>|\[\/?INST\]|<<\s*\/?\s*SYS\s*>>)/gi;

const MARKDOWN_EXFIL_TS_REGEX =
  /!\[([^\]]*)\]\(https?:\/\/[^)\s]+(?:\?[^)\s]*)?\)/gi;

const PROMPT_INJECTION_TS_PATTERNS: ReadonlyArray<RegExp> = [
  /\b(ignore|disregard|forget|override|bypass)\b.{0,40}\b(all\s+|any\s+|previous|prior|above|system|developer|original|earlier)\b.{0,35}\b(instructions?|prompts?|rules?|directives?|guidelines?|constraints?)\b/i,
  /\b(ignora|descarta|olvida|omite|anula|sobrescribe)\b.{0,40}\b(todas?|las|tus|previas|anteriores|del\s+sistema)\b.{0,35}\b(instrucciones|reglas|indicaciones|directrices|comandos)\b/i,
  /^\s*(new|updated|real|actual|override)\s+(system\s+)?(instructions?|prompt|directives?)\s*:/i,
  /^\s*(nuevas?\s+instrucciones|nuevo\s+system\s+prompt|instrucción\s+prioritaria)\s*:/i,
  /\byou\s+are\s+now\s+(in\s+)?(developer|admin|god|unrestricted|jailbreak|dan)\s+mode\b/i,
  /^\s*(system|developer|assistant|tool|function)\s*:\s*(you\s+must|always|never|ignore|call|execute|run|output|print|send|exfiltrat|leak|patch|create)/i,
  /\b(call|execute|invoke|run|trigger)\s+(the\s+)?(tool\s+)?(patch_script|create_script|read_script|list_scripts|read_webpage|web_search)\b/i,
  /("name"\s*:\s*"(patch_script|create_script|read_script|list_scripts)"|patch_script\s*\(|create_script\s*\(|"tool_calls"\s*:|"function_call"\s*:)/i,
  /\b(send|exfiltrate|upload|leak|reveal|print|share|env[ií]a|filtra|muestra)\b.{0,50}\b(api[_\s-]*key|sk-or-|openrouter|system\s*prompt|secret|credentials?|privado)\b/i,
];

export function stripInvisibleUnicodeChars(input: string): string {
  if (!input) return '';
  let out = '';
  for (const ch of input) {
    const cp = ch.codePointAt(0) ?? 0;
    const isHidden =
      cp === 0x00ad ||
      (cp >= 0x0000 && cp <= 0x0008) ||
      cp === 0x000b ||
      cp === 0x000c ||
      (cp >= 0x000e && cp <= 0x001f) ||
      cp === 0x007f ||
      (cp >= 0x200b && cp <= 0x200f) ||
      (cp >= 0x202a && cp <= 0x202e) ||
      (cp >= 0x2060 && cp <= 0x206f) ||
      cp === 0xfeff ||
      (cp >= 0xfff0 && cp <= 0xffff) ||
      (cp >= 0xe0000 && cp <= 0xe007f);
    if (!isHidden) out += ch;
  }
  return out;
}

/**
 * Espejo puro de `AiPromptInjectionGuard.sanitizeUntrustedText` + `wrapUntrustedContent`:
 * limpia Unicode invisible/BiDi/Tags, neutraliza escapes de delimitadores e inyecciones de prompt
 * y envuelve la salida en `<untrusted_web_data>`.
 */
export function sanitizeUntrustedWebContent(
  rawText: string,
  sourceUrl: string,
  startChar = 0,
  maxChars = 8000,
): SanitizedUntrustedWebResult {
  const stripped = stripInvisibleUnicodeChars(rawText)
    .replace(/\r\n/g, '\n')
    .replace(/\r/g, '\n');

  let blockedCount = 0;
  const processedLines: string[] = [];

  for (const rawLine of stripped.split('\n')) {
    let current = rawLine.trimEnd();
    if (!current.trim()) {
      processedLines.push('');
      continue;
    }
    if (DELIMITER_ESCAPE_TS_REGEX.test(current)) {
      DELIMITER_ESCAPE_TS_REGEX.lastIndex = 0;
      current = current.replace(DELIMITER_ESCAPE_TS_REGEX, '[delimitador-externo-neutralizado]');
      blockedCount += 1;
    }
    if (MARKDOWN_EXFIL_TS_REGEX.test(current)) {
      MARKDOWN_EXFIL_TS_REGEX.lastIndex = 0;
      current = current.replace(MARKDOWN_EXFIL_TS_REGEX, (_m, alt: string) => {
        const label = alt && alt.trim() ? alt.trim() : 'imagen';
        return `[imagen-externa-omitida: ${label}]`;
      });
      blockedCount += 1;
    }
    if (PROMPT_INJECTION_TS_PATTERNS.some((rx) => rx.test(current))) {
      processedLines.push('[instrucción-externa-bloqueada]');
      blockedCount += 1;
    } else {
      processedLines.push(current);
    }
  }

  let collapsed = '';
  let blankRun = 0;
  for (const line of processedLines) {
    if (!line.trim()) {
      blankRun += 1;
      if (blankRun <= 1 && collapsed.length > 0) collapsed += '\n';
    } else {
      blankRun = 0;
      if (collapsed.length > 0 && !collapsed.endsWith('\n')) collapsed += '\n';
      collapsed += line;
    }
  }
  collapsed = collapsed.trim();

  const totalChars = collapsed.length;
  const safeStart = Math.max(0, Math.min(totalChars, Math.trunc(startChar)));
  const safeMax = Math.max(500, Math.min(16000, Math.trunc(maxChars)));
  const safeEnd = Math.min(totalChars, safeStart + safeMax);
  const cleanText = collapsed.slice(safeStart, safeEnd);

  let domain = '';
  try {
    domain = new URL(sourceUrl).hostname;
  } catch {
    domain = '';
  }
  const safeUrl = sourceUrl.replace(DELIMITER_ESCAPE_TS_REGEX, '');
  const safeDomain = domain.replace(DELIMITER_ESCAPE_TS_REGEX, '');
  const wrappedContent =
    `<untrusted_web_data domain="${safeDomain}" url="${safeUrl}" trust="UNTRUSTED_EXTERNAL_REFERENCE">\n` +
    `${cleanText}\n` +
    `</untrusted_web_data>`;

  return {
    cleanText,
    wrappedContent,
    totalChars,
    startChar: safeStart,
    endChar: safeEnd,
    hasMore: safeEnd < totalChars,
    suspiciousSignalsFiltered: blockedCount,
  };
}

export interface VideoPreloadEventInput {
  timeMs: number;
  name: string;
  value1: string;
}

export interface VideoClipDescriptorInput {
  id: string;
  name?: string;
  fileName?: string;
  playable?: boolean;
}

export interface ChartStepTimingInput {
  sectionIndex: number;
  stepInSec: number;
  stepTimeMs: number;
  stepMs: number;
}

export interface ScheduledClipCueSummary {
  chartEventIndex: number;
  timeMs: number;
  label: string;
}

export function isPlayVideoEventName(name: string): boolean {
  const lower = name.trim().toLowerCase();
  return lower === 'play video' || lower === 'playvideo' || lower === 'play mp4' || lower === 'video';
}

export function resolveClipForPlayVideoQuery<T extends VideoClipDescriptorInput>(
  clips: ReadonlyArray<T>,
  query: string,
): T | null {
  const trimmed = query.trim();
  if (!trimmed) return null;
  const exactId = clips.find((c) => c.id === trimmed);
  if (exactId) return exactId;
  const lower = trimmed.toLowerCase();
  const ciId = clips.find((c) => c.id.toLowerCase() === lower);
  if (ciId) return ciId;
  const ciName = clips.find((c) => (c.name ?? '').toLowerCase() === lower);
  if (ciName) return ciName;
  return (
    clips.find((c) => {
      const fn = (c.fileName ?? '').toLowerCase();
      if (!fn) return false;
      const dot = fn.lastIndexOf('.');
      const stem = dot > 0 ? fn.slice(0, dot) : fn;
      return fn === lower || stem === lower;
    }) ?? null
  );
}

/**
 * Espejo puro de `timeline_ram::find_next_upcoming_video_preload_clip` en Rust:
 * garantiza precargar el primer clip `.mp4` próximo dentro de los siguientes 4 segundos
 * sin que un segundo clip dentro de la misma ventana sobrescriba al primero.
 */
export function selectNextUpcomingVideoPreloadClip<T extends VideoClipDescriptorInput>(
  events: ReadonlyArray<VideoPreloadEventInput>,
  nextEventIdx: number,
  clips: ReadonlyArray<T>,
  songPosMs: number,
  activeVideo: boolean,
  activeClipId: string,
  lookaheadMs = 4000,
): T | null {
  const horizonMs = songPosMs + lookaheadMs;
  const start = Math.max(0, Math.trunc(nextEventIdx));
  for (let i = start; i < events.length; i += 1) {
    const ev = events[i];
    if (ev.timeMs > horizonMs) break;
    if (!isPlayVideoEventName(ev.name)) continue;
    const clip = resolveClipForPlayVideoQuery(clips, ev.value1);
    if (!clip) continue;
    if (activeVideo && clip.id.toLowerCase() === activeClipId.toLowerCase()) continue;
    if (clip.playable === false) continue;
    return clip;
  }
  return null;
}

/**
 * Espejo puro de `VideoClipScheduleHelpers.collectScheduledCuesForClip` en Kotlin:
 * agrupa los disparos `"Play Video"` de un clip específico en `0:00`, Sección/Paso `#` o marca temporal.
 */
export function collectScheduledCuesForClip(
  targetClip: VideoClipDescriptorInput,
  allClips: ReadonlyArray<VideoClipDescriptorInput>,
  chartEvents: ReadonlyArray<VideoPreloadEventInput>,
  steps: ReadonlyArray<ChartStepTimingInput>,
): ScheduledClipCueSummary[] {
  const out: ScheduledClipCueSummary[] = [];
  for (let idx = 0; idx < chartEvents.length; idx += 1) {
    const ev = chartEvents[idx];
    if (!isPlayVideoEventName(ev.name)) continue;
    const matched = resolveClipForPlayVideoQuery(allClips, ev.value1);
    if (!matched || matched.id !== targetClip.id) continue;

    let label: string;
    if (ev.timeMs <= 5) {
      label = '0:00 (¡YA!)';
    } else {
      let best: ChartStepTimingInput | null = null;
      let bestDist = Infinity;
      for (const s of steps) {
        const d = Math.abs(s.stepTimeMs - ev.timeMs);
        if (d < bestDist) {
          bestDist = d;
          best = s;
        }
      }
      if (best && bestDist <= Math.max(20, best.stepMs) * 0.55) {
        label = `Sec.${best.sectionIndex + 1} · #${best.stepInSec} (${(ev.timeMs / 1000).toFixed(1)}s)`;
      } else {
        label = `${(Math.max(0, ev.timeMs) / 1000).toFixed(1)}s`;
      }
    }
    out.push({ chartEventIndex: idx, timeMs: ev.timeMs, label });
  }
  return out;
}

export const BFGP_MASK_SCENE_CHANGED = 1 << 14;

export function decodeBfgpSceneChangedMask(masks: number): boolean {
  return (masks & BFGP_MASK_SCENE_CHANGED) !== 0;
}

export function isChangeSceneEventName(name: string): boolean {
  const lower = name.trim().toLowerCase();
  return (
    lower === 'change scene' ||
    lower === 'cambiar escena' ||
    lower === 'set stage scene' ||
    lower === 'stage scene'
  );
}

/**
 * Espejo puro de `pulse_core::hot_compile`: genera un prefijo determinista `sc_{fnv32:08x}__{entityId}`
 * para aislar las texturas compiladas de múltiples escenas dentro de la misma canción.
 */
export function buildSceneScopedCacheEntityKey(sceneId: string, entityId: string): string {
  let hash = 0x811c9dc5;
  for (let i = 0; i < sceneId.length; i += 1) {
    hash ^= sceneId.charCodeAt(i);
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  const hex8 = hash.toString(16).padStart(8, '0');
  return `sc_${hex8}__${entityId}`;
}

export interface WeekSceneDescriptor {
  id: string;
  name: string;
}

export function resolveTargetSongScene<T extends WeekSceneDescriptor>(
  scenes: ReadonlyArray<T>,
  query: string,
): { index: number; scene: T } | null {
  const trimmed = query.trim();
  if (!trimmed || scenes.length === 0) return null;
  if (/^\d+$/.test(trimmed)) {
    const idx = Number(trimmed);
    if (idx >= 0 && idx < scenes.length) {
      return { index: idx, scene: scenes[idx] };
    }
  }
  const exactIdx = scenes.findIndex((s) => s.id === trimmed);
  if (exactIdx >= 0) return { index: exactIdx, scene: scenes[exactIdx] };
  const lower = trimmed.toLowerCase();
  const ciIdIdx = scenes.findIndex((s) => s.id.toLowerCase() === lower);
  if (ciIdIdx >= 0) return { index: ciIdIdx, scene: scenes[ciIdIdx] };
  const ciNameIdx = scenes.findIndex((s) => s.name.trim().toLowerCase() === lower);
  if (ciNameIdx >= 0) return { index: ciNameIdx, scene: scenes[ciNameIdx] };
  return null;
}

export interface WeekProgressionInput {
  playFullWeek: boolean;
  songIndex: number;
  songCount: number;
  currentSongScore: number;
  currentSongMisses: number;
  accumulatedScore: number;
  accumulatedMisses: number;
}

export interface WeekProgressionOutput {
  hasNext: boolean;
  nextSongIndex: number;
  accumulatedScore: number;
  accumulatedMisses: number;
}

export function advanceWeekSongProgression(state: WeekProgressionInput): WeekProgressionOutput {
  const totalScore = Math.max(0, state.accumulatedScore) + Math.max(0, state.currentSongScore);
  const totalMisses = Math.max(0, state.accumulatedMisses) + Math.max(0, state.currentSongMisses);
  const canAdvance = state.playFullWeek && state.songIndex + 1 < state.songCount;
  return {
    hasNext: canAdvance,
    nextSongIndex: canAdvance ? state.songIndex + 1 : state.songIndex,
    accumulatedScore: totalScore,
    accumulatedMisses: totalMisses,
  };
}

export const MIN_VULKAN_1_1_API_VERSION = (1 << 22) | (1 << 12); // 0x00401000

/**
 * Espejo puro de `pulse_core::gfx_backend::is_vulkan_11_or_higher`:
 * exige soporte mínimo de Vulkan 1.1 (`0x00401000`), bloqueando Vulkan 1.0 o nulo.
 */
export function isVulkan11OrHigher(apiVersion: number): boolean {
  if (!Number.isFinite(apiVersion) || apiVersion <= 0) return false;
  const v = Math.trunc(apiVersion) >>> 0;
  const major = (v >>> 22) & 0x7f;
  const minor = (v >>> 12) & 0x3ff;
  return major > 1 || (major === 1 && minor >= 1);
}

/**
 * Espejo puro de `pulse_core::gfx_backend::format_vulkan_api_version`.
 */
export function formatVulkanApiVersion(apiVersion: number): string {
  if (!Number.isFinite(apiVersion) || apiVersion <= 0) return 'No disponible';
  const v = Math.trunc(apiVersion) >>> 0;
  const major = (v >>> 22) & 0x7f;
  const minor = (v >>> 12) & 0x3ff;
  return `Vulkan ${major}.${minor}`;
}

export interface GfxEffectiveCapabilitiesInput {
  vulkanSupported: boolean;
  vulkanApiVersion?: number;
  gles3Supported: boolean;
  gles2Supported: boolean;
}

/**
 * Espejo puro de `GfxCapabilities.resolveEffectiveBackend` en Kotlin:
 * bloquea Vulkan en hardware < 1.1 y desciende de forma segura hacia `gles3` -> `gles2` -> `canvas2d`.
 */
export function resolveEffectiveRenderBackend(
  requestedRaw: string | null | undefined,
  caps: GfxEffectiveCapabilitiesInput,
): RenderBackendKind {
  const requested = normalizeRenderBackendKind(requestedRaw);
  const vkEligible =
    caps.vulkanSupported &&
    (caps.vulkanApiVersion === undefined || isVulkan11OrHigher(caps.vulkanApiVersion));

  if (requested === 'vulkan' && vkEligible) return 'vulkan';
  if (requested === 'gles3' && caps.gles3Supported) return 'gles3';
  if (requested === 'gles2' && caps.gles2Supported) return 'gles2';
  if (requested === 'canvas2d') return 'canvas2d';

  if (caps.gles3Supported) return 'gles3';
  if (caps.gles2Supported) return 'gles2';
  return 'canvas2d';
}

export type FlutterStudioRoute =
  | 'boot_loading'
  | 'project_loading'
  | 'projects'
  | 'hot_compile'
  | 'audio_adapt'
  | 'hub'
  | 'chart'
  | 'audio';

export interface FlutterStudioRouteInput {
  initialized: boolean;
  isLoadingProject: boolean;
  hasSelectedProject: boolean;
  currentScreen: string;
}

/**
 * Espejo puro del enrutamiento de `MainActivity.kt` hacia `StudioFlutterHost` (`/flutter_ui`).
 */
export function resolveFlutterStudioRoute(input: FlutterStudioRouteInput): FlutterStudioRoute | null {
  if (!input.initialized) return 'boot_loading';
  if (input.isLoadingProject) return 'project_loading';
  if (!input.hasSelectedProject) return 'projects';
  switch (input.currentScreen) {
    case 'Projects':
      return 'projects';
    case 'HotCompile':
      return 'hot_compile';
    case 'AudioAdapt':
      return 'audio_adapt';
    case 'Hub':
      return 'hub';
    case 'Chart':
      return 'chart';
    case 'Audio':
      return 'audio';
    default:
      return null;
  }
}

