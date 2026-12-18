# FarusFly AI 0.9.37 - Centro DJI + visión local

Aplicación Android para DJI Mini 2 basada en DJI Mobile SDK V4.18. El Centro de Vuelo reúne funciones accesibles del controlador, cámara y sensores DJI, junto con herramientas creativas y análisis visual experimental de FarusFly.

## Centro de Vuelo DJI

Desde «CENTRO» en la pantalla de cámara se puede consultar estado y usar controles con confirmación:

- Estado de vuelo: modo, altura barométrica, distancia a Home, velocidad, satélites GPS, brújula, batería y estado RTH.
- **Vuelo manual** (tarjeta «VUELO MANUAL»): despegar, aterrizar (usa `confirmLanding` si el dron pide confirmación), regresar al punto de origen (RTH) y cancelar RTH. Cada comando pide confirmación explícita del piloto y comprueba antes conexión, telemetría y estado de vuelo.
- Calibración de brújula e IMU desde DJI SDK, con avisos y bloqueo si los motores están encendidos o el dron está volando.
- Ajuste del límite de altura, radio máximo y altura de regreso.
- Actualización del punto de origen desde la posición actual del dron, solo en tierra y después de confirmar.
- Importación GPX para dibujar una ruta de bicicleta, contar puntos y estimar distancia. En Mini 2 queda como planificación y revisión, no como piloto automático.
- Selector compacto: Vídeo 4K/30, Fotografía DJI y Fotograma de video. El obturador circular cambia a modo Foto, fija toma única y envía `startShootPhoto`; solo informa éxito si el callback DJI responde sin error. La cámara guarda la foto fija en la microSD. Si DJI rechaza el disparo, permite descargar un video de la microSD, elegir un instante y guardar ese fotograma como JPEG.
- Flujo guiado: **GRABAR DJI 4K/30 → VER VIDEOS DJI → CREAR VIDEO VERTICAL 9:16**. El original horizontal queda en la microSD y se descarga sin modificar a Galería → FarusFly.
- El editor vertical muestra una vista previa del recorte y permite moverlo para centrar a la persona o bicicleta. Exporta una copia MP4 a 2160 × 3840; es un reescalado desde el recorte de la imagen 4K horizontal, no detalle 4K vertical nativo. Si el teléfono no puede codificar esa resolución, ofrece probar 1080 × 1920.

El piloto sigue siendo responsable de revisar punto de origen, altura RTH, obstáculos, espacio aéreo y batería.

## Herramientas FarusFly

- El APK abre directamente la pantalla de vuelo. Al conectar el Mini 2, activa la vista DJI automáticamente y reintenta si tarda en llegar el video.
- La pantalla de cámara muestra un HUD de telemetría (batería, GPS, altura, distancia a Home, velocidad, modo, estado y RTH activo) y una barra de vuelo manual con **DESPEGAR**, **ATERRIZAR**, **RTH**, **CANCELAR RTH** y **GIMBAL ▲/▼**. Cada comando real pide confirmación del piloto; el vuelo manual se hace con los sticks del RC-N1 y la IA solo avisa. El gimbal se mueve en pasos de 10° dentro de -90° a +20°.
- La vista DJI conserva toda la imagen; el botón pequeño 9:16 muestra u oculta las dos líneas guía del recorte vertical.
- IA local con EfficientDet-Lite2 INT8 y categorías COCO, empaquetado para funcionar sin Internet. Analiza cuadros de hasta 640 px, dibuja cajas con confianza y permite tocar una persona, bicicleta o motocicleta para mantener un ID visual con predicción corta ante oclusiones. Los bordes muestran recordatorios recientes de textura u objetos laterales. Muestra tamaño aparente, no metros, y no controla el vuelo. La precisión y latencia siguen pendientes de prueba en Honor/Mini 2.
- Estimación de vegetación y ramas sobre la misma vista: analiza color, textura y orientación de bordes, dibuja su propia caja (`POSIBLE VEGETACIÓN`, `POSIBLE RAMA`) y avisa en la barra de estado. Es una heurística, no un modelo entrenado: puede fallar con paredes verdes, toldos, sombras o ramas muy finas. No mide distancias, no frena y no pilota. La precisión real de esta estimación no está medida.
- Registro de sesión local: guarda un JSONL en `Android/data/cl.farus.farusfly/files/sessions/` con versión, hash del modelo, eventos de alerta (clase, confianza, caja y tiempo) y un resumen. Desde 0.9.36, «Centro de Vuelo» muestra el último registro y permite compartirlo con el selector de Android (correo, Drive, Telegram…) sin necesidad de ADB. Sirve para medir las pruebas físicas con datos. No se sube a ningún servidor por sí solo, no pide permisos de almacenamiento y un fallo de escritura no interrumpe la vista ni las alertas.
- Se quitó la grabación de la vista del teléfono. La grabación nativa DJI sigue disponible en 4K/30 y guarda el original en la microSD.
- Audio ambiente opcional desde el micrófono del teléfono. La sincronización estima los inicios a partir de la petición/confirmación DJI, ajusta la deriva de reloj usando la duración de las pistas y permite un ajuste manual persistente: mantén pulsado MIC para calibrarlo. Esto corrige desfases constantes, pero la precisión final necesita probarse con clips reales del RC-N1/Mini 2/Honor. El original DJI queda intacto.
- Studio con simulador local, autonomía virtual aislada, obstáculos programados (árbol, ramas y muralla), perfiles para bici/moto, Reverse Reveal AI y ejemplos de QuickShots. Las etiquetas del simulador no provienen de la cámara.

Los perfiles y simulaciones no envían órdenes de vuelo. La alerta IA no estima metros ni es un sistema anticolisión. FarusFly no implementa seguimiento autónomo de sujetos ni evasión de obstáculos.

