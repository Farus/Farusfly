# FarusFly — integración y validación

## Funciones de la candidata 0.9.8

- DJI Mobile SDK V4, conexión con RC-N1 y vista previa DJI.
- Alertas visuales experimentales con ML Kit y una zona virtual; no son control de vuelo.
- Botón superior de un toque para alternar encuadre 9:16 y vista DJI horizontal completa; se conserva al recrear la pantalla.
- Grabación MP4 con audio del micrófono: 720×1280/12 fps en modo vertical o 1280×720/12 fps en modo horizontal.
- Studio con perfil de práctica bicicleta/motocicleta (15 m horizontal, 8 m relativa al despegue por defecto), ejemplos de QuickShots, Reverse Reveal y simulador local.

## Causa del movimiento poco fluido

El archivo FarusFly se codifica a 12 fps (un cuadro cada 83 ms). Para cada cuadro, la app copia la imagen de TextureView, la recorta o escala y la envía al codificador; la IA visual añade trabajo si está activa. Por eso la grabación puede verse menos fluida que la cámara DJI. La máscara 9:16 es solo un overlay y por sí sola no debería ralentizar el video en vivo con grabación e IA apagadas.

## Límites funcionales

- El botón de vista completa devuelve todo el encuadre horizontal; el piloto sigue moviendo el Mini 2 con el control RC-N1. FarusFly no incluye joysticks virtuales ni seguimiento autónomo.
- GPX es planificación/revisión, no piloto automático; WaypointMission SDK V4 no está disponible en Mini 2.
- El simulador usa coordenadas virtuales y no GPS del teléfono.
- QuickShots de ejemplo, gestos y Reverse Reveal son demostraciones; no ejecutan maniobras ni editan MP4.
- La cámara DJI guarda el original en microSD. El MP4 de preview no es 4K vertical ni 60 fps reales.
- DJI indica que Mini 2 no admite seguimiento automático ni evitación de obstáculos. ML Kit no calcula distancia o profundidad fiables.

## Verificación

GitHub Actions ejecuta las pruebas unitarias y compila el APK. La conexión, latencia de video, grabación y navegación requieren validación física en Honor 400 Pro + RC-N1 + Mini 2. Antes de probar controles del Centro, mantener la aeronave en tierra y seguir los procedimientos DJI; el control de sticks permanece en el RC-N1.

Ver [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, selección tecnológica y criterios de liberación.
