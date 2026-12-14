/**
 * Archivo: sdk/ts/src/engine-tools.test.ts
 * Propósito: Suite real de pruebas unitarias para el SDK TypeScript (sin
 * simulaciones falsas del motor Rust/Kotlin/Flutter): valida las definiciones
 * de tipos `.d.ts` con el compilador `tsc`, la lectura/escritura de `chart.json`,
 * formatos Sparrow/Animate, optimización segura de bucles y parsers de burbujas
 * de diálogo (`.json` / `.xml`).
 */

import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import {
  parseChartJson,
  serializeChartJson,
  computeCountdownState,
  parseAstcHeader,
  detectSpriteJsonFormat,
  computeTrimmedFramePlacement,
  autoBindSparrowPrefixes,
  validateAudioTrackCount,
  compareNaturalFrameNames,
  packPosesIntoBoundedAtlas,
  computeUniformCharacterDrawBox,
  optimizeScriptLoops,
  parseDialogueBubbleDescriptor,
} from './engine-tools.ts';

function runTscCheck(extraSnippet?: string): { ok: boolean; stderr: string } {
  const sdkDts = path.resolve(process.cwd(), 'sdk/ts/src/beatforge-sdk.d.ts');
  const sampleTs = path.resolve(process.cwd(), 'sdk/samples/note_fx.ts');
  const tscBin = path.resolve(process.cwd(), 'node_modules/.bin/tsc');

  if (!extraSnippet) {
    try {
      execFileSync(tscBin, ['--noEmit', '--ignoreConfig', sampleTs, sdkDts], {
        stdio: 'pipe',
        encoding: 'utf8',
      });
      return { ok: true, stderr: '' };
    } catch (err: unknown) {
      const e = err as { stdout?: string; stderr?: string; message?: string };
      return { ok: false, stderr: `${e.stdout ?? ''}\n${e.stderr ?? e.message ?? ''}` };
    }
  }

  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'bf-sdk-test-'));
  try {
    const tmpFile = path.join(tmpDir, 'mod_check.ts');
    fs.writeFileSync(
      tmpFile,
      `/// <reference path="${sdkDts}" />\n${extraSnippet}\n`,
      'utf8',
    );
    execFileSync(tscBin, ['--noEmit', '--ignoreConfig', '--strict', tmpFile, sdkDts], {
      stdio: 'pipe',
      encoding: 'utf8',
    });
    return { ok: true, stderr: '' };
  } catch (err: unknown) {
    const e = err as { stdout?: string; stderr?: string; message?: string };
    return { ok: false, stderr: `${e.stdout ?? ''}\n${e.stderr ?? e.message ?? ''}` };
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
}

test('SDK TypeScript: beatforge-sdk.d.ts compila limpio con note_fx.ts usando tsc', () => {
  const result = runTscCheck();
  assert.equal(result.ok, true, result.stderr);
});

test('SDK TypeScript: declara setStageScene, playVideo y detecta tipos inválidos', () => {
  const validMod = runTscCheck(`
    function onCreate(): void {
      setStageScene('fase_calle');
      setStageScene(1);
      playVideo('intro_corte', 'over_hud', true, false, false, true);
      setEntityProp('player_main', 'alpha', 0.85);
    }
  `);
  assert.equal(validMod.ok, true, validMod.stderr);

  const invalidMod = runTscCheck(`
    function onCreate(): void {
      setEntityProp('player_main', 'propiedad_inexistente', 123);
    }
  `);
  assert.equal(invalidMod.ok, false);
  assert.match(invalidMod.stderr, /TS2345|propiedad_inexistente/);
});

test('Chart JSON: ida y vuelta completo preservando secciones, eventos inline y cameraSlot', () => {
  const raw = JSON.stringify({
    song: {
      song: 'Duelo Nocturno',
      bpm: 150,
      speed: 2.3,
      needsVoices: true,
      player1: 'prota',
      player2: 'rival',
      events: [[2000, [['Change Stage Scene', 'tejado', '']]]],
      uiBlackout: {
        startBlackout: true,
        hideHud: true,
        hideArrows: false,
        revealOnSongStart: true,
        revealDelayMs: 400,
        fadeSec: 0.5,
      },
      notes: [
        {
          mustHitSection: true,
          sectionBeats: 4,
          bpm: 150,
          changeBPM: false,
          cameraSlot: 2,
          sectionNotes: [
            [1200, 0, 0],
            [1600, 6, 300],
            [2400, -1, 'Add Camera Zoom', '0.05', '0.03'],
          ],
        },
      ],
    },
  });

  const parsed = parseChartJson(raw);
  assert.equal(parsed.title, 'Duelo Nocturno');
  assert.equal(parsed.bpm, 150);
  assert.equal(parsed.notes.length, 2);
  assert.equal(parsed.notes[0].isPlayer, true);
  assert.equal(parsed.notes[1].isPlayer, false);
  assert.equal(parsed.notes[1].direction, 'up');
  assert.equal(parsed.sections[0].cameraSlot, 2);
  assert.equal(parsed.events.length, 2);
  assert.equal(parsed.introUi?.startBlackout, true);
  assert.equal(parsed.introUi?.hideHud, true);

  const reserialized = serializeChartJson(parsed);
  const reparsed = parseChartJson(reserialized);
  assert.equal(reparsed.notes.length, 2);
  assert.equal(reparsed.sections[0].cameraSlot, 2);
  assert.equal(reparsed.introUi?.revealDelayMs, 400);
});

