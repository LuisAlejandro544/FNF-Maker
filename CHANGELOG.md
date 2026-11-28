# Changelog — FunkyAnvil Mobile

Historial oficial de lanzamientos y novedades de **FunkyAnvil Mobile**.

---

## v1.0.0 — Lanzamiento Inicial Oficial ("FunkyAnvil Mobile")

Primera versión estable **v1.0.0** de **FunkyAnvil Mobile**, el motor modular y estudio portátil de creación y reproducción de mods de ritmo para Android (32 y 64 bits) construido con **Rust + Kotlin Jetpack Compose + OpenGL ES**.

### Identidad, Distribución y Actualizaciones
- **Nueva identidad oficial: FunkyAnvil Mobile (`v1.0.0`)**: Rebranding completo de estudio y lanzador manteniendo compatibilidad total con proyectos previos.
- **Compilación Release Optimizada (3 APKs)**: Nuevo flujo automático de GitHub Actions al publicar un Release con LTO + strip en Rust, optimización R8/ShrinkResources en Android y entrega directa de **3 APKs**: `arm64-v8a` (64 bits), `armeabi-v7a` (32 bits) y `universal`.
- **Buscador Automático de Actualizaciones (solo en APK Release)**: Comprueba automáticamente nuevos lanzamientos estables en GitHub Releases (ignorando *pre-releases*, borradores y versiones iguales o anteriores), selecciona el APK ideal para tu arquitectura (`arm64-v8a`, `armeabi-v7a` o `universal`) y permite descargarlo e instalarlo desde la app.
- **Cartel de Novedades al Primer Inicio**: Presentación automática de las mejoras de cada versión conectada directamente con `CHANGELOG.md`.

### Motor Nativo, Gráficos GPU y Optimización RAM
- **Núcleo Rust Modular (`pulse_core`, `pulse_audio`, `pulse_scripting`, `pulse_android`)**: Cero dependencias con licencias restrictivas (100 % MIT / Apache-2.0 / BSD / Zlib) y cero C++ en el backend de audio.
- **Renderizado GPU OpenGL ES 3.0 por Defecto**: Pipeline por lotes con *fallback* automático a **OpenGL ES 2.0** y respaldo seguro en **Canvas 2D**, más sondeo de capacidades Vulkan.
- **Hot Compile Incremental v7**:
  - Pre-escalado `Lanczos3` ajustado a la resolución física real de tu pantalla y al zoom máximo de cámara.
  - Compresión **WebP sin pérdida (VP8L)**, dithering **Floyd-Steinberg `RGB_565`** para fondos opacos (50 % menos RAM/VRAM) y cuantización perceptual **`exoquant`** respetando *pixel-art*.
  - Paginación automática de mega-atlas (**Multi-Page Sparrow Splitting**, hasta 6 hojas) y recorte/deduplicación de frames con `crunch`.
  - Plan de ciclo de vida temporal (`4000 ms` de precarga anticipada en `Dispatchers.IO` y `1500 ms` de retiro con reciclaje diferido a 3 frames).
  - Caché multi-proyecto con desalojo LRU controlado por la cuota del sistema (`StorageManager`).

### Audio de Baja Latencia y Adaptador Acústico `f32`
- **Audio AAudio en Rust Puro (`libaaudio.so`)**: Streaming lock-free con buffer circular SPSC de `512 KB`, editor en PCM `i16` y caché binario `.bfaud` con picos de onda.
- **Adaptador Acústico Adaptativo `f32` por Bloques**:
  - Sondeo exacto de salida activa (`AAudio device_id` + `AudioDeviceInfo` para altavoz mono/estéreo, audífonos cableados, DAC USB y Bluetooth A2DP/LE).
  - Compensación automática de latencia Bluetooth/AAudio sumada de forma no destructiva al offset manual.
  - Análisis **EBU R128** (`ebur128`) + espectro de **5 bandas FFT** (`realfft`), remuestreo **`rubato`**, filtros **`biquad`**, anchura **Mid/Side + crossfeed**, limitador True Peak con **Lookahead O(1) de 4 ms** y dither **TPDF**.
- **Cuenta Regresiva BPM `2 · 1 · ¡YA!`**: Admite 3 sprites/XML independientes y 3 pistas de voz/SFX separadas con vista y audición previa.

### Editores Visuales y Gameplay
- **Lobby de Proyectos y Paquetes Portátiles `.mod` (Vanilla + Zstd)**: Importación y exportación comprimida con Zstandard, conversión inteligente PNG→WebP lossless, deduplicación y verificación FNV-1a 64-bit.
- **Editor Manual de Charts (8 Carriles)**: Hilo reproductor a 60 Hz (`Seguir`/`Libre`), colas *sustain* continuas incluso con cambios de BPM, notas especiales (`Hurt X`, `Instakill X`, `Dodge`, `Alt`, `No Anim`) y columna interactiva `#` con 5 pestañas de cues (`Visibilidad / Swap`, `Flash`, `Personajes`, `UI Blackout` hasta 600 s y `Cámara`).
- **Sprite Lab 1:1 y Escenario `1280×720`**: Importación de `.png`, `.webp`, `.astc`, Sparrow `.xml`, TexturePacker/Aseprite `.json` y Adobe Animate (`spritemap1.json` / `Animation.json`), centrado universal de poses (`Idle`, direcciones, `Miss`, `Death`), descriptores de personaje y escenario (Psych / V-Slice / Codename), calibrador `Offset Pose X/Y` en vivo y sistema multicámara (`Cam 0..3+`) con viñeta lateral reactiva al beat.
- **Gameplay Completo**: Barra de vida SVG (`resvg`) con íconos dinámicos, ratings vectoriales, *Note Splash*, Game Over interactivo (`DeathStart → DeathLoop → DeathConfirm`) y menú de Pausa Debug (Monitor RAM, FPS, Botplay, Práctica, Ocultar HUD).

### Scripting Sin Ataduras y Asistente IA
- **Lua 5.4 + TypeScript + JavaScript ES2022**: Transpilación TypeScript nativa dentro del teléfono con **`oxc`** (sin Node.js), ejecución en **`mlua`** y **`QuickJS-NG`**, caché pre-compilada (`.luac`/`.js`), *watchdog* real (`250 ms` / `25 ms`) y editor con números de línea y coloreado sintáctico.
- **Asistente IA Modular (OpenRouter SSE + Skills `.md`)**: Streaming en vivo, selector de modelos, System Prompt editable, lectura por rango de líneas, parches quirúrgicos (`patch_script`) e inspección de escenario sin enviar imágenes.
