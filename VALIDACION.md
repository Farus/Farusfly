# FarusFly - validación vigente

## Evidencia disponible en la rama candidata

- La candidata 0.9.37 (versionCode 55) añade lo básico para volar: HUD de telemetría en la pantalla de cámara, barra de vuelo manual (despegar, aterrizar, RTH, cancelar RTH y gimbal) y tarjeta «VUELO MANUAL» en Centro de Vuelo, con confirmación del piloto y comprobaciones de seguridad. Conserva todo lo de 0.9.36 (exportación del registro de sesión por `FileProvider`), 0.9.35 (líneas `event`), 0.9.34 (registro JSONL local, firma estable opcional) y lo anterior (vegetación y ramas, seguimiento visual, audio ambiente, microSD, captura). La precisión real de la visión y el funcionamiento de los comandos de vuelo deben medirse en Honor 400 Pro y Mini 2.
- El registro de sesión se escribe en `Android/data/cl.farus.farusfly/files/sessions/` y no requiere permisos. Sus reglas (histéresis de 2 s por clase y fuente, límite de 2.000 eventos y resumen) tienen pruebas unitarias con Java puro; el escritor Android no se ha ejecutado todavía en un teléfono. Un fallo de escritura desactiva el registro sin afectar la vista ni las alertas.
- EfficientDet-Lite2 INT8 procesa cuadros de hasta 640 px. Persona, bicicleta y motocicleta reciben IDs asociados por posición, solapamiento y predicción breve; el usuario puede tocar una caja para marcarla. Los bordes conservan durante 3,5 s recordatorios de textura u objetos, pero no observan fuera de cámara. Distancia en metros sigue no validada.
- La vegetación y las ramas no usan una clase COCO: las estima `VegetationEstimator` con color, textura y orientación de bordes, en cuadros reducidos a 176 px de ancho. Dibuja su propia caja (`POSIBLE VEGETACIÓN`, `POSIBLE RAMA`) y solo alerta. Dispone de 8 pruebas unitarias con cuadros sintéticos (cielo limpio, copa densa en el corredor, vegetación en una esquina, superficie verde lisa, pared gris, rama fina diagonal, tablero de alta frecuencia y entrada inválida). Es una heurística: su precisión real, sus falsos positivos y su comportamiento con follaje real no están medidos.
- El simulador autónomo está aislado del SDK DJI. Una prueba unitaria ejecuta 1.200 pasos, exige movimiento, una maniobra de evitación o detención y ausencia de colisión virtual. Los obstáculos están programados y no prueban percepción real.
- La grabación ambiente del Honor se guarda como pista temporal AAC. Al elegir el video más reciente de la microSD, MediaExtractor/MediaMuxer alinea ambas pistas y guarda una copia con audio en Galería; el original DJI permanece intacto.
- El modo de entrada de voz del teléfono puede atenuar ruido según el fabricante, pero no elimina de forma garantizada el sonido de hélices. Acercar el teléfono al sujeto o usar un micrófono externo mejora la relación señal/ruido.
- El cálculo GPX se ejecuta con distancia geodésica y dispone de pruebas unitarias.
- El cálculo del recorte 9:16 dispone de pruebas unitarias para la fuente 4K del Mini 2, los extremos del control de encuadre y video ya vertical.
- Las pruebas del simulador confirman que nunca genera avance real del dron.
- GitHub Actions ejecuta `testDebugUnitTest` antes de `assembleDebug`. El enlace y el resultado más reciente deben leerse en Actions para esta rama.

## Acceso a microSD DJI

- VIDEOS microSD intenta el modo de descarga DJI y, si el Mini 2 lo rechaza, prueba reproducción. La lista solicita miniaturas reales de los videos con `MediaFile.fetchThumbnail`; si DJI no las entrega, conserva una fila seleccionable con aviso. La descarga usa `MediaFile.fetchFileData`.
- El video copiado se guarda en `Movies/FarusFly` y queda disponible desde Galería; el original de la tarjeta no se modifica.
- Para probarlo hacen falta el Mini 2 encendido y en tierra, RC-N1 conectado al teléfono, tarjeta microSD insertada y FarusFly registrada correctamente en DJI.

## Validación física en tierra (8 de diciembre de 2026)

Sesión con Honor 400 Pro (Android 16), RC-N1 y DJI Mini 2, APK `FarusFly-0.9.32-DJI-debug.apk` obtenida del artefacto de CI (136.639.239 bytes, SHA-256 `a285209b14ff8bea860adc51053d85d56a811e58046e618c059273c9fda2e3c9`). El Mini 2 permaneció en el suelo, con hélices retiradas y motores apagados durante toda la sesión.

