# Roadmap — FunkyAnvil Mobile

Hoja de ruta técnica y de producto para **FunkyAnvil Mobile** (`v1.1.0`, namespace `com.funkyanvil.mobile`).

---

## Fase 1 — Núcleo Rust Modular, Audio AAudio Puro, UI Jetpack Compose y CI Manual 32/64 bits (Completada)

- [x] **Workspace Rust modular (`/engine`)** (`pulse_core`, `pulse_audio` con AAudio puro `dlopen`, `pulse_scripting` Lua 5.4 / `oxc` TS / QuickJS-NG y `pulse_android` JNI multi-arquitectura).
- [x] **Interfaz Android Nativa en Kotlin + Jetpack Compose (`/android`) + Asistente IA (`/skills/beatforge_ai/`)**: Editor DAW de Charts, Sprite Lab 1:1, Stage Editor 60 Hz multicámara, OpenGL ES 3.0→2.0, Asistente IA OpenRouter + DuckDuckGo seguro.
- [x] **SDK & Pruebas (`/sdk`)**: Contratos `.d.ts`, flechas SVG originales y suite `tsx --test`.
- [x] **Workflows GitHub Actions (`build-apk.yml` + `build-release-apk.yml`)**: Debug manual (`workflow_dispatch`, 2 APKs) + Release automático (`on: release: [published]`, 3 APKs + `CHANGELOG.md`).

---

## Fase 2 — Empaquetado de Mods, Notas Especiales, Game Over y Terreno GPU (Completada)

- [x] **Exportador e Importador de Paquetes `.mod` (Contenedor Vanilla + Zstd)**: Streaming 64 KB, conversión inteligente PNG→WebP lossless VP8L, deduplicación y FNV-1a 64-bit.
- [x] **Offsets por Frame, Centrado Universal de Sprites, Auto-Tamaño de Escenario y Skins `NOTE_assets`**: Descriptores Psych/V-Slice/Codename, centrado universal de spritesheets y flechas `Hurt`/`Instakill` X.
- [x] **Lobby Inicial de Proyectos, Game Over Interactivo y Pausa Debug**: `ProjectsScreen`, `ProjectLoadingScreen`, ciclo `DeathStart -> DeathLoop -> DeathConfirm` y métricas Debug en pausa.

---

## Fase 3 — Renderizador Acelerado GPU (OpenGL ES 2.0/3.x y Vulkan) y Comunidad

- [x] **Sistema Multicámara Profundo, Viñeta Lateral y Seguimiento Directo desde `chart.json`**: `Cam 0..3+`, Viñeta lateral en vivo y seguimiento de eventos `chart.json`.
- [x] **Editor Visual de Timeline `#`, `UI Blackout` Inicio → Fin y `stage_events.lua`**: Columna `#` interactiva de 6 pestañas.
- [x] **Renderizador GPU Activo por Defecto (`OpenGL ES 3.0` con Fallback a `OpenGL ES 2.0`)**: Escalado uniforme `16:9` en pantallas anchas `20:9 / 21:9` con áreas táctiles 1:1.
- [x] **Pipeline Vulkan 1.1+ Nativo en Rust (`ash` + `spirv.rs`) y Puerta Mínima 1.1 (`v1.1.0`)**: Sondeo real de Vulkan `>= 1.1` (`0x00401000`), bloqueo automático de dispositivos Vulkan 1.0 con fallback seguro a **OpenGL ES 3.0 → 2.0 → Canvas 2D**, y renderizador 2D acelerado en Rust con soporte `.mp4`.
- [ ] **Shaders Personalizados para Mods en GPU**: Permitir cargar shaders `.frag`/`.vert` personalizados desde scripts Lua/TS/JS sobre OpenGL ES y Vulkan.
- [ ] **Reproducción de SFX desde Scripts y Calibrador de Latencia AAudio**: API `playSound` y asistente rápido de golpeteo al ritmo para ajustar `audio_offset_ms`.

---

## Fase 4 — Distribución Oficial (`v1.0.0` → `v1.1.0`), Pulido Visual y Diálogos Opcionales (Completada)

- [x] **Perfil Release Optimizado (LTO + Strip + R8 + 3 APKs) (`v1.0.0`)** y **Buscador Automático de Actualizaciones solo en Release (`CHANGELOG.md`)**.
- [x] **Descriptores Fieles, Pantallas Anchas `20:9 / 21:9` y Diálogos Opcionales (`v1.1.0`)**.
- [x] **Video Animaciones `.mp4` — Paso 1 y Paso 2 (`v1.1.0`)**: Intro/Outro/Clips en canción con 3 capas GPU OES / Canvas 2D.
- [x] **Note Splashes Animados y Barra de Vida Personalizable (`v1.1.0`)**: Marcos `.png/.svg`, cavidad automática y API completa de barra de vida en Lua/TS/JS (`BFGP` `1 << 22`).

