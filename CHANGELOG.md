# Changelog — FunkyAnvil Mobile

Historial oficial de lanzamientos y novedades de **FunkyAnvil Mobile**.

---

## v1.1.0 — Corrección de Descriptores (.json / .xml) y Pantallas Anchas 20:9 / 21:9

Nueva versión **v1.1.0** enfocada en fidelidad visual al importar mods externos y proporciones exactas en teléfonos de relación ultra-ancha.

### Descriptores de Personajes y Escenarios (Psych, V-Slice y Codename)
- **Orientación `flip_x` / `flipX` / `isPlayer` fiel por rol**: Se corrigió el volteo invertido de personajes del jugador (`bf.json` / `bf.xml`) al asignarlos al slot `Jugador` o `Enemigo`, respetando el atributo `isPlayer` de Codename Engine y la convención de Psych / V-Slice sin doble inversión en animaciones ni offsets horizontales.
- **Origen y offsets en V-Slice sin teletransportes**: El campo raíz `offsets` en descriptores V-Slice ahora se aplica como desplazamiento relativo al ancla del escenario (evitando enviar al personaje a la esquina `(0, 0)`), y las coordenadas del escenario con origen en los pies se alinean con las dimensiones reales del sprite.
- **Preservación de anclas manuales y `stage.json` / `stage.xml`**: Aplicar un descriptor de personaje ya no sobrescribe la posición elegida manualmente o definida por el escenario con anclas predeterminadas, ni acumula desplazamientos al reimportar texturas o atlas.

### Renderizado Gameplay en Pantallas Anchas (20:9 / 21:9)
- **Escalado uniforme `16:9` centrado en OpenGL ES y Canvas 2D**: `GameplayGlesRenderer.kt`, `GameplayScreen.kt` y `GameplayWorldRenderer.kt` ahora calculan una escala uniforme única con centrado horizontal/vertical (`fit`), eliminando el estiramiento horizontal de personajes, escenarios, receptores, notas, *splashes*, sacudida de cámara y textos dinámicos en dispositivos 20:9 y 21:9.
- **Zonas táctiles alineadas 1:1 con las flechas**: Se actualizó `GameplayTouchOverlay.kt` para que las áreas táctiles del modo *Tocar Flechas* coincidan exactamente con las posiciones centradas de los receptores en pantallas ultra-anchas, manteniendo la viñeta lateral y los flashes a pantalla completa.