- El operador informa que se completaron sin fallos los bloques de captura y microSD (foto, video 4K/30, miniaturas, descarga, clip corto), audio ambiente y ajuste de sincronización, alertas de IA con persona, bicicleta, motocicleta y auto, exportación 9:16, Centro de Vuelo en tierra, estabilidad de la sesión y simulador del Studio.
- El error `INVALID_APP_KEY` (255) observado en sesiones anteriores no se reprodujo con esta APK. Corresponde a una compilación previa sin la clave real en el manifiesto, no a un fallo del registro DJI ni de la app.
- La app registrada en DJI Developer sigue siendo FARUSFLY (ID 202569), tipo Mobile SDK, plataforma Android, Package Name `cl.farus.farusfly`; el metadato `com.dji.sdk.API_KEY` del APK coincide con la clave del portal (misma huella SHA-256).
- Registro cualitativo del operador: no se anotaron tiempos de descarga, desfase exacto de audio, porcentaje de batería consumido, temperatura del teléfono ni precisión/recall de la IA. Esos valores siguen sin medir.
- No se realizó ninguna prueba de vuelo. Las alertas de IA se validaron con el dron inmóvil y no se usaron para decidir que una ruta estaba despejada.

## APK candidata 0.9.33 de CI

- Artefacto del workflow del commit `2684fbf` (run `48135858204`, conclusión `success`), descargado como `FarusFly-0.9.33-final.zip` y copiado a `FarusFly-0.9.33-CI-debug.apk`.
- APK `app-debug.apk`: 136.645.827 bytes, SHA-256 `e324730120ea8f76e7be9709cacf088db8706d4dfdf0dc828067c639bea63c1d`, `versionCode 51`, `versionName 0.9.33`, `minSdk 26`, `targetSdk 36`.
- El metadato `com.dji.sdk.API_KEY` del APK tiene 24 caracteres, no es el marcador de relleno y su huella SHA-256 coincide con la clave real registrada en el portal DJI. La clave no se imprime ni se documenta.
- Firma verificada con el esquema v2 de Android, certificado `804cf2b572461ddacc634efb5328b5c0ce9ad0b13689cf1245c3e42214f20b8a`. **La huella del certificado de firma cambia en cada compilación de CI**, porque el runner crea un `debug.keystore` nuevo. Por eso esta APK no se instala como actualización sobre la 0.9.32 ni sobre otra compilación anterior: hay que desinstalar FarusFly antes de instalarla, y eso borra los datos locales de la app. No es un fallo de la app.
- Sigue siendo una APK de depuración de CI, no un release comercial firmado.

## APK candidata 0.9.34 de CI

- Incluye el registro de sesión local en JSONL (`SessionRecorder`, `SessionLog`, `HazardEvent`) y la firma estable opcional documentada en [docs/FIRMA_ESTABLE.md](docs/FIRMA_ESTABLE.md).
- `app/build.gradle` usa un keystore fijo solo si existen `FARUSFLY_KEYSTORE_PATH`, `FARUSFLY_STORE_PASSWORD`, `FARUSFLY_KEY_ALIAS` y `FARUSFLY_KEY_PASSWORD`; si falta alguno, vuelve a la firma debug de siempre y CI no se rompe. Verificado localmente con un keystore de prueba: el certificado del APK coincidió con el keystore, y sin variables se usó el certificado debug. El keystore de prueba se borró.
- Si los secretos de firma estable están configurados, la primera APK estable aún exige **un** desinstalado sobre una APK anterior de CI (la firma cambió). A partir de ahí se instala encima sin perder datos.
- Las 49 pruebas unitarias pasan en local (11 clases).
- Artefacto del workflow del commit `c36ec86` (run `48201690494`, conclusión `success`), descargado como `FarusFly-0.9.34-CI-debug.apk` en `C:\Users\Farus\Downloads`.
- APK `app-debug.apk`: 136.652.035 bytes, SHA-256 `7ad2672ec993962916cf209a1f94e0285a75bb99f54ea801ac86d351d0641e48`, `versionCode 52`, `versionName 0.9.34`, `minSdk 26`, `targetSdk 36`.
- El metadato `com.dji.sdk.API_KEY` del APK tiene 24 caracteres, no es el marcador de relleno y su huella SHA-256 coincide con la clave real registrada en el portal DJI.
- Firma verificada con el esquema v2 de Android, certificado `f43768af6531ea95560ca4f1933e6d1371f27199763afff2714beb9a0927e449`. Como no hay secretos de firma estable configurados, esta compilación usa el `debug.keystore` efímero del runner: cambia en cada ejecución y obliga a desinstalar antes de instalar otra APK de CI.

