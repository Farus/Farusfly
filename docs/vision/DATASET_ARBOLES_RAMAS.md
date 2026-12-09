# Dataset de árboles y ramas

Documento de especificación para construir el primer modelo **entrenado** de FarusFly.
Sustituye, cuando exista y esté medido, a la heurística `VegetationEstimator`.
Mientras no haya medición en el Honor 400 Pro, nada de esto se presenta como
reconocimiento validado.

## 1. Propósito

Definir de forma reproducible:

- qué significa «árbol» y «rama» para este proyecto;
- qué datos se recogen, con qué licencia y con qué volumen;
- cómo se anotan y en qué formato;
- cómo se valida el conjunto antes de entrenar.

No cubre el entrenamiento ni la integración en la app: eso está en
[PLAN_ENTRENAMIENTO.md](PLAN_ENTRENAMIENTO.md).

## 2. Alcance por fases

| Fase | Clase | Modelo | Estado |
|---|---|---|---|
| 1 | `arbol` | Detección de objetos (cajas) | En preparación |
| 2 | `rama` | Segmentación (máscaras) | Pendiente de la fase 1 |

Se entrega primero `arbol` porque es un problema de detección estándar y medible.
`rama` se aborda solo si la fase 1 demuestra que el proceso completo funciona.

## 3. Definición de clases

### `arbol`

Obstáculo vegetal leñoso con estructura visible: tronco y/o copa.

- Se anota como **una caja** que engloba la parte visible de la planta: copa y tronco
  juntos si ambos se ven.
- Si solo se ve la copa (el tronco queda tras una loma o un edificio), la caja cubre
  la copa visible.
- Un grupo de árboles solapados se anota como **una caja por árbol distinguible**. Si
  no se distingue el límite entre dos copas, se anota una sola caja que las englobe.
- Los arbustos y setos densos se anotan como `arbol` solo si superan 1 m de altura
  aparente y suponen un obstáculo. En caso de duda, no se anota.

### `rama`

Estructura leñosa alargada, normalmente horizontal o diagonal, que cruza el encuadre
separada de una copa.

- Se anota con **polígono de segmentación** siguiendo la rama visible.
- La caja delimitadora se calcula automáticamente a partir del polígono.
- Cada rama continua es un polígono. Ramas que se cruzan se anotan por separado.
- Las ramas cubiertas de hojas cuentan igual: el obstáculo es la estructura.
- Las ramas de menos de 3 px de grosor aparente **no se anotan**: no hay evidencia de
  que el modelo pueda aprenderlas y solo añadirían ruido.

## 4. Fuentes de datos y licencias

| Fuente | Uso | Condición |
|---|---|---|
| Videos propios del Mini 2 (microSD) | Entrenamiento y prueba principales | Uso libre por ser propios |
| Salidas nuevas de recolección, con piloto manual | Variedad de luz, distancia y ángulo | Uso libre por ser propios |
| Open Images V7, clase `Tree` | Preentrenamiento del detector | Anotaciones CC BY 4.0; imágenes de Flickr con atribución. Requiere NOTICE |
| Escenas negativas propias | Reducir falsos positivos | Uso libre por ser propios |

Reglas de licencia del proyecto:

- Solo se admiten componentes **Apache-2.0, MIT o equivalentes permisivos**.
- **No** se usan pesos ni código AGPL/GPL (por ejemplo, YOLO de Ultralytics).
- Toda fuente externa se registra con enlace, versión, licencia y fecha de descarga.
- Antes de distribuir el APK se genera un inventario `NOTICE` con las atribuciones.

Las escenas negativas son obligatorias, no opcionales. Deben incluir: paredes y
fachadas, toldos y lonas verdes, sombras de árboles, postes, cables, antenas,
matorral bajo, reflejos y cielo con nubes.

## 5. Volumen y estratificación

Objetivo mínimo para la fase 1:

| Conjunto | Imágenes | Cajas `arbol` |
|---|---|---|
| Entrenamiento | ~2.800 | ~5.000 |
| Validación | ~600 | ~1.100 |
| Prueba | ~600 | ~1.100 |
| Negativas (repartidas) | ~1.500 | 0 |

Estratificación obligatoria, registrada en el nombre de escena:

- **Luz:** `sol`, `nublado`, `atardecer`, `sombra`.
- **Tamaño aparente:** se mide después por la altura de la caja (px). Se exige que al
  menos el 30 % de las cajas superen 64 px de alto y que exista una franja con cajas
  pequeñas (16–64 px) para conocer el límite real.
- **Fondo:** cielo, vegetación, suelo, edificación. Se anota como prefijo opcional en
  el nombre de escena si se necesita equilibrar.

No se etiqueta la distancia en metros: no hay referencia métrica fiable en imagen
monocular. Se usa tamaño aparente y se reporta como tal.

## 6. Formato de anotación

Formato maestro: **COCO JSON**. Un único `instances.json` con todas las escenas.
Las imágenes se agrupan por escena en la ruta, y la escena se deriva de la carpeta.

