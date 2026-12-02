# FarusFly — integración y validación

## Base integrada

- DJI Mobile SDK V4, registro de aplicación y vista previa DJI en modo de solo lectura.
- Alertas visuales en el teléfono con ML Kit Object Detection y una zona virtual.
- Grabación del flujo DJI con audio del micrófono en MP4, además de grabación de audio independiente.
- La grabación MP4 de FarusFly usa la vista previa, limitada actualmente a 1280×720 y 12 fps; no sustituye la captura original en microSD.
- Pantalla Studio con perfil editable de bicicleta/motocicleta (15 m horizontal, 8 m relativa al despegue por defecto), ejemplos de QuickShots, Reverse Reveal AI y simulador local de vuelo.
- Presets de intención para vertical 9:16, 60 fps e IA de audio/video.
- Botones de gesto demostrativo para ilustrar el flujo de interacción.

## Límites funcionales actuales

- Ningún perfil o botón del Studio envía órdenes al Mini 2.
- El simulador usa coordenadas virtuales y no GPS del teléfono.
- Las vistas de QuickShots y gestos son demostraciones gráficas, no detección en vivo.
- No se incluye reconocimiento biométrico del propietario, reconocimiento de manos, interpolación IA de cuadros, exportación vertical 4K ni reducción IA de ruido.
- La cámara Mini 2 graba 4K y 2.7K hasta 30 fps, o 1080p hasta 60 fps. DJI especifica que no tiene seguimiento automático de objetos ni evitación de obstáculos.
- ML Kit entrega cuadros visuales experimentales; no calcula profundidad ni distancia real.

## Antes de entregar un APK

1. Compilar `gradle :app:assembleDebug` con Android SDK 36, Gradle 8.13, JDK 17 y `DJI_APP_KEY`.
2. Instalar y abrir en el teléfono objetivo para revisar navegación y permisos.
3. Con el Mini 2 inmovilizado y hélices retiradas, comprobar registro DJI y video.
4. Revisar grabación MP4 con pista de video y micrófono.
5. Probar cada simulación sin aeronave y confirmar que no aparece ningún flujo de órdenes DJI.
6. Sólo después, validar imagen y latencia con el dron en un entorno controlado, manteniendo siempre el mando manual.

La rama candidata 0.9.7 ejecuta pruebas unitarias y compilación mediante GitHub Actions. La prueba con el Honor 400 Pro, el RC-N1 y el Mini 2 sigue pendiente. Ver [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md) para estado y criterios vigentes.

