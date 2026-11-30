# Changelog — FunkyAnvil Mobile

Historial oficial de lanzamientos y novedades de **FunkyAnvil Mobile**.

---

## v1.1.0 — Descriptores Fieles, Pantallas Anchas 20:9 / 21:9 y Diálogos Opcionales

Nueva versión **v1.1.0** enfocada en fidelidad visual al importar mods externos, proporciones exactas en teléfonos ultra-anchos y soporte opcional de diálogos previos a la canción.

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
