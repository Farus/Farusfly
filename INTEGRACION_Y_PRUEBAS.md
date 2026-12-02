# FarusFly — integración y validación

## Funciones de la candidata 0.9.9

- DJI Mobile SDK V4, conexión con RC-N1 y vista previa DJI.
- Alertas visuales experimentales con ML Kit y una zona virtual; no son control de vuelo.
- Botón superior de un toque para alternar encuadre 9:16 y vista DJI horizontal completa; se conserva al recrear la pantalla.
- Grabación nativa DJI a 3840×2160/30 fps en la microSD, más lista de archivos y descarga del video original a Galería → FarusFly. La grabación local de la vista previa queda como opción secundaria, con objetivo hasta 24 fps y audio del micrófono.
- Studio con perfil de práctica bicicleta/motocicleta (15 m horizontal, 8 m relativa al despegue por defecto), ejemplos de QuickShots, Reverse Reveal y simulador local.

## Fluidez y resolución de grabación

La 0.9.8 codificaba el MP4 local a 12 fps (un cuadro cada 83 ms), por eso podía verse menos fluido que la cámara DJI. La 0.9.9 solicita hasta 24 fps (un cuadro cada ~42 ms), limita la captura a 1280 px y reutiliza el bitmap. Android advierte que en algunos dispositivos la tasa configurada por MediaRecorder es máxima y puede variar con las condiciones de luz. Para video real 4K/30, REC 4K/30 configura NTSC y 3840×2160/30 en la cámara DJI y almacena en microSD, sin copiar ni recodificar cuadros en el teléfono. El archivo del Mini 2 es horizontal; el recorte 9:16 solo guía el encuadre de la vista en pantalla. VIDEOS microSD enumera MP4/MOV, descarga el original de la tarjeta, lo guarda en Galería → FarusFly y permite abrirlo en el reproductor.

## Límites funcionales

- El botón de vista completa devuelve todo el encuadre horizontal; el piloto sigue moviendo el Mini 2 con el control RC-N1. FarusFly no incluye joysticks virtuales ni seguimiento autónomo.
- GPX es planificación/revisión, no piloto automático; WaypointMission SDK V4 no está disponible en Mini 2.
- El simulador usa coordenadas virtuales y no GPS del teléfono.
- QuickShots de ejemplo, gestos y Reverse Reveal son demostraciones; no ejecutan maniobras ni editan MP4.
- La cámara DJI guarda el original 4K/30 horizontal en microSD. El MP4 local de preview no es 4K ni 30 fps reales.
- DJI indica que Mini 2 no admite seguimiento automático ni evitación de obstáculos. ML Kit no calcula distancia o profundidad fiables.

## Verificación

GitHub Actions ejecuta las pruebas unitarias y compila el APK. La conexión, latencia de video, grabación 4K/30, descarga, espacio disponible, reproducción y navegación requieren validación física en Honor 400 Pro + RC-N1 + Mini 2. Antes de probar controles del Centro, mantener la aeronave en tierra y seguir los procedimientos DJI; el control de sticks permanece en el RC-N1.

Ver [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, selección tecnológica y criterios de liberación.
