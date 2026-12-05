# FarusFly AI 0.9.21 - Centro DJI + visión local

Aplicación Android para DJI Mini 2 basada en DJI Mobile SDK V4.18. El Centro de Vuelo reúne funciones accesibles del controlador, cámara y sensores DJI, junto con herramientas creativas y análisis visual experimental de FarusFly.

## Centro de Vuelo DJI

Desde «CENTRO» en la pantalla de cámara se puede consultar estado y usar controles con confirmación:

- Estado de vuelo: modo, altura barométrica, señal GPS y brújula.
- Calibración de brújula e IMU desde DJI SDK, con avisos y bloqueo si los motores están encendidos o el dron está volando.
- Ajuste del límite de altura, radio máximo y altura de regreso.
- Actualización del punto de origen desde la posición actual del dron, solo en tierra y después de confirmar.
- Regreso al punto de origen con confirmación explícita.
- Importación GPX para dibujar una ruta de bicicleta, contar puntos y estimar distancia. En Mini 2 queda como planificación y revisión, no como piloto automático.
- Selector compacto: Vídeo 4K/30, Fotografía DJI y Fotograma de video. El obturador circular cambia a modo Foto, fija toma única y envía `startShootPhoto`; solo informa éxito si el callback DJI responde sin error. La cámara guarda la foto fija en la microSD. Si DJI rechaza el disparo, permite descargar un video de la microSD, elegir un instante y guardar ese fotograma como JPEG.
- Flujo guiado: **GRABAR DJI 4K/30 → VER VIDEOS DJI → CREAR VIDEO VERTICAL 9:16**. El original horizontal queda en la microSD y se descarga sin modificar a Galería → FarusFly.
- El editor vertical muestra una vista previa del recorte y permite moverlo para centrar a la persona o bicicleta. Exporta una copia MP4 a 2160 × 3840; es un reescalado desde el recorte de la imagen 4K horizontal, no detalle 4K vertical nativo. Si el teléfono no puede codificar esa resolución, ofrece probar 1080 × 1920.

El piloto sigue siendo responsable de revisar punto de origen, altura RTH, obstáculos, espacio aéreo y batería.

## Herramientas FarusFly

- El APK abre directamente la pantalla de vuelo. Al conectar el Mini 2, activa la vista DJI automáticamente y reintenta si tarda en llegar el video.
- La vista DJI conserva toda la imagen; el botón pequeño 9:16 muestra u oculta las dos líneas guía del recorte vertical.
- IA local con EfficientDet-Lite2 INT8 y categorías COCO, empaquetado para funcionar sin Internet. Analiza cuadros de hasta 640 px aproximadamente cada 450 ms y dibuja cajas con confianza para personas, bicicletas, motocicletas, autos, buses y camiones, entre otras clases COCO. COCO no contiene clases de árboles/ramas; “planta en maceta” no equivale a detectarlas. Muestra tamaño aparente, no metros, y no controla el vuelo. La precisión y latencia siguen pendientes de prueba en Honor/Mini 2.
- Se quitó la grabación de la vista del teléfono. La grabación nativa DJI sigue disponible en 4K/30 y guarda el original en la microSD.
- Audio ambiente opcional desde el micrófono del teléfono. La sincronización estima los inicios a partir de la petición/confirmación DJI, ajusta la deriva de reloj usando la duración de las pistas y permite un ajuste manual persistente: mantén pulsado MIC para calibrarlo. Esto corrige desfases constantes, pero la precisión final necesita probarse con clips reales del RC-N1/Mini 2/Honor. El original DJI queda intacto.
- Studio con simulador GPS local, perfiles para bici/moto, Reverse Reveal AI y ejemplos de QuickShots.

Los perfiles y simulaciones no envían órdenes de vuelo. La alerta IA no estima metros ni es un sistema anticolisión. FarusFly no implementa seguimiento autónomo de sujetos ni evasión de obstáculos.

## Límites del Mini 2

DJI no admite misiones Waypoint del SDK V4 para Mini 2; por eso GPX se usa para ver y revisar la ruta. DJI indica que el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático de sujetos; su visión inferior sirve para posicionamiento, no para detectar obstáculos por delante o a los lados. QuickShots propios de DJI no se inician desde FarusFly.

La imagen en vivo nunca se recorta: las guías 9:16 se pueden mostrar u ocultar con un botón. La grabación nativa DJI usa la cámara en modo video, solicita 3840×2160/30 y guarda el original horizontal en microSD; CREAR VIDEO VERTICAL permite ajustar y exportar una copia 9:16 reescalada.

## Compilación y estado

Versión candidata 0.9.21 (versionCode 39). GitHub Actions debe ejecutar pruebas unitarias y compilar un APK debug con Android SDK 36, Gradle 8.13 y JDK 17; enlazar aquí el resultado de Actions al terminar. CI no demuestra que la conexión, cámara, fotografía fija, audio sincronizado, IA en video real ni exportación 4K vertical funcionen en Honor 400 Pro/Mini 2: aún requieren prueba física.

La clave DJI se configura en CI como secreto `DJI_APP_KEY`; no la añadas al código ni a commits.

## Documento maestro

Consulta [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, investigación de modelos, licencias, pruebas y criterios comerciales.

## Novedades 0.9.21

Se implementa la secuencia nativa de foto fija DJI (modo Foto, toma única y disparo) y un obturador circular con respuesta basada en el callback del dron. Si DJI devuelve un error, se ofrece un flujo alternativo para extraer como JPEG un fotograma del video original descargado desde microSD. La IA ahora incluye EfficientDet-Lite2 INT8 en el APK para categorías COCO. Falta validar la captura y medir precisión/latencia con el Mini 2 y Honor; árboles/ramas y distancias en metros siguen sin estar resueltos.
