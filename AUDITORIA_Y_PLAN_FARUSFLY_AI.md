# FarusFly AI — auditoría técnica y documento maestro

**Actualizado:** 2 de diciembre de 2026  
**Aplicación:** FarusFly AI · `cl.farus.farusfly`  
**Aeronave objetivo:** DJI Mini 2 · DJI Mobile SDK V4.18  
**Teléfono objetivo:** Honor 400 Pro · Snapdragon 8 Gen 3 · Android 16

Este documento es la referencia vigente de alcance, estado comprobado, selección tecnológica y puertas de entrega. Distingue lo que existe en el código de lo que aún es una simulación o necesita validación en el teléfono y la aeronave.

## Estado del repositorio y la entrega

- `main` continúa en la versión 0.8.8. No hay una publicación marcada como estable mediante tag o GitHub Release.
- La rama de trabajo anterior llegó a 0.9.6 y produjo un APK de depuración en GitHub Actions. Esa compilación confirma empaquetado, no funcionamiento con el control ni el dron.
- Se conservaron una rama de respaldo `codex/farusfly-ai-backup-v0.9.6-20261202` y una rama separada `codex/farusfly-ai-20261202` para esta auditoría.
- La candidata de esta rama es 0.9.9, `versionCode 27`. El CI de esta revisión compila el APK y ejecuta pruebas unitarias; el resultado se registra en GitHub Actions.
- La clave DJI se inyecta como secreto de CI y no se escribe en este documento ni en el código fuente.

## Funciones y estado comprobable

| Función | Estado en el código | Límite que debe conservarse |
|---|---|---|
| Registro DJI y detección del producto | Implementado con DJI SDK V4; se centraliza el registro para que varias pantallas no registren la app dos veces | Falta prueba física con RC-N1, Mini 2 y Honor 400 Pro |
| Vista previa DJI | Decodificación de video DJI en la app | Falta comprobar estabilidad, rotación, latencia y reinicios del proceso en el equipo real |
| Telemetría, calibración, cámara, RTH y ajustes de vuelo | Controles reales del SDK en Centro de Vuelo; el RTH y algunos cambios solicitan confirmación | No se han validado en vuelo; probar en tierra y con hélices retiradas cuando sea posible |
| IA visual de la vista | ML Kit procesa imágenes, dibuja cajas finas y alerta si una caja cruza una zona central virtual; la candidata cambia a modo streaming y muestra ID de seguimiento cuando el modelo lo entrega | No clasifica de forma fiable bicicleta/persona/vehículo, no da metros ni profundidad y no pilota. Una ausencia de alerta no significa que la ruta esté libre |
| Grabación 9:16 o 16:9 | MP4 nativo DJI en microSD a 4K/30; lista y descarga a Galería del teléfono. MP4 local de vista previa opcional a 720×1280 o 1280×720 y objetivo de hasta 24 fps con micrófono; botón superior alterna a vista horizontal completa | No es video nativo vertical ni 4K; el video original de mayor calidad se graba en microSD desde cámara DJI |
| GPS y GPX | Importa puntos de ruta, calcula distancia geodésica y dibuja la ruta para revisión | No envía GPX al Mini 2 ni sigue una bicicleta en vivo |
| Seguimiento de objetivo, QuickShots, Reverse Reveal, gestos y práctica | Hay configuración o simulación gráfica en Studio | No son órdenes de vuelo, reconocimiento real de gestos ni edición de video procesada |
| Distancia, mapa 3D y memoria 360° | No implementados | Requieren percepción, calibración, posición/actitud sincronizadas y pruebas de error |
| Evasión, frenado y navegación autónoma | No implementados | No se deben activar con estimación monocular experimental; el Mini 2 no admite evitación de obstáculos ni seguimiento visual automático; su sistema inferior de posicionamiento no equivale a detección frontal y lateral de obstáculos |

