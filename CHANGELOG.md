# Changelog — FunkyAnvil Mobile

Historial oficial de lanzamientos y novedades de **FunkyAnvil Mobile**.

---

## v1.1.0 — Vulkan 1.1+, Semanas Multi-Canción, Escenas por Canción, UI Flutter 3.50.3, Note Splashes, Barra de Vida y Video `.mp4`

Versión **v1.1.0** en desarrollo con **soporte real Vulkan 1.1+ nativo en Rust** (bloqueando hardware 1.0 con respaldo automático a OpenGL ES 3.0 → 2.0 → Canvas 2D), **Semanas con múltiples canciones**, **múltiples escenas independientes por canción** (con cambios de escenario en vivo), **migración a Flutter `3.50.3` / Dart `3.14.3`** del menú de **Proyectos / Lobby** y todas las **pantallas e indicadores de carga y compilación Rust** (`Boot`, `ProjectLoading`, `HotCompile`, `AudioAdapt` + `Audio / Semanas / Escenas`), **Note Splashes animados**, **Barras de Vida Personalizadas**, **video animaciones `.mp4`**, fidelidad visual al importar mods externos, pantallas ultra-anchas, diálogos opcionales y búsqueda web segura para el Asistente IA.

### Soporte Real Vulkan 1.1+ (`0x00401000`) y Renderizador Nativo en Rust (`ash`)
- **Validación estricta de versión mínima Vulkan 1.1 (`pulse_core::gfx_backend` + `probe.rs` + `VulkanProbeBridge.kt`)**:
  - Sondea dinámicamente `libvulkan.so` mediante `ash` (`0.38.0`, licencia permisiva MIT/Apache-2.0) verificando que el driver y dispositivo físico reporten **Vulkan 1.1 o superior (`>= 0x00401000`)**.
  - Si un teléfono solo expone Vulkan 1.0 o presenta drivers incompletos, **bloquea Vulkan de forma segura** manteniendo activos **OpenGL ES 3.0 → OpenGL ES 2.0 → Canvas 2D** sin obligar a usar Vulkan.
- **Pipeline 2D Vulkan 1.1 nativo en Rust (`pulse_android/src/vulkan/*` + `vulkan_ops.rs` + `GameplayVulkanRenderer.kt`)**:
  - Renderizador Vulkan 1.1 conectado por JNI sobre `ANativeWindow` (`VulkanSurfaceHost.kt`), generación pura en Rust de shaders SPIR-V (`spirv.rs`), caché GPU de texturas (`VulkanTextureCache.kt`) y trazado 16:9 unificado compartido con GLES (`GameplayScenePainter.kt`).
  - Mantiene reproducción por capas de **video animaciones `.mp4`** (`GameplayCanvas2dVideoHost`) y descenso automático en tiempo de ejecución hacia **OpenGL ES 3.0 / 2.0 / Canvas 2D** si ocurriera cualquier fallo de superficie o swapchain.

### Migración a Flutter `3.50.3` de Inicio (`Hub`), Editor de `Chart`, Diálogos, Lobby y Pantallas de Carga
- **`HubScreen` (`/flutter_ui/lib/screens/hub_screen.dart`)**:
  - Migración completa a Flutter de **Inicio (`Configuración del Mod`)**, insignia `API v3`, controles táctiles, deslizadores de velocidad/offset, métricas rápidas, selector de backend gráfico (**`Vulkan 1.1` / `GLES 3.0` / `GLES 2.0` / `Canvas 2D`**), accesos a los editores y botones **`Skin de Flechas`** / **`Jugar Mod`**.
- **`ChartScreen` (`/flutter_ui/lib/screens/chart_screen.dart` + `/flutter_ui/lib/widgets/chart/*`)**:
  - Editor DAW continuo de 8 carriles (`Oponente` + `Jugador`) en Flutter con estelas sustain entre secciones, selector de cámara (`Auto / Cam N`) por sección, columna interactiva `#` para cues/eventos, barra superior de transporte y canal en vivo **`pushChartPlayhead` a 60 Hz** (`ValueNotifier`) sin reconstruir filas.
