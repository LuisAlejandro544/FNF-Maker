# README_AI — Guía Operativa para Trabajar con IA en FunkyAnvil Mobile

Este documento resume cómo retomar, depurar, extender y validar **FunkyAnvil Mobile** (`v1.1.0`) usando flujos estructurados asistidos por IA directamente desde el repositorio.

---

## 1. Mapa Rápido de Contexto para Prompts

Cuando pidas cambios o mejoras a una IA sobre este proyecto, indica siempre qué capa quieres tocar:

| Capa | Ruta | Lenguaje | Qué cubre |
| :--- | :--- | :--- | :--- |
| Núcleo del motor | `engine/crates/pulse_core` | Rust | `chart.json` completo/export (`mustHitSection`, `gfSection`, `cameraSlot`, `changeBPM`, notas especiales `Hurt`/`Instakill`/`Dodge`/`Alt`/`NoAnim`, parser **`parse_chart_camera_event`** incl. **`Camera Vignette`**, `ui_blackout` Inicio→Fin hasta **600 s**), **`project/dialogue.rs`** (**diálogos opcionales pre-canción Psych/V-Slice `.json` y Codename `.xml`**), **`project/video.rs`** (**videos `.mp4` Intro/Outro/Clips, capas, pausa y skip**), Sparrow `.xml` (`page_index`) + `.json` Animate/TexturePacker (**centrado universal**, `Miss` + `Death`), `.astc` + **dithering `RGB_565` Floyd-Steinberg + cuantización `exoquant` + WebP VP8L** (`astc_loader.rs`), **`mod_descriptors.rs`** (`flip_x`/`isPlayer` fiel por rol y `offsets` V-Slice relativos al ancla), escenario modular (`stage/`: `remove_entity`/`clear_entities` + **multicámara `Cam 0..3+` + clamping + viñeta lateral**), **`project/dev_api.rs`** (**API de desarrollo `v1`/`v2` con migración segura**), **`project/countdown.rs`** (**3 pasos oficiales `2·1·¡YA!` con PNG/XML/audio**), `svg_skin.rs`, `gfx_backend.rs` (**`Gles3` por defecto**), `script_optimizer/` (incl. `playVideo`/`stopVideo`/`preloadVideo`/`isVideoPlaying`), **`atlas_repack.rs`** (`crunch`, alpha-trim, frames muertos, dedup exacta, poda segura y **paginación multi-página `_p1.._p5.webp`**), **`hot_compile` v7** (`AudioMergeFingerprint` desde 1 pista activa, `aux_textures.rs` para cuenta regresiva e íconos, registro de **`PassThrough`** en `manifest.textures`, **`Lanczos3`** por pantalla/zoom + **Plan Temporal `compute_timeline_asset_lifecycle`**), `disk_cache.rs` y **`vanilla/`** (incl. videos `.mp4`/`.m4v`/`.mov`/`.webm` en `Raw`) |
| Audio baja latencia | `engine/crates/pulse_audio` | Rust puro (`dlopen` AAudio) | Decodificación incremental **`StreamingTrackDecoder` + `StreamingStereoResampler`** (`lewton`/`hound`/`rmp3 position()+float` + `rubato::FftFixedIn`), editor en `i16` + caché binario `.bfaud` (`audio_cache.rs`) con LRU, fusión WAV (`compiled_mix.wav` **lineal sin `tanh()` en 1 pista**) + streaming SPSC lock-free de 512 KB (`streaming.rs`), salida **lineal sin `tanh()`** en `stream_source` (`mixer.rs`), **Adaptador Acústico `f32` por bloques de 8192 frames (`adaptive_master/`: `StreamingAcousticAnalyzer`, `AdaptiveDspProcessor` con Lookahead O(1) `VecDeque`, `StreamingWavTpdfWriter`, clave `bf_audio_adapt_v3` sin `pre_merged_wav`, poda `prune_audio_adapted_cache` 2 pares/96 MiB y `estimate_output_latency_and_offset` Bluetooth/AAudio)**, cuenta regresiva BPM (`2, 1, ¡YA!`) con **3 clips separados (`countdown_cues` lock-free + preview + synth fallback)** y SFX Game Over |
| Scripting Mods | `engine/crates/pulse_scripting` | Rust + Lua + TS + JS | `mlua` (Lua 5.4), `oxc` (TypeScript + `validate_js_syntax`), `rquickjs` (QuickJS-NG) con pre-compilación (`.luac`/`.js`), watchdog real (`250ms/25ms` + cuarentena), **multicámara y viñeta (`switchCamera`, `getActiveCamera`, `setCameraFollowPos`, `clearCameraFollowPos`, `setCameraClamp`, `getGfSection`, `setCameraVignette`, `tweenCameraVignette`, `clearCameraVignette`, `getCameraVignetteAlpha`)**, **video animaciones (`playVideo`, `stopVideo`, `preloadVideo`, `isVideoPlaying`)**, flashes, Game Over (`triggerGameOver`/`isGameOver`/`onGameOver`), `noteType` en hit/miss, swaps/RAM y modcharts |
| Puente JNI & Sesión | `engine/crates/pulse_android` | Rust (`jni` 0.21) | `EngineSession` modular (`auto_audio_offset_ms`, `nativeGetAAudioDeviceId`, `nativeUpgradeProjectDevApi`, `jni/video_ops.rs` + `editor_ops` incl. **`dialogue_ops.rs`**, **`video_ops.rs`**, **`remove_stage_entity`**, **`clear_stage_scene`**, **`update_stage_camera_vignette`**, **`countdown_ops.rs`**, `gfx_probe.rs`, `sprite_ops` con `page_index` y preservación de anclas, `persistence_ops` con actualización automática a `Gles3` y adopción `assets/videos/`, `gameplay_ops` con **`hot_compile_ops.rs`**, **`audio_adapt_ops.rs` + `simulation/mod.rs` (Intro/Outro `.mp4`, triggers/precarga 4000ms de clips en canción, retención previa por diálogo + suma `auto_audio_offset_ms`)**, colas **`timeline_preload_queue` / `timeline_retire_queue`**, reporte **`compiled_texture_pages` / `texture_pixel_formats` / `compiled_countdown_paths` / `compiled_icon_*_paths` / `timeline_windows` / `repacked_entity_ids`**, multicámara + viñeta lateral reactiva + clamping + `chart.json`, Game Over, Botplay/Práctica, notas X), `HOT_COMPILE_PROGRESS`, `AUDIO_ADAPT_PROGRESS` y `BFGP` v2 (`168B` + bits `8..15` `page_index` en `e_flags`, bits `9..14` incl. `vignetteOverHud`, bits `24..31` de `masks` + paquete tail de video, offsets `152..168` y `noteKindCode`) |
| Interfaz Android, Actualizador & IA | `android/app/src/main/kotlin/com/funkyanvil/mobile/` + `skills/beatforge_ai/` | Kotlin (Jetpack Compose) + OpenGL ES 3.0/2.0 | `MainActivity` (Lobby + **`ProjectLoadingScreen`** + **`AudioAdaptScreen`** con `AAudio #id` y `Sync +ms`), **`update/`** (`AppUpdateCoordinator`, `GitHubReleaseUpdateChecker`, `AppUpdatePrefsStore`), **`models/`**, **`audio/`**, **`video/`** (`GameplayVideoController`), **`gfx/`** (`GlesSurfaceHost`, `GlesShaderProgram`, `GlesTextureCache`, **`GlesVideoQuadDrawer` OES** con **GLES 3.0 -> 2.0 fallback**), **`ai/`** (`AiAssistantCoordinator`, `OpenRouterSseClient`, `AiPatchEngine`, `AiPreferencesStore`, `AiSkillsRepository`), `StudioViewModel` (`Dispatchers.IO`, `VideoEditorDelegate`, cuota `StorageManager`, `StudioBitmapLoader`), **`CodeEditorWithLineNumbers`** en `ScriptStudioScreen`, **`ScriptAiAssistantScreen`**, **`DialogueEditorDialog`**, **`VideoCutscenesDialog`**, **`CueVideoTab`**, **`DevApiDialog`**, **`ChangelogWelcomeDialog`**, **`AppUpdateDialog`**, `Audio`/`SpriteLab` (`2-1-¡YA!`), `Chart`, `StageEditor`, **`Gameplay` (`GameplayGlesRenderer` activo por defecto + `GameplayWorldRenderer` Canvas 2D + `GameplayDialogueOverlay` + `GameplayVideoOverlay` + escalado uniforme `16:9` centrado en 20:9/21:9 con `GameplayTouchOverlay` 1:1)** y popups |
| SDK y Pruebas | `sdk/` | TypeScript / SVG / Lua / JS | Contratos `.d.ts` completos (incl. `playVideo`/`stopVideo`/`preloadVideo`/`isVideoPlaying`), utilidades testeadas con `node:test` (**incluyendo video `.mp4` Vanilla/loops/`BFGP` v2**, **`isRemoteReleaseNewer` / `selectBestApkAsset` / `isAllowedGitHubReleaseUrl`**, `resolveActiveGameplayRenderBackend`, `migrateProjectDevApiVersion`, `applyScriptPartialPatch`, `buildNonImageStageSpritesContext`, `accumulateOpenRouterSseToolCalls`, **diálogos opcionales Psych/V-Slice/Codename**, `chart.json`, cámara/viñeta, countdown, `.astc`, `.json`, `BFGP` v2, UI Blackout, audio DSP/Lookahead/AAudio, `atlas_repack`, `timeline`, `RGB_565`+`exoquant`, Vanilla `.mod` y centrado universal), flechas originales |
| Compilación APK (Debug y Release) | `.github/workflows/build-apk.yml` + `build-release-apk.yml` | YAML | Debug manual (`workflow_dispatch`, 2 APKs) + Release automático al publicar Release (`on: release: [published]`, R8 + LTO/strip + 3 APKs `arm64-v8a` / `armeabi-v7a` / `universal` en Assets + `CHANGELOG.md`) |

