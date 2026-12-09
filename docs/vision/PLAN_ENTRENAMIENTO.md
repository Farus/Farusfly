# Plan de entrenamiento: detector de árboles y ramas

Plan técnico para pasar de la heurística `VegetationEstimator` a un modelo entrenado.
Este documento describe el proceso; no afirma que ya exista un modelo ni que esté
medido. Todo resultado debe registrarse con su commit, su modelo y su conjunto de
prueba congelado.

## 1. Principio

- El modelo **solo alerta**. No frena, no pilota y no autoriza a acercarse.
- Se mide antes de afirmar: sin precisión, recall y latencia en el Honor 400 Pro, el
  estado es «no validado».
- Si el modelo entrenado no supera a la heurística en el conjunto de prueba, no se
  publica como mejora.

## 2. Arquitectura

| Fase | Tarea | Modelo | Runtime en la app |
|---|---|---|---|
| 1 | Detección de `arbol` | EfficientDet-Lite0/Lite1 INT8 | MediaPipe Tasks `ObjectDetector` |
| 2 | Segmentación de `rama` | DeepLabV3 MobileNet INT8 | MediaPipe Tasks `ImageSegmenter` |

Motivos de la elección:

- Son arquitecturas **Apache-2.0** y encajan con la política de licencias del proyecto.
- El APK ya incluye `com.google.mediapipe:tasks-vision:0.10.35` y un
  `ObjectDetector`, así que no se añaden dependencias nuevas.
- Existe una ruta documentada de cuantización INT8 y empaquetado de metadatos.
- Descartado YOLO (Ultralytics) por AGPL-3.0. Descartado por ahora RF-DETR o RT-DETR
  como primera opción: son candidatos Apache-2.0, pero su exportación a TFLite es más
  frágil. Se evalúan como comparación cuando la fase 1 esté cerrada.

Entrada prevista: 320×320 (Lite0) o 384×384 (Lite1). Se elige con datos de latencia,
no por intuición.

## 3. Entorno

- **Entrenamiento:** Google Colab con GPU, o WSL2 con GPU. Windows nativo con el
  stack de TensorFlow es frágil.
- **Python del entrenamiento:** 3.10 (separado del Python 3.14 del equipo, que solo se
  usa para las herramientas de datos).
- **Versiones:** se fijan exactamente en `tools/training/requirements.txt` **después**
  de una ejecución correcta. No se escriben versiones inventadas: un entorno que no se
  ha probado no se documenta como reproducible.
- **Semillas:** fijas y registradas. División por escena, no por cuadro.
- **Trazabilidad:** cada entrenamiento guarda `git commit`, hash del dataset, hash del
  modelo exportado y métricas.

## 4. Flujo

### Paso 0 — Datos

Seguir [DATASET_ARBOLES_RAMAS.md](DATASET_ARBOLES_RAMAS.md) y validar:

```powershell
py -3 tools/check_coco_dataset.py --annotations datasets/annotations/instances.json --images-root datasets/frames
```

### Paso 1 — Conversión de formato

El entrenamiento se hará con la estructura Pascal VOC, que es la mejor soportada por
la herramienta de entrenamiento elegida. Se necesita un script COCO → Pascal VOC que:

- copie o enlace las imágenes de entrenamiento y validación;
- escriba un XML por imagen con `bndbox` en píxeles absolutos;
- ignore `rama` en la fase 1;
- falle si una imagen no existe.

Este script se escribirá y probará cuando existan datos reales. No se adelanta sin
poder ejecutarlo contra un conjunto válido.

### Paso 2 — Entrenamiento

Referencia de la API (a confirmar en la versión fijada):

```python
from mediapipe_model_maker import object_detector

spec = object_detector.EfficientDetLite0Spec(
    tflite_max_detections=10,
    strategy="full_integer_quantization",
    iou_threshold=0.5,
)

train = object_detector.Dataset.from_pascal_voc("voc/train", "voc/labels.txt")
val = object_detector.Dataset.from_pascal_voc("voc/val", "voc/labels.txt")

model = object_detector.create(
    train,
    model_spec=spec,
    validation_data=val,
    epochs=60,
    batch_size=8,
)
model.evaluate(val)
model.export_model("exported/")
```

Convenciones:

- `epochs` y `batch_size` se ajustan por curva de validación, no por costumbre.
- Se guarda el mejor punto por `val`, nunca por `test`.
- `test` se toca una sola vez, al final.

### Paso 3 — Cuantización y empaquetado

- INT8 de rango completo con ~300 imágenes representativas de todas las escenas.
- Se compara la precisión antes y después de cuantizar. Si la caída es alta, se sube a
  Lite1 o se revisa la muestra representativa.
- Salida: `farusfly_arbol.tflite` + `labels.txt`.
- Se calcula el SHA-256 del modelo y se fija en Gradle igual que
  `efficientdet_lite2_int8.tflite`, con descarga verificada o asset local.

### Paso 4 — Evaluación offline

Script de evaluación sobre el conjunto de prueba congelado:

- mAP@0.5 y mAP@0.5:0.95 con `pycocotools` (BSD-2-Clause).
- Precisión y recall por umbral de confianza (0,30 / 0,40 / 0,50 / 0,60).
- **Tasa de falsos positivos sobre las escenas negativas**, que es la métrica que más
  importa para no generar alarmas constantes.