- **`DialogueEditorDialog`, `DialoguePortraitsDialog` y `DialogueBubbleDialog` (`/flutter_ui/lib/widgets/dialogue/*`)**:
  - Ventanas modales en Flutter para diálogos previos opcionales (Psych, V-Slice, Codename), retratos y **burbujas de diálogo personalizadas**, reemplazando la fila fija que recortaba `Exportar` / `Limpiar` por una barra **`Wrap` adaptativa**, altura responsive ante teclado en modo apaisado y formulario con scroll independiente.
- **`ProjectsScreen` (Lobby + Gestor en Flutter `/flutter_ui/lib/screens/projects_screen.dart`)**:
  - Reemplaza tanto el menú inicial al arranque (`!hasSelectedProject`) como la pestaña **Proyectos** dentro del estudio, mostrando la **insignia de capacidades GPU** (`Vulkan 1.1+` / `GLES 3.0`), acceso rápido al **Changelog (`v1.1.0`)**, importación/exportación **Vanilla `.mod`** y creación/duplicación/eliminación de mods con diálogo `Crear Nuevo Proyecto` adaptable a teclado apaisado sin desbordamiento (`scrollable: true` y campos en fila compacta).
- **Diálogos Modales Migrados a Flutter (`Changelog`, `2 · 1 · ¡YA!`, `Íconos / Barra de Vida` y `Skin de Flechas / Splashes`)**:
  - **`ChangelogWelcomeDialog`**: cartel inicial de novedades (`CHANGELOG.md`) y búsqueda manual de actualizaciones en Release.
  - **`CountdownAssetsDialog`**: configuración independiente de los 3 pasos (`2`, `1`, `¡YA!`) con recorte Sparrow en vivo, `.xml` opcional y prueba de voz/SFX.
  - **`CharacterIconsDialog`**: vista previa proporcional de barra de vida (`.png`/`.svg` + insets), colores Override/por personaje, 3 slots de ícono (`Normal`, `<20%`, `>80%`) y recortador interactivo de hojas `iconGrid`.
  - **`ArrowSkinDialog`**: importación `NOTE_assets.png + .xml`, 4 flechas SVG + `Nota X`, y editor + vista previa animada en vivo de **Note Splashes** (Psych/Codename/V-Slice/Animate) incluso sobre pantallas Compose vía `activeRoute = "modal_only"`.
- **Pantallas de Carga e Indicadores del Compilador Rust en Flutter**:
  - **`BootLoadingScreen`**: arranque inicial del núcleo Rust + AAudio y sondeo GPU.
  - **`ProjectLoadingScreen`**: progreso real por hitos al abrir, crear o importar un proyecto (`Proyecto → Personajes → Gráficos`).
  - **`HotCompileScreen` + `ForgeHammerAnvilCanvas` (`/flutter_ui/lib/widgets/forge_anvil_visual.dart`)**: pantalla de compilación en caliente rediseñada con **animación vectorial nativa en Flutter/Dart de martillo golpeando yunque con chispas dinámicas, onda de impacto, brillo de forja e hitos `0%–100%`** (`Imágenes → Eventos → Música → Listo`).
  - **`AudioAdaptScreen`**: calibrador acústico post-compilación en Flutter mostrando la ruta AAudio, analizador espectral de 5 bandas y el plan DSP `Biquad` + `Lookahead`.
- **Host unificado `StudioFlutterHost` (`StudioFlutterAttachmentTracker` + `activeRoute`)**:
  - Evita carreras de adjuntado/desadjuntado de `FlutterView` al cambiar entre vistas Compose y pantallas Flutter mediante un único host sincronizado por `MethodChannel("com.funkyanvil.mobile/studio")` (`FlutterPopupEnvelopeBuilder.kt`).