---

## 2. Comandos de Verificación Local vs Nube

### En el entorno local (Web + SDK TypeScript)
```bash
# 1. Ejecutar pruebas unitarias del SDK TypeScript
npx --yes tsx --test sdk/ts/src/engine-tools.test.ts

# 2. Verificar compilación del cascarón web ("Hello World")
npm run build

# 3. Verificar tipos TypeScript / lint
npm run lint
```

### En GitHub Actions (Compilación Nativa Android 32 y 64 bits)
- El entorno contenedor no incluye `cargo` ni Android NDK.
- Para validar Debug en `engine/` o `android/`, dispara manualmente el workflow:
  `Actions → Compilar FunkyAnvil Mobile APK (Debug Manual) → Run workflow`.
- Para generar los **3 APKs Release optimizados** (`arm64-v8a`, `armeabi-v7a`, `universal`) y adjuntar `CHANGELOG.md`, publica un Release oficial en GitHub (dispara `.github/workflows/build-release-apk.yml`).

---

## 3. Flujo Recomendado de Prompts por Rol

1. **El Arquitecto (Planificar antes de editar)**:
   - Pide siempre identificar qué módulo Rust (`pulse_core`, `pulse_audio`, `pulse_scripting`, `pulse_android`) o pantalla Compose (`ui/screens/*`, `ui/popups/*`, `gfx/*`) debe asumir la nueva responsabilidad sin mezclar lógica de motor en Kotlin.
