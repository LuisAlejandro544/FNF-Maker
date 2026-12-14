# Changelog — FunkyAnvil Mobile

Historial oficial de lanzamientos y novedades de **FunkyAnvil Mobile**.

---

## v1.1.0 — Semanas Multi-Canción, Múltiples Escenas, UI Flutter 3.50.3, Note Splashes, Barra de Vida, Video `.mp4` y Diálogos Opcionales

Versión **v1.1.0** en desarrollo con soporte jugable de **Semanas con múltiples canciones**, **múltiples escenas independientes por canción** (con cambios de escenario en vivo), el primer módulo de interfaz rediseñada en **Flutter `3.50.3` / Dart `3.14.3` (Add-to-App)**, **Note Splashes animados**, **Barras de Vida Personalizadas**, **video animaciones `.mp4`**, fidelidad visual al importar mods externos, pantallas ultra-anchas, diálogos opcionales y búsqueda web segura para el Asistente IA.

### Semanas Multi-Canción (`WeekSong`)
- **Gestión completa de canciones dentro de la Semana**: Desde la nueva pestaña **Semana (N)** en Música/Audio puedes agregar nuevas canciones, cambiar la canción activa para editar su chart, pistas de audio, scripts, diálogos, videos `.mp4` y escenas de forma aislada, duplicar canciones, reordenarlas o eliminarlas.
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

### API de Desarrollo v3 y GitHub Actions
- **`CURRENT_DEV_API_VERSION = 3`**: Nuevo nivel oficial de capacidades del motor (`Pulse Core` + `Pulse Scripting` + `SDK TS`).
- **Workflows Debug y Release actualizados**: Ambos workflows (`.github/workflows/build-apk.yml` y `build-release-apk.yml`) configuran **Flutter `3.50.3`** (`subosito/flutter-action@v2`) y ejecutan `flutter pub get`, `flutter analyze` y `flutter test` antes de compilar los APKs de 32 bits (`armeabi-v7a`), 64 bits (`arm64-v8a`) y `universal`.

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
- **Nuevo Skill documentado (`skills/beatforge_ai/05_web_search_tools/SKILL.md`)**: Documenta el flujo `web_search` → `read_webpage`, paginación y reglas estrictas contra *prompt injection* para que la IA use correctamente sus nuevas herramientas desde `AiSkillsRepository` y `read_skill` (con respaldo de **104 pruebas unitarias** en `sdk/ts`).