### Burbujas de Diálogo Personalizadas (`.json` / `.xml` + `.png`/`.webp` + Atlas Sparrow `.xml`)
- **Compatibilidad multi-motor (`pulse_core/src/project/dialogue.rs` + `dialogue_ops.rs`)**:
  - Nuevo descriptor `DialogueBubbleAsset` y parser `parse_dialogue_bubble_str()` compatible con **Psych Engine** (`speech_bubble.json`), **V-Slice** (`dialogue/boxes/*.json` con `offsets`, `text`, `animations` y `scale`) y **Codename Engine** (`<dialoguebox>` / `<box>` XML con animaciones `-open` y `-loop`).
  - Importación guiada desde **Chart → Diálogos → `Burbuja`** (`DialogueBubbleDialog`) para cargar el descriptor `.json`/`.xml`, hoja `.png`/`.webp` y atlas Sparrow `.xml` (o autodetectarlo al importar diálogo), manteniendo empaquetado portátil **Vanilla `.mod`** y limpieza automática de activos huérfanos.
- **Renderizado animado en vivo en Gameplay (`GameplayDialogueOverlay.kt` + `StudioBitmapLoader.kt`)**:
  - Reproduce la secuencia **`open` → `loop`** emparejada por `boxState` (`normal`, `angry`, `thought`, `shouting`), respetando `flipX`, `noAntialiasing`, `scale` y `textOffsetX`/`textOffsetY` con respaldo automático al cuadro estilizado nativo si no hay hoja cargada.

### Semanas Multi-Canción (`WeekSong`) y Escenas Completas Independientes
- **Creación de Escenas Completas (Chart + Canción aparte + Escenario limpio)**:
  - `WeekSong::new_blank` inicializa automáticamente cada nueva canción/escena de la Semana con su propio **chart limpio** (`1` sección vacía lista para editar), su propio grupo de **3 pistas de audio** y su **Escena 1 en blanco**.
  - Tanto en **Audio → Semana / Escenas** (`WeekSongsPanel`, `SongScenesPanel`), **Chart** (`ChartToolsPanel`) como **Escenario** (`StageEditorScreen` + `WeekScenesEditorDelegate`), puedes crear en un toque una **Nueva Escena Completa (Chart + Música aparte)** y elegir destino inmediato (`Ir al Chart`, `Ir a Poner Música`, `Ir al Escenario` o `Quedarse aquí`).
- **Gestión completa de canciones dentro de la Semana**: Desde la pestaña **Semana (N)** en Música/Audio puedes agregar nuevas canciones, cambiar la canción activa para editar su chart, pistas de audio, scripts, diálogos, videos `.mp4` y escenas de forma aislada, duplicar canciones, reordenarlas o eliminarlas.
- **Modo Individual vs Semana Completa**:
  - **`Jugar Canción`**: compila y reproduce únicamente la canción seleccionada actualmente.
  - **`Jugar Semana`**: inicia desde la primera canción de la semana y avanza canción por canción mediante el botón **`Siguiente Canción (X/N)`** en la pantalla de Resultados, acumulando puntaje y fallos totales de la semana.

### Múltiples Escenas por Canción (`SongStageScene`) y Cambio en Vivo
- **Varias escenas asociadas a cada música**: Cada canción puede tener 1 o más escenas propias (`StageScene`). Desde la barra superior de **Escena** o la pestaña **Escenas (M)** en Flutter puedes crear una **escena en blanco desde cero**, **copiar/duplicar** una escena existente con todos sus sprites y cámaras, renombrarla, cambiar la escena activa de edición o eliminar escenas sobrantes.
- **Cambio de escenario en medio de una canción**:
  - Soporta eventos directos de chart (**`"Change Scene"`**, **`"Cambiar Escena"`**, **`"Set Stage Scene"`** y **`"Stage Scene"`**) y la nueva función de script **`setStageScene(target)`** en **Lua 5.4, TypeScript y JavaScript**.
  - Hot Compile (`MANIFEST_SCHEMA_VERSION = 10`) precompila las texturas de todas las escenas con claves aisladas **`sc_{hash:08x}__{entity_id}`** para evitar colisiones y cambiar de escenario al instante durante gameplay mediante el bit **`14`** de `masks` en **`BFGP` v2** y `nativeGetGameplayActiveSceneJson`.

