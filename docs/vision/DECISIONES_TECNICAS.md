# Decisiones técnicas de visión y robustez

Registro de decisiones (ADR) para que el sistema sea medible, mantenible y defendible.
Cada decisión indica motivo, alternativas descartadas y estado. Se revisa al cerrar
cada hito.

## 1. Principios no negociables

1. **Solo alerta.** Ningún resultado de visión se convierte en una orden de vuelo.
2. **Medir antes de afirmar.** Sin precisión, recall y latencia en el Honor 400 Pro, el
   estado es «no validado».
3. **Nada de licencias copyleft** en el producto (sin AGPL/GPL).
4. **Sin Internet en vuelo.** Todo el cómputo es local.
5. **Trazabilidad.** Cada APK y cada modelo llevan hash y commit.

## 2. Decisiones vigentes

| # | Decisión | Alternativas descartadas | Estado |
|---|---|---|---|
| D1 | Runtime de visión: MediaPipe Tasks / LiteRT sobre TFLite | TensorFlow Lite crudo, ONNX Runtime | Vigente |
| D2 | Detección base: EfficientDet-Lite0/Lite1 INT8 | YOLOv8/11 (AGPL), SSD MobileNet (peor precisión) | Vigente |
| D3 | Rama como **segmentación**, no como cajas | Detección de cajas para ramas | Vigente |
| D4 | Profundidad monocular solo como experimento | Estimar metros con tamaño aparente | Vigente |
| D5 | Fusión temporal con histéresis de 2 cuadros | Alertar con un solo cuadro | Vigente |
| D6 | Registro de sesión local (JSONL) como evidencia | Confiar en la memoria del operador | Implementado (0.9.34) |
| D7 | Firma estable opcional por secretos | Reinstalar en cada APK de CI | Implementado |
| D8 | Autonomía solo en simulador aislado | Cualquier control real | Vigente |
| D9 | Solo Apache-2.0 / MIT / BSD | AGPL, GPL, licencias ambiguas | Vigente |

### D1 — Runtime

Se mantiene MediaPipe Tasks porque ya está integrado (`tasks-vision:0.10.35`), soporta
detección y segmentación con el mismo empaquetado de metadatos y funciona sin red.
Se evaluará el delegado GPU de LiteRT y NNAPI con el modelo real; no se activa por
defecto hasta medir latencia, consumo y estabilidad en el Honor. El delegado NPU
(QNN) queda como experimento posterior: su soporte depende de la versión de Android y
del modelo, y no se asume.

### D2 — Detección

EfficientDet-Lite1 es el punto de partida: buena relación precisión/tamaño, licencia
permisiva y conversión conocida a TFLite. Lite0 se probará si la latencia aprieta.

RF-DETR y RT-DETR (Apache-2.0) se evalúan como **comparación**, no como primera
opción: su exportación a TFLite es más frágil y el objetivo ahora es cerrar el ciclo
datos → modelo → medición. Se medirán cuando exista conjunto de prueba congelado.

### D3 — Rama como segmentación

Una rama fina no se describe bien con un rectángulo: la caja incluye cielo y hojas y el
modelo aprende contexto en lugar de estructura. La segmentación permite evaluar con
IoU sobre la estructura real y reportar el grosor mínimo detectable.

Consecuencia asumida: el recall de ramas finas será limitado. Se documenta y **no** se
promete detección de ramitas.

### D4 — Profundidad

Estimar metros con el tamaño aparente de un árbol es inviable: la altura de un árbol
varía entre 2 y 30 m. La alternativa honesta es un modelo de profundidad monocular
(Depth Anything V2 Small, Apache-2.0) para obtener **proximidad relativa**, nunca
metros absolutos.

No se integra hasta medir en el Honor: latencia, memoria, estabilidad temporal y error
frente a distancias conocidas. Si no cumple, no se envía.

### D5 — Fusión temporal

Una detección aislada no debe generar una alarma. Se exige confirmación en dos cuadros
consecutivos y se aplica histéresis para evitar parpadeo. La puntuación de riesgo
combina:

- intersección con la zona central virtual;
- tamaño aparente (altura de caja);
- clase (persona y obstáculo vegetal pesan más que un vehículo lejano);
- persistencia temporal.

La puntuación es auxiliar: no decide nada por el piloto.

### D6 — Registro de sesión

Cada sesión escribe un archivo JSONL local con: inicio y fin, versión de app y hash
de cada modelo, eventos de alerta (clase, confianza, caja y cuadro), errores y cambios de
estado de la conexión. Sin registro no hay medición; sin medición no hay mejora.