- Desglose por altura de caja (16–32, 32–64, 64–128, >128 px) para conocer el límite.
- Desglose por luz (sol, nublado, atardecer, sombra).

## 5. Integración en la app (cuando haya modelo medido)

Contrato previsto, sin escribir aún el código:

- **Fuente de cajas:** interfaz `ObstacleBoxSource` con una implementación TFLite y una
  implementación falsa para pruebas. El filtrado por umbral, el NMS y el antirrebote
  son **Java puro** y se prueban con dobles, sin emulador.
- **Cadencia:** el detector de árboles corre cada 2.º cuadro como máximo, para no
  duplicar la latencia del detector COCO. Se mide y se ajusta.
- **Salida visual:** caja propia con etiqueta `ÁRBOL 87%` y aviso en la barra de
  estado. Confirmación de 2 cuadros antes de alertar.
- **Interruptor:** activar o desactivar el modelo extra sin reiniciar la vista.
- **Sin control:** ningún resultado del modelo se traduce en comandos DJI.
- La heurística `VegetationEstimator` se conserva hasta que el modelo la supere en el
  conjunto de prueba; después queda como aviso secundario o se retira, con registro.

## 6. Criterios de aceptación

Objetivos de ingeniería, no resultados. Se miden en el Honor 400 Pro.

| Clase | Métrica | Objetivo mínimo |
|---|---|---|
| `arbol` | Recall (cajas ≥64 px, IoU 0.5) | ≥ 0,80 |
| `arbol` | Precisión (umbral elegido) | ≥ 0,85 |
| `arbol` | Falsos positivos en escenas negativas | ≤ 5 % de cuadros |
| `arbol` | Latencia p95 en dispositivo | ≤ 60 ms |
| `rama` | Recall (ramas ≥3 px, ≤15 m) | ≥ 0,60 |
| `rama` | Falsos positivos en negativas | ≤ 10 % de cuadros |

Si `arbol` no alcanza los objetivos, se itera con más datos o con Lite1; no se publica
como «reconocimiento». Si `rama` no los alcanza, se mantiene la heurística y se
documenta el límite óptico.

Antes de cualquier afirmación pública se exige, además:

- prueba en tierra con el Mini 2 inmóvil, hélices retiradas y motores apagados;
- registro de aciertos y falsos positivos por escena;
- declaración explícita de que el modelo no evita obstáculos.

## 7. Rendimiento y memoria

Riesgos previstos:

- Dos modelos en el mismo hilo pueden duplicar la latencia. Mitigación: cadencia
  alterna y medición de p95.
- El `ObjectDetector` reserva memoria nativa; con dos instancias hay que vigilar el
  consumo en un teléfono de 8 GB.
- La vista en directo del Mini 2 llega a 640 px como máximo en el código actual; un
  modelo de 320 px no gana resolución. Si el recall a distancia es insuficiente, hay
  que subir la resolución de captura antes que el tamaño del modelo.

## 8. Licencias y procedencia

- Código y arquitecturas: Apache-2.0.
- `pycocotools`: BSD-2-Clause.
- CVAT: MIT.
- Open Images: anotaciones CC BY 4.0; imágenes con atribución. Requiere NOTICE.
- Se conserva un inventario de modelos, pesos, datasets y dependencias antes de
  distribuir el APK.
- Ninguna fuente AGPL/GPL entra en el producto sin revisión legal explícita.

## 9. Entregables y orden

| # | Entregable | Estado |
|---|---|---|
| 1 | Especificación del dataset | Hecho |
| 2 | Guía de etiquetado CVAT | Hecho |
| 3 | Estructura de datos y `.gitignore` | Hecho |
| 4 | Extractor de cuadros | Hecho, sin ejecutar aquí (falta ffmpeg) |
| 5 | Validador de COCO | Hecho y probado |
| 6 | Recolección de videos propios | Pendiente de ti |
| 7 | Etiquetado de `arbol` | Pendiente |
| 8 | Conversor COCO → VOC | Pendiente (necesita datos) |
| 9 | Entrenamiento y evaluación | Pendiente |
| 10 | Integración en la app y pruebas | Pendiente |
| 11 | Medición en el Honor y registro | Pendiente |

## 10. Riesgos declarados

| Riesgo | Impacto | Mitigación |
|---|---|---|
| Rama fina invisible a distancia | Recall bajo | Documentar el límite; no prometer detección de ramitas |
| Dominio teléfono vs cámara del dron | Pérdida de precisión | Priorizar cuadros reales del Mini 2 |
| Etiquetado inconsistente | Modelo errático | Guía, doble anotación y acuerdo mínimo |
| Falsos positivos en paredes/toldos verdes | Alarmas constantes | Escenas negativas obligatorias |
| Latencia por dos modelos | Vista entrecortada | Cadencia alterna y medición |
| Herramienta de entrenamiento sin mantenimiento | Bloqueo del plan | Alternativa TF Object Detection API (Apache-2.0) |

## 11. Qué no se hará

- No se entrena con imágenes descargadas sin licencia clara.
- No se usa el conjunto de prueba para elegir umbrales.
- No se presenta una caja como distancia en metros.
- No se conecta ninguna salida del modelo con el control del dron.
