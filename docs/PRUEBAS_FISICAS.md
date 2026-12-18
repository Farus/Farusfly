# Protocolo de pruebas físicas

Objetivo: convertir las pruebas en **datos medibles** para cerrar la aplicación, no en
impresiones. Cada bloque tiene pasos, qué registrar y un criterio de aceptación.

Este protocolo complementa [VALIDACION.md](../VALIDACION.md).

## 1. Seguridad (obligatorio)

- **Hélices retiradas y motores apagados** en todos los bloques de tierra (B0-B9).
- No despegar en B0-B9. Si el dron se enciende para la microSD o para B7, queda en el suelo y
  sin hélices.
- El bloque de vuelo (B10) es opcional, con **piloto manual**, hélices puestas, zona
  despejada, normativa local y sin usar la IA para decidir la ruta. Los comandos de
  despegue, aterrizaje, RTH y cancelar RTH piden confirmación en la app; la IA de
  obstáculos solo genera avisos y no controla, frena ni evita nada.
- Si el dron rechaza un comando o el comportamiento no es el esperado, aterrizar
  manualmente con el RC-N1, anotar el mensaje literal y no repetir el vuelo hasta revisarlo.
- Nunca apuntar el dron encendido a personas.
- Si algo huele a quemado, se calienta o aparece un aviso de batería, apagar y anotar.

## 2. Material

- Honor 400 Pro con Android 16 y batería > 80 %.
- RC-N1, cable, DJI Mini 2 con batería cargada y microSD con clips de prueba.
- APK de CI más reciente; a la fecha de este documento, la `0.9.37` con registro de sesión y vuelo manual básico (telemetría, despegue, aterrizaje, RTH, cancelar RTH y gimbal).
- Cronómetro o el del teléfono.
- Termómetro/app de temperatura y capturas de pantalla.
- Opcional: PC con `adb` para capturar `logcat`.

## 3. Antes de empezar

1. Si viene de una APK anterior de CI, **desinstalar** FarusFly (la firma cambió).
2. Instalar la APK más reciente.
3. Verificar versión:

```powershell
adb shell dumpsys package cl.farus.farusfly | Select-String versionName
```

Debe coincidir con la versión de la APK instalada (`0.9.37` para la build actual).

4. Anotar: fecha, hora, lugar, temperatura ambiente, luz (sol/nublado/sombra), versión
   de Android y modelo del teléfono.

## 4. Bloques

### B0 — Arranque y registro

**Pasos:** abrir FarusFly, conectar RC-N1 y esperar el registro DJI.

**Registrar:** tiempo hasta vista en directo (s), mensajes de error literales, si el
registro se repite al reconectar.

**Aceptación:** vista en directo sin `INVALID_APP_KEY`; reconexión sin reiniciar la app.

### B1 — Vista y estabilidad de imagen

**Pasos:** 3 minutos con la cámara en el suelo apuntando a una escena con movimiento
(personas o tráfico a distancia segura).

**Registrar:** FPS percibido (fluido/cortado), congelaciones, tiempo hasta recuperar
tras tapar la cámara.

**Aceptación:** sin congelación permanente; recuperación < 3 s.

### B2 — Cámara y captura

**Pasos:** foto, vídeo 4K/30 y fotograma de vídeo.

**Registrar:** tiempo de guardado, si aparece en Galería, resolución real del archivo.

**Aceptación:** los tres modos guardan un archivo legible.

### B3 — microSD

**Pasos:** abrir VIDEOS microSD, listar, ver miniaturas, descargar un clip de ~1 min.

**Registrar:** tiempo de listado (s), nº de miniaturas reales, tiempo de descarga (s),
tamaño (MB), si el original permanece intacto.

**Aceptación:** descarga completa y reproducible; lista utilizable aunque falten
miniaturas.

### B4 — Audio y sincronización

**Pasos:** grabar 1 clip de 1 min y otro de 5 min con audio ambiente; sincronizar.

**Registrar:** desfase al inicio y al final (en cuadros o ms), duración del proceso (s).

**Aceptación:** desfase estable y < 1 cuadro al inicio; sin deriva creciente.

### B5 — IA de objetos (COCO)

**Pasos:** 20 escenas cortas con persona, bicicleta, motocicleta y auto, a distancias
seguras. Anotar aciertos, falsos positivos y falsos negativos.

