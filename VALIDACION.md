# FarusFly - validación vigente

## Evidencia disponible en la rama candidata

- La candidata 0.9.33 (versionCode 51) añade la estimación de vegetación y ramas sobre la vista en directo y conserva todo lo de 0.9.32 (audio ambiente, microSD, captura y seguimiento visual). La precisión real debe medirse en Honor 400 Pro y Mini 2.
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

## Validación pendiente

- Repetir la sesión de tierra registrando cifras: tiempo de descarga por archivo, desfase de audio al inicio y al final de clips de 1, 5 y 10 minutos, batería y temperatura del Honor tras 20–30 minutos de uso.
- Medir latencia p50/p95, FPS y precisión/recall de personas, bicicletas y vehículos con videos etiquetados y referencias de distancia. Las cajas no miden metros ni despejan una ruta. EfficientDet-Lite2 no tiene etiquetas árbol/ramas.
- Probar la app en vuelo real, siempre con control manual del piloto: vista en directo, grabación 4K/30 en la microSD, alertas de IA sobre terreno real y descarga del clip después de aterrizar. No hay vuelo autónomo ni evitación de obstáculos.
- Medir la estimación de vegetación y ramas con imágenes reales del Mini 2: árboles a distintas distancias y horas del día, ramas finas contra cielo, follaje seco, sombras, paredes y toldos verdes. Registrar aciertos y falsos positivos antes de describirla como reconocimiento. Una caja ausente no despeja la ruta.
- Seguir el protocolo medible de [docs/PRUEBAS_FISICAS.md](docs/PRUEBAS_FISICAS.md) y devolver la tabla rellenada, de modo que las sesiones queden con cifras y no como anécdota.

## Límites

- GPX es vista previa y planificación; WaypointMission V4 no está soportada por DJI Mini 2.
- No hay ActiveTrack visual ni evitación de obstáculos nativa en Mini 2.
- Studio, Reverse Reveal, QuickShots de ejemplo, gestos y seguimiento simulado no envían órdenes al dron.
- La grabación nativa DJI se configura a 4K/30 y guarda el original horizontal en microSD; VIDEOS microSD descarga el archivo completo a Galería / FarusFly. La vista en vivo no se recorta y marca con líneas finas el encuadre central 9:16. Ya no hay grabación local de la vista del teléfono.
- CREAR VIDEO VERTICAL reencuadra el original descargado y exporta MP4 2160 × 3840 reescalado; su calidad y velocidad de codificación en Honor 400 Pro aún requieren prueba física. El original horizontal no se reemplaza.
- Compilar APK no prueba el equipo físico ni equivale a un release comercial firmado.

La auditoría completa, selección tecnológica y situación de licencias están en [AUDITORIA_Y_PLAN_FARUSFLY_AI.md](AUDITORIA_Y_PLAN_FARUSFLY_AI.md).