test('Chart JSON: importa formatos V-Slice (difficulty map) y Codename (strumLines)', () => {
  const vslice = parseChartJson(
    JSON.stringify({
      songName: 'Tema VSlice',
      timeChanges: [{ t: 0, bpm: 132 }],
      scrollSpeed: { hard: 2.6, normal: 2.1 },
      notes: {
        hard: [
          { t: 500, d: 1, l: 120 },
          { t: 900, d: 7, l: 0 },
        ],
      },
    }),
  );
  assert.equal(vslice.bpm, 132);
  assert.equal(vslice.speed, 2.6);
  assert.equal(vslice.notes[0].isPlayer, true);
  assert.equal(vslice.notes[1].isPlayer, false);
  assert.equal(vslice.notes[1].direction, 'right');

  const codename = parseChartJson(
    JSON.stringify({
      bpm: 144,
      scrollSpeed: 2.4,
      strumLines: [
        { position: 'dad', type: 0, notes: [{ time: 800, id: 0, sLen: 0 }] },
        { position: 'boyfriend', type: 1, notes: [{ time: 1100, id: 3, sLen: 200 }] },
      ],
    }),
  );
  assert.equal(codename.notes.length, 2);
  assert.equal(codename.notes[0].isPlayer, false);
  assert.equal(codename.notes[1].isPlayer, true);
  assert.equal(codename.notes[1].direction, 'right');
});

test('Cuenta regresiva BPM: secuencia 2 -> 1 -> ¡YA! y cierre en songPos >= 0', () => {
  const bpm = 120; // beatMs = 500
  const s0 = computeCountdownState(-1400, bpm);
  const s1 = computeCountdownState(-900, bpm);
  const s2 = computeCountdownState(-300, bpm);
  const off = computeCountdownState(0, bpm);

  assert.equal(s0.active, true);
  assert.equal(s0.label, '2');
  assert.equal(s1.label, '1');
  assert.equal(s2.label, '¡YA!');
  assert.equal(off.active, false);
  assert.equal(off.label, '');
});

test('Cabecera ASTC: calcula payload exacto para bloques 6x6 y rechaza cabeceras inválidas', () => {
  const bytes = new Uint8Array(16);
  bytes[0] = 0x13;
  bytes[1] = 0xab;
  bytes[2] = 0xa1;
  bytes[3] = 0x5c;
  bytes[4] = 6;
  bytes[5] = 6;
  bytes[6] = 1;
  bytes[7] = 120 & 0xff; // 120x60
  bytes[10] = 60 & 0xff;
  bytes[13] = 1;

  const info = parseAstcHeader(bytes);
  assert.equal(info.width, 120);
  assert.equal(info.height, 60);
  assert.equal(info.expectedPayloadBytes, 20 * 10 * 16);
  assert.equal(info.totalExpectedBytes, 16 + 3200);

  assert.throws(() => parseAstcHeader(new Uint8Array([1, 2, 3, 4])), /truncado/);
});

test('Sparrow / TexturePacker / Animate: detecta formatos y auto-vincula direcciones', () => {
  assert.equal(detectSpriteJsonFormat(JSON.stringify({ frames: {} })), 'texture_packer_hash');
  assert.equal(detectSpriteJsonFormat(JSON.stringify({ frames: [] })), 'texture_packer_array');
  assert.equal(
    detectSpriteJsonFormat(JSON.stringify({ ATLAS: { SPRITES: [] } })),
    'animate_spritemap',
  );
  assert.equal(
    detectSpriteJsonFormat(JSON.stringify({ AN: { TL: {} } })),
    'animate_animation',
  );

  const bindings = autoBindSparrowPrefixes([
    'Rival Idle',
    'Rival Sing Left',
    'Rival Sing Down',
    'Rival Sing Up',
    'Rival Sing Right',
    'Rival Miss Left',
  ]);
  assert.equal(bindings.idle, 'Rival Idle');
  assert.equal(bindings.left, 'Rival Sing Left');
  assert.equal(bindings.missLeft, 'Rival Miss Left');

  const trimmed = computeTrimmedFramePlacement({
    width: 120,
    height: 180,
    frameX: -15,
    frameY: -10,
    frameWidth: 200,
    frameHeight: 220,
    rotated: true,
  });
  assert.equal(trimmed.visualWidth, 180);
  assert.equal(trimmed.visualHeight, 120);
  assert.equal(trimmed.offsetX, 15);
  assert.equal(trimmed.offsetY, 10);
});