## APK candidata 0.9.35 de CI

- Añade líneas `event` al registro de sesión: inicio de sesión, conexión y desconexión del Mini 2, IA iniciada y detenida. Las notas idénticas se agrupan durante 2 s.
- Artefacto del workflow del commit `e71b545` (run `48202448939`, conclusión `success`), descargado como `FarusFly-0.9.35-CI-debug.apk` en `C:\Users\Farus\Downloads`.
- APK `app-debug.apk`: 136.652.575 bytes, SHA-256 `9af469a6789f996b3b23f915c1e44d6414e8cf2f0e148c8c1086dc9ea9df1257`, `versionCode 53`, `versionName 0.9.35`, `minSdk 26`, `targetSdk 36`.
- El metadato `com.dji.sdk.API_KEY` del APK tiene 24 caracteres, no es el marcador de relleno y su huella SHA-256 coincide con la clave real registrada en el portal DJI.
- Firma verificada con el esquema v2 de Android, certificado `e78d1efadf7ec6d5a37be8f33c4c0b80f29c9edde5828a4059d0a140d92d05dd`. Sigue siendo el `debug.keystore` efímero del runner.
- Es la APK recomendada para el protocolo B0–B9: es la primera que deja evidencia estructurada de la sesión.
- El workflow ahora verifica el APK antes de publicarlo: falla si falta, si `versionName` no coincide con `app/build.gradle`, si la firma no verifica o si la clave DJI es el marcador de relleno. Publica versión, tamaño, SHA-256 y certificado en el resumen del job. Verificado en el run `48203271719` (commit `4fd055e`, `success`).

## APK candidata 0.9.36 de CI

- Añade la exportación del registro de sesión desde **Centro de Vuelo**: tarjeta «REGISTRO DE SESIÓN» con recuento y último archivo, y botón **COMPARTIR ÚLTIMO REGISTRO** que comparte el `.jsonl` más reciente mediante `FileProvider` (solo lectura, sin permisos de almacenamiento). Nueva clase pura `SessionFiles` con pruebas unitarias (último, orden por fecha, tamaño legible, carpeta vacía o inexistente).
- 53 pruebas unitarias pasan en local (12 clases), 0 fallos.
- Artefacto del workflow del commit `d0368ec` (run `50189310384`, conclusión `success`), descargado como `FarusFly-0.9.36-CI-debug.apk` en `C:\Users\Farus\Downloads`.
- APK `app-debug.apk`: 136.654.239 bytes, SHA-256 `53b4abee3ce0a41488c421776fdd677c37aea9830635a87654d0a879faab9fb3`, `versionCode 54`, `versionName 0.9.36`, `minSdk 26`, `targetSdk 36`.
- El metadato `com.dji.sdk.API_KEY` del APK tiene 24 caracteres, no es el marcador de relleno y su huella SHA-256 coincide con la clave real registrada en el portal DJI.
- Firma verificada con el esquema v2 de Android, certificado `195f3a404583b50fc027c64bb553d6e8d62da80c2460616889bf659e1f3b9c02`. Sigue siendo el `debug.keystore` efímero del runner: cambia en cada ejecución y obliga a desinstalar antes de instalar otra APK de CI.
- El botón de compartir y la tarjeta se verificaron solo por compilación y pruebas JVM de `SessionFiles`; el `FileProvider` y el selector de Android aún no se han ejecutado en el Honor 400 Pro.

## APK candidata 0.9.37 de CI