---

## Fase 5 — Semanas Multi-Canción, Múltiples Escenas y Rediseño Progresivo en Flutter `3.50.3` (`v1.1.0` — En Progreso)

- [x] **Semanas Multi-Canción (`WeekSong` en `ModProject.songs`) y Escenas Completas**:
  - Gestión completa de múltiples canciones/escenas completas en una Semana (`WeekSong::new_blank`, `week_ops.rs` + `WeekScenesEditorDelegate.kt`): cada nueva escena completa crea automáticamente su propio chart limpio, pistas de audio independientes y Escena 1 en blanco, con navegación directa hacia Chart, Música o Escenario.
  - Modo **`Jugar Canción`** (canción individual) y **`Jugar Semana`** (progresión continua desde canción 1 hasta N mediante **`Siguiente Canción (X/N)`** en Resultados con puntuación y fallos acumulados).
- [x] **Múltiples Sub-escenas por Canción (`SongStageScene`) y Cambio de Escenario en Vivo**:
  - Creación desde cero en blanco (`StageScene::blank()`), copia/duplicación, renombrado, cambio activo y eliminación de escenas por canción tanto desde la barra superior compacta de `StageEditorScreen` como desde Flutter.
  - Eventos de chart (`"Change Scene"` / `"Cambiar Escena"` / `"Set Stage Scene"` / `"Stage Scene"`) y script API **`setStageScene(target)`** (Lua/TS/JS) conectados con **`HotCompileManifest` v10** (claves aisladas `sc_{hash:08x}__{entity_id}`) y **`BFGP` v2 (`masks` bit `14`)** para intercambiar escenarios al instante sin recargar texturas.
  - **`CURRENT_DEV_API_VERSION = 3`** y empaquetado portátil **Vanilla `.mod`** completo para Semanas y Multi-Escenas.
- [x] **Burbujas de Diálogo Personalizadas (`DialogueBubbleAsset`)**:
  - Soporte multi-motor (**Psych `speech_bubble.json`**, **V-Slice `boxes/*.json`**, **Codename `<dialoguebox>`/`.xml`**) + `.png`/`.webp` + atlas Sparrow `.xml` con animación `open -> loop` en `GameplayDialogueOverlay.kt`, diálogo `DialogueBubbleDialog` en Flutter y empaquetado Vanilla `.mod`.
- [x] **Módulos UI en Flutter `3.50.3` / Dart `3.14.3` (Add-to-App `/flutter_ui`)**:
  - Integración híbrida en Gradle (`android/flutter_settings.gradle`) y host `StudioFlutterHost.kt` (`FlutterTextureView` + `StudioFlutterAttachmentTracker` + `MethodChannel("com.funkyanvil.mobile/studio")` con canal a 60 Hz `pushChartPlayhead`).
  - Rediseño completo en `flutter_ui/` de **`HubScreen`**, **`ChartScreen`** (DAW 8 carriles + `#` cues + hilo 60 Hz), **`DialogueEditorDialog` + `DialoguePortraitsDialog` + `DialogueBubbleDialog`** (barra `Wrap` sin recortes y tolerante a teclado apaisado), **`AudioMusicScreen`** (pestañas `Audio`, `Semana (N)` y `Escenas (M)`), **`ProjectsScreen`**, **`BootLoadingScreen`**, **`ProjectLoadingScreen`**, **`HotCompileScreen`** (**animación vectorial de martillo golpeando yunque** `ForgeHammerAnvilCanvas`) y **`AudioAdaptScreen`**, con pruebas reales en `sdk/ts` y `flutter test` integradas en GitHub Actions Debug y Release.
- [ ] **Migración Gradual de Editores y Popups Restantes al Estándar Flutter**:
  - Migrar progresivamente en futuros hitos `SpriteLabScreen`, `StageEditorScreen`, `ScriptStudioScreen` y los modales nativos restantes hacia `/flutter_ui` manteniendo intacto el rendimiento nativo de `GameplayScreen` (Vulkan 1.1+ / OpenGL ES 3.0→2.0 / Canvas 2D) y el motor Rust.
- [ ] **Iconos Adaptativos y Banner Horizontal Actualizados**:
  - Renovar recursos gráficos finales de tienda (`branding/`) con la identidad visual definitiva de **FunkyAnvil Mobile**.