### Rediseño Progresivo en Flutter `3.50.3` / Dart `3.14.3` (`Add-to-App`)
- **Primer módulo embebido en `StudioScreen.Audio` (`StudioFlutterHost` + `/flutter_ui`)**:
  - Nueva interfaz **Audio / Semanas / Escenas** escrita en **Flutter `3.50.3` / Dart `3.14.3`** sobre `FlutterTextureView` y `MethodChannel("com.funkyanvil.mobile/studio")`, manteniendo la estética oscura con bordes ámbar/esmeralda del estudio y reduciendo la fricción visual del mezclador de 1–3 pistas (forma de onda interactiva, Adaptador Acústico Rust DSP, volumen, bajar al fallar, silencio y `Voces 2-1-¡YA!`).
  - Las pantallas existentes en Jetpack Compose se conservan intactas y futuras renovaciones visuales migrarán de forma progresiva hacia `/flutter_ui`.

### API de Desarrollo v3, Pruebas Reales SDK TS y GitHub Actions
- **`CURRENT_DEV_API_VERSION = 3`**: Nuevo nivel oficial de capacidades del motor (`Pulse Core` + `Pulse Scripting` + `SDK TS`).
- **Depuración de pruebas reales en `/sdk/ts`**: Se eliminaron las pruebas simuladas redundantes que duplicaban modelos de Rust/Kotlin en TypeScript, dejando la suite real (`11` pruebas ejecutables en `engine-tools.test.ts`: validación de scripts, `chart.json`, animaciones/offsets, `StageCamera`, **burbujas de diálogo Psych/V-Slice/Codename**, paquete `BFGP` v2, SemVer Release y limpieza anti-SSRF/anti-prompt-injection) complementada con tests nativos en **Rust** (`#[cfg(test)]`) y **Flutter** (`flutter test`).
- **Workflows Debug y Release actualizados**: Ambos workflows (`.github/workflows/build-apk.yml` y `build-release-apk.yml`) configuran **Flutter `3.50.3`** (`subosito/flutter-action@v2`), usan el espejo oficial de Google Maven Central (`maven-central.storage-download.googleapis.com`) junto a reintentos Gradle `--max-workers=2` para mitigar errores HTTP `429` de Maven Central, y ejecutan `flutter pub get`, `flutter analyze` y `flutter test` antes de compilar los APKs de 32 bits (`armeabi-v7a`), 64 bits (`arm64-v8a`) y `universal`.

### Note Splashes Animados (Psych, Codename, V-Slice y Adobe Animate)
- **Compatibilidad automática multi-motor (`splash_skin.rs` + `ArrowSkinDialog`)**:
  - Importa hojas `.png`/`.webp`/`.astc` junto a su atlas Sparrow **`.xml`**, **TexturePacker `.json`** o **Adobe Animate (`Animation.json` + `spritemap1.json`)** desde **Skins de Flechas (`ArrowSkinDialog`)**.
  - Lee opcionalmente descriptores nativos de **Psych Engine** (`splashSkins/*.json/.txt`), **Codename Engine** (`data/splashes/*.xml` `<splashes>`) y **V-Slice** (`data/notestyles/*.json` bloque `noteSplash`).
  - Detecta automáticamente si la hoja está en **escala de grises** (para teñirse al color del carril) o si ya viene **precoloreada**, soporta múltiples variantes aleatorias/rotativas por dirección, conserva el SVG vectorial original como respaldo y ofrece controles en vivo de **FPS, Escala, Alfa, Offset X/Y, tintado por carril y suavizado**.
  - Compilación incremental en **Hot Compile (`MANIFEST_SCHEMA_VERSION = 8`)**, empaquetado portátil **Vanilla `.mod`** (`assets/splashes/`) y renderizado acelerado en **OpenGL ES 3.0/2.0** (`GameplayGlesRenderer`) y **Canvas 2D** (`GameplayWorldRenderer`).

