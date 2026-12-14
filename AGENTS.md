# AGENTS.md — Reglas para Agentes de IA y Colaboradores

Cualquier agente de programación o colaborador que modifique este repositorio **DEBE** respetar las siguientes reglas sin excepción:

---

## 1. Cascarón Web Intocable (`Hello World`)
- Mantén `/src/App.tsx` mostrando únicamente `Hello World` (con su `<title>` en `/index.html` y `metadata.json` intactos).
- **No** traslades pantallas del motor móvil ni simuladores complejos a React/Web a menos que el usuario lo solicite explícitamente.

## 2. Arquitectura Modular y Comentarios Explicativos
- Respeta la separación de responsabilidades entre **Rust** (motor puro), **Flutter Add-to-App** (pantallas nuevas/rediseñadas) y **Kotlin Jetpack Compose** (host Android y pantallas existentes):
  - `pulse_core`: lógica pura, estructuras de datos (`WeekSong`, `SongStageScene`, `StageScene::blank()`), parsers, optimización (`HotCompileManifest` v10, caché por escena `sc_{hash:08x}__{entity_id}`) y `CURRENT_DEV_API_VERSION = 3` (cero dependencias de UI o Android).
  - `pulse_audio`: decodificación y mezclador de audio en **Rust puro** (`rust_audio_backend.rs` vía `libaaudio.so`, sin C++ Oboe).
  - `pulse_scripting`: Lua 5.4, transpilador `oxc` TypeScript y QuickJS-NG (incl. `setStageScene(target)`).
  - `pulse_android`: `EngineSession` modular (incl. `editor_ops/week_ops.rs` y `BFGP` v2 bit `14` de cambio de escena en vivo) y puente JNI hacia `NativeEngineBridge.kt`.
  - `flutter_ui/`: módulo **Flutter `3.50.3` / Dart `3.14.3`** embebido vía Add-to-App (`android/flutter_settings.gradle` + `StudioFlutterHost.kt` con `FlutterTextureView` y `MethodChannel("com.funkyanvil.mobile/studio")`). Toda **nueva pantalla o rediseño visual** debe construirse de forma progresiva aquí (empezando por **Audio / Semanas Multi-Canción / Escenas por Canción**).
  - `android/.../ui/`: host Kotlin, popups modales y pantallas existentes en **Jetpack Compose + Material 3 + Material Icons Extended**; no reescribas pantallas Compose funcionales salvo cuando se solicite migrarlas o rediseñarlas en Flutter.
- Todo archivo de código nuevo o modificado debe incluir comentarios de cabecera claros (en español) explicando qué hace su lógica y propósito.
- No amontones controles en una sola pantalla: utiliza pantallas dedicadas (`flutter_ui/lib/screens/`, `android/.../screens/`) o ventanas modales (`popups/`).
- No cambies el diseño visual, la paleta (`StudioTheme.kt` / `studio_theme.dart`), los iconos ni la lógica existente que ya funciona salvo que el usuario lo pida o sea necesario para corregir un error.

## 3. Reglas Críticas de Android y Multi-Arquitectura (32 y 64 bits)
- **Soporte obligatorio de 32 y 64 bits**: Mantén `armeabi-v7a` y `arm64-v8a` en `android/app/build.gradle.kts` (`splits.abi`), `.cargo/config.toml` y `.github/workflows/build-apk.yml`.
- **Nunca usar `persist.sys.*`** ni propiedades privilegiadas del sistema Android.
- **No bloquear el hilo principal en Kotlin ni en Flutter**: Toda lectura/copia de archivos desde SAF (`Uri`), decodificación de Bitmaps o llamada JNI pesada debe ejecutarse con corrutinas en `Dispatchers.IO`, delegando a `flutter_ui` snapshots JSON ligeros vía `MethodChannel`.
- **No crear fallbacks en Kotlin ni Dart** que reemplacen el motor Rust; Kotlin y Flutter únicamente presentan la interfaz, selector SAF y pasarela JNI hacia Rust.
- **No omitir `cargo ndk` ni Flutter Add-to-App en Gradle**: `preBuild` debe compilar obligatoriamente `pulse_android` con `cargo ndk --platform 26`, y Gradle debe enlazar `:flutter` tras ejecutar `flutter pub get` en `flutter_ui/`.
- **`minSdk = 26`**: Verifica compatibilidad con Android 8.0+ (API 26+, con AAudio y WebP lossless nativos) antes de añadir APIs nuevas de Android o NDK (mantener el reloj de respaldo en Rust en `rust_audio_backend.rs` por seguridad ante emuladores o hardware que rechace AAudio).

## 4. Política de Dependencias y Propiedad Intelectual
- **Solo licencias permisivas** (MIT, Apache-2.0, BSD, Zlib, ISC, Unlicense). **Prohibido** añadir dependencias GPL, LGPL, AGPL, MPL-2.0 (como `symphonia`) o licencias que obliguen a abrir código / atribución restrictiva.
- **Cero nombres o assets protegidos por derechos de autor** en archivos, clases, paquetes o recursos.
- **Sin soluciones improvisadas sin dependencias** cuando existe una librería estándar confiable y permisiva que resuelva el problema al 100%.

## 5. Flujo de GitHub Actions
- `.github/workflows/build-apk.yml` debe activarse **únicamente de forma manual (`workflow_dispatch`)**. No añadas triggers `push` ni `pull_request`.
  - Debe configurar **Flutter `3.50.3` (Dart `3.14.3`)** y ejecutar `flutter pub get`, `flutter analyze` y `flutter test` en `flutter_ui` antes de Gradle, mantener caché de Flutter, Rust, `cargo-ndk` y Gradle, ejecutar `cargo test --workspace`, compilar `assembleDebug` y subir **2 artefactos separados**:
    - `FunkyAnvilMobile-64bit-arm64-v8a-Debug`
    - `FunkyAnvilMobile-32bit-armeabi-v7a-Debug`
- `.github/workflows/build-release-apk.yml` debe activarse **únicamente al publicar un Release (`on: release: types: [published]`)**, ejecutar igualmente `flutter pub get`/`analyze`/`test` + `cargo test --workspace`, y subir directamente a los Assets del Release los **3 APKs optimizados** (`arm64-v8a`, `armeabi-v7a` y `universal`) junto con `CHANGELOG.md`.

## 6. Verificación y Honestidad Técnica
- En este entorno web sin `rustc`, `flutter` ni Android SDK, verifica siempre:
  1. Pruebas del SDK TypeScript: `npx --yes tsx --test sdk/ts/src/engine-tools.test.ts`
  2. Compilación y lint web (`compile_applet` + `lint_applet`).
- Al tocar APIs de Rust (`oxc_*`, `rquickjs`, `mlua`, `jni`, `resvg`) o Flutter/Dart (`3.50.3` / `3.14.3`), verifica las firmas exactas contra documentación oficial o el tarball correspondiente.
- Reporta honestamente qué se verificó localmente y qué requiere ejecutar manualmente el workflow de GitHub Actions para validación nativa ARM, Android y Flutter.
