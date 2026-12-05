# FarusFly AI 0.9.19 - Centro DJI + herramientas FarusFly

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
- IA local experimental con detector genérico ML Kit en flujo continuo, limitada a cuadros de hasta 640 px y un análisis cada 250 ms. Muestra recuadros/seguimiento genérico y tamaño aparente, no identifica de forma fiable clases específicas como bici o persona ni calcula metros. Es una base ligera, no un detector avanzado validado.
- Se quitó la grabación de la vista del teléfono. La grabación nativa DJI sigue disponible en 4K/30 y guarda el original en la microSD.
- Audio ambiente opcional desde el micrófono del teléfono durante el video 4K/30 DJI. Al descargar el clip más reciente, combina AAC con el video sin recodificarlo y mantiene intacto el original en la microSD. El audio solicita la entrada de voz del teléfono y vuelve al micrófono estándar si esa entrada no funciona. El procesamiento del fabricante puede atenuar ruido, pero no garantiza eliminar las hélices.
- Studio con simulador GPS local, perfiles para bici/moto, Reverse Reveal AI y ejemplos de QuickShots.

Los perfiles y simulaciones no envían órdenes de vuelo. La alerta IA no estima metros ni es un sistema anticolisión. FarusFly no implementa seguimiento autónomo de sujetos ni evasión de obstáculos.

## Límites del Mini 2

DJI no admite misiones Waypoint del SDK V4 para Mini 2; por eso GPX se usa para ver y revisar la ruta. DJI indica que el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático de sujetos; su visión inferior sirve para posicionamiento, no para detectar obstáculos por delante o a los lados. QuickShots propios de DJI no se inician desde FarusFly.

La imagen en vivo nunca se recorta: las guías 9:16 se pueden mostrar u ocultar con un botón. La grabación nativa DJI usa la cámara en modo video, solicita 3840×2160/30 y guarda el original horizontal en microSD; CREAR VIDEO VERTICAL permite ajustar y exportar una copia 9:16 reescalada.

## Compilación y estado

Versión candidata 0.9.19 (versionCode 37). GitHub Actions ejecuta pruebas unitarias y compila un APK debug con Android SDK 36, Gradle 8.13 y JDK 17. CI no demuestra que la conexión, cámara, audio sincronizado, IA en video real ni exportación 4K vertical funcionen en el Honor 400 Pro y Mini 2; esa validación requiere el equipo físico.

La clave DJI se configura en CI como secreto `DJI_APP_KEY`; no la añadas al código ni a commits.

## Documento maestro

Consulta [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, investigación de modelos, licencias, pruebas y criterios comerciales.

## Novedades 0.9.19

Se redujo el tamaño de los paneles laterales y del selector Vídeo/Foto para dejar más imagen visible. El botón circular mantiene la grabación DJI 4K/30. En modo Foto, FarusFly avisa que el SDK V4 no permite iniciar la captura en Mini 2 y recomienda usar DJI Fly; no confirma capturas que el firmware rechaza. La IA sigue siendo un detector genérico experimental, sin validación comparativa ni medición en metros.
