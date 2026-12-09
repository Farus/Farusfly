# Datos de visión de FarusFly

Este directorio guarda los videos, cuadros y anotaciones usados para entrenar y evaluar
el reconocimiento de árboles y ramas. **Su contenido no se versiona**: `.gitignore`
excluye `datasets/`. Aquí solo se versiona este documento.

## Estructura

```
datasets/
  raw/
    videos/
      <escena>/
        DJI_0001.MP4
  frames/
    <escena>/
      DJI_0001_000001.jpg
  annotations/
    instances.json          # COCO maestro, todas las escenas
  manifest.csv              # video, cuadro, segundo, escena y partición
```

## Nombre de escena

Cada escena es un video o grupo de videos grabados en el mismo lugar, hora y luz.
Formato obligatorio:

```
AAAA-MM-DD_lugar_luz
```

Ejemplos: `2026-12-15_cerro_nublado`, `2026-12-16_parque_atardecer`.

Valores de luz admitidos: `sol`, `nublado`, `atardecer`, `sombra`.

El nombre de la escena es la unidad de partición: **todos los cuadros de una escena
caen en la misma partición** (entrenamiento, validación o prueba). Así se evita que
cuadros casi idénticos del mismo video aparezcan a la vez en entrenamiento y prueba.

La partición se decide con un hash estable del nombre de escena, no a mano:

```
split = H(escena) % 100   ->  0-69 train | 70-84 val | 85-99 test
```

`tools/extract_frames.py` aplica esta regla y escribe la columna `split` de
`manifest.csv`.

## Manifest

`manifest.csv` tiene exactamente estas columnas:

```
scene,video,frame,timestamp_s,split
2026-12-15_cerro_nublado,DJI_0001.MP4,frames/2026-12-15_cerro_nublado/DJI_0001_000001.jpg,0.0,train
```

El campo `video` es solo el nombre del archivo, sin rutas. `frame` es relativo a
`datasets/`. El manifest es la fuente de verdad para saber de qué video salió cada
cuadro y a qué partición pertenece.

## Flujo de trabajo

1. Copiar los videos originales del Mini 2 a `datasets/raw/videos/<escena>/`.
2. Extraer cuadros con `tools/extract_frames.py`.
3. Etiquetar en CVAT siguiendo `docs/vision/GUIA_ETIQUETADO_CVAT.md`.
4. Exportar COCO 1.0 y guardarlo como `datasets/annotations/instances.json`.
5. Validar con `tools/check_coco_dataset.py` antes de entrenar.

## Reglas

- No subir videos, cuadros, modelos ni anotaciones al repositorio.
- No mezclar escenas entre particiones.
- No reutilizar cuadros del conjunto de prueba para ajustar umbrales.
- Conservar los originales: la extracción nunca borra ni modifica los videos.
- Los videos deben ser propios. Si se usa Open Images u otra fuente externa, se
  registra su procedencia y atribución en `docs/vision/DATASET_ARBOLES_RAMAS.md`.