### Barra de Vida Personalizada + Comandos en `pulse_scripting`
- **Marcos `.png` / `.webp` / `.astc` / `.svg` con detección automática de cavidad**:
  - Importa un marco de barra de vida personalizado desde **Sprites → Íconos / Vida** (`CharacterIconsDialog`), conservando su proporción real sin deformaciones.
  - Rust analiza automáticamente los bordes transparentes de la barra raster (`detect_health_bar_fill_insets`) para ajustar exactamente el relleno interior de Rival y Jugador, o restaurar el `.svg` original en un toque.
- **Colores por Personaje y Prioridad Inteligente**:
  - Soporta `healthbar_colors` desde descriptores `.json`/`.xml` (`StageEntity.healthbar_color`), selector/override manual por proyecto y actualización en vivo al cambiar de personaje con `setActiveCharacter` o `swapEntity`.
- **Nuevos Comandos de Scripting (Lua 5.4 / TypeScript / JavaScript)**:
  - `setHealthBarColors(opponentColor, playerColor)` (acepta `#RRGGBB`, `[r, g, b]` o enteros `0xRRGGBB`)
  - `setHealthBarVisible(visible)` / `getHealthBarVisible()`
  - `setHealthBarOffset(x, y)` / `getHealthBarOffsetX()` / `getHealthBarOffsetY()`
  - `setHealthBarAlpha(alpha)` / `getHealthBarAlpha()`
  - `tweenHealthBarOffset(tag, targetX, targetY, durationSec, ease)`
  - Sincronizados a 60 FPS sin basura en memoria dentro del paquete binario **`BFGP` v2** (`masks` bit `1 << 22`, 21 bytes).

### Video Animaciones `.mp4` (Paso 1 y Paso 2 — Intro, Clips en Canción y Outro)
- **Paso 1 — Intro pre-canción, inicio en `0:00` y Outro post-canción**:
  - Desde **Chart → Videos .mp4 (Intro/Clips/Outro)** (`VideoCutscenesDialog`) puedes importar clips `.mp4` para **Intro** (se reproduce antes de los diálogos y la cuenta regresiva **2 · 1 · ¡YA!**), **Outro** (al finalizar la canción antes de mostrar los resultados) o lanzar cualquier clip justo al comenzar la música (**`0:00`**).
  - Almacenamiento limpio en `filesDir/projects/<id>/assets/videos/`, recolección automática de huérfanos, duplicación de proyectos y empaquetado portátil **Vanilla `.mod`** en modo **Raw** sin inflar ni recomprimir el video.
- **Paso 2 — Videos en momentos exactos de la canción, Scripts y 3 capas GPU/Canvas**:
  - Nueva pestaña **`Video`** en el menú de pasos **`#`** del Chart (`CueVideoTab`) y API nativa para **Lua 5.4 / TypeScript / JavaScript** (`playVideo(clipId, layer?, pauseSong?, muteAudio?, loopClip?, skipAllowed?)`, `stopVideo()`, `preloadVideo(clipId)`, `isVideoPlaying()`).
  - **Precarga anticipada (`4000 ms`)**, audio del video mezclable con la canción o con **pausa sincronizada de música y notas (`pause_song`)**, volumen independiente, silenciado, bucle, botón **Saltar video** opcional, ajuste `16:9` y **3 capas de renderizado**: **`Fondo`** (detrás de personajes), **`Sobre Escena`** (encima de personajes, debajo del HUD) y **`Sobre HUD`** (pantalla completa sobre todo).
  - Reproducción acelerada por hardware (`MediaPlayer` + `SurfaceTexture`) tanto en **OpenGL ES 3.0 / 2.0** (`GlesVideoQuadDrawer` cero copias `GL_TEXTURE_EXTERNAL_OES`) como en **Canvas 2D** (`GameplayVideoOverlay` con `TextureView`).