- Añade lo básico para volar con el Mini 2: HUD de telemetría (batería, satélites GPS, altura, distancia a Home, velocidad, modo, estado y RTH activo) y barra de vuelo manual en la pantalla de cámara; tarjeta «VUELO MANUAL» y telemetría ampliada en Centro de Vuelo. Comandos: despegar (`startTakeoff`), aterrizar (`startLanding` o `confirmLanding` si el dron pide confirmación), RTH (`startGoHome`), cancelar RTH (`cancelGoHome`) y gimbal en pasos de 10° dentro de -90°..+20°. Cada comando real exige confirmación explícita y comprobaciones previas de conexión, telemetría y estado. `FlightTelemetry` concentra el formato del HUD, los límites de gimbal y los bloqueos, con pruebas JVM.
- La IA de obstáculos sigue siendo solo de aviso y no controla, frena ni evita; el pilotaje manual se hace con los RC-N1. No se implementaron virtual sticks ni movimiento autónomo.
- 63 pruebas unitarias pasan en local (13 clases), 0 fallos.
- Artefacto del workflow del commit `a11bd53` (run `50192109735`, conclusión `success`), descargado como `FarusFly-0.9.37-CI-debug.apk` en `C:\Users\Farus\Downloads`.
- APK `app-debug.apk`: 136.666.843 bytes, SHA-256 `c5d7963cae21a304de3b79fa122d71715dd6ff2a796cb6273a4ace4117249b66`, `versionCode 55`, `versionName 0.9.37`, `minSdk 26`, `targetSdk 36`.
- El metadato `com.dji.sdk.API_KEY` del APK tiene 24 caracteres, no es el marcador de relleno y su huella SHA-256 coincide con la clave real registrada en el portal DJI.
- Firma verificada con el esquema v2 de Android, certificado `1822ac4d7df45884e275b5bdb71f1b967df75b56ca2fda54b46373c3d02e0e93`. Sigue siendo el `debug.keystore` efímero del runner: cambia en cada ejecución y obliga a desinstalar antes de instalar otra APK de CI.
- El HUD, la telemetría ampliada, la barra de vuelo, la tarjeta «VUELO MANUAL», los diálogos de confirmación, los bloqueos, los comandos de despegue/aterrizaje/RTH/cancelar RTH y el gimbal se verificaron solo por compilación y pruebas JVM de `FlightTelemetry`; no se han ejecutado en el Honor 400 Pro ni en el Mini 2. El vuelo B10 no se ha realizado.

## Validación pendiente

- Probar en tierra (B7, hélices retiradas y motores apagados) el HUD, la telemetría ampliada, el gimbal y los bloqueos de despegue/aterrizaje/RTH; y en vuelo manual real (B10, opcional) los comandos de despegue, aterrizaje, RTH y cancelar RTH, con confirmación del piloto y zona despejada. Ninguno de estos controles se ha ejecutado todavía en el Honor 400 Pro ni en el Mini 2.

- Repetir la sesión de tierra registrando cifras: tiempo de descarga por archivo, desfase de audio al inicio y al final de clips de 1, 5 y 10 minutos, batería y temperatura del Honor tras 20–30 minutos de uso.
- Medir latencia p50/p95, FPS y precisión/recall de personas, bicicletas y vehículos con videos etiquetados y referencias de distancia. Las cajas no miden metros ni despejan una ruta. EfficientDet-Lite2 no tiene etiquetas árbol/ramas.
- Probar la app en vuelo real, siempre con control manual del piloto: vista en directo, grabación 4K/30 en la microSD, alertas de IA sobre terreno real y descarga del clip después de aterrizar. No hay vuelo autónomo ni evitación de obstáculos.
- Medir la estimación de vegetación y ramas con imágenes reales del Mini 2: árboles a distintas distancias y horas del día, ramas finas contra cielo, follaje seco, sombras, paredes y toldos verdes. Registrar aciertos y falsos positivos antes de describirla como reconocimiento. Una caja ausente no despeja la ruta.
- Seguir el protocolo medible de [docs/PRUEBAS_FISICAS.md](docs/PRUEBAS_FISICAS.md) y devolver la tabla rellenada, de modo que las sesiones queden con cifras y no como anécdota.
- Confirmar en el Honor 400 Pro que el JSONL de sesión se crea, contiene la cabecera (versión, dispositivo, hash del modelo), registra eventos y termina con un resumen; extraerlo con `adb pull` o con «COMPARTIR ÚLTIMO REGISTRO» y adjuntarlo a las pruebas. El escritor Android y el botón de compartir aún no se han ejecutado en un teléfono.
- Verificar la firma estable con dos compilaciones consecutivas que compartan el mismo certificado y comprobar que la segunda se instala sobre la primera sin desinstalar.

## Límites

- GPX es vista previa y planificación; WaypointMission V4 no está soportada por DJI Mini 2.
- No hay ActiveTrack visual ni evitación de obstáculos nativa en Mini 2.
- Studio, Reverse Reveal, QuickShots de ejemplo, gestos y seguimiento simulado no envían órdenes al dron.
- La grabación nativa DJI se configura a 4K/30 y guarda el original horizontal en microSD; VIDEOS microSD descarga el archivo completo a Galería / FarusFly. La vista en vivo no se recorta y marca con líneas finas el encuadre central 9:16. Ya no hay grabación local de la vista del teléfono.
- CREAR VIDEO VERTICAL reencuadra el original descargado y exporta MP4 2160 × 3840 reescalado; su calidad y velocidad de codificación en Honor 400 Pro aún requieren prueba física. El original horizontal no se reemplaza.
- Compilar APK no prueba el equipo físico ni equivale a un release comercial firmado.

La auditoría completa, selección tecnológica y situación de licencias están en [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md).