2. **El Constructor (Implementar completo)**:
   - Exige manejo de errores explícito (`Result<T, E>` en Rust, `ActionResult` en Kotlin), comentarios explicativos en español y verificación previa de firmas JNI entre `NativeEngineBridge.kt` y `pulse_android/src/lib.rs`.
3. **El Detective (Depurar logs de GitHub Actions)**:
   - Al analizar un error de compilación de Actions, revisa si ocurrió en `cargo ndk` (Rust 32/64 bits) o en `compileDebugKotlin` (Compose/Gradle) antes de relanzar el workflow.
4. **El Crítico y El Optimizador**:
   - Audita que no haya mutex bloqueantes en el callback AAudio (`pulse_audio/src/mixer.rs` y `streaming.rs`), ni copias RGBA duplicadas en Rust/Kotlin, ni recomposiciones 60Hz globales en `StageEditorScreen` (usa `StageLiveTransformState`), ni copias SAF/JNI pesadas en el hilo principal (`Dispatchers.IO`).
5. **El Escudo (Testing)**:
   - Añade tests puros en `pulse_core` / `pulse_audio` / `pulse_android` (`#[cfg(test)]`) y en `sdk/ts/src/engine-tools.test.ts` cada vez que cambien reglas de charts, notas especiales, Sparrow XML, audio streaming, sesiones o validadores.

---

## 4. Checklist Antes de Cerrar Cualquier Cambio

- [ ] `/src/App.tsx` sigue mostrando únicamente `Hello World`.
- [ ] No hay nombres comerciales o assets protegidos por copyright.
- [ ] Todas las dependencias nuevas son MIT / Apache-2.0 (nunca GPL/LGPL/MPL).
- [ ] Kotlin Compose no implementa fallbacks de motor; todo se resuelve vía JNI en Rust.
- [ ] `entityBitmaps` (editor) y `compiledBitmaps` (gameplay) nunca coexisten en RAM al mismo tiempo, y todo `.recycle()` de sprites retirados en gameplay usa la cola diferida de 3 frames.
- [ ] `StageLiveTransformState` mantiene el editor de escenario sin commits JNI por píxel y `BFGP` v2 mantiene sincronizado el formato `168B` entre Rust, Kotlin y `sdk/ts`.
- [ ] Se mantienen activas ambas arquitecturas: `arm64-v8a` (64 bits) y `armeabi-v7a` (32 bits).
- [ ] `.github/workflows/build-apk.yml` permanece exclusivamente en `workflow_dispatch`.
- [ ] Los tests de `sdk/ts/src/engine-tools.test.ts` y `npm run build` / `lint` pasan después del último cambio.
