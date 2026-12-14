/**
 * Archivo: sdk/ts/src/engine-tools.ts
 * Propósito: Herramientas reales y modulares en TypeScript para creadores de mods:
 * validación y serialización de `chart.json` (Psych, V-Slice, Codename),
 * cálculo de cuenta regresiva BPM, inspección de cabeceras `.astc`, detección
 * de JSONs de spritesheets/Animate, auto-armado de animaciones Sparrow,
 * análisis seguro de bucles en scripts Lua/JS/TS y validación de burbujas
 * de diálogo personalizadas (`.json` y `.xml`).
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

export interface DialogueBubbleAnimSpec {
  name: string;
  prefix: string;
  loopPrefix?: string;
  fps: number;
  looped: boolean;
  offsets: [number, number];
}

export type DialogueBubbleFormat = 'psych_speech_bubble' | 'vslice_box' | 'codename_xml';

export interface DialogueBubbleDescriptor {
  sourceFormat: DialogueBubbleFormat;
  imageStem: string;
  position: [number, number];
  textOffsets: [number, number];
  scale: number;
  flipX: boolean;
  noAntialiasing: boolean;
  animations: DialogueBubbleAnimSpec[];
}

const DIRECTIONS: NoteDirection[] = ['left', 'down', 'up', 'right'];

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
  if (bytes[0] !== 0x13 || bytes[1] !== 0xab || bytes[2] !== 0xa1 || bytes[3] !== 0x5c) {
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

function readNumPair(val: unknown, fallback: [number, number]): [number, number] {
  if (Array.isArray(val) && val.length >= 2) {
    const x = asFiniteNumber(val[0]) ?? fallback[0];
    const y = asFiniteNumber(val[1]) ?? fallback[1];
    return [x, y];
  }
  if (val && typeof val === 'object') {
    const obj = val as Record<string, unknown>;
    const x = asFiniteNumber(obj.x ?? obj.X) ?? fallback[0];
    const y = asFiniteNumber(obj.y ?? obj.Y) ?? fallback[1];
    return [x, y];
  }
  return fallback;
}

function readXmlAttr(tag: string, attr: string): string | null {
  const re = new RegExp(`\\b${attr}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, 'i');
  const m = tag.match(re);
  return m ? (m[1] ?? m[2] ?? '') : null;
}

/**
 * Parsea e inspecciona configuraciones de burbujas de diálogo personalizadas
 * en formato Psych Engine (`speech_bubble.json`), V-Slice (`dialogue/boxes/*.json`)
 * y Codename Engine (`<dialoguebox>` / `<box>` XML).
 */
