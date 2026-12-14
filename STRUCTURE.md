# Estructura del Proyecto — FunkyAnvil Mobile (`v1.1.0`)

Este documento describe el árbol modular del repositorio y la responsabilidad de cada carpeta y archivo.

```text
.
├── .github/
│   └── workflows/
│       ├── build-apk.yml                # CI manual (workflow_dispatch): Flutter 3.50.3 (analyze/test) + cargo test + 2 APKs Debug (64b + 32b)
│       └── build-release-apk.yml        # CI automático en Release (published): Flutter 3.50.3 + cargo test + 3 APKs Release (64b, 32b, universal) + CHANGELOG.md
│
├── src/                                 # Cascarón Web Vite/React ("Hello World" para entorno AI Studio)
│   ├── App.tsx                          # Vista mínima Hello World (mantiene compilación web verde)
│   ├── index.css                        # Import de Tailwind CSS
│   └── main.tsx                         # Punto de entrada React
├── index.html                           # Entrada HTML web
├── metadata.json                        # Metadatos del applet
├── package.json                         # Dependencias web + tsx para tests del SDK
│
├── engine/                              # Motor nativo modular en Rust (Workspace Cargo, sin UI)
│   ├── Cargo.toml                       # Dependencias centralizadas (libc, jni, ash 0.38 Vulkan, mlua, rquickjs, oxc, resvg, rayon, crunch, exoquant, texture2ddecoder, zstd, rmp3+float, ebur128, realfft, rustfft, biquad, rubato)
│   ├── .cargo/
│   │   └── config.toml                  # Flags de enlazador Android (alineación 16KB para Android 15+)
│   └── crates/
│       ├── pulse_core/                  # Lógica pura del motor (sin UI ni Android)
│       │   ├── Cargo.toml
│       │   └── src/
│       │       ├── lib.rs               # Exportaciones públicas y pruebas unitarias Rust
│       │       ├── chart/               # Parser, editor y serializador universal `chart.json` modularizado
│       │       │   ├── mod.rs           # Reexportaciones públicas del módulo `chart`
│       │       │   ├── models.rs        # Tipos de chart, notas especiales (`Hurt`/`Instakill`/`Dodge`), secciones (`cameraSlot`) y eventos
│       │       │   ├── editor.rs        # Helpers y mutadores del editor de chart (`toggle_note`, BPM, secciones)
│       │       │   ├── parser.rs        # Parsers de formatos `chart.json` (Psych, V-Slice, Codename y eventos)
│       │       │   ├── serializer.rs    # Exportación universal limpia a `chart.json`
│       │       │   ├── camera_events.rs # Parser de eventos de cámara (`parse_chart_camera_event` V-Slice/Psych/Codename)
│       │       │   └── tests.rs         # Pruebas unitarias de parsing, serialización y eventos de cámara
│       │       ├── sparrow/             # Lector XML Sparrow modularizado (`page_index`), centrado universal y alineación de pies por píxeles
│       │       │   ├── mod.rs           # Reexportaciones públicas del módulo `sparrow`
│       │       │   ├── models.rs        # Tipos (`SparrowError`, `SparrowFrame`, `CharacterAnimKind`, `AnimSet`, `SparrowAtlas`) y consulta temporal
│       │       │   ├── xml_parser.rs    # Parser `<TextureAtlas>`/`<SubTexture>`, orden natural y limpieza de dígitos finales
│       │       │   ├── bindings.rs      # Detección automática de poses (`Idle`, `Left..Right`, `Miss`, `Death` en ES/EN)
│       │       │   ├── normalize.rs     # Centrado unificado idempotente (`normalize_and_center_animations`) y alineación RGBA a pies/suelo
│       │       │   └── tests.rs         # Pruebas unitarias de centrado idempotente y alineación de poses asimétricas/rotadas
│       │       ├── astc_loader.rs       # Decodificador puro Rust `.astc` (`texture2ddecoder`), dithering `RGB_565` Floyd-Steinberg, cuantización `exoquant` y codificador WebP (`save_compiled_webp`)
│       │       ├── atlas_json/          # Lectores `.json` y baker `Animation.json` divididos modularmente (con centrado unificado por defecto)
│       │       │   ├── mod.rs           # Punto de entrada del módulo, detección de formato y reexportaciones públicas
│       │       │   ├── transform.rs     # Álgebra afín 2D (`Affine2D`) y matrices/color (`ColorTransform2D`)
│       │       │   ├── direct_formats.rs# Parsers directos `spritemap1.json` y TexturePacker Hash/Array centrados por defecto
│       │       │   ├── animate_model.rs # Árbol de líneas de tiempo, capas, fotogramas y símbolos de `Animation.json`
│       │       │   └── animate_baker.rs # Rasterización por pose a atlas 4096×4096 empaquetado por estantes + centrado + tests
│       │       ├── stage/               # Escenario 1280×720 modularizado (`remove_entity`/`clear_entities`, multicámara `Cam 0..3+`, auto-dimensionado, `anim_offsets` y Z-order)
│       │       │   ├── mod.rs           # Reexportaciones públicas del módulo `stage`
│       │       │   ├── models.rs        # Tipos base (`StageRole`, `StageEntity`, `StageCameraSlot`, `StageCameraConfig`, `StageVignetteConfig`, `StageScene`)
│       │       │   ├── camera.rs        # Resolución de foco multicámara (`Cam 0..3+`) y saneamiento de ranuras
│       │       │   ├── scene.rs         # Gestión de entidades (`upsert`, `remove_entity`, `clear_entities`), centrado y auto-dimensionado
│       │       │   └── tests.rs         # Pruebas unitarias de escenario, multicámara, clamping y limpieza de capas
│       │       ├── mod_descriptors.rs   # Parsers `.json`/`.xml` de personaje (`characters/*` incl. `healthbar_colors`) y escenario (`stages/*`: Psych/V-Slice/Codename)
│       │       ├── splash_skin.rs       # Note Splashes animados Psych (`noteSplashes.png+.xml` + `.json`/`.txt`), Codename (`<splashes>.xml`), V-Slice (`notestyles/*.json`) y Animate + autodetección escala de grises
│       │       ├── svg_skin.rs          # Flechas (incl. nota X `default_hurt_arrow_x_svg`), importador `NOTE_assets.png+.xml`, `detect_health_bar_fill_insets`, íconos, ratings y Note Splash SVG vía resvg
│       │       ├── gfx_backend.rs       # Tipos `RenderBackendKind` (`Gles3` por defecto, `Gles2`, `Canvas2d`, `Vulkan`), `MIN_VULKAN_API_VERSION` (1.1 = `0x00401000`) y `GfxCapabilities`
│       │       ├── project/             # Modelo `ModProject`, Semanas (`WeekSong`), Multi-Escenas (`SongStageScene`), API de desarrollo, diálogos, videos `.mp4` y Lua
│       │       │   ├── mod.rs           # Reexportaciones públicas del módulo `project`
│       │       │   ├── dev_api.rs       # Sistema "API de desarrollo" (`CURRENT_DEV_API_VERSION = 3`) y migración explícita de mods antiguos
│       │       │   ├── dialogue.rs      # Modelo opcional de diálogos pre-canción (`SongDialogueConfig`), burbujas (`DialogueBubbleAsset`) y parsers Psych/V-Slice `.json` + Codename `.xml`
│       │       │   ├── video.rs         # Modelo de video animaciones `.mp4` (`ProjectVideosConfig`, Intro/Outro/Clips, capas y utilidades de eventos)
│       │       │   ├── models.rs        # Estructuras `ModProject` (incl. `note_splash`, `health_bar_*`, `dev_api_version`, `videos`, `preferred_render_backend` = `Gles3`), metadatos, pistas y `countdown`
│       │       │   ├── countdown.rs     # 3 pasos oficiales (`2 · 1 · ¡YA!`): PNG/WebP/ASTC + XML Sparrow opcional (simple/combinado) y voces/SFX separadas
│       │       │   ├── lua_helpers.rs   # Utilidades compartidas de formato e interpolación para plantillas Lua
│       │       │   ├── camera_lua.rs    # Generador `camera_system.lua` V2 (`-- [CAM_RUNTIME_V2]`)
│       │       │   ├── stage_events_lua.rs # Generador `stage_events.lua` para eventos de escenario y cámara
│       │       │   └── ui_blackout_lua.rs  # Generador `ui_blackout.lua` para apagones e intro HUD (`2-1-¡YA!`)
│       │       ├── frame_memory.rs      # Memoria por frame / ventana deslizante de notas
│       │       ├── script_optimizer/    # Poda segura modularizada preservando API completa del motor en JS/TS/Lua
│       │       │   ├── mod.rs           # Reexportaciones públicas (`optimize_scripts_for_hot_compile`, `optimize_single_script`)
│       │       │   ├── scanner.rs       # Escaneo léxico de cadenas/comentarios, paréntesis/llaves y catálogo `NECESSARY_ENGINE_APIS` (incl. barra de vida)
│       │       │   ├── js_opt.rs        # Neutralización y límite seguro de bucles `for`/`while` en JavaScript/TypeScript
│       │       │   ├── lua_opt.rs       # Neutralización y límite seguro de bucles `while`/`for`/`repeat` en Lua 5.4
│       │       │   └── tests.rs         # Pruebas unitarias de poda/acotamiento en TypeScript, JavaScript y Lua
│       │       ├── atlas_repack/        # Optimizador y reempaquetador (`crunch`) modularizado: alpha-trim, frames muertos, dedup y paginación `_p1.._p5`
│       │       │   ├── mod.rs           # Punto de entrada (`optimize_and_repack_sparrow_atlas*`, `AtlasRepackResult`)
│       │       │   ├── trim_dedup.rs    # Recorte alfa estricto, detección de frames muertos `(0,0) 1x1`, deduplicación FNV-1a y poda segura
│       │       │   ├── packer.rs        # Empaquetado rectángulos `crunch` en una o múltiples páginas (`pack_multi_page_with_crunch`)
│       │       │   └── tests.rs         # Pruebas unitarias de deduplicación, recorte alfa, poda y paginación multi-página
│       │       ├── hot_compile/         # Compilación incremental modularizada (`HotCompileManifest` v10 con soporte multi-escena `sc_{hash}__`)
│       │       │   ├── mod.rs           # Orquestación pública y reexportaciones de compilación en caliente
│       │       │   ├── fingerprints.rs  # Huellas FNV-1a de texturas, pantalla física, zoom máx., audio (desde 1 pista activa) y scripts
│       │       │   ├── manifest.rs      # Lectura/escritura atómica de `HotCompileManifest` v10 en disco (`TexturePixelFormat`, `timeline_windows`, `countdown`, `icons`, `splash`, `health_bar`)
│       │       │   ├── analysis.rs      # Planificación incremental, `compute_timeline_asset_lifecycle` (4s/1.5s), zoom máx. y escala `Lanczos3` por pantalla
│       │       │   ├── aux_textures.rs  # Compilación/caché incremental WebP + Lanczos3 para Cuenta Regresiva, íconos, `note_splash_sheet.webp` y `health_bar_frame.webp`
│       │       │   ├── script_cache.rs  # Optimización incremental de scripts con caché por `source_hash` en `manifest.scripts`
│       │       │   ├── entity_compile.rs# Compilación paralela por entidad (`CacheHit`, `PassThrough`, `atlas_repack`, `Lanczos3`, WebP/`RGB_565`) y limpieza de huérfanos
│       │       │   ├── pipeline.rs      # Orquestador `hot_compile_project*`: coordina scripts, pool `rayon`, auxiliares, limpieza y reporte
│       │       │   └── tests.rs         # Pruebas unitarias de huellas, invalidación, `PassThrough` cache, countdown/íconos, timeline lifecycle y pre-escalado por viewport
│       │       ├── disk_cache.rs        # Presupuestos 65%/35% por cuota del sistema, limpieza plana heredada y desalojo LRU en disco
│       │       └── vanilla/             # Contenedor portátil Vanilla (`.mod`) modularizado con Zstandard, `assets/{countdown,splashes,videos}/`, `health_bar`, dedup y FNV-1a
│       │           ├── mod.rs           # Reexportaciones públicas del empaquetador/importador Vanilla `.mod`
│       │           ├── models.rs        # Constantes de formato (`MAGIC_HEADER`, `VANILLA_FORMAT_VERSION`) y estructuras de índice/reporte
│       │           ├── helpers.rs       # Huellas FNV-1a, saneamiento de rutas, heurística de archivos y optimización WebP lossless
│       │           ├── exporter.rs      # Empaquetado a `.mod` comprimido con Zstandard (`pack_project_to_vanilla_mod`)
│       │           ├── importer.rs      # Desempaquetado y restauración de proyectos (`unpack_vanilla_mod_to_project`)
│       │           └── tests.rs         # Pruebas unitarias de ronda completa `.mod` y deduplicación de assets
│       │
│       ├── pulse_audio/                 # Subsistema de audio de baja latencia y DSP en streaming 100% Rust puro
│       │   ├── Cargo.toml
│       │   └── src/
│       │       ├── lib.rs               # AudioEngineHandle, AudioHardwareProbe, adaptive_master y streaming
│       │       ├── decoder.rs           # `StreamingTrackDecoder`, `StreamingStereoResampler` (`rubato`), decodificación nativa `f32` OGG/WAV/MP3 (`rmp3 float`/`position()`) y salida `i16` para editor
│       │       ├── audio_cache.rs       # Caché binario `.bfaud` (picos de onda + PCM i16) en `cacheDir/audio_cache/` con escritura atómica y LRU
│       │       ├── streaming.rs         # Fusión en caliente a WAV único (`compiled_mix.wav`, lineal sin `tanh()` en 1 pista) + streaming SPSC 512 KB desde disco
│       │       ├── adaptive_master/     # Adaptador Acústico `f32` por bloques de 8192 frames (`ebur128`, `realfft`, `biquad`, `rubato`, M/S + crossfeed, Lookahead O(1) + dither TPDF)
│       │       │   ├── mod.rs           # Orquestador en streaming `adapt_audio_for_device` (Pasada 1 análisis -> Pasada 2 DSP directo a disco) y reexportaciones
│       │       │   ├── models.rs        # Modelos `AndroidOutputRoute`, `DeviceAudioProbeInput` (`aaudio_matched`), `EffectiveDeviceAcoustics` (latencia/sync), `AdaptiveDspPlan` y `AudioAdaptationReport`
│       │       │   ├── probe_plan.rs    # Fusión Java+AAudio (`fuse_device_and_aaudio_probe`), `estimate_output_latency_and_offset` y diseñador de perfil DSP (`build_adaptive_dsp_plan`)
│       │       │   ├── analyzer.rs      # `StreamingAcousticAnalyzer` por bloques (`ebur128` + reservorio espectral 48 ventanas `realfft` + ventana Hann)
│       │       │   ├── dsp_chain.rs     # `AdaptiveDspProcessor` stateful por bloques (`StreamingStereoResampler` + `biquad` + M/S + crossfeed 700Hz + Lookahead `VecDeque` O(1))
│       │       │   ├── cache_io.rs      # Hash `bf_audio_adapt_v3` (sin `pre_merged_wav` cuando hay fuentes crudas), `prune_audio_adapted_cache`, `SourceMixerStream` y `StreamingWavTpdfWriter`
│       │       │   └── tests.rs         # Pruebas unitarias de paridad streaming vs batch, compensación Bluetooth, hash v3, poda `audio_adapted/` y Lookahead limiter
│       │       ├── mixer.rs             # Mezclador lock-free (`stream_source` lineal sin `tanh()`, `tanh()` solo en multi-pista editor) + reloj + `countdown_cues` separados (`intro3..introGo` / synth) + preview + Game Over
│       │       └── rust_audio_backend.rs # Backend Android AAudio en Rust puro (dlopen C ABI + probe hardware `device_id`, cero C++) + fallback
│       │
│       ├── pulse_scripting/             # Motores de scripting comunitario unificados sin ataduras
│       │   ├── Cargo.toml
│       │   └── src/
│       │       ├── lib.rs               # ModScriptRuntime, `precompile_scripts_with_cache` (`.luac`/`.js`), hooks (`onGameOver`, `noteType`) y validador
│       │       ├── bridge.rs            # Cola thread-safe de ScriptCommand (multicámara, modcharts, flashes, Game Over, swap/RAM, barra de vida, tweens, HUD/audio)
│       │       ├── lua_vm/              # VM Lua 5.4 (`mlua`) modularizada por categoría de API
│       │       │   ├── mod.rs           # Inicialización Lua 5.4, `precompile_bytecode`, ejecución de hooks y watchdog
│       │       │   ├── bindings_world.rs  # Bindings Lua de cámara (`switchCamera`, `setCameraFollowPos`, `getGfSection`), escenario y sprites
│       │       │   ├── bindings_hud_fx.rs # Bindings Lua de HUD, barra de vida (`setHealthBarColors/Visible/Offset/Alpha`, `tweenHealthBarOffset`), flashes, tweens y audio
│       │       │   └── tests.rs         # Pruebas unitarias de ejecución Lua y watchdog
│       │       ├── ts_transpiler.rs     # Compilador TS -> ES2022 JS y validador de sintaxis (`validate_js_syntax`) vía oxc 0.158
│       │       └── js_vm/               # VM ES2022 (`rquickjs`) modularizada con worker dedicado
│       │           ├── mod.rs           # Interfaz pública `JsVm` y despacho hacia el worker QuickJS-NG
│       │           ├── bindings_world.rs  # Bindings JS de cámara multicámara, escenario, personaje y sprites
│       │           ├── bindings_hud_fx.rs # Bindings JS de HUD, barra de vida (`setHealthBarColors/Visible/Offset/Alpha`, `tweenHealthBarOffset`), flashes, tweens y audio
│       │           ├── worker.rs        # Hilo worker `rquickjs` con `set_interrupt_handler` watchdog (250ms/25ms)
│       │           └── tests.rs         # Pruebas unitarias de VM JS/TS y límites del watchdog
│       │
│       └── pulse_android/               # Puente nativo Android (`libpulse_android.so`)
│           ├── Cargo.toml               # Crate cdylib + rlib con jni, ash (Vulkan 1.1+ dinámico), android_logger, serde_json e image
│           ├── build.rs                 # Script de compilación limpio (sin C++ ni GameActivity)
│           └── src/
│               ├── lib.rs               # Punto de entrada crate `pulse_android`: estado global `SESSION`, `JNI_OnLoad` y registro modular
│               ├── vulkan/              # Backend Vulkan 1.1+ nativo en Rust puro (`ash` 0.38 sobre `libvulkan.so`)
│               │   ├── mod.rs           # Reexportaciones de sondeo y renderizador Vulkan 1.1+
│               │   ├── probe.rs         # Sondeo físico real Vulkan (`>= 1.1 / 0x00401000`), bloqueando hardware 1.0
│               │   ├── spirv.rs         # Generador puro en Rust de shaders SPIR-V 2D de vértices y fragmentos
│               │   └── renderer.rs      # Swapchain `ANativeWindow`, RenderPass, Pipeline 2D y caché de texturas RGBA/RGB565
│               ├── jni/                 # Puentes JNI (`Java_com_funkyanvil_mobile_NativeEngineBridge_*`) separados por dominio
│               │   ├── mod.rs           # Registro de submódulos JNI (activado bajo `target_os = "android"`)
│               │   ├── project_ops.rs   # JNI de ciclo de vida del motor, proyectos, caché y exportación Vanilla `.mod`
│               │   ├── chart_ops.rs     # JNI de chart, secciones (`cameraSlot`), notas especiales, eventos y metadata JSON
│               │   ├── audio_ops.rs     # JNI de pistas de audio, `nativeGetAAudioDeviceId`, formas de onda, volumen/mute y reproducción del editor
│               │   ├── stage_sprite_ops.rs # JNI de escenario, multicámara (`Cam 0..3+`), sprites Sparrow/Animate y offsets
│               │   ├── script_skin_ops.rs  # JNI de scripts Lua/TS/JS, flechas SVG/`NOTE_assets`, Note Splashes animados, íconos y barra de vida `.png/.svg`
│               │   ├── gameplay_gfx_ops.rs # JNI de compilación incremental, simulación gameplay `BFGP` v2, debug y probe GPU (`gfx`)
│               │   └── vulkan_ops.rs    # JNI del ciclo de vida del renderizador Vulkan 1.1 (`Create`/`Resize`/`UploadTexture`/`Evict`/`RenderFrame`/`Destroy`)
│               └── session/             # `EngineSession` modularizado por responsabilidad (sin caché RGBA duplicado)
│                   ├── mod.rs           # Struct `EngineSession` (incl. `auto_audio_offset_ms`), rutas `compiled_cache/<id>/` y `audio_cache/`, cuota de caché y helpers
│                   ├── dto.rs           # DTOs hacia Kotlin (incl. `devApiVersion`, `noteSplash`, `healthBar*`, `autoAudioOffsetMs`, `CountdownStepSnapshotJson`, `StageCameraSlotSnapshotJson`, `repacked_entity_ids`, `timeline_windows`)
│                   ├── countdown_ops.rs # Importación/limpieza/preview de PNG/ASTC/WebP, Sparrow `.xml` y voces separadas `2 · 1 · ¡YA!`
│                   ├── editor_ops/        # Operaciones de edición de `EngineSession` divididas por dominio
│                   │   ├── mod.rs         # Coordinador `editor_ops`, metadatos del proyecto y migración `upgrade_dev_api_version`
│                   │   ├── chart_ops.rs   # Importación/exportación de `chart.json`, BPM, metadatos, `intro_ui`, secciones, eventos y notas
│                   │   ├── dialogue_ops.rs# Importación, exportación JSON, edición y limpieza de diálogos opcionales pre-canción
│                   │   ├── audio_ops.rs   # Importación/eliminación de hasta 3 pistas, ganancia/mute y adaptador acústico
│                   │   ├── stage_ops.rs   # Alta, eliminación individual, vaciado de escena, transformaciones e importación `stages/*`
│                   │   ├── camera_ops.rs  # Multicámara (`Cam 0..3+`), viñeta lateral y sincronización hacia `camera_system.lua`
│                   │   └── script_skin_ops.rs # Scripts Lua/TS/JS y skins (`NOTE_assets`, Note Splashes Psych/Codename/V-Slice/Animate, barra de vida `.png/.svg`, íconos, ratings)
│                   ├── gfx_probe.rs     # Sondeo dinámico `dlopen` (`libEGL.so`, `libGLESv2.so`, `libGLESv3.so`) y verificación Vulkan `>= 1.1` vía `vulkan::probe`
│                   ├── sprite_ops.rs    # Importación PNG/ASTC/WebP, Sparrow XML, Animate, auto-dimensionado en escenario, `import_character_config` y `set_entity_anim_offset`
│                   ├── persistence_ops.rs # Guardado/carga (normalización de atlas, ranuras `Cam 0..2`, assets countdown/splash/barra y limpieza de cachés antiguos), adopción `assets/`, GC, `.bfaud` y Vanilla `.mod`
│                   └── gameplay_ops/      # Compilación incremental y simulación de gameplay modularizada
│                       ├── mod.rs         # Coordinador `start/pause/stop/retry_game_over/trigger_test_game_over`, colas ordenadas de timeline y BFGP v2 (`168B` + cola HB `21B`)
│                       ├── hot_compile_ops.rs # `hot_compile_with_progress_and_viewport` en `compiled_cache/<projectId>/` (omite mezcla WAV si adaptador `f32` está activo) con cuota y desalojo LRU
│                       ├── audio_adapt_ops.rs # Fase independiente post-compilación: sondeo hardware + EBU R128/FFT + plan DSP + actualización `auto_audio_offset_ms`
│                       ├── script_sync/   # Sincronización Lua/QuickJS dividida por responsabilidad
│                       │   ├── mod.rs     # Reexportaciones internas de `script_sync`
│                       │   ├── props.rs   # Lectura/escritura de propiedades (`entities`/`dynamics`/`strums`/`healthBar*`) y `sync_script_host_state`
│                       │   ├── tweens_timers.rs # Curvas `eval_ease`, avance de temporizadores y tweens por frame (incl. `HealthBarOffset`)
│                       │   ├── camera_commands.rs # Comandos `ScriptCommand` de cámara multicámara y viñeta lateral
│                       │   └── command_handlers.rs # Drenaje de `ScriptCommand` (HUD, barra de vida, dinámicos, audio, swaps RAM, Game Over y logs)
│                       ├── simulation/    # Simulación por frame modularizada (`step_gameplay_internal`)
│                       │   ├── mod.rs     # Orquestador del tick (`StepSimOutput`, reloj BPM con `audio_offset_ms + auto_audio_offset_ms`, cuenta regresiva, hooks y arena)
│                       │   ├── timeline_ram.rs # Precarga anticipada (4 s) y retiro seguro en RAM según cola temporal compilada
│                       │   ├── camera_runtime.rs # Multicámara por sección/beat, acciones `chart.json` y seguimiento `lerp` con clamping
│                       │   └── note_judge.rs # Evaluación de notas (`Sick`/`Good`/`Bad`/`Miss`), sostenidas y notas especiales X
│                       └── packet_encoder.rs # Serialización JSON y binaria `BFGP` v2 (`168B` + bit `1<<22` cola barra de vida `21B`, bits `page_index`, GameOver/Debug/`vignetteOverHud`, `noteKindCode`)
│
├── flutter_ui/                          # Módulo UI Add-to-App en Flutter 3.50.3 / Dart 3.14.3 (migración visual progresiva)
│   ├── pubspec.yaml                     # Paquete `funkyanvil_studio_ui` (`sdk: ^3.14.0`, `flutter: >=3.50.0`, `flutter_lints`)
│   ├── analysis_options.yaml            # Reglas de análisis Dart (`flutter_lints`)
│   ├── lib/
│   │   ├── main.dart                    # Punto de entrada (`FunkyAnvilFlutterApp`) con despacho por `activeRoute` (incl. `modal_only`) y overlay de los 4 popups migrados
│   │   ├── bridge/studio_bridge.dart    # Cliente `MethodChannel("com.funkyanvil.mobile/studio")` (Inicio/Hub, Chart + `pushChartPlayhead` 60 Hz, Diálogos/Retratos/Burbujas, Popups, Audio/Semanas/Escenas y Proyectos/Lobby)
│   │   ├── models/
│   │   │   ├── chart_models.dart        # DTOs e enums de Hub (`MobileControlMode`, `RenderBackendKind`), Chart (`ChartSnapshotDto`, `NoteSpecialType`), Diálogos (`DialogueConfigDto`, `DialogueBubbleDto`) y Cámaras/Videos
│   │   │   ├── chart_timeline_models.dart # Constructor de línea de tiempo DAW continuo (`buildChartTimeline`), spans Flash/Blackout/Viñeta y lookup O(log N) del hilo a 60 Hz
│   │   │   ├── popup_models.dart        # DTOs, parser Base64/Hex, layout Sparrow y paletas para los 4 diálogos modales migrados a Flutter
│   │   │   └── studio_models.dart       # Modelos Dart inmutables (`StudioProjectPayload`, `StudioProjectSummary`, `GfxCapabilitiesDto`, popups activos y Semana/Escena)
│   │   ├── theme/studio_theme.dart      # Paleta carbón mate + bordes ámbar/esmeralda del estudio en Flutter
│   │   ├── screens/
│   │   │   ├── hub_screen.dart          # Pantalla de Inicio (`Configuración del Mod`, controles táctiles, backend gráfico GPU, métricas y accesos) en Flutter
│   │   │   ├── chart_screen.dart        # Coordinador del Editor DAW de Chart en 8 carriles en Flutter con hilo reproductor a 60 Hz y modal de Diálogos
│   │   │   ├── audio_music_screen.dart  # Pantalla Audio / Semanas / Escenas rediseñada en Flutter
│   │   │   ├── projects_screen.dart     # Lobby principal y Gestor `.mod` con insignia GPU Vulkan 1.1+ / GLES y diálogo seguro en apaisado
│   │   │   ├── boot_loading_screen.dart # Arranque inicial del núcleo Rust + AAudio y sondeo GPU
│   │   │   ├── project_loading_screen.dart # Carga por hitos al abrir/crear/importar proyectos desde el Lobby
│   │   │   ├── hot_compile_screen.dart  # Progreso en vivo (`0%–100%`) del compilador Rust protagonizado por animación de martillo golpeando yunque
│   │   │   └── audio_adapt_screen.dart  # Calibrador acústico post-compilación (AAudio, FFT 5 bandas y plan DSP)
│   │   └── widgets/
│   │       ├── forge_anvil_visual.dart  # Animación vectorial CustomPainter (`ForgeHammerAnvilCanvas`) de martillo forjando yunque con chispas dinámicas
│   │       ├── studio_loading_visuals.dart # Indicadores animados compartidos (barras ecualizadoras, órbita, progreso e hitos)
│   │       ├── waveform_painter.dart    # Renderizador de forma de onda interactiva (`CustomPainter`)
│   │       ├── week_songs_panel.dart    # Pestaña `Semana (N)`: añadir canciones/escenas completas, activar, duplicar, reordenar, eliminar y jugar canción/semana
│   │       ├── song_scenes_panel.dart   # Pestaña `Escenas (M)`: crear Escena Completa (Chart + Música aparte), sub-escenas en blanco/copia, renombrar y activar
│   │       ├── chart/                   # Submódulos del Editor de Chart (`chart_tools_panel.dart`, `chart_timeline_grid.dart`, `chart_playhead_overlay.dart`, `chart_step_row_painter.dart`)
│   │       ├── dialogue/                # Modales Flutter sin recorte horizontal ni overflow en apaisado (`dialogue_editor_dialog.dart`, `dialogue_portraits_dialog.dart`, `dialogue_bubble_dialog.dart`)
│   │       └── popups/                  # Diálogos modales migrados (`changelog_welcome_dialog.dart`, `countdown_assets_dialog.dart`, `character_icons_dialog.dart`, `arrow_skin_dialog.dart`, `popup_image_helpers.dart`)
│   └── test/
│       └── studio_models_test.dart      # Pruebas unitarias y widget tests Dart (`flutter test`) de modelos, timeline, Hub, Chart, Diálogos/Burbujas, HotCompile, ProjectsScreen y los 4 popups modales
│
├── android/                             # Proyecto Gradle Android (Kotlin + Jetpack Compose + Flutter Embedder)
│   ├── flutter_settings.gradle          # Puente Groovy para enlazar `flutter_ui/.android/include_flutter.groovy` cuando está generado
│   ├── settings.gradle.kts              # `RepositoriesMode.PREFER_PROJECT` + repositorio Flutter + `apply(from = "flutter_settings.gradle")`
│   ├── build.gradle.kts                 # AGP 9.3.1 + Kotlin 2.4.20 + Compose Compiler Plugin 2.4.20 + Gradle 9.5.0
│   ├── gradle.properties
│   ├── gradle/wrapper/gradle-wrapper.properties
│   └── app/
│       ├── build.gradle.kts             # Splits 32b/64b (+ universal en Release), `implementation(project(":flutter"))` condicional, R8, `cargo-ndk`
│       ├── proguard-rules.pro           # Reglas JNI/R8 para NativeEngineBridge, `io.flutter.**`, `ui.flutter.**`, OkHttp, Readability4J, Jsoup y FileProvider
│       └── src/main/
│           ├── AndroidManifest.xml      # `sensorLandscape`, `REQUEST_INSTALL_PACKAGES`, `FileProvider`, `<uses-feature>` GLES/Vulkan y permisos Android 8..15
│           ├── res/
│           │   ├── drawable/
│           │   │   └── ic_launcher_monochrome.xml # Silueta monocroma VectorDrawable (Android 13+)
│           │   ├── mipmap-anydpi-v26/   # Adaptive Icons (`ic_launcher.xml`, `ic_launcher_round.xml`)
│           │   ├── mipmap-mdpi..xxxhdpi/# Iconos PNG `ic_launcher`, `ic_launcher_round`, `_foreground` y `_background`
│           │   ├── xml/
│           │   │   └── file_paths.xml   # Rutas `FileProvider` para instalar APKs descargados desde `cacheDir/updates/`
│           │   └── values/strings.xml   # `app_name = FunkyAnvil Mobile`
│           └── kotlin/com/funkyanvil/mobile/
│               ├── MainActivity.kt      # ComponentActivity + Lobby inicial/Pantalla de carga + OpenDocument/CreateDocument (.json, .mod, NOTE_assets)
│               ├── CrashReportActivity.kt # Pantalla aislada (:crash) para copiar diagnóstico técnico en teléfono
│               ├── GameplayFrameState.kt# Decoder binario BFGP v2 (`168B` cabecera: GameOver, Botplay, Práctica, `vignetteOverHud`, offsets viñeta `152..168`, `noteKindCode`, `pageIndex`, flash, preload/retired)
│               ├── NativeEngineBridge.kt# Declaraciones `external fun` 1:1 hacia `libpulse_android.so` (incl. Game Over, Debug, Arrow Atlas y Backend GPU)
│               ├── SafFileBridge.kt     # Staging temporal de URIs SAF en `cacheDir/import_staging/` y barrido al arranque
│               ├── StudioModels.kt      # Núcleo de modelos Kotlin (`StudioScreen`, `DeviceTier`, `MobileControlMode`, `NoteSpecialType`, `ImportKind`, `ActionResult`)
│               ├── models/              # Submódulos de snapshots inmutables y parser `org.json`
│               │   ├── ChartModels.kt   # Snapshots de chart (`ChartSnapshot`, `ChartSectionSnapshot`, `ChartIntroUiSnapshot`, `VisibleNote`, `ChartEventSnapshot`)
│               │   ├── StageModels.kt   # Entidades de escenario, `SparrowFrameInfo`, `StageCameraSnapshot` y `CountdownStepSnapshot`
│               │   ├── AudioAdaptModels.kt # Pistas de audio y telemetría/reporte del adaptador acústico (`AudioAdaptationReportSnapshot`)
│               │   ├── GameplayModels.kt # `CompileReportSnapshot` (incl. rutas countdown/íconos), `ProjectSnapshot`, `ScriptSnapshot` y `GameplayStep`
│               │   ├── StudioJsonHelpers.kt # Helpers internos `org.json` (mapas, listas, cámara, countdown, timeline windows y acústica)
│               │   └── StudioJsonParser.kt # Deserializador principal `StudioJsonParser` hacia snapshots Kotlin
│               ├── StudioUiState.kt     # Estado reactivo (`hasSelectedProject`, `isLoadingProject`, `changelogDialogOpen`, `debug*`, `stagedArrowAtlas*`) y `LoadedEntityBitmap`
│               ├── StudioViewModel.kt     # Coordinador principal (`StateFlow`) que delega en `viewmodel/*`, `ai/*` y `update/*` sobre `Dispatchers.IO`
│               ├── update/              # Subsistema de novedades (`CHANGELOG.md`) y actualizador automático Release-only (GitHub Releases)
│               │   ├── AppUpdateModels.kt          # Modelos inmutables (`AppUpdateReleaseInfo`, `GitHubReleaseAsset`, `AppUpdateUiState`, `ChangelogSection`)
│               │   ├── GitHubReleaseUpdateChecker.kt # Cliente OkHttp + SemVer estricto (rechaza drafts/pre-releases/mismo tag) + selector `arm64-v8a`/`armeabi-v7a`/`universal`
│               │   ├── AppUpdatePrefsStore.kt      # `SharedPreferences` de versión vista + lector y parser de `CHANGELOG.md` desde assets
│               │   └── AppUpdateCoordinator.kt     # Cartel de bienvenida en primer inicio y descarga/instalación `FileProvider` solo en `!BuildConfig.DEBUG`
│               ├── audio/               # Sondeo físico del audio de Android (sin bloqueos en UI)
│               │   └── AndroidAudioDeviceProbe.kt # Consulta `AudioManager` + cruce exacto `AudioDeviceInfo.id == aaudioDeviceId` en `Dispatchers.IO` (`aaudioMatched`)
│               ├── ai/                  # Subsistema del Asistente IA (OpenRouter SSE streaming + tool calling + búsqueda web segura + Skills .md)
│               │   ├── AiModels.kt                # Modelos de configuración (`webSearchEnabled`, `webSearchEndpoint`), selector (`openrouter/free`), chat y herramientas
│               │   ├── AiPreferencesStore.kt      # Almacenamiento local (`SharedPreferences`) de API Key, modelos, búsqueda web y System Prompt editable
│               │   ├── AiPromptInjectionGuard.kt  # Guardia anti-SSRF (DNS/red pública), limpieza de nodos ocultos CSS/DOM y sanitizador anti-prompt-injection
│               │   ├── AiWebSearchClient.kt       # Buscador DuckDuckGo HTML (sin anuncios) y lector limpio Readability4J + Jsoup en texto puro
│               │   ├── AiSkillsRepository.kt      # Lector desde assets de los módulos `/skills/beatforge_ai/*/SKILL.md`
│               │   ├── AiPatchEngine.kt           # Herramientas: scripts, `list_stage_sprites`, `get_chart_timing_info`, `read_skill`, `web_search` y `read_webpage`
│               │   ├── OpenRouterSseClient.kt     # Cliente OkHttp-SSE (Apache-2.0) con streaming en vivo y fragmentos `tool_calls`
│               │   └── AiAssistantCoordinator.kt  # Bucle agéntico asíncrono en `Dispatchers.IO` con frontera de aislamiento web
│               ├── gfx/                 # Subsistema GPU (`Vulkan 1.1+` en Rust, `OpenGL ES 3.0 -> 2.0`, batching 2D y video OES)
│               │   ├── RenderBackendModels.kt # Modelos de backend (`Gles3`, `Gles2`, `Canvas2d`, `Vulkan`), `MIN_VULKAN_1_1_API_VERSION` (`0x00401000`) y `resolveEffectiveBackend`
│               │   ├── VulkanProbeBridge.kt   # Sondeo Android `PackageManager` + versión mínima Vulkan 1.1 enlazado con el reporte Rust
│               │   ├── Gpu2dBatch.kt          # Buffer de quads/vértices 2D sin GC compartido entre OpenGL ES y Vulkan 1.1
│               │   ├── GlesSurfaceHost.kt     # `StudioGlesConfigChooser` y `StudioGlesContextFactory` (ES 3.0 con fallback automático ES 2.0)
│               │   ├── GlesShaderProgram.kt   # Batching 2D `Gles2dBatch` (ES 3.00 / ES 1.00 fallback), pila 2D sin GC y texturas procedurales
│               │   ├── GlesTextureCache.kt    # Caché GLThread de texturas `Bitmap` (`RGB_565`/RGBA) y LRU para textos dinámicos (`makeText`)
│               │   ├── GlesVideoQuadDrawer.kt # Textura `GL_TEXTURE_EXTERNAL_OES` + `SurfaceTexture` para dibujar video `.mp4` directo en GPU
│               │   ├── VulkanTextureCache.kt  # Registro de texturas/caché LRU hacia `nativeUploadVulkanTexture` y `nativeEvictVulkanTexture`
│               │   └── VulkanSurfaceHost.kt   # `SurfaceView` + ciclo `ANativeWindow` para Vulkan 1.1 con fallback automático ante error de swapchain
│               ├── video/               # Controlador hardware de decodificación/audio `.mp4` en gameplay
│               │   └── GameplayVideoController.kt # Ciclo `MediaPlayer`, precarga anticipada 4000ms, pausa/reanudación, volumen y puente de `Surface`
│               ├── viewmodel/           # Submódulos especializados del ViewModel
│               │   ├── StudioBitmapLoader.kt      # Detección 32/64-bit, `LruCache` 1:1 Sparrow, `Bitmap.Config.RGB_565`, decodificación multi-página y alineación `repackedEntityIds`
│               │   ├── StudioEditorDelegate.kt    # Fachada pública que coordina los delegados de `viewmodel/editor/*` sin alterar la API de `StudioViewModel`
│               │   ├── editor/                    # Delegados modulares del editor divididos por dominio
│               │   │   ├── EditorStateHelper.kt       # Helpers compartidos (estados busy/banner, `applyActionJson`, actualización de proyecto y recarga de bitmaps)
│               │   │   ├── ProjectLifecycleDelegate.kt # Ciclo de vida del motor, lobby, cuota `StorageManager`, crear/abrir/duplicar/borrar, backend GPU y `upgradeProjectDevApi`
│               │   │   ├── SafImportExportDelegate.kt # Staging SAF, exportación `.json`/`.mod`, importación universal (incl. videos `.mp4`) y flujo 2 pasos `NOTE_assets`
│               │   │   ├── ChartAudioEditorDelegate.kt # Edición de `chart.json` (BPM, eventos, notas, secciones) y pistas/preview de audio
│               │   │   ├── VideoEditorDelegate.kt     # Limpieza, configuración de capa/pausa/audio/bucle/skip/volumen de videos `.mp4` Intro/Outro/Clips
│               │   │   ├── StageAssetsEditorDelegate.kt # Entidades del escenario, íconos, SVGs, Sparrow offsets, cuenta regresiva, multicámara y scripts
│               │   │   └── WeekScenesEditorDelegate.kt # Delegado JNI modular de Semanas Multi-Canción y Múltiples Escenas por Canción
│               │   └── StudioGameplayCoordinator.kt # Ciclo RAM (`nativeHotCompileWithViewport`), cruce `nativeGetAAudioDeviceId`, progresión de Semana y hot-swap de escena (bit 14)
│               └── ui/
│                   ├── flutter/
│                   │   ├── StudioFlutterHost.kt         # Host unificado `FlutterEngine` + `FlutterTextureView` + `StudioFlutterAttachmentTracker` + `MethodChannel` (rutas completas + `modal_only`)
│                   │   └── FlutterPopupEnvelopeBuilder.kt # Serializador off-UI (`engineIoDispatcher`) de miniaturas Base64 y DTOs para los 4 diálogos modales Flutter
│                   ├── theme/
│                   │   └── StudioTheme.kt         # Paleta estudio carbón mate, naranja estudio, ámbar y verde Material 3
│                   ├── components/
│                   │   ├── StudioNavBar.kt        # Riel vertical izquierdo compacto (`StudioNavRail`) con Material Icons
│                   │   ├── StudioLoadingVisuals.kt# Anillos y barras animadas de carga del estudio
│                   │   └── CodeEditorWithLineNumbers.kt # Editor de código Compose puro con números de línea 1:1, coloreado sintáctico y barra rápida móvil
│                   ├── popups/
│                   │   ├── AppUpdateDialog.kt       # Modal de actualización estable desde GitHub Releases con progreso y activación del instalador APK
│                   │   ├── ArrowSkinDialog.kt       # Modal para personalizar flechas `.svg`, `NOTE_assets.png + .xml` y **Note Splashes Animados** (Psych/Codename/V-Slice/Animate + controles FPS/Escala/Alfa/Offset)
│                   │   ├── ChangelogWelcomeDialog.kt# Modal automático al primer inicio de cada versión conectado con `CHANGELOG.md`
│                   │   ├── CharacterIconsDialog.kt  # Modal para íconos normal/perdiendo (auto-split 2-frame), barra de vida `.png/.svg` con vista de cavidad y colores por personaje/proyecto
│                   │   ├── CountdownAssetsDialog.kt # Modal 2 · 1 · ¡YA! (imagen/XML por paso + voz/SFX separada + botón Probar)
│                   │   ├── DevApiDialog.kt          # Modal de "API de desarrollo": muestra versión del mod, historial y migración segura a v2
│                   │   ├── DialogueEditorDialog.kt  # Modal opcional de diálogos pre-canción: importa Psych/V-Slice/Codename, edita líneas y exporta `.json`
│                   │   ├── VideoCutscenesDialog.kt  # Modal 3 pestañas (`Intro`, `Clips en Canción`, `Outro`) para videos `.mp4`, trigger `0:00` y opciones de capa/audio
│                   │   ├── ChartJsonDetailsDialog.kt # Modal para editar metadatos `chart.json`, `changeBPM`, eventos e intro UI Blackout (hasta 600 s)
│                   │   ├── ChartStepCueDialog.kt    # Modal coordinador en columna `#` que aloja las 6 pestañas de `ui/popups/chart_cue/` y lista de eventos activos
│                   │   ├── chart_cue/               # Submódulos UI de pestañas del modal de cues del chart
│                   │   │   ├── ChartCueModels.kt      # Estado compartido `ChartCueDialogState`, enum `VisibilityAction`, paletas y campos de video
│                   │   │   ├── CueSharedComponents.kt # Chips, botones de pestaña y banner de estado de escena en el paso
│                   │   │   ├── CueVisibilityTab.kt    # Pestaña 0: Swaps de visibilidad (`Stage Swap`) y reciclaje de RAM
│                   │   │   ├── CueFlashTab.kt         # Pestaña 1: Efectos `Flash Effect` con duración en pasos y capa Escena/HUD
│                   │   │   ├── CueCharactersTab.kt    # Pestaña 2: `Change Character` y `Preload Sprite` manual
│                   │   │   ├── CueBlackoutTab.kt      # Pestaña 3: `UI Blackout` Inicio→Fin / ocultar flechas y acceso a `ui_blackout.lua`
│                   │   │   ├── CueCameraTab.kt        # Pestaña 4: `Switch Camera`, `Camera Follow Pos`, `ZoomCamera`, pulso y `Camera Vignette`
│                   │   │   └── CueVideoTab.kt         # Pestaña 5: `Play Video` / `Stop Video` en paso `#` o `0:00` con capa, pausa de música, audio y skip
│                   │   └── ModFilesGuideDialog.kt   # Modal guía: qué archivo va en cada pestaña y en qué carpeta de mod suele estar (incl. `NOTE_assets`, diálogos, videos `.mp4` y cuenta regresiva)
│                   └── screens/
│                       ├── HubScreen.kt           # Metadatos del mod, selector `Motor Gráfico (Terreno GPU)`, métricas y accesos directos
│                       ├── ProjectsScreen.kt      # Lobby principal al arranque + gestión, creación, copia, borrado, `.mod` e insignia GPU
│                       ├── ProjectLoadingScreen.kt# Pantalla dedicada de carga al abrir/crear/importar un mod desde el lobby
│                       ├── ChartScreen.kt         # Coordinador del editor manual de 8 carriles + notas especiales + cámara por sección (`Cam N`) + eventos `#` + diálogos + videos `.mp4`
│                       ├── chart/                 # Subcomponentes modulares del editor de chart
│                       │   ├── ChartTimelineModels.kt # Colas sustain continuas, mapa `#` (incl. cues `Camera` y `Video`), lookup O(log N) del hilo y duración total
│                       │   ├── ChartPlayheadState.kt  # Estado `@Stable` a 60 Hz del hilo reproductor + toggle Seguir/Libre sin recomponer filas
│                       │   ├── ChartToolsPanel.kt     # Panel izquierdo: selector tipo de nota, transporte, salto de sección (`Cam N`), `Diálogos`, `Videos .mp4` y `stage_events.lua`
│                       │   ├── ChartTimelineGrid.kt   # Coordinador de la rejilla DAW continua de 8 carriles, LazyColumn y enlace con `chart/grid/*`
│                       │   └── grid/                  # Subcomponentes UI modulares de `ChartTimelineGrid`
│                       │       ├── ChartTransportBar.kt   # Barra superior de transporte (play/pausa, reiniciar, Seguir/Libre, scrubber y contador)
│                       │       ├── ChartPlayheadOverlay.kt# Capa Canvas a 60 Hz del hilo reproductor luminoso y puntero lateral `#`
│                       │       ├── ChartSectionHeader.kt  # Cabecera de sección con estelas sustain que cruzan, selector `Auto / Cam N` y `Jugador/Oponente`
│                       │       └── ChartStepRow.kt        # Fila de 34.dp con celda `#` (cues / salto largo) y `Canvas` de 8 carriles con caché de glifos
│                       ├── AudioScreen.kt         # Mezclador multicanal de hasta 3 pistas + forma de onda + toggle del Adaptador Acústico + botón `Voces 2-1-¡YA!`
│                       ├── SpriteLabScreen.kt     # PNG/ASTC + XML/JSON, slots `Miss` + `Death Start/Loop/Confirm`, `Posición (.json/.xml)`, `Offset Pose X/Y`, botón `2-1-¡YA!` y visor 1:1
│                       ├── StageEditorScreen.kt   # Coordinador del editor visual de escenario en 3 columnas (60 FPS) + `Escena .json/.xml` + confirmaciones eliminar/vaciar escena + multicámara
│                       ├── stage/                 # Subcomponentes modulares del editor de escenario
│                       │   ├── StageLiveTransformState.kt # Estado en vivo 60Hz aislado para entidades y ranura de cámara activa (`resolveCameraSlotPreviewCenter`)
│                       │   ├── StageLayersPanel.kt    # Panel izquierdo con capa `Cámara (.lua)` (ranuras + modo), `Escena .json/.xml`, vaciar/eliminar capa, ayuda `?` y `LazyColumn`
│                       │   ├── StageCanvasPreview.kt  # Coordinador del lienzo 16:9 interactivo que enlaza barras, gestos y dibujado desde `stage/canvas/*`
│                       │   ├── canvas/                # Subcomponentes modulares de `StageCanvasPreview`
│                       │   │   ├── StageCanvasBars.kt     # Barra superior (coordenadas, rejilla, vista 0.68x, bloqueo) y barra inferior de acciones rápidas
│                       │   │   ├── StageCanvasGestures.kt # Modificador `stageCanvasPointerGestures`: arrastre, pellizco zoom/escala, asa de esquina y hit-test inverso
│                       │   │   └── StageCanvasRenderer.kt # Rutinas `DrawScope`: rejilla, entidades/sprites Sparrow con culling, cámaras secundarias y viñeta recortada
│                       │   ├── StageCameraInspector.kt# Coordinador del Inspector Multicámara (`Cam 0..3+`, `+ Cam`, borrar `Cam 3+` y selector de pestañas)
│                       │   ├── camera/                # Pestañas y utilidades compartidas del Inspector Multicámara
│                       │   │   ├── CameraInspectorShared.kt # Constantes (`CAMERA_TARGET_OPTIONS`, paleta viñeta), helpers HEX/color y chips reutilizables
│                       │   │   ├── CameraSlotFovTab.kt      # Pestaña 0: Ranura/objetivo, FOV/Zoom, coordenadas, paso en px, cruceta y encuadre rápido
│                       │   │   ├── CameraModeChartTab.kt    # Pestaña 1: Acceso a `camera_system.lua`, modo (`fixed`/`sections`/`beats`), suavizado y clamping al fondo
│                       │   │   └── CameraVignetteTab.kt     # Pestaña 2: Viñeta lateral (activar, colores preset/HEX, alpha, ancho, pulso y Escenario/HUD)
│                       │   └── StageEntityInspector.kt# Inspector de entidad: rol 2x2, cruceta 1/10/35px, sliders, flipX y `Eliminar capa de la escena`
│                       ├── ScriptStudioScreen.kt  # Editor Lua/TS/JS con números de línea (`CodeEditorWithLineNumbers`), validación Rust y acceso al Asistente IA
│                       ├── ScriptAiAssistantScreen.kt # Pantalla dedicada del Asistente IA (chat SSE OpenRouter, selector modelos, System Prompt y Skills .md)
│                       ├── HotCompileScreen.kt    # Pantalla de carga con barra y círculo determinados (`0%–100%`) + fase en vivo
│                       ├── AudioAdaptScreen.kt    # Pantalla independiente pre-gameplay: hardware/AAudio, EBU R128 + FFT 5 bandas y plan DSP (Ruta 32f, Amplitud, Crossfeed, Lookahead)
│                       ├── GameplayScreen.kt      # Coordinador jugable 60 FPS (`withFrameNanos`) sobre `GameplayVulkanSurface` (Vulkan 1.1+), `GameplayGlesSurface` (GLES 3.0->2.0) o Canvas 2D con ajuste uniforme 20:9/21:9 y soporte `.mp4`
│                       └── gameplay/              # Submódulos especializados de `GameplayScreen`
│                           ├── ArrowPaletteExtractor.kt    # Extractor de paleta dominante por carril de flechas para teñir *Note Splash* y acentos HUD
│                           ├── GameplayDialogueOverlay.kt  # Overlay opcional pre-canción estilo FNF (máquina de escribir, íconos, cajas, cámara al hablante y botón Saltar)
│                           ├── GameplayVideoOverlay.kt     # Capa Canvas 2D (`TextureView` + `Matrix`) + botón discreto **Saltar video** en las 3 capas (compartida con Vulkan)
│                           ├── GameplayRenderPrimitives.kt # Pools sin GC, `GameplayTouchMaskState`, instancias de Note Splash animado y geometría de carriles
│                           ├── GameplayScenePainter.kt     # Trazado 16:9 unificado compartido por `GameplayGlesRenderer` y `GameplayVulkanRenderer`
│                           ├── GameplayGlesRenderer.kt     # Renderizador GPU por lotes OpenGL ES 3.0 -> 2.0 + Note Splashes animados + quad OES de video + `GlRenderSnapshot` (`renderLock`)
│                           ├── GameplayVulkanRenderer.kt   # Renderizador nativo Vulkan 1.1 conectado a `VulkanSurfaceHost`, `VulkanTextureCache` y `GameplayScenePainter`
│                           ├── GameplayWorldRenderer.kt    # Renderizador de respaldo Canvas 2D (escena fit 16:9 centrado, omite fondos bajo video capa 0, foco Game Over, notas y Note Splashes animados)
│                           ├── GameplayTouchOverlay.kt     # Entrada multi-touch de 4 carriles alineada 1:1 en pantallas anchas (desactivada durante video bloqueante/diálogo/pausa/fin/Game Over)
│                           └── GameplayHudOverlay.kt       # HUD SVG, barra de vida personalizada `.png/.svg` con cavidad/colores/offset/alpha, Game Over, Debug RAM/FPS y Pausa Debug
│
├── skills/beatforge_ai/                 # Skills modulares `.md` incluidos en assets Android para el Asistente IA
│   ├── 01_scripting_api/SKILL.md        # Callbacks, Watchdog, HUD/FX, audio, tweens, timers y objetos dinámicos
│   ├── 02_psych_migration/SKILL.md      # Guía de traducción Psych Engine -> FunkyAnvil Mobile
│   ├── 03_stage_sprites_camera/SKILL.md # Lienzo 1280×720, sprites, animaciones/RAM y multicámara
│   ├── 04_chart_events_dev_api/SKILL.md # Chart, bloques protegidos, countdown 2-1-¡YA! y API de desarrollo
│   └── 05_web_search_tools/SKILL.md     # Guía de `web_search` (DuckDuckGo HTML), `read_webpage` (Readability4J) y defensa anti-inyección
│
├── sdk/                                 # Recursos y SDK para creadores de mods y pruebas locales
│   ├── assets/arrows/                   # Flechas SVG originales libres de derechos (`left`, `down`, `up`, `right`, `hurt_x`)
│   ├── samples/                         # Scripts de muestra (.lua, .ts, .js)
│   └── ts/src/
│       ├── beatforge-sdk.d.ts           # Tipado TypeScript oficial del API completo (incl. `setStageScene`, `setHealthBar*`, `switchCamera`, `setCameraVignette`, `playVideo`, `triggerGameOver`, `noteType`)
│       ├── engine-tools.ts              # Validación, Semanas/Escenas, `CURRENT_DEV_API_VERSION = 3`, actualizador Release, búsqueda web segura, Note Splashes/Barra de vida, Vanilla `.mod` y `BFGP` v2
│       └── engine-tools.test.ts         # Suite de pruebas unitarias ejecutables con `npx tsx --test`
│
├── branding/                            # Recursos gráficos vectoriales maestros e íconos PNG de tienda/miniatura
│   ├── generate_pngs.mjs                # Conversor automático SVG -> PNG (resvg-js) para Android y tiendas
│   ├── svg/                             # Fuentes vectoriales (.svg): icono, redondo, foreground/background/monochrome, banner y miniatura
│   └── png/                             # PNGs listos para Uptodown/tiendas (512, 1024, banner 1024x500) y miniaturas (1280x720, 640x360)
│
└── Documentación raíz
    ├── CHANGELOG.md                     # Historial oficial de lanzamientos (`v1.1.0`, incluido en APK y GitHub Releases)
    ├── README.md
    ├── ROADMAP.md
    ├── STRUCTURE.md
    ├── AI_CONTEXT.md
    ├── AGENTS.md
    └── README_AI.md
```
