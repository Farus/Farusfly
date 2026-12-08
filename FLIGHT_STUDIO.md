# FarusFly Studio — alcance y límites

La matriz funcional vigente está en [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md). Este archivo describe solo los controles y demostraciones de Studio.

## Perfil de seguimiento en práctica

- Objetivo: bicicleta o motocicleta.
- Separación horizontal de referencia: 15 m (editable, 5–40 m).
- Altura relativa al punto de despegue: 8 m (editable, 0–25 m).
- Encuadre planificado: 9:16.
- Audio: el perfil puede incluir el micrófono del teléfono; la mejora por IA todavía no está integrada.
- Estado: configuración y visualización solamente. La aplicación no mueve el dron ni mantiene distancia de un objetivo real.

## Reverse Reveal AI

| Parámetro | Valor de práctica |
|---|---:|
| Distancia inicial | 15 m |
| Distancia final | 40 m |
| Altura inicial | 8 m |
| Altura final | 25 m |
| Duración | 20 s |
| Inversión de video | Solicitada |
| Audio IA | Solicitado |

La vista muestra el movimiento de salida y ascenso. La inversión, interpolación 60 fps y mejora de audio necesitan postproducción real; este módulo no crea un MP4 procesado.

## Ejemplos de QuickShots DJI Mini 2

Studio muestra ejemplos de Dronie, Helix, Rocket, Circle y Boomerang. Son rutas animadas, no la ejecución de QuickShots. DJI describe estas modalidades en DJI Fly; FarusFly no las inicia.

## Simulador

El mapa es un plano local en metros desde el despegue virtual. Controles de avance, retroceso, izquierda, derecha, subida y bajada actualizan distancia y altura. No lee ni altera GPS, ni controla la aeronave.

La autonomía virtual añade un objetivo móvil y obstáculos perfectos etiquetados como árbol, ramas y muralla. El dron virtual intenta mantener 10 m de separación, busca un desvío lateral y se detiene si no encuentra un corredor con margen. Estas etiquetas pertenecen al escenario programado: no significan que la cámara o el modelo del APK reconozcan esos elementos en el mundo real. La salida hacia DJI permanece bloqueada.

## Video y audio

- 9:16 es un preset de encuadre. La cámara Mini 2 graba 4K horizontal; un recorte vertical reduce la zona original y el escalado a salida 4K no añade detalle nativo.
- 60 fps es un preset. La cámara permite hasta 30 fps en 4K/2.7K y hasta 60 fps en 1080p.
- La interpolación IA 30→60 fps no está incluida.
- El micrófono del teléfono se puede grabar con el video. La denoising IA no está incluida.
- La captura MP4 actual codifica la vista previa de FarusFly a 1280×720 y 12 fps; no guarda el original 4K del dron. Para conservarlo, graba en la microSD con DJI Fly.

## Propietario y gestos

La pantalla ilustra acciones para palma abierta, brazos extendidos y brazo elevado. No activa la cámara, no reconoce la identidad del propietario y no interpreta gestos reales. Un futuro reconocimiento local necesita enrolamiento con consentimiento, modelo facial y de manos, medidas contra falsas activaciones y pruebas en equipo real.

## Límite del Mini 2

DJI especifica que el Mini 2 no sigue automáticamente objetos ni dispone de evitación de obstáculos. Por eso este Studio mantiene las órdenes de vuelo bloqueadas y separa claramente la simulación de una misión real.

