# FarusFly - validación vigente

## Evidencia disponible en la rama candidata

- La candidata 0.9.13 (versionCode 31) abre directamente el centro de vuelo DJI y centraliza el registro del SDK DJI por proceso; cierra las suscripciones al destruirse.
- La IA usa ML Kit con clasificación habilitada, muestra cajas, etiquetas, IDs y tamaño aparente; indica rango visual relativo, no metros. Suena una alarma cuando un objeto entra en la zona central y el botón permite silenciarla.
- El cálculo GPX se ejecuta con distancia geodésica y dispone de pruebas unitarias.
- El cálculo del recorte 9:16 dispone de pruebas unitarias para la fuente 4K del Mini 2, los extremos del control de encuadre y video ya vertical.
- Las pruebas del simulador confirman que nunca genera avance real del dron.
- GitHub Actions ejecuta `testDebugUnitTest` antes de `assembleDebug`. El enlace y el resultado más reciente deben leerse en Actions para esta rama.

## Acceso a microSD DJI

- VIDEOS microSD intenta el modo de descarga DJI y, si el Mini 2 lo rechaza, prueba reproducción. La lista solicita miniaturas reales de los videos con `MediaFile.fetchThumbnail`; si DJI no las entrega, conserva una fila seleccionable con aviso. La descarga usa `MediaFile.fetchFileData`.
- El video copiado se guarda en `Movies/FarusFly` y queda disponible desde Galería; el original de la tarjeta no se modifica.
- Para probarlo hacen falta el Mini 2 encendido y en tierra, RC-N1 conectado al teléfono, tarjeta microSD insertada y FarusFly registrada correctamente en DJI.

## Validación física pendiente

- Instalar y abrir en Honor 400 Pro con Android 16; revisar cierres, permisos, navegación y uso prolongado.
- Probar RC-N1 y Mini 2: registro, vista automática, inicio y detención de grabación 4K/30, estado de la microSD, miniaturas, descarga, detección, alarma sonora y botón para mostrar/ocultar guías 9:16.
- Verificar controles del Centro con aeronave en tierra; no probar modos de vuelo automáticos.
- Medir latencia, temperatura, memoria y batería de la IA con video real. Las cajas no detectan distancia ni despejan una ruta.

## Límites

- GPX es vista previa y planificación; WaypointMission V4 no está soportada por DJI Mini 2.
- No hay ActiveTrack visual ni evitación de obstáculos nativa en Mini 2.
- Studio, Reverse Reveal, QuickShots de ejemplo, gestos y seguimiento simulado no envían órdenes al dron.
- La grabación nativa DJI se configura a 4K/30 y guarda el original horizontal en microSD; VIDEOS microSD descarga el archivo completo a Galería / FarusFly. La vista en vivo no se recorta y marca con líneas finas el encuadre central 9:16. Ya no hay grabación local de la vista del teléfono.
- CREAR VIDEO VERTICAL reencuadra el original descargado y exporta MP4 2160 × 3840 reescalado; su calidad y velocidad de codificación en Honor 400 Pro aún requieren prueba física. El original horizontal no se reemplaza.
- Compilar APK no prueba el equipo físico ni equivale a un release comercial firmado.

La auditoría completa, selección tecnológica y situación de licencias están en [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md).