**Registrar:** tabla de 20 filas (clase, ¿detectado?, distancia aproximada, luz,
confianza mostrada).

**Aceptación:** ≥ 16/20 detecciones correctas de la clase principal; sin alarmas
continuas en escena vacía.

### B6 — Vegetación y ramas (heurística)

**Pasos:** 10 escenas con árbol a 5, 15 y 30 m; 5 escenas de ramas contra cielo; 5
negativas (pared verde, toldo, sombra, poste, cielo limpio).

**Registrar:** por escena: ¿caja?, etiqueta mostrada, ¿acierto?, comentario.

**Aceptación provisional:** identificar árboles a ≤15 m en ≥ 7/10; no alertar en ≥ 4/5
negativas. Es una heurística: este bloque mide su línea base, no la valida como
reconocimiento.

### B7 - Centro de vuelo y HUD en tierra

**Pasos:** con hélices retiradas y motores apagados: consultar la tarjeta de estado y el HUD de la pantalla de cámara (batería, satélites GPS, altura, distancia a Home, velocidad, modo, RTH), fijar límites, intentar calibrar con motores apagados y con motores encendidos (sin hélices), actualizar Home y probar la tarjeta **VUELO MANUAL** y la barra de vuelo (despegue, aterrizaje y RTH deben quedar bloqueados en tierra; gimbal ▲/▼ debe moverse en pasos de 10° dentro de -90°..+20°).

**Registrar:** qué se bloquea y con qué mensaje; valores aplicados; telemetría mostrada frente a la del DJI Fly; posición del gimbal tras cada pulsación; si los diálogos de confirmación aparecen y cancelan correctamente.

**Aceptación:** las calibraciones se bloquean con motores encendidos; los límites se aplican y persisten; el HUD coincide con la telemetría del dron; despegue/aterrizaje/RTH se rechazan en tierra con mensaje claro; el gimbal respeta los límites.

### B8 — Consumo y temperatura

**Pasos:** 30 minutos de uso continuo con vista en directo e IA activa.

**Registrar:** batería inicial/final (%), temperatura del teléfono al inicio, a los 15 y
a los 30 min, avisos térmicos.

**Aceptación:** sin cierre por temperatura; consumo anotado.

### B9 — Reinicio y reconexión

**Pasos:** cerrar la app, desconectar el cable, reconectar y reabrir.

**Registrar:** si recupera la vista sin reiniciar el dron; mensajes.

**Aceptación:** recuperación en < 10 s sin reiniciar la app.

### B10 - Vuelo real básico (opcional, piloto manual)

**Pasos:** en zona despejada, con hélices puestas, GPS estable, normativa local y batería suficiente: despegar con **DESPEGAR** y confirmar; mantener hover con el RC-N1; mover el gimbal ▲/▼ y anotar el ángulo mostrado; aterrizar con **ATERRIZAR** (y confirmar si el dron pide confirmación); en un segundo despegue corto, activar **RTH** y, si es seguro, probar **CANCELAR RTH**; aterrizar manualmente con el RC-N1 si es necesario.

**Registrar:** altura y satélites antes de despegar; si el diálogo de confirmación aparece; tiempo hasta despegue/aterrizaje/RTH; mensajes literales del SDK o del dron; valores del HUD (batería, altura, distancia, velocidad, modo, RTH activo); posición del gimbal; comportamiento de las alertas de IA; si el piloto tuvo que tomar el control con el RC-N1.

**Aceptación:** cada comando exige confirmación y solo se envía con conexión y telemetría válidas; el RTH y su cancelación funcionan como se describe; el piloto mantiene el control manual en todo momento y la IA solo avisa. Cualquier rechazo del dron o comportamiento inseguro se anota como fallo y no se repite el vuelo hasta revisarlo.

## 5. Tabla de registro

Copiar y rellenar una fila por paso. Sin esta tabla, la sesión queda como anécdota.

