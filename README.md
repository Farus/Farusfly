# FarusFly AI 0.9.8 — Centro DJI + herramientas FarusFly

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
- Grabación nativa en microSD. La grabación vertical 9:16 o horizontal 16:9 es un archivo separado. La grabación local se codifica a 12 fps; la conversión desde la vista previa puede añadir tirones si la lectura de imagen y el codificador no alcanzan el ritmo.

El piloto sigue siendo responsable de revisar punto de origen, altura RTH, obstáculos, espacio aéreo y batería.

## Herramientas FarusFly

- Vista DJI con alternancia de un toque entre el recorte 9:16 y la imagen horizontal completa para pilotar con el RC-N1.
- IA visual local experimental con cajas finas e IDs de seguimiento cuando están disponibles.
- Grabación del encuadre elegido con audio del teléfono: 9:16 a 720×1280 o 16:9 a 1280×720; ambas salidas son 12 fps.
- Studio con simulador GPS local, perfiles para bici/moto, Reverse Reveal AI y ejemplos de QuickShots.

Los perfiles y simulaciones no envían órdenes de vuelo. La alerta IA no estima metros ni es un sistema anticolisión. FarusFly no implementa seguimiento autónomo de sujetos ni evasión de obstáculos.

## Límites del Mini 2

DJI no admite misiones Waypoint del SDK V4 para Mini 2; por eso GPX se usa para ver y revisar la ruta. DJI indica que el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático de sujetos; su visión inferior sirve para posicionamiento, no para detectar obstáculos por delante o a los lados. QuickShots propios de DJI no se inician desde FarusFly.

La cámara nativa graba horizontal hasta 4K/30. La grabación local se limita a 12 fps y copia cuadros de la vista previa para recortar/escalar; por eso puede verse menos fluida, especialmente si se activa IA. El recuadro negro 9:16 solo cubre los lados y no debería ralentizar la vista DJI en vivo. Si el retraso aparece sin grabar ni IA, se debe medir la recepción/decodificación del video. Para preservar el original, activa la grabación DJI en microSD.

## Compilación y estado

Versión candidata 0.9.8 (versionCode 26). GitHub Actions ejecuta pruebas unitarias y compila un APK debug con Android SDK 36, Gradle 8.13 y JDK 17. CI no demuestra que la conexión, cámara o controles funcionen en el Honor 400 Pro y el Mini 2; esa validación requiere el equipo físico.

La clave DJI se configura en CI como secreto `DJI_APP_KEY`; no la añadas al código ni a commits.

## Documento maestro

Consulta [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, investigación de modelos, licencias, pruebas y criterios comerciales.