La ruta Waypoint del SDK V4 no está soportada por DJI Mini 2. El [documento de DJI sobre WaypointMission](https://developer.dji.com/api-reference/android-api/Components/Missions/DJIWaypointMission.html) lo enumera expresamente. La documentación general del SDK presenta FollowMe como misión basada en coordenadas que se actualizan continuamente, pero debe verificarse su disponibilidad para esta combinación concreta, cómo se alimenta el GPS del ciclista y la recuperación segura ante pérdida del enlace antes de considerar cualquier implementación. No equivale a seguimiento visual de una persona. La app conserva el vuelo manual mientras no se pruebe esa ruta de control. DJI especifica que Mini 2 no admite evitación de obstáculos ni seguimiento automático; sí describe un sistema de visión inferior para posicionamiento, que no detecta obstáculos por delante o a los lados. Fuente: [soporte DJI Mini 2](https://www.dji.com/support/product/mini-2).

## Cambios de ingeniería de las candidatas 0.9.8 y 0.9.9

- Un único callback estático administra el registro global DJI; las pantallas se suscriben y se desuscriben con su ciclo de vida. Evita dos llamadas de registro en paralelo desde la pantalla principal y la vista de vuelo.
- Los rótulos de versión usan `BuildConfig.VERSION_NAME`, evitando que la pantalla anuncie 0.9.5 aunque el APK tenga otra versión. Se añade un botón de un toque que alterna el recorte vertical 9:16 y la imagen horizontal DJI completa; el modo elegido también determina el formato del MP4 y se conserva al recrear la pantalla.
- La IA visual usa modo de flujo para solicitar IDs de seguimiento y conserva las cajas delgadas. Aumenta el trabajo de inferencia y debe medirse en el Honor; no se presenta como seguimiento del ciclista ni como detector de obstáculos de seguridad.
- En 0.9.8 el MP4 local se limitaba a 12 fps. La 0.9.9 solicita hasta 24 fps, limita la captura a 1280 px y reutiliza un bitmap para evitar asignar uno nuevo en cada cuadro. Además fija NTSC y añade grabación DJI nativa a 4K/30 en microSD, con acceso a la lista de videos para descargar el original a Galería. El MP4 nativo es horizontal; la guía 9:16 solo afecta la vista del teléfono. La tasa del MP4 local debe medirse en el Honor: el codificador puede variar según luz y carga, y la IA añade trabajo.
- El cálculo GPX usa una función geodésica reutilizable y pruebas unitarias para distancia, simetría, antípodas y coordenadas inválidas.
- Pruebas unitarias nuevas confirman que el simulador no produce avance del dron aunque detecte un objetivo. CI ejecuta esas pruebas antes de compilar y subir el APK.
- Todo lo anterior queda sujeto al resultado del Actions de esta rama; una compilación exitosa sigue sin reemplazar pruebas físicas.

## Selección de tecnología: decisión provisional basada en evidencia

No se selecciona un modelo ganador para Android hasta medirlo con el feed DJI en el Honor. Los benchmarks de escritorio o de conjuntos públicos no prueban latencia, temperatura, autonomía ni precisión a la escala de objetos que ve el Mini 2. ML Kit advierte que el modo de flujo puede requerir 30 o más cuadros para la primera detección; con el intervalo actual de 400 ms eso implica 12 segundos o más antes de inferencia, según el dispositivo. La detección múltiple también puede bajar el ritmo. La primera prueba del Honor debe medir esta demora.

| Área | Opción para evaluar | Motivo y licencia conocida | Prueba pendiente |
|---|---|---|---|
| Detección | RF-DETR Nano y Small | El repositorio oficial declara Apache 2.0 para ambos tamaños; sus tablas informan resultados en COCO. No son mediciones del Snapdragon | Exportar a ONNX, revisar operadores/precisión cuantizada y comparar latencia, memoria y recall para personas, bicicletas, motos, autos y obstáculos pequeños |
| Alternativa de detección | RT-DETR | Implementación oficial con licencia Apache 2.0; candidato para comparar, no ganador asumido | Mismo conjunto de video, mismo runtime y mismo teléfono |
| Profundidad/escena | MoGe-2 y Depth Anything V2 Small | MoGe informa mapas de profundidad y geometría con escala métrica; Depth Anything V2 tiene licencia Apache 2.0 para Small. Los resultados de GPU de escritorio no predicen rendimiento móvil | Medir error absoluto frente a distancias conocidas, diferentes luces, superficies y movimiento; confirmar licencia de pesos y dependencias |
| Máscara del objetivo | MobileSAM | Código oficial Apache 2.0; podría ayudar a separar una región escogida por el usuario | Medir coste y estabilidad de máscara sobre video; revisar los derechos de cada peso |
| Asociación de detecciones | ByteTrack, Kalman y flujo óptico | Pueden reducir saltos de ID entre cuadros; necesitan detecciones suficientes y no crean profundidad | Pérdidas y cambios de objetivo, ID switches, oclusiones, motion blur y latencia sostenida |
| Mapa espacial | OctoMap + ESDF | OctoMap publica la biblioteca principal bajo New BSD; un mapa de ocupación necesita datos de profundidad y pose fiables | Validar pose y profundidad antes de crear mapas; las vistas monoculares sin escala no bastan para declarar un corredor despejado |
| SLAM | Evaluar opciones visual-inerciales | ORB-SLAM3 se publica bajo GPLv3 y su repositorio indica que el uso cerrado comercial requiere contactar a los autores; no se incorpora sin resolver esa compatibilidad | Evaluar alternativa, calibración de cámara/IMU, deriva y licencia del binario y dependencias |
| Runtime móvil | ONNX Runtime con Qualcomm QNN EP | La documentación de ONNX Runtime indica QNN EP para Android en Snapdragon; requiere paquete/runtime y compatibilidad de grafo adecuados | Compilar para Android ARM64, probar fallback y medir en Snapdragon 8 Gen 3; el soporte genérico no garantiza aceleración de cada modelo |
| Voz/gestos | MediaPipe y Whisper | MediaPipe publica código Apache 2.0; Whisper publica su código bajo MIT. Revisar por separado los modelos y los datos antes de distribuir | Latencia, idiomas, falsos activadores, micrófono y funcionamiento sin Internet |
| Video | RIFE y Real-ESRGAN | Hay implementaciones bajo licencias permisivas, pero revisar repositorio, pesos y dependencias seleccionados | Tiempo de exportación, memoria, temperatura, artefactos y almacenamiento; la interpolación no equivale a captura real a 60 fps |

Fuentes primarias: [RF-DETR y licencias por tamaño](https://github.com/roboflow/rf-detr), [Depth Anything V2](https://github.com/DepthAnything/Depth-Anything-V2), [MoGe](https://github.com/microsoft/MoGe), [MobileSAM](https://github.com/ChaoningZhang/MobileSAM), [RT-DETR](https://github.com/lyuwenyu/RT-DETR), [MediaPipe](https://github.com/google-ai-edge/mediapipe), [ONNX Runtime QNN EP](https://onnxruntime.ai/docs/execution-providers/QNN-ExecutionProvider), [OctoMap](https://github.com/OctoMap/octomap) y [ORB-SLAM3](https://github.com/UZ-SLAMLab/ORB_SLAM3).

La licencia del código de una red no resuelve automáticamente la licencia de sus pesos, datasets, etiquetas, runtime ni librerías nativas. Se debe guardar un inventario SBOM/NOTICE antes de una publicación comercial. Este análisis técnico no sustituye revisión legal.

## Arquitectura objetivo

Mantener la integración DJI aislada del procesamiento con interfaces reemplazables: `VideoSource`, `Detector`, `DepthEstimator`, `TargetTracker`, `PoseProvider`, `WorldModel`, `SafetyMonitor` y `MediaExporter`. Las pantallas consumen resultados con marca de tiempo; los módulos IA no deben invocar el SDK de vuelo. Una futura puerta de comandos quedaría separada, deshabilitada por defecto y exigiría confirmación del piloto.

El orden de trabajo recomendado es: (1) estabilidad de conexión, telemetría y compilación firmada; (2) evaluación visual no controladora; (3) selección/recuperación de objetivo con métricas de seguimiento; (4) estimación espacial y GPX como asistencia de planificación; (5) exportación audiovisual; (6) evaluar cualquier automatización solo cuando las fases anteriores y las pruebas de seguridad den evidencia suficiente.

## Plan de validación y salida

1. **CI:** pruebas unitarias y APK Android 16/API 36; conservar logs y artefacto del mismo commit.
2. **Instalación:** abrir/cerrar la app repetidamente en Android 16, revisar permisos, navegación de regreso, grabación, almacenamiento y rotación.
3. **Conexión:** conectar RC-N1 por USB, abrir DJI Fly para confirmar el enlace previo si corresponde, abrir FarusFly, registrar SDK, probar desconexión/reconexión y revisar que no cierre el proceso.
4. **Video:** confirmar cuadros recientes, reinicio tras cambiar de pantalla y grabación MP4 con pistas de video/audio reproducibles.
5. **Centro:** comprobar telemetría, calibración, resolución y RTH en tierra antes de probar cualquier control.
6. **IA:** reproducir escenas conocidas; registrar categoría, recall, IDs, latencia p50/p95, memoria, temperatura y batería en sesiones sostenidas. No usar alertas como sistema anticolisión.
7. **Comercial:** añadir licencia del producto y avisos de terceros, política de privacidad, proceso de soporte/actualización, firma de lanzamiento protegida y revisión de términos DJI/Google/Qualcomm/modelos.

## Bloqueos de liberación comercial

- El repositorio no contiene licencia del producto FarusFly.
- GitHub Actions genera APK debug, no un release firmado con una clave privada protegida.
- No hay evidencia de instalación/prueba en el Honor 400 Pro ni de prueba con Mini 2/RC-N1 en esta revisión.
- No se ha cerrado el inventario de licencias de SDK, pesos, datos, marcas o dependencias.
- No se debe promocionar seguimiento autónomo, detección de obstáculos, distancia métrica, evasión o 4K vertical como funciones disponibles.