| Bloque | Paso | Resultado (OK/FALLO/PARCIAL) | Tiempo (s) | Medición | Observaciones |
|---|---|---|---|---|---|
| B0 | Registro |  |  |  |  |
| B1 | Vista 3 min |  |  |  |  |
| B2 | Foto |  |  |  |  |
| B2 | Vídeo 4K/30 |  |  |  |  |
| B3 | Listado microSD |  |  |  |  |
| B3 | Descarga 1 min |  |  |  |  |
| B4 | Sincronía 5 min |  |  |  |  |
| B5 | 20 escenas IA |  |  |  |  |
| B6 | 20 escenas vegetación |  |  |  |  |
| B7 | Calibración bloqueada |  |  |  |  |
| B7 | HUD y telemetría en tierra |  |  |  |  |
| B7 | Comandos bloqueados en tierra |  |  |  |  |
| B7 | Gimbal ▲/▼ en tierra |  |  |  |  |
| B8 | 30 min consumo |  |  |  |  |
| B9 | Reconexión |  |  |  |  |
| B10 | Despegue y hover manual |  |  |  |  |
| B10 | Aterrizaje |  |  |  |  |
| B10 | RTH y cancelar RTH |  |  |  |  |

## 6. Captura de datos

### Compartir el JSONL desde la app (desde 0.9.36, sin ADB)

1. Pulsa **CENTRO** en la barra de la pantalla de cámara para abrir **Centro de Vuelo**
   al terminar la sesión, antes de desinstalar la app.
2. En la tarjeta **REGISTRO DE SESIÓN** verifica que aparece al menos un registro y el
   nombre del último.
3. Pulsa **COMPARTIR ÚLTIMO REGISTRO** y elige correo, Drive, Telegram o el destino que
   prefieras. La app comparte solo el `.jsonl` en modo lectura; no incluye video ni la
   clave DJI.

### Registro de sesión JSONL (desde 0.9.34)

La app escribe un archivo por sesión en el almacenamiento propio de la app. No pide
permisos y no se sube a ningún servidor.

```powershell
# listar las sesiones guardadas
adb shell ls -l /sdcard/Android/data/cl.farus.farusfly/files/sessions/
# descargar todas
adb pull /sdcard/Android/data/cl.farus.farusfly/files/sessions/ sesiones/
```

Cada archivo `session-AAAAMMDD-HHMMSS.jsonl` contiene:

- una línea `start` con versión, dispositivo, SDK, nombre del modelo y su SHA-256;
- líneas `event` para hitos (inicio de sesión, conexión o desconexión del Mini 2, IA
  iniciada o detenida) con tiempo relativo;
- una línea `hazard` por alerta registrada, con `t` (segundos desde el inicio),
  `source`, `label`, `conf` y `box` normalizada 0..1;
- una línea `summary` al cerrar con duración, número de eventos, suprimidos por
  histéresis, saturación y recuentos por clase.

Abre el `.jsonl` con un editor de texto o con `py -3 -m json.tool` línea a línea. Si el
archivo no existe o está vacío, anota el bloque y el mensaje exacto: es un fallo real
que hay que corregir.

### Con ADB (recomendado)

```powershell
adb logcat -c
# ... realizar la sesión ...
adb logcat -d > logcat-sesion.txt
adb shell dumpsys package cl.farus.farusfly > paquete.txt
```

### Sin ADB

- Capturas de pantalla de cada mensaje de error.
- Grabar la pantalla durante los bloques B5 y B6.
- Anotar los tiempos con el cronómetro del teléfono.
- El JSONL se puede compartir desde «Centro de Vuelo» con **COMPARTIR ÚLTIMO REGISTRO**
  (desde 0.9.36), o sacar después conectando el teléfono por USB y copiando la carpeta
  `Android/data/cl.farus.farusfly/files/sessions/` desde el explorador de archivos.

## 7. Qué enviar al terminar

1. La tabla del punto 5 rellenada.
2. `logcat-sesion.txt` y `paquete.txt` si hubo ADB.
3. Los archivos `.jsonl` de las sesiones.
4. 5–10 capturas o clips de los bloques B5 y B6.
5. Los archivos de la microSD descargados (nombre y tamaño).
6. Cualquier mensaje de error **literal**, sin resumir.

## 8. Límites de este protocolo

- No convierte la heurística de vegetación en reconocimiento entrenado.
- No mide distancias en metros.
- Los resultados son de este teléfono, esta versión y este dron; no se extrapolan.
- Una sesión correcta no demuestra seguridad de vuelo ni evita obstáculos.
