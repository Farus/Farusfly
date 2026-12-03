# FarusFly — validación vigente

## Evidencia disponible en la rama candidata

- La candidata 0.9.11 (versionCode 29) centraliza el registro del SDK DJI por proceso y cierra las suscripciones de las pantallas al destruirse.
- El análisis visual usa ML Kit en modo de flujo y puede mostrar IDs; sigue siendo una advertencia experimental sobre la imagen. La vista tiene un botón de un toque para alternar 9:16 y la imagen DJI completa 16:9; cambia también el formato de la grabación.
- El cálculo GPX se ejecuta con distancia geodésica y dispone de pruebas unitarias.
- El cálculo del recorte 9:16 dispone de pruebas unitarias para la fuente 4K del Mini 2, los extremos del control de encuadre y video ya vertical.
- Las pruebas del simulador confirman que nunca genera avance real del dron.
- GitHub Actions ejecuta `testDebugUnitTest` antes de `assembleDebug`. El enlace y el resultado más reciente deben leerse en Actions para esta rama.

## Acceso a microSD DJI

- La pantalla VIDEOS microSD activa el modo de descarga DJI, espera a que la lista de la tarjeta deje de sincronizarse, solicita los archivos MP4/MOV y descarga el original mediante `MediaFile.fetchFileData`. Muestra progreso, timeout y mensajes separados si falla el modo, la lectura, la lista, la descarga o el guardado local.
- El video copiado se guarda en `Movies/FarusFly` y queda disponible desde Galería; el original de la tarjeta no se modifica.
- Para probarlo hacen falta el Mini 2 encendido y en tierra, RC-N1 conectado al teléfono, tarjeta microSD insertada y FarusFly registrada correctamente en DJI.

## Validación física pendiente

- Instalar y abrir en Honor 400 Pro con Android 16; revisar cierres, permisos, navegación y uso prolongado.
- Probar RC-N1 y Mini 2: registro, reconexión USB, vista DJI, pérdida/restablecimiento de video, grabación con audio y lectura/listado/descarga de archivos de la microSD.
- Verificar controles del Centro con aeronave en tierra; no probar modos de vuelo automáticos.
- Medir latencia, temperatura, memoria y batería de la IA con video real. Las cajas no detectan distancia ni despejan una ruta.

## Límites

- GPX es vista previa y planificación; WaypointMission V4 no está soportada por DJI Mini 2.
- No hay ActiveTrack visual ni evitación de obstáculos nativa en Mini 2.
- Studio, Reverse Reveal, QuickShots de ejemplo, gestos y seguimiento simulado no envían órdenes al dron.
- La grabación nativa DJI se configura a 4K/30 y guarda el original en microSD; la pantalla VIDEOS microSD descarga el archivo completo a Galería → FarusFly. El archivo nativo es horizontal. El MP4 local 9:16/16:9 es una grabación separada de la vista previa con objetivo de hasta 24 fps y no equivale a 4K.
- CREAR VIDEO VERTICAL reencuadra el original descargado y exporta MP4 2160 × 3840 reescalado; su calidad y velocidad de codificación en Honor 400 Pro aún requieren prueba física. El original horizontal no se reemplaza.
- Compilar APK no prueba el equipo físico ni equivale a un release comercial firmado.

La auditoría completa, selección tecnológica y situación de licencias están en [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md).
