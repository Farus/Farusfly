# FarusFly AI 0.9.20 - Centro DJI + herramientas FarusFly

Aplicación Android para DJI Mini 2 basada en DJI Mobile SDK V4.18. El Centro de Vuelo reúne funciones accesibles del controlador, cámara y sensores DJI, junto con herramientas creativas y análisis visual experimental de FarusFly.

## Centro de Vuelo DJI

Desde «CENTRO» en la pantalla de cámara se puede consultar estado y usar controles con confirmación:

- Estado de vuelo: modo, altura barométrica, señal GPS y brújula.
- Calibración de brújula e IMU desde DJI SDK, con avisos y bloqueo si los motores están encendidos o el dron está volando.
- Ajuste del límite de altura, radio máximo y altura de regreso.
- Actualización del punto de origen desde la posición actual del dron, solo en tierra y después de confirmar.
- Regreso al punto de origen con confirmación explícita.
- Importación GPX para dibujar una ruta de bicicleta, contar puntos y estimar distancia. En Mini 2 queda como planificación y revisión, no como piloto automático.
- Selector pequeño Vídeo/Foto y botón circular principal: inicia/detiene video DJI 4K/30 en microSD. El firmware/API V4 del Mini 2 no admite `startShootPhoto` desde apps; al elegir Foto, FarusFly explica la limitación y dirige a DJI Fly, sin afirmar que tomó una foto.
- Flujo guiado: **GRABAR DJI 4K/30 → VER VIDEOS DJI → CREAR VIDEO VERTICAL 9:16**. El original horizontal queda en la microSD y se descarga sin modificar a Galería → FarusFly.
- El editor vertical muestra una vista previa del recorte y permite moverlo para centrar a la persona o bicicleta. Exporta una copia MP4 a 2160 × 3840; es un reescalado desde el recorte de la imagen 4K horizontal, no detalle 4K vertical nativo. Si el teléfono no puede codificar esa resolución, ofrece probar 1080 × 1920.

El piloto sigue siendo responsable de revisar punto de origen, altura RTH, obstáculos, espacio aéreo y batería.

## Herramientas FarusFly

- El APK abre directamente la pantalla de vuelo. Al conectar el Mini 2, activa la vista DJI automáticamente y reintenta si tarda en llegar el video.
- La vista DJI conserva toda la imagen; el botón pequeño 9:16 muestra u oculta las dos líneas guía del recorte vertical.
- IA local experimental con detector genérico ML Kit en flujo continuo, limitada a cuadros de hasta 640 px y una pausa programada de 250 ms entre análisis. Muestra recuadros/seguimiento genérico y tamaño aparente, no identifica de forma fiable personas, bicicletas, vehículos, árboles o ramas ni calcula metros. Es una base ligera, no un detector avanzado validado.
- Se quitó la grabación de la vista del teléfono. La grabación nativa DJI sigue disponible en 4K/30 y guarda el original en la microSD.
- Audio ambiente opcional desde el micrófono del teléfono. La sincronización estima los inicios a partir de la petición/confirmación DJI, ajusta la deriva de reloj usando la duración de las pistas y permite un ajuste manual persistente: mantén pulsado MIC para calibrarlo. Esto corrige desfases constantes, pero la precisión final necesita probarse con clips reales del RC-N1/Mini 2/Honor. El original DJI queda intacto.
- Studio con simulador GPS local, perfiles para bici/moto, Reverse Reveal AI y ejemplos de QuickShots.

Los perfiles y simulaciones no envían órdenes de vuelo. La alerta IA no estima metros ni es un sistema anticolisión. FarusFly no implementa seguimiento autónomo de sujetos ni evasión de obstáculos.

## Límites del Mini 2

DJI no admite misiones Waypoint del SDK V4 para Mini 2; por eso GPX se usa para ver y revisar la ruta. DJI indica que el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático de sujetos; su visión inferior sirve para posicionamiento, no para detectar obstáculos por delante o a los lados. QuickShots propios de DJI no se inician desde FarusFly.

La imagen en vivo nunca se recorta: las guías 9:16 se pueden mostrar u ocultar con un botón. La grabación nativa DJI usa la cámara en modo video, solicita 3840×2160/30 y guarda el original horizontal en microSD; CREAR VIDEO VERTICAL permite ajustar y exportar una copia 9:16 reescalada.

## Compilación y estado

Versión candidata 0.9.20 (versionCode 38). GitHub Actions ejecuta pruebas unitarias y compila un APK debug con Android SDK 36, Gradle 8.13 y JDK 17. CI no demuestra que la conexión, cámara, audio sincronizado, IA en video real ni exportación 4K vertical funcionen en el Honor 400 Pro y Mini 2; esa validación requiere el equipo físico.

La clave DJI se configura en CI como secreto `DJI_APP_KEY`; no la añadas al código ni a commits.

## Documento maestro

Consulta [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, investigación de modelos, licencias, pruebas y criterios comerciales.

## Novedades 0.9.20

Se corrigieron las marcas de inicio y término usadas para sincronizar video DJI y audio del teléfono, se compensa deriva temporal y se agregó un ajuste manual de ±2 segundos para calibrar con un clip de prueba. La captura de foto desde FarusFly sigue limitada por DJI Mobile SDK V4 en Mini 2. La IA continúa experimental: distinguir especies/clases y calcular metros exige un detector entrenado y validación con distancias conocidas.