Implementado en 0.9.34: `SessionRecorder` (escritor Android a prueba de fallos),
`SessionLog` (histéresis de 2 s, límite de 2.000 eventos, recuentos y resumen, con
pruebas unitarias en Java puro) y `HazardEvent` (línea JSON estable y escapada). El
registro no se sube a ningún servidor. Se exporta manualmente cuando el operador
quiera analizarlo, y un fallo de escritura desactiva el registro sin tocar la vista.

Estado honesto: el escritor aún no se ha ejecutado en el Honor; solo se ha verificado
en compilación y con pruebas de las reglas puras. Falta confirmarlo en B0.

### D7 — Firma estable

Ver [FIRMA_ESTABLE.md](../FIRMA_ESTABLE.md). Permite instalar una APK sobre la anterior
y conservar los datos durante la fase de pruebas.

### D8 — Autonomía

El simulador aislado sigue siendo el único lugar donde existe movimiento autónomo. El
Mini 2 nunca recibe comandos generados por la visión.

### D9 — Licencias

Antes de distribuir se genera un inventario `NOTICE` con modelos, pesos, datasets y
dependencias. Open Images exige atribución. Un modelo con licencia dudosa no entra.

## 3. Qué significa «última tecnología» aquí

| Tecnología | Estado real | Decisión |
|---|---|---|
| Detectores transformer (RF-DETR, RT-DETR) | Punta en precisión, exportación móvil compleja | Evaluar tras el primer modelo cerrado |
| Depth Anything V2 | Muy bueno en escritorio; coste móvil alto | Experimento medido, no promesa |
| Delegado GPU/NNAPI de LiteRT | Disponible, rendimiento variable | Medir antes de activar |
| NPU vía QNN | Muy dependiente de dispositivo y versión | Experimental |
| Segmentación ligera (DeepLabV3 MobileNet) | Madura, licencia permisiva | Fase 2 de ramas |
| YOLO moderno | Excelente, pero AGPL | Descartado por licencia |

«Última tecnología» no es meter el modelo más grande: es el mejor resultado **medido**
dentro del presupuesto de latencia, memoria y licencia del dispositivo real.

## 4. Arquitectura objetivo

```
Vista DJI (TextureView, <=640 px)
        |
        +--> Detector COCO (EfficientDet-Lite2 INT8) --> cajas + IDs
        |
        +--> Detector arbol (EfficientDet-Lite0/1 INT8, cada 2.^o cuadro) --> cajas
        |
        +--> Segmentador rama (DeepLabV3 INT8, fase 2) --> mascara
        |
        +--> Estimador de vegetacion (heuristica, respaldo)
        |
        v
Fusion temporal y puntuacion de riesgo (Java puro, testeado)
        |
        +--> Overlay (cajas y etiquetas)
        +--> Barra de estado (texto explicito, sin ordenes)
        +--> Registro de sesion JSONL (evidencia)
        |
        v
     Piloto humano (unico que decide y maniobra)
```

## 5. Riesgos y mitigaciones

| Riesgo | Mitigación |
|---|---|
| Dos modelos duplican latencia | Cadencia alterna, medir p95, degradar a Lite0 |
| Memoria nativa con dos detectores | Cerrar y recrear al cambiar de modo; vigilar RSS |
| Falsos positivos en paredes/toldos verdes | Escenas negativas obligatorias en el dataset |
| Rama fina invisible | Documentar límite; no prometer detección |
| Modelo desactualizado en el APK | SHA-256 fijado y verificado en la compilación |
| Pérdida de datos entre pruebas | Firma estable + registro de sesión |

## 6. Hitos

| Hito | Criterio de salida |
|---|---|
| H0. Base congelada | APK 0.9.33 instalada y registro de pruebas físicas en tierra |
| H1. Firma estable | Dos APK consecutivas con la misma firma; actualización sin desinstalar |
| H2. Registro de sesión | JSONL generado en una sesión real y exportable (implementado; falta confirmarlo en el Honor) |
| H3. Dataset árbol | Validador en verde, partición sin fuga, doble anotación revisada |
| H4. Modelo árbol | Recall ≥0,80 y precisión ≥0,85 en prueba; FP ≤5 % en negativas |
| H5. Integración árbol | Medido en Honor; sin regresión de latencia ni de estabilidad |
| H6. Ramas | Recall ≥0,60 en ramas ≥3 px; si no, se mantiene la heurística |

## 7. Revisión

Este documento se actualiza cuando cambie una decisión, con fecha y motivo. Una
decisión sin registro se considera no tomada.
