# FarusFly AI 0.9.11 - Centro DJI + herramientas FarusFly

Aplicación Android para DJI Mini 2 basada en DJI Mobile SDK V4.18. El Centro de Vuelo reúne funciones accesibles del controlador, cámara y sensores DJI, junto con herramientas creativas y análisis visual experimental de FarusFly.

## Centro de Vuelo DJI

Desde «CENTRO» en la pantalla de cámara se puede consultar estado y usar controles con confirmación:

- Estado de vuelo: modo, altura barométrica, señal GPS y brújula.
- Calibración de brújula e IMU desde DJI SDK, con avisos y bloqueo si los motores están encendidos o el dron está volando.
- Ajuste del límite de altura, radio máximo y altura de regreso.
- Actualización del punto de origen desde la posición actual del dron, solo en tierra y después de confirmar.
- Regreso al punto de origen con confirmación explícita.
- Importación GPX para dibujar una ruta de bicicleta, contar puntos y estimar distancia. En Mini 2 queda como planificación y revisión, no como piloto automático.
- Captura de fotos y selección de cámara 4K/30 o 1080p/60 cuando el sistema de video lo admite.
- Flujo guiado: **GRABAR DJI 4K/30 → VER VIDEOS DJI → CREAR VIDEO VERTICAL 9:16**. El original horizontal queda en la microSD y se descarga sin modificar a Galería → FarusFly.
- El editor vertical muestra una vista previa del recorte y permite moverlo para centrar a la persona o bicicleta. Exporta una copia MP4 a 2160 × 3840; es un reescalado desde el recorte de la imagen 4K horizontal, no detalle 4K vertical nativo. Si el teléfono no puede codificar esa resolución, ofrece probar 1080 × 1920.

El piloto sigue siendo responsable de revisar punto de origen, altura RTH, obstáculos, espacio aéreo y batería.

## Herramientas FarusFly

- Vista DJI con alternancia de un toque entre el recorte 9:16 y la imagen horizontal completa para pilotar con el RC-N1.
- IA visual local experimental con cajas finas e IDs de seguimiento cuando están disponibles.
- Grabación local opcional de la vista previa con audio del teléfono: 9:16 a 720×1280 o 16:9 a 1280×720, con objetivo hasta 24 fps; se reutiliza el bitmap para reducir asignaciones. El botón distingue esta captura del original 4K/30 del dron.
- Studio con simulador GPS local, perfiles para bici/moto, Reverse Reveal AI y ejemplos de QuickShots.

Los perfiles y simulaciones no envían órdenes de vuelo. La alerta IA no estima metros ni es un sistema anticolisión. FarusFly no implementa seguimiento autónomo de sujetos ni evasión de obstáculos.

## Límites del Mini 2

DJI no admite misiones Waypoint del SDK V4 para Mini 2; por eso GPX se usa para ver y revisar la ruta. DJI indica que el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático de sujetos; su visión inferior sirve para posicionamiento, no para detectar obstáculos por delante o a los lados. QuickShots propios de DJI no se inician desde FarusFly.

La grabación local 9:16 proviene de la vista previa, no es 4K. Para conservar la máxima calidad, el botón GRABAR DJI configura NTSC y 3840×2160/30 en la cámara del Mini 2 y guarda el original en microSD. El archivo nativo es horizontal porque el Mini 2 no ofrece video vertical. Después de descargarlo, CREAR VIDEO VERTICAL permite ajustar el encuadre y exportar una copia 9:16 reescalada. El MP4 local desde la vista previa sigue teniendo objetivo de hasta 24 fps; la tasa real depende del teléfono, la luz y la carga de IA.

## Compilación y estado

Versión candidata 0.9.11 (versionCode 29). GitHub Actions ejecuta pruebas unitarias, incluido el cálculo del recorte 9:16, y compila un APK debug con Android SDK 36, Gradle 8.13 y JDK 17. CI no demuestra que la conexión, cámara, exportación 4K vertical o controles funcionen en el Honor 400 Pro y el Mini 2; esa validación requiere el equipo físico.

La clave DJI se configura en CI como secreto `DJI_APP_KEY`; no la añadas al código ni a commits.

## Documento maestro

Consulta [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, investigación de modelos, licencias, pruebas y criterios comerciales.
