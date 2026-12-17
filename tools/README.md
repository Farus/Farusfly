# Herramientas de datos

Scripts de apoyo para construir el dataset de árboles y ramas. No forman parte del
APK y no se ejecutan en el teléfono.

Requisitos:

- Python 3.9 o superior para las herramientas (`py -3` en Windows).
- `ffmpeg` y `ffprobe` en el PATH solo para extraer cuadros.
- Sin dependencias de terceros: todo usa la biblioteca estándar.

## extract_frames.py

Extrae un cuadro cada N segundos de los videos y actualiza el manifest.

```powershell
py -3 tools/extract_frames.py --input datasets/raw/videos --interval 3 --width 1280
```

- Los videos deben estar en `datasets/raw/videos/<escena>/`.
- La carpeta de escena debe llamarse `AAAA-MM-DD_lugar_luz`.
- Escribe en `datasets/frames/<escena>/` y en `datasets/manifest.csv`.
- No modifica ni borra los videos originales.
- Admite `.mp4`, `.mov`, `.mkv`, `.avi`, `.m4v`, `.webm` y `.ogv`.
- `--dry-run` muestra el plan sin ejecutar nada.
- `--overwrite` regenera una escena y rehace sus filas del manifest.

Si ffmpeg no está instalado, el script termina con un mensaje claro y código 2.

## check_coco_dataset.py

Valida el COCO exportado de CVAT antes de entrenar.

```powershell
py -3 tools/check_coco_dataset.py `
  --annotations datasets/annotations/instances.json `
  --images-root datasets/frames `
  --manifest datasets/manifest.csv
```

Comprueba:

- estructura JSON y listas obligatorias;
- identificadores únicos de imágenes y anotaciones;
- referencia a imágenes y categorías existentes;
- cajas positivas y dentro del cuadro (tolerancia de 1,5 px);
- polígonos con número par de coordenadas y al menos 3 puntos;
- `arbol` y `rama` presentes;
- que ninguna escena aparezca en dos particiones;
- imágenes no encontradas y cuadros sin anotación (avisos).

Código de salida: `0` correcto, `1` errores de datos, `2` error de uso.

## cvat_labels.json

Definición de etiquetas para importar en CVAT. Ver
[../docs/vision/GUIA_ETIQUETADO_CVAT.md](../docs/vision/GUIA_ETIQUETADO_CVAT.md).

## VegetationEval.java y summarize_vegetation_eval.py

Evaluación offline de la heurística `VegetationEstimator` sobre cuadros reales,
sin tocar el APK. Reproduce el pipeline de la app (escala a 176 px de ancho con
interpolación bilineal, extrae ARGB y llama al estimador):

```powershell
javac -encoding UTF-8 -d out `
  app/src/main/java/cl/farus/farusfly/VegetationEstimator.java tools/eval/VegetationEval.java
java -cp out VegetationEval datasets/frames datasets/evaluacion_vegetacion.csv
py -3 tools/summarize_vegetation_eval.py datasets/evaluacion_vegetacion.csv `
  --negative 2026-12-08_playa-arena_sol --negative 2026-12-08_puente-siuslaw_sol
```

`VegetationEval` escribe una fila por cuadro (escena, nivel, etiqueta, ratios,
puntuación de rama). Solo sirve para medir; no modifica la app ni el umbral.

## Estado en este equipo

- `check_coco_dataset.py`: ejecutado y probado con conjuntos sintéticos correctos e
  incorrectos (Python 3.14.2).
- `extract_frames.py`: ejecutado con ffmpeg 9.1 sobre 7 videos `.webm` (212 cuadros
  extraídos, manifest generado). Funciona; la extracción de prueba usó videos públicos.
- `VegetationEval.java`: ejecutado sobre 212 cuadros reales (7 escenas). Resultado en
  `docs/vision/EVALUACION_HEURISTICA_2026-12-08.md`.
- `cvat_labels.json`: JSON válido; no se ha importado todavía en una instancia de CVAT.
