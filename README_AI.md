# README_AI — Guía Operativa para Trabajar con IA en FunkyAnvil Mobile

Este documento resume cómo retomar, depurar, extender y validar **FunkyAnvil Mobile** (`v1.1.0`) usando flujos estructurados asistidos por IA directamente desde el repositorio.

---

## 1. Mapa Rápido de Contexto para Prompts

Cuando pidas cambios o mejoras a una IA sobre este proyecto, indica siempre qué capa quieres tocar:

| Capa | Ruta | Lenguaje | Qué cubre |
| :--- | :--- | :--- | :--- |
| Núcleo del motor | `engine/crates/pulse_core` | Rust | **Semanas multi-canción (`WeekSong::new_blank`) y múltiples escenas por canción (`SongStageScene`, `StageScene::blank()`)**, `chart.json` completo/export (`mustHitSection`, `gfSection`, `cameraSlot`, `changeBPM`, notas especiales `Hurt`/`Instakill`/`Dodge`/`Alt`/`NoAnim`, **`parse_chart_camera_event`** incl. `Camera Vignette`, `ui_blackout` hasta 600 s), `project/dialogue.rs` (**incl. burbujas `DialogueBubbleAsset` / `parse_dialogue_bubble_str`**), `project/video.rs`, `splash_skin.rs`, Sparrow `.xml` + `.json` Animate/TexturePacker, `.astc` + `RGB_565` + `exoquant` + WebP VP8L, `mod_descriptors.rs`, **`project/dev_api.rs` (`CURRENT_DEV_API_VERSION = 3`)**, `project/countdown.rs`, `svg_skin.rs`, `gfx_backend.rs`, `script_optimizer/` (**incl. `setStageScene`**), `atlas_repack.rs`, **`hot_compile` v10 (`MANIFEST_SCHEMA_VERSION = 10` con prefijo aislado por escena `sc_{hash:08x}__{entity_id}`)**, `disk_cache.rs` y `vanilla/` (`.mod` con canciones, escenas y burbujas de diálogo) |
| Audio baja latencia | `engine/crates/pulse_audio` | Rust puro (`dlopen` AAudio) | Decodificación incremental `StreamingTrackDecoder` + `StreamingStereoResampler` (`lewton`/`hound`/`rmp3` + `rubato::FftFixedIn`), editor `i16` + caché `.bfaud`, fusión WAV lineal + streaming SPSC 512 KB, Adaptador Acústico `f32` por bloques (`adaptive_master/`, `bf_audio_adapt_v3`, poda 2 pares/96 MiB y compensación Bluetooth/AAudio), cuenta regresiva BPM (`2, 1, ¡YA!`) y SFX Game Over |
| Scripting Mods | `engine/crates/pulse_scripting` | Rust + Lua + TS + JS | `mlua` (Lua 5.4), `oxc` (TypeScript + `validate_js_syntax`), `rquickjs` (QuickJS-NG) con pre-compilación (`.luac`/`.js`), watchdog (`250ms/25ms`), **cambio dinámico de escenario `setStageScene(target)`**, multicámara/viñeta, barra de vida en vivo, videos `.mp4`, flashes, Game Over, `noteType` y modcharts |
| Puente JNI & Sesión | `engine/crates/pulse_android` | Rust (`jni` 0.21 + `ash` 0.38) | `EngineSession` modular (`vulkan/probe.rs` exigiendo **Vulkan >= 1.1 / `0x00401000`**, `vulkan/renderer.rs` + `spirv.rs` + `jni/vulkan_ops.rs` para pipeline nativo Vulkan 1.1, `editor_ops/week_ops.rs`, `gameplay_ops` con `prepare_single_song_gameplay`, `start_week_gameplay`, `advance_week_next_song`, `switch_gameplay_scene` y señal `BFGP` v2 **bit `14` de `masks`** + `nativeGetGameplayActiveSceneJson`), `dialogue_ops.rs` (**incl. burbujas `import_dialogue_bubble_*`**), `video_ops.rs`, `script_skin_ops.rs`, `countdown_ops.rs`, `hot_compile_ops.rs`, `audio_adapt_ops.rs` |
| Módulo UI Flutter (Add-to-App) | `flutter_ui/` | Flutter `3.50.3` / Dart `3.14.3` | Interfaz progresiva embebida en Android (`StudioBridge` por `MethodChannel("com.funkyanvil.mobile/studio")` y despacho por `activeRoute`): **`BootLoadingScreen`**, **`ProjectsScreen`** (Lobby/Gestor `.mod` + insignia Vulkan 1.1+ y diálogo seguro apaisado), **`ProjectLoadingScreen`**, **`HotCompileScreen`** (**con animación de martillo golpeando yunque `ForgeHammerAnvilCanvas`**), **`AudioAdaptScreen`**, **`HubScreen`**, **`ChartScreen`** (hilo 60 Hz + **`DialogueEditorDialog` / `DialoguePortraitsDialog` / `DialogueBubbleDialog`**) y **`AudioMusicScreen`** (`WeekSongsPanel` + `SongScenesPanel` con Escenas Completas y Sub-escenas) |
| Host Android, Compose & IA | `android/app/src/main/kotlin/com/funkyanvil/mobile/` + `skills/beatforge_ai/` | Kotlin (Compose + Flutter Embedder) + Vulkan 1.1+ / GLES 3.0/2.0 | `MainActivity`, **`ui/flutter/StudioFlutterHost.kt`** (`FlutterTextureView` + `StudioFlutterAttachmentTracker` + `FlutterEngine`), **`viewmodel/editor/WeekScenesEditorDelegate.kt`**, `StageEditorScreen` (barra superior compacta de escenas + Escena Completa), `GameplayScreen` (`GameplayVulkanRenderer` + `GameplayGlesRenderer` + `GameplayScenePainter` unificado + `GameplayDialogueOverlay` con burbujas animadas + `GameplayHudOverlay` con `Siguiente Canción (X/N)`), `StudioViewModel`, `ai/`, `update/`, `gfx/` y `video/` |
| SDK y Pruebas | `sdk/` | TypeScript / SVG / Lua / JS | Contratos `.d.ts` (incl. `setStageScene`), utilidades reales (`parseDialogueBubbleDescriptor`, `chart.json`, `StageCamera`, SemVer, anti-SSRF, `BFGP` v2) y 11 tests reales `node:test` (`engine-tools.test.ts`, sin pruebas simuladas) |
| Compilación APK (Debug y Release) | `.github/workflows/build-apk.yml` + `build-release-apk.yml` | YAML | **Flutter `3.50.3`** (`flutter pub get` + `analyze` + `test`) + `cargo test` + Debug manual (`workflow_dispatch`, 2 APKs) y Release automático (`on: release: [published]`, R8 + LTO/strip + 3 APKs `arm64-v8a` / `armeabi-v7a` / `universal` + `CHANGELOG.md`) |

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