export function parseDialogueBubbleDescriptor(rawInput: string): DialogueBubbleDescriptor {
  const cleaned = rawInput.replace(/^\uFEFF/, '').trim();
  if (!cleaned) {
    throw new Error('El archivo de burbuja de diálogo está vacío');
  }

  if (cleaned.startsWith('<')) {
    const rootTagMatch = cleaned.match(/<(?:dialoguebox|box)\b([^>]*)>/i);
    if (!rootTagMatch) {
      throw new Error('XML de burbuja no válido: falta la etiqueta <dialoguebox> o <box>');
    }
    const attrs = rootTagMatch[1] ?? '';
    const rootTag = `<box ${attrs}>`;
    const imageStem =
      firstNonEmptyString([
        readXmlAttr(rootTag, 'sprite'),
        readXmlAttr(rootTag, 'image'),
        readXmlAttr(rootTag, 'graphic'),
      ]) ?? 'speech_bubble_talking';
    const posX = asFiniteNumber(readXmlAttr(rootTag, 'x')) ?? 0;
    const posY = asFiniteNumber(readXmlAttr(rootTag, 'y')) ?? 0;
    const scale = Math.max(0.1, asFiniteNumber(readXmlAttr(rootTag, 'scale')) ?? 1.0);
    const flipX = parseOptionalBoolFlag(readXmlAttr(rootTag, 'flipX') ?? '') ?? false;
    const antiRaw = readXmlAttr(rootTag, 'antialiasing');
    const noAntiRaw = readXmlAttr(rootTag, 'noAntialiasing') ?? readXmlAttr(rootTag, 'no_antialiasing');
    const noAntialiasing =
      noAntiRaw !== null
        ? parseOptionalBoolFlag(noAntiRaw) ?? false
        : antiRaw !== null
          ? !(parseOptionalBoolFlag(antiRaw) ?? true)
          : false;

    const textMatch = cleaned.match(/<text\b([^>]*)>/i);
    const textTag = textMatch ? `<text ${textMatch[1] ?? ''}>` : '';
    const textOffsets: [number, number] = [
      asFiniteNumber(readXmlAttr(textTag, 'x')) ?? 0,
      asFiniteNumber(readXmlAttr(textTag, 'y')) ?? 0,
    ];

    const animations: DialogueBubbleAnimSpec[] = [];
    const animRegex = /<anim\b([^>]*)\/?>/gi;
    let m: RegExpExecArray | null;
    while ((m = animRegex.exec(cleaned)) !== null) {
      const aTag = `<anim ${m[1] ?? ''}>`;
      const name = readXmlAttr(aTag, 'name')?.trim() ?? '';
      const prefix = (readXmlAttr(aTag, 'anim') ?? readXmlAttr(aTag, 'prefix') ?? '').trim();
      if (!name && !prefix) continue;
      const fps = Math.max(1, asFiniteNumber(readXmlAttr(aTag, 'fps')) ?? 24);
      const looped = parseOptionalBoolFlag(readXmlAttr(aTag, 'loop') ?? '') ?? true;
      const ox = asFiniteNumber(readXmlAttr(aTag, 'x')) ?? 0;
      const oy = asFiniteNumber(readXmlAttr(aTag, 'y')) ?? 0;
      animations.push({
        name: name || prefix,
        prefix: prefix || name,
        fps,
        looped,
        offsets: [ox, oy],
      });
    }

    return {
      sourceFormat: 'codename_xml',
      imageStem,
      position: [posX, posY],
      textOffsets,
      scale,
      flipX,
      noAntialiasing,
      animations,
    };
  }

  const root = JSON.parse(cleaned) as Record<string, unknown>;
  const isVSlice =
    typeof root.assetPath === 'string' ||
    root.textOffsets !== undefined ||
    root.isPixel !== undefined ||
    typeof root.version === 'string';

  if (isVSlice) {
    const rawPath = firstNonEmptyString([root.assetPath, root.image, root.name]) ?? 'speech_bubble';
    const imageStem = rawPath.split('/').pop() ?? rawPath;
    const position = readNumPair(root.offsets ?? root.position, [0, 0]);
    const textOffsets = readNumPair(root.textOffsets ?? root.text_offsets, [0, 0]);
    const scale = Math.max(0.1, asFiniteNumber(root.scale) ?? 1.0);
    const flipX = asBoolFlag(root.flipX) ?? false;
    const noAntialiasing = asBoolFlag(root.isPixel ?? root.no_antialiasing) ?? false;
    const rawAnims = Array.isArray(root.animations) ? root.animations : [];
    const animations: DialogueBubbleAnimSpec[] = rawAnims
      .filter((a): a is Record<string, unknown> => Boolean(a && typeof a === 'object'))
      .map((a) => ({
        name: firstNonEmptyString([a.name, a.anim]) ?? 'normal',
        prefix: firstNonEmptyString([a.prefix, a.name, a.anim]) ?? 'speech bubble',
        fps: Math.max(1, asFiniteNumber(a.frameRate ?? a.fps) ?? 24),
        looped: asBoolFlag(a.looped ?? a.loop) ?? true,
        offsets: readNumPair(a.offsets, [0, 0]),
      }));

    return {
      sourceFormat: 'vslice_box',
      imageStem,
      position,
      textOffsets,
      scale,
      flipX,
      noAntialiasing,
      animations,
    };
  }

  const imageStem =
    firstNonEmptyString([root.image, root.sprite, root.imagePath, root.name]) ?? 'speech_bubble_talking';
  const position = readNumPair(root.position ?? root.offsets, [0, 0]);
  const textOffsets = readNumPair(root.textOffsets ?? root.text_offsets, [0, 0]);
  const scale = Math.max(0.1, asFiniteNumber(root.scale) ?? 1.0);
  const flipX = asBoolFlag(root.flipX) ?? false;
  const noAntialiasing = asBoolFlag(root.no_antialiasing ?? root.noAntialiasing) ?? false;
  const rawAnims = Array.isArray(root.animations) ? root.animations : [];
  const animations: DialogueBubbleAnimSpec[] = [];

  for (const item of rawAnims) {
    if (!item || typeof item !== 'object') continue;
    const a = item as Record<string, unknown>;
    const animName = firstNonEmptyString([a.anim, a.name]) ?? 'normal';
    const openPrefix = firstNonEmptyString([a.idle_name, a.prefix, a.open_name, animName]) ?? animName;
    const loopPrefix = firstNonEmptyString([a.loop_name, openPrefix]) ?? undefined;
    const fps = Math.max(1, asFiniteNumber(a.fps ?? a.frameRate) ?? 24);
    const looped = asBoolFlag(a.loop ?? a.looped) ?? true;
    const offsets = readNumPair(a.loop_offsets ?? a.idle_offsets ?? a.offsets, [0, 0]);
    animations.push({
      name: animName,
      prefix: openPrefix,
      ...(loopPrefix && loopPrefix !== openPrefix ? { loopPrefix } : {}),
      fps,
      looped,
      offsets,
    });
  }

  return {
    sourceFormat: 'psych_speech_bubble',
    imageStem,
    position,
    textOffsets,
    scale,
    flipX,
    noAntialiasing,
    animations,
  };
}