### Diálogos Previos a la Canción (Opcional — Psych, V-Slice y Codename)
- **Totalmente opcional por canción**: Desactivado por defecto (`enabled = false`); si no se habilita o no hay líneas válidas, la partida inicia directamente con la cuenta regresiva **2 · 1 · ¡YA!**.
- **Importación y exportación multi-motor**: Compatible automáticamente con **`dialogue.json`** (Psych Engine y V-Slice), **`dialogue.xml`** (Codename Engine) y edición/creación manual completa desde **Chart -> Diálogos** (con exportación compatible a `.json`).
- **Presentación en Gameplay sincronizada con Rust**: Retiene la música y el conteo hasta terminar o saltar el diálogo, enfoca suavemente la cámara según el lado del hablante (*Izquierda / Centro / Derecha*), muestra ícono del personaje y estilos de caja (`normal`, `angry`, `thought`, `shouting`) con efecto máquina de escribir, toque para completar/avanzar y botón opcional **Saltar diálogo**.

### Descriptores de Personajes y Escenarios (Psych, V-Slice y Codename)
- **Orientación `flip_x` / `flipX` / `isPlayer` fiel por rol**: Se corrigió el volteo invertido de personajes del jugador (`bf.json` / `bf.xml`) al asignarlos al slot `Jugador` o `Enemigo`, respetando el atributo `isPlayer` de Codename Engine y la convención de Psych / V-Slice sin doble inversión en animaciones ni offsets horizontales.
- **Origen y offsets en V-Slice sin teletransportes**: El campo raíz `offsets` en descriptores V-Slice ahora se aplica como desplazamiento relativo al ancla del escenario (evitando enviar al personaje a la esquina `(0, 0)`), y las coordenadas del escenario con origen en los pies se alinean con las dimensiones reales del sprite.
- **Preservación de anclas manuales y `stage.json` / `stage.xml`**: Aplicar un descriptor de personaje ya no sobrescribe la posición elegida manualmente o definida por el escenario con anclas predeterminadas, ni acumula desplazamientos al reimportar texturas o atlas.

### Renderizado Gameplay en Pantallas Anchas (20:9 / 21:9)
- **Escalado uniforme `16:9` centrado en OpenGL ES y Canvas 2D**: `GameplayGlesRenderer.kt`, `GameplayScreen.kt` y `GameplayWorldRenderer.kt` ahora calculan una escala uniforme única con centrado horizontal/vertical (`fit`), eliminando el estiramiento horizontal de personajes, escenarios, receptores, notas, *splashes*, sacudida de cámara y textos dinámicos en dispositivos 20:9 y 21:9.
- **Zonas táctiles alineadas 1:1 con las flechas**: Se actualizó `GameplayTouchOverlay.kt` para que las áreas táctiles del modo *Tocar Flechas* coincidan exactamente con las posiciones centradas de los receptores en pantallas ultra-anchas, manteniendo la viñeta lateral y los flashes a pantalla completa.

### Asistente IA con Búsqueda Web Segura (`DuckDuckGo HTML` + `Readability4J` + `SKILL.md`)
- **Dos herramientas web en `AiPatchEngine` (`web_search` + `read_webpage`)**: El Asistente IA puede buscar información técnica mediante **DuckDuckGo HTML** (con soporte de endpoint personalizado desde *Configuración y Skills* y respaldo automático DuckDuckGo Lite), inspeccionar títulos/resúmenes limpios de anuncios (`/y.js`) y abrir enlaces concretos con **`read_webpage`**, eliminando anuncios, menús, scripts e imágenes mediante **Readability4J** y **Jsoup** para entregar texto técnico paginable (`start_char` / `max_chars`).
- **Defensa multicapa contra *Prompt Injection* y acceso a redes internas (`AiPromptInjectionGuard`)**: Bloquea esquemas inseguros y direcciones privadas/locales en DNS y redirecciones, elimina nodos DOM/CSS ocultos (`display:none`, `opacity:0`, `font-size:0`, comentarios, `aria-hidden`), limpia caracteres Unicode invisibles/BiDi y neutraliza instrucciones maliciosas aislando el texto externo en `<untrusted_web_data>`.
- **Nuevo Skill documentado (`skills/beatforge_ai/05_web_search_tools/SKILL.md`)**: Documenta el flujo `web_search` → `read_webpage`, paginación y reglas estrictas contra *prompt injection* para que la IA use correctamente sus nuevas herramientas desde `AiSkillsRepository` y `read_skill` (cubierto en `sdk/ts/src/engine-tools.test.ts`).