```json
{
  "info": {
    "description": "FarusFly arboles y ramas",
    "version": "1.0",
    "year": 2026
  },
  "licenses": [
    { "id": 1, "name": "Propio", "url": "" }
  ],
  "images": [
    {
      "id": 1,
      "file_name": "frames/2026-12-15_cerro_nublado/DJI_0001_000001.jpg",
      "width": 1280,
      "height": 720,
      "license": 1
    }
  ],
  "annotations": [
    {
      "id": 1,
      "image_id": 1,
      "category_id": 1,
      "bbox": [312.0, 180.0, 96.0, 240.0],
      "area": 23040.0,
      "iscrowd": 0,
      "segmentation": []
    },
    {
      "id": 2,
      "image_id": 1,
      "category_id": 2,
      "bbox": [400.0, 60.0, 220.0, 40.0],
      "area": 8800.0,
      "iscrowd": 0,
      "segmentation": [[402, 80, 470, 62, 540, 70, 610, 58, 610, 74, 540, 86, 470, 78, 402, 96]]
    }
  ],
  "categories": [
    { "id": 1, "name": "arbol", "supercategory": "obstacle" },
    { "id": 2, "name": "rama", "supercategory": "obstacle" }
  ]
}
```

Reglas del formato:

- `bbox` es `[x, y, ancho, alto]` en **píxeles absolutos**, con origen en la esquina
  superior izquierda.
- `area` es el área de la caja; para `rama` puede ser el área del polígono.
- `segmentation` es una lista de polígonos; cada polígono es una lista plana
  `x1, y1, x2, y2, ...` con al menos 3 puntos.
- No se añaden campos obligatorios fuera de COCO. Cualquier campo extra debe ser
  opcional y documentado aquí.
- Los objetos dudosos o demasiado pequeños **no se anotan**. No se usan etiquetas
  «ignore» ni «difficult»: simplifican el formato pero se pierden al exportar y
  acaban en el entrenamiento como si fueran válidos.

## 7. Reglas de anotación

1. La caja debe ser lo más ajustada posible al objeto visible, con 1–2 px de margen.
2. No incluir cielo, suelo ni objetos vecinos dentro de la caja.
3. Un árbol parcialmente ocluido se anota igual; la caja cubre lo visible.
4. Un árbol cortado por el borde del cuadro se anota; la caja se recorta al límite de
   la imagen.
5. No anotar árboles de fondo que ocupen menos de 16 px de alto.
6. No anotar sombras, reflejos ni dibujos como `arbol`.
7. Una `rama` solo se anota si su grosor aparente es de 3 px o más.
8. Revisar cada imagen una vez completa antes de pasar a la siguiente: es más rápido
   y más consistente que anotar por rachas de objeto.

## 8. Partición por escena

- Partición determinista por hash del nombre de escena (ver `datasets/README.md`).
- Nunca se separa una escena entre particiones.
- Si una escena nueva cae en `test`, no se usa para ajustar umbrales ni para elegir
  época del modelo.
- El conjunto de prueba se congela con un archivo `test.sha256` que registra el hash
  del `instances.json` usado en la medición final.

## 9. Control de calidad

- **Doble anotación** del 10 % de las imágenes, elegidas al azar por escena.
- Acuerdo exigido: IoU media de cajas ≥ 0,85; IoU media de máscaras ≥ 0,70.
- Si una clase queda por debajo, se revisa la guía antes de seguir anotando.
- `tools/check_coco_dataset.py` se ejecuta antes de cada entrenamiento y debe pasar
  sin errores: ids únicos, cajas dentro del cuadro, categorías esperadas, escenas sin
  fuga entre particiones.
- Se revisa el recuento por clase y el número de imágenes sin anotación. Una imagen
  vacía dentro de una escena con árboles es un error de anotación, no una negativa.

## 10. Estructura y herramientas

- Videos originales: `datasets/raw/videos/<escena>/`.
- Cuadros extraídos: `datasets/frames/<escena>/`.
- Manifest: `datasets/manifest.csv`.
- Anotaciones: `datasets/annotations/instances.json`.
- Extracción: `tools/extract_frames.py`.
- Validación: `tools/check_coco_dataset.py`.
- Etiquetas para CVAT: `tools/cvat_labels.json`.
- Guía de etiquetado: [GUIA_ETIQUETADO_CVAT.md](GUIA_ETIQUETADO_CVAT.md).

Nada de `datasets/` se versiona.

## 11. Qué no es este dataset

- No es un conjunto de entrenamiento de «obstáculos» genéricos: solo árbol y rama.
- No mide distancias en metros.
- No garantiza detectar ramas finas: el límite es óptico antes que de software.
- No autoriza a volar cerca de vegetación. El modelo solo alerta.

## 12. Decisiones registradas

| Fecha | Decisión | Motivo |
|---|---|---|
| 2026-12-08 | Empezar solo con `arbol` | Detección estándar, medible; `rama` exige máscaras y mucho más esfuerzo |
| 2026-12-08 | Solo licencias permisivas | Coherencia con la auditoría; evita AGPL de YOLO |
| 2026-12-08 | COCO JSON como formato maestro | Exportable desde CVAT y estándar en evaluación |
| 2026-12-08 | Partición por escena | Evita fuga de cuadros casi idénticos |
| 2026-12-08 | Sin etiquetas «ignore» | Se pierden al exportar y contaminan el entrenamiento |

Estas decisiones se pueden cambiar, pero el cambio se anota aquí con su motivo.