### En GitHub Actions (Compilación Nativa Flutter + Rust + Android 32 y 64 bits)
- El entorno contenedor no incluye `cargo`, `flutter` ni Android NDK.
- Para validar Debug en `flutter_ui/`, `engine/` o `android/`, dispara manualmente el workflow:
  `Actions → Compilar FunkyAnvil Mobile APK (Debug Manual) → Run workflow`.
- Para generar los **3 APKs Release optimizados** (`arm64-v8a`, `armeabi-v7a`, `universal`) y adjuntar `CHANGELOG.md`, publica un Release oficial en GitHub (dispara `.github/workflows/build-release-apk.yml`).

---

## 3. Flujo Recomendado de Prompts por Rol

1. **El Arquitecto (Planificar antes de editar)**:
   - Pide siempre identificar qué módulo Rust (`pulse_core`, `pulse_audio`, `pulse_scripting`, `pulse_android`), vista Flutter (`flutter_ui/lib/*`) o pantalla/host Compose (`android/...`) debe asumir la nueva responsabilidad sin mezclar lógica de motor en Kotlin ni Dart.
2. **El Constructor (Implementar completo)**:
   - Exige manejo de errores explícito (`Result<T, E>` en Rust, `ActionResult` en Kotlin), comentarios explicativos en español y verificación previa de firmas JNI entre `NativeEngineBridge.kt` y `pulse_android/src/jni/*` y de métodos `MethodChannel` en `StudioFlutterHost.kt` / `studio_bridge.dart`.
3. **El Detective (Depurar logs de GitHub Actions)**:
   - Al analizar un error de compilación de Actions, revisa si ocurrió en `flutter analyze`/`flutter test`, en `cargo ndk` (Rust 32/64 bits) o en `assembleDebug`/`compileDebugKotlin` (Gradle/Compose) antes de relanzar el workflow.
4. **El Crítico y El Optimizador**:
   - Audita que no haya mutex bloqueantes en el callback AAudio (`pulse_audio/src/mixer.rs` y `streaming.rs`), ni recomposiciones innecesarias en `StageEditorScreen`/`ChartScreen`, ni bloqueos del hilo principal al serializar snapshots para Flutter o cargar SAF (`Dispatchers.IO`).
5. **El Escudo (Testing)**:
   - Añade tests en `pulse_*` (`#[cfg(test)]`), `flutter_ui/test/` (`flutter test`) y `sdk/ts/src/engine-tools.test.ts` cada vez que cambien reglas de Semanas, Escenas, charts, notas, audio o protocolos binarios.

---

## 4. Checklist Antes de Cerrar Cualquier Cambio

- [ ] `/src/App.tsx` sigue mostrando únicamente `Hello World`.
- [ ] No hay nombres comerciales o assets protegidos por copyright.
- [ ] Todas las dependencias nuevas son MIT / Apache-2.0 / BSD (nunca GPL/LGPL/MPL).
- [ ] Kotlin y Flutter no implementan fallbacks de motor; todo se resuelve vía JNI en Rust.
- [ ] `flutter_ui` se mantiene compatible con **Flutter `3.50.3` / Dart `3.14.3`** y pasa `flutter analyze` + `flutter test` en CI antes de Gradle (`flutter_settings.gradle`).
- [ ] `entityBitmaps` (editor) y `compiledBitmaps` (gameplay) nunca coexisten en RAM al mismo tiempo, y los cambios de escena en vivo con `sc_{hash:08x}__{entity_id}` reciclan bitmaps de forma diferida sin fugas.
- [ ] Se mantienen activas ambas arquitecturas: `arm64-v8a` (64 bits) y `armeabi-v7a` (32 bits).
- [ ] `.github/workflows/build-apk.yml` permanece exclusivamente en `workflow_dispatch`.
- [ ] Los tests de `sdk/ts/src/engine-tools.test.ts` y `npm run build` / `lint` pasan después del último cambio.