test('Atlas acotado, orden natural y anclaje uniforme de personajes', () => {
  const sorted = ['idle10.png', 'idle2.png', 'idle1.png'].sort(compareNaturalFrameNames);
  assert.deepEqual(sorted, ['idle1.png', 'idle2.png', 'idle10.png']);

  const packed = packPosesIntoBoundedAtlas([
    { signature: 'idle_0', width: 900, height: 1100 },
    { signature: 'idle_0', width: 900, height: 1100 },
    { signature: 'sing_up', width: 950, height: 1250 },
  ]);
  assert.equal(packed.uniqueCount, 2);
  assert.deepEqual(packed.frameToPoseIndex, [0, 0, 1]);
  assert.ok(packed.sheetHeight <= 3840);

  const box = computeUniformCharacterDrawBox(
    { cx: 500, top: 200, w: 300, h: 400 },
    { width: 200, height: 300, frameWidth: 300, frameHeight: 400, rotated: false },
  );
  assert.equal(box.boxW, 300);
  assert.equal(box.boxH, 400);
});

test('Audio: limita pistas a máximo 3 ranuras por canción', () => {
  assert.equal(validateAudioTrackCount(['inst.ogg', 'voices.ogg', null]), 2);
  assert.throws(() => validateAudioTrackCount(['a.ogg', 'b.ogg', 'c.ogg', 'd.ogg']), /máximo 3/);
});

test('Optimizador de bucles: conserva APIs del motor (incluido setStageScene) y elimina bucles vacíos', () => {
  const luaResult = optimizeScriptLoops(
    'lua',
    `function onUpdate(dt)
      while true do
        local n = 1 + 1
      end
      for i = 1, 5000 do
        setStageScene('tejado')
      end
    end`,
  );
  assert.equal(luaResult.discardedLoops, 1);
  assert.equal(luaResult.neutralizedLoops, 1);
  assert.match(luaResult.optimizedSource, /setStageScene\('tejado'\)/);
});

test('Burbujas de diálogo (.json / .xml): valida Psych speech_bubble, V-Slice box y Codename XML', () => {
  const psych = parseDialogueBubbleDescriptor(
    JSON.stringify({
      image: 'speech_bubble',
      position: [50, 370],
      scale: 1.0,
      flipX: false,
      no_antialiasing: false,
      animations: [
        {
          anim: 'normal',
          idle_name: 'speech bubble normal',
          loop_name: 'speech bubble normal loop',
          fps: 24,
          loop: true,
          idle_offsets: [0, 0],
          loop_offsets: [-5, 10],
        },
        {
          anim: 'angry',
          idle_name: 'AHH speech bubble',
          loop_name: 'AHH speech bubble',
          fps: 24,
          loop: true,
        },
      ],
    }),
  );
  assert.equal(psych.sourceFormat, 'psych_speech_bubble');
  assert.equal(psych.imageStem, 'speech_bubble');
  assert.deepEqual(psych.position, [50, 370]);
  assert.equal(psych.animations.length, 2);
  assert.equal(psych.animations[0].loopPrefix, 'speech bubble normal loop');

  const vslice = parseDialogueBubbleDescriptor(
    JSON.stringify({
      version: '1.0.0',
      name: 'Pixel Bubble',
      assetPath: 'dialogue/boxes/pixelBubble',
      offsets: [12, 420],
      textOffsets: [48, 36],
      isPixel: true,
      scale: 6.0,
      animations: [
        { name: 'normal', prefix: 'pixel normal0', frameRate: 24, looped: true, offsets: [0, 0] },
      ],
    }),
  );
  assert.equal(vslice.sourceFormat, 'vslice_box');
  assert.equal(vslice.imageStem, 'pixelBubble');
  assert.equal(vslice.noAntialiasing, true);
  assert.equal(vslice.scale, 6.0);
  assert.deepEqual(vslice.textOffsets, [48, 36]);

  const codename = parseDialogueBubbleDescriptor(`
    <dialoguebox sprite="dialogue/speech_bubble_talking" x="40" y="390" scale="1.1" antialiasing="true">
      <text x="65" y="42" />
      <anim name="normal" anim="speech bubble normal" fps="24" loop="true" x="0" y="0" />
      <anim name="angry" anim="speech bubble loud" fps="24" loop="true" x="-10" y="-12" />
    </dialoguebox>
  `);
  assert.equal(codename.sourceFormat, 'codename_xml');
  assert.equal(codename.imageStem, 'dialogue/speech_bubble_talking');
  assert.deepEqual(codename.textOffsets, [65, 42]);
  assert.equal(codename.animations.length, 2);
  assert.equal(codename.animations[1].prefix, 'speech bubble loud');
});