## Límites del Mini 2

DJI no admite misiones Waypoint del SDK V4 para Mini 2; por eso GPX se usa para ver y revisar la ruta. DJI indica que el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático de sujetos; su visión inferior sirve para posicionamiento, no para detectar obstáculos por delante o a los lados. QuickShots propios de DJI no se inician desde FarusFly.

La imagen en vivo nunca se recorta: las guías 9:16 se pueden mostrar u ocultar con un botón. La grabación nativa DJI usa la cámara en modo video, solicita 3840×2160/30 y guarda el original horizontal en microSD; CREAR VIDEO VERTICAL permite ajustar y exportar una copia 9:16 reescalada.

## Compilación y estado

Versión candidata 0.9.37 (versionCode 55). Las 63 pruebas unitarias (13 clases) incluyen asociación temporal, memoria lateral, la estimación de vegetación y ramas sobre cuadros sintéticos, el registro de sesión (supresión temporal, límite y resumen), la selección y descripción de archivos de sesión, los límites de gimbal, el formato del HUD y los bloqueos de comandos de vuelo de `FlightTelemetry`, y 1.200 pasos del simulador autónomo aislado sin colisión virtual. GitHub Actions debe ejecutar pruebas y compilar el APK debug con Android SDK 36, Gradle 8.13 y JDK 17. CI y simulación no demuestran que la conexión, cámara, seguimiento visual, acceso microSD ni los comandos de vuelo funcionen en Honor 400 Pro/Mini 2: aún requieren prueba física.

La clave DJI se configura en CI como secreto `DJI_APP_KEY`; no la añadas al código ni a commits.

## Documento maestro

Consulta [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para la matriz funcional, investigación de modelos, licencias, pruebas y criterios comerciales.

- Decisiones de visión y robustez: [docs/vision/DECISIONES_TECNICAS.md](docs/vision/DECISIONES_TECNICAS.md)
- Plan de entrenamiento: [docs/vision/PLAN_ENTRENAMIENTO.md](docs/vision/PLAN_ENTRENAMIENTO.md)
- Especificación del dataset: [docs/vision/DATASET_ARBOLES_RAMAS.md](docs/vision/DATASET_ARBOLES_RAMAS.md)
- Etiquetado en CVAT: [docs/vision/GUIA_ETIQUETADO_CVAT.md](docs/vision/GUIA_ETIQUETADO_CVAT.md)
- Protocolo de pruebas físicas: [docs/PRUEBAS_FISICAS.md](docs/PRUEBAS_FISICAS.md)
- Evaluación de la heurística con video aéreo público: [docs/vision/EVALUACION_HEURISTICA_2026-12-08.md](docs/vision/EVALUACION_HEURISTICA_2026-12-08.md)
- Firma estable para pruebas: [docs/FIRMA_ESTABLE.md](docs/FIRMA_ESTABLE.md)

## Novedades 0.9.37

FarusFly añade lo básico para volar con el Mini 2: HUD de telemetría en la pantalla de cámara (batería, satélites GPS, altura, distancia a Home, velocidad horizontal, modo, estado y RTH activo) y barra de vuelo manual con **DESPEGAR**, **ATERRIZAR**, **RTH**, **CANCELAR RTH** y **GIMBAL ▲/▼**. En «Centro de Vuelo» se añade la tarjeta **VUELO MANUAL** con los mismos comandos y la telemetría amplía batería, distancia a Home, velocidad y RTH. Cada comando real pide confirmación explícita y comprueba conexión, telemetría y estado; el aterrizaje usa `confirmLanding` si el dron lo solicita. El gimbal se limita a -90°..+20° en pasos de 10°. La IA de obstáculos sigue siendo solo de aviso y el pilotaje manual se hace con el RC-N1; ni el HUD ni los comandos se han probado todavía en vuelo real.

## Novedades 0.9.36

«Centro de Vuelo» incorpora la tarjeta **REGISTRO DE SESIÓN**: muestra cuántos registros hay y el nombre y tamaño del último, y el botón **COMPARTIR ÚLTIMO REGISTRO** lo envía con el selector de Android mediante `FileProvider` (solo lectura, sin permisos de almacenamiento). Así puedes entregar el `.jsonl` de la prueba física sin ADB. `SessionFiles` concentra la selección y el formato con pruebas unitarias.

## Novedades 0.9.35

El registro de sesión añade líneas `event` para los hitos que explican los cambios en el flujo de alertas: inicio de sesión, conexión o desconexión del Mini 2 y activación o pausa de la IA. Así el JSONL no solo dice qué se detectó, sino cuándo cambió el contexto de la prueba.

Se incorpora también, desde 0.9.34, un registro de sesión local en formato JSONL para que cada prueba física deje evidencia medible: versión de la app, hash del modelo, dispositivo, eventos de alerta con tiempo relativo, confianza y caja, eventos suprimidos por histéresis y un resumen al cerrar. El registro es opcional en la práctica (si falla, la vista y las alertas siguen igual), se guarda en almacenamiento propio de la app y no se envía a ningún servidor.

También se incorpora la posibilidad de firmar las APK con un keystore estable mediante secretos de CI, de modo que una compilación se instale sobre la anterior sin desinstalar. Sin esos secretos, la firma vuelve a la debug de siempre y CI no se rompe.

En 0.9.33 se añadió la estimación de vegetación y ramas. En 0.9.32, selección táctil y seguimiento visual por ID para persona, bicicleta y motocicleta, junto con un controlador autónomo exclusivamente virtual. Ninguno de estos módulos envía movimiento al Mini 2. La distancia métrica, el rendimiento y la precisión de la IA siguen sin estar resueltos y requieren pruebas físicas.
